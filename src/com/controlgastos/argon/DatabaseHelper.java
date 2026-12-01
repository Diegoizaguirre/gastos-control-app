package com.controlgastos.argon;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class DatabaseHelper extends SQLiteOpenHelper {

    private static final String DATABASE_NAME = "gastos_argon.db";
    private static final int DATABASE_VERSION = 2;

    // Table names
    public static final String TABLE_TRANSACTIONS = "transactions";
    public static final String TABLE_FIXED = "fixed_transactions";
    public static final String TABLE_REMINDERS = "reminders";
    public static final String TABLE_SETTINGS = "settings";
    public static final String TABLE_CURRENCIES = "currencies";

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
    public void onCreate(SQLiteDatabase db) {
        // Transactions table
        db.execSQL("CREATE TABLE " + TABLE_TRANSACTIONS + " (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "type TEXT NOT NULL, " +
                "amount REAL NOT NULL, " +
                "category TEXT, " +
                "description TEXT, " +
                "date TEXT NOT NULL, " +
                "month_year TEXT NOT NULL, " +
                "is_fixed INTEGER DEFAULT 0, " +
                "source TEXT NOT NULL, " +
                "currency_code TEXT DEFAULT 'MXN', " +
                "original_amount REAL DEFAULT 0, " +
                "exchange_rate REAL DEFAULT 1.0);");

        // Fixed recurring transactions table
        db.execSQL("CREATE TABLE " + TABLE_FIXED + " (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "title TEXT NOT NULL, " +
                "type TEXT NOT NULL, " +
                "amount REAL NOT NULL, " +
                "category TEXT, " +
                "day_of_month INTEGER DEFAULT 1, " +
                "is_active INTEGER DEFAULT 1, " +
                "last_applied_month TEXT, " +
                "currency_code TEXT DEFAULT 'MXN');");

        // Reminders table
        db.execSQL("CREATE TABLE " + TABLE_REMINDERS + " (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "title TEXT NOT NULL, " +
                "amount REAL DEFAULT 0, " +
                "due_date TEXT NOT NULL, " +
                "due_time TEXT NOT NULL, " +
                "is_paid INTEGER DEFAULT 0, " +
                "notify_enabled INTEGER DEFAULT 1, " +
                "recurring_monthly INTEGER DEFAULT 0);");

        // Settings table (key-value)
        db.execSQL("CREATE TABLE " + TABLE_SETTINGS + " (" +
                "key TEXT PRIMARY KEY, " +
                "value TEXT);");

        // Currencies table
        createCurrenciesTableAndSeed(db);

        // Prepopulate default settings
        db.execSQL("INSERT OR REPLACE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('monthly_expense_limit', '0');");
        db.execSQL("INSERT OR REPLACE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('currency_symbol', '$');");
        db.execSQL("INSERT OR REPLACE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('transport_notif_enabled', '1');");
        db.execSQL("INSERT OR REPLACE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('shopping_notif_enabled', '1');");
        db.execSQL("INSERT OR REPLACE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('daily_checkin_enabled', '0');");
        db.execSQL("INSERT OR REPLACE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('daily_checkin_hour', '21');");
        db.execSQL("INSERT OR REPLACE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('daily_checkin_minute', '0');");
    }

    private void createCurrenciesTableAndSeed(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_CURRENCIES + " (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "code TEXT NOT NULL UNIQUE, " +
                "symbol TEXT NOT NULL, " +
                "name TEXT NOT NULL, " +
                "exchange_rate REAL NOT NULL DEFAULT 1.0, " +
                "is_default INTEGER DEFAULT 0);");

        Cursor c = db.rawQuery("SELECT COUNT(*) FROM " + TABLE_CURRENCIES, null);
        int count = 0;
        if (c != null) {
            if (c.moveToFirst()) count = c.getInt(0);
            c.close();
        }
        if (count == 0) {
            db.execSQL("INSERT OR IGNORE INTO " + TABLE_CURRENCIES + " (code, symbol, name, exchange_rate, is_default) VALUES ('MXN', '$', 'Peso Mexicano', 1.0, 1);");
            db.execSQL("INSERT OR IGNORE INTO " + TABLE_CURRENCIES + " (code, symbol, name, exchange_rate, is_default) VALUES ('USD', 'US$', 'Dólar Estadounidense', 20.0, 0);");
            db.execSQL("INSERT OR IGNORE INTO " + TABLE_CURRENCIES + " (code, symbol, name, exchange_rate, is_default) VALUES ('EUR', '€', 'Euro', 21.5, 0);");
        }
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // Non-destructive migration from v1 to v2 so user data is preserved
        if (oldVersion < 2) {
            createCurrenciesTableAndSeed(db);
            try {
                db.execSQL("ALTER TABLE " + TABLE_TRANSACTIONS + " ADD COLUMN currency_code TEXT DEFAULT 'MXN';");
            } catch (Exception ignored) {}
            try {
                db.execSQL("ALTER TABLE " + TABLE_TRANSACTIONS + " ADD COLUMN original_amount REAL DEFAULT 0;");
            } catch (Exception ignored) {}
            try {
                db.execSQL("ALTER TABLE " + TABLE_TRANSACTIONS + " ADD COLUMN exchange_rate REAL DEFAULT 1.0;");
            } catch (Exception ignored) {}
            try {
                db.execSQL("UPDATE " + TABLE_TRANSACTIONS + " SET original_amount = amount, currency_code = 'MXN', exchange_rate = 1.0 WHERE original_amount IS NULL OR original_amount = 0;");
            } catch (Exception ignored) {}
            try {
                db.execSQL("ALTER TABLE " + TABLE_FIXED + " ADD COLUMN currency_code TEXT DEFAULT 'MXN';");
            } catch (Exception ignored) {}

            db.execSQL("INSERT OR IGNORE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('transport_notif_enabled', '1');");
            db.execSQL("INSERT OR IGNORE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('daily_checkin_enabled', '0');");
            db.execSQL("INSERT OR IGNORE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('daily_checkin_hour', '21');");
            db.execSQL("INSERT OR IGNORE INTO " + TABLE_SETTINGS + " (key, value) VALUES ('daily_checkin_minute', '0');");
        }
    }

    // -------------------- CURRENCIES --------------------

    public List<CurrencyItem> getAllCurrencies() {
        List<CurrencyItem> list = new ArrayList<>();
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT * FROM " + TABLE_CURRENCIES + " ORDER BY is_default DESC, code ASC", null);
        if (c != null && c.moveToFirst()) {
            do {
                CurrencyItem item = new CurrencyItem();
                item.id = c.getLong(c.getColumnIndexOrThrow("id"));
                item.code = c.getString(c.getColumnIndexOrThrow("code"));
                item.symbol = c.getString(c.getColumnIndexOrThrow("symbol"));
                item.name = c.getString(c.getColumnIndexOrThrow("name"));
                item.exchangeRate = c.getDouble(c.getColumnIndexOrThrow("exchange_rate"));
                item.isDefault = c.getInt(c.getColumnIndexOrThrow("is_default"));
                list.add(item);
            } while (c.moveToNext());
            c.close();
        }
        return list;
    }

    public CurrencyItem getDefaultCurrency() {
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT * FROM " + TABLE_CURRENCIES + " WHERE is_default = 1 LIMIT 1", null);
        if (c != null && c.moveToFirst()) {
            CurrencyItem item = readCurrencyFromCursor(c);
            c.close();
            return item;
        }
        if (c != null) c.close();

        List<CurrencyItem> all = getAllCurrencies();
        if (!all.isEmpty()) return all.get(0);
        return new CurrencyItem("MXN", "$", "Peso Mexicano", 1.0, 1);
    }

    public CurrencyItem getCurrencyByCode(String code) {
        if (code == null || code.trim().isEmpty()) return getDefaultCurrency();
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT * FROM " + TABLE_CURRENCIES + " WHERE UPPER(code) = UPPER(?) LIMIT 1", new String[]{code.trim()});
        if (c != null && c.moveToFirst()) {
            CurrencyItem item = readCurrencyFromCursor(c);
            c.close();
            return item;
        }
        if (c != null) c.close();
        return null;
    }

    private CurrencyItem readCurrencyFromCursor(Cursor c) {
        CurrencyItem item = new CurrencyItem();
        item.id = c.getLong(c.getColumnIndexOrThrow("id"));
        item.code = c.getString(c.getColumnIndexOrThrow("code"));
        item.symbol = c.getString(c.getColumnIndexOrThrow("symbol"));
        item.name = c.getString(c.getColumnIndexOrThrow("name"));
        item.exchangeRate = c.getDouble(c.getColumnIndexOrThrow("exchange_rate"));
        item.isDefault = c.getInt(c.getColumnIndexOrThrow("is_default"));
        return item;
    }

    public long insertOrUpdateCurrency(CurrencyItem item) {
        SQLiteDatabase db = this.getWritableDatabase();
        String codeUpper = item.code != null ? item.code.trim().toUpperCase(Locale.getDefault()) : "MXN";
        if (item.isDefault == 1) {
            ContentValues reset = new ContentValues();
            reset.put("is_default", 0);
            db.update(TABLE_CURRENCIES, reset, null, null);
            item.exchangeRate = 1.0;
        }

        ContentValues cv = new ContentValues();
        cv.put("code", codeUpper);
        cv.put("symbol", item.symbol != null && !item.symbol.trim().isEmpty() ? item.symbol.trim() : "$");
        cv.put("name", item.name != null && !item.name.trim().isEmpty() ? item.name.trim() : codeUpper);
        cv.put("exchange_rate", item.exchangeRate > 0 ? item.exchangeRate : 1.0);
        cv.put("is_default", item.isDefault);

        CurrencyItem existing = getCurrencyByCode(codeUpper);
        if (existing != null) {
            db.update(TABLE_CURRENCIES, cv, "id = ?", new String[]{String.valueOf(existing.id)});
            return existing.id;
        } else {
            return db.insert(TABLE_CURRENCIES, null, cv);
        }
    }

    public void setDefaultCurrency(String code) {
        if (code == null || code.trim().isEmpty()) return;
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues reset = new ContentValues();
        reset.put("is_default", 0);
        db.update(TABLE_CURRENCIES, reset, null, null);

        ContentValues set = new ContentValues();
        set.put("is_default", 1);
        set.put("exchange_rate", 1.0);
        db.update(TABLE_CURRENCIES, set, "UPPER(code) = UPPER(?)", new String[]{code.trim()});
    }

    public boolean deleteCurrency(long id) {
        List<CurrencyItem> all = getAllCurrencies();
        if (all.size() <= 1) return false;

        SQLiteDatabase db = this.getWritableDatabase();
        Cursor c = db.rawQuery("SELECT is_default FROM " + TABLE_CURRENCIES + " WHERE id = ?", new String[]{String.valueOf(id)});
        boolean wasDefault = false;
        if (c != null) {
            if (c.moveToFirst()) wasDefault = (c.getInt(0) == 1);
            c.close();
        }
        if (wasDefault) return false; // Protect default currency from deletion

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

    public String formatBaseMoney(double amount) {
        CurrencyItem def = getDefaultCurrency();
        return String.format(Locale.getDefault(), "%s%.2f", def.symbol, amount);
    }

    // -------------------- TRANSACTIONS --------------------

    public long insertTransaction(Transaction t) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("type", t.type);
        cv.put("amount", t.amount);
        cv.put("category", t.category != null && !t.category.trim().isEmpty() ? t.category.trim() : "General");
        cv.put("description", t.description);
        cv.put("date", t.date);
        cv.put("month_year", t.monthYear);
        cv.put("is_fixed", t.isFixed);
        cv.put("source", t.source);
        cv.put("currency_code", t.currencyCode != null && !t.currencyCode.trim().isEmpty() ? t.currencyCode.trim().toUpperCase() : getDefaultCurrency().code);
        cv.put("original_amount", t.originalAmount > 0 ? t.originalAmount : t.amount);
        cv.put("exchange_rate", t.exchangeRate > 0 ? t.exchangeRate : 1.0);
        return db.insert(TABLE_TRANSACTIONS, null, cv);
    }

    public void deleteTransaction(long id) {
        SQLiteDatabase db = this.getWritableDatabase();
        db.delete(TABLE_TRANSACTIONS, "id = ?", new String[]{String.valueOf(id)});
    }

    private Transaction readTransactionFromCursor(Cursor c) {
        Transaction t = new Transaction();
        t.id = c.getLong(c.getColumnIndexOrThrow("id"));
        t.type = c.getString(c.getColumnIndexOrThrow("type"));
        t.amount = c.getDouble(c.getColumnIndexOrThrow("amount"));
        t.category = c.getString(c.getColumnIndexOrThrow("category"));
        t.description = c.getString(c.getColumnIndexOrThrow("description"));
        t.date = c.getString(c.getColumnIndexOrThrow("date"));
        t.monthYear = c.getString(c.getColumnIndexOrThrow("month_year"));
        t.isFixed = c.getInt(c.getColumnIndexOrThrow("is_fixed"));
        t.source = c.getString(c.getColumnIndexOrThrow("source"));

        int idxCur = c.getColumnIndex("currency_code");
        int idxOrig = c.getColumnIndex("original_amount");
        int idxRate = c.getColumnIndex("exchange_rate");

        t.currencyCode = (idxCur >= 0 && c.getString(idxCur) != null && !c.getString(idxCur).isEmpty())
                ? c.getString(idxCur) : "MXN";
        t.originalAmount = (idxOrig >= 0 && c.getDouble(idxOrig) > 0)
                ? c.getDouble(idxOrig) : t.amount;
        t.exchangeRate = (idxRate >= 0 && c.getDouble(idxRate) > 0)
                ? c.getDouble(idxRate) : 1.0;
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

        sql.append("ORDER BY id DESC ");
        if (limit > 0) {
            sql.append("LIMIT ").append(limit);
        }

        Cursor c = db.rawQuery(sql.toString(), args.toArray(new String[0]));
        if (c != null && c.moveToFirst()) {
            do {
                list.add(readTransactionFromCursor(c));
            } while (c.moveToNext());
            c.close();
        }
        return list;
    }

    public List<CategorySummary> getCategorySummaries(String monthYear, String type) {
        List<CategorySummary> list = new ArrayList<>();
        SQLiteDatabase db = this.getReadableDatabase();

        StringBuilder sql = new StringBuilder(
                "SELECT TRIM(COALESCE(NULLIF(TRIM(category), ''), 'General')) AS cat_name, " +
                "COUNT(*) AS item_count, " +
                "SUM(amount) AS total_amount " +
                "FROM " + TABLE_TRANSACTIONS + " WHERE type = ? "
        );
        List<String> args = new ArrayList<>();
        args.add(type);

        if (monthYear != null && !monthYear.isEmpty()) {
            sql.append("AND month_year = ? ");
            args.add(monthYear);
        }

        sql.append("GROUP BY LOWER(TRIM(COALESCE(NULLIF(TRIM(category), ''), 'General'))) ");
        sql.append("ORDER BY total_amount DESC");

        Cursor c = db.rawQuery(sql.toString(), args.toArray(new String[0]));
        if (c != null && c.moveToFirst()) {
            do {
                CategorySummary cs = new CategorySummary();
                cs.category = c.getString(0);
                cs.type = type;
                cs.count = c.getInt(1);
                cs.totalAmount = c.getDouble(2);
                list.add(cs);
            } while (c.moveToNext());
            c.close();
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

        sql.append("ORDER BY id DESC");

        Cursor c = db.rawQuery(sql.toString(), args.toArray(new String[0]));
        if (c != null && c.moveToFirst()) {
            do {
                list.add(readTransactionFromCursor(c));
            } while (c.moveToNext());
            c.close();
        }
        return list;
    }

    public double getTotalBalance() {
        SQLiteDatabase db = this.getReadableDatabase();
        double totalIncome = 0;
        double totalExpense = 0;

        Cursor cInc = db.rawQuery("SELECT SUM(amount) FROM " + TABLE_TRANSACTIONS + " WHERE type='INCOME'", null);
        if (cInc != null && cInc.moveToFirst()) {
            totalIncome = cInc.getDouble(0);
            cInc.close();
        }

        Cursor cExp = db.rawQuery("SELECT SUM(amount) FROM " + TABLE_TRANSACTIONS + " WHERE type='EXPENSE'", null);
        if (cExp != null && cExp.moveToFirst()) {
            totalExpense = cExp.getDouble(0);
            cExp.close();
        }

        return totalIncome - totalExpense;
    }

    public double getMonthIncome(String monthYear) {
        SQLiteDatabase db = this.getReadableDatabase();
        double sum = 0;
        Cursor c = db.rawQuery("SELECT SUM(amount) FROM " + TABLE_TRANSACTIONS + " WHERE type='INCOME' AND month_year=?", new String[]{monthYear});
        if (c != null && c.moveToFirst()) {
            sum = c.getDouble(0);
            c.close();
        }
        return sum;
    }

    public double getMonthExpense(String monthYear) {
        SQLiteDatabase db = this.getReadableDatabase();
        double sum = 0;
        Cursor c = db.rawQuery("SELECT SUM(amount) FROM " + TABLE_TRANSACTIONS + " WHERE type='EXPENSE' AND month_year=?", new String[]{monthYear});
        if (c != null && c.moveToFirst()) {
            sum = c.getDouble(0);
            c.close();
        }
        return sum;
    }

    public int getTodayCountByType(String type) {
        SQLiteDatabase db = this.getReadableDatabase();
        String todayPrefix = getTodayDatePrefix() + "%";
        int count = 0;
        Cursor c = db.rawQuery(
                "SELECT COUNT(*) FROM " + TABLE_TRANSACTIONS + " WHERE type = ? AND date LIKE ?",
                new String[]{type, todayPrefix}
        );
        if (c != null && c.moveToFirst()) {
            count = c.getInt(0);
            c.close();
        }
        return count;
    }

    public double getTodayTotalByType(String type) {
        SQLiteDatabase db = this.getReadableDatabase();
        String todayPrefix = getTodayDatePrefix() + "%";
        double sum = 0;
        Cursor c = db.rawQuery(
                "SELECT SUM(amount) FROM " + TABLE_TRANSACTIONS + " WHERE type = ? AND date LIKE ?",
                new String[]{type, todayPrefix}
        );
        if (c != null && c.moveToFirst()) {
            sum = c.getDouble(0);
            c.close();
        }
        return sum;
    }

    // -------------------- FIXED RECURRING --------------------

    public long insertFixed(FixedTransaction ft) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("title", ft.title);
        cv.put("type", ft.type);
        cv.put("amount", ft.amount);
        cv.put("category", ft.category);
        cv.put("day_of_month", ft.dayOfMonth);
        cv.put("is_active", ft.isActive);
        cv.put("last_applied_month", ft.lastAppliedMonth != null ? ft.lastAppliedMonth : "");
        cv.put("currency_code", ft.currencyCode != null && !ft.currencyCode.trim().isEmpty() ? ft.currencyCode.trim().toUpperCase() : getDefaultCurrency().code);
        return db.insert(TABLE_FIXED, null, cv);
    }

    public List<FixedTransaction> getAllFixed() {
        List<FixedTransaction> list = new ArrayList<>();
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT * FROM " + TABLE_FIXED + " ORDER BY id DESC", null);
        if (c != null && c.moveToFirst()) {
            do {
                FixedTransaction ft = new FixedTransaction();
                ft.id = c.getLong(c.getColumnIndexOrThrow("id"));
                ft.title = c.getString(c.getColumnIndexOrThrow("title"));
                ft.type = c.getString(c.getColumnIndexOrThrow("type"));
                ft.amount = c.getDouble(c.getColumnIndexOrThrow("amount"));
                ft.category = c.getString(c.getColumnIndexOrThrow("category"));
                ft.dayOfMonth = c.getInt(c.getColumnIndexOrThrow("day_of_month"));
                ft.isActive = c.getInt(c.getColumnIndexOrThrow("is_active"));
                ft.lastAppliedMonth = c.getString(c.getColumnIndexOrThrow("last_applied_month"));
                int idxCur = c.getColumnIndex("currency_code");
                ft.currencyCode = (idxCur >= 0 && c.getString(idxCur) != null && !c.getString(idxCur).isEmpty())
                        ? c.getString(idxCur) : "MXN";
                list.add(ft);
            } while (c.moveToNext());
            c.close();
        }
        return list;
    }

    public void updateFixedLastApplied(long id, String monthYear) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("last_applied_month", monthYear);
        db.update(TABLE_FIXED, cv, "id = ?", new String[]{String.valueOf(id)});
    }

    public void deleteFixed(long id) {
        SQLiteDatabase db = this.getWritableDatabase();
        db.delete(TABLE_FIXED, "id = ?", new String[]{String.valueOf(id)});
    }

    // -------------------- REMINDERS --------------------

    public long insertReminder(ReminderItem r) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("title", r.title);
        cv.put("amount", r.amount);
        cv.put("due_date", r.dueDate);
        cv.put("due_time", r.dueTime);
        cv.put("is_paid", r.isPaid);
        cv.put("notify_enabled", r.notifyEnabled);
        cv.put("recurring_monthly", r.recurringMonthly);
        return db.insert(TABLE_REMINDERS, null, cv);
    }

    public List<ReminderItem> getAllReminders() {
        List<ReminderItem> list = new ArrayList<>();
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT * FROM " + TABLE_REMINDERS + " ORDER BY is_paid ASC, due_date ASC, due_time ASC", null);
        if (c != null && c.moveToFirst()) {
            do {
                ReminderItem r = new ReminderItem();
                r.id = c.getLong(c.getColumnIndexOrThrow("id"));
                r.title = c.getString(c.getColumnIndexOrThrow("title"));
                r.amount = c.getDouble(c.getColumnIndexOrThrow("amount"));
                r.dueDate = c.getString(c.getColumnIndexOrThrow("due_date"));
                r.dueTime = c.getString(c.getColumnIndexOrThrow("due_time"));
                r.isPaid = c.getInt(c.getColumnIndexOrThrow("is_paid"));
                r.notifyEnabled = c.getInt(c.getColumnIndexOrThrow("notify_enabled"));
                r.recurringMonthly = c.getInt(c.getColumnIndexOrThrow("recurring_monthly"));
                list.add(r);
            } while (c.moveToNext());
            c.close();
        }
        return list;
    }

    public ReminderItem getReminderById(long id) {
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT * FROM " + TABLE_REMINDERS + " WHERE id = ?", new String[]{String.valueOf(id)});
        if (c != null && c.moveToFirst()) {
            ReminderItem r = new ReminderItem();
            r.id = c.getLong(c.getColumnIndexOrThrow("id"));
            r.title = c.getString(c.getColumnIndexOrThrow("title"));
            r.amount = c.getDouble(c.getColumnIndexOrThrow("amount"));
            r.dueDate = c.getString(c.getColumnIndexOrThrow("due_date"));
            r.dueTime = c.getString(c.getColumnIndexOrThrow("due_time"));
            r.isPaid = c.getInt(c.getColumnIndexOrThrow("is_paid"));
            r.notifyEnabled = c.getInt(c.getColumnIndexOrThrow("notify_enabled"));
            r.recurringMonthly = c.getInt(c.getColumnIndexOrThrow("recurring_monthly"));
            c.close();
            return r;
        }
        if (c != null) c.close();
        return null;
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

    // -------------------- SETTINGS --------------------

    public void setSetting(String key, String value) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("key", key);
        cv.put("value", value);
        db.insertWithOnConflict(TABLE_SETTINGS, null, cv, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public String getSetting(String key, String defaultValue) {
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT value FROM " + TABLE_SETTINGS + " WHERE key = ?", new String[]{key});
        if (c != null && c.moveToFirst()) {
            String val = c.getString(0);
            c.close();
            return val;
        }
        if (c != null) c.close();
        return defaultValue;
    }

    public Map<String, String> getAllSettings() {
        Map<String, String> map = new HashMap<>();
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT key, value FROM " + TABLE_SETTINGS, null);
        if (c != null && c.moveToFirst()) {
            do {
                map.put(c.getString(0), c.getString(1));
            } while (c.moveToNext());
            c.close();
        }
        return map;
    }

    public void clearAllData() {
        SQLiteDatabase db = this.getWritableDatabase();
        db.delete(TABLE_TRANSACTIONS, null, null);
        db.delete(TABLE_FIXED, null, null);
        db.delete(TABLE_REMINDERS, null, null);
    }

    public void clearAllCurrencies() {
        SQLiteDatabase db = this.getWritableDatabase();
        db.delete(TABLE_CURRENCIES, null, null);
    }

    // -------------------- HELPER DATES --------------------

    public static String getCurrentDateTime() {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
        return sdf.format(new Date());
    }

    public static String getCurrentMonthYear() {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM", Locale.getDefault());
        return sdf.format(new Date());
    }

    public static String getTodayDatePrefix() {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
        return sdf.format(new Date());
    }
}
