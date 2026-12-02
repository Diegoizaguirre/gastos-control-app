package com.controlgastos.argon;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Automated Unit Test Suite for Phase 5 Acceptance Criteria (v2.0.0 — Analítica Financiera Local):
 * - Daily mean, median, population σ and sample s including zero-spend days
 * - 7-day and 30-day moving averages (requiring full windows)
 * - Normalized monthly comparison for incomplete months + zero-denominator guards
 * - Tukey IQR (Q3 + 1.5*IQR) unusual expense detection with minimum sample size (10)
 * - Executive summary (top categories, frequent merchants, recurring share, pace)
 * - Explainable local categorization & pattern suggestions with ignore persistence
 */
public class Phase5TestSuite {

    private static int passed = 0;
    private static int failed = 0;

    private static void assertTrue(String name, boolean condition) {
        if (condition) {
            passed++;
            System.out.println("  [PASS] " + name);
        } else {
            failed++;
            System.err.println("  [FAIL] " + name);
        }
    }

    private static void assertEquals(String name, Object expected, Object actual) {
        boolean ok = (expected == null && actual == null) || (expected != null && expected.equals(actual));
        if (ok) {
            passed++;
            System.out.println("  [PASS] " + name + " -> " + actual);
        } else {
            failed++;
            System.err.println("  [FAIL] " + name + " | expected=" + expected + ", actual=" + actual);
        }
    }

    private static Transaction makeTx(String uuid, String type, long baseMinor, String cat, String desc, String dateIso, int isFixed, String source) {
        String my = dateIso.substring(0, 7);
        return new Transaction(uuid, type, 1L, null, null,
                baseMinor, "GTQ", 2, baseMinor, "GTQ", 2, "1",
                cat, desc, dateIso + " 12:00:00", my, isFixed, source, null);
    }

    public static void main(String[] args) {
        System.out.println("\n=== EJECUTANDO SUITE DE PRUEBAS UNITARIAS FASE 5 (v2.0.0) ===");

        testDailyStatsWithZeroDays();
        testMovingAverages7And30();
        testNormalizedMonthlyComparisonAndZeroGuards();
        testTukeyIqrOutlierDetectionAndMinSample();
        testExecutiveSummaryAndExplainableSuggestions();

        System.out.println("=============================================================");
        System.out.println("RESULTADO FASE 5: " + passed + " pruebas exitosas, " + failed + " fallidas.");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void testDailyStatsWithZeroDays() {
        System.out.println("\n--- 5.1 Estadísticas Diarias (días cero incluidos, población σ y muestra s) ---");
        // Synthetic 5-day dataset: [10000, 0, 20000, 0, 30000]
        List<Transaction> txs = new ArrayList<>();
        txs.add(makeTx("d1", Transaction.TYPE_EXPENSE, 10000L, "Alimentación", "Almuerzo", "2026-12-01", 0, "MANUAL"));
        txs.add(makeTx("d3", Transaction.TYPE_EXPENSE, 20000L, "Supermercado", "La Torre", "2026-12-03", 0, "MANUAL"));
        txs.add(makeTx("d5", Transaction.TYPE_EXPENSE, 30000L, "Compras", "Ropa", "2026-12-05", 0, "MANUAL"));
        // Add an income and transfer that MUST be excluded from expense stats
        txs.add(makeTx("inc1", Transaction.TYPE_INCOME, 500000L, "Salario", "Pago", "2026-12-02", 0, "MANUAL"));
        txs.add(makeTx("trf1", Transaction.TYPE_TRANSFER_OUT, 100000L, "Transferencia Propia", "Ahorro", "2026-12-04", 0, "TRANSFER"));

        LocalAnalyticsEngine.DailyExpenseStats st = LocalAnalyticsEngine.computeDailyExpenseStats(
                "2026-12-01", "2026-12-05", "GTQ", txs);

        assertEquals("Total días en intervalo (N=5)", 5, st.totalDays);
        assertEquals("Días sin gasto incluidos (2)", 2, st.zeroSpendDays);
        assertEquals("Días con gasto (3)", 3, st.activeSpendDays);
        assertEquals("Gasto total excluyendo ingresos y transferencias", 60000L, st.totalExpenseMinor);
        assertEquals("Media diaria incluyendo días en 0 (60000/5 = 12000)", 12000L, st.meanDailyMinor);
        assertEquals("Mediana diaria de [0,0,10000,20000,30000] == 10000", 10000L, st.medianDailyMinor);
        assertEquals("Desviación estándar población σ (sqrt(136e6) ≈ 11662)", 11662L, st.stdDevPopulationMinor);
        assertEquals("Desviación estándar muestra s (sqrt(170e6) ≈ 13038)", Long.valueOf(13038L), st.stdDevSampleMinor);
        assertEquals("MA7 es null cuando N < 7 (sin falsa precisión)", null, st.movingAvg7DaysMinor);
        assertEquals("MA30 es null cuando N < 30 (sin falsa precisión)", null, st.movingAvg30DaysMinor);
    }

    private static void testMovingAverages7And30() {
        System.out.println("\n--- 5.2 Medias Móviles de 7 y 30 Días (con días cero) ---");
        String endIso = "2026-12-02";
        String startIso = LocalAnalyticsEngine.shiftDateIso(endIso, -29); // 30 days inclusive
        List<String> dates = LocalAnalyticsEngine.buildDateRangeInclusive(startIso, endIso);
        assertEquals("Rango exacto de 30 días", 30, dates.size());

        List<Transaction> txs = new ArrayList<>();
        // Days 0..22 (23 days): 10000 each -> 230000
        for (int i = 0; i < 23; i++) {
            txs.add(makeTx("m" + i, Transaction.TYPE_EXPENSE, 10000L, "Alimentación", "Café", dates.get(i), 0, "MANUAL"));
        }
        // Last 7 days (23..29): 5 days at 20000, 2 days at 0 -> 100000 total in last 7d
        for (int i = 23; i < 28; i++) {
            txs.add(makeTx("m" + i, Transaction.TYPE_EXPENSE, 20000L, "Alimentación", "Almuerzo", dates.get(i), 0, "MANUAL"));
        }

        LocalAnalyticsEngine.DailyExpenseStats st = LocalAnalyticsEngine.computeDailyExpenseStats(
                startIso, endIso, "GTQ", txs);

        assertEquals("Días en 0 dentro de los 30 días (2)", 2, st.zeroSpendDays);
        assertEquals("Media móvil 7 días (100000/7 ≈ 14286)", Long.valueOf(14286L), st.movingAvg7DaysMinor);
        assertEquals("Media móvil 30 días (330000/30 = 11000)", Long.valueOf(11000L), st.movingAvg30DaysMinor);
    }

    private static void testNormalizedMonthlyComparisonAndZeroGuards() {
        System.out.println("\n--- 5.3 Comparativa Mensual Normalizada y Control de División por Cero ---");
        List<Transaction> txs = new ArrayList<>();
        // Nov 2026 (30 days): Q1,000 in days 1..10, Q2,000 in days 11..30 -> full month Q3,000 (Q100/day)
        txs.add(makeTx("n1", Transaction.TYPE_EXPENSE, 100000L, "Supermercado", "La Torre", "2026-11-05", 0, "MANUAL"));
        txs.add(makeTx("n2", Transaction.TYPE_EXPENSE, 200000L, "Vivienda", "Alquiler", "2026-11-20", 1, "FIXED_RECURRING"));
        // Dec 2026 (today is Dec 10 -> incomplete!): Q1,200 in days 1..10 (Q120/day)
        txs.add(makeTx("c1", Transaction.TYPE_EXPENSE, 120000L, "Supermercado", "La Torre", "2026-12-06", 0, "MANUAL"));

        LocalAnalyticsEngine.NormalizedMonthComparison cmp = LocalAnalyticsEngine.computeNormalizedMonthComparison(
                "2026-12", "2026-12-10", "GTQ", txs);

        assertTrue("Detecta mes actual incompleto (10/31)", cmp.isIncompleteCurrentMonth);
        assertEquals("Días transcurridos mes actual", 10, cmp.elapsedDaysCurrent);
        assertEquals("Ventana comparable mes anterior (10 días)", 10, cmp.comparableDaysPrevious);
        assertEquals("Gasto comparable Nov días 1–10", 100000L, cmp.previousComparableWindowExpenseMinor);
        assertEquals("Variación comparable (+Q200.00)", 20000L, cmp.comparableDeltaMinor);
        assertEquals("Variación porcentual normalizada (+20.0%)", new BigDecimal("20.0"), cmp.comparableDeltaPercent);
        assertEquals("Ritmo diario actual (Q120/día)", 12000L, cmp.currentDailyRateMinor);
        assertEquals("Ritmo diario Nov completo (Q100/día)", 10000L, cmp.previousFullDailyRateMinor);
        assertEquals("Variación ritmo diario (+20.0%)", new BigDecimal("20.0"), cmp.dailyRateDeltaPercent);

        // Zero denominator safety: comparing against a month with 0 expenses
        LocalAnalyticsEngine.NormalizedMonthComparison zeroCmp = LocalAnalyticsEngine.computeNormalizedMonthComparison(
                "2026-10", "2026-10-15", "GTQ", Collections.<Transaction>emptyList());
        assertEquals("Denominador 0 en ventana comparable devuelve null", null, zeroCmp.comparableDeltaPercent);
        assertEquals("Denominador 0 en ritmo diario devuelve null", null, zeroCmp.dailyRateDeltaPercent);
    }

    private static void testTukeyIqrOutlierDetectionAndMinSample() {
        System.out.println("\n--- 5.4 Detección IQR (Q3 + 1.5*IQR) y Muestra Mínima (n >= 10) ---");
        List<Transaction> txs = new ArrayList<>();

        // Category A ("Viajes"): only 9 records including a massive outlier -> MUST report insufficient evidence!
        for (int i = 1; i <= 8; i++) {
            txs.add(makeTx("v" + i, Transaction.TYPE_EXPENSE, 1000L, "Viajes", "Boleto", "2026-11-0" + i, 0, "MANUAL"));
        }
        txs.add(makeTx("v9", Transaction.TYPE_EXPENSE, 500000L, "Viajes", "Vuelo", "2026-11-09", 0, "MANUAL"));

        // Category B ("Alimentación"): 11 records (10 normal around 1000..1300 + 1 clear outlier 5000)
        long[] foodVals = {1000, 1050, 1100, 1100, 1150, 1200, 1200, 1250, 1300, 1150, 5000};
        for (int i = 0; i < foodVals.length; i++) {
            String day = String.format("2026-11-%02d", i + 1);
            txs.add(makeTx("f" + i, Transaction.TYPE_EXPENSE, foodVals[i], "Alimentación", "Restaurante " + i, day, 0, "MANUAL"));
        }

        List<LocalAnalyticsEngine.CategoryIqrReport> reports = LocalAnalyticsEngine.detectUnusualExpensesByCategory(
                "GTQ", txs, LocalAnalyticsEngine.DEFAULT_MIN_IQR_SAMPLE, Collections.<String>emptySet());

        LocalAnalyticsEngine.CategoryIqrReport foodRep = null;
        LocalAnalyticsEngine.CategoryIqrReport travelRep = null;
        for (LocalAnalyticsEngine.CategoryIqrReport r : reports) {
            if ("Alimentación".equals(r.category)) foodRep = r;
            if ("Viajes".equals(r.category)) travelRep = r;
        }

        assertTrue("Reporte de Viajes presente", travelRep != null);
        assertTrue("Viajes (n=9 < 10) marca evidencia insuficiente", !travelRep.hasSufficientEvidence);
        assertEquals("Viajes (n=9) NO genera falsos atípicos", 0, travelRep.unusualExpenses.size());

        assertTrue("Reporte de Alimentación presente", foodRep != null);
        assertTrue("Alimentación (n=11 >= 10) tiene evidencia suficiente", foodRep.hasSufficientEvidence);
        assertEquals("Detecta exactamente 1 gasto inusual (5000)", 1, foodRep.unusualExpenses.size());
        assertEquals("El atípico detectado es f10 (5000)", "f10", foodRep.unusualExpenses.get(0).transaction.uuid);
        // Sorted foodVals (n=11): [1000, 1050, 1100, 1100, 1150, 1150, 1200, 1200, 1250, 1300, 5000]
        // Q1 idx=2.5 -> 1100; Q3 idx=7.5 -> 1225; IQR=125; upperFence = 1225 + 187.5 = 1412.5 -> 1413
        assertEquals("Q1 exacto == 1100", 1100L, foodRep.q1Minor);
        assertEquals("Q3 exacto == 1225", 1225L, foodRep.q3Minor);
        assertEquals("Umbral superior Q3 + 1.5*IQR == 1413", 1413L, foodRep.upperFenceMinor);

        // Ignoring the suggestion key suppresses it
        Set<String> ignored = new HashSet<>();
        ignored.add("IQR:f10");
        List<LocalAnalyticsEngine.CategoryIqrReport> afterIgnore = LocalAnalyticsEngine.detectUnusualExpensesByCategory(
                "GTQ", txs, LocalAnalyticsEngine.DEFAULT_MIN_IQR_SAMPLE, ignored);
        int remainingOutliers = 0;
        for (LocalAnalyticsEngine.CategoryIqrReport r : afterIgnore) {
            if ("Alimentación".equals(r.category)) remainingOutliers = r.unusualExpenses.size();
        }
        assertEquals("Sugerencia IQR ignorada ya no aparece", 0, remainingOutliers);
    }

    private static void testExecutiveSummaryAndExplainableSuggestions() {
        System.out.println("\n--- 5.5 Resumen Ejecutivo y Sugerencias Explicables Locales ---");
        List<Transaction> txs = new ArrayList<>();
        txs.add(makeTx("s1", Transaction.TYPE_EXPENSE, 150000L, "Vivienda", "Alquiler", "2026-12-01", 1, "FIXED_RECURRING"));
        txs.add(makeTx("s2", Transaction.TYPE_EXPENSE, 4500L, "Transporte", "Uber", "2026-12-01", 0, "MANUAL"));
        txs.add(makeTx("s3", Transaction.TYPE_EXPENSE, 5500L, "Transporte", "Uber", "2026-12-02", 0, "MANUAL"));
        // One misclassified Uber in "General" -> should generate explainable recategorization suggestion!
        txs.add(makeTx("s4", Transaction.TYPE_EXPENSE, 4000L, "General", "Uber", "2026-12-02", 0, "MANUAL"));

        LocalAnalyticsEngine.DailyExpenseStats dummy30 = new LocalAnalyticsEngine.DailyExpenseStats(
                "2026-11-03", "2026-12-02", 30, 10, 20, 300000L, 10000L, 8000L, 5000L, 5085L,
                14000L, 10000L, Collections.<LocalAnalyticsEngine.DailyPoint>emptyList());

        LocalAnalyticsEngine.ExecutiveSummary exec = LocalAnalyticsEngine.computeExecutiveSummary(
                "2026-12", "2026-12-02", "GTQ", dummy30, txs);

        assertEquals("Gasto recurrente/fijo exacto (Q1,500)", 150000L, exec.recurringExpenseMinor);
        assertEquals("Gasto variable exacto (Q140)", 14000L, exec.variableExpenseMinor);
        assertTrue("Comercio frecuente 'Uber' detectado con 3 visitas",
                !exec.frequentMerchants.isEmpty() && exec.frequentMerchants.get(0).count == 3);
        assertEquals("Tendencia de ritmo MA7=+40% sobre MA30 -> Acelerando", "Acelerando", exec.paceTrendLabel);

        List<LocalAnalyticsEngine.AnalyticsSuggestion> suggestions = LocalAnalyticsEngine.buildExplainableSuggestions(
                "2026-12", "GTQ", 2, "Q", dummy30,
                Collections.<LocalAnalyticsEngine.CategoryIqrReport>emptyList(),
                txs, Collections.<MerchantRuleItem>emptyList(), Collections.<String>emptySet());

        boolean hasRecatUber = false;
        boolean hasPacePattern = false;
        for (LocalAnalyticsEngine.AnalyticsSuggestion sug : suggestions) {
            if (LocalAnalyticsEngine.AnalyticsSuggestion.TYPE_RECATEGORIZE.equals(sug.type)
                    && "Transporte".equals(sug.suggestedCategory)) {
                hasRecatUber = true;
            }
            if (LocalAnalyticsEngine.AnalyticsSuggestion.TYPE_SPENDING_PATTERN.equals(sug.type)) {
                hasPacePattern = true;
            }
        }
        assertTrue("Genera sugerencia explicable para reclasificar 'Uber' de General -> Transporte", hasRecatUber);
        assertTrue("Genera sugerencia descriptiva de ritmo semanal MA7 vs MA30", hasPacePattern);

        // Verify ignoring both keys suppresses them cleanly
        Set<String> ignored = new HashSet<>();
        ignored.add("RECAT:s4");
        ignored.add("PACE:2026-12");
        List<LocalAnalyticsEngine.AnalyticsSuggestion> afterIgnore = LocalAnalyticsEngine.buildExplainableSuggestions(
                "2026-12", "GTQ", 2, "Q", dummy30,
                Collections.<LocalAnalyticsEngine.CategoryIqrReport>emptyList(),
                txs, Collections.<MerchantRuleItem>emptyList(), ignored);
        assertEquals("Sugerencias ignoradas quedan ocultas", 0, afterIgnore.size());
    }
}
