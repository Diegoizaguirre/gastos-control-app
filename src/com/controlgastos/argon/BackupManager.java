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

    public static final int CURRENT_SCHEMA_VERSION = 7;
    public static final int MAX_BACKUP_BYTES = 15 * 1024 * 1024; // 15 MB DoS guard
    private static final String PRE_RESTORE_SNAPSHOT_FILE = "pre_restore_snapshot.json";

    public static final int MODE_REPLACE = 1;
    public static final int MODE_MERGE = 2;

    public static final class ValidatedBackupPlan {
        public int schemaVersion;
        public String exportedAt;
        public boolean isEmptyBackup;
        public Map<String, String> settings = new HashMap<>();
        public Set<String> petRewardEventKeys = new HashSet<>();
        public List<CurrencyItem> currencies = new ArrayList<>();
        public List<AccountItem> accounts = new ArrayList<>();
        public List<Long> serializedAccountIds = new ArrayList<>();
        public List<CategoryItem> categories = new ArrayList<>();
        public List<Long> serializedCategoryIds = new ArrayList<>();
        public List<TransferItem> transfers = new ArrayList<>();
        public List<Long> serializedTransferIds = new ArrayList<>();
        public List<MerchantRuleItem> merchantRules = new ArrayList<>();
        public List<CategoryBudgetItem> categoryBudgets = new ArrayList<>();
        public List<SavingsGoalItem> savingsGoals = new ArrayList<>();
        public List<Long> serializedGoalIds = new ArrayList<>();
        public List<GoalContributionItem> goalContributions = new ArrayList<>();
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

        // 2b. Accounts & Credit Cards
        JSONArray acctArray = new JSONArray();
        for (AccountItem a : db.getAllAccounts(true)) {
            JSONObject obj = new JSONObject();
            obj.put("id", a.id);
            obj.put("uuid", a.uuid);
            obj.put("name", a.name);
            obj.put("type", a.type);
            obj.put("currency_code", a.currencyCode);
            obj.put("currency_scale", a.currencyScale);
            obj.put("initial_balance_minor", a.initialBalanceMinor);
            obj.put("credit_limit_minor", a.creditLimitMinor);
            obj.put("cut_off_day", a.cutOffDay);
            obj.put("payment_due_day", a.paymentDueDay);
            obj.put("icon", a.icon);
            obj.put("color_hex", a.colorHex);
            obj.put("is_archived", a.isArchived);
            obj.put("created_at", a.createdAt != null ? a.createdAt : "");
            acctArray.put(obj);
        }
        root.put("accounts", acctArray);

        // 2c. Custom Categories & Subcategories
        JSONArray catArray = new JSONArray();
        for (CategoryItem cat : db.getAllCategories(null, true)) {
            JSONObject obj = new JSONObject();
            obj.put("id", cat.id);
            obj.put("uuid", cat.uuid);
            obj.put("name", cat.name);
            obj.put("type", cat.type);
            if (cat.parentId != null) obj.put("parent_id", cat.parentId);
            obj.put("icon", cat.icon != null ? cat.icon : "•");
            obj.put("color_hex", cat.colorHex != null ? cat.colorHex : "#5E72E4");
            obj.put("is_archived", cat.isArchived);
            catArray.put(obj);
        }
        root.put("categories", catArray);

        // 2d. Transfers
        JSONArray trfArray = new JSONArray();
        for (TransferItem tr : db.getAllTransfers()) {
            JSONObject obj = new JSONObject();
            obj.put("id", tr.id);
            obj.put("uuid", tr.uuid);
            obj.put("from_account_id", tr.fromAccountId);
            obj.put("to_account_id", tr.toAccountId);
            obj.put("from_amount_minor", tr.fromAmountMinor);
            obj.put("from_currency_code", tr.fromCurrencyCode);
            obj.put("from_currency_scale", tr.fromCurrencyScale);
            obj.put("to_amount_minor", tr.toAmountMinor);
            obj.put("to_currency_code", tr.toCurrencyCode);
            obj.put("to_currency_scale", tr.toCurrencyScale);
            obj.put("exchange_rate_decimal", tr.exchangeRateDecimal);
            obj.put("fee_amount_minor", tr.feeAmountMinor);
            obj.put("fee_base_amount_minor", tr.feeBaseAmountMinor);
            obj.put("date", tr.date);
            obj.put("month_year", tr.monthYear);
            obj.put("description", tr.description != null ? tr.description : "");
            obj.put("is_card_payment", tr.isCardPayment);
            trfArray.put(obj);
        }
        root.put("transfers", trfArray);

        // 2e. Local Merchant Rules
        JSONArray ruleArray = new JSONArray();
        for (MerchantRuleItem mr : db.getAllMerchantRules()) {
            JSONObject obj = new JSONObject();
            obj.put("uuid", mr.uuid);
            obj.put("merchant_pattern", mr.merchantPattern);
            obj.put("target_category", mr.targetCategory);
            if (mr.targetAccountId != null) obj.put("target_account_id", mr.targetAccountId);
            obj.put("updated_at", mr.updatedAt != null ? mr.updatedAt : "");
            ruleArray.put(obj);
        }
        root.put("merchant_rules", ruleArray);

        // 2f. Category Budgets (Phase 3 - schema_version 5)
        JSONArray budgetArray = new JSONArray();
        for (CategoryBudgetItem b : db.getAllCategoryBudgets(true)) {
            JSONObject obj = new JSONObject();
            obj.put("uuid", b.uuid);
            obj.put("category_name", b.categoryName);
            if (b.categoryId != null) obj.put("category_id", b.categoryId);
            obj.put("limit_minor", b.limitMinor);
            obj.put("currency_code", b.currencyCode);
            obj.put("currency_scale", b.currencyScale);
            obj.put("alert_80_enabled", b.alert80Enabled ? 1 : 0);
            obj.put("alert_100_enabled", b.alert100Enabled ? 1 : 0);
            obj.put("last_alert_80_month", b.lastAlert80Month != null ? b.lastAlert80Month : "");
            obj.put("last_alert_100_month", b.lastAlert100Month != null ? b.lastAlert100Month : "");
            obj.put("is_active", b.isActive);
            budgetArray.put(obj);
        }
        root.put("budgets", budgetArray);

        // 2g. Savings Goals & Contributions (Phase 4 - schema_version 6)
        JSONArray goalsArray = new JSONArray();
        for (SavingsGoalItem g : db.getAllSavingsGoals(true)) {
            JSONObject obj = new JSONObject();
            obj.put("id", g.id);
            obj.put("uuid", g.uuid);
            obj.put("name", g.name);
            obj.put("target_amount_minor", g.targetAmountMinor);
            obj.put("saved_amount_minor", g.savedAmountMinor);
            obj.put("currency_code", g.currencyCode);
            obj.put("currency_scale", g.currencyScale);
            obj.put("target_date", g.targetDate != null ? g.targetDate : "");
            if (g.linkedAccountId != null) obj.put("linked_account_id", g.linkedAccountId);
            obj.put("is_archived", g.isArchived);
            obj.put("created_at", g.createdAt != null ? g.createdAt : "");
            goalsArray.put(obj);
        }
        root.put("savings_goals", goalsArray);

        JSONArray contribArray = new JSONArray();
        for (GoalContributionItem gc : db.getAllGoalContributions()) {
            JSONObject obj = new JSONObject();
            obj.put("uuid", gc.uuid);
            obj.put("goal_id", gc.goalId);
            obj.put("type", gc.type);
            obj.put("amount_minor", gc.amountMinor);
            obj.put("currency_code", gc.currencyCode);
            obj.put("currency_scale", gc.currencyScale);
            obj.put("date", gc.date);
            obj.put("note", gc.note != null ? gc.note : "");
            if (gc.linkedTransferId != null) obj.put("linked_transfer_id", gc.linkedTransferId);
            contribArray.put(obj);
        }
        root.put("goal_contributions", contribArray);

        // 2f. Phase 8 Idempotent Pet Reward Event Keys
        JSONArray petEventsArr = new JSONArray();
        for (String eventKey : db.getAllPetRewardEventKeys()) {
            petEventsArr.put(eventKey);
        }
        root.put("pet_reward_events", petEventsArr);

        // 3. Transactions (oldest first for natural chronological order)
        JSONArray txArray = new JSONArray();
        List<Transaction> txList = db.getTransactions(null, null, 0);
        for (int i = txList.size() - 1; i >= 0; i--) {
            Transaction t = txList.get(i);
            JSONObject obj = new JSONObject();
            obj.put("uuid", t.uuid);
            obj.put("type", t.type);
            if (t.accountId != null) obj.put("account_id", t.accountId);
            if (t.categoryId != null) obj.put("category_id", t.categoryId);
            if (t.transferId != null) obj.put("transfer_id", t.transferId);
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
            if (ft.accountId != null) obj.put("account_id", ft.accountId);
            if (ft.categoryId != null) obj.put("category_id", ft.categoryId);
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
            BackupCrypto.EncryptedPayload enc = BackupCrypto.encryptNewBackup(plainJson, optionalPassword);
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
        int ver = env.optInt("crypto_version", BackupCrypto.CRYPTO_VERSION_V1);
        int defaultIter = (ver == BackupCrypto.CRYPTO_VERSION_V2)
                ? BackupCrypto.PBKDF2_ITERATIONS_V2 : BackupCrypto.PBKDF2_ITERATIONS_V1;
        int iter = env.optInt("iterations", defaultIter);
        byte[] salt = BackupCrypto.fromBase64(env.getString("salt_b64"));
        byte[] iv = BackupCrypto.fromBase64(env.getString("iv_b64"));
        byte[] ct = BackupCrypto.fromBase64(env.getString("ciphertext_b64"));
        try {
            return BackupCrypto.decrypt(new BackupCrypto.EncryptedPayload(ver, iter, salt, iv, ct), password);
        } catch (GeneralSecurityException gse) {
            throw new GeneralSecurityException("Contraseña incorrecta, parámetros KDF inválidos o archivo cifrado dañado.");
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

        // 2b. Validate Accounts, Categories, Transfers & Merchant Rules (if present in v4+)
        if (root.has("accounts")) {
            JSONArray acctArray = root.getJSONArray("accounts");
            for (int i = 0; i < acctArray.length(); i++) {
                JSONObject obj = acctArray.getJSONObject(i);
                AccountItem a = new AccountItem();
                a.uuid = obj.optString("uuid", UUID.randomUUID().toString());
                a.name = obj.getString("name").trim();
                if (a.name.isEmpty()) throw new IllegalArgumentException("Cuenta con nombre vacío en respaldo.");
                a.type = obj.optString("type", AccountItem.TYPE_BANK).trim().toUpperCase(Locale.US);
                a.currencyCode = obj.optString("currency_code", backupDefaultCurrencyCode).trim().toUpperCase(Locale.US);
                a.currencyScale = obj.optInt("currency_scale", MoneyUtils.getDefaultScaleForCurrency(a.currencyCode));
                a.initialBalanceMinor = obj.optLong("initial_balance_minor", 0L);
                a.creditLimitMinor = Math.max(0L, obj.optLong("credit_limit_minor", 0L));
                a.cutOffDay = Math.max(0, Math.min(31, obj.optInt("cut_off_day", 0)));
                a.paymentDueDay = Math.max(0, Math.min(31, obj.optInt("payment_due_day", 0)));
                a.icon = obj.optString("icon", AccountItem.defaultIconForType(a.type));
                a.colorHex = obj.optString("color_hex", AccountItem.defaultColorForType(a.type));
                a.isArchived = obj.optInt("is_archived", 0) == 1 ? 1 : 0;
                a.createdAt = obj.optString("created_at", DatabaseHelper.getCurrentDateTime());
                plan.serializedAccountIds.add(obj.optLong("id", -(i + 1)));
                plan.accounts.add(a);
            }
        }

        if (root.has("categories")) {
            JSONArray catArray = root.getJSONArray("categories");
            for (int i = 0; i < catArray.length(); i++) {
                JSONObject obj = catArray.getJSONObject(i);
                CategoryItem cat = new CategoryItem();
                cat.uuid = obj.optString("uuid", UUID.randomUUID().toString());
                cat.name = obj.getString("name").trim();
                if (cat.name.isEmpty()) throw new IllegalArgumentException("Categoría vacía en respaldo.");
                cat.type = obj.optString("type", CategoryItem.TYPE_EXPENSE).trim().toUpperCase(Locale.US);
                if (obj.has("parent_id") && !obj.isNull("parent_id")) {
                    cat.parentId = obj.getLong("parent_id");
                }
                cat.icon = obj.optString("icon", "•");
                cat.colorHex = obj.optString("color_hex", "#5E72E4");
                cat.isArchived = obj.optInt("is_archived", 0) == 1 ? 1 : 0;
                plan.serializedCategoryIds.add(obj.optLong("id", -(i + 1)));
                plan.categories.add(cat);
            }
        }

        if (root.has("transfers")) {
            JSONArray trfArray = root.getJSONArray("transfers");
            for (int i = 0; i < trfArray.length(); i++) {
                JSONObject obj = trfArray.getJSONObject(i);
                TransferItem tr = new TransferItem();
                tr.uuid = obj.optString("uuid", UUID.randomUUID().toString());
                tr.fromAccountId = obj.getLong("from_account_id");
                tr.toAccountId = obj.getLong("to_account_id");
                tr.fromAmountMinor = obj.getLong("from_amount_minor");
                tr.fromCurrencyCode = obj.getString("from_currency_code");
                tr.fromCurrencyScale = obj.optInt("from_currency_scale", 2);
                tr.toAmountMinor = obj.getLong("to_amount_minor");
                tr.toCurrencyCode = obj.getString("to_currency_code");
                tr.toCurrencyScale = obj.optInt("to_currency_scale", 2);
                tr.exchangeRateDecimal = obj.optString("exchange_rate_decimal", "1");
                tr.feeAmountMinor = Math.max(0L, obj.optLong("fee_amount_minor", 0L));
                tr.feeBaseAmountMinor = Math.max(0L, obj.optLong("fee_base_amount_minor", 0L));
                tr.date = obj.getString("date");
                RecurrenceCalendarUtils.parseYearMonthDay(tr.date.substring(0, 10));
                tr.monthYear = obj.optString("month_year", tr.date.substring(0, 7));
                tr.description = obj.optString("description", "");
                tr.isCardPayment = obj.optInt("is_card_payment", 0) == 1 ? 1 : 0;
                if (tr.fromAmountMinor <= 0 || tr.toAmountMinor <= 0) {
                    throw new IllegalArgumentException("Transferencia con importe no positivo en respaldo.");
                }
                plan.serializedTransferIds.add(obj.optLong("id", -(i + 1)));
                plan.transfers.add(tr);
            }
        }

        if (root.has("merchant_rules")) {
            JSONArray mrArray = root.getJSONArray("merchant_rules");
            for (int i = 0; i < mrArray.length(); i++) {
                JSONObject obj = mrArray.getJSONObject(i);
                MerchantRuleItem mr = new MerchantRuleItem();
                mr.uuid = obj.optString("uuid", UUID.randomUUID().toString());
                mr.merchantPattern = MerchantRuleItem.normalizePattern(obj.getString("merchant_pattern"));
                mr.targetCategory = obj.optString("target_category", "Compras");
                if (obj.has("target_account_id") && !obj.isNull("target_account_id")) {
                    mr.targetAccountId = obj.getLong("target_account_id");
                }
                mr.updatedAt = obj.optString("updated_at", DatabaseHelper.getCurrentDateTime());
                if (!mr.merchantPattern.isEmpty()) {
                    plan.merchantRules.add(mr);
                }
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
                if (!Transaction.TYPE_EXPENSE.equals(type)
                        && !Transaction.TYPE_INCOME.equals(type)
                        && !Transaction.TYPE_TRANSFER_OUT.equals(type)
                        && !Transaction.TYPE_TRANSFER_IN.equals(type)) {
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

                Long oldAcctId = (obj.has("account_id") && !obj.isNull("account_id")) ? obj.getLong("account_id") : null;
                Long oldCatId = (obj.has("category_id") && !obj.isNull("category_id")) ? obj.getLong("category_id") : null;
                Long oldTrfId = (obj.has("transfer_id") && !obj.isNull("transfer_id")) ? obj.getLong("transfer_id") : null;

                Transaction t = new Transaction(
                        uuid, type,
                        oldAcctId, oldCatId, oldTrfId,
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
                if (obj.has("account_id") && !obj.isNull("account_id")) ft.accountId = obj.getLong("account_id");
                if (obj.has("category_id") && !obj.isNull("category_id")) ft.categoryId = obj.getLong("category_id");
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

        // 7. Category Budgets (optional, schema_version >= 5)
        if (root.has("budgets") && !root.isNull("budgets")) {
            JSONArray budgetArr = root.getJSONArray("budgets");
            for (int i = 0; i < budgetArr.length(); i++) {
                JSONObject obj = budgetArr.getJSONObject(i);
                String catName = obj.optString("category_name", "").trim();
                long limMinor = obj.optLong("limit_minor", 0L);
                if (catName.isEmpty() || limMinor <= 0) continue;
                CategoryBudgetItem b = new CategoryBudgetItem();
                b.uuid = obj.has("uuid") && !obj.optString("uuid", "").trim().isEmpty()
                        ? obj.getString("uuid").trim() : UUID.randomUUID().toString();
                b.categoryName = catName;
                if (obj.has("category_id") && !obj.isNull("category_id")) b.categoryId = obj.getLong("category_id");
                b.limitMinor = limMinor;
                b.currencyCode = obj.optString("currency_code", backupDefaultCurrencyCode).trim().toUpperCase(Locale.US);
                b.currencyScale = obj.optInt("currency_scale", backupDefaultCurrencyScale);
                b.alert80Enabled = obj.optInt("alert_80_enabled", 1) == 1;
                b.alert100Enabled = obj.optInt("alert_100_enabled", 1) == 1;
                b.lastAlert80Month = obj.optString("last_alert_80_month", "");
                b.lastAlert100Month = obj.optString("last_alert_100_month", "");
                b.isActive = obj.optInt("is_active", 1) == 1 ? 1 : 0;
                plan.categoryBudgets.add(b);
            }
        }

        // 8. Savings Goals & Contributions (optional, schema_version >= 6)
        if (root.has("savings_goals") && !root.isNull("savings_goals")) {
            JSONArray gArr = root.getJSONArray("savings_goals");
            for (int i = 0; i < gArr.length(); i++) {
                JSONObject obj = gArr.getJSONObject(i);
                String name = obj.optString("name", "").trim();
                long targetMinor = obj.optLong("target_amount_minor", 0L);
                if (name.isEmpty() || targetMinor <= 0) continue;
                SavingsGoalItem g = new SavingsGoalItem();
                long oldId = obj.optLong("id", i + 1);
                g.uuid = obj.has("uuid") && !obj.optString("uuid", "").trim().isEmpty()
                        ? obj.getString("uuid").trim() : UUID.randomUUID().toString();
                g.name = name;
                g.targetAmountMinor = targetMinor;
                g.savedAmountMinor = Math.max(0L, obj.optLong("saved_amount_minor", 0L));
                g.currencyCode = obj.optString("currency_code", backupDefaultCurrencyCode).trim().toUpperCase(Locale.US);
                g.currencyScale = obj.optInt("currency_scale", backupDefaultCurrencyScale);
                g.targetDate = obj.optString("target_date", "").trim();
                if (obj.has("linked_account_id") && !obj.isNull("linked_account_id")) g.linkedAccountId = obj.getLong("linked_account_id");
                g.isArchived = obj.optInt("is_archived", 0) == 1 ? 1 : 0;
                g.createdAt = obj.optString("created_at", DatabaseHelper.getCurrentDateTime());
                plan.savingsGoals.add(g);
                plan.serializedGoalIds.add(oldId);
            }
        }
        if (root.has("goal_contributions") && !root.isNull("goal_contributions")) {
            JSONArray cArr = root.getJSONArray("goal_contributions");
            for (int i = 0; i < cArr.length(); i++) {
                JSONObject obj = cArr.getJSONObject(i);
                long amtMinor = obj.optLong("amount_minor", 0L);
                if (amtMinor <= 0) continue;
                GoalContributionItem gc = new GoalContributionItem();
                gc.uuid = obj.has("uuid") && !obj.optString("uuid", "").trim().isEmpty()
                        ? obj.getString("uuid").trim() : UUID.randomUUID().toString();
                gc.goalId = obj.optLong("goal_id", 0L);
                gc.type = obj.optString("type", GoalContributionItem.TYPE_CONTRIBUTE);
                gc.amountMinor = amtMinor;
                gc.currencyCode = obj.optString("currency_code", backupDefaultCurrencyCode).trim().toUpperCase(Locale.US);
                gc.currencyScale = obj.optInt("currency_scale", backupDefaultCurrencyScale);
                gc.date = obj.optString("date", DatabaseHelper.getCurrentDateTime());
                gc.note = obj.optString("note", "");
                if (obj.has("linked_transfer_id") && !obj.isNull("linked_transfer_id")) gc.linkedTransferId = obj.getLong("linked_transfer_id");
                plan.goalContributions.add(gc);
            }
        }
        // 9. Phase 8 Idempotent Pet Reward Event Keys (optional, schema_version >= 7)
        if (root.has("pet_reward_events") && !root.isNull("pet_reward_events")) {
            JSONArray peArr = root.getJSONArray("pet_reward_events");
            for (int i = 0; i < peArr.length(); i++) {
                String k = peArr.optString(i, "").trim();
                if (!k.isEmpty()) {
                    plan.petRewardEventKeys.add(k);
                }
            }
        }

        plan.isEmptyBackup = plan.transactions.isEmpty()
                && plan.fixedTransactions.isEmpty()
                && plan.reminders.isEmpty()
                && plan.categoryBudgets.isEmpty()
                && plan.savingsGoals.isEmpty();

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
     * Atomically writes and verifies a local pre-restore snapshot in app-private storage (unencrypted JSON,
     * retention capped at 3 copies). NEVER swallows errors: throws Exception so restore aborts cleanly
     * before modifying SQLite if snapshot creation or verification fails!
     */
    public static void savePreRestoreSnapshot(Context context) throws Exception {
        String currentJson = createBackupJson(context, null);
        File filesDir = context.getFilesDir();
        AtomicSnapshotStore.writeAtomicAndVerify(filesDir, currentJson);
        // Verify full recoverability (read back + parse/validate structure) before allowing restore!
        String verifiedJson = AtomicSnapshotStore.readPrimarySnapshot(filesDir, MAX_BACKUP_BYTES);
        validateAndPreparePlan(context, verifiedJson);
    }

    public static boolean hasPreRestoreSnapshot(Context context) {
        return AtomicSnapshotStore.hasValidPrimarySnapshot(context.getFilesDir());
    }

    public static int getLocalSnapshotCount(Context context) {
        return AtomicSnapshotStore.countSnapshots(context.getFilesDir());
    }

    public static int clearLocalSnapshots(Context context) {
        return AtomicSnapshotStore.clearAllSnapshots(context.getFilesDir());
    }

    public static String revertLastRestore(Context context) throws Exception {
        String snapshotJson = AtomicSnapshotStore.readPrimarySnapshot(context.getFilesDir(), MAX_BACKUP_BYTES);
        ValidatedBackupPlan plan = validateAndPreparePlan(context, snapshotJson);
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
        String existingLocalPetState = dbHelper.getSetting(FinancialPet.STATE_KEY, "");

        db.beginTransaction();
        try {
            if (mode == MODE_REPLACE) {
                db.delete(DatabaseHelper.TABLE_TRANSACTIONS, null, null);
                db.delete(DatabaseHelper.TABLE_TRANSFERS, null, null);
                db.delete(DatabaseHelper.TABLE_OCCURRENCES, null, null);
                db.delete(DatabaseHelper.TABLE_FIXED, null, null);
                db.delete(DatabaseHelper.TABLE_BUDGETS, null, null);
                db.delete(DatabaseHelper.TABLE_GOAL_CONTRIBUTIONS, null, null);
                db.delete(DatabaseHelper.TABLE_SAVINGS_GOALS, null, null);
                db.delete(DatabaseHelper.TABLE_REMINDERS, null, null);
                db.delete(DatabaseHelper.TABLE_MERCHANT_RULES, null, null);
                if (!plan.accounts.isEmpty()) {
                    db.delete(DatabaseHelper.TABLE_ACCOUNTS, null, null);
                }
                if (!plan.categories.isEmpty()) {
                    db.delete(DatabaseHelper.TABLE_CATEGORIES, null, null);
                }
                if (!plan.currencies.isEmpty()) {
                    db.delete(DatabaseHelper.TABLE_CURRENCIES, null, null);
                }
            }

            // 1. Currencies
            for (CurrencyItem c : plan.currencies) {
                if (mode == MODE_MERGE) {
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

            // 1b. Accounts & Map oldAccountId -> newAccountId
            Map<Long, Long> oldToNewAcctId = new HashMap<>();
            for (int i = 0; i < plan.accounts.size(); i++) {
                AccountItem a = plan.accounts.get(i);
                long oldId = plan.serializedAccountIds.get(i);
                a.id = 0L; // Resolve via UUID or insert
                long newId = dbHelper.insertOrUpdateAccountInTx(db, a);
                oldToNewAcctId.put(oldId, newId);
            }

            // 1c. Categories (Two-pass: parents first, then subcategories)
            Map<Long, Long> oldToNewCatId = new HashMap<>();
            for (int i = 0; i < plan.categories.size(); i++) {
                CategoryItem cat = plan.categories.get(i);
                if (cat.parentId == null) {
                    long oldId = plan.serializedCategoryIds.get(i);
                    cat.id = 0L;
                    long newId = dbHelper.insertOrUpdateCategoryInTx(db, cat);
                    oldToNewCatId.put(oldId, newId);
                }
            }
            for (int i = 0; i < plan.categories.size(); i++) {
                CategoryItem cat = plan.categories.get(i);
                if (cat.parentId != null) {
                    long oldId = plan.serializedCategoryIds.get(i);
                    cat.id = 0L;
                    cat.parentId = oldToNewCatId.get(cat.parentId);
                    long newId = dbHelper.insertOrUpdateCategoryInTx(db, cat);
                    oldToNewCatId.put(oldId, newId);
                }
            }

            // 1d. Transfers
            Map<Long, Long> oldToNewTrfId = new HashMap<>();
            Set<String> existingTrfUuids = getExistingUuids(db, DatabaseHelper.TABLE_TRANSFERS);
            for (int i = 0; i < plan.transfers.size(); i++) {
                TransferItem tr = plan.transfers.get(i);
                long oldTrfId = plan.serializedTransferIds.get(i);
                if (mode == MODE_MERGE && existingTrfUuids.contains(tr.uuid)) continue;
                Long mappedFrom = oldToNewAcctId.get(tr.fromAccountId);
                Long mappedTo = oldToNewAcctId.get(tr.toAccountId);
                if (mappedFrom == null || mappedTo == null) continue;

                android.content.ContentValues tcv = new android.content.ContentValues();
                tcv.put("uuid", tr.uuid);
                tcv.put("from_account_id", mappedFrom);
                tcv.put("to_account_id", mappedTo);
                tcv.put("from_amount_minor", tr.fromAmountMinor);
                tcv.put("from_currency_code", tr.fromCurrencyCode);
                tcv.put("from_currency_scale", tr.fromCurrencyScale);
                tcv.put("to_amount_minor", tr.toAmountMinor);
                tcv.put("to_currency_code", tr.toCurrencyCode);
                tcv.put("to_currency_scale", tr.toCurrencyScale);
                tcv.put("exchange_rate_decimal", tr.exchangeRateDecimal);
                tcv.put("fee_amount_minor", tr.feeAmountMinor);
                tcv.put("fee_base_amount_minor", tr.feeBaseAmountMinor);
                tcv.put("date", tr.date);
                tcv.put("month_year", tr.monthYear);
                tcv.put("description", tr.description);
                tcv.put("is_card_payment", tr.isCardPayment);
                tcv.put("created_at", DatabaseHelper.getCurrentDateTime());
                long newTrfId = db.insertOrThrow(DatabaseHelper.TABLE_TRANSFERS, null, tcv);
                oldToNewTrfId.put(oldTrfId, newTrfId);
            }

            // 1e. Merchant Rules
            for (MerchantRuleItem mr : plan.merchantRules) {
                Long mappedAcct = (mr.targetAccountId != null) ? oldToNewAcctId.get(mr.targetAccountId) : null;
                dbHelper.upsertMerchantRuleInTx(db, mr.merchantPattern, mr.targetCategory, mappedAcct);
            }

            // 2. Settings (respect FinancialPet merge rule: never overwrite an existing local pet during merge)
            for (Map.Entry<String, String> entry : plan.settings.entrySet()) {
                String k = entry.getKey();
                if (FinancialPet.STATE_KEY.equals(k)
                        && FinancialPetCore.shouldKeepExistingLocalPetOnRestore(mode == MODE_MERGE, existingLocalPetState)) {
                    continue;
                }
                if (mode == MODE_REPLACE || !"initial_currency_configured".equals(k)) {
                    dbHelper.setSettingInTx(db, k, entry.getValue());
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
                if (ft.accountId != null) ft.accountId = oldToNewAcctId.get(ft.accountId);
                if (ft.categoryId != null) ft.categoryId = oldToNewCatId.get(ft.categoryId);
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
                if (t.accountId != null) t.accountId = oldToNewAcctId.get(t.accountId);
                if (t.categoryId != null) t.categoryId = oldToNewCatId.get(t.categoryId);
                if (t.transferId != null) t.transferId = oldToNewTrfId.get(t.transferId);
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

            // 7. Category Budgets
            Set<String> existingBudgetUuids = getExistingUuids(db, DatabaseHelper.TABLE_BUDGETS);
            for (CategoryBudgetItem b : plan.categoryBudgets) {
                if (mode == MODE_MERGE && existingBudgetUuids.contains(b.uuid)) {
                    continue;
                }
                android.content.ContentValues bcv = new android.content.ContentValues();
                bcv.put("uuid", b.uuid);
                bcv.put("category_name", b.categoryName);
                if (b.categoryId != null && oldToNewCatId.containsKey(b.categoryId)) {
                    bcv.put("category_id", oldToNewCatId.get(b.categoryId));
                }
                bcv.put("limit_minor", b.limitMinor);
                bcv.put("currency_code", b.currencyCode);
                bcv.put("currency_scale", b.currencyScale);
                bcv.put("alert_80_enabled", b.alert80Enabled ? 1 : 0);
                bcv.put("alert_100_enabled", b.alert100Enabled ? 1 : 0);
                bcv.put("last_alert_80_month", b.lastAlert80Month);
                bcv.put("last_alert_100_month", b.lastAlert100Month);
                bcv.put("is_active", b.isActive);
                db.insertWithOnConflict(DatabaseHelper.TABLE_BUDGETS, null, bcv, SQLiteDatabase.CONFLICT_REPLACE);
            }

            // 8. Savings Goals & Contributions (Phase 4)
            Map<Long, Long> oldToNewGoalId = new HashMap<>();
            Set<String> existingGoalUuids = getExistingUuids(db, DatabaseHelper.TABLE_SAVINGS_GOALS);
            for (int i = 0; i < plan.savingsGoals.size(); i++) {
                SavingsGoalItem g = plan.savingsGoals.get(i);
                long oldId = plan.serializedGoalIds.get(i);
                if (mode == MODE_MERGE && existingGoalUuids.contains(g.uuid)) {
                    continue;
                }
                android.content.ContentValues gcv = new android.content.ContentValues();
                gcv.put("uuid", g.uuid);
                gcv.put("name", g.name);
                gcv.put("target_amount_minor", g.targetAmountMinor);
                gcv.put("saved_amount_minor", g.savedAmountMinor);
                gcv.put("currency_code", g.currencyCode);
                gcv.put("currency_scale", g.currencyScale);
                gcv.put("target_date", g.targetDate);
                if (g.linkedAccountId != null && oldToNewAcctId.containsKey(g.linkedAccountId)) {
                    gcv.put("linked_account_id", oldToNewAcctId.get(g.linkedAccountId));
                }
                gcv.put("is_archived", g.isArchived);
                gcv.put("created_at", g.createdAt);
                long newGoalId = db.insertWithOnConflict(DatabaseHelper.TABLE_SAVINGS_GOALS, null, gcv, SQLiteDatabase.CONFLICT_REPLACE);
                oldToNewGoalId.put(oldId, newGoalId);
            }

            Set<String> existingContribUuids = getExistingUuids(db, DatabaseHelper.TABLE_GOAL_CONTRIBUTIONS);
            for (GoalContributionItem gc : plan.goalContributions) {
                if (mode == MODE_MERGE && existingContribUuids.contains(gc.uuid)) continue;
                Long mappedGoalId = oldToNewGoalId.get(gc.goalId);
                if (mappedGoalId == null) continue;
                android.content.ContentValues ccv = new android.content.ContentValues();
                ccv.put("uuid", gc.uuid);
                ccv.put("goal_id", mappedGoalId);
                ccv.put("type", gc.type);
                ccv.put("amount_minor", gc.amountMinor);
                ccv.put("currency_code", gc.currencyCode);
                ccv.put("currency_scale", gc.currencyScale);
                ccv.put("date", gc.date);
                ccv.put("note", gc.note);
                if (gc.linkedTransferId != null && oldToNewTrfId.containsKey(gc.linkedTransferId)) {
                    ccv.put("linked_transfer_id", oldToNewTrfId.get(gc.linkedTransferId));
                }
                db.insertWithOnConflict(DatabaseHelper.TABLE_GOAL_CONTRIBUTIONS, null, ccv, SQLiteDatabase.CONFLICT_IGNORE);
            }

            // 9. Phase 8 Idempotent Pet Reward Event Keys (union on merge, restore on replace)
            if (mode == MODE_REPLACE && !plan.petRewardEventKeys.isEmpty()) {
                db.delete(DatabaseHelper.TABLE_PET_EVENTS, null, null);
            }
            for (String evKey : plan.petRewardEventKeys) {
                dbHelper.recordPetRewardEventKeyInTx(db, evKey, "RESTORED", "", "", 0);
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
