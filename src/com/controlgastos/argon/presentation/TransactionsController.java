package com.controlgastos.argon.presentation;

import com.controlgastos.argon.CurrencyItem;
import com.controlgastos.argon.Transaction;
import com.controlgastos.argon.TransactionFilterUtils;
import com.controlgastos.argon.data.FinanceRepository;
import com.controlgastos.argon.domain.TransactionsPageSnapshot;

import java.util.List;
import java.util.concurrent.Callable;

/**
 * Presentation controller extracted from MainActivity for the Movements / History domain (Phase 6 — P1).
 * Offloads SQLite reading, filtering, sorting, pagination, and date grouping off the UI thread.
 */
public final class TransactionsController {

    private static final String TASK_KEY = "transactions_page_load";

    private final FinanceRepository repository;
    private final AsyncTaskDispatcher dispatcher;

    public TransactionsController(FinanceRepository repository, AsyncTaskDispatcher dispatcher) {
        this.repository = repository;
        this.dispatcher = dispatcher;
    }

    public void cancelPendingLoads() {
        dispatcher.cancelPending(TASK_KEY);
    }

    public void loadPageAsync(
            final String monthKey,
            final TransactionFilterUtils.FilterCriteria criteria,
            final int pageLimit,
            final AsyncTaskDispatcher.Callback<TransactionsPageSnapshot> callback) {
        final TransactionFilterUtils.FilterCriteria safeCriteria = copyCriteria(criteria, monthKey);
        final int safeLimit = pageLimit > 0 ? pageLimit : TransactionsPageSnapshot.DEFAULT_PAGE_SIZE;

        dispatcher.submitLatestRead(TASK_KEY, new Callable<TransactionsPageSnapshot>() {
            @Override
            public TransactionsPageSnapshot call() {
                CurrencyItem defCur = repository.getDefaultCurrency();
                long mIncomeMinor = repository.getMonthIncomeMinor(monthKey);
                long mExpenseMinor = repository.getMonthExpenseMinor(monthKey);
                List<Transaction> rawMonthList = repository.getTransactions(monthKey, null, 0);
                return TransactionsPageSnapshot.buildPage(
                        monthKey,
                        defCur,
                        mIncomeMinor,
                        mExpenseMinor,
                        rawMonthList,
                        safeCriteria,
                        safeLimit
                );
            }
        }, callback);
    }

    private static TransactionFilterUtils.FilterCriteria copyCriteria(
            TransactionFilterUtils.FilterCriteria src, String monthKey) {
        TransactionFilterUtils.FilterCriteria dst = new TransactionFilterUtils.FilterCriteria();
        dst.monthYear = monthKey;
        if (src != null) {
            dst.searchQuery = src.searchQuery;
            dst.type = src.type;
            dst.category = src.category;
            dst.accountId = src.accountId;
            dst.currencyCode = src.currencyCode;
            dst.source = src.source;
            dst.sortBy = src.sortBy;
        }
        return dst;
    }
}
