package com.controlgastos.argon;

public class ReminderItem {
    public long id;
    public String title;
    public double amount;
    public String dueDate; // YYYY-MM-DD
    public String dueTime; // HH:MM
    public int isPaid; // 0 or 1
    public int notifyEnabled; // 1 or 0
    public int recurringMonthly; // 1 or 0

    public ReminderItem() {}

    public ReminderItem(String title, double amount, String dueDate, String dueTime, int recurringMonthly) {
        this.title = title;
        this.amount = amount;
        this.dueDate = dueDate;
        this.dueTime = dueTime;
        this.isPaid = 0;
        this.notifyEnabled = 1;
        this.recurringMonthly = recurringMonthly;
    }
}
