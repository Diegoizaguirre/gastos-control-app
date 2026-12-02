package com.controlgastos.argon.presentation;

import com.controlgastos.argon.AccountItem;
import com.controlgastos.argon.AccountLedgerUtils;
import com.controlgastos.argon.BudgetAnalyticsUtils;
import com.controlgastos.argon.CurrencyItem;
import com.controlgastos.argon.DatabaseHelper;
import com.controlgastos.argon.MoneyUtils;
import com.controlgastos.argon.PendingNotificationItem;
import com.controlgastos.argon.ReminderItem;
import com.controlgastos.argon.Transaction;
import com.controlgastos.argon.data.FinanceRepository;
import com.controlgastos.argon.domain.DashboardSnapshot;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;

/**
 * Presentation controller extracted from MainActivity for the Home / Dashboard domain (Phase 6 — P1).
 * Builds an immutable {@link DashboardSnapshot} off the UI thread via {@link AsyncTaskDispatcher}.
 */
public final class DashboardController {

    private static final String TASK_KEY = "dashboard_load";

    private final FinanceRepository repository;
    private final AsyncTaskDispatcher dispatcher;

    public DashboardController(FinanceRepository repository, AsyncTaskDispatcher dispatcher) {
        this.repository = repository;
        this.dispatcher = dispatcher;
    }

    public void cancelPendingLoads() {
        dispatcher.cancelPending(TASK_KEY);
    }

    public void loadDashboardAsync(final AsyncTaskDispatcher.Callback<DashboardSnapshot> callback) {
        dispatcher.submitLatestRead(TASK_KEY, new Callable<DashboardSnapshot>() {
            @Override
            public DashboardSnapshot call() {
                return buildSnapshotSync();
            }
        }, callback);
    }

    public DashboardSnapshot buildSnapshotSync() {
        String currentMonth = DatabaseHelper.getCurrentMonthYear();
        String todayIso = DatabaseHelper.getTodayDatePrefix();

        CurrencyItem defCur = repository.getDefaultCurrency();
        List<CurrencyItem> allCurrencies = repository.getAllCurrencies();
        Map<String, Integer> scales = new LinkedHashMap<>();
        Map<String, String> symbols = new LinkedHashMap<>();
        for (CurrencyItem c : allCurrencies) {
            if (c != null && c.code != null) {
                String code = c.code.toUpperCase(Locale.US);
                scales.put(code, c.scale);
                symbols.put(code, c.symbol);
            }
        }

        DatabaseHelper.NetWorthSummary nw = repository.getNetWorthSummaryMinor();
        Map<String, Long> otherBases = repository.getOtherBaseCurrencyBalancesMinor();
        long mIncomeMinor = repository.getMonthIncomeMinor(currentMonth);
        long mExpenseMinor = repository.getMonthExpenseMinor(currentMonth);
        long limitMinor = repository.getMonthlyExpenseLimitMinor();

        int remainingDays = BudgetAnalyticsUtils.computeRemainingDaysIncludingToday(todayIso, currentMonth);
        BudgetAnalyticsUtils.BudgetStatus budgetStatus = null;
        if (limitMinor > 0) {
            budgetStatus = BudgetAnalyticsUtils.computeBudgetStatus(
                    "Presupuesto General", limitMinor, mExpenseMinor, remainingDays);
        }

        String upcomingText = buildUpcomingPaymentsSummary(todayIso, symbols);
        List<PendingNotificationItem> tray = repository.getReviewTrayItems(8);
        List<Transaction> recent = repository.getTransactions(null, null, 5);

        return new DashboardSnapshot(
                currentMonth,
                defCur,
                nw.netWorthBaseMinor,
                nw.liquidAssetsBaseMinor,
                nw.creditCardDebtBaseMinor,
                otherBases,
                scales,
                symbols,
                mIncomeMinor,
                mExpenseMinor,
                limitMinor,
                remainingDays,
                budgetStatus,
                upcomingText,
                tray,
                recent
        );
    }

    private String buildUpcomingPaymentsSummary(String todayIso, Map<String, String> symbols) {
        StringBuilder sb = new StringBuilder();
        int count = 0;

        for (ReminderItem r : repository.getAllReminders()) {
            if (r.isPaid == 1) continue;
            if (count > 0) sb.append("\n");
            sb.append("• ").append(r.title).append(" (").append(r.dueDate).append(")");
            if (r.amountMinor > 0) {
                String sym = resolveSymbol(symbols, r.currencyCode);
                sb.append(" — ").append(MoneyUtils.formatMoneyWithCode(r.amountMinor, r.currencyScale, sym, r.currencyCode));
            }
            count++;
            if (count >= 4) break;
        }

        if (count < 4) {
            for (AccountItem acc : repository.getAllAccounts(false)) {
                if (!acc.isCreditCard() || acc.paymentDueDay <= 0) continue;
                long debt = repository.getAccountBalanceOrDebtMinor(acc);
                if (debt <= 0) continue;
                String nextDue = AccountLedgerUtils.computeNextCardCycleDate(todayIso, acc.paymentDueDay);
                String sym = resolveSymbol(symbols, acc.currencyCode);
                if (count > 0) sb.append("\n");
                sb.append("• Pago ").append(acc.name).append(" (").append(nextDue).append(") — ")
                  .append(MoneyUtils.formatMoneyWithCode(debt, acc.currencyScale, sym, acc.currencyCode));
                count++;
                if (count >= 4) break;
            }
        }

        if (count == 0) {
            return "Sin pagos próximos ni recordatorios pendientes.";
        }
        return sb.toString();
    }

    private String resolveSymbol(Map<String, String> symbols, String code) {
        if (code == null) return "$";
        String sym = symbols.get(code.toUpperCase(Locale.US));
        return sym != null ? sym : repository.getCurrencySymbol(code);
    }
}
