package com.controlgastos.argon;

public class FixedTransaction {
    public long id;
    public String title;
    public String type; // EXPENSE or INCOME
    public double amount; // Amount in currencyCode
    public String category;
    public int dayOfMonth; // 1 - 31
    public int isActive; // 1 or 0
    public String lastAppliedMonth; // YYYY-MM
    public String currencyCode; // e.g., MXN, USD

    public FixedTransaction() {
        this.currencyCode = "MXN";
    }

    public FixedTransaction(String title, String type, double amount, String category, int dayOfMonth) {
        this(title, type, amount, category, dayOfMonth, "MXN");
    }

    public FixedTransaction(String title, String type, double amount, String category, int dayOfMonth, String currencyCode) {
        this.title = title;
        this.type = type;
        this.amount = amount;
        this.category = category;
        this.dayOfMonth = dayOfMonth;
        this.isActive = 1;
        this.lastAppliedMonth = "";
        this.currencyCode = (currencyCode != null && !currencyCode.trim().isEmpty()) ? currencyCode.trim().toUpperCase() : "MXN";
    }
}
