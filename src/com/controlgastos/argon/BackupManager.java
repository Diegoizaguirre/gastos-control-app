package com.controlgastos.argon;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Iterator;
import java.util.List;
import java.util.Map;

public class BackupManager {

    public static String createBackupJson(Context context) throws Exception {
        DatabaseHelper db = DatabaseHelper.getInstance(context);

        JSONObject root = new JSONObject();
        root.put("app", "Control de gastos");
        root.put("backup_version", 2);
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
            obj.put("exchange_rate", c.exchangeRate);
            obj.put("is_default", c.isDefault);
            curArray.put(obj);
        }
        root.put("currencies", curArray);

        // 3. Transactions
        JSONArray txArray = new JSONArray();
        List<Transaction> txList = db.getTransactions(null, null, 0);
        // Insert in chronological order (oldest first so IDs restore naturally)
        for (int i = txList.size() - 1; i >= 0; i--) {
            Transaction t = txList.get(i);
            JSONObject obj = new JSONObject();
            obj.put("type", t.type);
            obj.put("amount", t.amount);
            obj.put("category", t.category != null ? t.category : "General");
            obj.put("description", t.description != null ? t.description : "");
            obj.put("date", t.date);
            obj.put("month_year", t.monthYear);
            obj.put("is_fixed", t.isFixed);
            obj.put("source", t.source != null ? t.source : "MANUAL");
            obj.put("currency_code", t.currencyCode != null ? t.currencyCode : "MXN");
            obj.put("original_amount", t.originalAmount > 0 ? t.originalAmount : t.amount);
            obj.put("exchange_rate", t.exchangeRate > 0 ? t.exchangeRate : 1.0);
            txArray.put(obj);
        }
        root.put("transactions", txArray);

        // 4. Fixed Transactions
        JSONArray fixedArray = new JSONArray();
        List<FixedTransaction> fixedList = db.getAllFixed();
        for (int i = fixedList.size() - 1; i >= 0; i--) {
            FixedTransaction ft = fixedList.get(i);
            JSONObject obj = new JSONObject();
            obj.put("title", ft.title);
            obj.put("type", ft.type);
            obj.put("amount", ft.amount);
            obj.put("category", ft.category != null ? ft.category : "Fijo Mensual");
            obj.put("day_of_month", ft.dayOfMonth);
            obj.put("is_active", ft.isActive);
            obj.put("last_applied_month", ft.lastAppliedMonth != null ? ft.lastAppliedMonth : "");
            obj.put("currency_code", ft.currencyCode != null ? ft.currencyCode : "MXN");
            fixedArray.put(obj);
        }
        root.put("fixed_transactions", fixedArray);

        // 5. Reminders
        JSONArray remArray = new JSONArray();
        List<ReminderItem> remList = db.getAllReminders();
        for (ReminderItem r : remList) {
            JSONObject obj = new JSONObject();
            obj.put("title", r.title);
            obj.put("amount", r.amount);
            obj.put("due_date", r.dueDate);
            obj.put("due_time", r.dueTime);
            obj.put("is_paid", r.isPaid);
            obj.put("notify_enabled", r.notifyEnabled);
            obj.put("recurring_monthly", r.recurringMonthly);
            remArray.put(obj);
        }
        root.put("reminders", remArray);

        return root.toString(2);
    }

    public static String restoreFromBackupJson(Context context, String jsonContent, boolean replaceExisting) throws Exception {
        if (jsonContent == null || jsonContent.trim().isEmpty()) {
            throw new IllegalArgumentException("El contenido del respaldo está vacío.");
        }

        JSONObject root = new JSONObject(jsonContent.trim());
        DatabaseHelper db = DatabaseHelper.getInstance(context);

        if (replaceExisting) {
            // Cancel existing alarms before clearing
            List<ReminderItem> oldReminders = db.getAllReminders();
            for (ReminderItem old : oldReminders) {
                ReminderManager.cancelReminder(context, old.id);
            }
            db.clearAllData();
            if (root.has("currencies") && root.getJSONArray("currencies").length() > 0) {
                db.clearAllCurrencies();
            }
        }

        int txCount = 0;
        int fixedCount = 0;
        int remCount = 0;
        int settingsCount = 0;
        int curCount = 0;

        // 1. Restore Settings
        if (root.has("settings")) {
            JSONObject settingsObj = root.getJSONObject("settings");
            Iterator<String> keys = settingsObj.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                String v = settingsObj.optString(k, "");
                db.setSetting(k, v);
                settingsCount++;
            }
        }

        // 2. Restore Currencies
        if (root.has("currencies")) {
            JSONArray curArray = root.getJSONArray("currencies");
            for (int i = 0; i < curArray.length(); i++) {
                JSONObject obj = curArray.getJSONObject(i);
                CurrencyItem c = new CurrencyItem(
                        obj.optString("code", "MXN"),
                        obj.optString("symbol", "$"),
                        obj.optString("name", "Moneda"),
                        obj.optDouble("exchange_rate", 1.0),
                        obj.optInt("is_default", 0)
                );
                db.insertOrUpdateCurrency(c);
                curCount++;
            }
        }

        // 3. Restore Transactions
        if (root.has("transactions")) {
            JSONArray txArray = root.getJSONArray("transactions");
            for (int i = 0; i < txArray.length(); i++) {
                JSONObject obj = txArray.getJSONObject(i);
                double amt = obj.optDouble("amount", 0);
                Transaction t = new Transaction(
                        obj.optString("type", Transaction.TYPE_EXPENSE),
                        amt,
                        obj.optString("category", "General"),
                        obj.optString("description", ""),
                        obj.optString("date", DatabaseHelper.getCurrentDateTime()),
                        obj.optString("month_year", DatabaseHelper.getCurrentMonthYear()),
                        obj.optInt("is_fixed", 0),
                        obj.optString("source", "MANUAL"),
                        obj.optString("currency_code", db.getDefaultCurrency().code),
                        obj.optDouble("original_amount", amt),
                        obj.optDouble("exchange_rate", 1.0)
                );
                db.insertTransaction(t);
                txCount++;
            }
        }

        // 4. Restore Fixed Transactions
        if (root.has("fixed_transactions")) {
            JSONArray fixedArray = root.getJSONArray("fixed_transactions");
            for (int i = 0; i < fixedArray.length(); i++) {
                JSONObject obj = fixedArray.getJSONObject(i);
                FixedTransaction ft = new FixedTransaction();
                ft.title = obj.optString("title", "Fijo");
                ft.type = obj.optString("type", Transaction.TYPE_EXPENSE);
                ft.amount = obj.optDouble("amount", 0);
                ft.category = obj.optString("category", "Fijo Mensual");
                ft.dayOfMonth = obj.optInt("day_of_month", 1);
                ft.isActive = obj.optInt("is_active", 1);
                ft.lastAppliedMonth = obj.optString("last_applied_month", "");
                ft.currencyCode = obj.optString("currency_code", db.getDefaultCurrency().code);
                db.insertFixed(ft);
                fixedCount++;
            }
        }

        // 5. Restore Reminders
        if (root.has("reminders")) {
            JSONArray remArray = root.getJSONArray("reminders");
            for (int i = 0; i < remArray.length(); i++) {
                JSONObject obj = remArray.getJSONObject(i);
                ReminderItem r = new ReminderItem();
                r.title = obj.optString("title", "Recordatorio");
                r.amount = obj.optDouble("amount", 0);
                r.dueDate = obj.optString("due_date", "2026-12-01");
                r.dueTime = obj.optString("due_time", "09:00");
                r.isPaid = obj.optInt("is_paid", 0);
                r.notifyEnabled = obj.optInt("notify_enabled", 1);
                r.recurringMonthly = obj.optInt("recurring_monthly", 0);
                long id = db.insertReminder(r);
                r.id = id;
                if (r.isPaid == 0) {
                    ReminderManager.scheduleReminder(context, r);
                }
                remCount++;
            }
        }

        // Reschedule daily check-in with restored settings
        ReminderManager.scheduleDailyCheckin(context);

        return "Se restauraron: " + txCount + " movimientos, " +
                fixedCount + " fijos, " +
                remCount + " recordatorios, " +
                curCount + " monedas y " +
                settingsCount + " ajustes.";
    }
}
