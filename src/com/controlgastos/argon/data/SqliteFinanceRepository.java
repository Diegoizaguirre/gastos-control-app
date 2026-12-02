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
 * SQLite-backed FinanceRepository adapter wrapping DatabaseHelper (Phase 6 — P1).
 */
public final class SqliteFinanceRepository implements FinanceRepository {

    private final DatabaseHelper db;

    public SqliteFinanceRepository(DatabaseHelper db) {
        if (db == null) throw new IllegalArgumentException("DatabaseHelper requerido.");
        this.db = db;
    }

    @Override
    public CurrencyItem getDefaultCurrency() {
        return db.getDefaultCurrency();
    }

    @Override
    public List<CurrencyItem> getAllCurrencies() {
        return db.getAllCurrencies();
    }

    @Override
    public int getCurrencyScale(String code) {
        return db.getCurrencyScale(code);
    }

    @Override
    public String getCurrencySymbol(String code) {
        return db.getCurrencySymbol(code);
    }

    @Override
    public DatabaseHelper.NetWorthSummary getNetWorthSummaryMinor() {
        return db.getNetWorthSummaryMinor();
    }

    @Override
    public Map<String, Long> getOtherBaseCurrencyBalancesMinor() {
        return db.getOtherBaseCurrencyBalancesMinor();
    }

    @Override
    public long getMonthIncomeMinor(String monthYear) {
        return db.getMonthIncomeMinor(monthYear);
    }

    @Override
    public long getMonthExpenseMinor(String monthYear) {
        return db.getMonthExpenseMinor(monthYear);
    }

    @Override
    public long getMonthlyExpenseLimitMinor() {
        return db.getMonthlyExpenseLimitMinor();
    }

    @Override
    public List<PendingNotificationItem> getReviewTrayItems(int limit) {
        return db.getReviewTrayItems(limit);
    }

    @Override
    public List<Transaction> getTransactions(String monthYear, String typeFilter, int limit) {
        return db.getTransactions(monthYear, typeFilter, limit);
    }

    @Override
    public List<ReminderItem> getAllReminders() {
        return db.getAllReminders();
    }

    @Override
    public List<AccountItem> getAllAccounts(boolean includeArchived) {
        return db.getAllAccounts(includeArchived);
    }

    @Override
    public long getAccountBalanceOrDebtMinor(AccountItem account) {
        return db.getAccountBalanceOrDebtMinor(account);
    }

    @Override
    public Map<Long, String> getAccountNamesMap() {
        return db.getAccountNamesMap();
    }

    @Override
    public DatabaseHelper.BackupStats getBackupStatsFast() {
        return db.getBackupStatsFast();
    }

    @Override
    public MoneyUtils.DecimalConvention getDecimalConvention() {
        return db.getDecimalConvention();
    }

    @Override
    public void setDecimalConvention(MoneyUtils.DecimalConvention convention) {
        db.setDecimalConvention(convention);
    }

    @Override
    public long insertTransaction(Transaction tx) {
        return db.insertTransaction(tx);
    }

    @Override
    public boolean updateTransaction(Transaction tx) {
        return db.updateTransaction(tx);
    }

    @Override
    public void deleteTransaction(long id) {
        db.deleteTransaction(id);
    }

    @Override
    public void restoreDeletedTransactionAtomic(Transaction tx) {
        db.restoreDeletedTransactionAtomic(tx);
    }
}
