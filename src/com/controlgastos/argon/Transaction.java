package com.controlgastos.argon;

public class Transaction {
    public static final String TYPE_EXPENSE = "EXPENSE";
    public static final String TYPE_INCOME = "INCOME";

    public long id;
    public String type; // EXPENSE or INCOME
    public double amount; // Amount converted to base currency
    public String category;
    public String description;
    public String date; // YYYY-MM-DD HH:MM:SS
    public String monthYear; // YYYY-MM
    public int isFixed; // 0 or 1
    public String source; // MANUAL, GOOGLE_WALLET, FIXED_RECURRING, TRANSPORT_NOTIF, DAILY_CHECKIN
    public String currencyCode; // e.g., MXN, USD, EUR
    public double originalAmount; // Original amount in currencyCode
    public double exchangeRate; // Conversion rate used to base currency

    public Transaction() {
        this.currencyCode = "MXN";
        this.exchangeRate = 1.0;
    }

    public Transaction(String type, double amount, String category, String description,
                       String date, String monthYear, int isFixed, String source) {
        this(type, amount, category, description, date, monthYear, isFixed, source, "MXN", amount, 1.0);
    }

    public Transaction(String type, double amount, String category, String description,
                       String date, String monthYear, int isFixed, String source,
                       String currencyCode, double originalAmount, double exchangeRate) {
        this.type = type;
        this.amount = amount;
        this.category = category;
        this.description = description;
        this.date = date;
        this.monthYear = monthYear;
        this.isFixed = isFixed;
        this.source = source;
        this.currencyCode = (currencyCode != null && !currencyCode.trim().isEmpty()) ? currencyCode.trim().toUpperCase() : "MXN";
        this.originalAmount = originalAmount > 0 ? originalAmount : amount;
        this.exchangeRate = exchangeRate > 0 ? exchangeRate : 1.0;
    }
}
