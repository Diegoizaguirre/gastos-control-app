package com.controlgastos.argon;

import java.util.UUID;

public class MerchantRuleItem {
    public long id;
    public String uuid;
    public String merchantPattern;   // Normalized lowercase pattern
    public String targetCategory;    // Financial category name
    public Long targetAccountId;     // Optional preferred account ID
    public String targetAccountName; // Display helper
    public String updatedAt;

    public MerchantRuleItem() {
        this.uuid = UUID.randomUUID().toString();
    }

    public MerchantRuleItem(String merchantPattern, String targetCategory, Long targetAccountId, String updatedAt) {
        this.uuid = UUID.randomUUID().toString();
        this.merchantPattern = normalizePattern(merchantPattern);
        this.targetCategory = targetCategory != null ? targetCategory.trim() : "Compras";
        this.targetAccountId = targetAccountId;
        this.updatedAt = updatedAt != null ? updatedAt : "";
    }

    public static String normalizePattern(String raw) {
        if (raw == null) return "";
        return raw.trim().toLowerCase().replaceAll("\\s+", " ");
    }
}
