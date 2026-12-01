package com.controlgastos.argon;

public class CurrencyItem {
    public long id;
    public String code;         // e.g., MXN, USD, EUR
    public String symbol;       // e.g., $, US$, €
    public String name;         // e.g., Peso Mexicano
    public double exchangeRate; // 1 unit of this currency = exchangeRate units of base currency
    public int isDefault;       // 1 if base/default currency, 0 otherwise

    public CurrencyItem() {
        this.exchangeRate = 1.0;
        this.isDefault = 0;
    }

    public CurrencyItem(String code, String symbol, String name, double exchangeRate, int isDefault) {
        this.code = code != null ? code.trim().toUpperCase() : "MXN";
        this.symbol = symbol != null && !symbol.trim().isEmpty() ? symbol.trim() : "$";
        this.name = name != null && !name.trim().isEmpty() ? name.trim() : this.code;
        this.exchangeRate = exchangeRate > 0 ? exchangeRate : 1.0;
        this.isDefault = isDefault;
    }

    @Override
    public String toString() {
        return code + " (" + symbol + ") - " + name;
    }
}
