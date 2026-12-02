package com.controlgastos.argon;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Motor puro de búsqueda, filtrado multicriterio y ordenamiento para Movimientos (Fase 3 — v1.6.0).
 */
public final class TransactionFilterUtils {

    private TransactionFilterUtils() {}

    public static final String SORT_DATE_DESC = "DATE_DESC";
    public static final String SORT_DATE_ASC = "DATE_ASC";
    public static final String SORT_AMOUNT_DESC = "AMOUNT_DESC";
    public static final String SORT_AMOUNT_ASC = "AMOUNT_ASC";

    public static final class FilterCriteria {
        public String searchQuery;     // texto libre en descripción, categoría o moneda
        public String monthYear;       // "yyyy-MM" o null/vacío para todos
        public String type;            // null/"ALL", "EXPENSE", "INCOME", "TRANSFER"
        public String category;        // null/"ALL" o nombre de categoría
        public Long accountId;         // null o <=0 para todas
        public String source;          // null/"ALL" o "MANUAL", "GOOGLE_WALLET", etc.
        public String currencyCode;    // null/"ALL" o "GTQ", "USD", etc.
        public String sortBy = SORT_DATE_DESC;
    }

    public static List<Transaction> filterAndSort(List<Transaction> input, FilterCriteria criteria) {
        if (input == null || input.isEmpty()) {
            return new ArrayList<>();
        }
        FilterCriteria c = criteria == null ? new FilterCriteria() : criteria;
        String q = c.searchQuery == null ? "" : c.searchQuery.trim().toLowerCase(Locale.ROOT);
        String normCatFilter = (c.category == null || "ALL".equalsIgnoreCase(c.category) || c.category.trim().isEmpty())
                ? "" : BudgetAnalyticsUtils.normalizeCategoryKey(c.category);

        List<Transaction> out = new ArrayList<>();
        for (Transaction tx : input) {
            if (tx == null) continue;

            // 1. Período
            if (c.monthYear != null && !c.monthYear.trim().isEmpty() && !"ALL".equalsIgnoreCase(c.monthYear)) {
                if (!c.monthYear.equals(tx.monthYear)) continue;
            }

            // 2. Tipo
            if (c.type != null && !c.type.trim().isEmpty() && !"ALL".equalsIgnoreCase(c.type)) {
                if ("TRANSFER".equalsIgnoreCase(c.type)) {
                    if (!tx.isTransferLeg()) continue;
                } else if (!c.type.equalsIgnoreCase(tx.type)) {
                    continue;
                }
            }

            // 3. Categoría (coincide exacto o subcategoría del padre)
            if (!normCatFilter.isEmpty()) {
                String txCat = BudgetAnalyticsUtils.normalizeCategoryKey(tx.category);
                if (!txCat.equals(normCatFilter) && !txCat.startsWith(normCatFilter + " /")) {
                    continue;
                }
            }

            // 4. Cuenta
            if (c.accountId != null && c.accountId > 0) {
                if (tx.accountId == null || !c.accountId.equals(tx.accountId)) continue;
            }

            // 5. Origen
            if (c.source != null && !c.source.trim().isEmpty() && !"ALL".equalsIgnoreCase(c.source)) {
                if (tx.source == null || !c.source.equalsIgnoreCase(tx.source)) continue;
            }

            // 6. Moneda
            if (c.currencyCode != null && !c.currencyCode.trim().isEmpty() && !"ALL".equalsIgnoreCase(c.currencyCode)) {
                if (tx.currencyCode == null || !c.currencyCode.equalsIgnoreCase(tx.currencyCode)) continue;
            }

            // 7. Búsqueda libre
            if (!q.isEmpty()) {
                String desc = tx.description == null ? "" : tx.description.toLowerCase(Locale.ROOT);
                String cat = tx.category == null ? "" : tx.category.toLowerCase(Locale.ROOT);
                String cur = tx.currencyCode == null ? "" : tx.currencyCode.toLowerCase(Locale.ROOT);
                String src = tx.source == null ? "" : tx.source.toLowerCase(Locale.ROOT);
                if (!desc.contains(q) && !cat.contains(q) && !cur.contains(q) && !src.contains(q)) {
                    continue;
                }
            }

            out.add(tx);
        }

        final String sort = c.sortBy == null ? SORT_DATE_DESC : c.sortBy;
        Collections.sort(out, new Comparator<Transaction>() {
            @Override
            public int compare(Transaction a, Transaction b) {
                if (SORT_DATE_ASC.equals(sort)) {
                    int cmp = safeStr(a.date).compareTo(safeStr(b.date));
                    return cmp != 0 ? cmp : Long.compare(a.id, b.id);
                } else if (SORT_AMOUNT_DESC.equals(sort)) {
                    int cmp = Long.compare(b.baseAmountMinor, a.baseAmountMinor);
                    return cmp != 0 ? cmp : safeStr(b.date).compareTo(safeStr(a.date));
                } else if (SORT_AMOUNT_ASC.equals(sort)) {
                    int cmp = Long.compare(a.baseAmountMinor, b.baseAmountMinor);
                    return cmp != 0 ? cmp : safeStr(b.date).compareTo(safeStr(a.date));
                } else {
                    int cmp = safeStr(b.date).compareTo(safeStr(a.date));
                    return cmp != 0 ? cmp : Long.compare(b.id, a.id);
                }
            }
        });

        return out;
    }

    private static String safeStr(String s) {
        return s == null ? "" : s;
    }
}
