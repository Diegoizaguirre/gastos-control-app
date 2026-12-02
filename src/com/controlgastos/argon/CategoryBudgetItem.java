package com.controlgastos.argon;

/**
 * Modelo de presupuesto mensual por categoría (Fase 3 — v1.6.0).
 * Almacena el límite en unidades monetarias menores (long) y el estado
 * de alertas 80% y 100% por mes para evitar notificaciones duplicadas.
 */
public class CategoryBudgetItem {
    public long id;
    public String uuid;
    public String categoryName;
    public Long categoryId;
    public long limitMinor;
    public String currencyCode;
    public int currencyScale;
    public boolean alert80Enabled;
    public boolean alert100Enabled;
    public String lastAlert80Month;
    public String lastAlert100Month;
    public int isActive;

    public CategoryBudgetItem() {
        this.currencyCode = "GTQ";
        this.currencyScale = 2;
        this.alert80Enabled = true;
        this.alert100Enabled = true;
        this.lastAlert80Month = "";
        this.lastAlert100Month = "";
        this.isActive = 1;
    }

    public CategoryBudgetItem(long id, String uuid, String categoryName, Long categoryId,
                              long limitMinor, String currencyCode, int currencyScale,
                              boolean alert80Enabled, boolean alert100Enabled,
                              String lastAlert80Month, String lastAlert100Month, int isActive) {
        this.id = id;
        this.uuid = uuid;
        this.categoryName = categoryName == null ? "" : categoryName.trim();
        this.categoryId = categoryId;
        this.limitMinor = limitMinor;
        this.currencyCode = (currencyCode == null || currencyCode.trim().isEmpty()) ? "GTQ" : currencyCode.trim().toUpperCase();
        this.currencyScale = currencyScale;
        this.alert80Enabled = alert80Enabled;
        this.alert100Enabled = alert100Enabled;
        this.lastAlert80Month = lastAlert80Month == null ? "" : lastAlert80Month;
        this.lastAlert100Month = lastAlert100Month == null ? "" : lastAlert100Month;
        this.isActive = isActive;
    }

    public boolean isAlert80AlreadySentFor(String monthYear) {
        return monthYear != null && !monthYear.isEmpty() && monthYear.equals(lastAlert80Month);
    }

    public boolean isAlert100AlreadySentFor(String monthYear) {
        return monthYear != null && !monthYear.isEmpty() && monthYear.equals(lastAlert100Month);
    }
}
