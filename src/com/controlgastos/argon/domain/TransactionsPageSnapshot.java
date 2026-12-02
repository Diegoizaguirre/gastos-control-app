package com.controlgastos.argon.domain;

import com.controlgastos.argon.CurrencyItem;
import com.controlgastos.argon.MoneyUtils;
import com.controlgastos.argon.Transaction;
import com.controlgastos.argon.TransactionFilterUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Immutable paginated & date-grouped UI state snapshot for the Movements screen (Phase 6 — P1).
 * Pure Java so filtering, pagination and date grouping can be benchmarked and tested directly in JVM.
 */
public final class TransactionsPageSnapshot {

    public static final int DEFAULT_PAGE_SIZE = 50;

    public static final class DateGroup {
        public final String dateIso; // yyyy-MM-dd
        public final List<Transaction> items;
        public final long dayIncomeBaseMinor;
        public final long dayExpenseBaseMinor;

        public DateGroup(String dateIso, List<Transaction> items, long dayIncomeBaseMinor, long dayExpenseBaseMinor) {
            this.dateIso = dateIso;
            this.items = Collections.unmodifiableList(new ArrayList<Transaction>(items));
            this.dayIncomeBaseMinor = dayIncomeBaseMinor;
            this.dayExpenseBaseMinor = dayExpenseBaseMinor;
        }
    }

    public final String monthKey;
    public final CurrencyItem defaultCurrency;
    public final long monthIncomeMinor;
    public final long monthExpenseMinor;
    public final long monthNetMinor;
    public final int totalFilteredCount;
    public final int pageLimit;
    public final boolean hasMore;
    public final List<Transaction> visibleTransactions;
    public final List<DateGroup> dateGroups;

    public TransactionsPageSnapshot(
            String monthKey,
            CurrencyItem defaultCurrency,
            long monthIncomeMinor,
            long monthExpenseMinor,
            int totalFilteredCount,
            int pageLimit,
            List<Transaction> visibleTransactions,
            List<DateGroup> dateGroups) {
        this.monthKey = monthKey != null ? monthKey : "";
        this.defaultCurrency = defaultCurrency;
        this.monthIncomeMinor = monthIncomeMinor;
        this.monthExpenseMinor = monthExpenseMinor;
        this.monthNetMinor = MoneyUtils.safeSubtract(monthIncomeMinor, monthExpenseMinor);
        this.totalFilteredCount = totalFilteredCount;
        this.pageLimit = pageLimit;
        this.visibleTransactions = visibleTransactions != null
                ? Collections.unmodifiableList(new ArrayList<Transaction>(visibleTransactions))
                : Collections.<Transaction>emptyList();
        this.hasMore = this.visibleTransactions.size() < totalFilteredCount;
        this.dateGroups = dateGroups != null
                ? Collections.unmodifiableList(new ArrayList<DateGroup>(dateGroups))
                : Collections.<DateGroup>emptyList();
    }

    /**
     * Filters, sorts, paginates, and groups transactions by ISO date (yyyy-MM-dd)
     * preserving the active sort order.
     */
    public static TransactionsPageSnapshot buildPage(
            String monthKey,
            CurrencyItem defaultCurrency,
            long monthIncomeMinor,
            long monthExpenseMinor,
            List<Transaction> rawMonthTransactions,
            TransactionFilterUtils.FilterCriteria criteria,
            int pageLimit) {
        int safeLimit = pageLimit > 0 ? pageLimit : DEFAULT_PAGE_SIZE;
        List<Transaction> filtered = TransactionFilterUtils.filterAndSort(rawMonthTransactions, criteria);
        int total = filtered.size();
        int end = Math.min(total, safeLimit);
        List<Transaction> page = new ArrayList<>(filtered.subList(0, end));

        String baseCode = defaultCurrency != null && defaultCurrency.code != null
                ? defaultCurrency.code : "";
        List<DateGroup> groups = groupByDatePreservingOrder(page, baseCode);

        return new TransactionsPageSnapshot(
                monthKey,
                defaultCurrency,
                monthIncomeMinor,
                monthExpenseMinor,
                total,
                safeLimit,
                page,
                groups
        );
    }

    public static List<DateGroup> groupByDatePreservingOrder(List<Transaction> items, String activeBaseCode) {
        if (items == null || items.isEmpty()) {
            return Collections.emptyList();
        }
        Map<String, List<Transaction>> buckets = new LinkedHashMap<>();
        for (Transaction t : items) {
            if (t == null) continue;
            String dateIso = extractDatePrefix(t.date);
            List<Transaction> bucket = buckets.get(dateIso);
            if (bucket == null) {
                bucket = new ArrayList<>();
                buckets.put(dateIso, bucket);
            }
            bucket.add(t);
        }

        List<DateGroup> groups = new ArrayList<>(buckets.size());
        for (Map.Entry<String, List<Transaction>> entry : buckets.entrySet()) {
            long inc = 0L;
            long exp = 0L;
            for (Transaction t : entry.getValue()) {
                boolean sameBase = activeBaseCode == null || activeBaseCode.isEmpty()
                        || (t.baseCurrencyCode != null && activeBaseCode.equalsIgnoreCase(t.baseCurrencyCode));
                if (!sameBase) continue;
                if (Transaction.TYPE_INCOME.equals(t.type)) {
                    inc = MoneyUtils.safeAdd(inc, t.baseAmountMinor);
                } else if (Transaction.TYPE_EXPENSE.equals(t.type)) {
                    exp = MoneyUtils.safeAdd(exp, t.baseAmountMinor);
                }
            }
            groups.add(new DateGroup(entry.getKey(), entry.getValue(), inc, exp));
        }
        return groups;
    }

    private static String extractDatePrefix(String rawDate) {
        if (rawDate == null || rawDate.trim().isEmpty()) {
            return "Sin fecha";
        }
        String trimmed = rawDate.trim();
        return trimmed.length() >= 10 ? trimmed.substring(0, 10) : trimmed;
    }
}
