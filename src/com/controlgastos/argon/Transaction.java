package com.controlgastos.argon;

import java.util.UUID;

public class Transaction {
    public static final String TYPE_EXPENSE = "EXPENSE";
    public static final String TYPE_INCOME = "INCOME";

    public long id;
    public String uuid;               // Stable UUID for idempotent backup/merge
    public String type;               // EXPENSE or INCOME
    public long originalAmountMinor;  // Exact integer minor units in currencyCode
    public String currencyCode;       // Original currency code (e.g., GTQ, MXN, USD)
    public int currencyScale;         // Original currency decimal scale (e.g., 2 or 0)
    public long baseAmountMinor;      // Exact integer minor units in historical baseCurrencyCode
    public String baseCurrencyCode;   // Historical base currency active when recorded
    public int baseCurrencyScale;     // Historical base currency scale
    public String exchangeRateDecimal;// Exact decimal rate applied at registration
    public String category;           // Financial category (never 'Google Wallet')
    public String description;
    public String date;               // YYYY-MM-DD HH:MM:SS
    public String monthYear;          // YYYY-MM
    public int isFixed;               // 0 or 1
    public String source;             // MANUAL, GOOGLE_WALLET, FIXED_RECURRING, TRANSPORT_NOTIF, DELIVERY_NOTIF, SHOPPING_NOTIF, REMINDER, DAILY_CHECKIN
    public Long recurringOccurrenceId;// Optional FK to recurring_occurrences.id

    public Transaction() {
        this.uuid = UUID.randomUUID().toString();
        this.currencyCode = "GTQ";
        this.currencyScale = 2;
        this.baseCurrencyCode = "GTQ";
        this.baseCurrencyScale = 2;
        this.exchangeRateDecimal = "1";
    }

    public Transaction(String uuid, String type,
                       long originalAmountMinor, String currencyCode, int currencyScale,
                       long baseAmountMinor, String baseCurrencyCode, int baseCurrencyScale,
                       String exchangeRateDecimal,
                       String category, String description,
                       String date, String monthYear,
                       int isFixed, String source, Long recurringOccurrenceId) {
        this.uuid = (uuid != null && !uuid.trim().isEmpty()) ? uuid.trim() : UUID.randomUUID().toString();
        this.type = type;
        this.originalAmountMinor = originalAmountMinor;
        this.currencyCode = (currencyCode != null && !currencyCode.trim().isEmpty()) ? currencyCode.trim().toUpperCase() : "GTQ";
        this.currencyScale = MoneyUtils.clampScale(currencyScale);
        this.baseAmountMinor = baseAmountMinor;
        this.baseCurrencyCode = (baseCurrencyCode != null && !baseCurrencyCode.trim().isEmpty()) ? baseCurrencyCode.trim().toUpperCase() : this.currencyCode;
        this.baseCurrencyScale = MoneyUtils.clampScale(baseCurrencyScale);
        this.exchangeRateDecimal = (exchangeRateDecimal != null && !exchangeRateDecimal.trim().isEmpty()) ? exchangeRateDecimal.trim() : "1";
        this.category = category;
        this.description = description;
        this.date = date;
        this.monthYear = monthYear;
        this.isFixed = isFixed;
        this.source = source;
        this.recurringOccurrenceId = recurringOccurrenceId;
    }
}
