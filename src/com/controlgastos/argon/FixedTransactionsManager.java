package com.controlgastos.argon;

import android.content.Context;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class FixedTransactionsManager {

    public static final class PendingDueOccurrence {
        public final FixedTransaction rule;
        public final String periodKey;
        public final String scheduledDate;

        public PendingDueOccurrence(FixedTransaction rule, String periodKey, String scheduledDate) {
            this.rule = rule;
            this.periodKey = periodKey;
            this.scheduledDate = scheduledDate;
        }
    }

    public static final class ProcessResult {
        public final int autoAppliedCount;
        public final List<PendingDueOccurrence> pendingMultiPeriodPreview;

        public ProcessResult(int autoAppliedCount, List<PendingDueOccurrence> pendingMultiPeriodPreview) {
            this.autoAppliedCount = autoAppliedCount;
            this.pendingMultiPeriodPreview = pendingMultiPeriodPreview;
        }
    }

    /**
     * Evaluates all active recurring rules against today's civil date.
     * - If a rule has exactly 1 due period (normal monthly flow), applies it atomically.
     * - If a rule has MULTIPLE overdue periods (e.g. user didn't open the app for several months),
     *   returns them in `pendingMultiPeriodPreview` so the user can review & confirm before applying!
     */
    public static ProcessResult evaluateAndProcessMonthlyFixed(Context context) {
        DatabaseHelper db = DatabaseHelper.getInstance(context);
        String todayIso = DatabaseHelper.getTodayDatePrefix();
        String nowDateTime = DatabaseHelper.getCurrentDateTime();
        String currentMonth = DatabaseHelper.getCurrentMonthYear();

        List<FixedTransaction> fixedList = db.getAllFixed();
        int appliedCount = 0;
        boolean anyExpenseApplied = false;
        List<PendingDueOccurrence> multiOverdue = new ArrayList<>();

        for (FixedTransaction ft : fixedList) {
            if (ft.isActive != FixedTransaction.STATE_ACTIVE) continue;

            Set<String> appliedPeriods = db.getAppliedPeriodsForRecurring(ft.id);
            List<String> duePeriods = RecurrenceCalendarUtils.computeDueMonthlyPeriods(
                    ft.startDate,
                    ft.lastAppliedMonth,
                    ft.dayOfMonth,
                    todayIso,
                    appliedPeriods
            );

            if (duePeriods.size() == 1) {
                String pKey = duePeriods.get(0);
                String schedDate = RecurrenceCalendarUtils.formatScheduledDate(pKey, ft.dayOfMonth);
                String effectiveTs = pKey.equals(currentMonth) ? nowDateTime : (schedDate + " 09:00:00");
                Transaction inserted = db.applyRecurringOccurrenceAtomic(
                        ft, pKey, schedDate, effectiveTs, pKey, "APPLIED", ft.title
                );
                if (inserted != null) {
                    appliedCount++;
                    if (Transaction.TYPE_EXPENSE.equals(ft.type)) {
                        anyExpenseApplied = true;
                    }
                }
            } else if (duePeriods.size() > 1) {
                for (String pKey : duePeriods) {
                    String schedDate = RecurrenceCalendarUtils.formatScheduledDate(pKey, ft.dayOfMonth);
                    multiOverdue.add(new PendingDueOccurrence(ft, pKey, schedDate));
                }
            }
        }

        if (anyExpenseApplied) {
            BudgetManager.checkBudgetAndNotify(context);
        }

        return new ProcessResult(appliedCount, multiOverdue);
    }

    public static int applyConfirmedOverdueList(Context context, List<PendingDueOccurrence> items) {
        if (items == null || items.isEmpty()) return 0;
        DatabaseHelper db = DatabaseHelper.getInstance(context);
        int count = 0;
        boolean anyExpense = false;
        for (PendingDueOccurrence item : items) {
            Transaction inserted = db.applyRecurringOccurrenceAtomic(
                    item.rule,
                    item.periodKey,
                    item.scheduledDate,
                    item.scheduledDate + " 09:00:00",
                    item.periodKey,
                    "APPLIED",
                    item.rule.title + " (Período " + item.periodKey + ")"
            );
            if (inserted != null) {
                count++;
                if (Transaction.TYPE_EXPENSE.equals(item.rule.type)) anyExpense = true;
            }
        }
        if (anyExpense) {
            BudgetManager.checkBudgetAndNotify(context);
        }
        return count;
    }

    public static String getTargetAdvanceMonth(DatabaseHelper db, FixedTransaction ft) {
        String currentMonth = DatabaseHelper.getCurrentMonthYear();
        Set<String> applied = db.getAppliedPeriodsForRecurring(ft.id);
        return RecurrenceCalendarUtils.computeNextTargetPeriod(currentMonth, ft.lastAppliedMonth, applied);
    }

    public static String getNextScheduledDateDisplay(DatabaseHelper db, FixedTransaction ft) {
        String nextPeriod = getTargetAdvanceMonth(db, ft);
        return RecurrenceCalendarUtils.formatScheduledDate(nextPeriod, ft.dayOfMonth);
    }

    /**
     * Records a recurring quota in advance for `targetPeriod`.
     * Inserts into `recurring_occurrences` with UNIQUE(recurring_id, period_key) so when the due date arrives,
     * it will NEVER be duplicated.
     */
    public static String applyFixedNowOrAdvance(Context context, FixedTransaction ft) {
        DatabaseHelper db = DatabaseHelper.getInstance(context);
        String currentMonth = DatabaseHelper.getCurrentMonthYear();
        String currentDateTime = DatabaseHelper.getCurrentDateTime();
        String targetPeriod = getTargetAdvanceMonth(db, ft);
        String scheduledDate = RecurrenceCalendarUtils.formatScheduledDate(targetPeriod, ft.dayOfMonth);

        boolean isFutureMonthAdvance = targetPeriod.compareTo(currentMonth) > 0;
        String desc = isFutureMonthAdvance
                ? ft.title + " (Adelanto " + targetPeriod + ")"
                : ft.title + " (Adelantado)";

        Transaction inserted = db.applyRecurringOccurrenceAtomic(
                ft,
                targetPeriod,
                scheduledDate,
                currentDateTime,
                currentMonth,
                "ADVANCED",
                desc
        );

        if (inserted != null && Transaction.TYPE_EXPENSE.equals(ft.type)) {
            BudgetManager.checkBudgetAndNotify(context);
        }

        return targetPeriod;
    }
}
