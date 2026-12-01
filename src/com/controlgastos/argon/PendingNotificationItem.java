package com.controlgastos.argon;

public class PendingNotificationItem {
    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_AUTO_SAVED = "AUTO_SAVED";
    public static final String STATUS_ACCEPTED = "ACCEPTED";
    public static final String STATUS_DISMISSED = "DISMISSED";
    public static final String STATUS_UNDONE = "UNDONE";

    public long id;
    public String eventFingerprint;
    public String sourceType;          // GOOGLE_WALLET, TRANSPORT_NOTIF, DELIVERY_NOTIF, SHOPPING_NOTIF
    public String appName;
    public String merchantHint;        // Sanitized short merchant/concept, never full private text
    public String suggestedCategory;   // Financial category
    public Long suggestedAccountId;    // Optional account suggested by merchant_rules
    public long detectedAmountMinor;
    public String detectedCurrencyCode;
    public int detectedCurrencyScale;
    public String ambiguityReason;
    public String status;
    public String createdAt;
    public String linkedTransactionUuid;
}
