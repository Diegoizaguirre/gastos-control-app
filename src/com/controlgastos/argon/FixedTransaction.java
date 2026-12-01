package com.controlgastos.argon;

import java.util.UUID;

public class FixedTransaction {
    public static final int STATE_ACTIVE = 1;
    public static final int STATE_PAUSED = 0;
    public static final int STATE_CANCELLED = -1;

    public long id;
    public String uuid;
    public String title;
    public String type; // EXPENSE or INCOME
    public Long accountId;
    public Long categoryId;
    public long amountMinor; // Exact minor units in currencyCode
    public String currencyCode;
    public int currencyScale;
    public String category;
    public int dayOfMonth; // 1 - 31
    public int isActive; // 1 = Active, 0 = Paused, -1 = Cancelled
    public String startDate; // YYYY-MM-DD (never generate periods prior to startDate)
    public String frequency; // MONTHLY (base)
    public String lastAppliedMonth; // YYYY-MM

    public FixedTransaction() {
        this.uuid = UUID.randomUUID().toString();
        this.currencyCode = "GTQ";
        this.currencyScale = 2;
        this.isActive = STATE_ACTIVE;
        this.frequency = "MONTHLY";
        this.lastAppliedMonth = "";
    }

    public FixedTransaction(String title, String type, long amountMinor, String currencyCode, int currencyScale,
                            String category, int dayOfMonth, String startDate) {
        this.uuid = UUID.randomUUID().toString();
        this.title = title;
        this.type = type;
        this.amountMinor = amountMinor;
        this.currencyCode = (currencyCode != null && !currencyCode.trim().isEmpty()) ? currencyCode.trim().toUpperCase() : "GTQ";
        this.currencyScale = MoneyUtils.clampScale(currencyScale);
        this.category = category != null && !category.trim().isEmpty() ? category.trim() : "Fijo Mensual";
        this.dayOfMonth = RecurrenceCalendarUtils.clampDesiredDay(dayOfMonth);
        this.isActive = STATE_ACTIVE;
        this.startDate = startDate != null ? startDate : "";
        this.frequency = "MONTHLY";
        this.lastAppliedMonth = "";
    }
}
