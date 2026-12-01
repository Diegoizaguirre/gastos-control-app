package com.controlgastos.argon;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Pure accounting rules for Asset accounts vs Credit Card liabilities,
 * own-account transfers, available credit, and Net Worth (Patrimonio Neto).
 */
public final class AccountLedgerUtils {

    private AccountLedgerUtils() {}

    /**
     * Computes exact balance for an ASSET account (CASH, BANK, SAVINGS, OTHER) in its own minor units:
     *   balance = initial + incomes + transfersIn - expenses - transfersOut
     */
    public static long computeAssetBalanceMinor(
            long initialBalanceMinor,
            long incomesMinor,
            long transfersInMinor,
            long expensesMinor,
            long transfersOutMinor) {

        long totalIn = MoneyUtils.safeAdd(initialBalanceMinor, MoneyUtils.safeAdd(incomesMinor, transfersInMinor));
        long totalOut = MoneyUtils.safeAdd(expensesMinor, transfersOutMinor);
        return MoneyUtils.safeSubtract(totalIn, totalOut);
    }

    /**
     * Computes exact pending debt (liability >= 0, or < 0 if card has positive credit in favor)
     * for a CREDIT_CARD account in its own minor units:
     *   debt = initialDebt + cardPurchases(expenses) + cardCashAdvances(transfersOut)
     *          - cardPayments(transfersIn) - cardRefunds(incomes)
     *
     * Notice:
     * - Buying with card increases debt (+expense) -> reduces net worth ONCE.
     * - Paying the card from a bank account reduces bank (-transferOut) AND reduces card debt (-transferIn)
     *   -> net worth change = (-X) - (-X) = 0! Never double-counts expense!
     */
    public static long computeCreditCardDebtMinor(
            long initialDebtMinor,
            long cardExpensesMinor,
            long cardTransfersOutMinor,
            long cardPaymentsTransferInMinor,
            long cardRefundsIncomeMinor) {

        long charges = MoneyUtils.safeAdd(initialDebtMinor, MoneyUtils.safeAdd(cardExpensesMinor, cardTransfersOutMinor));
        long credits = MoneyUtils.safeAdd(cardPaymentsTransferInMinor, cardRefundsIncomeMinor);
        return MoneyUtils.safeSubtract(charges, credits);
    }

    /**
     * Available credit on a credit card (never confused with liquid cash!):
     *   available = max(0, creditLimit - max(0, currentDebt))
     */
    public static long computeAvailableCreditMinor(long creditLimitMinor, long currentDebtMinor) {
        if (creditLimitMinor <= 0) return 0L;
        long effectiveUsed = Math.max(0L, currentDebtMinor);
        if (effectiveUsed >= creditLimitMinor) return 0L;
        return MoneyUtils.safeSubtract(creditLimitMinor, effectiveUsed);
    }

    /**
     * Credit utilization percentage (0.0 .. 100.0+), or 0 if no limit is configured.
     */
    public static BigDecimal computeCreditUtilizationPercent(long creditLimitMinor, long currentDebtMinor) {
        if (creditLimitMinor <= 0 || currentDebtMinor <= 0) return BigDecimal.ZERO;
        return BigDecimal.valueOf(currentDebtMinor)
                .multiply(new BigDecimal("100"))
                .divide(BigDecimal.valueOf(creditLimitMinor), 1, RoundingMode.HALF_UP);
    }

    /**
     * Net Worth (Patrimonio Neto) in base currency minor units:
     *   netWorth = totalAssetsBaseMinor - totalCreditCardDebtBaseMinor
     * Note: If a credit card has a balance in favor (debt < 0), subtracting negative debt adds that credit!
     */
    public static long computeNetWorthMinor(long totalAssetsBaseMinor, long totalCreditCardDebtBaseMinor) {
        return MoneyUtils.safeSubtract(totalAssetsBaseMinor, totalCreditCardDebtBaseMinor);
    }

    /**
     * Computes days until the next occurrence of a monthly day (1..31) starting from todayIsoDate ("YYYY-MM-DD").
     * Used for credit card cut-off and payment due alerts.
     */
    public static String computeNextCardCycleDate(String todayIsoDate, int targetDayOfMonth) {
        if (targetDayOfMonth < 1 || targetDayOfMonth > 31) return "";
        int[] ymd = RecurrenceCalendarUtils.parseYearMonthDay(todayIsoDate);
        String currentMonth = String.format(java.util.Locale.US, "%04d-%02d", ymd[0], ymd[1]);
        String thisMonthDate = RecurrenceCalendarUtils.formatScheduledDate(currentMonth, targetDayOfMonth);
        if (thisMonthDate.compareTo(todayIsoDate.substring(0, 10)) >= 0) {
            return thisMonthDate;
        }
        String nextMonth = RecurrenceCalendarUtils.addMonths(currentMonth, 1);
        return RecurrenceCalendarUtils.formatScheduledDate(nextMonth, targetDayOfMonth);
    }

    /**
     * Exact calendar days from `fromIsoDate` ("YYYY-MM-DD") to `toIsoDate` ("YYYY-MM-DD").
     */
    public static int computeDaysBetweenIsoDates(String fromIsoDate, String toIsoDate) {
        int[] f = RecurrenceCalendarUtils.parseYearMonthDay(fromIsoDate);
        int[] t = RecurrenceCalendarUtils.parseYearMonthDay(toIsoDate);
        java.util.Calendar calFrom = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"));
        calFrom.clear();
        calFrom.set(f[0], f[1] - 1, f[2], 0, 0, 0);

        java.util.Calendar calTo = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"));
        calTo.clear();
        calTo.set(t[0], t[1] - 1, t[2], 0, 0, 0);

        long diffMs = calTo.getTimeInMillis() - calFrom.getTimeInMillis();
        return (int) (diffMs / 86400000L);
    }
}
