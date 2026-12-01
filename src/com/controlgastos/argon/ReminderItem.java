package com.controlgastos.argon;

import java.util.UUID;

public class ReminderItem {
    public long id;
    public String uuid;
    public String title;
    public long amountMinor;
    public String currencyCode;
    public int currencyScale;
    public String dueDate; // YYYY-MM-DD
    public String dueTime; // HH:MM
    public int isPaid; // 0 or 1
    public int notifyEnabled; // 0 or 1
    public int recurringMonthly; // 0 or 1

    public ReminderItem() {
        this.uuid = UUID.randomUUID().toString();
        this.currencyCode = "GTQ";
        this.currencyScale = 2;
        this.notifyEnabled = 1;
    }

    public ReminderItem(String title, long amountMinor, String currencyCode, int currencyScale,
                        String dueDate, String dueTime, int recurringMonthly) {
        this.uuid = UUID.randomUUID().toString();
        this.title = title;
        this.amountMinor = amountMinor;
        this.currencyCode = (currencyCode != null && !currencyCode.trim().isEmpty()) ? currencyCode.trim().toUpperCase() : "GTQ";
        this.currencyScale = MoneyUtils.clampScale(currencyScale);
        this.dueDate = dueDate;
        this.dueTime = dueTime;
        this.isPaid = 0;
        this.notifyEnabled = 1;
        this.recurringMonthly = recurringMonthly;
    }
}
