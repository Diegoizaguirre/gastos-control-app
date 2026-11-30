package com.controlgastos.argon;

public class FixedTransaction {
    public long id;
    public String title;
    public String type; // EXPENSE or INCOME
    public double amount;
    public String category;
    public int dayOfMonth; // 1 - 31
    public int isActive; // 1 or 0
    public String lastAppliedMonth; // YYYY-MM

    public FixedTransaction() {}

    public FixedTransaction(String title, String type, double amount, String category, int dayOfMonth) {
        this.title = title;
        this.type = type;
        this.amount = amount;
        this.category = category;
        this.dayOfMonth = dayOfMonth;
        this.isActive = 1;
        this.lastAppliedMonth = "";
    }
}
