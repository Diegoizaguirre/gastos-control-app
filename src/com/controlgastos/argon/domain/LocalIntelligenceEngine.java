package com.controlgastos.argon.domain;

import com.controlgastos.argon.FinancialPlanningUtils;
import com.controlgastos.argon.FixedTransaction;
import com.controlgastos.argon.LocalAnalyticsEngine;
import com.controlgastos.argon.MoneyUtils;
import com.controlgastos.argon.Transaction;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure-Java 100% offline Local Financial Intelligence Engine (Phase 10 — v3.0.0).
 *
 * Principles:
 * - Strictly local, deterministic, explainable math (zero cloud AI, zero INTERNET).
 * - Always displays uncertainty ranges and explicit assumptions.
 * - Never presents habits or spending metrics as a credit score or financial advice.
 */
public final class LocalIntelligenceEngine {

    public static final String SETTING_INTELLIGENCE_ENABLED = "local_intelligence_enabled";
    public static final int MIN_DAYS_LOW_UNCERTAINTY = 14;

    private LocalIntelligenceEngine() {}

    // -------------------- 10.1 EXPLAINABLE CASH-FLOW FORECAST WITH UNCERTAINTY --------------------

    public static final class ExplainableForecast {
        public final int horizonDays;
        public final long confirmedEndingMinor;
        public final long expectedVariableSpendMinor;
        public final long expectedEndingMinor;
        public final long conservativeEndingMinor; // pessimistic bound (higher variable spend)
        public final long optimisticEndingMinor;   // optimistic bound (lower variable spend)
        public final long uncertaintyMarginMinor;
        public final int observedVariableDays;
        public final boolean highUncertainty;
        public final List<String> explanations;

        public ExplainableForecast(
                int horizonDays,
                long confirmedEndingMinor,
                long expectedVariableSpendMinor,
                long expectedEndingMinor,
                long conservativeEndingMinor,
                long optimisticEndingMinor,
                long uncertaintyMarginMinor,
                int observedVariableDays,
                boolean highUncertainty,
                List<String> explanations) {
            this.horizonDays = horizonDays;
            this.confirmedEndingMinor = confirmedEndingMinor;
            this.expectedVariableSpendMinor = expectedVariableSpendMinor;
            this.expectedEndingMinor = expectedEndingMinor;
            this.conservativeEndingMinor = conservativeEndingMinor;
            this.optimisticEndingMinor = optimisticEndingMinor;
            this.uncertaintyMarginMinor = uncertaintyMarginMinor;
            this.observedVariableDays = observedVariableDays;
            this.highUncertainty = highUncertainty;
            this.explanations = Collections.unmodifiableList(explanations);
        }
    }

    /**
     * Combines confirmed scheduled cash-flow projection with observed 30-day VARIABLE spending
     * (strictly excluding `isFixed == 1` to avoid double-counting scheduled recurring bills)
     * and computes an explicit confidence/uncertainty band (`conservative` .. `optimistic`).
     */
    public static ExplainableForecast computeExplainableCashFlowForecast(
            String todayIso,
            int horizonDays,
            String activeBaseCurrency,
            FinancialPlanningUtils.ProjectionResult confirmedProjection,
            List<Transaction> allTransactions) {

        int safeHorizon = Math.max(1, horizonDays);
        long confirmedEnd = confirmedProjection != null ? confirmedProjection.endingBalanceMinor : 0L;

        // Isolate non-fixed historical expenses over the last 30 days to avoid double-counting fixed commitments
        List<Transaction> variableOnly = new ArrayList<>();
        if (allTransactions != null) {
            for (Transaction t : allTransactions) {
                if (t == null) continue;
                if (t.isFixed == 1) continue;
                if (!Transaction.TYPE_EXPENSE.equals(t.type)) continue;
                variableOnly.add(t);
            }
        }

        String start30 = LocalAnalyticsEngine.shiftDateIso(todayIso, -29);
        LocalAnalyticsEngine.DailyExpenseStats varStats = LocalAnalyticsEngine.computeDailyExpenseStats(
                start30, todayIso, activeBaseCurrency, variableOnly);

        // Daily variable baseline uses mean (including zero-spend days), uncertainty scaled by sqrt(horizon) * sigma
        long dailyMean = Math.max(0L, varStats.meanDailyMinor);
        long dailySigma = Math.max(0L, varStats.stdDevPopulationMinor);

        long expectedVarSpend = safeMultiply(dailyMean, safeHorizon);
        // Statistical uncertainty margin: sigma * sqrt(horizon) capped at 100% of expectedVarSpend + 1 day sigma
        double sqrtH = Math.sqrt(safeHorizon);
        long rawMargin = Math.round(dailySigma * sqrtH);
        if (varStats.activeSpendDays < 5) {
            // Widen uncertainty transparently when historical sample is sparse
            rawMargin = Math.max(rawMargin, expectedVarSpend / 2L);
        }
        long margin = Math.max(0L, rawMargin);

        long expectedEnd = MoneyUtils.safeSubtract(confirmedEnd, expectedVarSpend);
        long conservativeEnd = MoneyUtils.safeSubtract(expectedEnd, margin);
        long optimisticVarSpend = Math.max(0L, MoneyUtils.safeSubtract(expectedVarSpend, margin));
        long optimisticEnd = MoneyUtils.safeSubtract(confirmedEnd, optimisticVarSpend);

        boolean highUnc = varStats.activeSpendDays < MIN_DAYS_LOW_UNCERTAINTY || (expectedVarSpend > 0 && margin * 2 > expectedVarSpend);

        List<String> notes = new ArrayList<>();
        notes.add("Base confirmada (" + safeHorizon + "d): saldo proyectado tras ingresos/gastos fijos, recordatorios y tarjetas.");
        notes.add("Gasto variable estimado: promedio diario de últimos 30 días sin fijos (" + varStats.activeSpendDays + " días con gasto variable) × " + safeHorizon + " días.");
        notes.add("Banda de incertidumbre (±σ·√N): refleja variabilidad real de tus gastos variables; mayor dispersión implica rango más amplio.");
        if (highUnc) {
            notes.add("Incertidumbre alta: historial variable limitado o muy irregular; interpreta el rango como referencia orientativa.");
        }
        notes.add("Cálculo 100% local en tu dispositivo. Es una proyección estadística descriptiva, nunca un puntaje crediticio ni asesoría financiera.");

        return new ExplainableForecast(
                safeHorizon,
                confirmedEnd,
                expectedVarSpend,
                expectedEnd,
                conservativeEnd,
                optimisticEnd,
                margin,
                varStats.activeSpendDays,
                highUnc,
                notes
        );
    }

    // -------------------- 10.2 LOCAL SUBSCRIPTION & RECURRENCE DETECTION --------------------

    public static final class DetectedRecurrence {
        public final String displayName;
        public final String category;
        public final String cadenceLabel; // Semanal, Quincenal, Mensual, Anual
        public final int averageIntervalDays;
        public final int occurrencesCount;
        public final long averageAmountMinor;
        public final long estimatedMonthlyMinor;
        public final long estimatedAnnualMinor;
        public final String currencyCode;
        public final int currencyScale;
        public final String lastDateIso;
        public final String nextEstimatedDateIso;
        public final String confidenceLabel; // Alta / Media
        public final boolean alreadyTrackedAsFixed;

        public DetectedRecurrence(
                String displayName, String category, String cadenceLabel,
                int averageIntervalDays, int occurrencesCount,
                long averageAmountMinor, long estimatedMonthlyMinor, long estimatedAnnualMinor,
                String currencyCode, int currencyScale,
                String lastDateIso, String nextEstimatedDateIso,
                String confidenceLabel, boolean alreadyTrackedAsFixed) {
            this.displayName = displayName;
            this.category = category;
            this.cadenceLabel = cadenceLabel;
            this.averageIntervalDays = averageIntervalDays;
            this.occurrencesCount = occurrencesCount;
            this.averageAmountMinor = averageAmountMinor;
            this.estimatedMonthlyMinor = estimatedMonthlyMinor;
            this.estimatedAnnualMinor = estimatedAnnualMinor;
            this.currencyCode = currencyCode;
            this.currencyScale = currencyScale;
            this.lastDateIso = lastDateIso;
            this.nextEstimatedDateIso = nextEstimatedDateIso;
            this.confidenceLabel = confidenceLabel;
            this.alreadyTrackedAsFixed = alreadyTrackedAsFixed;
        }
    }

    /**
     * Detects probable recurring payments and subscriptions purely from local transaction history.
     */
    public static List<DetectedRecurrence> detectSubscriptionsAndRecurrences(
            String activeBaseCurrency,
            List<Transaction> allTransactions,
            List<FixedTransaction> existingFixed) {

        if (allTransactions == null || allTransactions.isEmpty()) {
            return Collections.emptyList();
        }

        // Index existing fixed titles for dedup notice
        List<String> fixedNormNames = new ArrayList<>();
        if (existingFixed != null) {
            for (FixedTransaction ft : existingFixed) {
                if (ft != null && ft.title != null && ft.isActive == 1) {
                    fixedNormNames.add(normalizeKey(ft.title));
                }
            }
        }

        Map<String, List<Transaction>> byMerchant = new LinkedHashMap<>();
        for (Transaction t : allTransactions) {
            if (t == null || !Transaction.TYPE_EXPENSE.equals(t.type)) continue;
            if (activeBaseCurrency != null && !activeBaseCurrency.isEmpty()
                    && !activeBaseCurrency.equalsIgnoreCase(t.baseCurrencyCode)) {
                continue;
            }
            String key = normalizeKey(t.description);
            if (key.length() < 3 || "gasto general".equals(key) || "sin concepto".equals(key)) continue;
            List<Transaction> bucket = byMerchant.get(key);
            if (bucket == null) {
                bucket = new ArrayList<>();
                byMerchant.put(key, bucket);
            }
            bucket.add(t);
        }

        List<DetectedRecurrence> detected = new ArrayList<>();
        for (Map.Entry<String, List<Transaction>> entry : byMerchant.entrySet()) {
            List<Transaction> list = entry.getValue();
            if (list.size() < 2) continue;

            // Sort chronologically ascending by ISO date
            Collections.sort(list, new Comparator<Transaction>() {
                @Override
                public int compare(Transaction a, Transaction b) {
                    String da = extractDateIso(a.date);
                    String db = extractDateIso(b.date);
                    return da.compareTo(db);
                }
            });

            // Collapse same-day entries and compute day gaps + amount consistency
            List<Transaction> distinctDayTxs = new ArrayList<>();
            String prevDay = "";
            for (Transaction t : list) {
                String d = extractDateIso(t.date);
                if (d.length() == 10 && !d.equals(prevDay)) {
                    distinctDayTxs.add(t);
                    prevDay = d;
                }
            }
            if (distinctDayTxs.size() < 2) continue;

            long sumAmt = 0L;
            long minAmt = Long.MAX_VALUE;
            long maxAmt = Long.MIN_VALUE;
            for (Transaction t : distinctDayTxs) {
                sumAmt = MoneyUtils.safeAdd(sumAmt, t.baseAmountMinor);
                if (t.baseAmountMinor < minAmt) minAmt = t.baseAmountMinor;
                if (t.baseAmountMinor > maxAmt) maxAmt = t.baseAmountMinor;
            }
            long avgAmt = sumAmt / distinctDayTxs.size();
            if (avgAmt <= 0) continue;

            // Require amount stability within +-20% of average
            if ((maxAmt - minAmt) * 100L > avgAmt * 40L) continue;

            int gapCount = distinctDayTxs.size() - 1;
            int totalGapDays = 0;
            List<Integer> gaps = new ArrayList<>(gapCount);
            for (int i = 1; i < distinctDayTxs.size(); i++) {
                int diff = daysBetweenIso(
                        extractDateIso(distinctDayTxs.get(i - 1).date),
                        extractDateIso(distinctDayTxs.get(i).date));
                if (diff <= 0) continue;
                gaps.add(diff);
                totalGapDays += diff;
            }
            if (gaps.isEmpty()) continue;
            int avgGap = Math.round((float) totalGapDays / gaps.size());

            // Classify cadence
            String cadence = null;
            int expectedPeriod = 0;
            long estMonthly = 0L;
            long estAnnual = 0L;
            if (avgGap >= 5 && avgGap <= 9) {
                cadence = "Semanal";
                expectedPeriod = 7;
                estMonthly = Math.round(avgAmt * (52.0 / 12.0));
                estAnnual = safeMultiply(avgAmt, 52L);
            } else if (avgGap >= 12 && avgGap <= 17) {
                cadence = "Quincenal";
                expectedPeriod = 14;
                estMonthly = Math.round(avgAmt * (26.0 / 12.0));
                estAnnual = safeMultiply(avgAmt, 26L);
            } else if (avgGap >= 25 && avgGap <= 35) {
                cadence = "Mensual";
                expectedPeriod = 30;
                estMonthly = avgAmt;
                estAnnual = safeMultiply(avgAmt, 12L);
            } else if (avgGap >= 350 && avgGap <= 380) {
                cadence = "Anual";
                expectedPeriod = 365;
                estMonthly = avgAmt / 12L;
                estAnnual = avgAmt;
            }
            if (cadence == null) continue;

            // Check interval consistency (every gap reasonably close to expected cadence)
            boolean consistentGaps = true;
            int tolerance = Math.max(3, expectedPeriod / 4);
            for (int g : gaps) {
                if (Math.abs(g - expectedPeriod) > tolerance) {
                    consistentGaps = false;
                    break;
                }
            }
            if (!consistentGaps) continue;

            Transaction latest = distinctDayTxs.get(distinctDayTxs.size() - 1);
            String lastIso = extractDateIso(latest.date);
            String nextIso = LocalAnalyticsEngine.shiftDateIso(lastIso, expectedPeriod);
            String conf = distinctDayTxs.size() >= 3 ? "Alta" : "Media";

            boolean tracked = false;
            String normKey = entry.getKey();
            for (String fn : fixedNormNames) {
                if (fn.equals(normKey) || fn.contains(normKey) || normKey.contains(fn)) {
                    tracked = true;
                    break;
                }
            }

            detected.add(new DetectedRecurrence(
                    latest.description != null ? latest.description.trim() : normKey,
                    latest.category != null ? latest.category : "General",
                    cadence,
                    avgGap,
                    distinctDayTxs.size(),
                    avgAmt,
                    estMonthly,
                    estAnnual,
                    latest.baseCurrencyCode,
                    latest.baseCurrencyScale,
                    lastIso,
                    nextIso,
                    conf,
                    tracked
            ));
        }

        Collections.sort(detected, new Comparator<DetectedRecurrence>() {
            @Override
            public int compare(DetectedRecurrence a, DetectedRecurrence b) {
                return Long.compare(b.estimatedMonthlyMinor, a.estimatedMonthlyMinor);
            }
        });
        return detected;
    }

    // -------------------- 10.3 SMALL EXPENSES ("GASTOS HORMIGA") SUMMARY --------------------

    public static final class SmallExpenseBucket {
        public final String label;
        public final int count;
        public final long totalMinor;

        public SmallExpenseBucket(String label, int count, long totalMinor) {
            this.label = label;
            this.count = count;
            this.totalMinor = totalMinor;
        }
    }

    public static final class SmallExpensesSummary {
        public final String monthYear;
        public final long thresholdMinor;
        public final int smallCount;
        public final long smallTotalMinor;
        public final long monthTotalExpenseMinor;
        public final BigDecimal sharePercent;
        public final long averageTicketMinor;
        public final List<SmallExpenseBucket> topDrivers;

        public SmallExpensesSummary(
                String monthYear, long thresholdMinor, int smallCount,
                long smallTotalMinor, long monthTotalExpenseMinor,
                BigDecimal sharePercent, long averageTicketMinor,
                List<SmallExpenseBucket> topDrivers) {
            this.monthYear = monthYear;
            this.thresholdMinor = thresholdMinor;
            this.smallCount = smallCount;
            this.smallTotalMinor = smallTotalMinor;
            this.monthTotalExpenseMinor = monthTotalExpenseMinor;
            this.sharePercent = sharePercent;
            this.averageTicketMinor = averageTicketMinor;
            this.topDrivers = Collections.unmodifiableList(topDrivers);
        }
    }

    /**
     * Summarizes small-ticket expenses (`<= thresholdMinor`) for the given month neutrally and descriptively.
     */
    public static SmallExpensesSummary analyzeSmallExpenses(
            String monthYear,
            String activeBaseCurrency,
            long thresholdMinor,
            List<Transaction> allTransactions) {

        long safeThresh = Math.max(1L, thresholdMinor);
        int count = 0;
        long smallTotal = 0L;
        long monthTotal = 0L;
        Map<String, long[]> byLabel = new HashMap<>(); // [count, sum]
        Map<String, String> displayNames = new HashMap<>();

        if (allTransactions != null) {
            for (Transaction t : allTransactions) {
                if (t == null || !Transaction.TYPE_EXPENSE.equals(t.type)) continue;
                if (monthYear != null && !monthYear.equals(t.monthYear)) continue;
                if (activeBaseCurrency != null && !activeBaseCurrency.isEmpty()
                        && !activeBaseCurrency.equalsIgnoreCase(t.baseCurrencyCode)) continue;

                monthTotal = MoneyUtils.safeAdd(monthTotal, t.baseAmountMinor);
                if (t.baseAmountMinor > 0 && t.baseAmountMinor <= safeThresh) {
                    count++;
                    smallTotal = MoneyUtils.safeAdd(smallTotal, t.baseAmountMinor);
                    String rawLbl = (t.description != null && !t.description.trim().isEmpty())
                            ? t.description.trim()
                            : (t.category != null ? t.category : "General");
                    String k = normalizeKey(rawLbl);
                    if (!displayNames.containsKey(k)) displayNames.put(k, rawLbl);
                    long[] acc = byLabel.get(k);
                    if (acc == null) {
                        acc = new long[]{0L, 0L};
                        byLabel.put(k, acc);
                    }
                    acc[0]++;
                    acc[1] = MoneyUtils.safeAdd(acc[1], t.baseAmountMinor);
                }
            }
        }

        BigDecimal share = null;
        if (monthTotal > 0L) {
            share = BigDecimal.valueOf(smallTotal)
                    .multiply(new BigDecimal("100"))
                    .divide(BigDecimal.valueOf(monthTotal), 1, RoundingMode.HALF_UP);
        }
        long avgTicket = count > 0 ? (smallTotal / count) : 0L;

        List<SmallExpenseBucket> drivers = new ArrayList<>();
        for (Map.Entry<String, long[]> e : byLabel.entrySet()) {
            drivers.add(new SmallExpenseBucket(
                    displayNames.get(e.getKey()), (int) e.getValue()[0], e.getValue()[1]));
        }
        Collections.sort(drivers, new Comparator<SmallExpenseBucket>() {
            @Override
            public int compare(SmallExpenseBucket a, SmallExpenseBucket b) {
                return Long.compare(b.totalMinor, a.totalMinor);
            }
        });
        if (drivers.size() > 3) {
            drivers = new ArrayList<>(drivers.subList(0, 3));
        }

        return new SmallExpensesSummary(
                monthYear, safeThresh, count, smallTotal, monthTotal, share, avgTicket, drivers);
    }

    public static long defaultSmallExpenseThresholdMinor(int currencyScale) {
        // Default ~50 major units (e.g., Q50.00 / $50.00 at scale 2; 5000 at scale 0 like CLP)
        int s = MoneyUtils.clampScale(currencyScale);
        if (s == 0) return 5000L;
        long factor = 1L;
        for (int i = 0; i < s; i++) factor *= 10L;
        return 50L * factor;
    }

    private static String normalizeKey(String s) {
        if (s == null) return "";
        return s.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private static String extractDateIso(String raw) {
        if (raw == null) return "";
        String t = raw.trim();
        return t.length() >= 10 ? t.substring(0, 10) : t;
    }

    private static long safeMultiply(long a, long b) {
        BigDecimal res = BigDecimal.valueOf(a).multiply(BigDecimal.valueOf(b));
        if (res.compareTo(BigDecimal.valueOf(Long.MAX_VALUE)) > 0) return Long.MAX_VALUE;
        if (res.compareTo(BigDecimal.valueOf(Long.MIN_VALUE)) < 0) return Long.MIN_VALUE;
        return res.longValue();
    }

    private static int daysBetweenIso(String startIso, String endIso) {
        try {
            int[] a = com.controlgastos.argon.RecurrenceCalendarUtils.parseYearMonthDay(startIso);
            int[] b = com.controlgastos.argon.RecurrenceCalendarUtils.parseYearMonthDay(endIso);
            java.util.GregorianCalendar c1 = new java.util.GregorianCalendar(java.util.TimeZone.getTimeZone("UTC"));
            c1.clear();
            c1.set(a[0], a[1] - 1, a[2]);
            java.util.GregorianCalendar c2 = new java.util.GregorianCalendar(java.util.TimeZone.getTimeZone("UTC"));
            c2.clear();
            c2.set(b[0], b[1] - 1, b[2]);
            long diffMs = c2.getTimeInMillis() - c1.getTimeInMillis();
            return (int) Math.round(diffMs / 86_400_000.0);
        } catch (Exception e) {
            return 0;
        }
    }
}
