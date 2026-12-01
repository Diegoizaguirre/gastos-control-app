package com.controlgastos.argon;

import java.util.UUID;

public class AccountItem {
    public static final String TYPE_CASH = "CASH";
    public static final String TYPE_BANK = "BANK";
    public static final String TYPE_SAVINGS = "SAVINGS";
    public static final String TYPE_CREDIT_CARD = "CREDIT_CARD";
    public static final String TYPE_OTHER = "OTHER";

    public long id;
    public String uuid;
    public String name;
    public String type;               // CASH, BANK, SAVINGS, CREDIT_CARD, OTHER
    public String currencyCode;
    public int currencyScale;
    public long initialBalanceMinor;  // For asset accounts: initial balance; for CREDIT_CARD: initial debt (>= 0)
    public long creditLimitMinor;     // For CREDIT_CARD: credit line limit (>= 0)
    public int cutOffDay;             // 1..31 (0 if N/A)
    public int paymentDueDay;         // 1..31 (0 if N/A)
    public String icon;
    public String colorHex;
    public int isArchived;            // 0 = active, 1 = archived
    public String createdAt;

    public AccountItem() {
        this.uuid = UUID.randomUUID().toString();
        this.type = TYPE_BANK;
        this.currencyCode = "GTQ";
        this.currencyScale = 2;
        this.icon = "🏦";
        this.colorHex = "#5E72E4";
        this.isArchived = 0;
    }

    public AccountItem(String name, String type, String currencyCode, int currencyScale,
                       long initialBalanceMinor, long creditLimitMinor, int cutOffDay, int paymentDueDay,
                       String icon, String colorHex) {
        this.uuid = UUID.randomUUID().toString();
        this.name = name != null ? name.trim() : "Cuenta";
        this.type = type != null ? type.trim().toUpperCase() : TYPE_BANK;
        this.currencyCode = currencyCode != null ? currencyCode.trim().toUpperCase() : "GTQ";
        this.currencyScale = MoneyUtils.clampScale(currencyScale);
        this.initialBalanceMinor = initialBalanceMinor;
        this.creditLimitMinor = Math.max(0L, creditLimitMinor);
        this.cutOffDay = cutOffDay;
        this.paymentDueDay = paymentDueDay;
        this.icon = (icon != null && !icon.isEmpty()) ? icon : defaultIconForType(this.type);
        this.colorHex = (colorHex != null && !colorHex.isEmpty()) ? colorHex : defaultColorForType(this.type);
        this.isArchived = 0;
    }

    public boolean isCreditCard() {
        return TYPE_CREDIT_CARD.equalsIgnoreCase(type);
    }

    public static String defaultIconForType(String type) {
        if (TYPE_CASH.equalsIgnoreCase(type)) return "💵";
        if (TYPE_SAVINGS.equalsIgnoreCase(type)) return "🐷";
        if (TYPE_CREDIT_CARD.equalsIgnoreCase(type)) return "💳";
        if (TYPE_OTHER.equalsIgnoreCase(type)) return "💼";
        return "🏦";
    }

    public static String defaultColorForType(String type) {
        if (TYPE_CASH.equalsIgnoreCase(type)) return "#2DCE89";
        if (TYPE_SAVINGS.equalsIgnoreCase(type)) return "#11CDEF";
        if (TYPE_CREDIT_CARD.equalsIgnoreCase(type)) return "#FB6340";
        if (TYPE_OTHER.equalsIgnoreCase(type)) return "#8898AA";
        return "#5E72E4";
    }

    public static String typeLabelEs(String type) {
        if (TYPE_CASH.equalsIgnoreCase(type)) return "Efectivo";
        if (TYPE_BANK.equalsIgnoreCase(type)) return "Bancaria";
        if (TYPE_SAVINGS.equalsIgnoreCase(type)) return "Ahorro";
        if (TYPE_CREDIT_CARD.equalsIgnoreCase(type)) return "Tarjeta de Crédito";
        return "Otra";
    }

    @Override
    public String toString() {
        return icon + " " + name + " (" + currencyCode + ")";
    }
}
