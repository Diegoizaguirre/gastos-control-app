package com.controlgastos.argon;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class DatabaseHelper extends SQLiteOpenHelper {

    private static final String DATABASE_NAME = "gastos_argon.db";
    public static final int DATABASE_VERSION = 7;

    // Table names
    public static final String TABLE_TRANSACTIONS = "transactions";
    public static final String TABLE_FIXED = "fixed_transactions";
    public static final String TABLE_OCCURRENCES = "recurring_occurrences";
    public static final String TABLE_REMINDERS = "reminders";
    public static final String TABLE_SETTINGS = "settings";
    public static final String TABLE_CURRENCIES = "currencies";
    public static final String TABLE_NOTIF_EVENTS = "notification_events";
    public static final String TABLE_PENDING_NOTIFS = "pending_notifications";
    public static final String TABLE_ACCOUNTS = "accounts";
    public static final String TABLE_CATEGORIES = "categories";
    public static final String TABLE_TRANSFERS = "transfers";
    public static final String TABLE_MERCHANT_RULES = "merchant_rules";
    public static final String TABLE_BUDGETS = "budgets";
    public static final String TABLE_SAVINGS_GOALS = "savings_goals";
    public static final String TABLE_GOAL_CONTRIBUTIONS = "goal_contributions";
    public static final String TABLE_PET_EVENTS = "pet_reward_events";

    public static final class NetWorthSummary {
        public final long liquidAssetsBaseMinor;
        public final long creditCardDebtBaseMinor;
        public final long netWorthBaseMinor;

        public NetWorthSummary(long liquidAssetsBaseMinor, long creditCardDebtBaseMinor, long netWorthBaseMinor) {
            this.liquidAssetsBaseMinor = liquidAssetsBaseMinor;
            this.creditCardDebtBaseMinor = creditCardDebtBaseMinor;
            this.netWorthBaseMinor = netWorthBaseMinor;
        }
    }

    private static DatabaseHelper instance;

    public static synchronized DatabaseHelper getInstance(Context context) {
        if (instance == null) {
            instance = new DatabaseHelper(context.getApplicationContext());
        }
        return instance;
    }

    public DatabaseHelper(Context context) {
        super(context, DATABASE_NAME, null, DATABASE_VERSION);
    }

    @Override
    public void onConfigure(SQLiteDatabase db) {
        super.onConfigure(db);
        db.setForeignKeyConstraintsEnabled(true);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        // 1. Currencies, Accounts, Categories, Transfers & Merchant Rules
        createCurrenciesTable(db);
        seedCurrenciesForFreshInstall(db);
        createPhase2Tables(db);
        seedDefaultAccountIfEmpty(db, "GTQ", 2);
        seedStandardCategoriesIfEmpty(db);

        // 2. Recurring rules table
        db.execSQL("CREATE TABLE " + TABLE_FIXED + " (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "uuid TEXT NOT NULL UNIQUE, " +
                "title TEXT NOT NULL, " +
                "type TEXT NOT NULL, " +
                "account_id INTEGER, " +
                "category_id INTEGER, " +
                "amount REAL NOT NULL DEFAULT 0, " +
                "amount_minor INTEGER NOT NULL DEFAULT 0, " +
                "currency_code TEXT NOT NULL DEFAULT 'GTQ', " +
                "currency_scale INTEGER NOT NULL DEFAULT 2, " +
                "category TEXT, " +
                "day_of_month INTEGER DEFAULT 1, " +
                "is_active INTEGER DEFAULT 1, " +
                "start_date TEXT DEFAULT '', " +
                "frequency TEXT DEFAULT 'MONTHLY', " +
                "last_applied_month TEXT DEFAULT '');");

        // 3. Recurring occurrences table (enforces idempotency per rule + period)
        createRecurringOccurrencesTable(db);

        // 4. Transactions table (integer minor units + historical base & rate + account/category/transfer FKs)
        db.execSQL("CREATE TABLE " + TABLE_TRANSACTIONS + " (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "uuid TEXT NOT NULL UNIQUE, " +
                "type TEXT NOT NULL, " +
                "account_id INTEGER, " +
                "category_id INTEGER, " +
                "transfer_id INTEGER, " +
                "amount REAL NOT NULL DEFAULT 0, " +
                "original_amount REAL DEFAULT 0, " +
                "exchange_rate REAL DEFAULT 1.0, " +
                "original_amount_minor INTEGER NOT NULL DEFAULT 0, " +
                "currency_code TEXT NOT NULL DEFAULT 'GTQ', " +
                "currency_scale INTEGER NOT NULL DEFAULT 2, " +
                "base_amount_minor INTEGER NOT NULL DEFAULT 0, " +
                "base_currency_code TEXT NOT NULL DEFAULT 'GTQ', " +
                "base_currency_scale INTEGER NOT NULL DEFAULT 2, " +
                "exchange_rate_decimal TEXT NOT NULL DEFAULT '1', " +
                "category TEXT, " +
                "description TEXT, " +
                "date TEXT NOT NULL, " +
                "month_year TEXT NOT NULL, " +
                "is_fixed INTEGER DEFAULT 0, " +
                "source TEXT NOT NULL, " +
                "recurring_occurrence_id INTEGER);");

        // 5. Reminders table
        db.execSQL("CREATE TABLE " + TABLE_REMINDERS + " (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "uuid TEXT NOT NULL UNIQUE, " +
                "title TEXT NOT NULL, " +
                "amount REAL DEFAULT 0, " +
                "amount_minor INTEGER NOT NULL DEFAULT 0, " +
                "currency_code TEXT NOT NULL DEFAULT 'GTQ', " +
                "currency_scale INTEGER NOT NULL DEFAULT 2, " +
                "due_date TEXT NOT NULL, " +
                "due_time TEXT NOT NULL, " +
                "is_paid INTEGER DEFAULT 0, " +
                "notify_enabled INTEGER DEFAULT 1, " +
                "recurring_monthly INTEGER DEFAULT 0);");

        // 6. Settings table
        db.execSQL("CREATE TABLE " + TABLE_SETTINGS + " (" +
                "key TEXT PRIMARY KEY, " +
                "value TEXT);");

        // 7. Persistent Notification Idempotency & Review Tray tables + Phase 3/4/8 tables
        createNotificationTables(db);
        createPhase3Tables(db);
        createPhase4Tables(db);
        createPhase8Tables(db);
        createIndexes(db);

        // Default settings for a brand-new installation (GTQ suggested initially, user prompted once)
        db.execSQL("INSERT OR REPLACE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('monthly_expense_limit', '0');");
        db.execSQL("INSERT OR REPLACE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('monthly_expense_limit_minor', '0');");
        db.execSQL("INSERT OR REPLACE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('budget_alert_80_enabled', '1');");
        db.execSQL("INSERT OR REPLACE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('budget_alert_100_enabled', '1');");
        db.execSQL("INSERT OR REPLACE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('dark_mode_enabled', '0');");
        db.execSQL("INSERT OR REPLACE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('risk_alerts_enabled', '1');");
        db.execSQL("INSERT OR REPLACE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('hide_amounts_lockscreen', '1');");
        db.execSQL("INSERT OR REPLACE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('currency_symbol', 'Q');");
        db.execSQL("INSERT OR REPLACE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('transport_notif_enabled', '1');");
        db.execSQL("INSERT OR REPLACE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('shopping_notif_enabled', '1');");
        db.execSQL("INSERT OR REPLACE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('wallet_auto_save', '1');");
        db.execSQL("INSERT OR REPLACE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('daily_checkin_enabled', '0');");
        db.execSQL("INSERT OR REPLACE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('daily_checkin_hour', '21');");
        db.execSQL("INSERT OR REPLACE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('daily_checkin_minute', '0');");
        db.execSQL("INSERT OR REPLACE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('initial_currency_configured', '0');");
    }

    private void createCurrenciesTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_CURRENCIES + " (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "code TEXT NOT NULL UNIQUE, " +
                "symbol TEXT NOT NULL, " +
                "name TEXT NOT NULL, " +
                "exchange_rate REAL NOT NULL DEFAULT 1.0, " +
                "scale INTEGER NOT NULL DEFAULT 2, " +
                "rate_decimal TEXT NOT NULL DEFAULT '1', " +
                "updated_at TEXT DEFAULT '', " +
                "is_default INTEGER DEFAULT 0);");
    }

    private void seedCurrenciesForFreshInstall(SQLiteDatabase db) {
        // Fresh install: GTQ suggested initially; rates labeled explicitly as editable reference values
        String refLabel = "Tasa manual de referencia";
        insertCurrencySeed(db, "GTQ", "Q", "Quetzal Guatemalteco", 2, "1", refLabel, 1);
        insertCurrencySeed(db, "USD", "US$", "Dólar Estadounidense", 2, "7.75", refLabel, 0);
        insertCurrencySeed(db, "EUR", "€", "Euro", 2, "8.40", refLabel, 0);
        insertCurrencySeed(db, "MXN", "$", "Peso Mexicano", 2, "0.39", refLabel, 0);
        insertCurrencySeed(db, "BRL", "R$", "Real Brasileño", 2, "1.35", refLabel, 0);
        insertCurrencySeed(db, "CLP", "CLP$", "Peso Chileno", 0, "0.008", refLabel, 0);
    }

    private void insertCurrencySeed(SQLiteDatabase db, String code, String symbol, String name,
                                    int scale, String rateDec, String updatedAt, int isDefault) {
        ContentValues cv = new ContentValues();
        cv.put("code", code);
        cv.put("symbol", symbol);
        cv.put("name", name);
        cv.put("scale", scale);
        cv.put("rate_decimal", rateDec);
        cv.put("exchange_rate", Double.parseDouble(rateDec));
        cv.put("updated_at", updatedAt);
        cv.put("is_default", isDefault);
        db.insertWithOnConflict(TABLE_CURRENCIES, null, cv, SQLiteDatabase.CONFLICT_IGNORE);
    }

    private void createRecurringOccurrencesTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_OCCURRENCES + " (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "recurring_id INTEGER NOT NULL, " +
                "period_key TEXT NOT NULL, " +
                "scheduled_date TEXT NOT NULL, " +
                "effective_date TEXT NOT NULL, " +
                "created_at TEXT NOT NULL, " +
                "transaction_uuid TEXT NOT NULL, " +
                "status TEXT NOT NULL, " +
                "UNIQUE(recurring_id, period_key));");
    }

    private void createNotificationTables(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_NOTIF_EVENTS + " (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "event_fingerprint TEXT NOT NULL UNIQUE, " +
                "package_name TEXT NOT NULL, " +
                "posted_at INTEGER NOT NULL, " +
                "processed_at TEXT NOT NULL, " +
                "outcome TEXT NOT NULL, " +
                "transaction_uuid TEXT);");

        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_PENDING_NOTIFS + " (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "event_fingerprint TEXT NOT NULL UNIQUE, " +
                "source_type TEXT NOT NULL, " +
                "app_name TEXT NOT NULL, " +
                "merchant_hint TEXT, " +
                "suggested_category TEXT NOT NULL, " +
                "suggested_account_id INTEGER, " +
                "detected_amount_minor INTEGER NOT NULL DEFAULT 0, " +
                "detected_currency_code TEXT NOT NULL DEFAULT 'GTQ', " +
                "detected_currency_scale INTEGER NOT NULL DEFAULT 2, " +
                "ambiguity_reason TEXT, " +
                "status TEXT NOT NULL DEFAULT 'PENDING', " +
                "created_at TEXT NOT NULL, " +
                "linked_tx_uuid TEXT);");
    }

    private void createPhase2Tables(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_ACCOUNTS + " (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "uuid TEXT NOT NULL UNIQUE, " +
                "name TEXT NOT NULL, " +
                "type TEXT NOT NULL, " +
                "currency_code TEXT NOT NULL DEFAULT 'GTQ', " +
                "currency_scale INTEGER NOT NULL DEFAULT 2, " +
                "initial_balance_minor INTEGER NOT NULL DEFAULT 0, " +
                "credit_limit_minor INTEGER NOT NULL DEFAULT 0, " +
                "cut_off_day INTEGER NOT NULL DEFAULT 0, " +
                "payment_due_day INTEGER NOT NULL DEFAULT 0, " +
                "icon TEXT NOT NULL DEFAULT '🏦', " +
                "color_hex TEXT NOT NULL DEFAULT '#5E72E4', " +
                "is_archived INTEGER NOT NULL DEFAULT 0, " +
                "created_at TEXT NOT NULL);");

        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_CATEGORIES + " (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "uuid TEXT NOT NULL UNIQUE, " +
                "name TEXT NOT NULL, " +
                "type TEXT NOT NULL DEFAULT 'EXPENSE', " +
                "parent_id INTEGER, " +
                "icon TEXT DEFAULT '•', " +
                "color_hex TEXT DEFAULT '#5E72E4', " +
                "is_archived INTEGER NOT NULL DEFAULT 0);");

        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_TRANSFERS + " (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "uuid TEXT NOT NULL UNIQUE, " +
                "from_account_id INTEGER NOT NULL, " +
                "to_account_id INTEGER NOT NULL, " +
                "from_amount_minor INTEGER NOT NULL, " +
                "from_currency_code TEXT NOT NULL, " +
                "from_currency_scale INTEGER NOT NULL DEFAULT 2, " +
                "to_amount_minor INTEGER NOT NULL, " +
                "to_currency_code TEXT NOT NULL, " +
                "to_currency_scale INTEGER NOT NULL DEFAULT 2, " +
                "exchange_rate_decimal TEXT NOT NULL DEFAULT '1', " +
                "fee_amount_minor INTEGER NOT NULL DEFAULT 0, " +
                "fee_base_amount_minor INTEGER NOT NULL DEFAULT 0, " +
                "date TEXT NOT NULL, " +
                "month_year TEXT NOT NULL, " +
                "description TEXT, " +
                "is_card_payment INTEGER NOT NULL DEFAULT 0, " +
                "created_at TEXT NOT NULL);");

        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_MERCHANT_RULES + " (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "uuid TEXT NOT NULL UNIQUE, " +
                "merchant_pattern TEXT NOT NULL UNIQUE, " +
                "target_category TEXT NOT NULL, " +
                "target_account_id INTEGER, " +
                "updated_at TEXT NOT NULL);");
    }

    private long seedDefaultAccountIfEmpty(SQLiteDatabase db, String baseCode, int baseScale) {
        Cursor c = db.rawQuery("SELECT id FROM " + TABLE_ACCOUNTS + " ORDER BY id ASC LIMIT 1", null);
        if (c != null) {
            try {
                if (c.moveToFirst()) return c.getLong(0);
            } finally {
                c.close();
            }
        }
        ContentValues cv = new ContentValues();
        cv.put("uuid", UUID.randomUUID().toString());
        cv.put("name", "Cuenta Principal");
        cv.put("type", AccountItem.TYPE_BANK);
        cv.put("currency_code", baseCode != null ? baseCode.toUpperCase(Locale.US) : "GTQ");
        cv.put("currency_scale", MoneyUtils.clampScale(baseScale));
        cv.put("initial_balance_minor", 0L); // 0 so migrated historical balance remains 100% identical!
        cv.put("credit_limit_minor", 0L);
        cv.put("cut_off_day", 0);
        cv.put("payment_due_day", 0);
        cv.put("icon", "🏦");
        cv.put("color_hex", "#5E72E4");
        cv.put("is_archived", 0);
        cv.put("created_at", getCurrentDateTime());
        long mainId = db.insertOrThrow(TABLE_ACCOUNTS, null, cv);

        // Also seed a Cash account on brand-new empty DBs? Wait: only if no transactions exist yet!
        Cursor txCountCur = db.rawQuery("SELECT name FROM sqlite_master WHERE type='table' AND name='" + TABLE_TRANSACTIONS + "'", null);
        boolean hasTxTable = false;
        if (txCountCur != null) {
            try { hasTxTable = txCountCur.moveToFirst(); } finally { txCountCur.close(); }
        }
        if (!hasTxTable) {
            ContentValues cashCv = new ContentValues();
            cashCv.put("uuid", UUID.randomUUID().toString());
            cashCv.put("name", "Efectivo");
            cashCv.put("type", AccountItem.TYPE_CASH);
            cashCv.put("currency_code", baseCode != null ? baseCode.toUpperCase(Locale.US) : "GTQ");
            cashCv.put("currency_scale", MoneyUtils.clampScale(baseScale));
            cashCv.put("initial_balance_minor", 0L);
            cashCv.put("credit_limit_minor", 0L);
            cashCv.put("cut_off_day", 0);
            cashCv.put("payment_due_day", 0);
            cashCv.put("icon", "💵");
            cashCv.put("color_hex", "#2DCE89");
            cashCv.put("is_archived", 0);
            cashCv.put("created_at", getCurrentDateTime());
            db.insertWithOnConflict(TABLE_ACCOUNTS, null, cashCv, SQLiteDatabase.CONFLICT_IGNORE);
        }
        return mainId;
    }

    private void seedStandardCategoriesIfEmpty(SQLiteDatabase db) {
        Cursor c = db.rawQuery("SELECT COUNT(*) FROM " + TABLE_CATEGORIES, null);
        int count = 0;
        if (c != null) {
            try { if (c.moveToFirst()) count = c.getInt(0); } finally { c.close(); }
        }
        if (count > 0) return;

        String[][] defaults = new String[][]{
                {"General", CategoryItem.TYPE_BOTH, "📌", "#5E72E4"},
                {"Alimentación", CategoryItem.TYPE_EXPENSE, "🍽️", "#FB6340"},
                {"Supermercado", CategoryItem.TYPE_EXPENSE, "🛒", "#F5365C"},
                {"Comida / Delivery", CategoryItem.TYPE_EXPENSE, "🍔", "#FB6340"},
                {"Transporte", CategoryItem.TYPE_EXPENSE, "🚗", "#11CDEF"},
                {"Compras", CategoryItem.TYPE_EXPENSE, "🛍️", "#5E72E4"},
                {"Servicios", CategoryItem.TYPE_EXPENSE, "💡", "#F5365C"},
                {"Suscripciones", CategoryItem.TYPE_EXPENSE, "🔄", "#8965E0"},
                {"Salud", CategoryItem.TYPE_EXPENSE, "💊", "#2DCE89"},
                {"Vivienda", CategoryItem.TYPE_EXPENSE, "🏠", "#5E72E4"},
                {"Comisiones", CategoryItem.TYPE_EXPENSE, "🏦", "#8898AA"},
                {"Salario", CategoryItem.TYPE_INCOME, "💼", "#2DCE89"},
                {"Ventas / Otros Ingresos", CategoryItem.TYPE_INCOME, "💰", "#2DCE89"}
        };
        for (String[] row : defaults) {
            ContentValues cv = new ContentValues();
            cv.put("uuid", UUID.randomUUID().toString());
            cv.put("name", row[0]);
            cv.put("type", row[1]);
            cv.put("icon", row[2]);
            cv.put("color_hex", row[3]);
            cv.put("is_archived", 0);
            db.insertWithOnConflict(TABLE_CATEGORIES, null, cv, SQLiteDatabase.CONFLICT_IGNORE);
        }
    }

    private void createPhase3Tables(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_BUDGETS + " (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "uuid TEXT NOT NULL UNIQUE, " +
                "category_name TEXT NOT NULL, " +
                "category_id INTEGER, " +
                "limit_minor INTEGER NOT NULL DEFAULT 0, " +
                "currency_code TEXT NOT NULL DEFAULT 'GTQ', " +
                "currency_scale INTEGER NOT NULL DEFAULT 2, " +
                "alert_80_enabled INTEGER NOT NULL DEFAULT 1, " +
                "alert_100_enabled INTEGER NOT NULL DEFAULT 1, " +
                "last_alert_80_month TEXT DEFAULT '', " +
                "last_alert_100_month TEXT DEFAULT '', " +
                "is_active INTEGER NOT NULL DEFAULT 1);");
    }

    private void createPhase4Tables(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_SAVINGS_GOALS + " (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "uuid TEXT NOT NULL UNIQUE, " +
                "name TEXT NOT NULL, " +
                "target_amount_minor INTEGER NOT NULL DEFAULT 0, " +
                "saved_amount_minor INTEGER NOT NULL DEFAULT 0, " +
                "currency_code TEXT NOT NULL DEFAULT 'GTQ', " +
                "currency_scale INTEGER NOT NULL DEFAULT 2, " +
                "target_date TEXT DEFAULT '', " +
                "linked_account_id INTEGER, " +
                "is_archived INTEGER NOT NULL DEFAULT 0, " +
                "created_at TEXT NOT NULL DEFAULT '');");

        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_GOAL_CONTRIBUTIONS + " (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "uuid TEXT NOT NULL UNIQUE, " +
                "goal_id INTEGER NOT NULL, " +
                "type TEXT NOT NULL DEFAULT 'CONTRIBUTE', " +
                "amount_minor INTEGER NOT NULL DEFAULT 0, " +
                "currency_code TEXT NOT NULL DEFAULT 'GTQ', " +
                "currency_scale INTEGER NOT NULL DEFAULT 2, " +
                "date TEXT NOT NULL, " +
                "note TEXT DEFAULT '', " +
                "linked_transfer_id INTEGER);");
    }

    private void createIndexes(SQLiteDatabase db) {
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_tx_uuid ON " + TABLE_TRANSACTIONS + "(uuid);");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_tx_month_type_base ON " + TABLE_TRANSACTIONS + "(month_year, type, base_currency_code);");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_tx_date ON " + TABLE_TRANSACTIONS + "(date);");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_tx_category ON " + TABLE_TRANSACTIONS + "(category);");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_tx_source ON " + TABLE_TRANSACTIONS + "(source);");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_tx_account ON " + TABLE_TRANSACTIONS + "(account_id);");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_tx_transfer ON " + TABLE_TRANSACTIONS + "(transfer_id);");
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_fixed_uuid ON " + TABLE_FIXED + "(uuid);");
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_rem_uuid ON " + TABLE_REMINDERS + "(uuid);");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_pending_status ON " + TABLE_PENDING_NOTIFS + "(status);");
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_acct_uuid ON " + TABLE_ACCOUNTS + "(uuid);");
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_cat_uuid ON " + TABLE_CATEGORIES + "(uuid);");
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_trf_uuid ON " + TABLE_TRANSFERS + "(uuid);");
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_budget_uuid ON " + TABLE_BUDGETS + "(uuid);");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_budget_cat ON " + TABLE_BUDGETS + "(category_name);");
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_goal_uuid ON " + TABLE_SAVINGS_GOALS + "(uuid);");
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_goal_contrib_uuid ON " + TABLE_GOAL_CONTRIBUTIONS + "(uuid);");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_goal_contrib_goal ON " + TABLE_GOAL_CONTRIBUTIONS + "(goal_id);");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_pet_events_type ON " + TABLE_PET_EVENTS + "(event_type, period_key);");
    }

    private void createPhase8Tables(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_PET_EVENTS + " (" +
                "event_key TEXT PRIMARY KEY, " +
                "event_type TEXT NOT NULL, " +
                "period_key TEXT NOT NULL, " +
                "entity_key TEXT DEFAULT '', " +
                "rations INTEGER NOT NULL DEFAULT 1, " +
                "created_at TEXT NOT NULL);");
    }

    private static boolean hasColumn(SQLiteDatabase db, String tableName, String columnName) {
        Cursor c = db.rawQuery("PRAGMA table_info(" + tableName + ")", null);
        if (c != null) {
            try {
                int nameIdx = c.getColumnIndex("name");
                while (c.moveToNext()) {
                    if (nameIdx >= 0 && columnName.equalsIgnoreCase(c.getString(nameIdx))) {
                        return true;
                    }
                }
            } finally {
                c.close();
            }
        }
        return false;
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // SQLiteOpenHelper wraps onUpgrade inside an exclusive transaction:
        // any unhandled SQLException/RuntimeException rolls back the entire upgrade cleanly.
        if (oldVersion < 2) {
            createCurrenciesTable(db);
            // Existing v1 user had MXN as implicit currency — preserve MXN as default for existing users!
            insertCurrencySeed(db, "MXN", "$", "Peso Mexicano", 2, "1", "Migrado v1", 1);
            insertCurrencySeed(db, "USD", "US$", "Dólar Estadounidense", 2, "20", "Tasa manual de referencia", 0);
            insertCurrencySeed(db, "EUR", "€", "Euro", 2, "21.5", "Tasa manual de referencia", 0);

            if (!hasColumn(db, TABLE_TRANSACTIONS, "currency_code")) {
                db.execSQL("ALTER TABLE " + TABLE_TRANSACTIONS + " ADD COLUMN currency_code TEXT DEFAULT 'MXN';");
            }
            if (!hasColumn(db, TABLE_TRANSACTIONS, "original_amount")) {
                db.execSQL("ALTER TABLE " + TABLE_TRANSACTIONS + " ADD COLUMN original_amount REAL DEFAULT 0;");
            }
            if (!hasColumn(db, TABLE_TRANSACTIONS, "exchange_rate")) {
                db.execSQL("ALTER TABLE " + TABLE_TRANSACTIONS + " ADD COLUMN exchange_rate REAL DEFAULT 1.0;");
            }
            db.execSQL("UPDATE " + TABLE_TRANSACTIONS + " SET original_amount = amount, currency_code = 'MXN', exchange_rate = 1.0 WHERE original_amount IS NULL OR original_amount = 0;");

            if (!hasColumn(db, TABLE_FIXED, "currency_code")) {
                db.execSQL("ALTER TABLE " + TABLE_FIXED + " ADD COLUMN currency_code TEXT DEFAULT 'MXN';");
            }
        }

        if (oldVersion < 3) {
            // 1. Upgrade currencies table without altering existing user's default currency
            createCurrenciesTable(db);
            if (!hasColumn(db, TABLE_CURRENCIES, "scale")) {
                db.execSQL("ALTER TABLE " + TABLE_CURRENCIES + " ADD COLUMN scale INTEGER NOT NULL DEFAULT 2;");
            }
            if (!hasColumn(db, TABLE_CURRENCIES, "rate_decimal")) {
                db.execSQL("ALTER TABLE " + TABLE_CURRENCIES + " ADD COLUMN rate_decimal TEXT NOT NULL DEFAULT '1';");
            }
            if (!hasColumn(db, TABLE_CURRENCIES, "updated_at")) {
                db.execSQL("ALTER TABLE " + TABLE_CURRENCIES + " ADD COLUMN updated_at TEXT DEFAULT '';");
            }

            // Backfill rate_decimal and scale for existing currencies
            Cursor curCursor = db.rawQuery("SELECT id, code, exchange_rate, is_default FROM " + TABLE_CURRENCIES, null);
            String existingBaseCode = "MXN";
            int existingBaseScale = 2;
            if (curCursor != null) {
                try {
                    while (curCursor.moveToNext()) {
                        long cid = curCursor.getLong(0);
                        String ccode = curCursor.getString(1);
                        double crate = curCursor.getDouble(2);
                        int cdef = curCursor.getInt(3);
                        int cscale = MoneyUtils.getDefaultScaleForCurrency(ccode);
                        String rateStr = (cdef == 1 || crate <= 0)
                                ? "1"
                                : MoneyUtils.normalizeRateString(new BigDecimal(String.format(Locale.US, "%.6f", crate)));
                        ContentValues ucv = new ContentValues();
                        ucv.put("scale", cscale);
                        ucv.put("rate_decimal", rateStr);
                        ucv.put("updated_at", "Migrado v1.3");
                        db.update(TABLE_CURRENCIES, ucv, "id = ?", new String[]{String.valueOf(cid)});
                        if (cdef == 1) {
                            existingBaseCode = ccode;
                            existingBaseScale = cscale;
                        }
                    }
                } finally {
                    curCursor.close();
                }
            }

            // Add GTQ, BRL, CLP as available non-default currencies for existing users
            String refNote = "Tasa manual editable";
            insertCurrencySeed(db, "GTQ", "Q", "Quetzal Guatemalteco", 2, "1", refNote, 0);
            insertCurrencySeed(db, "BRL", "R$", "Real Brasileño", 2, "1", refNote, 0);
            insertCurrencySeed(db, "CLP", "CLP$", "Peso Chileno", 0, "1", refNote, 0);

            // 2. Upgrade transactions table to integer minor units + UUID + historical base
            if (!hasColumn(db, TABLE_TRANSACTIONS, "uuid")) {
                db.execSQL("ALTER TABLE " + TABLE_TRANSACTIONS + " ADD COLUMN uuid TEXT;");
            }
            if (!hasColumn(db, TABLE_TRANSACTIONS, "original_amount_minor")) {
                db.execSQL("ALTER TABLE " + TABLE_TRANSACTIONS + " ADD COLUMN original_amount_minor INTEGER NOT NULL DEFAULT 0;");
            }
            if (!hasColumn(db, TABLE_TRANSACTIONS, "currency_scale")) {
                db.execSQL("ALTER TABLE " + TABLE_TRANSACTIONS + " ADD COLUMN currency_scale INTEGER NOT NULL DEFAULT 2;");
            }
            if (!hasColumn(db, TABLE_TRANSACTIONS, "base_amount_minor")) {
                db.execSQL("ALTER TABLE " + TABLE_TRANSACTIONS + " ADD COLUMN base_amount_minor INTEGER NOT NULL DEFAULT 0;");
            }
            if (!hasColumn(db, TABLE_TRANSACTIONS, "base_currency_code")) {
                db.execSQL("ALTER TABLE " + TABLE_TRANSACTIONS + " ADD COLUMN base_currency_code TEXT NOT NULL DEFAULT '" + existingBaseCode + "';");
            }
            if (!hasColumn(db, TABLE_TRANSACTIONS, "base_currency_scale")) {
                db.execSQL("ALTER TABLE " + TABLE_TRANSACTIONS + " ADD COLUMN base_currency_scale INTEGER NOT NULL DEFAULT " + existingBaseScale + ";");
            }
            if (!hasColumn(db, TABLE_TRANSACTIONS, "exchange_rate_decimal")) {
                db.execSQL("ALTER TABLE " + TABLE_TRANSACTIONS + " ADD COLUMN exchange_rate_decimal TEXT NOT NULL DEFAULT '1';");
            }
            if (!hasColumn(db, TABLE_TRANSACTIONS, "recurring_occurrence_id")) {
                db.execSQL("ALTER TABLE " + TABLE_TRANSACTIONS + " ADD COLUMN recurring_occurrence_id INTEGER;");
            }

            Cursor txCursor = db.rawQuery(
                    "SELECT id, uuid, amount, currency_code, original_amount, exchange_rate, category, source, description FROM " + TABLE_TRANSACTIONS,
                    null);
            if (txCursor != null) {
                try {
                    while (txCursor.moveToNext()) {
                        long tid = txCursor.getLong(0);
                        String tuuid = txCursor.getString(1);
                        double tAmt = txCursor.getDouble(2);
                        String tCur = txCursor.getString(3);
                        double tOrig = txCursor.getDouble(4);
                        double tRate = txCursor.getDouble(5);
                        String tCat = txCursor.getString(6);
                        String tSrc = txCursor.getString(7);
                        String tDesc = txCursor.getString(8);

                        if (tuuid == null || tuuid.trim().isEmpty()) {
                            tuuid = UUID.randomUUID().toString();
                        }
                        if (tCur == null || tCur.trim().isEmpty()) {
                            tCur = existingBaseCode;
                        }
                        int curScale = getScaleForCodeInternal(db, tCur);
                        long baseMinor = MoneyUtils.legacyDoubleToMinor(tAmt, existingBaseScale);
                        long origMinor = (tOrig > 0)
                                ? MoneyUtils.legacyDoubleToMinor(tOrig, curScale)
                                : MoneyUtils.legacyDoubleToMinor(tAmt, curScale);
                        String rateDec = (tRate > 0 && !tCur.equalsIgnoreCase(existingBaseCode))
                                ? MoneyUtils.normalizeRateString(new BigDecimal(String.format(Locale.US, "%.6f", tRate)))
                                : "1";

                        // Separate provenance ('GOOGLE_WALLET') from financial category
                        if ("GOOGLE_WALLET".equalsIgnoreCase(tSrc) && "Google Wallet".equalsIgnoreCase(tCat)) {
                            tCat = NotificationIdempotencyUtils.inferFinancialCategory(tDesc, "Compras");
                        }

                        ContentValues cv = new ContentValues();
                        cv.put("uuid", tuuid);
                        cv.put("currency_code", tCur.toUpperCase(Locale.US));
                        cv.put("currency_scale", curScale);
                        cv.put("original_amount_minor", origMinor);
                        cv.put("base_amount_minor", baseMinor);
                        cv.put("base_currency_code", existingBaseCode);
                        cv.put("base_currency_scale", existingBaseScale);
                        cv.put("exchange_rate_decimal", rateDec);
                        cv.put("category", tCat);
                        db.update(TABLE_TRANSACTIONS, cv, "id = ?", new String[]{String.valueOf(tid)});
                    }
                } finally {
                    txCursor.close();
                }
            }

            // 3. Upgrade fixed_transactions & create recurring_occurrences
            createRecurringOccurrencesTable(db);
            if (!hasColumn(db, TABLE_FIXED, "uuid")) {
                db.execSQL("ALTER TABLE " + TABLE_FIXED + " ADD COLUMN uuid TEXT;");
            }
            if (!hasColumn(db, TABLE_FIXED, "amount_minor")) {
                db.execSQL("ALTER TABLE " + TABLE_FIXED + " ADD COLUMN amount_minor INTEGER NOT NULL DEFAULT 0;");
            }
            if (!hasColumn(db, TABLE_FIXED, "currency_scale")) {
                db.execSQL("ALTER TABLE " + TABLE_FIXED + " ADD COLUMN currency_scale INTEGER NOT NULL DEFAULT 2;");
            }
            if (!hasColumn(db, TABLE_FIXED, "start_date")) {
                db.execSQL("ALTER TABLE " + TABLE_FIXED + " ADD COLUMN start_date TEXT DEFAULT '';");
            }
            if (!hasColumn(db, TABLE_FIXED, "frequency")) {
                db.execSQL("ALTER TABLE " + TABLE_FIXED + " ADD COLUMN frequency TEXT DEFAULT 'MONTHLY';");
            }

            String todayIso = getTodayDatePrefix();
            String nowTs = getCurrentDateTime();
            Cursor fxCursor = db.rawQuery(
                    "SELECT id, uuid, amount, currency_code, day_of_month, last_applied_month FROM " + TABLE_FIXED,
                    null);
            if (fxCursor != null) {
                try {
                    while (fxCursor.moveToNext()) {
                        long fid = fxCursor.getLong(0);
                        String fuuid = fxCursor.getString(1);
                        double famt = fxCursor.getDouble(2);
                        String fcur = fxCursor.getString(3);
                        int fday = fxCursor.getInt(4);
                        String flast = fxCursor.getString(5);

                        if (fuuid == null || fuuid.trim().isEmpty()) fuuid = UUID.randomUUID().toString();
                        if (fcur == null || fcur.trim().isEmpty()) fcur = existingBaseCode;
                        int fscale = getScaleForCodeInternal(db, fcur);
                        long fminor = MoneyUtils.legacyDoubleToMinor(famt, fscale);
                        String fstart = (flast != null && flast.length() >= 7)
                                ? RecurrenceCalendarUtils.formatScheduledDate(flast.substring(0, 7), fday)
                                : todayIso;

                        ContentValues cv = new ContentValues();
                        cv.put("uuid", fuuid);
                        cv.put("currency_code", fcur.toUpperCase(Locale.US));
                        cv.put("currency_scale", fscale);
                        cv.put("amount_minor", fminor);
                        cv.put("start_date", fstart);
                        cv.put("frequency", "MONTHLY");
                        db.update(TABLE_FIXED, cv, "id = ?", new String[]{String.valueOf(fid)});

                        // Seed occurrence row for last_applied_month so UNIQUE(recurring_id, period_key) protects it
                        if (flast != null && flast.length() >= 7) {
                            String pKey = flast.substring(0, 7);
                            ContentValues ocv = new ContentValues();
                            ocv.put("recurring_id", fid);
                            ocv.put("period_key", pKey);
                            ocv.put("scheduled_date", RecurrenceCalendarUtils.formatScheduledDate(pKey, fday));
                            ocv.put("effective_date", todayIso);
                            ocv.put("created_at", nowTs);
                            ocv.put("transaction_uuid", "migrated-" + fid + "-" + pKey);
                            ocv.put("status", "APPLIED");
                            db.insertWithOnConflict(TABLE_OCCURRENCES, null, ocv, SQLiteDatabase.CONFLICT_IGNORE);
                        }
                    }
                } finally {
                    fxCursor.close();
                }
            }

            // 4. Upgrade reminders table
            if (!hasColumn(db, TABLE_REMINDERS, "uuid")) {
                db.execSQL("ALTER TABLE " + TABLE_REMINDERS + " ADD COLUMN uuid TEXT;");
            }
            if (!hasColumn(db, TABLE_REMINDERS, "amount_minor")) {
                db.execSQL("ALTER TABLE " + TABLE_REMINDERS + " ADD COLUMN amount_minor INTEGER NOT NULL DEFAULT 0;");
            }
            if (!hasColumn(db, TABLE_REMINDERS, "currency_code")) {
                db.execSQL("ALTER TABLE " + TABLE_REMINDERS + " ADD COLUMN currency_code TEXT NOT NULL DEFAULT '" + existingBaseCode + "';");
            }
            if (!hasColumn(db, TABLE_REMINDERS, "currency_scale")) {
                db.execSQL("ALTER TABLE " + TABLE_REMINDERS + " ADD COLUMN currency_scale INTEGER NOT NULL DEFAULT " + existingBaseScale + ";");
            }

            Cursor remCursor = db.rawQuery("SELECT id, uuid, amount FROM " + TABLE_REMINDERS, null);
            if (remCursor != null) {
                try {
                    while (remCursor.moveToNext()) {
                        long rid = remCursor.getLong(0);
                        String ruuid = remCursor.getString(1);
                        double ramt = remCursor.getDouble(2);
                        if (ruuid == null || ruuid.trim().isEmpty()) ruuid = UUID.randomUUID().toString();
                        long rminor = MoneyUtils.legacyDoubleToMinor(ramt, existingBaseScale);

                        ContentValues cv = new ContentValues();
                        cv.put("uuid", ruuid);
                        cv.put("amount_minor", rminor);
                        cv.put("currency_code", existingBaseCode);
                        cv.put("currency_scale", existingBaseScale);
                        db.update(TABLE_REMINDERS, cv, "id = ?", new String[]{String.valueOf(rid)});
                    }
                } finally {
                    remCursor.close();
                }
            }

            // 5. Migrate monthly_expense_limit to minor units & preserve existing user state
            double legacyLimit = 0;
            Cursor limCur = db.rawQuery("SELECT value FROM " + TABLE_SETTINGS + " WHERE key = 'monthly_expense_limit'", null);
            if (limCur != null) {
                try {
                    if (limCur.moveToFirst()) {
                        try { legacyLimit = Double.parseDouble(limCur.getString(0)); } catch (Exception ignored) {}
                    }
                } finally {
                    limCur.close();
                }
            }
            long limitMinor = legacyLimit > 0 ? MoneyUtils.legacyDoubleToMinor(legacyLimit, existingBaseScale) : 0L;
            db.execSQL("INSERT OR REPLACE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('monthly_expense_limit_minor', '" + limitMinor + "');");
            db.execSQL("INSERT OR IGNORE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('transport_notif_enabled', '1');");
            db.execSQL("INSERT OR IGNORE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('shopping_notif_enabled', '1');");
            db.execSQL("INSERT OR IGNORE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('wallet_auto_save', '1');");
            db.execSQL("INSERT OR IGNORE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('daily_checkin_enabled', '0');");
            db.execSQL("INSERT OR IGNORE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('daily_checkin_hour', '21');");
            db.execSQL("INSERT OR IGNORE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('daily_checkin_minute', '0');");
            // Existing upgraded user already has their currency configured — do not override!
            db.execSQL("INSERT OR REPLACE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('initial_currency_configured', '1');");

            // 6. Create notification tables & indexes
            createNotificationTables(db);
        }

        if (oldVersion < 4) {
            // Determine active default currency so default migrated account matches user's currency
            String activeBaseCode = "MXN";
            int activeBaseScale = 2;
            Cursor defCurCursor = db.rawQuery(
                    "SELECT code, scale FROM " + TABLE_CURRENCIES + " WHERE is_default = 1 LIMIT 1", null);
            if (defCurCursor != null) {
                try {
                    if (defCurCursor.moveToFirst()) {
                        activeBaseCode = defCurCursor.getString(0);
                        activeBaseScale = defCurCursor.getInt(1);
                    }
                } finally {
                    defCurCursor.close();
                }
            }

            createPhase2Tables(db);
            long defaultAccountId = seedDefaultAccountIfEmpty(db, activeBaseCode, activeBaseScale);
            seedStandardCategoriesIfEmpty(db);

            if (!hasColumn(db, TABLE_TRANSACTIONS, "account_id")) {
                db.execSQL("ALTER TABLE " + TABLE_TRANSACTIONS + " ADD COLUMN account_id INTEGER;");
            }
            if (!hasColumn(db, TABLE_TRANSACTIONS, "category_id")) {
                db.execSQL("ALTER TABLE " + TABLE_TRANSACTIONS + " ADD COLUMN category_id INTEGER;");
            }
            if (!hasColumn(db, TABLE_TRANSACTIONS, "transfer_id")) {
                db.execSQL("ALTER TABLE " + TABLE_TRANSACTIONS + " ADD COLUMN transfer_id INTEGER;");
            }
            if (!hasColumn(db, TABLE_FIXED, "account_id")) {
                db.execSQL("ALTER TABLE " + TABLE_FIXED + " ADD COLUMN account_id INTEGER;");
            }
            if (!hasColumn(db, TABLE_FIXED, "category_id")) {
                db.execSQL("ALTER TABLE " + TABLE_FIXED + " ADD COLUMN category_id INTEGER;");
            }
            if (!hasColumn(db, TABLE_PENDING_NOTIFS, "suggested_account_id")) {
                db.execSQL("ALTER TABLE " + TABLE_PENDING_NOTIFS + " ADD COLUMN suggested_account_id INTEGER;");
            }

            // Migrate all existing transactions & recurring rules to the default account (initial_balance_minor = 0)
            // so account balance = 0 + ingresos - gastos == exact historical balance!
            db.execSQL("UPDATE " + TABLE_TRANSACTIONS + " SET account_id = " + defaultAccountId + " WHERE account_id IS NULL;");
            db.execSQL("UPDATE " + TABLE_FIXED + " SET account_id = " + defaultAccountId + " WHERE account_id IS NULL;");

            // Register and link all distinct existing categories so historical references are preserved
            Cursor distCat = db.rawQuery(
                    "SELECT DISTINCT TRIM(COALESCE(NULLIF(TRIM(category), ''), 'General')), type FROM " + TABLE_TRANSACTIONS,
                    null);
            if (distCat != null) {
                try {
                    while (distCat.moveToNext()) {
                        String cname = distCat.getString(0);
                        String ctype = distCat.getString(1);
                        long catId = ensureCategoryExistsInternal(db, cname, ctype);
                        ContentValues ucv = new ContentValues();
                        ucv.put("category_id", catId);
                        db.update(TABLE_TRANSACTIONS, ucv,
                                "category_id IS NULL AND LOWER(TRIM(COALESCE(NULLIF(TRIM(category), ''), 'General'))) = LOWER(TRIM(?))",
                                new String[]{cname});
                    }
                } finally {
                    distCat.close();
                }
            }
        }

        if (oldVersion < 5) {
            createPhase3Tables(db);
            db.execSQL("INSERT OR IGNORE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('budget_alert_80_enabled', '1');");
            db.execSQL("INSERT OR IGNORE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('budget_alert_100_enabled', '1');");
            db.execSQL("INSERT OR IGNORE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('dark_mode_enabled', '0');");
        }

        if (oldVersion < 6) {
            createPhase4Tables(db);
            db.execSQL("INSERT OR IGNORE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('risk_alerts_enabled', '1');");
            db.execSQL("INSERT OR IGNORE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('hide_amounts_lockscreen', '1');");
        }

        if (oldVersion < 7) {
            createPhase8Tables(db);
            db.execSQL("INSERT OR IGNORE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('pet_enabled', '1');");
        }

        // Create all indexes ONCE after all tables for target schema version exist!
        createIndexes(db);
    }

    private long ensureCategoryExistsInternal(SQLiteDatabase db, String name, String txType) {
        String cleanName = (name != null && !name.trim().isEmpty()) ? name.trim() : "General";
        Cursor c = db.rawQuery(
                "SELECT id FROM " + TABLE_CATEGORIES + " WHERE LOWER(TRIM(name)) = LOWER(TRIM(?)) LIMIT 1",
                new String[]{cleanName});
        if (c != null) {
            try {
                if (c.moveToFirst()) return c.getLong(0);
            } finally {
                c.close();
            }
        }
        ContentValues cv = new ContentValues();
        cv.put("uuid", UUID.randomUUID().toString());
        cv.put("name", cleanName);
        cv.put("type", Transaction.TYPE_INCOME.equalsIgnoreCase(txType) ? CategoryItem.TYPE_INCOME : CategoryItem.TYPE_EXPENSE);
        cv.put("icon", "•");
        cv.put("color_hex", "#5E72E4");
        cv.put("is_archived", 0);
        return db.insertOrThrow(TABLE_CATEGORIES, null, cv);
    }

    private int getScaleForCodeInternal(SQLiteDatabase db, String code) {
        if (code == null) return 2;
        Cursor c = db.rawQuery("SELECT scale FROM " + TABLE_CURRENCIES + " WHERE UPPER(code) = UPPER(?) LIMIT 1",
                new String[]{code.trim()});
        if (c != null) {
            try {
                if (c.moveToFirst()) return MoneyUtils.clampScale(c.getInt(0));
            } finally {
                c.close();
            }
        }
        return MoneyUtils.getDefaultScaleForCurrency(code);
    }

    // -------------------- CURRENCIES --------------------

    public List<CurrencyItem> getAllCurrencies() {
        List<CurrencyItem> list = new ArrayList<>();
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT * FROM " + TABLE_CURRENCIES + " ORDER BY is_default DESC, code ASC", null);
        if (c != null) {
            try {
                while (c.moveToNext()) {
                    list.add(readCurrencyFromCursor(c));
                }
            } finally {
                c.close();
            }
        }
        return list;
    }

    public CurrencyItem getDefaultCurrency() {
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT * FROM " + TABLE_CURRENCIES + " WHERE is_default = 1 LIMIT 1", null);
        if (c != null) {
            try {
                if (c.moveToFirst()) return readCurrencyFromCursor(c);
            } finally {
                c.close();
            }
        }
        List<CurrencyItem> all = getAllCurrencies();
        if (!all.isEmpty()) return all.get(0);
        return new CurrencyItem("GTQ", "Q", "Quetzal Guatemalteco", 2, "1", "", 1);
    }

    public CurrencyItem getCurrencyByCode(String code) {
        if (code == null || code.trim().isEmpty()) return getDefaultCurrency();
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT * FROM " + TABLE_CURRENCIES + " WHERE UPPER(code) = UPPER(?) LIMIT 1",
                new String[]{code.trim()});
        if (c != null) {
            try {
                if (c.moveToFirst()) return readCurrencyFromCursor(c);
            } finally {
                c.close();
            }
        }
        return null;
    }

    private CurrencyItem readCurrencyFromCursor(Cursor c) {
        CurrencyItem item = new CurrencyItem();
        item.id = c.getLong(c.getColumnIndexOrThrow("id"));
        item.code = c.getString(c.getColumnIndexOrThrow("code"));
        item.symbol = c.getString(c.getColumnIndexOrThrow("symbol"));
        item.name = c.getString(c.getColumnIndexOrThrow("name"));
        item.scale = MoneyUtils.clampScale(c.getInt(c.getColumnIndexOrThrow("scale")));
        String rateDec = c.getString(c.getColumnIndexOrThrow("rate_decimal"));
        item.rateDecimal = (rateDec != null && !rateDec.trim().isEmpty()) ? rateDec.trim() : "1";
        item.updatedAt = c.getString(c.getColumnIndexOrThrow("updated_at"));
        item.isDefault = c.getInt(c.getColumnIndexOrThrow("is_default"));
        return item;
    }

    public long insertOrUpdateCurrency(CurrencyItem item) {
        SQLiteDatabase db = this.getWritableDatabase();
        db.beginTransaction();
        try {
            long id = insertOrUpdateCurrencyInTx(db, item);
            db.setTransactionSuccessful();
            return id;
        } finally {
            db.endTransaction();
        }
    }

    public long insertOrUpdateCurrencyInTx(SQLiteDatabase db, CurrencyItem item) {
        String codeUpper = item.code != null ? item.code.trim().toUpperCase(Locale.US) : "GTQ";
        int scale = MoneyUtils.clampScale(item.scale);
        BigDecimal rateBd = (item.isDefault == 1) ? BigDecimal.ONE : MoneyUtils.parsePositiveRate(item.rateDecimal);
        String rateStr = MoneyUtils.normalizeRateString(rateBd);

        if (item.isDefault == 1) {
            ContentValues reset = new ContentValues();
            reset.put("is_default", 0);
            db.update(TABLE_CURRENCIES, reset, null, null);
        }

        ContentValues cv = new ContentValues();
        cv.put("code", codeUpper);
        cv.put("symbol", item.symbol != null && !item.symbol.trim().isEmpty() ? item.symbol.trim() : "$");
        cv.put("name", item.name != null && !item.name.trim().isEmpty() ? item.name.trim() : codeUpper);
        cv.put("scale", scale);
        cv.put("rate_decimal", rateStr);
        cv.put("exchange_rate", rateBd.doubleValue());
        cv.put("updated_at", item.updatedAt != null && !item.updatedAt.isEmpty() ? item.updatedAt : getCurrentDateTime());
        cv.put("is_default", item.isDefault);

        Cursor c = db.rawQuery("SELECT id FROM " + TABLE_CURRENCIES + " WHERE UPPER(code) = UPPER(?) LIMIT 1", new String[]{codeUpper});
        long existingId = -1;
        if (c != null) {
            try {
                if (c.moveToFirst()) existingId = c.getLong(0);
            } finally {
                c.close();
            }
        }

        if (existingId >= 0) {
            db.update(TABLE_CURRENCIES, cv, "id = ?", new String[]{String.valueOf(existingId)});
            return existingId;
        } else {
            return db.insertOrThrow(TABLE_CURRENCIES, null, cv);
        }
    }

    public void setDefaultCurrencyOnly(String newCode) {
        SQLiteDatabase db = this.getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues reset = new ContentValues();
            reset.put("is_default", 0);
            db.update(TABLE_CURRENCIES, reset, null, null);

            ContentValues set = new ContentValues();
            set.put("is_default", 1);
            set.put("rate_decimal", "1");
            set.put("exchange_rate", 1.0);
            set.put("updated_at", getCurrentDateTime());
            db.update(TABLE_CURRENCIES, set, "UPPER(code) = UPPER(?)", new String[]{newCode.trim()});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    /**
     * Explicit, user-authorized historical conversion policy when changing base currency.
     * Converts historical base_amount_minor for transactions recorded in oldBaseCode to newBase,
     * while strictly preserving original_amount_minor and currency_code untouched!
     */
    public int changeDefaultCurrencyAndConvertHistoryAtomic(String newBaseCode, BigDecimal factorOldToNew) {
        CurrencyItem newCur = getCurrencyByCode(newBaseCode);
        if (newCur == null) throw new IllegalArgumentException("Moneda no encontrada: " + newBaseCode);
        if (factorOldToNew == null || factorOldToNew.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Factor de conversión inválido.");
        }

        CurrencyItem oldCur = getDefaultCurrency();
        SQLiteDatabase db = this.getWritableDatabase();
        int convertedCount = 0;
        db.beginTransaction();
        try {
            // 1. Update default currency flag
            ContentValues reset = new ContentValues();
            reset.put("is_default", 0);
            db.update(TABLE_CURRENCIES, reset, null, null);

            ContentValues set = new ContentValues();
            set.put("is_default", 1);
            set.put("rate_decimal", "1");
            set.put("exchange_rate", 1.0);
            set.put("updated_at", getCurrentDateTime());
            db.update(TABLE_CURRENCIES, set, "id = ?", new String[]{String.valueOf(newCur.id)});

            // 2. Convert historical base amounts from oldCur.code to newCur.code
            Cursor c = db.rawQuery(
                    "SELECT id, base_amount_minor, base_currency_scale, original_amount_minor, currency_code, currency_scale FROM "
                            + TABLE_TRANSACTIONS + " WHERE UPPER(base_currency_code) = UPPER(?)",
                    new String[]{oldCur.code});
            if (c != null) {
                try {
                    while (c.moveToNext()) {
                        long tid = c.getLong(0);
                        long oldBaseMinor = c.getLong(1);
                        int oldBaseScale = c.getInt(2);
                        long origMinor = c.getLong(3);
                        String origCode = c.getString(4);
                        int origScale = c.getInt(5);

                        long newBaseMinor;
                        String effectiveRateStr;
                        if (newCur.code.equalsIgnoreCase(origCode) && origScale == newCur.scale) {
                            // If original currency IS the new base currency, exact original minor units apply!
                            newBaseMinor = origMinor;
                            effectiveRateStr = "1";
                        } else {
                            newBaseMinor = MoneyUtils.convertMinor(oldBaseMinor, oldBaseScale, factorOldToNew, newCur.scale);
                            BigDecimal origMajor = MoneyUtils.minorToMajor(origMinor, origScale);
                            BigDecimal newBaseMajor = MoneyUtils.minorToMajor(newBaseMinor, newCur.scale);
                            if (origMajor.compareTo(BigDecimal.ZERO) > 0) {
                                effectiveRateStr = MoneyUtils.normalizeRateString(
                                        newBaseMajor.divide(origMajor, 6, java.math.RoundingMode.HALF_UP));
                            } else {
                                effectiveRateStr = MoneyUtils.normalizeRateString(factorOldToNew);
                            }
                        }

                        ContentValues ucv = new ContentValues();
                        ucv.put("base_amount_minor", newBaseMinor);
                        ucv.put("base_currency_code", newCur.code);
                        ucv.put("base_currency_scale", newCur.scale);
                        ucv.put("exchange_rate_decimal", effectiveRateStr);
                        ucv.put("amount", MoneyUtils.minorToMajor(newBaseMinor, newCur.scale).doubleValue());
                        db.update(TABLE_TRANSACTIONS, ucv, "id = ?", new String[]{String.valueOf(tid)});
                        convertedCount++;
                    }
                } finally {
                    c.close();
                }
            }

            // 3. Convert budget limit if set
            long oldLimitMinor = getMonthlyExpenseLimitMinor();
            if (oldLimitMinor > 0) {
                long newLimitMinor = MoneyUtils.convertMinor(oldLimitMinor, oldCur.scale, factorOldToNew, newCur.scale);
                ContentValues lcv = new ContentValues();
                lcv.put("key", "monthly_expense_limit_minor");
                lcv.put("value", String.valueOf(newLimitMinor));
                db.insertWithOnConflict(TABLE_SETTINGS, null, lcv, SQLiteDatabase.CONFLICT_REPLACE);
            }

            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        return convertedCount;
    }

    public boolean deleteCurrency(long id) {
        List<CurrencyItem> all = getAllCurrencies();
        if (all.size() <= 1) return false;

        SQLiteDatabase db = this.getWritableDatabase();
        Cursor c = db.rawQuery("SELECT is_default FROM " + TABLE_CURRENCIES + " WHERE id = ?", new String[]{String.valueOf(id)});
        boolean wasDefault = false;
        if (c != null) {
            try {
                if (c.moveToFirst()) wasDefault = (c.getInt(0) == 1);
            } finally {
                c.close();
            }
        }
        if (wasDefault) return false;

        db.delete(TABLE_CURRENCIES, "id = ?", new String[]{String.valueOf(id)});
        return true;
    }

    public String getCurrencySymbol(String code) {
        CurrencyItem c = getCurrencyByCode(code);
        if (c != null && c.symbol != null && !c.symbol.isEmpty()) {
            return c.symbol;
        }
        return "$";
    }

    public int getCurrencyScale(String code) {
        CurrencyItem c = getCurrencyByCode(code);
        if (c != null) return c.scale;
        return MoneyUtils.getDefaultScaleForCurrency(code);
    }

    public String formatBaseMoneyMinor(long baseMinor) {
        CurrencyItem def = getDefaultCurrency();
        return MoneyUtils.formatMoney(baseMinor, def.scale, def.symbol);
    }

    public String formatBaseMoneyMinorWithCode(long baseMinor) {
        CurrencyItem def = getDefaultCurrency();
        return MoneyUtils.formatMoneyWithCode(baseMinor, def.scale, def.symbol, def.code);
    }

    // -------------------- TRANSACTIONS --------------------

    public long insertTransaction(Transaction t) {
        SQLiteDatabase db = this.getWritableDatabase();
        return insertTransactionInTx(db, t);
    }

    public long insertTransactionInTx(SQLiteDatabase db, Transaction t) {
        if (t.originalAmountMinor <= 0 || t.baseAmountMinor <= 0) {
            throw new IllegalArgumentException("El importe de la transacción debe ser mayor que cero.");
        }
        String uuid = (t.uuid != null && !t.uuid.trim().isEmpty()) ? t.uuid.trim() : UUID.randomUUID().toString();
        t.uuid = uuid;

        long resolvedAcctId = (t.accountId != null && t.accountId > 0)
                ? t.accountId : getDefaultAccountIdInternal(db);
        t.accountId = resolvedAcctId;

        String catName = (t.category != null && !t.category.trim().isEmpty()) ? t.category.trim() : "General";
        long resolvedCatId = (t.categoryId != null && t.categoryId > 0)
                ? t.categoryId : ensureCategoryExistsInternal(db, catName, t.type);
        t.categoryId = resolvedCatId;

        ContentValues cv = new ContentValues();
        cv.put("uuid", uuid);
        cv.put("type", t.type);
        cv.put("account_id", resolvedAcctId);
        cv.put("category_id", resolvedCatId);
        if (t.transferId != null && t.transferId > 0) {
            cv.put("transfer_id", t.transferId);
        }
        cv.put("original_amount_minor", t.originalAmountMinor);
        cv.put("currency_code", t.currencyCode.toUpperCase(Locale.US));
        cv.put("currency_scale", t.currencyScale);
        cv.put("base_amount_minor", t.baseAmountMinor);
        cv.put("base_currency_code", t.baseCurrencyCode.toUpperCase(Locale.US));
        cv.put("base_currency_scale", t.baseCurrencyScale);
        cv.put("exchange_rate_decimal", t.exchangeRateDecimal);
        // Keep legacy numeric columns populated for backwards inspection
        cv.put("amount", MoneyUtils.minorToMajor(t.baseAmountMinor, t.baseCurrencyScale).doubleValue());
        cv.put("original_amount", MoneyUtils.minorToMajor(t.originalAmountMinor, t.currencyScale).doubleValue());
        try {
            cv.put("exchange_rate", new BigDecimal(t.exchangeRateDecimal).doubleValue());
        } catch (Exception e) {
            cv.put("exchange_rate", 1.0);
        }
        cv.put("category", t.category != null && !t.category.trim().isEmpty() ? t.category.trim() : "General");
        cv.put("description", t.description != null ? t.description : "");
        cv.put("date", t.date);
        cv.put("month_year", t.monthYear);
        cv.put("is_fixed", t.isFixed);
        cv.put("source", t.source != null ? t.source : "MANUAL");
        if (t.recurringOccurrenceId != null) {
            cv.put("recurring_occurrence_id", t.recurringOccurrenceId);
        }
        return db.insertOrThrow(TABLE_TRANSACTIONS, null, cv);
    }

    public boolean hasTransactionWithUuid(String uuid) {
        if (uuid == null || uuid.trim().isEmpty()) return false;
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT 1 FROM " + TABLE_TRANSACTIONS + " WHERE uuid = ? LIMIT 1", new String[]{uuid.trim()});
        if (c != null) {
            try {
                return c.moveToFirst();
            } finally {
                c.close();
            }
        }
        return false;
    }

    public Set<String> getAllTransactionUuids() {
        Set<String> set = new HashSet<>();
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT uuid FROM " + TABLE_TRANSACTIONS, null);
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

    public void deleteTransaction(long id) {
        SQLiteDatabase db = this.getWritableDatabase();
        // If this transaction belongs to an atomic transfer, delete BOTH legs + fee together!
        Long linkedTransferId = null;
        Cursor c = db.rawQuery("SELECT transfer_id FROM " + TABLE_TRANSACTIONS + " WHERE id = ? LIMIT 1",
                new String[]{String.valueOf(id)});
        if (c != null) {
            try {
                if (c.moveToFirst() && !c.isNull(0)) {
                    linkedTransferId = c.getLong(0);
                }
            } finally {
                c.close();
            }
        }
        if (linkedTransferId != null && linkedTransferId > 0) {
            deleteTransferAtomic(linkedTransferId);
        } else {
            db.delete(TABLE_TRANSACTIONS, "id = ?", new String[]{String.valueOf(id)});
        }
    }

    private long getDefaultAccountIdInternal(SQLiteDatabase db) {
        Cursor c = db.rawQuery(
                "SELECT id FROM " + TABLE_ACCOUNTS +
                " WHERE is_archived = 0 ORDER BY CASE WHEN type='CREDIT_CARD' THEN 1 ELSE 0 END, id ASC LIMIT 1",
                null);
        if (c != null) {
            try {
                if (c.moveToFirst()) return c.getLong(0);
            } finally {
                c.close();
            }
        }
        return seedDefaultAccountIfEmpty(db, "GTQ", 2);
    }

    public boolean deleteTransactionByUuid(String uuid) {
        if (uuid == null || uuid.isEmpty()) return false;
        SQLiteDatabase db = this.getWritableDatabase();
        int rows = db.delete(TABLE_TRANSACTIONS, "uuid = ?", new String[]{uuid});
        return rows > 0;
    }

    private Transaction readTransactionFromCursor(Cursor c) {
        Transaction t = new Transaction();
        t.id = c.getLong(c.getColumnIndexOrThrow("id"));
        t.uuid = c.getString(c.getColumnIndexOrThrow("uuid"));
        t.type = c.getString(c.getColumnIndexOrThrow("type"));
        int acctIdx = c.getColumnIndex("account_id");
        if (acctIdx >= 0 && !c.isNull(acctIdx)) t.accountId = c.getLong(acctIdx);
        int catIdx = c.getColumnIndex("category_id");
        if (catIdx >= 0 && !c.isNull(catIdx)) t.categoryId = c.getLong(catIdx);
        int trfIdx = c.getColumnIndex("transfer_id");
        if (trfIdx >= 0 && !c.isNull(trfIdx)) t.transferId = c.getLong(trfIdx);
        int acctNameIdx = c.getColumnIndex("resolved_account_name");
        if (acctNameIdx >= 0 && !c.isNull(acctNameIdx)) t.accountName = c.getString(acctNameIdx);

        t.originalAmountMinor = c.getLong(c.getColumnIndexOrThrow("original_amount_minor"));
        t.currencyCode = c.getString(c.getColumnIndexOrThrow("currency_code"));
        t.currencyScale = c.getInt(c.getColumnIndexOrThrow("currency_scale"));
        t.baseAmountMinor = c.getLong(c.getColumnIndexOrThrow("base_amount_minor"));
        t.baseCurrencyCode = c.getString(c.getColumnIndexOrThrow("base_currency_code"));
        t.baseCurrencyScale = c.getInt(c.getColumnIndexOrThrow("base_currency_scale"));
        t.exchangeRateDecimal = c.getString(c.getColumnIndexOrThrow("exchange_rate_decimal"));
        t.category = c.getString(c.getColumnIndexOrThrow("category"));
        t.description = c.getString(c.getColumnIndexOrThrow("description"));
        t.date = c.getString(c.getColumnIndexOrThrow("date"));
        t.monthYear = c.getString(c.getColumnIndexOrThrow("month_year"));
        t.isFixed = c.getInt(c.getColumnIndexOrThrow("is_fixed"));
        t.source = c.getString(c.getColumnIndexOrThrow("source"));
        int occIdx = c.getColumnIndex("recurring_occurrence_id");
        if (occIdx >= 0 && !c.isNull(occIdx)) {
            t.recurringOccurrenceId = c.getLong(occIdx);
        }
        return t;
    }

    public List<Transaction> getTransactions(String monthYear, String typeFilter, int limit) {
        List<Transaction> list = new ArrayList<>();
        SQLiteDatabase db = this.getReadableDatabase();

        StringBuilder sql = new StringBuilder(
                "SELECT t.*, a.name AS resolved_account_name FROM " + TABLE_TRANSACTIONS + " t " +
                "LEFT JOIN " + TABLE_ACCOUNTS + " a ON t.account_id = a.id WHERE 1=1 ");
        List<String> args = new ArrayList<>();

        if (monthYear != null && !monthYear.isEmpty()) {
            sql.append("AND t.month_year = ? ");
            args.add(monthYear);
        }

        if ("EXPENSE".equalsIgnoreCase(typeFilter)) {
            sql.append("AND t.type = 'EXPENSE' ");
        } else if ("INCOME".equalsIgnoreCase(typeFilter)) {
            sql.append("AND t.type = 'INCOME' ");
        } else if ("TRANSFER".equalsIgnoreCase(typeFilter)) {
            sql.append("AND t.type IN ('TRANSFER_OUT', 'TRANSFER_IN') ");
        } else if ("GOOGLE_WALLET".equalsIgnoreCase(typeFilter)) {
            sql.append("AND t.source = 'GOOGLE_WALLET' ");
        }

        sql.append("ORDER BY t.date DESC, t.id DESC ");
        if (limit > 0) {
            sql.append("LIMIT ").append(limit);
        }

        Cursor c = db.rawQuery(sql.toString(), args.toArray(new String[0]));
        if (c != null) {
            try {
                while (c.moveToNext()) {
                    list.add(readTransactionFromCursor(c));
                }
            } finally {
                c.close();
            }
        }
        return list;
    }

    public List<CategorySummary> getCategorySummaries(String monthYear, String type) {
        List<CategorySummary> list = new ArrayList<>();
        SQLiteDatabase db = this.getReadableDatabase();
        CurrencyItem defCur = getDefaultCurrency();

        // Strictly sum only rows matching the active base currency so mixed bases are never summed directly
        StringBuilder sql = new StringBuilder(
                "SELECT TRIM(COALESCE(NULLIF(TRIM(category), ''), 'General')) AS cat_name, " +
                "COUNT(*) AS item_count, " +
                "COALESCE(SUM(base_amount_minor), 0) AS total_minor " +
                "FROM " + TABLE_TRANSACTIONS + " WHERE type = ? AND UPPER(base_currency_code) = UPPER(?) "
        );
        List<String> args = new ArrayList<>();
        args.add(type);
        args.add(defCur.code);

        if (monthYear != null && !monthYear.isEmpty()) {
            sql.append("AND month_year = ? ");
            args.add(monthYear);
        }

        sql.append("GROUP BY LOWER(TRIM(COALESCE(NULLIF(TRIM(category), ''), 'General'))) ");
        sql.append("ORDER BY total_minor DESC");

        Cursor c = db.rawQuery(sql.toString(), args.toArray(new String[0]));
        if (c != null) {
            try {
                while (c.moveToNext()) {
                    CategorySummary cs = new CategorySummary();
                    cs.category = c.getString(0);
                    cs.type = type;
                    cs.count = c.getInt(1);
                    cs.totalAmountMinor = c.getLong(2);
                    cs.baseCurrencyCode = defCur.code;
                    cs.baseCurrencyScale = defCur.scale;
                    list.add(cs);
                }
            } finally {
                c.close();
            }
        }
        return list;
    }

    public List<Transaction> getTransactionsByCategory(String category, String monthYear, String type) {
        List<Transaction> list = new ArrayList<>();
        SQLiteDatabase db = this.getReadableDatabase();

        StringBuilder sql = new StringBuilder(
                "SELECT * FROM " + TABLE_TRANSACTIONS +
                " WHERE type = ? AND LOWER(TRIM(COALESCE(NULLIF(TRIM(category), ''), 'General'))) = LOWER(TRIM(?)) "
        );
        List<String> args = new ArrayList<>();
        args.add(type);
        args.add(category != null ? category : "General");

        if (monthYear != null && !monthYear.isEmpty()) {
            sql.append("AND month_year = ? ");
            args.add(monthYear);
        }

        sql.append("ORDER BY date DESC, id DESC");

        Cursor c = db.rawQuery(sql.toString(), args.toArray(new String[0]));
        if (c != null) {
            try {
                while (c.moveToNext()) {
                    list.add(readTransactionFromCursor(c));
                }
            } finally {
                c.close();
            }
        }
        return list;
    }

    /**
     * Exact integer balance in the active base currency (never sums mixed base currencies).
     */
    public long getTotalBalanceMinor() {
        CurrencyItem def = getDefaultCurrency();
        SQLiteDatabase db = this.getReadableDatabase();
        long totalIncome = 0L;
        long totalExpense = 0L;

        Cursor cInc = db.rawQuery(
                "SELECT COALESCE(SUM(base_amount_minor), 0) FROM " + TABLE_TRANSACTIONS +
                " WHERE type='INCOME' AND UPPER(base_currency_code)=UPPER(?)",
                new String[]{def.code});
        if (cInc != null) {
            try { if (cInc.moveToFirst()) totalIncome = cInc.getLong(0); } finally { cInc.close(); }
        }

        Cursor cExp = db.rawQuery(
                "SELECT COALESCE(SUM(base_amount_minor), 0) FROM " + TABLE_TRANSACTIONS +
                " WHERE type='EXPENSE' AND UPPER(base_currency_code)=UPPER(?)",
                new String[]{def.code});
        if (cExp != null) {
            try { if (cExp.moveToFirst()) totalExpense = cExp.getLong(0); } finally { cExp.close(); }
        }

        return MoneyUtils.safeSubtract(totalIncome, totalExpense);
    }

    /**
     * Returns net balances (in minor units) for any OTHER historical base currencies if the user
     * switched base currency without converting history, so they are displayed transparently without mixing.
     */
    public Map<String, Long> getOtherBaseCurrencyBalancesMinor() {
        CurrencyItem def = getDefaultCurrency();
        Map<String, Long> map = new LinkedHashMap<>();
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery(
                "SELECT UPPER(base_currency_code), " +
                "COALESCE(SUM(CASE WHEN type='INCOME' THEN base_amount_minor ELSE -base_amount_minor END), 0) " +
                "FROM " + TABLE_TRANSACTIONS +
                " WHERE UPPER(base_currency_code) != UPPER(?) GROUP BY UPPER(base_currency_code)",
                new String[]{def.code});
        if (c != null) {
            try {
                while (c.moveToNext()) {
                    map.put(c.getString(0), c.getLong(1));
                }
            } finally {
                c.close();
            }
        }
        return map;
    }

    public int countTransactionsInBaseCurrency(String baseCode) {
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT COUNT(*) FROM " + TABLE_TRANSACTIONS + " WHERE UPPER(base_currency_code)=UPPER(?)",
                new String[]{baseCode});
        if (c != null) {
            try { if (c.moveToFirst()) return c.getInt(0); } finally { c.close(); }
        }
        return 0;
    }

    public long getMonthIncomeMinor(String monthYear) {
        CurrencyItem def = getDefaultCurrency();
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery(
                "SELECT COALESCE(SUM(base_amount_minor), 0) FROM " + TABLE_TRANSACTIONS +
                " WHERE type='INCOME' AND month_year=? AND UPPER(base_currency_code)=UPPER(?)",
                new String[]{monthYear, def.code});
        if (c != null) {
            try { if (c.moveToFirst()) return c.getLong(0); } finally { c.close(); }
        }
        return 0L;
    }

    public long getMonthExpenseMinor(String monthYear) {
        CurrencyItem def = getDefaultCurrency();
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery(
                "SELECT COALESCE(SUM(base_amount_minor), 0) FROM " + TABLE_TRANSACTIONS +
                " WHERE type='EXPENSE' AND month_year=? AND UPPER(base_currency_code)=UPPER(?)",
                new String[]{monthYear, def.code});
        if (c != null) {
            try { if (c.moveToFirst()) return c.getLong(0); } finally { c.close(); }
        }
        return 0L;
    }

    public int getTodayCountByType(String type) {
        SQLiteDatabase db = this.getReadableDatabase();
        String todayPrefix = getTodayDatePrefix() + "%";
        Cursor c = db.rawQuery(
                "SELECT COUNT(*) FROM " + TABLE_TRANSACTIONS + " WHERE type = ? AND date LIKE ?",
                new String[]{type, todayPrefix});
        if (c != null) {
            try { if (c.moveToFirst()) return c.getInt(0); } finally { c.close(); }
        }
        return 0;
    }

    public long getTodayTotalMinorByType(String type) {
        CurrencyItem def = getDefaultCurrency();
        SQLiteDatabase db = this.getReadableDatabase();
        String todayPrefix = getTodayDatePrefix() + "%";
        Cursor c = db.rawQuery(
                "SELECT COALESCE(SUM(base_amount_minor), 0) FROM " + TABLE_TRANSACTIONS +
                " WHERE type = ? AND date LIKE ? AND UPPER(base_currency_code)=UPPER(?)",
                new String[]{type, todayPrefix, def.code});
        if (c != null) {
            try { if (c.moveToFirst()) return c.getLong(0); } finally { c.close(); }
        }
        return 0L;
    }

    /**
     * Checks if there was a recent Google Wallet transaction with the exact same amount & merchant
     * within the last `windowSeconds` (used to route probable duplicates to review instead of dropping).
     */
    public boolean hasRecentSimilarWalletTransaction(String merchant, long origMinor, String curCode, String minDateTimeIso) {
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery(
                "SELECT 1 FROM " + TABLE_TRANSACTIONS +
                " WHERE source = 'GOOGLE_WALLET' AND original_amount_minor = ? AND UPPER(currency_code) = UPPER(?) " +
                " AND LOWER(description) = LOWER(?) AND date >= ? LIMIT 1",
                new String[]{String.valueOf(origMinor), curCode, merchant != null ? merchant : "", minDateTimeIso});
        if (c != null) {
            try { return c.moveToFirst(); } finally { c.close(); }
        }
        return false;
    }

    // -------------------- FIXED RECURRING & OCCURRENCES --------------------

    public long insertFixed(FixedTransaction ft) {
        SQLiteDatabase db = this.getWritableDatabase();
        return insertFixedInTx(db, ft);
    }

    public long insertFixedInTx(SQLiteDatabase db, FixedTransaction ft) {
        if (ft.amountMinor <= 0) {
            throw new IllegalArgumentException("El monto fijo debe ser mayor que cero.");
        }
        String uuid = (ft.uuid != null && !ft.uuid.trim().isEmpty()) ? ft.uuid.trim() : UUID.randomUUID().toString();
        ft.uuid = uuid;

        long resolvedAcctId = (ft.accountId != null && ft.accountId > 0)
                ? ft.accountId : getDefaultAccountIdInternal(db);
        ft.accountId = resolvedAcctId;
        String catName = ft.category != null && !ft.category.trim().isEmpty() ? ft.category.trim() : "Fijo Mensual";
        long resolvedCatId = (ft.categoryId != null && ft.categoryId > 0)
                ? ft.categoryId : ensureCategoryExistsInternal(db, catName, ft.type);
        ft.categoryId = resolvedCatId;

        ContentValues cv = new ContentValues();
        cv.put("uuid", uuid);
        cv.put("title", ft.title);
        cv.put("type", ft.type);
        cv.put("account_id", resolvedAcctId);
        cv.put("category_id", resolvedCatId);
        cv.put("amount_minor", ft.amountMinor);
        cv.put("amount", MoneyUtils.minorToMajor(ft.amountMinor, ft.currencyScale).doubleValue());
        cv.put("currency_code", ft.currencyCode.toUpperCase(Locale.US));
        cv.put("currency_scale", ft.currencyScale);
        cv.put("category", ft.category != null ? ft.category : "Fijo Mensual");
        cv.put("day_of_month", RecurrenceCalendarUtils.clampDesiredDay(ft.dayOfMonth));
        cv.put("is_active", ft.isActive);
        cv.put("start_date", ft.startDate != null && !ft.startDate.isEmpty() ? ft.startDate : getTodayDatePrefix());
        cv.put("frequency", ft.frequency != null ? ft.frequency : "MONTHLY");
        cv.put("last_applied_month", ft.lastAppliedMonth != null ? ft.lastAppliedMonth : "");
        return db.insertOrThrow(TABLE_FIXED, null, cv);
    }

    public void updateFixed(FixedTransaction ft) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("title", ft.title);
        cv.put("type", ft.type);
        if (ft.accountId != null && ft.accountId > 0) cv.put("account_id", ft.accountId);
        long catId = ensureCategoryExistsInternal(db, ft.category, ft.type);
        cv.put("category_id", catId);
        cv.put("amount_minor", ft.amountMinor);
        cv.put("amount", MoneyUtils.minorToMajor(ft.amountMinor, ft.currencyScale).doubleValue());
        cv.put("currency_code", ft.currencyCode.toUpperCase(Locale.US));
        cv.put("currency_scale", ft.currencyScale);
        cv.put("category", ft.category);
        cv.put("day_of_month", RecurrenceCalendarUtils.clampDesiredDay(ft.dayOfMonth));
        cv.put("is_active", ft.isActive);
        db.update(TABLE_FIXED, cv, "id = ?", new String[]{String.valueOf(ft.id)});
    }

    public List<FixedTransaction> getAllFixed() {
        List<FixedTransaction> list = new ArrayList<>();
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT * FROM " + TABLE_FIXED + " WHERE is_active >= 0 ORDER BY is_active DESC, id DESC", null);
        if (c != null) {
            try {
                while (c.moveToNext()) {
                    FixedTransaction ft = new FixedTransaction();
                    ft.id = c.getLong(c.getColumnIndexOrThrow("id"));
                    ft.uuid = c.getString(c.getColumnIndexOrThrow("uuid"));
                    ft.title = c.getString(c.getColumnIndexOrThrow("title"));
                    ft.type = c.getString(c.getColumnIndexOrThrow("type"));
                    int acctIdx = c.getColumnIndex("account_id");
                    if (acctIdx >= 0 && !c.isNull(acctIdx)) ft.accountId = c.getLong(acctIdx);
                    int catIdx = c.getColumnIndex("category_id");
                    if (catIdx >= 0 && !c.isNull(catIdx)) ft.categoryId = c.getLong(catIdx);
                    ft.amountMinor = c.getLong(c.getColumnIndexOrThrow("amount_minor"));
                    ft.currencyCode = c.getString(c.getColumnIndexOrThrow("currency_code"));
                    ft.currencyScale = c.getInt(c.getColumnIndexOrThrow("currency_scale"));
                    ft.category = c.getString(c.getColumnIndexOrThrow("category"));
                    ft.dayOfMonth = c.getInt(c.getColumnIndexOrThrow("day_of_month"));
                    ft.isActive = c.getInt(c.getColumnIndexOrThrow("is_active"));
                    ft.startDate = c.getString(c.getColumnIndexOrThrow("start_date"));
                    ft.frequency = c.getString(c.getColumnIndexOrThrow("frequency"));
                    ft.lastAppliedMonth = c.getString(c.getColumnIndexOrThrow("last_applied_month"));
                    list.add(ft);
                }
            } finally {
                c.close();
            }
        }
        return list;
    }

    public Set<String> getAppliedPeriodsForRecurring(long recurringId) {
        Set<String> set = new HashSet<>();
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT period_key FROM " + TABLE_OCCURRENCES + " WHERE recurring_id = ?",
                new String[]{String.valueOf(recurringId)});
        if (c != null) {
            try {
                while (c.moveToNext()) {
                    set.add(c.getString(0));
                }
            } finally {
                c.close();
            }
        }
        return set;
    }

    public List<RecurringOccurrence> getAllOccurrences() {
        List<RecurringOccurrence> list = new ArrayList<>();
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT * FROM " + TABLE_OCCURRENCES + " ORDER BY id ASC", null);
        if (c != null) {
            try {
                while (c.moveToNext()) {
                    RecurringOccurrence ro = new RecurringOccurrence();
                    ro.id = c.getLong(c.getColumnIndexOrThrow("id"));
                    ro.recurringId = c.getLong(c.getColumnIndexOrThrow("recurring_id"));
                    ro.periodKey = c.getString(c.getColumnIndexOrThrow("period_key"));
                    ro.scheduledDate = c.getString(c.getColumnIndexOrThrow("scheduled_date"));
                    ro.effectiveDate = c.getString(c.getColumnIndexOrThrow("effective_date"));
                    ro.createdAt = c.getString(c.getColumnIndexOrThrow("created_at"));
                    ro.transactionUuid = c.getString(c.getColumnIndexOrThrow("transaction_uuid"));
                    ro.status = c.getString(c.getColumnIndexOrThrow("status"));
                    list.add(ro);
                }
            } finally {
                c.close();
            }
        }
        return list;
    }

    /**
     * Atomically records a recurring occurrence, inserts the linked transaction, and updates last_applied_month.
     * Protected by UNIQUE(recurring_id, period_key) so concurrent runs never create duplicates.
     * Returns the inserted Transaction, or null if this period was already applied.
     */
    public Transaction applyRecurringOccurrenceAtomic(
            FixedTransaction ft,
            String periodKey,
            String scheduledDate,
            String effectiveDateTime,
            String effectiveMonthYear,
            String status,
            String description) {

        CurrencyItem origCur = getCurrencyByCode(ft.currencyCode);
        if (origCur == null) {
            origCur = new CurrencyItem(ft.currencyCode, "$", ft.currencyCode, ft.currencyScale, "1", "", 0);
        }
        CurrencyItem baseCur = getDefaultCurrency();
        BigDecimal rate = baseCur.code.equalsIgnoreCase(origCur.code) ? BigDecimal.ONE : origCur.getRateBigDecimal();
        long baseMinor = baseCur.code.equalsIgnoreCase(origCur.code)
                ? MoneyUtils.convertMinor(ft.amountMinor, origCur.scale, BigDecimal.ONE, baseCur.scale)
                : MoneyUtils.convertMinor(ft.amountMinor, origCur.scale, rate, baseCur.scale);

        SQLiteDatabase db = this.getWritableDatabase();
        db.beginTransaction();
        try {
            Cursor exists = db.rawQuery(
                    "SELECT 1 FROM " + TABLE_OCCURRENCES + " WHERE recurring_id = ? AND period_key = ? LIMIT 1",
                    new String[]{String.valueOf(ft.id), periodKey});
            if (exists != null) {
                try {
                    if (exists.moveToFirst()) {
                        return null; // Already recorded idempotently
                    }
                } finally {
                    exists.close();
                }
            }

            String txUuid = UUID.randomUUID().toString();
            ContentValues ocv = new ContentValues();
            ocv.put("recurring_id", ft.id);
            ocv.put("period_key", periodKey);
            ocv.put("scheduled_date", scheduledDate);
            ocv.put("effective_date", effectiveDateTime.substring(0, 10));
            ocv.put("created_at", getCurrentDateTime());
            ocv.put("transaction_uuid", txUuid);
            ocv.put("status", status);
            long occId = db.insertOrThrow(TABLE_OCCURRENCES, null, ocv);

            Transaction t = new Transaction(
                    txUuid,
                    ft.type,
                    ft.accountId,
                    ft.categoryId,
                    null,
                    ft.amountMinor,
                    origCur.code,
                    origCur.scale,
                    baseMinor,
                    baseCur.code,
                    baseCur.scale,
                    MoneyUtils.normalizeRateString(rate),
                    ft.category != null && !ft.category.trim().isEmpty() ? ft.category : "Fijo Mensual",
                    description,
                    effectiveDateTime,
                    effectiveMonthYear,
                    1,
                    "FIXED_RECURRING",
                    occId
            );
            insertTransactionInTx(db, t);

            // Advance last_applied_month monotonically
            String newLast = (ft.lastAppliedMonth == null || ft.lastAppliedMonth.compareTo(periodKey) < 0)
                    ? periodKey : ft.lastAppliedMonth;
            ContentValues fcv = new ContentValues();
            fcv.put("last_applied_month", newLast);
            db.update(TABLE_FIXED, fcv, "id = ?", new String[]{String.valueOf(ft.id)});

            db.setTransactionSuccessful();
            return t;
        } finally {
            db.endTransaction();
        }
    }

    public void deleteFixed(long id) {
        SQLiteDatabase db = this.getWritableDatabase();
        db.delete(TABLE_FIXED, "id = ?", new String[]{String.valueOf(id)});
    }

    // -------------------- REMINDERS --------------------

    public long insertReminder(ReminderItem r) {
        SQLiteDatabase db = this.getWritableDatabase();
        return insertReminderInTx(db, r);
    }

    public long insertReminderInTx(SQLiteDatabase db, ReminderItem r) {
        String uuid = (r.uuid != null && !r.uuid.trim().isEmpty()) ? r.uuid.trim() : UUID.randomUUID().toString();
        r.uuid = uuid;

        ContentValues cv = new ContentValues();
        cv.put("uuid", uuid);
        cv.put("title", r.title);
        cv.put("amount_minor", r.amountMinor);
        cv.put("amount", MoneyUtils.minorToMajor(r.amountMinor, r.currencyScale).doubleValue());
        cv.put("currency_code", r.currencyCode != null ? r.currencyCode.toUpperCase(Locale.US) : getDefaultCurrency().code);
        cv.put("currency_scale", r.currencyScale);
        cv.put("due_date", r.dueDate);
        cv.put("due_time", r.dueTime);
        cv.put("is_paid", r.isPaid);
        cv.put("notify_enabled", r.notifyEnabled);
        cv.put("recurring_monthly", r.recurringMonthly);
        return db.insertOrThrow(TABLE_REMINDERS, null, cv);
    }

    public void updateReminder(ReminderItem r) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("title", r.title);
        cv.put("amount_minor", r.amountMinor);
        cv.put("amount", MoneyUtils.minorToMajor(r.amountMinor, r.currencyScale).doubleValue());
        cv.put("currency_code", r.currencyCode.toUpperCase(Locale.US));
        cv.put("currency_scale", r.currencyScale);
        cv.put("due_date", r.dueDate);
        cv.put("due_time", r.dueTime);
        cv.put("is_paid", r.isPaid);
        cv.put("notify_enabled", r.notifyEnabled);
        cv.put("recurring_monthly", r.recurringMonthly);
        db.update(TABLE_REMINDERS, cv, "id = ?", new String[]{String.valueOf(r.id)});
    }

    public List<ReminderItem> getAllReminders() {
        List<ReminderItem> list = new ArrayList<>();
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT * FROM " + TABLE_REMINDERS + " ORDER BY is_paid ASC, due_date ASC, due_time ASC", null);
        if (c != null) {
            try {
                while (c.moveToNext()) {
                    list.add(readReminderFromCursor(c));
                }
            } finally {
                c.close();
            }
        }
        return list;
    }

    private ReminderItem readReminderFromCursor(Cursor c) {
        ReminderItem r = new ReminderItem();
        r.id = c.getLong(c.getColumnIndexOrThrow("id"));
        r.uuid = c.getString(c.getColumnIndexOrThrow("uuid"));
        r.title = c.getString(c.getColumnIndexOrThrow("title"));
        r.amountMinor = c.getLong(c.getColumnIndexOrThrow("amount_minor"));
        r.currencyCode = c.getString(c.getColumnIndexOrThrow("currency_code"));
        r.currencyScale = c.getInt(c.getColumnIndexOrThrow("currency_scale"));
        r.dueDate = c.getString(c.getColumnIndexOrThrow("due_date"));
        r.dueTime = c.getString(c.getColumnIndexOrThrow("due_time"));
        r.isPaid = c.getInt(c.getColumnIndexOrThrow("is_paid"));
        r.notifyEnabled = c.getInt(c.getColumnIndexOrThrow("notify_enabled"));
        r.recurringMonthly = c.getInt(c.getColumnIndexOrThrow("recurring_monthly"));
        return r;
    }

    public void markReminderPaid(long id) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("is_paid", 1);
        db.update(TABLE_REMINDERS, cv, "id = ?", new String[]{String.valueOf(id)});
    }

    public void deleteReminder(long id) {
        SQLiteDatabase db = this.getWritableDatabase();
        db.delete(TABLE_REMINDERS, "id = ?", new String[]{String.valueOf(id)});
    }

    // -------------------- NOTIFICATION IDEMPOTENCY & REVIEW TRAY --------------------

    public boolean hasNotificationEvent(String fingerprint) {
        if (fingerprint == null || fingerprint.isEmpty()) return false;
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT 1 FROM " + TABLE_NOTIF_EVENTS + " WHERE event_fingerprint = ? LIMIT 1",
                new String[]{fingerprint});
        if (c != null) {
            try { return c.moveToFirst(); } finally { c.close(); }
        }
        return false;
    }

    public void recordNotificationEvent(String fingerprint, String packageName, long postedAt, String outcome, String txUuid) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("event_fingerprint", fingerprint);
        cv.put("package_name", packageName != null ? packageName : "");
        cv.put("posted_at", postedAt);
        cv.put("processed_at", getCurrentDateTime());
        cv.put("outcome", outcome);
        if (txUuid != null) cv.put("transaction_uuid", txUuid);
        db.insertWithOnConflict(TABLE_NOTIF_EVENTS, null, cv, SQLiteDatabase.CONFLICT_IGNORE);
    }

    public long insertPendingNotification(PendingNotificationItem item) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("event_fingerprint", item.eventFingerprint);
        cv.put("source_type", item.sourceType);
        cv.put("app_name", item.appName);
        cv.put("merchant_hint", NotificationIdempotencyUtils.sanitizeMerchantHint(item.merchantHint));
        cv.put("suggested_category", item.suggestedCategory);
        if (item.suggestedAccountId != null && item.suggestedAccountId > 0) {
            cv.put("suggested_account_id", item.suggestedAccountId);
        }
        cv.put("detected_amount_minor", item.detectedAmountMinor);
        cv.put("detected_currency_code", item.detectedCurrencyCode);
        cv.put("detected_currency_scale", item.detectedCurrencyScale);
        cv.put("ambiguity_reason", item.ambiguityReason);
        cv.put("status", item.status != null ? item.status : PendingNotificationItem.STATUS_PENDING);
        cv.put("created_at", item.createdAt != null ? item.createdAt : getCurrentDateTime());
        cv.put("linked_tx_uuid", item.linkedTransactionUuid);
        return db.insertWithOnConflict(TABLE_PENDING_NOTIFS, null, cv, SQLiteDatabase.CONFLICT_IGNORE);
    }

    public List<PendingNotificationItem> getReviewTrayItems(int limit) {
        List<PendingNotificationItem> list = new ArrayList<>();
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery(
                "SELECT * FROM " + TABLE_PENDING_NOTIFS +
                " WHERE status IN ('PENDING', 'AUTO_SAVED') ORDER BY CASE WHEN status='PENDING' THEN 0 ELSE 1 END, id DESC LIMIT " + Math.max(1, limit),
                null);
        if (c != null) {
            try {
                while (c.moveToNext()) {
                    PendingNotificationItem item = new PendingNotificationItem();
                    item.id = c.getLong(c.getColumnIndexOrThrow("id"));
                    item.eventFingerprint = c.getString(c.getColumnIndexOrThrow("event_fingerprint"));
                    item.sourceType = c.getString(c.getColumnIndexOrThrow("source_type"));
                    item.appName = c.getString(c.getColumnIndexOrThrow("app_name"));
                    item.merchantHint = c.getString(c.getColumnIndexOrThrow("merchant_hint"));
                    item.suggestedCategory = c.getString(c.getColumnIndexOrThrow("suggested_category"));
                    int sAcctIdx = c.getColumnIndex("suggested_account_id");
                    if (sAcctIdx >= 0 && !c.isNull(sAcctIdx)) item.suggestedAccountId = c.getLong(sAcctIdx);
                    item.detectedAmountMinor = c.getLong(c.getColumnIndexOrThrow("detected_amount_minor"));
                    item.detectedCurrencyCode = c.getString(c.getColumnIndexOrThrow("detected_currency_code"));
                    item.detectedCurrencyScale = c.getInt(c.getColumnIndexOrThrow("detected_currency_scale"));
                    item.ambiguityReason = c.getString(c.getColumnIndexOrThrow("ambiguity_reason"));
                    item.status = c.getString(c.getColumnIndexOrThrow("status"));
                    item.createdAt = c.getString(c.getColumnIndexOrThrow("created_at"));
                    item.linkedTransactionUuid = c.getString(c.getColumnIndexOrThrow("linked_tx_uuid"));
                    list.add(item);
                }
            } finally {
                c.close();
            }
        }
        return list;
    }

    public void updatePendingNotificationStatus(long id, String status, String linkedTxUuid) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("status", status);
        if (linkedTxUuid != null) cv.put("linked_tx_uuid", linkedTxUuid);
        db.update(TABLE_PENDING_NOTIFS, cv, "id = ?", new String[]{String.valueOf(id)});
    }

    // -------------------- SETTINGS & BUDGET --------------------

    public long getMonthlyExpenseLimitMinor() {
        String s = getSetting("monthly_expense_limit_minor", "0");
        try {
            long val = Long.parseLong(s);
            return Math.max(0L, val);
        } catch (Exception e) {
            return 0L;
        }
    }

    public void setMonthlyExpenseLimitMinor(long limitMinor) {
        long safe = Math.max(0L, limitMinor);
        setSetting("monthly_expense_limit_minor", String.valueOf(safe));
        CurrencyItem def = getDefaultCurrency();
        setSetting("monthly_expense_limit", MoneyUtils.formatMinorPlain(safe, def.scale));
    }

    public void setSetting(String key, String value) {
        SQLiteDatabase db = this.getWritableDatabase();
        setSettingInTx(db, key, value);
    }

    public void setSettingInTx(SQLiteDatabase db, String key, String value) {
        ContentValues cv = new ContentValues();
        cv.put("key", key);
        cv.put("value", value);
        db.insertWithOnConflict(TABLE_SETTINGS, null, cv, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public String getSetting(String key, String defaultValue) {
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT value FROM " + TABLE_SETTINGS + " WHERE key = ?", new String[]{key});
        if (c != null) {
            try {
                if (c.moveToFirst()) return c.getString(0);
            } finally {
                c.close();
            }
        }
        return defaultValue;
    }

    public Map<String, String> getAllSettings() {
        Map<String, String> map = new HashMap<>();
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT key, value FROM " + TABLE_SETTINGS, null);
        if (c != null) {
            try {
                while (c.moveToNext()) {
                    map.put(c.getString(0), c.getString(1));
                }
            } finally {
                c.close();
            }
        }
        return map;
    }

    // -------------------- PHASE 2: ACCOUNTS, CREDIT CARDS & NET WORTH --------------------

    public List<AccountItem> getAllAccounts(boolean includeArchived) {
        List<AccountItem> list = new ArrayList<>();
        SQLiteDatabase db = this.getReadableDatabase();
        String sql = "SELECT * FROM " + TABLE_ACCOUNTS
                + (includeArchived ? "" : " WHERE is_archived = 0")
                + " ORDER BY is_archived ASC, CASE WHEN type='CREDIT_CARD' THEN 1 ELSE 0 END, id ASC";
        Cursor c = db.rawQuery(sql, null);
        if (c != null) {
            try {
                while (c.moveToNext()) {
                    list.add(readAccountFromCursor(c));
                }
            } finally {
                c.close();
            }
        }
        return list;
    }

    public AccountItem getAccountById(long id) {
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT * FROM " + TABLE_ACCOUNTS + " WHERE id = ? LIMIT 1",
                new String[]{String.valueOf(id)});
        if (c != null) {
            try {
                if (c.moveToFirst()) return readAccountFromCursor(c);
            } finally {
                c.close();
            }
        }
        return null;
    }

    public AccountItem getDefaultAssetAccount() {
        List<AccountItem> active = getAllAccounts(false);
        for (AccountItem a : active) {
            if (!a.isCreditCard()) return a;
        }
        if (!active.isEmpty()) return active.get(0);
        List<AccountItem> all = getAllAccounts(true);
        if (!all.isEmpty()) return all.get(0);
        CurrencyItem def = getDefaultCurrency();
        AccountItem created = new AccountItem("Cuenta Principal", AccountItem.TYPE_BANK, def.code, def.scale, 0L, 0L, 0, 0, "🏦", "#5E72E4");
        created.id = insertOrUpdateAccount(created);
        return created;
    }

    private AccountItem readAccountFromCursor(Cursor c) {
        AccountItem a = new AccountItem();
        a.id = c.getLong(c.getColumnIndexOrThrow("id"));
        a.uuid = c.getString(c.getColumnIndexOrThrow("uuid"));
        a.name = c.getString(c.getColumnIndexOrThrow("name"));
        a.type = c.getString(c.getColumnIndexOrThrow("type"));
        a.currencyCode = c.getString(c.getColumnIndexOrThrow("currency_code"));
        a.currencyScale = c.getInt(c.getColumnIndexOrThrow("currency_scale"));
        a.initialBalanceMinor = c.getLong(c.getColumnIndexOrThrow("initial_balance_minor"));
        a.creditLimitMinor = c.getLong(c.getColumnIndexOrThrow("credit_limit_minor"));
        a.cutOffDay = c.getInt(c.getColumnIndexOrThrow("cut_off_day"));
        a.paymentDueDay = c.getInt(c.getColumnIndexOrThrow("payment_due_day"));
        a.icon = c.getString(c.getColumnIndexOrThrow("icon"));
        a.colorHex = c.getString(c.getColumnIndexOrThrow("color_hex"));
        a.isArchived = c.getInt(c.getColumnIndexOrThrow("is_archived"));
        a.createdAt = c.getString(c.getColumnIndexOrThrow("created_at"));
        return a;
    }

    public long insertOrUpdateAccount(AccountItem a) {
        SQLiteDatabase db = this.getWritableDatabase();
        return insertOrUpdateAccountInTx(db, a);
    }

    public long insertOrUpdateAccountInTx(SQLiteDatabase db, AccountItem a) {
        String uuid = (a.uuid != null && !a.uuid.trim().isEmpty()) ? a.uuid.trim() : UUID.randomUUID().toString();
        a.uuid = uuid;

        ContentValues cv = new ContentValues();
        cv.put("uuid", uuid);
        cv.put("name", a.name != null && !a.name.trim().isEmpty() ? a.name.trim() : "Cuenta");
        cv.put("type", a.type != null ? a.type.toUpperCase(Locale.US) : AccountItem.TYPE_BANK);
        cv.put("currency_code", a.currencyCode != null ? a.currencyCode.toUpperCase(Locale.US) : getDefaultCurrency().code);
        cv.put("currency_scale", MoneyUtils.clampScale(a.currencyScale));
        cv.put("initial_balance_minor", a.initialBalanceMinor);
        cv.put("credit_limit_minor", Math.max(0L, a.creditLimitMinor));
        cv.put("cut_off_day", Math.max(0, Math.min(31, a.cutOffDay)));
        cv.put("payment_due_day", Math.max(0, Math.min(31, a.paymentDueDay)));
        cv.put("icon", a.icon != null && !a.icon.isEmpty() ? a.icon : AccountItem.defaultIconForType(a.type));
        cv.put("color_hex", a.colorHex != null && !a.colorHex.isEmpty() ? a.colorHex : AccountItem.defaultColorForType(a.type));
        cv.put("is_archived", a.isArchived);
        cv.put("created_at", a.createdAt != null && !a.createdAt.isEmpty() ? a.createdAt : getCurrentDateTime());

        if (a.id > 0) {
            db.update(TABLE_ACCOUNTS, cv, "id = ?", new String[]{String.valueOf(a.id)});
            return a.id;
        }
        Cursor existing = db.rawQuery("SELECT id FROM " + TABLE_ACCOUNTS + " WHERE uuid = ? LIMIT 1", new String[]{uuid});
        if (existing != null) {
            try {
                if (existing.moveToFirst()) {
                    long eid = existing.getLong(0);
                    db.update(TABLE_ACCOUNTS, cv, "id = ?", new String[]{String.valueOf(eid)});
                    return eid;
                }
            } finally {
                existing.close();
            }
        }
        return db.insertOrThrow(TABLE_ACCOUNTS, null, cv);
    }

    /**
     * Archives an account if it has any historical transactions/transfers/recurrences (preserving 100% of history),
     * or deletes it if completely unused and at least one other active account exists.
     */
    public String archiveOrDeleteAccount(long accountId) {
        List<AccountItem> active = getAllAccounts(false);
        boolean isCurrentlyActive = false;
        for (AccountItem a : active) {
            if (a.id == accountId) { isCurrentlyActive = true; break; }
        }
        if (isCurrentlyActive && active.size() <= 1) {
            throw new IllegalStateException("Debes conservar al menos una cuenta activa.");
        }

        SQLiteDatabase db = this.getWritableDatabase();
        int refs = 0;
        Cursor c1 = db.rawQuery("SELECT COUNT(*) FROM " + TABLE_TRANSACTIONS + " WHERE account_id = ?", new String[]{String.valueOf(accountId)});
        if (c1 != null) { try { if (c1.moveToFirst()) refs += c1.getInt(0); } finally { c1.close(); } }
        Cursor c2 = db.rawQuery("SELECT COUNT(*) FROM " + TABLE_FIXED + " WHERE account_id = ?", new String[]{String.valueOf(accountId)});
        if (c2 != null) { try { if (c2.moveToFirst()) refs += c2.getInt(0); } finally { c2.close(); } }

        if (refs > 0) {
            setAccountArchived(accountId, 1);
            return "ARCHIVED";
        } else {
            db.delete(TABLE_ACCOUNTS, "id = ?", new String[]{String.valueOf(accountId)});
            return "DELETED";
        }
    }

    public void setAccountArchived(long accountId, int archived) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("is_archived", archived);
        db.update(TABLE_ACCOUNTS, cv, "id = ?", new String[]{String.valueOf(accountId)});
    }

    /**
     * Computes exact balance (for Asset accounts) or exact pending debt (for CREDIT_CARD accounts)
     * in the account's own currency minor units.
     */
    public long getAccountBalanceOrDebtMinor(AccountItem acct) {
        if (acct == null) return 0L;
        SQLiteDatabase db = this.getReadableDatabase();

        long incomes = 0L;
        long expenses = 0L;
        long transfersIn = 0L;
        long transfersOut = 0L;

        Cursor c = db.rawQuery(
                "SELECT type, original_amount_minor, currency_code, currency_scale, base_amount_minor, base_currency_code, base_currency_scale " +
                "FROM " + TABLE_TRANSACTIONS + " WHERE account_id = ?",
                new String[]{String.valueOf(acct.id)});
        if (c != null) {
            try {
                while (c.moveToNext()) {
                    String type = c.getString(0);
                    long origMinor = c.getLong(1);
                    String origCur = c.getString(2);
                    int origScale = c.getInt(3);
                    long baseMinor = c.getLong(4);
                    String baseCur = c.getString(5);
                    int baseScale = c.getInt(6);

                    long amtInAcctMinor = resolveAmountInAccountCurrency(
                            acct, origMinor, origCur, origScale, baseMinor, baseCur, baseScale);

                    if (Transaction.TYPE_INCOME.equalsIgnoreCase(type)) {
                        incomes = MoneyUtils.safeAdd(incomes, amtInAcctMinor);
                    } else if (Transaction.TYPE_EXPENSE.equalsIgnoreCase(type)) {
                        expenses = MoneyUtils.safeAdd(expenses, amtInAcctMinor);
                    } else if (Transaction.TYPE_TRANSFER_IN.equalsIgnoreCase(type)) {
                        transfersIn = MoneyUtils.safeAdd(transfersIn, amtInAcctMinor);
                    } else if (Transaction.TYPE_TRANSFER_OUT.equalsIgnoreCase(type)) {
                        transfersOut = MoneyUtils.safeAdd(transfersOut, amtInAcctMinor);
                    }
                }
            } finally {
                c.close();
            }
        }

        if (acct.isCreditCard()) {
            return AccountLedgerUtils.computeCreditCardDebtMinor(
                    acct.initialBalanceMinor, expenses, transfersOut, transfersIn, incomes);
        } else {
            return AccountLedgerUtils.computeAssetBalanceMinor(
                    acct.initialBalanceMinor, incomes, transfersIn, expenses, transfersOut);
        }
    }

    private long resolveAmountInAccountCurrency(
            AccountItem acct,
            long origMinor, String origCur, int origScale,
            long baseMinor, String baseCur, int baseScale) {

        if (acct.currencyCode.equalsIgnoreCase(origCur)) {
            if (acct.currencyScale == origScale) return origMinor;
            return MoneyUtils.convertMinor(origMinor, origScale, BigDecimal.ONE, acct.currencyScale);
        }
        if (acct.currencyCode.equalsIgnoreCase(baseCur)) {
            if (acct.currencyScale == baseScale) return baseMinor;
            return MoneyUtils.convertMinor(baseMinor, baseScale, BigDecimal.ONE, acct.currencyScale);
        }
        // Fallback: convert via base currency rate
        CurrencyItem acctCurItem = getCurrencyByCode(acct.currencyCode);
        if (acctCurItem != null && acctCurItem.getRateBigDecimal().compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal inv = BigDecimal.ONE.divide(acctCurItem.getRateBigDecimal(), 8, java.math.RoundingMode.HALF_UP);
            return MoneyUtils.convertMinor(baseMinor, baseScale, inv, acct.currencyScale);
        }
        return MoneyUtils.convertMinor(origMinor, origScale, BigDecimal.ONE, acct.currencyScale);
    }

    /**
     * Computes Liquid Assets, Credit Card Debt (Liability), and Net Worth (Patrimonio Neto)
     * in the active base currency across all non-archived accounts.
     */
    public NetWorthSummary getNetWorthSummaryMinor() {
        CurrencyItem baseCur = getDefaultCurrency();
        List<AccountItem> activeAccounts = getAllAccounts(false);

        long totalAssetsBase = 0L;
        long totalCardDebtBase = 0L;

        for (AccountItem acct : activeAccounts) {
            long valMinor = getAccountBalanceOrDebtMinor(acct);
            long valInBase;
            if (baseCur.code.equalsIgnoreCase(acct.currencyCode)) {
                valInBase = (baseCur.scale == acct.currencyScale)
                        ? valMinor
                        : MoneyUtils.convertMinor(Math.abs(valMinor), acct.currencyScale, BigDecimal.ONE, baseCur.scale) * (valMinor < 0 ? -1L : 1L);
            } else {
                CurrencyItem acctCur = getCurrencyByCode(acct.currencyCode);
                BigDecimal rate = (acctCur != null) ? acctCur.getRateBigDecimal() : BigDecimal.ONE;
                long absConv = MoneyUtils.convertMinor(Math.abs(valMinor), acct.currencyScale, rate, baseCur.scale);
                valInBase = valMinor < 0 ? -absConv : absConv;
            }

            if (acct.isCreditCard()) {
                totalCardDebtBase = MoneyUtils.safeAdd(totalCardDebtBase, valInBase);
            } else {
                totalAssetsBase = MoneyUtils.safeAdd(totalAssetsBase, valInBase);
            }
        }

        long netWorth = AccountLedgerUtils.computeNetWorthMinor(totalAssetsBase, totalCardDebtBase);
        return new NetWorthSummary(totalAssetsBase, totalCardDebtBase, netWorth);
    }

    // -------------------- PHASE 2: ATOMIC TRANSFERS & CARD PAYMENTS --------------------

    /**
     * Creates or updates an own-account transfer (or credit card payment) atomically in a single SQLite transaction.
     * - Inserts/updates `transfers`
     * - Inserts `TRANSFER_OUT` on `fromAccount` and `TRANSFER_IN` on `toAccount` (excluded from global INCOME/EXPENSE!)
     * - Inserts explicit `EXPENSE` (`category = 'Comisiones'`) ONLY if `feeFromMinor > 0`.
     */
    public long saveOrUpdateTransferAtomic(
            Long existingTransferId,
            long fromAccountId,
            long toAccountId,
            long fromAmountMinor,
            long toAmountMinor,
            String rateDecimal,
            long feeFromMinor,
            String dateTimeIso,
            String note) {

        if (fromAccountId == toAccountId) {
            throw new IllegalArgumentException("La cuenta origen y destino deben ser distintas.");
        }
        if (fromAmountMinor <= 0 || toAmountMinor <= 0) {
            throw new IllegalArgumentException("El monto a transferir debe ser mayor que cero.");
        }
        if (feeFromMinor < 0) {
            throw new IllegalArgumentException("La comisión no puede ser negativa.");
        }

        AccountItem fromAcct = getAccountById(fromAccountId);
        AccountItem toAcct = getAccountById(toAccountId);
        if (fromAcct == null || toAcct == null) {
            throw new IllegalArgumentException("Cuenta origen o destino inexistente.");
        }

        CurrencyItem baseCur = getDefaultCurrency();
        CurrencyItem fromCur = getCurrencyByCode(fromAcct.currencyCode);
        CurrencyItem toCur = getCurrencyByCode(toAcct.currencyCode);
        BigDecimal fromToBaseRate = (fromCur != null && !baseCur.code.equalsIgnoreCase(fromAcct.currencyCode))
                ? fromCur.getRateBigDecimal() : BigDecimal.ONE;
        BigDecimal toToBaseRate = (toCur != null && !baseCur.code.equalsIgnoreCase(toAcct.currencyCode))
                ? toCur.getRateBigDecimal() : BigDecimal.ONE;

        long fromBaseMinor = MoneyUtils.convertMinor(fromAmountMinor, fromAcct.currencyScale, fromToBaseRate, baseCur.scale);
        long toBaseMinor = MoneyUtils.convertMinor(toAmountMinor, toAcct.currencyScale, toToBaseRate, baseCur.scale);
        long feeBaseMinor = feeFromMinor > 0
                ? MoneyUtils.convertMinor(feeFromMinor, fromAcct.currencyScale, fromToBaseRate, baseCur.scale) : 0L;

        String cleanDate = (dateTimeIso != null && dateTimeIso.length() >= 10) ? dateTimeIso : getCurrentDateTime();
        String monthYear = cleanDate.substring(0, 7);
        int isCardPayment = toAcct.isCreditCard() ? 1 : 0;
        String sourceTag = isCardPayment == 1 ? "CARD_PAYMENT" : "TRANSFER";
        String defaultTitle = isCardPayment == 1
                ? ("Pago de tarjeta: " + toAcct.name)
                : ("Transferencia: " + fromAcct.name + " → " + toAcct.name);
        String finalDesc = (note != null && !note.trim().isEmpty()) ? note.trim() : defaultTitle;

        SQLiteDatabase db = this.getWritableDatabase();
        db.beginTransaction();
        try {
            long transferId;
            ContentValues tcv = new ContentValues();
            tcv.put("from_account_id", fromAccountId);
            tcv.put("to_account_id", toAccountId);
            tcv.put("from_amount_minor", fromAmountMinor);
            tcv.put("from_currency_code", fromAcct.currencyCode);
            tcv.put("from_currency_scale", fromAcct.currencyScale);
            tcv.put("to_amount_minor", toAmountMinor);
            tcv.put("to_currency_code", toAcct.currencyCode);
            tcv.put("to_currency_scale", toAcct.currencyScale);
            tcv.put("exchange_rate_decimal", rateDecimal != null && !rateDecimal.isEmpty() ? rateDecimal : "1");
            tcv.put("fee_amount_minor", feeFromMinor);
            tcv.put("fee_base_amount_minor", feeBaseMinor);
            tcv.put("date", cleanDate);
            tcv.put("month_year", monthYear);
            tcv.put("description", finalDesc);
            tcv.put("is_card_payment", isCardPayment);

            if (existingTransferId != null && existingTransferId > 0) {
                transferId = existingTransferId;
                db.update(TABLE_TRANSFERS, tcv, "id = ?", new String[]{String.valueOf(transferId)});
                // Remove old linked legs & fee so they are recreated cleanly and atomically
                db.delete(TABLE_TRANSACTIONS, "transfer_id = ?", new String[]{String.valueOf(transferId)});
            } else {
                tcv.put("uuid", UUID.randomUUID().toString());
                tcv.put("created_at", getCurrentDateTime());
                transferId = db.insertOrThrow(TABLE_TRANSFERS, null, tcv);
            }

            String catLabel = isCardPayment == 1 ? "Pago de Tarjeta" : "Transferencia Propia";

            // Leg 1: Debit origin (TRANSFER_OUT)
            Transaction legOut = new Transaction(
                    UUID.randomUUID().toString(),
                    Transaction.TYPE_TRANSFER_OUT,
                    fromAccountId,
                    null,
                    transferId,
                    fromAmountMinor,
                    fromAcct.currencyCode,
                    fromAcct.currencyScale,
                    fromBaseMinor,
                    baseCur.code,
                    baseCur.scale,
                    MoneyUtils.normalizeRateString(fromToBaseRate),
                    catLabel,
                    finalDesc + " (Salida de " + fromAcct.name + ")",
                    cleanDate,
                    monthYear,
                    0,
                    sourceTag,
                    null
            );
            insertTransactionInTx(db, legOut);

            // Leg 2: Credit destination (TRANSFER_IN)
            Transaction legIn = new Transaction(
                    UUID.randomUUID().toString(),
                    Transaction.TYPE_TRANSFER_IN,
                    toAccountId,
                    null,
                    transferId,
                    toAmountMinor,
                    toAcct.currencyCode,
                    toAcct.currencyScale,
                    toBaseMinor,
                    baseCur.code,
                    baseCur.scale,
                    MoneyUtils.normalizeRateString(toToBaseRate),
                    catLabel,
                    finalDesc + (isCardPayment == 1 ? " (Abono a " + toAcct.name + ")" : " (Entrada a " + toAcct.name + ")"),
                    cleanDate,
                    monthYear,
                    0,
                    sourceTag,
                    null
            );
            insertTransactionInTx(db, legIn);

            // Optional Leg 3: Explicit transfer commission (EXPENSE)
            if (feeFromMinor > 0) {
                Transaction feeTx = new Transaction(
                        UUID.randomUUID().toString(),
                        Transaction.TYPE_EXPENSE,
                        fromAccountId,
                        null,
                        transferId,
                        feeFromMinor,
                        fromAcct.currencyCode,
                        fromAcct.currencyScale,
                        feeBaseMinor,
                        baseCur.code,
                        baseCur.scale,
                        MoneyUtils.normalizeRateString(fromToBaseRate),
                        "Comisiones",
                        "Comisión bancaria: " + finalDesc,
                        cleanDate,
                        monthYear,
                        0,
                        "TRANSFER_FEE",
                        null
                );
                insertTransactionInTx(db, feeTx);
            }

            db.setTransactionSuccessful();
            return transferId;
        } finally {
            db.endTransaction();
        }
    }

    public void deleteTransferAtomic(long transferId) {
        SQLiteDatabase db = this.getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete(TABLE_TRANSACTIONS, "transfer_id = ?", new String[]{String.valueOf(transferId)});
            db.delete(TABLE_TRANSFERS, "id = ?", new String[]{String.valueOf(transferId)});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public TransferItem getTransferById(long transferId) {
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT * FROM " + TABLE_TRANSFERS + " WHERE id = ? LIMIT 1",
                new String[]{String.valueOf(transferId)});
        if (c != null) {
            try {
                if (c.moveToFirst()) return readTransferFromCursor(c);
            } finally {
                c.close();
            }
        }
        return null;
    }

    public List<TransferItem> getAllTransfers() {
        List<TransferItem> list = new ArrayList<>();
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT * FROM " + TABLE_TRANSFERS + " ORDER BY id ASC", null);
        if (c != null) {
            try {
                while (c.moveToNext()) list.add(readTransferFromCursor(c));
            } finally {
                c.close();
            }
        }
        return list;
    }

    private TransferItem readTransferFromCursor(Cursor c) {
        TransferItem tr = new TransferItem();
        tr.id = c.getLong(c.getColumnIndexOrThrow("id"));
        tr.uuid = c.getString(c.getColumnIndexOrThrow("uuid"));
        tr.fromAccountId = c.getLong(c.getColumnIndexOrThrow("from_account_id"));
        tr.toAccountId = c.getLong(c.getColumnIndexOrThrow("to_account_id"));
        tr.fromAmountMinor = c.getLong(c.getColumnIndexOrThrow("from_amount_minor"));
        tr.fromCurrencyCode = c.getString(c.getColumnIndexOrThrow("from_currency_code"));
        tr.fromCurrencyScale = c.getInt(c.getColumnIndexOrThrow("from_currency_scale"));
        tr.toAmountMinor = c.getLong(c.getColumnIndexOrThrow("to_amount_minor"));
        tr.toCurrencyCode = c.getString(c.getColumnIndexOrThrow("to_currency_code"));
        tr.toCurrencyScale = c.getInt(c.getColumnIndexOrThrow("to_currency_scale"));
        tr.exchangeRateDecimal = c.getString(c.getColumnIndexOrThrow("exchange_rate_decimal"));
        tr.feeAmountMinor = c.getLong(c.getColumnIndexOrThrow("fee_amount_minor"));
        tr.feeBaseAmountMinor = c.getLong(c.getColumnIndexOrThrow("fee_base_amount_minor"));
        tr.date = c.getString(c.getColumnIndexOrThrow("date"));
        tr.monthYear = c.getString(c.getColumnIndexOrThrow("month_year"));
        tr.description = c.getString(c.getColumnIndexOrThrow("description"));
        tr.isCardPayment = c.getInt(c.getColumnIndexOrThrow("is_card_payment"));
        return tr;
    }

    // -------------------- PHASE 2: CUSTOM CATEGORIES & SUBCATEGORIES --------------------

    public List<CategoryItem> getAllCategories(String typeFilter, boolean includeArchived) {
        List<CategoryItem> list = new ArrayList<>();
        SQLiteDatabase db = this.getReadableDatabase();
        StringBuilder sql = new StringBuilder(
                "SELECT c.*, p.name AS parent_name FROM " + TABLE_CATEGORIES + " c " +
                "LEFT JOIN " + TABLE_CATEGORIES + " p ON c.parent_id = p.id WHERE 1=1 ");
        List<String> args = new ArrayList<>();
        if (!includeArchived) {
            sql.append("AND c.is_archived = 0 ");
        }
        if (typeFilter != null && !typeFilter.isEmpty()) {
            sql.append("AND (c.type = ? OR c.type = 'BOTH') ");
            args.add(typeFilter.toUpperCase(Locale.US));
        }
        sql.append("ORDER BY c.is_archived ASC, COALESCE(p.name, c.name) ASC, CASE WHEN c.parent_id IS NULL THEN 0 ELSE 1 END, c.name ASC");

        Cursor c = db.rawQuery(sql.toString(), args.toArray(new String[0]));
        if (c != null) {
            try {
                while (c.moveToNext()) {
                    CategoryItem item = new CategoryItem();
                    item.id = c.getLong(c.getColumnIndexOrThrow("id"));
                    item.uuid = c.getString(c.getColumnIndexOrThrow("uuid"));
                    item.name = c.getString(c.getColumnIndexOrThrow("name"));
                    item.type = c.getString(c.getColumnIndexOrThrow("type"));
                    int pIdx = c.getColumnIndex("parent_id");
                    if (pIdx >= 0 && !c.isNull(pIdx)) item.parentId = c.getLong(pIdx);
                    int pNameIdx = c.getColumnIndex("parent_name");
                    if (pNameIdx >= 0 && !c.isNull(pNameIdx)) item.parentName = c.getString(pNameIdx);
                    item.icon = c.getString(c.getColumnIndexOrThrow("icon"));
                    item.colorHex = c.getString(c.getColumnIndexOrThrow("color_hex"));
                    item.isArchived = c.getInt(c.getColumnIndexOrThrow("is_archived"));
                    list.add(item);
                }
            } finally {
                c.close();
            }
        }
        return list;
    }

    public List<CategoryItem> getTopLevelCategories(String typeFilter) {
        List<CategoryItem> all = getAllCategories(typeFilter, false);
        List<CategoryItem> roots = new ArrayList<>();
        for (CategoryItem c : all) {
            if (c.parentId == null) roots.add(c);
        }
        return roots;
    }

    public long insertOrUpdateCategory(CategoryItem item) {
        SQLiteDatabase db = this.getWritableDatabase();
        return insertOrUpdateCategoryInTx(db, item);
    }

    public long insertOrUpdateCategoryInTx(SQLiteDatabase db, CategoryItem item) {
        String uuid = (item.uuid != null && !item.uuid.trim().isEmpty()) ? item.uuid.trim() : UUID.randomUUID().toString();
        item.uuid = uuid;

        ContentValues cv = new ContentValues();
        cv.put("uuid", uuid);
        cv.put("name", item.name != null ? item.name.trim() : "Categoría");
        cv.put("type", item.type != null ? item.type.toUpperCase(Locale.US) : CategoryItem.TYPE_EXPENSE);
        if (item.parentId != null && item.parentId > 0) {
            cv.put("parent_id", item.parentId);
        } else {
            cv.putNull("parent_id");
        }
        cv.put("icon", item.icon != null ? item.icon : "•");
        cv.put("color_hex", item.colorHex != null ? item.colorHex : "#5E72E4");
        cv.put("is_archived", item.isArchived);

        if (item.id > 0) {
            db.update(TABLE_CATEGORIES, cv, "id = ?", new String[]{String.valueOf(item.id)});
            return item.id;
        }
        return db.insertOrThrow(TABLE_CATEGORIES, null, cv);
    }

    /**
     * Archives used categories instead of deleting historical references!
     */
    public String archiveOrDeleteCategory(CategoryItem cat) {
        SQLiteDatabase db = this.getWritableDatabase();
        int used = 0;
        Cursor c1 = db.rawQuery(
                "SELECT COUNT(*) FROM " + TABLE_TRANSACTIONS + " WHERE category_id = ? OR LOWER(TRIM(category)) = LOWER(TRIM(?))",
                new String[]{String.valueOf(cat.id), cat.getFullDisplayName()});
        if (c1 != null) { try { if (c1.moveToFirst()) used += c1.getInt(0); } finally { c1.close(); } }

        Cursor c2 = db.rawQuery("SELECT COUNT(*) FROM " + TABLE_CATEGORIES + " WHERE parent_id = ?",
                new String[]{String.valueOf(cat.id)});
        if (c2 != null) { try { if (c2.moveToFirst()) used += c2.getInt(0); } finally { c2.close(); } }

        if (used > 0) {
            setCategoryArchived(cat.id, 1);
            return "ARCHIVED";
        } else {
            db.delete(TABLE_CATEGORIES, "id = ?", new String[]{String.valueOf(cat.id)});
            return "DELETED";
        }
    }

    public void setCategoryArchived(long catId, int archived) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("is_archived", archived);
        db.update(TABLE_CATEGORIES, cv, "id = ?", new String[]{String.valueOf(catId)});
    }

    // -------------------- PHASE 2: LOCAL MERCHANT RULES --------------------

    public long upsertMerchantRule(String merchantRaw, String targetCategory, Long targetAccountId) {
        SQLiteDatabase db = this.getWritableDatabase();
        return upsertMerchantRuleInTx(db, merchantRaw, targetCategory, targetAccountId);
    }

    public long upsertMerchantRuleInTx(SQLiteDatabase db, String merchantRaw, String targetCategory, Long targetAccountId) {
        String pattern = MerchantRuleItem.normalizePattern(merchantRaw);
        if (pattern.length() < 2) return -1L;

        ContentValues cv = new ContentValues();
        cv.put("merchant_pattern", pattern);
        cv.put("target_category", targetCategory != null && !targetCategory.trim().isEmpty() ? targetCategory.trim() : "Compras");
        if (targetAccountId != null && targetAccountId > 0) {
            cv.put("target_account_id", targetAccountId);
        } else {
            cv.putNull("target_account_id");
        }
        cv.put("updated_at", getCurrentDateTime());

        Cursor c = db.rawQuery("SELECT id FROM " + TABLE_MERCHANT_RULES + " WHERE merchant_pattern = ? LIMIT 1",
                new String[]{pattern});
        long existingId = -1L;
        if (c != null) {
            try { if (c.moveToFirst()) existingId = c.getLong(0); } finally { c.close(); }
        }
        if (existingId > 0) {
            db.update(TABLE_MERCHANT_RULES, cv, "id = ?", new String[]{String.valueOf(existingId)});
            return existingId;
        }
        cv.put("uuid", UUID.randomUUID().toString());
        return db.insertOrThrow(TABLE_MERCHANT_RULES, null, cv);
    }

    public MerchantRuleItem findMatchingMerchantRule(String merchantText) {
        String norm = MerchantRuleItem.normalizePattern(merchantText);
        if (norm.isEmpty()) return null;

        List<MerchantRuleItem> all = getAllMerchantRules();
        // Longest pattern match wins for specificity (e.g. "uber eats" beats "uber")
        MerchantRuleItem best = null;
        for (MerchantRuleItem r : all) {
            if (r.merchantPattern != null && !r.merchantPattern.isEmpty() && norm.contains(r.merchantPattern)) {
                if (best == null || r.merchantPattern.length() > best.merchantPattern.length()) {
                    best = r;
                }
            }
        }
        return best;
    }

    public List<MerchantRuleItem> getAllMerchantRules() {
        List<MerchantRuleItem> list = new ArrayList<>();
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery(
                "SELECT r.*, a.name AS acct_name FROM " + TABLE_MERCHANT_RULES + " r " +
                "LEFT JOIN " + TABLE_ACCOUNTS + " a ON r.target_account_id = a.id ORDER BY r.merchant_pattern ASC",
                null);
        if (c != null) {
            try {
                while (c.moveToNext()) {
                    MerchantRuleItem item = new MerchantRuleItem();
                    item.id = c.getLong(c.getColumnIndexOrThrow("id"));
                    item.uuid = c.getString(c.getColumnIndexOrThrow("uuid"));
                    item.merchantPattern = c.getString(c.getColumnIndexOrThrow("merchant_pattern"));
                    item.targetCategory = c.getString(c.getColumnIndexOrThrow("target_category"));
                    int aIdx = c.getColumnIndex("target_account_id");
                    if (aIdx >= 0 && !c.isNull(aIdx)) item.targetAccountId = c.getLong(aIdx);
                    int aNameIdx = c.getColumnIndex("acct_name");
                    if (aNameIdx >= 0 && !c.isNull(aNameIdx)) item.targetAccountName = c.getString(aNameIdx);
                    item.updatedAt = c.getString(c.getColumnIndexOrThrow("updated_at"));
                    list.add(item);
                }
            } finally {
                c.close();
            }
        }
        return list;
    }

    public void deleteMerchantRule(long id) {
        SQLiteDatabase db = this.getWritableDatabase();
        db.delete(TABLE_MERCHANT_RULES, "id = ?", new String[]{String.valueOf(id)});
    }

    // -------------------- PHASE 3: CATEGORY BUDGETS, UNDO, THEME & ANALYTICS --------------------

    public long saveOrUpdateCategoryBudget(CategoryBudgetItem item) {
        if (item == null || item.categoryName == null || item.categoryName.trim().isEmpty()) {
            throw new IllegalArgumentException("La categoría del presupuesto es obligatoria.");
        }
        if (item.limitMinor <= 0) {
            throw new IllegalArgumentException("El monto del presupuesto debe ser mayor a cero.");
        }
        SQLiteDatabase db = this.getWritableDatabase();
        String cleanCat = item.categoryName.trim();
        CurrencyItem baseCur = getDefaultCurrency();
        String curCode = (item.currencyCode != null && !item.currencyCode.trim().isEmpty())
                ? item.currencyCode.trim().toUpperCase(Locale.US)
                : (baseCur != null ? baseCur.code : "GTQ");
        int curScale = item.currencyScale >= 0 ? item.currencyScale : (baseCur != null ? baseCur.scale : 2);

        ContentValues cv = new ContentValues();
        cv.put("category_name", cleanCat);
        if (item.categoryId != null && item.categoryId > 0) {
            cv.put("category_id", item.categoryId);
        } else {
            cv.putNull("category_id");
        }
        cv.put("limit_minor", item.limitMinor);
        cv.put("currency_code", curCode);
        cv.put("currency_scale", curScale);
        cv.put("alert_80_enabled", item.alert80Enabled ? 1 : 0);
        cv.put("alert_100_enabled", item.alert100Enabled ? 1 : 0);
        cv.put("last_alert_80_month", item.lastAlert80Month == null ? "" : item.lastAlert80Month);
        cv.put("last_alert_100_month", item.lastAlert100Month == null ? "" : item.lastAlert100Month);
        cv.put("is_active", item.isActive);

        if (item.id > 0) {
            db.update(TABLE_BUDGETS, cv, "id = ?", new String[]{String.valueOf(item.id)});
            return item.id;
        }

        // Prevent duplicate active budget for same normalized category
        Cursor c = db.rawQuery(
                "SELECT id FROM " + TABLE_BUDGETS + " WHERE LOWER(TRIM(category_name)) = LOWER(TRIM(?)) LIMIT 1",
                new String[]{cleanCat});
        long existingId = -1L;
        if (c != null) {
            try { if (c.moveToFirst()) existingId = c.getLong(0); } finally { c.close(); }
        }
        if (existingId > 0) {
            db.update(TABLE_BUDGETS, cv, "id = ?", new String[]{String.valueOf(existingId)});
            return existingId;
        }

        cv.put("uuid", (item.uuid != null && !item.uuid.trim().isEmpty()) ? item.uuid.trim() : UUID.randomUUID().toString());
        return db.insertOrThrow(TABLE_BUDGETS, null, cv);
    }

    public List<CategoryBudgetItem> getAllCategoryBudgets(boolean includeInactive) {
        List<CategoryBudgetItem> list = new ArrayList<>();
        SQLiteDatabase db = this.getReadableDatabase();
        String sql = "SELECT * FROM " + TABLE_BUDGETS +
                (includeInactive ? "" : " WHERE is_active = 1") +
                " ORDER BY category_name ASC";
        Cursor c = db.rawQuery(sql, null);
        if (c != null) {
            try {
                while (c.moveToNext()) {
                    CategoryBudgetItem item = new CategoryBudgetItem();
                    item.id = c.getLong(c.getColumnIndexOrThrow("id"));
                    item.uuid = c.getString(c.getColumnIndexOrThrow("uuid"));
                    item.categoryName = c.getString(c.getColumnIndexOrThrow("category_name"));
                    int catIdIdx = c.getColumnIndex("category_id");
                    if (catIdIdx >= 0 && !c.isNull(catIdIdx)) item.categoryId = c.getLong(catIdIdx);
                    item.limitMinor = c.getLong(c.getColumnIndexOrThrow("limit_minor"));
                    item.currencyCode = c.getString(c.getColumnIndexOrThrow("currency_code"));
                    item.currencyScale = c.getInt(c.getColumnIndexOrThrow("currency_scale"));
                    item.alert80Enabled = c.getInt(c.getColumnIndexOrThrow("alert_80_enabled")) == 1;
                    item.alert100Enabled = c.getInt(c.getColumnIndexOrThrow("alert_100_enabled")) == 1;
                    item.lastAlert80Month = c.getString(c.getColumnIndexOrThrow("last_alert_80_month"));
                    item.lastAlert100Month = c.getString(c.getColumnIndexOrThrow("last_alert_100_month"));
                    item.isActive = c.getInt(c.getColumnIndexOrThrow("is_active"));
                    list.add(item);
                }
            } finally {
                c.close();
            }
        }
        return list;
    }

    public void deleteCategoryBudget(long id) {
        SQLiteDatabase db = this.getWritableDatabase();
        db.delete(TABLE_BUDGETS, "id = ?", new String[]{String.valueOf(id)});
    }

    public void markCategoryBudgetAlertSent(long budgetId, int level, String monthYear) {
        if (budgetId <= 0 || monthYear == null || monthYear.isEmpty()) return;
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues cv = new ContentValues();
        if (level >= 100) {
            cv.put("last_alert_100_month", monthYear);
        } else {
            cv.put("last_alert_80_month", monthYear);
        }
        db.update(TABLE_BUDGETS, cv, "id = ?", new String[]{String.valueOf(budgetId)});
    }

    public boolean isBudgetAlertEnabled(int level) {
        String key = (level >= 100) ? "budget_alert_100_enabled" : "budget_alert_80_enabled";
        return "1".equals(getSetting(key, "1"));
    }

    public void setBudgetAlertEnabled(int level, boolean enabled) {
        String key = (level >= 100) ? "budget_alert_100_enabled" : "budget_alert_80_enabled";
        setSetting(key, enabled ? "1" : "0");
    }

    public String getGeneralBudgetLastAlertMonth(int level) {
        String key = (level >= 100) ? "general_budget_last_alert_100_month" : "general_budget_last_alert_80_month";
        return getSetting(key, "");
    }

    public void markGeneralBudgetAlertSent(int level, String monthYear) {
        String key = (level >= 100) ? "general_budget_last_alert_100_month" : "general_budget_last_alert_80_month";
        setSetting(key, monthYear == null ? "" : monthYear);
    }

    public boolean isDarkModeEnabled() {
        return "1".equals(getSetting("dark_mode_enabled", "0"));
    }

    public void setDarkModeEnabled(boolean enabled) {
        setSetting("dark_mode_enabled", enabled ? "1" : "0");
    }

    public Map<Long, String> getAccountNamesMap() {
        Map<Long, String> map = new HashMap<>();
        for (AccountItem a : getAllAccounts(true)) {
            map.put(a.id, a.name);
        }
        return map;
    }

    public long getCumulativeFlowBeforeMonthMinor(String firstMonthYear) {
        if (firstMonthYear == null || firstMonthYear.isEmpty()) return 0L;
        SQLiteDatabase db = this.getReadableDatabase();
        long inc = 0L, exp = 0L;
        Cursor c = db.rawQuery(
                "SELECT type, COALESCE(SUM(base_amount_minor), 0) FROM " + TABLE_TRANSACTIONS +
                " WHERE month_year < ? AND type IN (?, ?) GROUP BY type",
                new String[]{firstMonthYear, Transaction.TYPE_INCOME, Transaction.TYPE_EXPENSE});
        if (c != null) {
            try {
                while (c.moveToNext()) {
                    String t = c.getString(0);
                    long v = c.getLong(1);
                    if (Transaction.TYPE_INCOME.equals(t)) inc = v;
                    else if (Transaction.TYPE_EXPENSE.equals(t)) exp = v;
                }
            } finally {
                c.close();
            }
        }
        return inc - exp;
    }

    public long restoreDeletedTransactionAtomic(Transaction tx) {
        if (tx == null || tx.isTransferLeg()) return -1L;
        SQLiteDatabase db = this.getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues cv = new ContentValues();
            cv.put("uuid", (tx.uuid != null && !tx.uuid.isEmpty()) ? tx.uuid : UUID.randomUUID().toString());
            cv.put("type", tx.type);
            if (tx.accountId != null && tx.accountId > 0) cv.put("account_id", tx.accountId);
            if (tx.categoryId != null && tx.categoryId > 0) cv.put("category_id", tx.categoryId);
            cv.put("amount", MoneyUtils.minorToLegacyDouble(tx.baseAmountMinor, tx.baseCurrencyScale));
            cv.put("original_amount", MoneyUtils.minorToLegacyDouble(tx.originalAmountMinor, tx.currencyScale));
            cv.put("exchange_rate", MoneyUtils.parsePositiveRateOrOne(tx.exchangeRateDecimal).doubleValue());
            cv.put("original_amount_minor", tx.originalAmountMinor);
            cv.put("currency_code", tx.currencyCode);
            cv.put("currency_scale", tx.currencyScale);
            cv.put("base_amount_minor", tx.baseAmountMinor);
            cv.put("base_currency_code", tx.baseCurrencyCode);
            cv.put("base_currency_scale", tx.baseCurrencyScale);
            cv.put("exchange_rate_decimal", tx.exchangeRateDecimal != null ? tx.exchangeRateDecimal : "1");
            cv.put("category", tx.category != null ? tx.category : "General");
            cv.put("description", tx.description != null ? tx.description : "");
            cv.put("date", tx.date != null ? tx.date : getCurrentDateTime());
            cv.put("month_year", tx.monthYear != null ? tx.monthYear : getCurrentMonthYear());
            cv.put("is_fixed", tx.isFixed);
            cv.put("source", tx.source != null ? tx.source : Transaction.SOURCE_MANUAL);
            long newId = db.insertWithOnConflict(TABLE_TRANSACTIONS, null, cv, SQLiteDatabase.CONFLICT_REPLACE);
            db.setTransactionSuccessful();
            return newId;
        } finally {
            db.endTransaction();
        }
    }

    // -------------------- PHASE 4: SAVINGS GOALS, CALENDAR & PROJECTION HELPERS --------------------

    public long saveOrUpdateSavingsGoal(SavingsGoalItem goal) {
        if (goal == null || goal.name == null || goal.name.trim().isEmpty()) {
            throw new IllegalArgumentException("El nombre de la meta es obligatorio.");
        }
        if (goal.targetAmountMinor <= 0) {
            throw new IllegalArgumentException("El monto objetivo debe ser mayor a cero.");
        }
        SQLiteDatabase db = this.getWritableDatabase();
        CurrencyItem defCur = getDefaultCurrency();
        String curCode = (goal.currencyCode != null && !goal.currencyCode.trim().isEmpty())
                ? goal.currencyCode.trim().toUpperCase(Locale.US)
                : (defCur != null ? defCur.code : "GTQ");
        int curScale = goal.currencyScale >= 0 ? goal.currencyScale : (defCur != null ? defCur.scale : 2);

        ContentValues cv = new ContentValues();
        cv.put("name", goal.name.trim());
        cv.put("target_amount_minor", goal.targetAmountMinor);
        cv.put("saved_amount_minor", Math.max(0L, goal.savedAmountMinor));
        cv.put("currency_code", curCode);
        cv.put("currency_scale", curScale);
        cv.put("target_date", goal.targetDate != null ? goal.targetDate.trim() : "");
        if (goal.linkedAccountId != null && goal.linkedAccountId > 0) {
            cv.put("linked_account_id", goal.linkedAccountId);
        } else {
            cv.putNull("linked_account_id");
        }
        cv.put("is_archived", goal.isArchived);

        if (goal.id > 0) {
            db.update(TABLE_SAVINGS_GOALS, cv, "id = ?", new String[]{String.valueOf(goal.id)});
            return goal.id;
        }
        cv.put("uuid", (goal.uuid != null && !goal.uuid.trim().isEmpty()) ? goal.uuid.trim() : UUID.randomUUID().toString());
        cv.put("created_at", (goal.createdAt != null && !goal.createdAt.isEmpty()) ? goal.createdAt : getCurrentDateTime());
        return db.insertOrThrow(TABLE_SAVINGS_GOALS, null, cv);
    }

    public List<SavingsGoalItem> getAllSavingsGoals(boolean includeArchived) {
        List<SavingsGoalItem> list = new ArrayList<>();
        SQLiteDatabase db = this.getReadableDatabase();
        String sql = "SELECT * FROM " + TABLE_SAVINGS_GOALS +
                (includeArchived ? "" : " WHERE is_archived = 0") +
                " ORDER BY is_archived ASC, id DESC";
        Cursor c = db.rawQuery(sql, null);
        if (c != null) {
            try {
                while (c.moveToNext()) {
                    SavingsGoalItem g = new SavingsGoalItem();
                    g.id = c.getLong(c.getColumnIndexOrThrow("id"));
                    g.uuid = c.getString(c.getColumnIndexOrThrow("uuid"));
                    g.name = c.getString(c.getColumnIndexOrThrow("name"));
                    g.targetAmountMinor = c.getLong(c.getColumnIndexOrThrow("target_amount_minor"));
                    g.savedAmountMinor = c.getLong(c.getColumnIndexOrThrow("saved_amount_minor"));
                    g.currencyCode = c.getString(c.getColumnIndexOrThrow("currency_code"));
                    g.currencyScale = c.getInt(c.getColumnIndexOrThrow("currency_scale"));
                    g.targetDate = c.getString(c.getColumnIndexOrThrow("target_date"));
                    int aIdx = c.getColumnIndex("linked_account_id");
                    if (aIdx >= 0 && !c.isNull(aIdx)) g.linkedAccountId = c.getLong(aIdx);
                    g.isArchived = c.getInt(c.getColumnIndexOrThrow("is_archived"));
                    g.createdAt = c.getString(c.getColumnIndexOrThrow("created_at"));
                    list.add(g);
                }
            } finally {
                c.close();
            }
        }
        return list;
    }

    /**
     * Registra un aporte (CONTRIBUTE) o retiro/desasignación (WITHDRAW) en una meta de forma atómica.
     * NUNCA inserta en TABLE_TRANSACTIONS como gasto global: el aporte es asignación virtual (o transferencia aparte).
     */
    public long recordGoalContributionAtomic(long goalId, String type, long amountMinor, String note, Long linkedTransferId) {
        if (goalId <= 0 || amountMinor <= 0) {
            throw new IllegalArgumentException("Meta o monto inválido.");
        }
        SQLiteDatabase db = this.getWritableDatabase();
        db.beginTransaction();
        try {
            Cursor c = db.rawQuery(
                    "SELECT saved_amount_minor, currency_code, currency_scale FROM " + TABLE_SAVINGS_GOALS + " WHERE id = ? LIMIT 1",
                    new String[]{String.valueOf(goalId)});
            if (c == null || !c.moveToFirst()) {
                if (c != null) c.close();
                throw new IllegalArgumentException("Meta de ahorro no encontrada.");
            }
            long currentSaved;
            String curCode;
            int curScale;
            try {
                currentSaved = c.getLong(0);
                curCode = c.getString(1);
                curScale = c.getInt(2);
            } finally {
                c.close();
            }

            long newSaved = FinancialPlanningUtils.applyGoalContribution(currentSaved, type, amountMinor);

            ContentValues gcv = new ContentValues();
            gcv.put("saved_amount_minor", newSaved);
            db.update(TABLE_SAVINGS_GOALS, gcv, "id = ?", new String[]{String.valueOf(goalId)});

            ContentValues ccv = new ContentValues();
            ccv.put("uuid", UUID.randomUUID().toString());
            ccv.put("goal_id", goalId);
            ccv.put("type", GoalContributionItem.TYPE_WITHDRAW.equalsIgnoreCase(type)
                    ? GoalContributionItem.TYPE_WITHDRAW : GoalContributionItem.TYPE_CONTRIBUTE);
            ccv.put("amount_minor", amountMinor);
            ccv.put("currency_code", curCode);
            ccv.put("currency_scale", curScale);
            ccv.put("date", getCurrentDateTime());
            ccv.put("note", note != null ? note.trim() : "");
            if (linkedTransferId != null && linkedTransferId > 0) {
                ccv.put("linked_transfer_id", linkedTransferId);
            }
            long cid = db.insertOrThrow(TABLE_GOAL_CONTRIBUTIONS, null, ccv);

            db.setTransactionSuccessful();
            return cid;
        } finally {
            db.endTransaction();
        }
    }

    public List<GoalContributionItem> getAllGoalContributions() {
        List<GoalContributionItem> list = new ArrayList<>();
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT * FROM " + TABLE_GOAL_CONTRIBUTIONS + " ORDER BY date DESC, id DESC", null);
        if (c != null) {
            try {
                while (c.moveToNext()) {
                    GoalContributionItem item = new GoalContributionItem();
                    item.id = c.getLong(c.getColumnIndexOrThrow("id"));
                    item.uuid = c.getString(c.getColumnIndexOrThrow("uuid"));
                    item.goalId = c.getLong(c.getColumnIndexOrThrow("goal_id"));
                    item.type = c.getString(c.getColumnIndexOrThrow("type"));
                    item.amountMinor = c.getLong(c.getColumnIndexOrThrow("amount_minor"));
                    item.currencyCode = c.getString(c.getColumnIndexOrThrow("currency_code"));
                    item.currencyScale = c.getInt(c.getColumnIndexOrThrow("currency_scale"));
                    item.date = c.getString(c.getColumnIndexOrThrow("date"));
                    item.note = c.getString(c.getColumnIndexOrThrow("note"));
                    int tIdx = c.getColumnIndex("linked_transfer_id");
                    if (tIdx >= 0 && !c.isNull(tIdx)) item.linkedTransferId = c.getLong(tIdx);
                    list.add(item);
                }
            } finally {
                c.close();
            }
        }
        return list;
    }

    public void deleteOrArchiveSavingsGoal(long goalId) {
        SQLiteDatabase db = this.getWritableDatabase();
        Cursor c = db.rawQuery("SELECT COUNT(*) FROM " + TABLE_GOAL_CONTRIBUTIONS + " WHERE goal_id = ?",
                new String[]{String.valueOf(goalId)});
        int count = 0;
        if (c != null) {
            try { if (c.moveToFirst()) count = c.getInt(0); } finally { c.close(); }
        }
        if (count > 0) {
            ContentValues cv = new ContentValues();
            cv.put("is_archived", 1);
            db.update(TABLE_SAVINGS_GOALS, cv, "id = ?", new String[]{String.valueOf(goalId)});
        } else {
            db.delete(TABLE_SAVINGS_GOALS, "id = ?", new String[]{String.valueOf(goalId)});
        }
    }

    public Set<String> getAppliedOccurrenceKeysSet() {
        Set<String> set = new HashSet<>();
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT recurring_id, period_key FROM " + TABLE_OCCURRENCES, null);
        if (c != null) {
            try {
                while (c.moveToNext()) {
                    set.add(c.getLong(0) + "|" + c.getString(1));
                }
            } finally {
                c.close();
            }
        }
        return set;
    }

    public Map<String, BigDecimal> getCurrencyRatesToBaseMap() {
        Map<String, BigDecimal> map = new HashMap<>();
        for (CurrencyItem ci : getAllCurrencies()) {
            map.put(ci.code, ci.isDefault == 1 ? BigDecimal.ONE : MoneyUtils.parsePositiveRateOrOne(ci.rateDecimal));
        }
        return map;
    }

    public Map<Long, Long> getCreditCardDebtsBaseMap() {
        Map<Long, Long> map = new HashMap<>();
        CurrencyItem defCur = getDefaultCurrency();
        int baseScale = defCur != null ? defCur.scale : 2;
        Map<String, BigDecimal> rates = getCurrencyRatesToBaseMap();
        for (AccountItem acc : getAllAccounts(false)) {
            if (!acc.isCreditCard()) continue;
            long debtOrig = getAccountBalanceOrDebtMinor(acc);
            if (debtOrig <= 0) continue;
            BigDecimal rate = rates.containsKey(acc.currencyCode) ? rates.get(acc.currencyCode) : BigDecimal.ONE;
            long debtBase = MoneyUtils.convertMinor(debtOrig, acc.currencyScale, rate, baseScale);
            map.put(acc.id, debtBase);
        }
        return map;
    }

    public boolean isRiskAlertsEnabled() {
        return "1".equals(getSetting("risk_alerts_enabled", "1"));
    }

    public void setRiskAlertsEnabled(boolean enabled) {
        setSetting("risk_alerts_enabled", enabled ? "1" : "0");
    }

    public boolean isHideAmountsLockscreen() {
        return "1".equals(getSetting("hide_amounts_lockscreen", "1"));
    }

    public void setHideAmountsLockscreen(boolean enabled) {
        setSetting("hide_amounts_lockscreen", enabled ? "1" : "0");
    }

    // -------------------- PHASE 5: LOCAL ANALYTICS SUGGESTIONS & CATEGORY FIXES --------------------

    public void updateTransactionCategory(long txId, String newCategory, String txType) {
        if (txId <= 0 || newCategory == null || newCategory.trim().isEmpty()) return;
        String cleanCat = newCategory.trim();
        SQLiteDatabase db = this.getWritableDatabase();
        long catId = ensureCategoryExistsInternal(db, cleanCat, txType != null ? txType : Transaction.TYPE_EXPENSE);
        ContentValues cv = new ContentValues();
        cv.put("category", cleanCat);
        cv.put("category_id", catId);
        db.update(TABLE_TRANSACTIONS, cv, "id = ?", new String[]{String.valueOf(txId)});
    }

    public Set<String> getIgnoredAnalyticsSuggestionKeys() {
        Set<String> set = new HashSet<>();
        String raw = getSetting("ignored_analytics_suggestions", "");
        if (raw == null || raw.trim().isEmpty()) return set;
        String[] parts = raw.split("\\|");
        for (String p : parts) {
            if (p != null && !p.trim().isEmpty()) {
                set.add(p.trim());
            }
        }
        return set;
    }

    public void ignoreAnalyticsSuggestion(String suggestionKey) {
        if (suggestionKey == null || suggestionKey.trim().isEmpty()) return;
        Set<String> keys = getIgnoredAnalyticsSuggestionKeys();
        keys.add(suggestionKey.trim());
        StringBuilder sb = new StringBuilder();
        for (String k : keys) {
            if (sb.length() > 0) sb.append("|");
            sb.append(k);
        }
        setSetting("ignored_analytics_suggestions", sb.toString());
    }

    public void clearIgnoredAnalyticsSuggestions() {
        setSetting("ignored_analytics_suggestions", "");
    }

    // -------------------- PHASE 6: DECIMAL CONVENTION, EDIT TX & FAST COUNTS --------------------

    public MoneyUtils.DecimalConvention getDecimalConvention() {
        String raw = getSetting("decimal_convention", "");
        return MoneyUtils.parseConventionSetting(raw, Locale.getDefault());
    }

    public void setDecimalConvention(MoneyUtils.DecimalConvention convention) {
        if (convention == null) return;
        setSetting("decimal_convention",
                convention == MoneyUtils.DecimalConvention.COMMA_DECIMAL ? "COMMA" : "DOT");
    }

    /**
     * Updates an existing non-transfer transaction atomically while preserving its UUID,
     * historical date/month, and source.
     */
    public boolean updateTransaction(Transaction t) {
        if (t == null || t.id <= 0) {
            throw new IllegalArgumentException("Movimiento inválido para edición.");
        }
        if (t.transferId != null && t.transferId > 0) {
            throw new IllegalArgumentException("Las transferencias vinculadas se editan desde el formulario de transferencias.");
        }
        if (t.originalAmountMinor <= 0 || t.baseAmountMinor <= 0) {
            throw new IllegalArgumentException("El importe del movimiento debe ser mayor que cero.");
        }
        SQLiteDatabase db = this.getWritableDatabase();
        db.beginTransaction();
        try {
            long resolvedAcctId = (t.accountId != null && t.accountId > 0)
                    ? t.accountId : getDefaultAccountIdInternal(db);
            t.accountId = resolvedAcctId;

            String catName = (t.category != null && !t.category.trim().isEmpty()) ? t.category.trim() : "General";
            long resolvedCatId = (t.categoryId != null && t.categoryId > 0)
                    ? t.categoryId : ensureCategoryExistsInternal(db, catName, t.type);
            t.categoryId = resolvedCatId;

            ContentValues cv = new ContentValues();
            cv.put("type", t.type);
            cv.put("account_id", resolvedAcctId);
            cv.put("category_id", resolvedCatId);
            cv.put("original_amount_minor", t.originalAmountMinor);
            cv.put("currency_code", t.currencyCode.toUpperCase(Locale.US));
            cv.put("currency_scale", t.currencyScale);
            cv.put("base_amount_minor", t.baseAmountMinor);
            cv.put("base_currency_code", t.baseCurrencyCode.toUpperCase(Locale.US));
            cv.put("base_currency_scale", t.baseCurrencyScale);
            cv.put("exchange_rate_decimal", t.exchangeRateDecimal);
            cv.put("amount", MoneyUtils.minorToMajor(t.baseAmountMinor, t.baseCurrencyScale).doubleValue());
            cv.put("original_amount", MoneyUtils.minorToMajor(t.originalAmountMinor, t.currencyScale).doubleValue());
            try {
                cv.put("exchange_rate", new BigDecimal(t.exchangeRateDecimal).doubleValue());
            } catch (Exception e) {
                cv.put("exchange_rate", 1.0);
            }
            cv.put("category", catName);
            cv.put("description", t.description != null ? t.description.trim() : "");
            int rows = db.update(TABLE_TRANSACTIONS, cv, "id = ? AND transfer_id IS NULL",
                    new String[]{String.valueOf(t.id)});
            db.setTransactionSuccessful();
            return rows > 0;
        } finally {
            db.endTransaction();
        }
    }

    public static class BackupStats {
        public int transactionsCount;
        public int accountsCount;
        public int categoriesCount;
        public int transfersCount;
        public int merchantRulesCount;
        public int fixedCount;
        public int remindersCount;
        public int currenciesCount;
    }

    private int countRowsInternal(SQLiteDatabase db, String tableName) {
        Cursor c = db.rawQuery("SELECT COUNT(*) FROM " + tableName, null);
        if (c != null) {
            try {
                if (c.moveToFirst()) return c.getInt(0);
            } finally {
                c.close();
            }
        }
        return 0;
    }

    public BackupStats getBackupStatsFast() {
        SQLiteDatabase db = this.getReadableDatabase();
        BackupStats stats = new BackupStats();
        stats.transactionsCount = countRowsInternal(db, TABLE_TRANSACTIONS);
        stats.accountsCount = countRowsInternal(db, TABLE_ACCOUNTS);
        stats.categoriesCount = countRowsInternal(db, TABLE_CATEGORIES);
        stats.transfersCount = countRowsInternal(db, TABLE_TRANSFERS);
        stats.merchantRulesCount = countRowsInternal(db, TABLE_MERCHANT_RULES);
        stats.fixedCount = countRowsInternal(db, TABLE_FIXED);
        stats.remindersCount = countRowsInternal(db, TABLE_REMINDERS);
        stats.currenciesCount = countRowsInternal(db, TABLE_CURRENCIES);
        return stats;
    }

    public List<String> explainQueryPlan(String sql, String[] args) {
        List<String> plan = new ArrayList<>();
        if (sql == null || sql.trim().isEmpty()) return plan;
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery("EXPLAIN QUERY PLAN " + sql, args);
        if (c != null) {
            try {
                while (c.moveToNext()) {
                    StringBuilder line = new StringBuilder();
                    for (int i = 0; i < c.getColumnCount(); i++) {
                        if (i > 0) line.append(" | ");
                        line.append(c.getString(i));
                    }
                    plan.add(line.toString());
                }
            } finally {
                c.close();
            }
        }
        return plan;
    }

    // -------------------- PHASE 8: IDEMPOTENT PET REWARD EVENTS (JOINT ATOMIC TX) --------------------

    public boolean isPetEnabled() {
        return !"0".equals(getSetting(FinancialPetCore.PET_ENABLED_SETTING_KEY, "1"));
    }

    public void setPetEnabled(boolean enabled) {
        setSetting(FinancialPetCore.PET_ENABLED_SETTING_KEY, enabled ? "1" : "0");
    }

    /**
     * Atomically records a unique pet reward event key AND saves the updated pet state
     * in a single SQLite transaction. If `eventKey` was already recorded previously,
     * returns false and rolls back without duplicating food.
     */
    public boolean commitPetRewardEventAtomic(
            String eventKey,
            String eventType,
            String periodKey,
            String entityKey,
            int rations,
            String updatedPetStateJson) {
        if (eventKey == null || eventKey.trim().isEmpty() || updatedPetStateJson == null) {
            return false;
        }
        SQLiteDatabase db = this.getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues cv = new ContentValues();
            cv.put("event_key", eventKey.trim());
            cv.put("event_type", eventType != null ? eventType : "");
            cv.put("period_key", periodKey != null ? periodKey : "");
            cv.put("entity_key", entityKey != null ? entityKey : "");
            cv.put("rations", rations);
            cv.put("created_at", getCurrentDateTime());

            long rowId = db.insertWithOnConflict(TABLE_PET_EVENTS, null, cv, SQLiteDatabase.CONFLICT_IGNORE);
            if (rowId == -1L) {
                return false; // Duplicate event key — do NOT award food twice
            }
            setSettingInTx(db, FinancialPetCore.STATE_KEY, updatedPetStateJson);
            db.setTransactionSuccessful();
            return true;
        } finally {
            db.endTransaction();
        }
    }

    public Set<String> getAllPetRewardEventKeys() {
        Set<String> keys = new HashSet<>();
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT event_key FROM " + TABLE_PET_EVENTS, null);
        if (c != null) {
            try {
                while (c.moveToNext()) {
                    String k = c.getString(0);
                    if (k != null && !k.trim().isEmpty()) keys.add(k.trim());
                }
            } finally {
                c.close();
            }
        }
        return keys;
    }

    public void recordPetRewardEventKeyInTx(SQLiteDatabase db, String eventKey, String eventType, String periodKey, String entityKey, int rations) {
        if (eventKey == null || eventKey.trim().isEmpty()) return;
        ContentValues cv = new ContentValues();
        cv.put("event_key", eventKey.trim());
        cv.put("event_type", eventType != null ? eventType : "");
        cv.put("period_key", periodKey != null ? periodKey : "");
        cv.put("entity_key", entityKey != null ? entityKey : "");
        cv.put("rations", Math.max(0, rations));
        cv.put("created_at", getCurrentDateTime());
        db.insertWithOnConflict(TABLE_PET_EVENTS, null, cv, SQLiteDatabase.CONFLICT_IGNORE);
    }

    // -------------------- PHASE 10: LOCAL INTELLIGENCE, APP LOCK & ATOMIC CSV IMPORT --------------------

    public boolean isLocalIntelligenceEnabled() {
        return !"0".equals(getSetting(com.controlgastos.argon.domain.LocalIntelligenceEngine.SETTING_INTELLIGENCE_ENABLED, "1"));
    }

    public void setLocalIntelligenceEnabled(boolean enabled) {
        setSetting(com.controlgastos.argon.domain.LocalIntelligenceEngine.SETTING_INTELLIGENCE_ENABLED, enabled ? "1" : "0");
    }

    public boolean isAppLockEnabled() {
        return "1".equals(getSetting(AppLockManager.SETTING_APP_LOCK_ENABLED, "0"));
    }

    public void setAppLockEnabled(boolean enabled) {
        setSetting(AppLockManager.SETTING_APP_LOCK_ENABLED, enabled ? "1" : "0");
    }

    /**
     * Imports validated CSV transactions atomically in a single SQLite transaction,
     * skipping any exact UUID collision so repeated imports never corrupt balances.
     */
    public int importTransactionsAtomic(List<Transaction> transactions) {
        if (transactions == null || transactions.isEmpty()) return 0;
        Set<String> existingUuids = getAllTransactionUuids();
        SQLiteDatabase db = this.getWritableDatabase();
        int inserted = 0;
        db.beginTransaction();
        try {
            for (Transaction t : transactions) {
                if (t == null) continue;
                if (t.uuid != null && existingUuids.contains(t.uuid)) continue;
                insertTransactionInTx(db, t);
                if (t.uuid != null) existingUuids.add(t.uuid);
                inserted++;
            }
            db.setTransactionSuccessful();
            return inserted;
        } finally {
            db.endTransaction();
        }
    }

    // -------------------- HELPER DATES --------------------

    public static String getCurrentDateTime() {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
        return sdf.format(new Date());
    }

    public static String getCurrentMonthYear() {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM", Locale.US);
        return sdf.format(new Date());
    }

    public static String getTodayDatePrefix() {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        return sdf.format(new Date());
    }
}
