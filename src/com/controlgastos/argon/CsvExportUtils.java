package com.controlgastos.argon;

import java.util.List;
import java.util.Map;

/**
 * Exportador CSV UTF-8 seguro (Fase 3 — v1.6.0).
 * - Columnas estables: id,fecha,tipo,cuenta,categoria,concepto,monto_original,moneda,monto_base,moneda_base,tasa,origen
 * - Fechas ISO (yyyy-MM-dd)
 * - Escape RFC 4180
 * - Mitigación de inyección de fórmulas (=, +, -, @, TAB, CR) al abrir en Excel / LibreOffice / Google Sheets.
 */
public final class CsvExportUtils {

    private CsvExportUtils() {}

    public static final String UTF8_BOM = "\uFEFF";
    public static final String CSV_HEADER =
            "id,fecha,tipo,cuenta,categoria,concepto,monto_original,moneda,monto_base,moneda_base,tasa,origen";

    /**
     * Genera el contenido CSV completo en UTF-8 (con BOM opcional para compatibilidad directa con Excel).
     */
    public static String exportTransactionsToCsv(List<Transaction> transactions,
                                                 Map<Long, String> accountNamesById,
                                                 boolean includeUtf8Bom) {
        StringBuilder sb = new StringBuilder();
        if (includeUtf8Bom) {
            sb.append(UTF8_BOM);
        }
        sb.append(CSV_HEADER).append("\r\n");

        if (transactions == null || transactions.isEmpty()) {
            return sb.toString();
        }

        for (Transaction tx : transactions) {
            if (tx == null) continue;
            String idVal = (tx.uuid != null && !tx.uuid.trim().isEmpty())
                    ? tx.uuid.trim()
                    : String.valueOf(tx.id);
            String isoDate = extractIsoDate(tx.date);
            String typeVal = tx.type == null ? "" : tx.type;
            String accountName = (tx.accountId != null && accountNamesById != null && accountNamesById.containsKey(tx.accountId))
                    ? accountNamesById.get(tx.accountId)
                    : "Cuenta Principal";
            String category = tx.category == null ? "" : tx.category;
            String description = tx.description == null ? "" : tx.description;

            String origAmt = MoneyUtils.formatMinorPlain(tx.originalAmountMinor, tx.currencyScale);
            String origCur = tx.currencyCode == null ? "" : tx.currencyCode;
            String baseAmt = MoneyUtils.formatMinorPlain(tx.baseAmountMinor, tx.baseCurrencyScale);
            String baseCur = tx.baseCurrencyCode == null ? "" : tx.baseCurrencyCode;
            String rate = (tx.exchangeRateDecimal == null || tx.exchangeRateDecimal.trim().isEmpty())
                    ? "1" : tx.exchangeRateDecimal.trim();
            String source = tx.source == null ? "" : tx.source;

            sb.append(escapeTextField(idVal)).append(',')
              .append(escapeNumericOrIsoField(isoDate)).append(',')
              .append(escapeTextField(typeVal)).append(',')
              .append(escapeTextField(accountName)).append(',')
              .append(escapeTextField(category)).append(',')
              .append(escapeTextField(description)).append(',')
              .append(escapeNumericOrIsoField(origAmt)).append(',')
              .append(escapeTextField(origCur)).append(',')
              .append(escapeNumericOrIsoField(baseAmt)).append(',')
              .append(escapeTextField(baseCur)).append(',')
              .append(escapeNumericOrIsoField(rate)).append(',')
              .append(escapeTextField(source))
              .append("\r\n");
        }

        return sb.toString();
    }

    /**
     * Normaliza fecha/timestamp a fecha civil ISO (yyyy-MM-dd).
     */
    public static String extractIsoDate(String rawDate) {
        if (rawDate == null) return "";
        String trimmed = rawDate.trim();
        if (trimmed.length() >= 10 && trimmed.charAt(4) == '-' && trimmed.charAt(7) == '-') {
            return trimmed.substring(0, 10);
        }
        return trimmed;
    }

    /**
     * Mitiga inyección de fórmulas en celdas de texto (OWASP CSV Injection)
     * prefijando con apóstrofo (') si el primer carácter es =, +, -, @, \t o \r,
     * y luego aplica escape RFC 4180.
     */
    public static String sanitizeFormulaInjection(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        char first = raw.charAt(0);
        if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
            return "'" + raw;
        }
        return raw;
    }

    public static String escapeTextField(String raw) {
        String safe = sanitizeFormulaInjection(raw == null ? "" : raw);
        return escapeRfc4180(safe);
    }

    public static String escapeNumericOrIsoField(String raw) {
        return escapeRfc4180(raw == null ? "" : raw);
    }

    public static String escapeRfc4180(String value) {
        if (value == null) return "";
        boolean needsQuotes = value.indexOf(',') >= 0
                || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0
                || value.indexOf('\r') >= 0;
        if (!needsQuotes) {
            return value;
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
