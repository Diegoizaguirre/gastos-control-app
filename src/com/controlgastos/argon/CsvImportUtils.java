package com.controlgastos.argon;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pure-Java UTF-8 CSV importer with RFC 4180 parsing, pre-flight validation,
 * and exact/probable deduplication preview (Phase 10 — v3.0.0).
 *
 * Supports:
 * - Argon's own 12-column exported CSV (id,fecha,tipo,cuenta,categoria,concepto,monto_original,moneda,monto_base,moneda_base,tasa,origen)
 * - Generic UTF-8 CSVs with headers like: fecha,tipo,categoria,concepto,monto[,moneda,cuenta]
 */
public final class CsvImportUtils {

    public static final int MAX_CSV_ROWS = 25000;

    public static final class CsvImportPlan {
        public final List<Transaction> validNewTransactions;
        public final List<Transaction> probableDuplicateTransactions;
        public final int exactUuidDuplicateCount;
        public final int totalDataRows;
        public final List<String> rowErrors;

        public CsvImportPlan(
                List<Transaction> validNewTransactions,
                List<Transaction> probableDuplicateTransactions,
                int exactUuidDuplicateCount,
                int totalDataRows,
                List<String> rowErrors) {
            this.validNewTransactions = Collections.unmodifiableList(validNewTransactions);
            this.probableDuplicateTransactions = Collections.unmodifiableList(probableDuplicateTransactions);
            this.exactUuidDuplicateCount = exactUuidDuplicateCount;
            this.totalDataRows = totalDataRows;
            this.rowErrors = Collections.unmodifiableList(rowErrors);
        }
    }

    private CsvImportUtils() {}

    /**
     * Parses RFC 4180 CSV content into rows of fields (stripping UTF-8 BOM if present).
     */
    public static List<List<String>> parseCsvRows(String csvContent) {
        if (csvContent == null || csvContent.isEmpty()) {
            return Collections.emptyList();
        }
        String src = csvContent;
        if (src.startsWith(CsvExportUtils.UTF8_BOM)) {
            src = src.substring(1);
        }
        List<List<String>> rows = new ArrayList<>();
        List<String> currentRow = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false;

        int len = src.length();
        for (int i = 0; i < len; i++) {
            char c = src.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < len && src.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    field.append(c);
                }
            } else {
                if (c == '"') {
                    inQuotes = true;
                } else if (c == ',') {
                    currentRow.add(field.toString());
                    field.setLength(0);
                } else if (c == '\r' || c == '\n') {
                    if (c == '\r' && i + 1 < len && src.charAt(i + 1) == '\n') {
                        i++;
                    }
                    currentRow.add(field.toString());
                    field.setLength(0);
                    if (!isBlankRow(currentRow)) {
                        rows.add(currentRow);
                    }
                    currentRow = new ArrayList<>();
                    if (rows.size() > MAX_CSV_ROWS + 1) {
                        throw new IllegalArgumentException("El CSV supera el límite de seguridad de " + MAX_CSV_ROWS + " filas.");
                    }
                } else {
                    field.append(c);
                }
            }
        }
        currentRow.add(field.toString());
        if (!isBlankRow(currentRow)) {
            rows.add(currentRow);
        }
        return rows;
    }

    /**
     * Validates CSV rows and builds a safe pre-flight import plan with exact UUID
     * and probable-signature deduplication before touching SQLite.
     */
    public static CsvImportPlan prepareImportPlan(
            String csvContent,
            MoneyUtils.DecimalConvention formConvention,
            String defaultCurrencyCode,
            int defaultCurrencyScale,
            Long defaultAccountId,
            Map<String, Long> accountIdByLowerName,
            Set<String> existingUuids,
            List<Transaction> existingTransactions) {

        List<List<String>> rows = parseCsvRows(csvContent);
        if (rows.size() < 2) {
            throw new IllegalArgumentException("El archivo CSV debe contener encabezados y al menos una fila de datos.");
        }

        // Map column headers case-insensitively
        List<String> header = rows.get(0);
        Map<String, Integer> colIdx = new HashMap<>();
        for (int i = 0; i < header.size(); i++) {
            String h = header.get(i).trim().toLowerCase(Locale.ROOT);
            colIdx.put(h, i);
        }

        int idxId = findCol(colIdx, "id", "uuid");
        int idxDate = findCol(colIdx, "fecha", "date");
        int idxType = findCol(colIdx, "tipo", "type");
        int idxAccount = findCol(colIdx, "cuenta", "account");
        int idxCategory = findCol(colIdx, "categoria", "categoría", "category");
        int idxConcept = findCol(colIdx, "concepto", "descripcion", "descripción", "description");
        int idxOrigAmt = findCol(colIdx, "monto_original", "monto", "amount", "importe");
        int idxOrigCur = findCol(colIdx, "moneda", "currency", "currency_code");
        int idxBaseAmt = findCol(colIdx, "monto_base", "base_amount");
        int idxBaseCur = findCol(colIdx, "moneda_base", "base_currency");
        int idxRate = findCol(colIdx, "tasa", "exchange_rate", "rate");
        int idxSource = findCol(colIdx, "origen", "source");

        if (idxDate < 0 || idxOrigAmt < 0) {
            throw new IllegalArgumentException("Encabezados requeridos faltantes: se necesitan al menos 'fecha' y 'monto' (o 'monto_original').");
        }

        Set<String> knownUuids = new HashSet<>();
        if (existingUuids != null) knownUuids.addAll(existingUuids);

        Set<String> knownSignatures = new HashSet<>();
        if (existingTransactions != null) {
            for (Transaction ex : existingTransactions) {
                if (ex != null) knownSignatures.add(buildProbableSignature(ex));
            }
        }

        String safeBaseCur = (defaultCurrencyCode != null && !defaultCurrencyCode.trim().isEmpty())
                ? defaultCurrencyCode.trim().toUpperCase(Locale.US) : "GTQ";
        int safeBaseScale = MoneyUtils.clampScale(defaultCurrencyScale);

        List<Transaction> validNew = new ArrayList<>();
        List<Transaction> probableDupes = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        int exactDupes = 0;
        Set<String> seenBatchUuids = new HashSet<>();
        Set<String> seenBatchSigs = new HashSet<>();

        int totalDataRows = rows.size() - 1;
        for (int r = 1; r < rows.size(); r++) {
            int lineNum = r + 1;
            List<String> row = rows.get(r);
            try {
                String rawDate = getCell(row, idxDate).trim();
                String dateIso = normalizeDateIso(rawDate);
                String monthYear = dateIso.substring(0, 7);
                String fullDateTime = rawDate.length() >= 19 ? rawDate.substring(0, 19) : (dateIso + " 12:00:00");

                String rawType = idxType >= 0 ? unescapeFormulaPrefix(getCell(row, idxType)).trim().toUpperCase(Locale.US) : "EXPENSE";
                String type = normalizeType(rawType);
                if (type == null) {
                    // Transfers exported in CSV are skipped to avoid unlinked single-leg corruption
                    if ("TRANSFER_OUT".equals(rawType) || "TRANSFER_IN".equals(rawType)) {
                        errors.add("Fila " + lineNum + ": transferencias vinculadas se omiten en CSV (usa respaldo .json/.argonbackup para migrarlas).");
                        continue;
                    }
                    throw new IllegalArgumentException("Tipo inválido '" + rawType + "' (usa EXPENSE/GASTO o INCOME/INGRESO).");
                }

                String curCode = (idxOrigCur >= 0 && !getCell(row, idxOrigCur).trim().isEmpty())
                        ? unescapeFormulaPrefix(getCell(row, idxOrigCur)).trim().toUpperCase(Locale.US)
                        : safeBaseCur;
                int curScale = curCode.equalsIgnoreCase(safeBaseCur)
                        ? safeBaseScale : MoneyUtils.getDefaultScaleForCurrency(curCode);

                String rawAmt = getCell(row, idxOrigAmt).trim();
                long origMinor = parseCsvAmountPositive(rawAmt, curScale, formConvention);

                String baseCur = (idxBaseCur >= 0 && !getCell(row, idxBaseCur).trim().isEmpty())
                        ? unescapeFormulaPrefix(getCell(row, idxBaseCur)).trim().toUpperCase(Locale.US)
                        : safeBaseCur;
                int baseScale = baseCur.equalsIgnoreCase(safeBaseCur)
                        ? safeBaseScale : MoneyUtils.getDefaultScaleForCurrency(baseCur);

                String rateStr = "1";
                if (idxRate >= 0 && !getCell(row, idxRate).trim().isEmpty()) {
                    BigDecimal rateBd = MoneyUtils.parseDecimalStrict(getCell(row, idxRate).trim());
                    if (rateBd.compareTo(BigDecimal.ZERO) > 0) {
                        rateStr = MoneyUtils.normalizeRateString(rateBd);
                    }
                }

                long baseMinor;
                if (idxBaseAmt >= 0 && !getCell(row, idxBaseAmt).trim().isEmpty()) {
                    baseMinor = parseCsvAmountPositive(getCell(row, idxBaseAmt).trim(), baseScale, formConvention);
                } else if (curCode.equalsIgnoreCase(baseCur)) {
                    baseMinor = origMinor;
                } else {
                    baseMinor = MoneyUtils.convertMinor(origMinor, curScale, new BigDecimal(rateStr), baseScale);
                }

                String category = (idxCategory >= 0 && !getCell(row, idxCategory).trim().isEmpty())
                        ? unescapeFormulaPrefix(getCell(row, idxCategory)).trim() : "General";
                String concept = (idxConcept >= 0 && !getCell(row, idxConcept).trim().isEmpty())
                        ? unescapeFormulaPrefix(getCell(row, idxConcept)).trim() : "Importado CSV";
                String source = (idxSource >= 0 && !getCell(row, idxSource).trim().isEmpty())
                        ? unescapeFormulaPrefix(getCell(row, idxSource)).trim() : "CSV_IMPORT";

                Long acctId = defaultAccountId;
                if (idxAccount >= 0 && accountIdByLowerName != null) {
                    String acctName = unescapeFormulaPrefix(getCell(row, idxAccount)).trim().toLowerCase(Locale.ROOT);
                    if (accountIdByLowerName.containsKey(acctName)) {
                        acctId = accountIdByLowerName.get(acctName);
                    }
                }

                String rawId = idxId >= 0 ? unescapeFormulaPrefix(getCell(row, idxId)).trim() : "";
                String txUuid = (!rawId.isEmpty() && rawId.length() >= 8) ? rawId : UUID.randomUUID().toString();

                if (knownUuids.contains(txUuid) || seenBatchUuids.contains(txUuid)) {
                    exactDupes++;
                    continue;
                }

                Transaction tx = new Transaction(
                        txUuid, type, acctId, null, null,
                        origMinor, curCode, curScale,
                        baseMinor, baseCur, baseScale, rateStr,
                        category, concept, fullDateTime, monthYear,
                        0, source, null
                );

                String sig = buildProbableSignature(tx);
                seenBatchUuids.add(txUuid);
                if (knownSignatures.contains(sig) || seenBatchSigs.contains(sig)) {
                    probableDupes.add(tx);
                } else {
                    seenBatchSigs.add(sig);
                    validNew.add(tx);
                }
            } catch (Exception e) {
                errors.add("Fila " + lineNum + ": " + e.getMessage());
            }
        }

        return new CsvImportPlan(validNew, probableDupes, exactDupes, totalDataRows, errors);
    }

    public static String buildProbableSignature(Transaction t) {
        String dateIso = CsvExportUtils.extractIsoDate(t.date);
        String desc = t.description == null ? "" : t.description.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        String cur = t.currencyCode == null ? "" : t.currencyCode.trim().toUpperCase(Locale.US);
        String type = t.type == null ? "" : t.type.trim().toUpperCase(Locale.US);
        return dateIso + "|" + type + "|" + t.originalAmountMinor + "|" + cur + "|" + desc;
    }

    /**
     * Reverses OWASP CSV formula prefix (`'`) added by CsvExportUtils when cell starts with =,+,-,@.
     */
    public static String unescapeFormulaPrefix(String raw) {
        if (raw == null || raw.length() < 2) return raw == null ? "" : raw;
        if (raw.charAt(0) == '\'') {
            char second = raw.charAt(1);
            if (second == '=' || second == '+' || second == '-' || second == '@' || second == '\t' || second == '\r') {
                return raw.substring(1);
            }
        }
        return raw;
    }

    private static long parseCsvAmountPositive(String raw, int scale, MoneyUtils.DecimalConvention formConvention) {
        if (raw == null || raw.trim().isEmpty()) {
            throw new IllegalArgumentException("Monto vacío.");
        }
        String clean = raw.trim();
        // Argon's canonical CSV exports use dot-decimal plain format; try explicit form convention first, then canonical dot fallback
        try {
            return MoneyUtils.parseFormPositiveMajorToMinor(clean, scale, formConvention);
        } catch (IllegalArgumentException e) {
            if (formConvention != MoneyUtils.DecimalConvention.DOT_DECIMAL) {
                return MoneyUtils.parseFormPositiveMajorToMinor(clean, scale, MoneyUtils.DecimalConvention.DOT_DECIMAL);
            }
            throw e;
        }
    }

    private static String normalizeDateIso(String raw) {
        if (raw == null || raw.length() < 10) {
            throw new IllegalArgumentException("Fecha inválida '" + raw + "' (se espera AAAA-MM-DD).");
        }
        String iso = raw.substring(0, 10);
        RecurrenceCalendarUtils.parseYearMonthDay(iso); // Strict calendar check
        return iso;
    }

    private static String normalizeType(String rawUpper) {
        if ("EXPENSE".equals(rawUpper) || "GASTO".equals(rawUpper) || "EGRESO".equals(rawUpper)) {
            return Transaction.TYPE_EXPENSE;
        }
        if ("INCOME".equals(rawUpper) || "INGRESO".equals(rawUpper)) {
            return Transaction.TYPE_INCOME;
        }
        return null;
    }

    private static int findCol(Map<String, Integer> map, String... aliases) {
        for (String a : aliases) {
            Integer idx = map.get(a);
            if (idx != null) return idx;
        }
        return -1;
    }

    private static String getCell(List<String> row, int idx) {
        if (idx < 0 || idx >= row.size()) return "";
        String v = row.get(idx);
        return v != null ? v : "";
    }

    private static boolean isBlankRow(List<String> row) {
        for (String cell : row) {
            if (cell != null && !cell.trim().isEmpty()) return false;
        }
        return true;
    }
}
