package com.controlgastos.argon;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class BackupManager {

    public static final int CURRENT_SCHEMA_VERSION = 3;
    public static final int MAX_BACKUP_BYTES = 15 * 1024 * 1024; // 15 MB DoS guard
    private static final String PRE_RESTORE_SNAPSHOT_FILE = "pre_restore_snapshot.json";

    public static final int MODE_REPLACE = 1;
    public static final int MODE_MERGE = 2;

    public static final class ValidatedBackupPlan {
        public int schemaVersion;
        public String exportedAt;
        public boolean isEmptyBackup;
        public Map<String, String> settings = new HashMap<>();
        public List<CurrencyItem> currencies = new ArrayList<>();
        public List<Transaction> transactions = new ArrayList<>();
        public List<FixedTransaction> fixedTransactions = new ArrayList<>();
        public List<RecurringOccurrence> occurrences = new ArrayList<>();
        public List<ReminderItem> reminders = new ArrayList<>();
        public Map<Long, Long> oldFixedIdOrder = new HashMap<>();
        public List<Long> serializedFixedIds = new ArrayList<>();

        public int exactUuidDuplicatesCount = 0;
        public int possibleLegacyMatchesCount = 0;
        public Set<Integer> legacyDuplicateIndices = new HashSet<>();
    }

    public static boolean isEncryptedBackup(String rawJson) {
        if (rawJson == null) return false;
        String trimmed = rawJson.trim();
        if (!trimmed.startsWith("{")) return false;
        try {
            JSONObject obj = new JSONObject(trimmed);
            return obj.optBoolean("encrypted", false);
        } catch (Exception e) {
            return false;
        }
    }

    public static String createBackupJson(Context context) throws Exception {
        return createBackupJson(context, null);
    }

    public static String createBackupJson(Context context, char[] optionalPassword) throws Exception {
        DatabaseHelper db = DatabaseHelper.getInstance(context);

        JSONObject root = new JSONObject();
        root.put("app", "Control de gastos");
        root.put("app_package", "com.controlgastos.argon");
        root.put("schema_version", CURRENT_SCHEMA_VERSION);
        root.put("backup_version", CURRENT_SCHEMA_VERSION);
        root.put("exported_at", DatabaseHelper.getCurrentDateTime());

        // 1. Settings
        JSONObject settingsObj = new JSONObject();
        Map<String, String> settingsMap = db.getAllSettings();
        for (Map.Entry<String, String> entry : settingsMap.entrySet()) {
            settingsObj.put(entry.getKey(), entry.getValue());
        }
        root.put("settings", settingsObj);

        // 2. Currencies
        JSONArray curArray = new JSONArray();
        List<CurrencyItem> currencies = db.getAllCurrencies();
        for (CurrencyItem c : currencies) {
            JSONObject obj = new JSONObject();
            obj.put("code", c.code);
            obj.put("symbol", c.symbol);
            obj.put("name", c.name);
            obj.put("scale", c.scale);
            obj.put("rate_decimal", c.rateDecimal);
            obj.put("exchange_rate", c.getRateBigDecimal().doubleValue());
            obj.put("updated_at", c.updatedAt != null ? c.updatedAt : "");
            obj.put("is_default", c.isDefault);
            curArray.put(obj);
        }
        root.put("currencies", curArray);

        // 3. Transactions (oldest first for natural chronological order)
        JSONArray txArray = new JSONArray();
        List<Transaction> txList = db.getTransactions(null, null, 0);
        for (int i = txList.size() - 1; i >= 0; i--) {
            Transaction t = txList.get(i);
            JSONObject obj = new JSONObject();
            obj.put("uuid", t.uuid);
            obj.put("type", t.type);
            obj.put("original_amount_minor", t.originalAmountMinor);
            obj.put("currency_code", t.currencyCode);
            obj.put("currency_scale", t.currencyScale);
            obj.put("base_amount_minor", t.baseAmountMinor);
            obj.put("base_currency_code", t.baseCurrencyCode);
            obj.put("base_currency_scale", t.baseCurrencyScale);
            obj.put("exchange_rate_decimal", t.exchangeRateDecimal);
            // Backwards-readable informational major fields
            obj.put("amount", MoneyUtils.minorToMajor(t.baseAmountMinor, t.baseCurrencyScale).doubleValue());
            obj.put("original_amount", MoneyUtils.minorToMajor(t.originalAmountMinor, t.currencyScale).doubleValue());
            obj.put("category", t.category != null ? t.category : "General");
            obj.put("description", t.description != null ? t.description : "");
            obj.put("date", t.date);
            obj.put("month_year", t.monthYear);
            obj.put("is_fixed", t.isFixed);
            obj.put("source", t.source != null ? t.source : "MANUAL");
            txArray.put(obj);
        }
        root.put("transactions", txArray);

        // 4. Fixed Transactions
        JSONArray fixedArray = new JSONArray();
        List<FixedTransaction> fixedList = db.getAllFixed();
        for (int i = fixedList.size() - 1; i >= 0; i--) {
            FixedTransaction ft = fixedList.get(i);
            JSONObject obj = new JSONObject();
            obj.put("id", ft.id);
            obj.put("uuid", ft.uuid);
            obj.put("title", ft.title);
            obj.put("type", ft.type);
            obj.put("amount_minor", ft.amountMinor);
            obj.put("amount", MoneyUtils.minorToMajor(ft.amountMinor, ft.currencyScale).doubleValue());
            obj.put("currency_code", ft.currencyCode);
            obj.put("currency_scale", ft.currencyScale);
            obj.put("category", ft.category != null ? ft.category : "Fijo Mensual");
            obj.put("day_of_month", ft.dayOfMonth);
            obj.put("is_active", ft.isActive);
            obj.put("start_date", ft.startDate != null ? ft.startDate : "");
            obj.put("frequency", ft.frequency != null ? ft.frequency : "MONTHLY");
            obj.put("last_applied_month", ft.lastAppliedMonth != null ? ft.lastAppliedMonth : "");
            fixedArray.put(obj);
        }
        root.put("fixed_transactions", fixedArray);

        // 5. Recurring Occurrences
        JSONArray occArray = new JSONArray();
        List<RecurringOccurrence> occList = db.getAllOccurrences();
        for (RecurringOccurrence ro : occList) {
            JSONObject obj = new JSONObject();
            obj.put("recurring_id", ro.recurringId);
            obj.put("period_key", ro.periodKey);
            obj.put("scheduled_date", ro.scheduledDate);
            obj.put("effective_date", ro.effectiveDate);
            obj.put("created_at", ro.createdAt);
            obj.put("transaction_uuid", ro.transactionUuid);
            obj.put("status", ro.status);
            occArray.put(obj);
        }
        root.put("recurring_occurrences", occArray);

        // 6. Reminders
        JSONArray remArray = new JSONArray();
        List<ReminderItem> remList = db.getAllReminders();
        for (ReminderItem r : remList) {
            JSONObject obj = new JSONObject();
            obj.put("uuid", r.uuid);
            obj.put("title", r.title);
            obj.put("amount_minor", r.amountMinor);
            obj.put("amount", MoneyUtils.minorToMajor(r.amountMinor, r.currencyScale).doubleValue());
            obj.put("currency_code", r.currencyCode);
            obj.put("currency_scale", r.currencyScale);
            obj.put("due_date", r.dueDate);
            obj.put("due_time", r.dueTime);
            obj.put("is_paid", r.isPaid);
            obj.put("notify_enabled", r.notifyEnabled);
            obj.put("recurring_monthly", r.recurringMonthly);
            remArray.put(obj);
        }
        root.put("reminders", remArray);

        String plainJson = root.toString(2);
        if (optionalPassword != null && optionalPassword.length > 0) {
            BackupCrypto.EncryptedPayload enc = BackupCrypto.encrypt(plainJson, optionalPassword);
            JSONObject env = new JSONObject();
            env.put("app", "Control de gastos");
            env.put("encrypted", true);
            env.put("crypto_version", enc.version);
            env.put("kdf", "PBKDF2-HMAC-SHA256");
            env.put("iterations", enc.iterations);
            env.put("cipher", "AES-256-GCM");
            env.put("salt_b64", BackupCrypto.toBase64(enc.salt));
            env.put("iv_b64", BackupCrypto.toBase64(enc.iv));
            env.put("ciphertext_b64", BackupCrypto.toBase64(enc.ciphertext));
            return env.toString(2);
        }

        return plainJson;
    }

    public static String decryptBackupIfNeeded(String rawContent, char[] password) throws Exception {
        if (rawContent == null || rawContent.trim().isEmpty()) {
            throw new IllegalArgumentException("El archivo de respaldo está vacío.");
        }
        if (rawContent.length() > MAX_BACKUP_BYTES) {
            throw new IllegalArgumentException("El archivo excede el tamaño máximo permitido (15 MB).");
        }
        String trimmed = rawContent.trim();
        if (!trimmed.startsWith("{")) {
            throw new IllegalArgumentException("Formato JSON inválido: el archivo no comienza con '{'.");
        }
        JSONObject env = new JSONObject(trimmed);
        if (!env.optBoolean("encrypted", false)) {
            return trimmed;
        }
        if (password == null || password.length == 0) {
            throw new GeneralSecurityException("Este respaldo está cifrado. Ingresa la contraseña para continuar.");
        }
        int ver = env.optInt("crypto_version", 1);
        int iter = env.optInt("iterations", BackupCrypto.PBKDF2_ITERATIONS);
        byte[] salt = BackupCrypto.fromBase64(env.getString("salt_b64"));
        byte[] iv = BackupCrypto.fromBase64(env.getString("iv_b64"));
        byte[] ct = BackupCrypto.fromBase64(env.getString("ciphertext_b64"));
        try {
            return BackupCrypto.decrypt(new BackupCrypto.EncryptedPayload(ver, iter, salt, iv, ct), password);
        } catch (GeneralSecurityException gse) {
            throw new GeneralSecurityException("Contraseña incorrecta o archivo cifrado dañado.");
        }
    }

    /**
     * Full pre-flight validation BEFORE touching SQLite or cancelling any alarms.
     * Rejects malformed types, invalid dates, negative/zero transaction amounts, or invalid scales/rates.
     */
    public static ValidatedBackupPlan validateAndPreparePlan(Context context, String decryptedJson) throws Exception {
        if (decryptedJson == null || decryptedJson.trim().isEmpty()) {
            throw new IllegalArgumentException("El contenido del respaldo está vacío.");
        }
        if (decryptedJson.length() > MAX_BACKUP_BYTES) {
            throw new IllegalArgumentException("El respaldo excede el tamaño máximo permitido.");
        }

        JSONObject root = new JSONObject(decryptedJson.trim());
        if (!root.has("transactions") && !root.has("fixed_transactions")
                && !root.has("reminders") && !root.has("settings") && !root.has("currencies")) {
            throw new IllegalArgumentException("El archivo JSON no contiene secciones válidas de respaldo.");
        }

        int schemaVer = root.optInt("schema_version", root.optInt("backup_version", 1));
        if (schemaVer < 1 || schemaVer > 10) {
            throw new IllegalArgumentException("Versión de esquema de respaldo no compatible: " + schemaVer);
        }

        DatabaseHelper db = DatabaseHelper.getInstance(context);
        CurrencyItem currentBase = db.getDefaultCurrency();

        ValidatedBackupPlan plan = new ValidatedBackupPlan();
        plan.schemaVersion = schemaVer;
        plan.exportedAt = root.optString("exported_at", "");

        // 1. Validate Settings
        if (root.has("settings")) {
            JSONObject settingsObj = root.getJSONObject("settings");
            Iterator<String> keys = settingsObj.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                if (k == null || k.trim().isEmpty()) continue;
                plan.settings.put(k, settingsObj.optString(k, ""));
            }
        }

        // 2. Validate Currencies
        Map<String, Integer> scaleByCode = new HashMap<>();
        for (CurrencyItem existingCur : db.getAllCurrencies()) {
            scaleByCode.put(existingCur.code.toUpperCase(Locale.US), existingCur.scale);
        }
        String backupDefaultCurrencyCode = currentBase.code;
        int backupDefaultCurrencyScale = currentBase.scale;

        if (root.has("currencies")) {
            JSONArray curArray = root.getJSONArray("currencies");
            int defaultCount = 0;
            for (int i = 0; i < curArray.length(); i++) {
                JSONObject obj = curArray.getJSONObject(i);
                String code = obj.getString("code").trim().toUpperCase(Locale.US);
                if (code.length() < 2 || code.length() > 6) {
                    throw new IllegalArgumentException("Código de moneda inválido en respaldo: " + code);
                }
                String symbol = obj.optString("symbol", "$").trim();
                String name = obj.optString("name", code).trim();
                int scale = obj.has("scale") ? obj.getInt("scale") : MoneyUtils.getDefaultScaleForCurrency(code);
                if (scale < 0 || scale > 4) {
                    throw new IllegalArgumentException("Escala inválida para moneda " + code + ": " + scale);
                }
                int isDef = obj.optInt("is_default", 0) == 1 ? 1 : 0;
                String rateStr;
                if (isDef == 1) {
                    rateStr = "1";
                    defaultCount++;
                    backupDefaultCurrencyCode = code;
                    backupDefaultCurrencyScale = scale;
                } else if (obj.has("rate_decimal")) {
                    BigDecimal rbd = MoneyUtils.parsePositiveRate(obj.getString("rate_decimal"));
                    rateStr = MoneyUtils.normalizeRateString(rbd);
                } else {
                    double legacyRate = obj.optDouble("exchange_rate", 1.0);
                    if (Double.isNaN(legacyRate) || Double.isInfinite(legacyRate) || legacyRate <= 0) {
                        throw new IllegalArgumentException("Tasa inválida en moneda " + code);
                    }
                    rateStr = MoneyUtils.normalizeRateString(new BigDecimal(String.format(Locale.US, "%.6f", legacyRate)));
                }
                String updatedAt = obj.optString("updated_at", "Importado de respaldo");
                scaleByCode.put(code, scale);
                plan.currencies.add(new CurrencyItem(code, symbol, name, scale, rateStr, updatedAt, isDef));
            }
            if (!plan.currencies.isEmpty() && defaultCount == 0) {
                plan.currencies.get(0).isDefault = 1;
                plan.currencies.get(0).rateDecimal = "1";
                backupDefaultCurrencyCode = plan.currencies.get(0).code;
                backupDefaultCurrencyScale = plan.currencies.get(0).scale;
            }
        }

        // Prepare existing UUIDs and legacy signatures for deduplication analysis
        Set<String> existingUuids = db.getAllTransactionUuids();
        Set<String> existingLegacySignatures = new HashSet<>();
        for (Transaction existingTx : db.getTransactions(null, null, 0)) {
            existingLegacySignatures.add(buildLegacySignature(existingTx));
        }

        // 3. Validate Transactions
        if (root.has("transactions")) {
            JSONArray txArray = root.getJSONArray("transactions");
            Set<String> seenBackupUuids = new HashSet<>();

            for (int i = 0; i < txArray.length(); i++) {
                JSONObject obj = txArray.getJSONObject(i);
                String type = obj.getString("type").trim().toUpperCase(Locale.US);
                if (!Transaction.TYPE_EXPENSE.equals(type) && !Transaction.TYPE_INCOME.equals(type)) {
                    throw new IllegalArgumentException("Tipo de transacción inválido en índice " + i + ": " + type);
                }

                String date = obj.getString("date").trim();
                if (date.length() < 10) {
                    throw new IllegalArgumentException("Fecha inválida en transacción #" + (i + 1) + ": " + date);
                }
                RecurrenceCalendarUtils.parseYearMonthDay(date.substring(0, 10));

                String monthYear = obj.optString("month_year", date.substring(0, 7)).trim();
                RecurrenceCalendarUtils.parseYearMonth(monthYear);

                String curCode = obj.optString("currency_code", backupDefaultCurrencyCode).trim().toUpperCase(Locale.US);
                int curScale = obj.has("currency_scale")
                        ? obj.getInt("currency_scale")
                        : (scaleByCode.containsKey(curCode) ? scaleByCode.get(curCode) : MoneyUtils.getDefaultScaleForCurrency(curCode));
                if (curScale < 0 || curScale > 4) {
                    throw new IllegalArgumentException("Escala de moneda inválida en transacción #" + (i + 1));
                }

                String baseCode = obj.optString("base_currency_code", backupDefaultCurrencyCode).trim().toUpperCase(Locale.US);
                int baseScale = obj.has("base_currency_scale")
                        ? obj.getInt("base_currency_scale")
                        : (scaleByCode.containsKey(baseCode) ? scaleByCode.get(baseCode) : backupDefaultCurrencyScale);

                long origMinor;
                long baseMinor;
                String rateDec;

                if (obj.has("original_amount_minor") && obj.has("base_amount_minor")) {
                    origMinor = obj.getLong("original_amount_minor");
                    baseMinor = obj.getLong("base_amount_minor");
                    rateDec = obj.optString("exchange_rate_decimal", "1");
                    MoneyUtils.parsePositiveRate(rateDec);
                } else {
                    // Legacy v1 / v2 backup conversion
                    if (!obj.has("amount")) {
                        throw new IllegalArgumentException("Falta campo 'amount' en transacción #" + (i + 1));
                    }
                    double legacyBase = obj.getDouble("amount");
                    double legacyOrig = obj.optDouble("original_amount", legacyBase);
                    double legacyRate = obj.optDouble("exchange_rate", 1.0);
                    if (Double.isNaN(legacyBase) || legacyBase <= 0 || Double.isNaN(legacyOrig) || legacyOrig <= 0) {
                        throw new IllegalArgumentException("Importe inválido o no positivo en transacción #" + (i + 1));
                    }
                    baseMinor = MoneyUtils.legacyDoubleToMinor(legacyBase, baseScale);
                    origMinor = MoneyUtils.legacyDoubleToMinor(legacyOrig, curScale);
                    rateDec = (legacyRate > 0 && !curCode.equalsIgnoreCase(baseCode))
                            ? MoneyUtils.normalizeRateString(new BigDecimal(String.format(Locale.US, "%.6f", legacyRate)))
                            : "1";
                }

                if (origMinor <= 0 || baseMinor <= 0) {
                    throw new IllegalArgumentException("Los importes deben ser mayores que cero (transacción #" + (i + 1) + ").");
                }

                boolean hasExplicitUuid = obj.has("uuid") && !obj.optString("uuid", "").trim().isEmpty();
                String uuid = hasExplicitUuid ? obj.getString("uuid").trim() : UUID.randomUUID().toString();
                if (seenBackupUuids.contains(uuid)) {
                    uuid = UUID.randomUUID().toString();
                }
                seenBackupUuids.add(uuid);

                String category = obj.optString("category", "General").trim();
                String description = obj.optString("description", "");
                String source = obj.optString("source", "MANUAL").trim();
                if ("GOOGLE_WALLET".equalsIgnoreCase(source) && "Google Wallet".equalsIgnoreCase(category)) {
                    category = NotificationIdempotencyUtils.inferFinancialCategory(description, "Compras");
                }
                int isFixed = obj.optInt("is_fixed", 0) == 1 ? 1 : 0;

                Transaction t = new Transaction(
                        uuid, type,
                        origMinor, curCode, curScale,
                        baseMinor, baseCode, baseScale,
                        rateDec, category, description, date, monthYear, isFixed, source, null
                );

                if (hasExplicitUuid && existingUuids.contains(uuid)) {
                    plan.exactUuidDuplicatesCount++;
                } else if (!hasExplicitUuid && existingLegacySignatures.contains(buildLegacySignature(t))) {
                    plan.possibleLegacyMatchesCount++;
                    plan.legacyDuplicateIndices.add(plan.transactions.size());
                }

                plan.transactions.add(t);
            }
        }

        // 4. Validate Fixed Transactions
        if (root.has("fixed_transactions")) {
            JSONArray fixedArray = root.getJSONArray("fixed_transactions");
            for (int i = 0; i < fixedArray.length(); i++) {
                JSONObject obj = fixedArray.getJSONObject(i);
                String title = obj.getString("title").trim();
                if (title.isEmpty()) {
                    throw new IllegalArgumentException("Título vacío en movimiento fijo #" + (i + 1));
                }
                String type = obj.getString("type").trim().toUpperCase(Locale.US);
                if (!Transaction.TYPE_EXPENSE.equals(type) && !Transaction.TYPE_INCOME.equals(type)) {
                    throw new IllegalArgumentException("Tipo inválido en movimiento fijo #" + (i + 1));
                }
                String curCode = obj.optString("currency_code", backupDefaultCurrencyCode).trim().toUpperCase(Locale.US);
                int curScale = obj.has("currency_scale")
                        ? obj.getInt("currency_scale")
                        : (scaleByCode.containsKey(curCode) ? scaleByCode.get(curCode) : MoneyUtils.getDefaultScaleForCurrency(curCode));

                long amtMinor;
                if (obj.has("amount_minor")) {
                    amtMinor = obj.getLong("amount_minor");
                } else {
                    double legacyAmt = obj.getDouble("amount");
                    if (Double.isNaN(legacyAmt) || legacyAmt <= 0) {
                        throw new IllegalArgumentException("Monto inválido en fijo #" + (i + 1));
                    }
                    amtMinor = MoneyUtils.legacyDoubleToMinor(legacyAmt, curScale);
                }
                if (amtMinor <= 0) {
                    throw new IllegalArgumentException("El monto fijo debe ser mayor que cero (#" + (i + 1) + ").");
                }

                int day = obj.optInt("day_of_month", 1);
                if (day < 1 || day > 31) {
                    throw new IllegalArgumentException("Día del mes fuera de rango (1..31) en fijo #" + (i + 1));
                }

                FixedTransaction ft = new FixedTransaction();
                ft.uuid = obj.has("uuid") && !obj.optString("uuid").trim().isEmpty()
                        ? obj.getString("uuid").trim() : UUID.randomUUID().toString();
                ft.title = title;
                ft.type = type;
                ft.amountMinor = amtMinor;
                ft.currencyCode = curCode;
                ft.currencyScale = curScale;
                ft.category = obj.optString("category", "Fijo Mensual");
                ft.dayOfMonth = day;
                ft.isActive = obj.optInt("is_active", 1);
                ft.startDate = obj.optString("start_date", DatabaseHelper.getTodayDatePrefix());
                ft.frequency = obj.optString("frequency", "MONTHLY");
                ft.lastAppliedMonth = obj.optString("last_applied_month", "");
                if (!ft.lastAppliedMonth.isEmpty()) {
                    RecurrenceCalendarUtils.parseYearMonth(ft.lastAppliedMonth);
                }

                long oldId = obj.optLong("id", -(i + 1));
                plan.serializedFixedIds.add(oldId);
                plan.fixedTransactions.add(ft);
            }
        }

        // 5. Validate Recurring Occurrences (if present)
        if (root.has("recurring_occurrences")) {
            JSONArray occArray = root.getJSONArray("recurring_occurrences");
            for (int i = 0; i < occArray.length(); i++) {
                JSONObject obj = occArray.getJSONObject(i);
                RecurringOccurrence ro = new RecurringOccurrence();
                ro.recurringId = obj.getLong("recurring_id");
                ro.periodKey = obj.getString("period_key").trim();
                RecurrenceCalendarUtils.parseYearMonth(ro.periodKey);
                ro.scheduledDate = obj.getString("scheduled_date").trim();
                RecurrenceCalendarUtils.parseYearMonthDay(ro.scheduledDate);
                ro.effectiveDate = obj.optString("effective_date", ro.scheduledDate).trim();
                ro.createdAt = obj.optString("created_at", DatabaseHelper.getCurrentDateTime());
                ro.transactionUuid = obj.optString("transaction_uuid", UUID.randomUUID().toString());
                ro.status = obj.optString("status", "APPLIED");
                plan.occurrences.add(ro);
            }
        }

        // 6. Validate Reminders
        if (root.has("reminders")) {
            JSONArray remArray = root.getJSONArray("reminders");
            for (int i = 0; i < remArray.length(); i++) {
                JSONObject obj = remArray.getJSONObject(i);
                String title = obj.getString("title").trim();
                if (title.isEmpty()) {
                    throw new IllegalArgumentException("Título vacío en recordatorio #" + (i + 1));
                }
                String dueDate = obj.getString("due_date").trim();
                RecurrenceCalendarUtils.parseYearMonthDay(dueDate);
                String dueTime = obj.optString("due_time", "09:00").trim();
                validateHourMinute(dueTime);

                String curCode = obj.optString("currency_code", backupDefaultCurrencyCode).trim().toUpperCase(Locale.US);
                int curScale = obj.has("currency_scale")
                        ? obj.getInt("currency_scale")
                        : (scaleByCode.containsKey(curCode) ? scaleByCode.get(curCode) : MoneyUtils.getDefaultScaleForCurrency(curCode));

                long amtMinor;
                if (obj.has("amount_minor")) {
                    amtMinor = obj.getLong("amount_minor");
                } else {
                    double legacyAmt = obj.optDouble("amount", 0);
                    if (Double.isNaN(legacyAmt) || legacyAmt < 0) {
                        throw new IllegalArgumentException("Monto negativo o inválido en recordatorio #" + (i + 1));
                    }
                    amtMinor = MoneyUtils.legacyDoubleToMinor(legacyAmt, curScale);
                }
                if (amtMinor < 0) {
                    throw new IllegalArgumentException("Monto negativo en recordatorio #" + (i + 1));
                }

                ReminderItem r = new ReminderItem();
                r.uuid = obj.has("uuid") && !obj.optString("uuid").trim().isEmpty()
                        ? obj.getString("uuid").trim() : UUID.randomUUID().toString();
                r.title = title;
                r.amountMinor = amtMinor;
                r.currencyCode = curCode;
                r.currencyScale = curScale;
                r.dueDate = dueDate;
                r.dueTime = dueTime;
                r.isPaid = obj.optInt("is_paid", 0) == 1 ? 1 : 0;
                r.notifyEnabled = obj.optInt("notify_enabled", 1) == 1 ? 1 : 0;
                r.recurringMonthly = obj.optInt("recurring_monthly", 0) == 1 ? 1 : 0;
                plan.reminders.add(r);
            }
        }

        plan.isEmptyBackup = plan.transactions.isEmpty()
                && plan.fixedTransactions.isEmpty()
                && plan.reminders.isEmpty();

        return plan;
    }

    private static void validateHourMinute(String hhmm) {
        if (hhmm == null || !hhmm.matches("^([01]?[0-9]|2[0-3]):[0-5][0-9]$")) {
            throw new IllegalArgumentException("Hora inválida (se esperaba HH:MM): " + hhmm);
        }
    }

    private static String buildLegacySignature(Transaction t) {
        return t.type + "|" + t.date + "|" + t.originalAmountMinor + "|" + t.currencyCode + "|"
                + (t.description != null ? t.description.trim().toLowerCase(Locale.US) : "");
    }

    /**
     * Saves an automatic private pre-restore snapshot inside context.getFilesDir()
     * so the user can revert an accidental restore.
     */
    public static void savePreRestoreSnapshot(Context context) {
        try {
            String currentJson = createBackupJson(context, null);
            File snap = new File(context.getFilesDir(), PRE_RESTORE_SNAPSHOT_FILE);
            FileOutputStream fos = new FileOutputStream(snap);
            try {
                fos.write(currentJson.getBytes(StandardCharsets.UTF_8));
                fos.flush();
            } finally {
                fos.close();
            }
        } catch (Exception ignored) {}
    }

    public static boolean hasPreRestoreSnapshot(Context context) {
        File snap = new File(context.getFilesDir(), PRE_RESTORE_SNAPSHOT_FILE);
        return snap.exists() && snap.length() > 10;
    }

    public static String revertLastRestore(Context context) throws Exception {
        File snap = new File(context.getFilesDir(), PRE_RESTORE_SNAPSHOT_FILE);
        if (!snap.exists()) {
            throw new IllegalStateException("No existe una copia previa automática para revertir.");
        }
        StringBuilder sb = new StringBuilder();
        BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(snap), StandardCharsets.UTF_8));
        try {
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append('\n');
            }
        } finally {
            reader.close();
        }
        ValidatedBackupPlan plan = validateAndPreparePlan(context, sb.toString());
        return executeValidatedPlanAtomic(context, plan, MODE_REPLACE, false, false);
    }

    /**
     * Executes a previously validated backup plan inside a SINGLE SQLite transaction.
     * - If any SQL operation fails, 100% of changes roll back and existing alarms remain untouched!
     * - Alarms are cancelled and rescheduled ONLY AFTER SQLite commit succeeds.
     */
    public static String executeValidatedPlanAtomic(
            Context context,
            ValidatedBackupPlan plan,
            int mode,
            boolean skipLegacyPossibleMatches,
            boolean saveSnapshotBefore) throws Exception {

        DatabaseHelper dbHelper = DatabaseHelper.getInstance(context);

        if (saveSnapshotBefore) {
            savePreRestoreSnapshot(context);
        }

        // Collect existing reminder IDs BEFORE transaction so we can cancel them ONLY AFTER commit!
        List<ReminderItem> previousReminders = (mode == MODE_REPLACE)
                ? dbHelper.getAllReminders() : new ArrayList<ReminderItem>();

        SQLiteDatabase db = dbHelper.getWritableDatabase();
        int insertedTx = 0;
        int skippedDuplicateTx = 0;
        int insertedFixed = 0;
        int insertedRem = 0;
        int insertedCur = 0;

        Set<String> existingTxUuids = (mode == MODE_MERGE) ? dbHelper.getAllTransactionUuids() : new HashSet<String>();
        Set<String> existingFixedUuids = getExistingUuids(db, DatabaseHelper.TABLE_FIXED);
        Set<String> existingRemUuids = getExistingUuids(db, DatabaseHelper.TABLE_REMINDERS);

        db.beginTransaction();
        try {
            if (mode == MODE_REPLACE) {
                db.delete(DatabaseHelper.TABLE_TRANSACTIONS, null, null);
                db.delete(DatabaseHelper.TABLE_OCCURRENCES, null, null);
                db.delete(DatabaseHelper.TABLE_FIXED, null, null);
                db.delete(DatabaseHelper.TABLE_REMINDERS, null, null);
                if (!plan.currencies.isEmpty()) {
                    db.delete(DatabaseHelper.TABLE_CURRENCIES, null, null);
                }
            }

            // 1. Currencies
            for (CurrencyItem c : plan.currencies) {
                if (mode == MODE_MERGE) {
                    // In MERGE mode, do not overwrite user's active default currency
                    CurrencyItem cCopy = new CurrencyItem(c.code, c.symbol, c.name, c.scale, c.rateDecimal, c.updatedAt, 0);
                    if (dbHelper.getCurrencyByCode(cCopy.code) == null) {
                        dbHelper.insertOrUpdateCurrencyInTx(db, cCopy);
                        insertedCur++;
                    }
                } else {
                    dbHelper.insertOrUpdateCurrencyInTx(db, c);
                    insertedCur++;
                }
            }

            // 2. Settings
            for (Map.Entry<String, String> entry : plan.settings.entrySet()) {
                if (mode == MODE_REPLACE || !"initial_currency_configured".equals(entry.getKey())) {
                    dbHelper.setSettingInTx(db, entry.getKey(), entry.getValue());
                }
            }
            // Migrate legacy limit if v1/v2 backup lacked monthly_expense_limit_minor
            if (!plan.settings.containsKey("monthly_expense_limit_minor") && plan.settings.containsKey("monthly_expense_limit")) {
                try {
                    double lim = Double.parseDouble(plan.settings.get("monthly_expense_limit"));
                    if (lim > 0) {
                        int defScale = 2;
                        for (CurrencyItem ci : plan.currencies) {
                            if (ci.isDefault == 1) { defScale = ci.scale; break; }
                        }
                        long limMinor = MoneyUtils.legacyDoubleToMinor(lim, defScale);
                        dbHelper.setSettingInTx(db, "monthly_expense_limit_minor", String.valueOf(limMinor));
                    }
                } catch (Exception ignored) {}
            }
            dbHelper.setSettingInTx(db, "initial_currency_configured", "1");

            // 3. Fixed Transactions + Map old IDs to new IDs for occurrences
            Map<Long, Long> oldToNewFixedId = new HashMap<>();
            for (int i = 0; i < plan.fixedTransactions.size(); i++) {
                FixedTransaction ft = plan.fixedTransactions.get(i);
                long oldId = plan.serializedFixedIds.get(i);
                if (mode == MODE_MERGE && existingFixedUuids.contains(ft.uuid)) {
                    continue;
                }
                long newId = dbHelper.insertFixedInTx(db, ft);
                oldToNewFixedId.put(oldId, newId);
                insertedFixed++;
            }

            // 4. Recurring Occurrences
            for (RecurringOccurrence ro : plan.occurrences) {
                Long mappedRecurringId = oldToNewFixedId.get(ro.recurringId);
                if (mappedRecurringId == null) continue;
                android.content.ContentValues ocv = new android.content.ContentValues();
                ocv.put("recurring_id", mappedRecurringId);
                ocv.put("period_key", ro.periodKey);
                ocv.put("scheduled_date", ro.scheduledDate);
                ocv.put("effective_date", ro.effectiveDate);
                ocv.put("created_at", ro.createdAt);
                ocv.put("transaction_uuid", ro.transactionUuid);
                ocv.put("status", ro.status);
                db.insertWithOnConflict(DatabaseHelper.TABLE_OCCURRENCES, null, ocv, SQLiteDatabase.CONFLICT_IGNORE);
            }

            // 5. Transactions
            for (int i = 0; i < plan.transactions.size(); i++) {
                Transaction t = plan.transactions.get(i);
                if (mode == MODE_MERGE) {
                    if (existingTxUuids.contains(t.uuid)) {
                        skippedDuplicateTx++;
                        continue;
                    }
                    if (skipLegacyPossibleMatches && plan.legacyDuplicateIndices.contains(i)) {
                        skippedDuplicateTx++;
                        continue;
                    }
                }
                dbHelper.insertTransactionInTx(db, t);
                insertedTx++;
            }

            // 6. Reminders
            for (ReminderItem r : plan.reminders) {
                if (mode == MODE_MERGE && existingRemUuids.contains(r.uuid)) {
                    continue;
                }
                dbHelper.insertReminderInTx(db, r);
                insertedRem++;
            }

            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }

        // ONLY AFTER SQLite commit succeeds: reconcile alarms safely!
        for (ReminderItem oldRem : previousReminders) {
            try {
                ReminderManager.cancelReminder(context, oldRem.id);
            } catch (Exception ignored) {}
        }
        try {
            ReminderManager.rescheduleAll(context);
        } catch (Exception ignored) {}

        StringBuilder msg = new StringBuilder();
        msg.append(mode == MODE_REPLACE ? "Reemplazo completado: " : "Combinación completada: ")
           .append(insertedTx).append(" movimientos, ")
           .append(insertedFixed).append(" fijos, ")
           .append(insertedRem).append(" recordatorios");
        if (insertedCur > 0) {
            msg.append(", ").append(insertedCur).append(" monedas");
        }
        if (skippedDuplicateTx > 0) {
            msg.append(" (").append(skippedDuplicateTx).append(" duplicados omitidos)");
        }
        msg.append(".");
        return msg.toString();
    }

    private static Set<String> getExistingUuids(SQLiteDatabase db, String table) {
        Set<String> set = new HashSet<>();
        Cursor c = db.rawQuery("SELECT uuid FROM " + table, null);
        if (c != null) {
            try {
                while (c.moveToNext()) {
                    String u = c.getString(0);
                    if (u != null) set.add(u);
                }
            } finally {
                c.close();
            }
        }
        return set;
    }
}
