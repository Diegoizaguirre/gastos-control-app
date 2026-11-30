package com.controlgastos.argon;

public class Transaction {
    public static final String TYPE_EXPENSE = "EXPENSE";
    public static final String TYPE_INCOME = "INCOME";

    public long id;
    public String type; // EXPENSE or INCOME
    public double amount;
    public String category;
    public String description;
    public String date; // YYYY-MM-DD HH:MM:SS
    public String monthYear; // YYYY-MM
    public int isFixed; // 0 or 1
    public String source; // MANUAL, GOOGLE_WALLET, FIXED_RECURRING

    public Transaction() {}

    public Transaction(String type, double amount, String category, String description,
                       String date, String monthYear, int isFixed, String source) {
        this.type = type;
        this.amount = amount;
        this.category = category;
        this.description = description;
        this.date = date;
        this.monthYear = monthYear;
        this.isFixed = isFixed;
        this.source = source;
    }
}
