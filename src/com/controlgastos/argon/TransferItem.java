package com.controlgastos.argon;

import java.util.UUID;

public class TransferItem {
    public long id;
    public String uuid;
    public long fromAccountId;
    public long toAccountId;
    public long fromAmountMinor;
    public String fromCurrencyCode;
    public int fromCurrencyScale;
    public long toAmountMinor;
    public String toCurrencyCode;
    public int toCurrencyScale;
    public String exchangeRateDecimal;
    public long feeAmountMinor;       // Optional explicit commission in fromCurrencyCode
    public long feeBaseAmountMinor;   // Optional commission in historical base currency
    public String date;               // YYYY-MM-DD HH:MM:SS
    public String monthYear;          // YYYY-MM
    public String description;
    public int isCardPayment;         // 1 if paying a CREDIT_CARD liability, 0 normal transfer

    public TransferItem() {
        this.uuid = UUID.randomUUID().toString();
        this.exchangeRateDecimal = "1";
    }
}
