package com.controlgastos.argon;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

/**
 * Modelo de Meta de Ahorro (Fase 4 — v1.7.0).
 * Un aporte a una meta es asignación virtual o transferencia propia, nunca un gasto global.
 */
public class SavingsGoalItem {
    public long id;
    public String uuid;
    public String name;
    public long targetAmountMinor;
    public long savedAmountMinor;
    public String currencyCode;
    public int currencyScale;
    public String targetDate;      // ISO yyyy-MM-dd (opcional, "" si sin fecha)
    public Long linkedAccountId;   // Cuenta de ahorro/banco asociada opcional
    public int isArchived;         // 0 = activa, 1 = archivada
    public String createdAt;

    public SavingsGoalItem() {
        this.uuid = UUID.randomUUID().toString();
        this.currencyCode = "GTQ";
        this.currencyScale = 2;
        this.targetDate = "";
        this.isArchived = 0;
        this.createdAt = "";
    }

    public SavingsGoalItem(long id, String uuid, String name, long targetAmountMinor,
                           long savedAmountMinor, String currencyCode, int currencyScale,
                           String targetDate, Long linkedAccountId, int isArchived, String createdAt) {
        this.id = id;
        this.uuid = (uuid == null || uuid.trim().isEmpty()) ? UUID.randomUUID().toString() : uuid.trim();
        this.name = name == null ? "" : name.trim();
        this.targetAmountMinor = Math.max(0L, targetAmountMinor);
        this.savedAmountMinor = Math.max(0L, savedAmountMinor);
        this.currencyCode = (currencyCode == null || currencyCode.trim().isEmpty()) ? "GTQ" : currencyCode.trim().toUpperCase();
        this.currencyScale = currencyScale;
        this.targetDate = targetDate == null ? "" : targetDate.trim();
        this.linkedAccountId = linkedAccountId;
        this.isArchived = isArchived;
        this.createdAt = createdAt == null ? "" : createdAt;
    }

    public long getRemainingMinor() {
        return Math.max(0L, targetAmountMinor - savedAmountMinor);
    }

    public boolean isCompleted() {
        return targetAmountMinor > 0 && savedAmountMinor >= targetAmountMinor;
    }

    public BigDecimal getProgressPercent() {
        if (targetAmountMinor <= 0) return BigDecimal.ZERO;
        return BigDecimal.valueOf(savedAmountMinor)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(targetAmountMinor), 1, RoundingMode.HALF_UP);
    }
}
