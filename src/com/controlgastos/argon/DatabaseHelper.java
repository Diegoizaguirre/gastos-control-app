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
    public static final int DATABASE_VERSION = 3;

    // Table names
    public static final String TABLE_TRANSACTIONS = "transactions";
    public static final String TABLE_FIXED = "fixed_transactions";
    public static final String TABLE_OCCURRENCES = "recurring_occurrences";
    public static final String TABLE_REMINDERS = "reminders";
    public static final String TABLE_SETTINGS = "settings";
    public static final String TABLE_CURRENCIES = "currencies";
    public static final String TABLE_NOTIF_EVENTS = "notification_events";
    public static final String TABLE_PENDING_NOTIFS = "pending_notifications";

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
        // 1. Currencies table
        createCurrenciesTable(db);
        seedCurrenciesForFreshInstall(db);

        // 2. Recurring rules table
        db.execSQL("CREATE TABLE " + TABLE_FIXED + " (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "uuid TEXT NOT NULL UNIQUE, " +
                "title TEXT NOT NULL, " +
                "type TEXT NOT NULL, " +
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

        // 4. Transactions table (integer minor units + historical base & rate)
        db.execSQL("CREATE TABLE " + TABLE_TRANSACTIONS + " (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "uuid TEXT NOT NULL UNIQUE, " +
                "type TEXT NOT NULL, " +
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

        // 7. Persistent Notification Idempotency & Review Tray tables
        createNotificationTables(db);
        createIndexes(db);

        // Default settings for a brand-new installation (GTQ suggested initially, user prompted once)
        db.execSQL("INSERT OR REPLACE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('monthly_expense_limit', '0');");
        db.execSQL("INSERT OR REPLACE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('monthly_expense_limit_minor', '0');");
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
                "detected_amount_minor INTEGER NOT NULL DEFAULT 0, " +
                "detected_currency_code TEXT NOT NULL DEFAULT 'GTQ', " +
                "detected_currency_scale INTEGER NOT NULL DEFAULT 2, " +
                "ambiguity_reason TEXT, " +
                "status TEXT NOT NULL DEFAULT 'PENDING', " +
                "created_at TEXT NOT NULL, " +
                "linked_tx_uuid TEXT);");
    }

    private void createIndexes(SQLiteDatabase db) {
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_tx_uuid ON " + TABLE_TRANSACTIONS + "(uuid);");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_tx_month_type_base ON " + TABLE_TRANSACTIONS + "(month_year, type, base_currency_code);");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_tx_date ON " + TABLE_TRANSACTIONS + "(date);");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_tx_category ON " + TABLE_TRANSACTIONS + "(category);");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_tx_source ON " + TABLE_TRANSACTIONS + "(source);");
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_fixed_uuid ON " + TABLE_FIXED + "(uuid);");
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_rem_uuid ON " + TABLE_REMINDERS + "(uuid);");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_pending_status ON " + TABLE_PENDING_NOTIFS + "(status);");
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
            createIndexes(db);
        }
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

        ContentValues cv = new ContentValues();
        cv.put("uuid", uuid);
        cv.put("type", t.type);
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
        db.delete(TABLE_TRANSACTIONS, "id = ?", new String[]{String.valueOf(id)});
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

        StringBuilder sql = new StringBuilder("SELECT * FROM " + TABLE_TRANSACTIONS + " WHERE 1=1 ");
        List<String> args = new ArrayList<>();

        if (monthYear != null && !monthYear.isEmpty()) {
            sql.append("AND month_year = ? ");
            args.add(monthYear);
        }

        if ("EXPENSE".equalsIgnoreCase(typeFilter)) {
            sql.append("AND type = 'EXPENSE' ");
        } else if ("INCOME".equalsIgnoreCase(typeFilter)) {
            sql.append("AND type = 'INCOME' ");
        } else if ("GOOGLE_WALLET".equalsIgnoreCase(typeFilter)) {
            sql.append("AND source = 'GOOGLE_WALLET' ");
        }

        sql.append("ORDER BY date DESC, id DESC ");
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

        ContentValues cv = new ContentValues();
        cv.put("uuid", uuid);
        cv.put("title", ft.title);
        cv.put("type", ft.type);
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
