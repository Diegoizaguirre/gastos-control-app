package com.controlgastos.argon;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/**
 * Motor de Analítica Financiera Local 100% Offline (Fase 5 — v2.0.0).
 *
 * Principios estadísticos estrictos:
 * - Estadísticas diarias (media, mediana, desviación estándar población σ y muestra s)
 *   incluyen explícitamente todos los días sin gasto (0) dentro del intervalo.
 * - Medias móviles de 7 y 30 días solo se reportan cuando existe la ventana completa.
 * - Comparativa mensual normalizada cuando el mes actual está incompleto (misma ventana de días
 *   y ritmo diario), evitando siempre divisiones por cero.
 * - Detección robusta de gastos inusuales por categoría mediante Tukey IQR (Q3 + 1.5 * IQR),
 *   exigiendo muestra mínima (por defecto 10 registros comparables) y marcando siempre los hallazgos
 *   como sugerencias estadísticas, nunca fraude confirmado.
 * - Sugerencias explicables de categorización y patrones locales sin IA en la nube ni consejos de
 *   endeudamiento o inversión.
 */
public final class LocalAnalyticsEngine {

    public static final int DEFAULT_MIN_IQR_SAMPLE = 10;

    private LocalAnalyticsEngine() {}

    // -------------------- DATA MODELS --------------------

    public static final class DailyPoint {
        public final String dateIso;
        public final long expenseMinor;
        public final Long ma7Minor;   // null until 7 days available
        public final Long ma30Minor;  // null until 30 days available

        public DailyPoint(String dateIso, long expenseMinor, Long ma7Minor, Long ma30Minor) {
            this.dateIso = dateIso;
            this.expenseMinor = expenseMinor;
            this.ma7Minor = ma7Minor;
            this.ma30Minor = ma30Minor;
        }
    }

    public static final class DailyExpenseStats {
        public final String startDateIso;
        public final String endDateIso;
        public final int totalDays;               // N (includes zero-spend days)
        public final int zeroSpendDays;           // Days with 0 expense inside interval
        public final int activeSpendDays;         // Days with > 0 expense
        public final long totalExpenseMinor;
        public final long meanDailyMinor;         // Population/interval mean over N days
        public final long medianDailyMinor;       // Exact median over N days
        public final long stdDevPopulationMinor;  // σ (denominator N)
        public final Long stdDevSampleMinor;      // s (denominator N-1), null if N < 2
        public final Long movingAvg7DaysMinor;    // null if N < 7
        public final Long movingAvg30DaysMinor;   // null if N < 30
        public final List<DailyPoint> dailySeries;

        public DailyExpenseStats(
                String startDateIso, String endDateIso,
                int totalDays, int zeroSpendDays, int activeSpendDays,
                long totalExpenseMinor, long meanDailyMinor, long medianDailyMinor,
                long stdDevPopulationMinor, Long stdDevSampleMinor,
                Long movingAvg7DaysMinor, Long movingAvg30DaysMinor,
                List<DailyPoint> dailySeries) {
            this.startDateIso = startDateIso;
            this.endDateIso = endDateIso;
            this.totalDays = totalDays;
            this.zeroSpendDays = zeroSpendDays;
            this.activeSpendDays = activeSpendDays;
            this.totalExpenseMinor = totalExpenseMinor;
            this.meanDailyMinor = meanDailyMinor;
            this.medianDailyMinor = medianDailyMinor;
            this.stdDevPopulationMinor = stdDevPopulationMinor;
            this.stdDevSampleMinor = stdDevSampleMinor;
            this.movingAvg7DaysMinor = movingAvg7DaysMinor;
            this.movingAvg30DaysMinor = movingAvg30DaysMinor;
            this.dailySeries = dailySeries;
        }
    }

    public static final class NormalizedMonthComparison {
        public final String currentMonth;
        public final String previousMonth;
        public final boolean isIncompleteCurrentMonth;
        public final int elapsedDaysCurrent;
        public final int totalDaysCurrent;
        public final int comparableDaysPrevious;
        public final int totalDaysPrevious;

        public final long currentExpenseMinor;
        public final long previousComparableWindowExpenseMinor; // Same day range (1..comparableDaysPrevious)
        public final long previousFullMonthExpenseMinor;

        public final long currentDailyRateMinor;
        public final long previousComparableDailyRateMinor;
        public final long previousFullDailyRateMinor;

        public final long comparableDeltaMinor;
        public final BigDecimal comparableDeltaPercent; // null if previousComparableWindowExpenseMinor <= 0
        public final long dailyRateDeltaMinor;
        public final BigDecimal dailyRateDeltaPercent;  // null if previousFullDailyRateMinor <= 0

        public NormalizedMonthComparison(
                String currentMonth, String previousMonth,
                boolean isIncompleteCurrentMonth,
                int elapsedDaysCurrent, int totalDaysCurrent,
                int comparableDaysPrevious, int totalDaysPrevious,
                long currentExpenseMinor, long previousComparableWindowExpenseMinor,
                long previousFullMonthExpenseMinor,
                long currentDailyRateMinor, long previousComparableDailyRateMinor,
                long previousFullDailyRateMinor,
                long comparableDeltaMinor, BigDecimal comparableDeltaPercent,
                long dailyRateDeltaMinor, BigDecimal dailyRateDeltaPercent) {
            this.currentMonth = currentMonth;
            this.previousMonth = previousMonth;
            this.isIncompleteCurrentMonth = isIncompleteCurrentMonth;
            this.elapsedDaysCurrent = elapsedDaysCurrent;
            this.totalDaysCurrent = totalDaysCurrent;
            this.comparableDaysPrevious = comparableDaysPrevious;
            this.totalDaysPrevious = totalDaysPrevious;
            this.currentExpenseMinor = currentExpenseMinor;
            this.previousComparableWindowExpenseMinor = previousComparableWindowExpenseMinor;
            this.previousFullMonthExpenseMinor = previousFullMonthExpenseMinor;
            this.currentDailyRateMinor = currentDailyRateMinor;
            this.previousComparableDailyRateMinor = previousComparableDailyRateMinor;
            this.previousFullDailyRateMinor = previousFullDailyRateMinor;
            this.comparableDeltaMinor = comparableDeltaMinor;
            this.comparableDeltaPercent = comparableDeltaPercent;
            this.dailyRateDeltaMinor = dailyRateDeltaMinor;
            this.dailyRateDeltaPercent = dailyRateDeltaPercent;
        }
    }

    public static final class UnusualExpenseSuggestion {
        public final String suggestionKey;
        public final Transaction transaction;
        public final String category;
        public final int categorySampleSize;
        public final long q1Minor;
        public final long q3Minor;
        public final long iqrMinor;
        public final long upperFenceMinor;

        public UnusualExpenseSuggestion(
                String suggestionKey, Transaction transaction, String category,
                int categorySampleSize, long q1Minor, long q3Minor,
                long iqrMinor, long upperFenceMinor) {
            this.suggestionKey = suggestionKey;
            this.transaction = transaction;
            this.category = category;
            this.categorySampleSize = categorySampleSize;
            this.q1Minor = q1Minor;
            this.q3Minor = q3Minor;
            this.iqrMinor = iqrMinor;
            this.upperFenceMinor = upperFenceMinor;
        }
    }

    public static final class CategoryIqrReport {
        public final String category;
        public final int sampleSize;
        public final int minRequiredSample;
        public final boolean hasSufficientEvidence;
        public final long q1Minor;
        public final long q3Minor;
        public final long iqrMinor;
        public final long upperFenceMinor;
        public final List<UnusualExpenseSuggestion> unusualExpenses;

        public CategoryIqrReport(
                String category, int sampleSize, int minRequiredSample,
                boolean hasSufficientEvidence, long q1Minor, long q3Minor,
                long iqrMinor, long upperFenceMinor,
                List<UnusualExpenseSuggestion> unusualExpenses) {
            this.category = category;
            this.sampleSize = sampleSize;
            this.minRequiredSample = minRequiredSample;
            this.hasSufficientEvidence = hasSufficientEvidence;
            this.q1Minor = q1Minor;
            this.q3Minor = q3Minor;
            this.iqrMinor = iqrMinor;
            this.upperFenceMinor = upperFenceMinor;
            this.unusualExpenses = unusualExpenses;
        }
    }

    public static final class MerchantFrequency {
        public final String normalizedKey;
        public final String displayName;
        public final int count;
        public final long totalExpenseMinor;
        public final long averageTicketMinor;

        public MerchantFrequency(String normalizedKey, String displayName, int count,
                                 long totalExpenseMinor, long averageTicketMinor) {
            this.normalizedKey = normalizedKey;
            this.displayName = displayName;
            this.count = count;
            this.totalExpenseMinor = totalExpenseMinor;
            this.averageTicketMinor = averageTicketMinor;
        }
    }

    public static final class TopCategoryDelta {
        public final String category;
        public final long currentMinor;
        public final long previousMinor;
        public final long deltaMinor;
        public final BigDecimal deltaPercent; // null if previousMinor <= 0
        public final BigDecimal sharePercent; // null if totalCurrentExpense <= 0

        public TopCategoryDelta(String category, long currentMinor, long previousMinor,
                                long deltaMinor, BigDecimal deltaPercent, BigDecimal sharePercent) {
            this.category = category;
            this.currentMinor = currentMinor;
            this.previousMinor = previousMinor;
            this.deltaMinor = deltaMinor;
            this.deltaPercent = deltaPercent;
            this.sharePercent = sharePercent;
        }
    }

    public static final class ExecutiveSummary {
        public final List<TopCategoryDelta> topCategories;
        public final List<MerchantFrequency> frequentMerchants;
        public final long recurringExpenseMinor;
        public final long variableExpenseMinor;
        public final BigDecimal recurringSharePercent; // null if total == 0
        public final String paceTrendLabel;            // Acelerando / Estable / Bajando / Evidencia insuficiente
        public final BigDecimal paceDeltaPercent;      // (MA7 - MA30) / MA30 * 100, null if unavailable

        public ExecutiveSummary(
                List<TopCategoryDelta> topCategories,
                List<MerchantFrequency> frequentMerchants,
                long recurringExpenseMinor,
                long variableExpenseMinor,
                BigDecimal recurringSharePercent,
                String paceTrendLabel,
                BigDecimal paceDeltaPercent) {
            this.topCategories = topCategories;
            this.frequentMerchants = frequentMerchants;
            this.recurringExpenseMinor = recurringExpenseMinor;
            this.variableExpenseMinor = variableExpenseMinor;
            this.recurringSharePercent = recurringSharePercent;
            this.paceTrendLabel = paceTrendLabel;
            this.paceDeltaPercent = paceDeltaPercent;
        }
    }

    public static final class AnalyticsSuggestion {
        public static final String TYPE_UNUSUAL_IQR = "UNUSUAL_IQR";
        public static final String TYPE_RECATEGORIZE = "RECATEGORIZE";
        public static final String TYPE_SPENDING_PATTERN = "SPENDING_PATTERN";

        public final String suggestionKey;
        public final String type;
        public final String title;
        public final String explanation;
        public final Transaction relatedTransaction; // non-null for UNUSUAL_IQR & RECATEGORIZE
        public final String suggestedCategory;       // non-null for RECATEGORIZE

        public AnalyticsSuggestion(String suggestionKey, String type, String title, String explanation,
                                   Transaction relatedTransaction, String suggestedCategory) {
            this.suggestionKey = suggestionKey;
            this.type = type;
            this.title = title;
            this.explanation = explanation;
            this.relatedTransaction = relatedTransaction;
            this.suggestedCategory = suggestedCategory;
        }
    }

    // -------------------- 5.1 DAILY EXPENSE STATISTICS & MOVING AVERAGES --------------------

    /**
     * Generates all ISO calendar dates from startDateIso to endDateIso inclusive.
     */
    public static List<String> buildDateRangeInclusive(String startDateIso, String endDateIso) {
        List<String> dates = new ArrayList<>();
        int[] s = RecurrenceCalendarUtils.parseYearMonthDay(startDateIso);
        int[] e = RecurrenceCalendarUtils.parseYearMonthDay(endDateIso);

        Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        cal.clear();
        cal.set(s[0], s[1] - 1, s[2], 0, 0, 0);

        Calendar endCal = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        endCal.clear();
        endCal.set(e[0], e[1] - 1, e[2], 0, 0, 0);

        if (cal.after(endCal)) {
            return dates;
        }

        // Safety cap: max 3660 days (~10 years)
        int guard = 0;
        while (!cal.after(endCal) && guard < 3660) {
            dates.add(String.format(Locale.US, "%04d-%02d-%02d",
                    cal.get(Calendar.YEAR),
                    cal.get(Calendar.MONTH) + 1,
                    cal.get(Calendar.DAY_OF_MONTH)));
            cal.add(Calendar.DAY_OF_MONTH, 1);
            guard++;
        }
        return dates;
    }

    public static String shiftDateIso(String baseIsoDate, int deltaDays) {
        int[] ymd = RecurrenceCalendarUtils.parseYearMonthDay(baseIsoDate);
        Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        cal.clear();
        cal.set(ymd[0], ymd[1] - 1, ymd[2], 0, 0, 0);
        cal.add(Calendar.DAY_OF_MONTH, deltaDays);
        return String.format(Locale.US, "%04d-%02d-%02d",
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH) + 1,
                cal.get(Calendar.DAY_OF_MONTH));
    }

    /**
     * Computes exact daily expense statistics over `[startDateIso .. endDateIso]`,
     * strictly including all zero-spend days inside the interval.
     */
    public static DailyExpenseStats computeDailyExpenseStats(
            String startDateIso,
            String endDateIso,
            String baseCurrencyCode,
            List<Transaction> transactions) {

        List<String> allDates = buildDateRangeInclusive(startDateIso, endDateIso);
        int n = allDates.size();
        if (n == 0) {
            return new DailyExpenseStats(startDateIso, endDateIso, 0, 0, 0,
                    0L, 0L, 0L, 0L, null, null, null, Collections.<DailyPoint>emptyList());
        }

        Map<String, Long> dailyTotals = new LinkedHashMap<>();
        for (String d : allDates) {
            dailyTotals.put(d, 0L);
        }

        if (transactions != null) {
            for (Transaction t : transactions) {
                if (!isEligibleBaseExpense(t, baseCurrencyCode)) continue;
                if (t.date == null || t.date.length() < 10) continue;
                String dayKey = t.date.substring(0, 10);
                if (dailyTotals.containsKey(dayKey)) {
                    dailyTotals.put(dayKey, MoneyUtils.safeAdd(dailyTotals.get(dayKey), Math.max(0L, t.baseAmountMinor)));
                }
            }
        }

        long[] values = new long[n];
        long totalMinor = 0L;
        int zeroDays = 0;
        int activeDays = 0;
        for (int i = 0; i < n; i++) {
            long v = dailyTotals.get(allDates.get(i));
            values[i] = v;
            totalMinor = MoneyUtils.safeAdd(totalMinor, v);
            if (v == 0L) zeroDays++;
            else activeDays++;
        }

        // Exact mean over all N days (including zero-spend days)
        BigDecimal exactMean = BigDecimal.valueOf(totalMinor)
                .divide(BigDecimal.valueOf(n), 8, RoundingMode.HALF_UP);
        long meanMinor = exactMean.setScale(0, RoundingMode.HALF_UP).longValue();

        // Exact median over all N days
        long[] sorted = values.clone();
        java.util.Arrays.sort(sorted);
        long medianMinor;
        if (n % 2 == 1) {
            medianMinor = sorted[n / 2];
        } else {
            medianMinor = BigDecimal.valueOf(MoneyUtils.safeAdd(sorted[n / 2 - 1], sorted[n / 2]))
                    .divide(BigDecimal.valueOf(2), 0, RoundingMode.HALF_UP).longValue();
        }

        // Population (σ, denominator N) and Sample (s, denominator N-1) standard deviation
        BigDecimal sumSqDiff = BigDecimal.ZERO;
        for (int i = 0; i < n; i++) {
            BigDecimal diff = BigDecimal.valueOf(values[i]).subtract(exactMean);
            sumSqDiff = sumSqDiff.add(diff.multiply(diff));
        }
        double varPop = sumSqDiff.divide(BigDecimal.valueOf(n), 10, RoundingMode.HALF_UP).doubleValue();
        long stdPopMinor = Math.round(Math.sqrt(Math.max(0.0, varPop)));

        Long stdSampleMinor = null;
        if (n >= 2) {
            double varSample = sumSqDiff.divide(BigDecimal.valueOf(n - 1), 10, RoundingMode.HALF_UP).doubleValue();
            stdSampleMinor = Math.round(Math.sqrt(Math.max(0.0, varSample)));
        }

        // Build rolling MA7 and MA30 series (including zero-spend days)
        List<DailyPoint> series = new ArrayList<>(n);
        long rolling7 = 0L;
        long rolling30 = 0L;
        Long latestMa7 = null;
        Long latestMa30 = null;

        for (int i = 0; i < n; i++) {
            rolling7 = MoneyUtils.safeAdd(rolling7, values[i]);
            if (i >= 7) {
                rolling7 = MoneyUtils.safeSubtract(rolling7, values[i - 7]);
            }
            rolling30 = MoneyUtils.safeAdd(rolling30, values[i]);
            if (i >= 30) {
                rolling30 = MoneyUtils.safeSubtract(rolling30, values[i - 30]);
            }

            Long ma7 = (i >= 6)
                    ? BigDecimal.valueOf(rolling7).divide(BigDecimal.valueOf(7), 0, RoundingMode.HALF_UP).longValue()
                    : null;
            Long ma30 = (i >= 29)
                    ? BigDecimal.valueOf(rolling30).divide(BigDecimal.valueOf(30), 0, RoundingMode.HALF_UP).longValue()
                    : null;

            if (ma7 != null) latestMa7 = ma7;
            if (ma30 != null) latestMa30 = ma30;
            series.add(new DailyPoint(allDates.get(i), values[i], ma7, ma30));
        }

        return new DailyExpenseStats(
                startDateIso, endDateIso, n, zeroDays, activeDays,
                totalMinor, meanMinor, medianMinor,
                stdPopMinor, stdSampleMinor, latestMa7, latestMa30, series);
    }

    // -------------------- 5.2 NORMALIZED MONTHLY COMPARISON --------------------

    /**
     * Compares `currentMonth` ("YYYY-MM") against `previousMonth` normalizing for incomplete current months:
     * - Compares days 1..elapsedDays of `currentMonth` against days 1..min(elapsedDays, daysInPrev) of `previousMonth`.
     * - Also compares daily run-rate against full previous month daily rate.
     * - Percentage variation is null whenever denominator == 0 (zero-division safe).
     */
    public static NormalizedMonthComparison computeNormalizedMonthComparison(
            String currentMonth,
            String todayIso,
            String baseCurrencyCode,
            List<Transaction> transactions) {

        int[] curYm = RecurrenceCalendarUtils.parseYearMonth(currentMonth);
        String prevMonth = RecurrenceCalendarUtils.addMonths(currentMonth, -1);
        int[] prevYm = RecurrenceCalendarUtils.parseYearMonth(prevMonth);

        int totalDaysCur = RecurrenceCalendarUtils.daysInMonth(curYm[0], curYm[1]);
        int totalDaysPrev = RecurrenceCalendarUtils.daysInMonth(prevYm[0], prevYm[1]);

        boolean isIncomplete = false;
        int elapsedCur = totalDaysCur;
        if (todayIso != null && todayIso.length() >= 10 && currentMonth.equals(todayIso.substring(0, 7))) {
            int[] tYmd = RecurrenceCalendarUtils.parseYearMonthDay(todayIso);
            elapsedCur = Math.max(1, Math.min(tYmd[2], totalDaysCur));
            isIncomplete = (elapsedCur < totalDaysCur);
        }
        int comparableDaysPrev = Math.max(1, Math.min(elapsedCur, totalDaysPrev));

        long curExp = 0L;
        long prevCompExp = 0L;
        long prevFullExp = 0L;

        if (transactions != null) {
            for (Transaction t : transactions) {
                if (!isEligibleBaseExpense(t, baseCurrencyCode)) continue;
                if (t.date == null || t.date.length() < 10) continue;
                String my = t.date.substring(0, 7);
                int day = parseDaySafe(t.date.substring(8, 10));
                if (currentMonth.equals(my)) {
                    if (!isIncomplete || day <= elapsedCur) {
                        curExp = MoneyUtils.safeAdd(curExp, Math.max(0L, t.baseAmountMinor));
                    }
                } else if (prevMonth.equals(my)) {
                    prevFullExp = MoneyUtils.safeAdd(prevFullExp, Math.max(0L, t.baseAmountMinor));
                    if (day <= comparableDaysPrev) {
                        prevCompExp = MoneyUtils.safeAdd(prevCompExp, Math.max(0L, t.baseAmountMinor));
                    }
                }
            }
        }

        long curDailyRate = BigDecimal.valueOf(curExp)
                .divide(BigDecimal.valueOf(elapsedCur), 0, RoundingMode.HALF_UP).longValue();
        long prevCompDailyRate = BigDecimal.valueOf(prevCompExp)
                .divide(BigDecimal.valueOf(comparableDaysPrev), 0, RoundingMode.HALF_UP).longValue();
        long prevFullDailyRate = BigDecimal.valueOf(prevFullExp)
                .divide(BigDecimal.valueOf(totalDaysPrev), 0, RoundingMode.HALF_UP).longValue();

        long compDelta = MoneyUtils.safeSubtract(curExp, prevCompExp);
        BigDecimal compPct = computeSafeDeltaPercent(compDelta, prevCompExp);

        long rateDelta = MoneyUtils.safeSubtract(curDailyRate, prevFullDailyRate);
        BigDecimal ratePct = computeSafeDeltaPercent(rateDelta, prevFullDailyRate);

        return new NormalizedMonthComparison(
                currentMonth, prevMonth, isIncomplete,
                elapsedCur, totalDaysCur, comparableDaysPrev, totalDaysPrev,
                curExp, prevCompExp, prevFullExp,
                curDailyRate, prevCompDailyRate, prevFullDailyRate,
                compDelta, compPct, rateDelta, ratePct);
    }

    // -------------------- 5.3 TUKEY IQR UNUSUAL EXPENSE DETECTION --------------------

    /**
     * Exact linear-interpolated percentile (Tukey/R type-7, matching numpy/pandas default).
     */
    public static BigDecimal computePercentile(long[] sortedValues, double percentile0to1) {
        int n = sortedValues.length;
        if (n == 0) return BigDecimal.ZERO;
        if (n == 1) return BigDecimal.valueOf(sortedValues[0]);

        double pos = percentile0to1 * (n - 1);
        int lower = (int) Math.floor(pos);
        int upper = (int) Math.ceil(pos);
        if (lower == upper) {
            return BigDecimal.valueOf(sortedValues[lower]);
        }
        BigDecimal frac = BigDecimal.valueOf(pos - lower);
        BigDecimal loVal = BigDecimal.valueOf(sortedValues[lower]);
        BigDecimal hiVal = BigDecimal.valueOf(sortedValues[upper]);
        return loVal.add(hiVal.subtract(loVal).multiply(frac));
    }

    /**
     * Evaluates every expense category using Tukey's upper fence: Q3 + 1.5 * IQR.
     * Enforces minimum comparable sample size (default 10) to avoid false precision on small samples.
     */
    public static List<CategoryIqrReport> detectUnusualExpensesByCategory(
            String baseCurrencyCode,
            List<Transaction> transactions,
            int minSampleSize,
            Set<String> ignoredSuggestionKeys) {

        int effectiveMin = Math.max(4, minSampleSize);
        Map<String, List<Transaction>> byCat = new LinkedHashMap<>();
        Map<String, String> displayCatNames = new HashMap<>();

        if (transactions != null) {
            for (Transaction t : transactions) {
                if (!isEligibleBaseExpense(t, baseCurrencyCode)) continue;
                String rawCat = (t.category != null && !t.category.trim().isEmpty()) ? t.category.trim() : "General";
                String key = rawCat.toLowerCase(Locale.getDefault());
                if (!byCat.containsKey(key)) {
                    byCat.put(key, new ArrayList<Transaction>());
                    displayCatNames.put(key, rawCat);
                }
                byCat.get(key).add(t);
            }
        }

        List<CategoryIqrReport> reports = new ArrayList<>();
        for (Map.Entry<String, List<Transaction>> entry : byCat.entrySet()) {
            String catName = displayCatNames.get(entry.getKey());
            List<Transaction> catTxs = entry.getValue();
            int n = catTxs.size();

            if (n < effectiveMin) {
                reports.add(new CategoryIqrReport(
                        catName, n, effectiveMin, false,
                        0L, 0L, 0L, 0L, Collections.<UnusualExpenseSuggestion>emptyList()));
                continue;
            }

            long[] sorted = new long[n];
            for (int i = 0; i < n; i++) {
                sorted[i] = Math.max(0L, catTxs.get(i).baseAmountMinor);
            }
            java.util.Arrays.sort(sorted);

            BigDecimal q1 = computePercentile(sorted, 0.25);
            BigDecimal q3 = computePercentile(sorted, 0.75);
            BigDecimal iqr = q3.subtract(q1);
            BigDecimal upperFence = q3.add(iqr.multiply(new BigDecimal("1.5")));

            long q1Minor = q1.setScale(0, RoundingMode.HALF_UP).longValue();
            long q3Minor = q3.setScale(0, RoundingMode.HALF_UP).longValue();
            long iqrMinor = iqr.setScale(0, RoundingMode.HALF_UP).longValue();
            long fenceMinor = upperFence.setScale(0, RoundingMode.HALF_UP).longValue();

            List<UnusualExpenseSuggestion> outliers = new ArrayList<>();
            for (Transaction t : catTxs) {
                if (BigDecimal.valueOf(t.baseAmountMinor).compareTo(upperFence) > 0) {
                    String sugKey = "IQR:" + (t.uuid != null ? t.uuid : String.valueOf(t.id));
                    if (ignoredSuggestionKeys != null && ignoredSuggestionKeys.contains(sugKey)) {
                        continue;
                    }
                    outliers.add(new UnusualExpenseSuggestion(
                            sugKey, t, catName, n, q1Minor, q3Minor, iqrMinor, fenceMinor));
                }
            }

            // Sort outliers by highest amount first
            Collections.sort(outliers, new Comparator<UnusualExpenseSuggestion>() {
                @Override
                public int compare(UnusualExpenseSuggestion a, UnusualExpenseSuggestion b) {
                    return Long.compare(b.transaction.baseAmountMinor, a.transaction.baseAmountMinor);
                }
            });

            reports.add(new CategoryIqrReport(
                    catName, n, effectiveMin, true,
                    q1Minor, q3Minor, iqrMinor, fenceMinor, outliers));
        }

        // Order reports: sufficient-with-outliers first, then sufficient, then insufficient by sample size desc
        Collections.sort(reports, new Comparator<CategoryIqrReport>() {
            @Override
            public int compare(CategoryIqrReport a, CategoryIqrReport b) {
                int oa = a.unusualExpenses.size();
                int ob = b.unusualExpenses.size();
                if (oa != ob) return Integer.compare(ob, oa);
                if (a.hasSufficientEvidence != b.hasSufficientEvidence) return a.hasSufficientEvidence ? -1 : 1;
                return Integer.compare(b.sampleSize, a.sampleSize);
            }
        });
        return reports;
    }

    // -------------------- 5.4 EXECUTIVE LOCAL SUMMARY --------------------

    public static ExecutiveSummary computeExecutiveSummary(
            String currentMonth,
            String todayIso,
            String baseCurrencyCode,
            DailyExpenseStats stats30d,
            List<Transaction> allTransactions) {

        NormalizedMonthComparison normCmp = computeNormalizedMonthComparison(
                currentMonth, todayIso, baseCurrencyCode, allTransactions);
        String prevMonth = normCmp.previousMonth;

        Map<String, Long> curByCat = new HashMap<>();
        Map<String, Long> prevByCat = new HashMap<>();
        Map<String, String> catDisplay = new HashMap<>();

        Map<String, int[]> merchCount = new HashMap<>();
        Map<String, Long> merchTotal = new HashMap<>();
        Map<String, String> merchDisplay = new HashMap<>();

        long totalCurExp = 0L;
        long recurringCurExp = 0L;
        long variableCurExp = 0L;

        String thirtyDaysAgoIso = shiftDateIso(todayIso, -29);

        if (allTransactions != null) {
            for (Transaction t : allTransactions) {
                if (!isEligibleBaseExpense(t, baseCurrencyCode)) continue;
                if (t.date == null || t.date.length() < 10) continue;
                String dayIso = t.date.substring(0, 10);
                String my = t.date.substring(0, 7);
                int day = parseDaySafe(t.date.substring(8, 10));

                String rawCat = (t.category != null && !t.category.trim().isEmpty()) ? t.category.trim() : "General";
                String catKey = rawCat.toLowerCase(Locale.getDefault());
                if (!catDisplay.containsKey(catKey)) catDisplay.put(catKey, rawCat);

                if (currentMonth.equals(my) && (!normCmp.isIncompleteCurrentMonth || day <= normCmp.elapsedDaysCurrent)) {
                    long amt = Math.max(0L, t.baseAmountMinor);
                    totalCurExp = MoneyUtils.safeAdd(totalCurExp, amt);
                    curByCat.put(catKey, MoneyUtils.safeAdd(curByCat.containsKey(catKey) ? curByCat.get(catKey) : 0L, amt));
                    if (t.isFixed == 1 || "FIXED_RECURRING".equalsIgnoreCase(t.source)) {
                        recurringCurExp = MoneyUtils.safeAdd(recurringCurExp, amt);
                    } else {
                        variableCurExp = MoneyUtils.safeAdd(variableCurExp, amt);
                    }
                } else if (prevMonth.equals(my) && day <= normCmp.comparableDaysPrevious) {
                    long amt = Math.max(0L, t.baseAmountMinor);
                    prevByCat.put(catKey, MoneyUtils.safeAdd(prevByCat.containsKey(catKey) ? prevByCat.get(catKey) : 0L, amt));
                }

                // Frequent merchants across last 30 days
                if (dayIso.compareTo(thirtyDaysAgoIso) >= 0 && dayIso.compareTo(todayIso) <= 0) {
                    String rawDesc = t.description != null ? t.description.trim() : "";
                    String mKey = MerchantRuleItem.normalizePattern(rawDesc);
                    if (mKey.length() >= 3 && !isGenericDescription(mKey)) {
                        int[] cnt = merchCount.get(mKey);
                        if (cnt == null) {
                            cnt = new int[]{0};
                            merchCount.put(mKey, cnt);
                            merchDisplay.put(mKey, rawDesc);
                        }
                        cnt[0]++;
                        merchTotal.put(mKey, MoneyUtils.safeAdd(
                                merchTotal.containsKey(mKey) ? merchTotal.get(mKey) : 0L, Math.max(0L, t.baseAmountMinor)));
                    }
                }
            }
        }

        // Top categories ranked by current spend
        List<TopCategoryDelta> topCats = new ArrayList<>();
        for (Map.Entry<String, Long> e : curByCat.entrySet()) {
            String key = e.getKey();
            long curAmt = e.getValue();
            long prevAmt = prevByCat.containsKey(key) ? prevByCat.get(key) : 0L;
            long delta = MoneyUtils.safeSubtract(curAmt, prevAmt);
            BigDecimal deltaPct = computeSafeDeltaPercent(delta, prevAmt);
            BigDecimal sharePct = totalCurExp > 0L
                    ? BigDecimal.valueOf(curAmt).multiply(new BigDecimal("100"))
                            .divide(BigDecimal.valueOf(totalCurExp), 1, RoundingMode.HALF_UP)
                    : null;
            topCats.add(new TopCategoryDelta(catDisplay.get(key), curAmt, prevAmt, delta, deltaPct, sharePct));
        }
        Collections.sort(topCats, new Comparator<TopCategoryDelta>() {
            @Override
            public int compare(TopCategoryDelta a, TopCategoryDelta b) {
                return Long.compare(b.currentMinor, a.currentMinor);
            }
        });
        if (topCats.size() > 5) {
            topCats = new ArrayList<>(topCats.subList(0, 5));
        }

        // Frequent merchants (>= 2 occurrences in 30 days)
        List<MerchantFrequency> freqMerchants = new ArrayList<>();
        for (Map.Entry<String, int[]> e : merchCount.entrySet()) {
            int c = e.getValue()[0];
            if (c < 2) continue;
            String k = e.getKey();
            long tot = merchTotal.get(k);
            long avg = BigDecimal.valueOf(tot).divide(BigDecimal.valueOf(c), 0, RoundingMode.HALF_UP).longValue();
            freqMerchants.add(new MerchantFrequency(k, merchDisplay.get(k), c, tot, avg));
        }
        Collections.sort(freqMerchants, new Comparator<MerchantFrequency>() {
            @Override
            public int compare(MerchantFrequency a, MerchantFrequency b) {
                if (a.count != b.count) return Integer.compare(b.count, a.count);
                return Long.compare(b.totalExpenseMinor, a.totalExpenseMinor);
            }
        });
        if (freqMerchants.size() > 5) {
            freqMerchants = new ArrayList<>(freqMerchants.subList(0, 5));
        }

        BigDecimal recSharePct = totalCurExp > 0L
                ? BigDecimal.valueOf(recurringCurExp).multiply(new BigDecimal("100"))
                        .divide(BigDecimal.valueOf(totalCurExp), 1, RoundingMode.HALF_UP)
                : null;

        // Pace trend (MA7 vs MA30)
        String paceLabel = "Evidencia insuficiente";
        BigDecimal paceDeltaPct = null;
        if (stats30d != null && stats30d.movingAvg7DaysMinor != null && stats30d.movingAvg30DaysMinor != null
                && stats30d.movingAvg30DaysMinor > 0L) {
            long diff = MoneyUtils.safeSubtract(stats30d.movingAvg7DaysMinor, stats30d.movingAvg30DaysMinor);
            paceDeltaPct = computeSafeDeltaPercent(diff, stats30d.movingAvg30DaysMinor);
            if (paceDeltaPct != null) {
                if (paceDeltaPct.compareTo(new BigDecimal("15")) >= 0) paceLabel = "Acelerando";
                else if (paceDeltaPct.compareTo(new BigDecimal("-15")) <= 0) paceLabel = "Bajando";
                else paceLabel = "Estable";
            }
        }

        return new ExecutiveSummary(
                topCats, freqMerchants, recurringCurExp, variableCurExp,
                recSharePct, paceLabel, paceDeltaPct);
    }

    // -------------------- 5.5 EXPLAINABLE LOCAL SUGGESTIONS --------------------

    /**
     * Generates deterministic, explainable, 100% offline suggestions:
     * 1) IQR unusual expenses (marked clearly as statistical suggestion, not confirmed fraud)
     * 2) Recategorization suggestions for generic ("General"/"Compras") items based on local merchant rules,
     *    user history consistency, or deterministic offline keyword heuristics
     * 3) Descriptive spending-pace alert when MA7 exceeds MA30 significantly (never recommends debt/investments).
     */
    public static List<AnalyticsSuggestion> buildExplainableSuggestions(
            String currentMonth,
            String baseCurrencyCode,
            int baseScale,
            String baseSymbol,
            DailyExpenseStats stats30d,
            List<CategoryIqrReport> iqrReports,
            List<Transaction> allTransactions,
            List<MerchantRuleItem> localRules,
            Set<String> ignoredSuggestionKeys) {

        List<AnalyticsSuggestion> out = new ArrayList<>();
        Set<String> ignored = ignoredSuggestionKeys != null ? ignoredSuggestionKeys : Collections.<String>emptySet();

        // 1. Unusual expenses from IQR (up to 4 most notable)
        if (iqrReports != null) {
            int addedIqr = 0;
            for (CategoryIqrReport rep : iqrReports) {
                if (!rep.hasSufficientEvidence) continue;
                for (UnusualExpenseSuggestion u : rep.unusualExpenses) {
                    if (ignored.contains(u.suggestionKey)) continue;
                    String amtFmt = MoneyUtils.formatMoneyWithCode(u.transaction.baseAmountMinor, baseScale, baseSymbol, baseCurrencyCode);
                    String fenceFmt = MoneyUtils.formatMoneyWithCode(u.upperFenceMinor, baseScale, baseSymbol, baseCurrencyCode);
                    String title = "Gasto inusual en " + u.category + ": " + u.transaction.description;
                    String expl = "Sugerencia estadística (no es fraude confirmado): " + amtFmt
                            + " supera el umbral IQR de " + fenceFmt
                            + " (Q3 + 1.5×IQR calculado con n=" + u.categorySampleSize + " registros comparables).";
                    out.add(new AnalyticsSuggestion(
                            u.suggestionKey, AnalyticsSuggestion.TYPE_UNUSUAL_IQR,
                            title, expl, u.transaction, null));
                    addedIqr++;
                    if (addedIqr >= 4) break;
                }
                if (addedIqr >= 4) break;
            }
        }

        // 2. Categorization suggestions for expenses currently in "General" or "Compras"
        if (allTransactions != null) {
            // Learn historical dominant category per normalized merchant (>= 2 occurrences in a non-generic category)
            Map<String, Map<String, Integer>> merchCatCounts = new HashMap<>();
            for (Transaction t : allTransactions) {
                if (!Transaction.TYPE_EXPENSE.equalsIgnoreCase(t.type)) continue;
                String cat = t.category != null ? t.category.trim() : "";
                if (cat.isEmpty() || isBroadCategory(cat)) continue;
                String mKey = MerchantRuleItem.normalizePattern(t.description);
                if (mKey.length() < 3 || isGenericDescription(mKey)) continue;
                Map<String, Integer> map = merchCatCounts.get(mKey);
                if (map == null) {
                    map = new HashMap<>();
                    merchCatCounts.put(mKey, map);
                }
                map.put(cat, (map.containsKey(cat) ? map.get(cat) : 0) + 1);
            }

            int addedRecat = 0;
            for (Transaction t : allTransactions) {
                if (!Transaction.TYPE_EXPENSE.equalsIgnoreCase(t.type)) continue;
                String curCat = (t.category != null && !t.category.trim().isEmpty()) ? t.category.trim() : "General";
                if (!isBroadCategory(curCat)) continue;
                String mKey = MerchantRuleItem.normalizePattern(t.description);
                if (mKey.length() < 3 || isGenericDescription(mKey)) continue;

                String sugKey = "RECAT:" + (t.uuid != null ? t.uuid : String.valueOf(t.id));
                if (ignored.contains(sugKey)) continue;

                String suggestedCat = null;
                String reason = null;

                // Priority A: matches an existing local merchant rule
                if (localRules != null) {
                    MerchantRuleItem bestRule = null;
                    for (MerchantRuleItem r : localRules) {
                        if (r.merchantPattern != null && !r.merchantPattern.isEmpty() && mKey.contains(r.merchantPattern)) {
                            if (bestRule == null || r.merchantPattern.length() > bestRule.merchantPattern.length()) {
                                bestRule = r;
                            }
                        }
                    }
                    if (bestRule != null && !bestRule.targetCategory.equalsIgnoreCase(curCat)) {
                        suggestedCat = bestRule.targetCategory;
                        reason = "Coincide con tu regla local \"" + bestRule.merchantPattern + "\" → " + suggestedCat + ".";
                    }
                }

                // Priority B: user classified this exact merchant >= 2 times in another category
                if (suggestedCat == null && merchCatCounts.containsKey(mKey)) {
                    String topCat = null;
                    int topCnt = 0;
                    for (Map.Entry<String, Integer> ce : merchCatCounts.get(mKey).entrySet()) {
                        if (ce.getValue() > topCnt) {
                            topCnt = ce.getValue();
                            topCat = ce.getKey();
                        }
                    }
                    if (topCat != null && topCnt >= 2 && !topCat.equalsIgnoreCase(curCat)) {
                        suggestedCat = topCat;
                        reason = "En tu historial clasificaste \"" + t.description + "\" " + topCnt + " veces en " + topCat + ".";
                    }
                }

                // Priority C: deterministic offline keyword match
                if (suggestedCat == null) {
                    String inferred = NotificationIdempotencyUtils.inferFinancialCategory(t.description, curCat);
                    if (inferred != null && !inferred.equalsIgnoreCase(curCat) && !isBroadCategory(inferred)) {
                        suggestedCat = inferred;
                        reason = "El concepto \"" + t.description + "\" coincide localmente con la categoría " + inferred + ".";
                    }
                }

                if (suggestedCat != null) {
                    out.add(new AnalyticsSuggestion(
                            sugKey,
                            AnalyticsSuggestion.TYPE_RECATEGORIZE,
                            "Reclasificar \"" + t.description + "\" → " + suggestedCat,
                            reason + " Actualmente está en \"" + curCat + "\".",
                            t,
                            suggestedCat));
                    addedRecat++;
                    if (addedRecat >= 4) break;
                }
            }
        }

        // 3. Descriptive spending-pace pattern (MA7 vs MA30 >= +25%)
        if (stats30d != null && stats30d.movingAvg7DaysMinor != null && stats30d.movingAvg30DaysMinor != null
                && stats30d.movingAvg30DaysMinor > 0L) {
            long diff = MoneyUtils.safeSubtract(stats30d.movingAvg7DaysMinor, stats30d.movingAvg30DaysMinor);
            BigDecimal pct = computeSafeDeltaPercent(diff, stats30d.movingAvg30DaysMinor);
            String paceKey = "PACE:" + currentMonth;
            if (pct != null && pct.compareTo(new BigDecimal("25")) >= 0 && !ignored.contains(paceKey)) {
                String ma7Fmt = MoneyUtils.formatMoneyWithCode(stats30d.movingAvg7DaysMinor, baseScale, baseSymbol, baseCurrencyCode);
                String ma30Fmt = MoneyUtils.formatMoneyWithCode(stats30d.movingAvg30DaysMinor, baseScale, baseSymbol, baseCurrencyCode);
                out.add(new AnalyticsSuggestion(
                        paceKey,
                        AnalyticsSuggestion.TYPE_SPENDING_PATTERN,
                        "Ritmo de gasto semanal acelerado (+" + pct.toPlainString() + "%)",
                        "Tu media móvil de 7 días (" + ma7Fmt + "/día) supera tu media móvil de 30 días ("
                                + ma30Fmt + "/día, incluyendo días sin gasto). Dato descriptivo local para revisión.",
                        null,
                        null));
            }
        }

        return out;
    }

    // -------------------- INTERNAL HELPERS --------------------

    public static BigDecimal computeSafeDeltaPercent(long deltaMinor, long baseDenominatorMinor) {
        if (baseDenominatorMinor <= 0L) return null;
        return BigDecimal.valueOf(deltaMinor)
                .multiply(new BigDecimal("100"))
                .divide(BigDecimal.valueOf(baseDenominatorMinor), 1, RoundingMode.HALF_UP);
    }

    private static boolean isEligibleBaseExpense(Transaction t, String baseCurrencyCode) {
        if (t == null) return false;
        if (!Transaction.TYPE_EXPENSE.equalsIgnoreCase(t.type)) return false;
        if (baseCurrencyCode != null && !baseCurrencyCode.isEmpty()) {
            if (t.baseCurrencyCode == null || !baseCurrencyCode.equalsIgnoreCase(t.baseCurrencyCode)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isBroadCategory(String cat) {
        String c = cat.trim().toLowerCase(Locale.getDefault());
        return c.equals("general") || c.equals("compras") || c.equals("otros") || c.equals("sin categoría");
    }

    private static boolean isGenericDescription(String norm) {
        return norm.equals("gasto general") || norm.equals("ingreso general")
                || norm.equals("sin concepto") || norm.equals("compra") || norm.equals("gasto");
    }

    private static int parseDaySafe(String dd) {
        try {
            return Math.max(1, Math.min(31, Integer.parseInt(dd)));
        } catch (Exception e) {
            return 1;
        }
    }
}
