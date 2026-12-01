package com.controlgastos.argon;

import java.util.UUID;

public class CategoryItem {
    public static final String TYPE_EXPENSE = "EXPENSE";
    public static final String TYPE_INCOME = "INCOME";
    public static final String TYPE_BOTH = "BOTH";

    public long id;
    public String uuid;
    public String name;
    public String type;         // EXPENSE, INCOME, BOTH
    public Long parentId;       // Optional parent category ID for subcategories
    public String parentName;   // Resolved display helper
    public String icon;
    public String colorHex;
    public int isArchived;      // 0 = active, 1 = archived

    public CategoryItem() {
        this.uuid = UUID.randomUUID().toString();
        this.type = TYPE_EXPENSE;
        this.icon = "•";
        this.colorHex = "#5E72E4";
        this.isArchived = 0;
    }

    public CategoryItem(String name, String type, Long parentId, String icon, String colorHex) {
        this.uuid = UUID.randomUUID().toString();
        this.name = name != null ? name.trim() : "General";
        this.type = type != null ? type.trim().toUpperCase() : TYPE_EXPENSE;
        this.parentId = parentId;
        this.icon = icon != null && !icon.isEmpty() ? icon : "•";
        this.colorHex = colorHex != null && !colorHex.isEmpty() ? colorHex : "#5E72E4";
        this.isArchived = 0;
    }

    public String getFullDisplayName() {
        if (parentName != null && !parentName.isEmpty()) {
            return parentName + " / " + name;
        }
        return name;
    }

    @Override
    public String toString() {
        return getFullDisplayName();
    }
}
