package com.controlgastos.argon;

import java.util.UUID;

/**
 * Registro de aporte o retiro/desasignación en una Meta de Ahorro (Fase 4 — v1.7.0).
 * No representa un gasto real ni altera los gastos globales del mes.
 */
public class GoalContributionItem {
    public static final String TYPE_CONTRIBUTE = "CONTRIBUTE";
    public static final String TYPE_WITHDRAW = "WITHDRAW";

    public long id;
    public String uuid;
    public long goalId;
    public String type; // CONTRIBUTE o WITHDRAW
    public long amountMinor;
    public String currencyCode;
    public int currencyScale;
    public String date; // yyyy-MM-dd HH:mm:ss
    public String note;
    public Long linkedTransferId;

    public GoalContributionItem() {
        this.uuid = UUID.randomUUID().toString();
        this.type = TYPE_CONTRIBUTE;
        this.currencyCode = "GTQ";
        this.currencyScale = 2;
        this.date = "";
        this.note = "";
    }

    public GoalContributionItem(long id, String uuid, long goalId, String type, long amountMinor,
                                String currencyCode, int currencyScale, String date,
                                String note, Long linkedTransferId) {
        this.id = id;
        this.uuid = (uuid == null || uuid.trim().isEmpty()) ? UUID.randomUUID().toString() : uuid.trim();
        this.goalId = goalId;
        this.type = TYPE_WITHDRAW.equalsIgnoreCase(type) ? TYPE_WITHDRAW : TYPE_CONTRIBUTE;
        this.amountMinor = Math.max(0L, amountMinor);
        this.currencyCode = (currencyCode == null || currencyCode.trim().isEmpty()) ? "GTQ" : currencyCode.trim().toUpperCase();
        this.currencyScale = currencyScale;
        this.date = date == null ? "" : date;
        this.note = note == null ? "" : note;
        this.linkedTransferId = linkedTransferId;
    }
}
