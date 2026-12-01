package com.controlgastos.argon;

public class RecurringOccurrence {
    public long id;
    public long recurringId;
    public String periodKey;        // YYYY-MM
    public String scheduledDate;    // YYYY-MM-DD (valid day in that month)
    public String effectiveDate;    // YYYY-MM-DD (date applied/advanced)
    public String createdAt;        // YYYY-MM-DD HH:MM:SS
    public String transactionUuid;
    public String status;           // APPLIED, ADVANCED, SKIPPED
}
