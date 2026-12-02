package com.controlgastos.argon.data;

import com.controlgastos.argon.AccountItem;
import com.controlgastos.argon.CurrencyItem;
import com.controlgastos.argon.DatabaseHelper;
import com.controlgastos.argon.MoneyUtils;
import com.controlgastos.argon.PendingNotificationItem;
import com.controlgastos.argon.ReminderItem;
import com.controlgastos.argon.Transaction;

import java.util.List;
import java.util.Map;

/**
 * Repository contract decoupling presentation/domain controllers from direct SQLite access (Phase 6 — P1).
 * Delegates to the existing DatabaseHelper without altering schema or legacy semantics.
 */
public interface FinanceRepository {

    CurrencyItem getDefaultCurrency();

    List<CurrencyItem> getAllCurrencies();

    int getCurrencyScale(String code);

    String getCurrencySymbol(String code);

    DatabaseHelper.NetWorthSummary getNetWorthSummaryMinor();

    Map<String, Long> getOtherBaseCurrencyBalancesMinor();

    long getMonthIncomeMinor(String monthYear);

    long getMonthExpenseMinor(String monthYear);

    long getMonthlyExpenseLimitMinor();

    List<PendingNotificationItem> getReviewTrayItems(int limit);

    List<Transaction> getTransactions(String monthYear, String typeFilter, int limit);

    List<ReminderItem> getAllReminders();

    List<AccountItem> getAllAccounts(boolean includeArchived);

    long getAccountBalanceOrDebtMinor(AccountItem account);

    Map<Long, String> getAccountNamesMap();

    DatabaseHelper.BackupStats getBackupStatsFast();

    MoneyUtils.DecimalConvention getDecimalConvention();

    void setDecimalConvention(MoneyUtils.DecimalConvention convention);

    long insertTransaction(Transaction tx);

    boolean updateTransaction(Transaction tx);

    void deleteTransaction(long id);

    void restoreDeletedTransactionAtomic(Transaction tx);
}
