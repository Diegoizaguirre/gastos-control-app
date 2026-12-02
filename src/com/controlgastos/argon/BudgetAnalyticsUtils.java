package com.controlgastos.argon;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Motor puro de analítica de presupuestos, ahorro, tendencias mensuales y comparativas (Fase 3 — v1.6.0).
 * 100% libre de dependencias Android para pruebas unitarias determinísticas en JVM.
 */
public final class BudgetAnalyticsUtils {

    private BudgetAnalyticsUtils() {}

    public static final class BudgetStatus {
        public final String label;
        public final long plannedMinor;
        public final long spentMinor;
        public final long remainingMinor; // Puede ser negativo en sobregasto (nunca se oculta)
        public final BigDecimal percentUsed; // null si plannedMinor <= 0
        public final int daysRemainingIncludingToday;
        public final long dailyAvailableMinor; // 0 si sobregasto o sin días restantes
        public final boolean isOverBudget;
        public final long overBudgetMinor;
        public final boolean reached80;
        public final boolean reached100;

        public BudgetStatus(String label, long plannedMinor, long spentMinor, long remainingMinor,
                            BigDecimal percentUsed, int daysRemainingIncludingToday,
                            long dailyAvailableMinor, boolean isOverBudget, long overBudgetMinor,
                            boolean reached80, boolean reached100) {
            this.label = label;
            this.plannedMinor = plannedMinor;
            this.spentMinor = spentMinor;
            this.remainingMinor = remainingMinor;
            this.percentUsed = percentUsed;
            this.daysRemainingIncludingToday = daysRemainingIncludingToday;
            this.dailyAvailableMinor = dailyAvailableMinor;
            this.isOverBudget = isOverBudget;
            this.overBudgetMinor = overBudgetMinor;
            this.reached80 = reached80;
            this.reached100 = reached100;
        }
    }

    public static final class BudgetOverview {
        public final String monthYear;
        public final BudgetStatus generalBudget; // null si no hay límite general configurado
        public final long sumCategoryLimitsMinor;
        public final long totalExpenseMinor;
        public final long budgetedCategoriesSpentMinor;
        public final long unbudgetedSpentMinor;
        public final long uncategorizedSpentMinor;
        public final List<BudgetStatus> categoryStatuses;

        public BudgetOverview(String monthYear, BudgetStatus generalBudget,
                              long sumCategoryLimitsMinor, long totalExpenseMinor,
                              long budgetedCategoriesSpentMinor, long unbudgetedSpentMinor,
                              long uncategorizedSpentMinor, List<BudgetStatus> categoryStatuses) {
            this.monthYear = monthYear;
            this.generalBudget = generalBudget;
            this.sumCategoryLimitsMinor = sumCategoryLimitsMinor;
            this.totalExpenseMinor = totalExpenseMinor;
            this.budgetedCategoriesSpentMinor = budgetedCategoriesSpentMinor;
            this.unbudgetedSpentMinor = unbudgetedSpentMinor;
            this.uncategorizedSpentMinor = uncategorizedSpentMinor;
            this.categoryStatuses = categoryStatuses;
        }
    }

    public static final class MonthlyTrendPoint {
        public final String monthYear;
        public final long incomeMinor;
        public final long expenseMinor;
        public final long netSavingsMinor;
        public final BigDecimal savingsRatePercent; // null cuando incomeMinor <= 0
        public final long cumulativeFlowMinor;

        public MonthlyTrendPoint(String monthYear, long incomeMinor, long expenseMinor,
                                 long netSavingsMinor, BigDecimal savingsRatePercent,
                                 long cumulativeFlowMinor) {
            this.monthYear = monthYear;
            this.incomeMinor = incomeMinor;
            this.expenseMinor = expenseMinor;
            this.netSavingsMinor = netSavingsMinor;
            this.savingsRatePercent = savingsRatePercent;
            this.cumulativeFlowMinor = cumulativeFlowMinor;
        }
    }

    public static final class MonthComparison {
        public final String currentMonth;
        public final String previousMonth;
        public final long currentIncomeMinor;
        public final long previousIncomeMinor;
        public final long incomeDeltaMinor;
        public final BigDecimal incomeDeltaPercent; // null si previousIncomeMinor == 0
        public final long currentExpenseMinor;
        public final long previousExpenseMinor;
        public final long expenseDeltaMinor;
        public final BigDecimal expenseDeltaPercent; // null si previousExpenseMinor == 0
        public final long currentSavingsMinor;
        public final long previousSavingsMinor;
        public final long savingsDeltaMinor;

        public MonthComparison(String currentMonth, String previousMonth,
                               long currentIncomeMinor, long previousIncomeMinor,
                               long incomeDeltaMinor, BigDecimal incomeDeltaPercent,
                               long currentExpenseMinor, long previousExpenseMinor,
                               long expenseDeltaMinor, BigDecimal expenseDeltaPercent,
                               long currentSavingsMinor, long previousSavingsMinor,
                               long savingsDeltaMinor) {
            this.currentMonth = currentMonth;
            this.previousMonth = previousMonth;
            this.currentIncomeMinor = currentIncomeMinor;
            this.previousIncomeMinor = previousIncomeMinor;
            this.incomeDeltaMinor = incomeDeltaMinor;
            this.incomeDeltaPercent = incomeDeltaPercent;
            this.currentExpenseMinor = currentExpenseMinor;
            this.previousExpenseMinor = previousExpenseMinor;
            this.expenseDeltaMinor = expenseDeltaMinor;
            this.expenseDeltaPercent = expenseDeltaPercent;
            this.currentSavingsMinor = currentSavingsMinor;
            this.previousSavingsMinor = previousSavingsMinor;
            this.savingsDeltaMinor = savingsDeltaMinor;
        }
    }

    /**
     * Calcula cuántos días quedan en el mes {@code monthYear} ("yyyy-MM") incluyendo hoy ({@code todayIso} "yyyy-MM-dd").
     * - Si {@code monthYear} es el mes actual: (díasDelMes - díaDeHoy + 1), mínimo 1.
     * - Si {@code monthYear} es anterior al mes actual: 0.
     * - Si {@code monthYear} es futuro: días totales de ese mes.
     */
    public static int computeRemainingDaysIncludingToday(String todayIso, String monthYear) {
        if (monthYear == null || monthYear.length() < 7) return 1;
        int targetYear = parseIntSafe(monthYear.substring(0, 4), 2026);
        int targetMonth = parseIntSafe(monthYear.substring(5, 7), 1);
        int daysInTargetMonth = RecurrenceCalendarUtils.daysInMonth(targetYear, targetMonth);

        if (todayIso == null || todayIso.length() < 10) {
            return daysInTargetMonth;
        }
        String todayMonth = todayIso.substring(0, 7);
        int cmp = monthYear.compareTo(todayMonth);
        if (cmp < 0) {
            return 0;
        }
        if (cmp > 0) {
            return daysInTargetMonth;
        }
        int todayDay = parseIntSafe(todayIso.substring(8, 10), 1);
        if (todayDay < 1) todayDay = 1;
        if (todayDay > daysInTargetMonth) todayDay = daysInTargetMonth;
        return Math.max(1, (daysInTargetMonth - todayDay) + 1);
    }

    /**
     * Evalúa el estado de un presupuesto dado su monto planificado, gasto real y días restantes (incluyendo hoy).
     * Nunca oculta sobregasto: {@code remainingMinor} es negativo si {@code spentMinor > plannedMinor}.
     */
    public static BudgetStatus computeBudgetStatus(String label, long plannedMinor, long spentMinor,
                                                   int daysRemainingIncludingToday) {
        long safeSpent = Math.max(0L, spentMinor);
        long remaining = plannedMinor - safeSpent;
        boolean over = plannedMinor > 0 && safeSpent > plannedMinor;
        long overMinor = over ? (safeSpent - plannedMinor) : 0L;

        BigDecimal pct = null;
        boolean reached80 = false;
        boolean reached100 = false;
        if (plannedMinor > 0) {
            pct = BigDecimal.valueOf(safeSpent)
                    .multiply(BigDecimal.valueOf(100))
                    .divide(BigDecimal.valueOf(plannedMinor), 1, RoundingMode.HALF_UP);
            long threshold80 = BigDecimal.valueOf(plannedMinor)
                    .multiply(new BigDecimal("0.80"))
                    .setScale(0, RoundingMode.HALF_UP)
                    .longValue();
            reached100 = safeSpent >= plannedMinor;
            reached80 = !reached100 && safeSpent >= threshold80;
        }

        long dailyAvail = 0L;
        if (remaining > 0 && daysRemainingIncludingToday > 0) {
            dailyAvail = BigDecimal.valueOf(remaining)
                    .divide(BigDecimal.valueOf(daysRemainingIncludingToday), 0, RoundingMode.DOWN)
                    .longValue();
        }

        return new BudgetStatus(
                label, plannedMinor, safeSpent, remaining, pct,
                Math.max(0, daysRemainingIncludingToday), dailyAvail,
                over, overMinor, reached80, reached100
        );
    }

    /**
     * Determina si debe dispararse una alerta para un presupuesto evitando duplicados en el mismo mes.
     * Retorna 100 si corresponde alerta de 100%, 80 si corresponde alerta de 80%, o 0 si no corresponde.
     */
    public static int determineBudgetAlertLevelToFire(BudgetStatus status,
                                                      boolean alert80Enabled, boolean alert100Enabled,
                                                      String lastAlert80Month, String lastAlert100Month,
                                                      String currentMonth) {
        if (status == null || status.plannedMinor <= 0 || currentMonth == null || currentMonth.isEmpty()) {
            return 0;
        }
        if (status.reached100) {
            if (alert100Enabled && !currentMonth.equals(lastAlert100Month)) {
                return 100;
            }
            return 0;
        }
        if (status.reached80) {
            if (alert80Enabled && !currentMonth.equals(lastAlert80Month)) {
                return 80;
            }
        }
        return 0;
    }

    /**
     * Calcula la vista consolidada de presupuestos del mes:
     * - Excluye estrictamente transferencias propias (TRANSFER_OUT/TRANSFER_IN) e ingresos (INCOME).
     * - Ingresos nunca reducen el gasto consumido.
     * - Evita doble conteo y separa gasto de categorías presupuestadas vs no presupuestadas / sin categoría.
     */
    public static BudgetOverview computeBudgetOverview(String monthYear, String todayIso,
                                                       long generalLimitMinor,
                                                       List<CategoryBudgetItem> categoryBudgets,
                                                       List<Transaction> transactions) {
        int daysRem = computeRemainingDaysIncludingToday(todayIso, monthYear);

        Map<String, Long> spentByNormalizedCat = new HashMap<>();
        long totalExpense = 0L;
        long uncategorizedSpent = 0L;

        if (transactions != null) {
            for (Transaction tx : transactions) {
                if (tx == null) continue;
                if (!Transaction.TYPE_EXPENSE.equals(tx.type)) continue; // Excluye INCOME y TRANSFER_IN/OUT
                if (monthYear != null && !monthYear.isEmpty() && !monthYear.equals(tx.monthYear)) continue;

                long amt = Math.max(0L, tx.baseAmountMinor);
                totalExpense += amt;

                String cat = normalizeCategoryKey(tx.category);
                if (cat.isEmpty() || "sin categoria".equals(cat) || "general".equals(cat)) {
                    uncategorizedSpent += amt;
                }
                Long prev = spentByNormalizedCat.get(cat);
                spentByNormalizedCat.put(cat, (prev == null ? 0L : prev) + amt);
            }
        }

        BudgetStatus generalStatus = generalLimitMinor > 0
                ? computeBudgetStatus("Presupuesto General", generalLimitMinor, totalExpense, daysRem)
                : null;

        List<BudgetStatus> catStatuses = new ArrayList<>();
        long sumCategoryLimits = 0L;
        long budgetedSpent = 0L;

        // Deduplicar por categoría normalizada para evitar doble conteo
        Map<String, CategoryBudgetItem> activeBudgets = new LinkedHashMap<>();
        if (categoryBudgets != null) {
            for (CategoryBudgetItem b : categoryBudgets) {
                if (b == null || b.isActive == 0 || b.limitMinor <= 0) continue;
                String norm = normalizeCategoryKey(b.categoryName);
                if (norm.isEmpty()) continue;
                if (!activeBudgets.containsKey(norm)) {
                    activeBudgets.put(norm, b);
                }
            }
        }

        for (Map.Entry<String, CategoryBudgetItem> entry : activeBudgets.entrySet()) {
            String normKey = entry.getKey();
            CategoryBudgetItem budget = entry.getValue();
            sumCategoryLimits += budget.limitMinor;

            // Suma tanto coincidencias exactas como subcategorías "Padre / Hija" si el presupuesto es del padre
            long catSpent = 0L;
            for (Map.Entry<String, Long> s : spentByNormalizedCat.entrySet()) {
                String txCat = s.getKey();
                if (txCat.equals(normKey) || txCat.startsWith(normKey + " /")) {
                    catSpent += s.getValue();
                }
            }
            budgetedSpent += catSpent;
            catStatuses.add(computeBudgetStatus(budget.categoryName, budget.limitMinor, catSpent, daysRem));
        }

        long unbudgetedSpent = Math.max(0L, totalExpense - budgetedSpent);

        return new BudgetOverview(
                monthYear, generalStatus, sumCategoryLimits,
                totalExpense, budgetedSpent, unbudgetedSpent,
                uncategorizedSpent, catStatuses
        );
    }

    /**
     * Tasa de ahorro = (ingresos - gastos) / ingresos * 100.
     * Si ingresos <= 0, devuelve null (la UI debe mostrar "No disponible").
     */
    public static BigDecimal computeSavingsRatePercent(long incomeMinor, long expenseMinor) {
        if (incomeMinor <= 0) {
            return null;
        }
        long net = incomeMinor - expenseMinor;
        return BigDecimal.valueOf(net)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(incomeMinor), 1, RoundingMode.HALF_UP);
    }

    /**
     * Genera la lista de los últimos {@code monthCount} meses (en orden cronológico ascendente)
     * terminando en {@code endMonthYear} ("yyyy-MM").
     */
    public static List<String> generateRecentMonths(String endMonthYear, int monthCount) {
        int count = Math.max(1, Math.min(24, monthCount));
        int year = parseIntSafe(endMonthYear != null && endMonthYear.length() >= 4 ? endMonthYear.substring(0, 4) : "2026", 2026);
        int month = parseIntSafe(endMonthYear != null && endMonthYear.length() >= 7 ? endMonthYear.substring(5, 7) : "1", 1);

        List<String> months = new ArrayList<>(count);
        for (int i = count - 1; i >= 0; i--) {
            int y = year;
            int m = month - i;
            while (m <= 0) {
                m += 12;
                y -= 1;
            }
            months.add(String.format(Locale.US, "%04d-%02d", y, m));
        }
        return months;
    }

    /**
     * Calcula tendencia mensual (ingresos, gastos, ahorro neto, tasa de ahorro y evolución de flujo acumulado).
     * Excluye transferencias propias del flujo mensual.
     */
    public static List<MonthlyTrendPoint> computeMonthlyTrend(String endMonthYear, int monthCount,
                                                              long startingBalanceBeforeWindowMinor,
                                                              List<Transaction> allTransactions) {
        List<String> months = generateRecentMonths(endMonthYear, monthCount);
        Map<String, long[]> totalsByMonth = new LinkedHashMap<>();
        for (String m : months) {
            totalsByMonth.put(m, new long[]{0L, 0L}); // [0]=income, [1]=expense
        }

        if (allTransactions != null) {
            for (Transaction tx : allTransactions) {
                if (tx == null || tx.monthYear == null) continue;
                long[] pair = totalsByMonth.get(tx.monthYear);
                if (pair == null) continue;
                if (Transaction.TYPE_INCOME.equals(tx.type)) {
                    pair[0] += tx.baseAmountMinor;
                } else if (Transaction.TYPE_EXPENSE.equals(tx.type)) {
                    pair[1] += tx.baseAmountMinor;
                }
            }
        }

        List<MonthlyTrendPoint> result = new ArrayList<>(months.size());
        long runningBalance = startingBalanceBeforeWindowMinor;
        for (String m : months) {
            long[] pair = totalsByMonth.get(m);
            long inc = pair[0];
            long exp = pair[1];
            long net = inc - exp;
            runningBalance += net;
            BigDecimal rate = computeSavingsRatePercent(inc, exp);
            result.add(new MonthlyTrendPoint(m, inc, exp, net, rate, runningBalance));
        }
        return result;
    }

    /**
     * Calcula la comparativa entre un mes y su mes inmediatamente anterior.
     * Cuando el denominador del mes anterior es 0, el porcentaje se devuelve como null (sin división por cero).
     */
    public static MonthComparison computeMonthComparison(String currentMonth, List<Transaction> transactions) {
        List<String> pair = generateRecentMonths(currentMonth, 2);
        String prevMonth = pair.get(0);

        long curInc = 0L, curExp = 0L, prevInc = 0L, prevExp = 0L;
        if (transactions != null) {
            for (Transaction tx : transactions) {
                if (tx == null || tx.monthYear == null) continue;
                if (currentMonth.equals(tx.monthYear)) {
                    if (Transaction.TYPE_INCOME.equals(tx.type)) curInc += tx.baseAmountMinor;
                    else if (Transaction.TYPE_EXPENSE.equals(tx.type)) curExp += tx.baseAmountMinor;
                } else if (prevMonth.equals(tx.monthYear)) {
                    if (Transaction.TYPE_INCOME.equals(tx.type)) prevInc += tx.baseAmountMinor;
                    else if (Transaction.TYPE_EXPENSE.equals(tx.type)) prevExp += tx.baseAmountMinor;
                }
            }
        }

        long incDelta = curInc - prevInc;
        long expDelta = curExp - prevExp;
        long curSav = curInc - curExp;
        long prevSav = prevInc - prevExp;
        long savDelta = curSav - prevSav;

        BigDecimal incPct = computeDeltaPercent(incDelta, prevInc);
        BigDecimal expPct = computeDeltaPercent(expDelta, prevExp);

        return new MonthComparison(
                currentMonth, prevMonth,
                curInc, prevInc, incDelta, incPct,
                curExp, prevExp, expDelta, expPct,
                curSav, prevSav, savDelta
        );
    }

    /**
     * Identifica cuentas activas cuya moneda no tiene una tasa de conversión válida hacia la moneda base
     * para mostrar sus saldos por separado en el Dashboard en lugar de sumarlos con tasa inválida.
     */
    public static Map<String, Long> computeUnconvertedAccountBalancesByCurrency(
            List<AccountItem> accounts,
            Map<Long, Long> accountBalancesMinor,
            String baseCurrencyCode,
            Map<String, BigDecimal> validRatesToBase) {
        Map<String, Long> unconverted = new LinkedHashMap<>();
        if (accounts == null || accountBalancesMinor == null) return unconverted;
        String base = baseCurrencyCode == null ? "GTQ" : baseCurrencyCode.trim().toUpperCase(Locale.US);

        for (AccountItem acc : accounts) {
            if (acc == null || acc.isArchived == 1) continue;
            String code = acc.currencyCode == null ? base : acc.currencyCode.trim().toUpperCase(Locale.US);
            if (code.equals(base)) continue;

            BigDecimal rate = validRatesToBase == null ? null : validRatesToBase.get(code);
            if (rate == null || rate.compareTo(BigDecimal.ZERO) <= 0) {
                long bal = accountBalancesMinor.containsKey(acc.id) ? accountBalancesMinor.get(acc.id) : 0L;
                long signed = acc.isCreditCard() ? -bal : bal;
                Long prev = unconverted.get(code);
                unconverted.put(code, (prev == null ? 0L : prev) + signed);
            }
        }
        return unconverted;
    }

    private static BigDecimal computeDeltaPercent(long deltaMinor, long previousMinor) {
        if (previousMinor <= 0) return null;
        return BigDecimal.valueOf(deltaMinor)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(previousMinor), 1, RoundingMode.HALF_UP);
    }

    public static String normalizeCategoryKey(String category) {
        if (category == null) return "";
        return category.trim().toLowerCase(Locale.ROOT)
                .replace("á", "a").replace("é", "e").replace("í", "i")
                .replace("ó", "o").replace("ú", "u").replace("ü", "u")
                .replaceAll("\\s+", " ");
    }

    private static int parseIntSafe(String s, int fallback) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return fallback;
        }
    }
}
