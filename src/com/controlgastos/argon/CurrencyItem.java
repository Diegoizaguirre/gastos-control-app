package com.controlgastos.argon;

import java.math.BigDecimal;
import java.util.Locale;

public class CurrencyItem {
    public long id;
    public String code;         // e.g., GTQ, MXN, USD, EUR, BRL, CLP
    public String symbol;       // e.g., Q, $, US$, €, R$, CLP$
    public String name;         // e.g., Quetzal Guatemalteco
    public int scale;           // Decimal places (e.g., 2 for GTQ/MXN/USD, 0 for CLP)
    public String rateDecimal;  // Exact decimal string: 1 unit of this currency = rateDecimal units of base currency
    public String updatedAt;    // Vigencia / fecha de edición manual (YYYY-MM-DD HH:MM:SS)
    public int isDefault;       // 1 if base/default currency, 0 otherwise

    public CurrencyItem() {
        this.scale = 2;
        this.rateDecimal = "1";
        this.updatedAt = "";
        this.isDefault = 0;
    }

    public CurrencyItem(String code, String symbol, String name, int scale, String rateDecimal, String updatedAt, int isDefault) {
        this.code = code != null ? code.trim().toUpperCase(Locale.US) : "GTQ";
        this.symbol = symbol != null && !symbol.trim().isEmpty() ? symbol.trim() : "Q";
        this.name = name != null && !name.trim().isEmpty() ? name.trim() : this.code;
        this.scale = MoneyUtils.clampScale(scale);
        this.isDefault = isDefault;
        if (isDefault == 1) {
            this.rateDecimal = "1";
        } else {
            try {
                BigDecimal parsed = MoneyUtils.parsePositiveRate(rateDecimal);
                this.rateDecimal = MoneyUtils.normalizeRateString(parsed);
            } catch (Exception e) {
                this.rateDecimal = "1";
            }
        }
        this.updatedAt = updatedAt != null ? updatedAt : "";
    }

    public BigDecimal getRateBigDecimal() {
        if (isDefault == 1) return BigDecimal.ONE;
        try {
            return MoneyUtils.parsePositiveRate(rateDecimal);
        } catch (Exception e) {
            return BigDecimal.ONE;
        }
    }

    @Override
    public String toString() {
        return code + " (" + symbol + ") - " + name;
    }
}
