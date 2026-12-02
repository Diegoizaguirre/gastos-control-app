package com.controlgastos.argon.domain;

import com.controlgastos.argon.BudgetAnalyticsUtils;
import com.controlgastos.argon.CurrencyItem;
import com.controlgastos.argon.MoneyUtils;
import com.controlgastos.argon.PendingNotificationItem;
import com.controlgastos.argon.Transaction;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Immutable UI state snapshot for the Home / Dashboard screen (Phase 6 — P1).
 * Constructed off the main thread by DashboardController and rendered without
 * triggering synchronous SQLite I/O on the UI thread.
 */
public final class DashboardSnapshot {

    public final String monthKey;
    public final CurrencyItem defaultCurrency;
    public final long netWorthBaseMinor;
    public final long liquidAssetsBaseMinor;
    public final long creditCardDebtBaseMinor;
    public final Map<String, Long> otherBaseBalancesMinor;
    public final Map<String, Integer> currencyScales;
    public final Map<String, String> currencySymbols;
    public final long monthIncomeMinor;
    public final long monthExpenseMinor;
    public final long netSavingsMinor;
    public final BigDecimal savingsRatePercent;
    public final long monthlyLimitMinor;
    public final int remainingDaysInMonth;
    public final BudgetAnalyticsUtils.BudgetStatus generalBudgetStatus;
    public final String upcomingPaymentsText;
    public final List<PendingNotificationItem> reviewTrayItems;
    public final List<Transaction> recentTransactions;

    public DashboardSnapshot(
            String monthKey,
            CurrencyItem defaultCurrency,
            long netWorthBaseMinor,
            long liquidAssetsBaseMinor,
            long creditCardDebtBaseMinor,
            Map<String, Long> otherBaseBalancesMinor,
            Map<String, Integer> currencyScales,
            Map<String, String> currencySymbols,
            long monthIncomeMinor,
            long monthExpenseMinor,
            long monthlyLimitMinor,
            int remainingDaysInMonth,
            BudgetAnalyticsUtils.BudgetStatus generalBudgetStatus,
            String upcomingPaymentsText,
            List<PendingNotificationItem> reviewTrayItems,
            List<Transaction> recentTransactions) {
        this.monthKey = monthKey != null ? monthKey : "";
        this.defaultCurrency = defaultCurrency;
        this.netWorthBaseMinor = netWorthBaseMinor;
        this.liquidAssetsBaseMinor = liquidAssetsBaseMinor;
        this.creditCardDebtBaseMinor = creditCardDebtBaseMinor;
        this.otherBaseBalancesMinor = otherBaseBalancesMinor != null
                ? Collections.unmodifiableMap(new LinkedHashMap<String, Long>(otherBaseBalancesMinor))
                : Collections.<String, Long>emptyMap();
        this.currencyScales = currencyScales != null
                ? Collections.unmodifiableMap(new LinkedHashMap<String, Integer>(currencyScales))
                : Collections.<String, Integer>emptyMap();
        this.currencySymbols = currencySymbols != null
                ? Collections.unmodifiableMap(new LinkedHashMap<String, String>(currencySymbols))
                : Collections.<String, String>emptyMap();
        this.monthIncomeMinor = monthIncomeMinor;
        this.monthExpenseMinor = monthExpenseMinor;
        this.netSavingsMinor = MoneyUtils.safeSubtract(monthIncomeMinor, monthExpenseMinor);
        this.savingsRatePercent = BudgetAnalyticsUtils.computeSavingsRatePercent(monthIncomeMinor, monthExpenseMinor);
        this.monthlyLimitMinor = monthlyLimitMinor;
        this.remainingDaysInMonth = remainingDaysInMonth;
        this.generalBudgetStatus = generalBudgetStatus;
        this.upcomingPaymentsText = upcomingPaymentsText != null ? upcomingPaymentsText : "";
        this.reviewTrayItems = reviewTrayItems != null
                ? Collections.unmodifiableList(new ArrayList<PendingNotificationItem>(reviewTrayItems))
                : Collections.<PendingNotificationItem>emptyList();
        this.recentTransactions = recentTransactions != null
                ? Collections.unmodifiableList(new ArrayList<Transaction>(recentTransactions))
                : Collections.<Transaction>emptyList();
    }

    public int getCurrencyScale(String code) {
        if (code == null) return 2;
        Integer s = currencyScales.get(code.toUpperCase());
        return s != null ? s : MoneyUtils.getDefaultScaleForCurrency(code);
    }

    public String getCurrencySymbol(String code) {
        if (code == null) return "$";
        String sym = currencySymbols.get(code.toUpperCase());
        return sym != null ? sym : code;
    }
}
