package com.controlgastos.argon;

import com.controlgastos.argon.domain.LocalIntelligenceEngine;

import java.io.File;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Phase 10 Verification Suite — Local Explainable Forecast with Uncertainty,
 * Recurrence/Subscription Detection, Small Expenses Summary, CSV Import Preview & Deduplication,
 * Home Widget & Offline Guardrails (v3.0.0).
 */
public class Phase10TestSuite {

    private static int passed = 0;
    private static int failed = 0;

    private static void assertTrue(String name, boolean cond) {
        if (cond) {
            passed++;
            System.out.println("  [PASS] " + name);
        } else {
            failed++;
            System.err.println("  [FAIL] " + name);
        }
    }

    private static void assertEquals(String name, Object expected, Object actual) {
        boolean eq = (expected == null && actual == null) || (expected != null && expected.equals(actual));
        if (eq) {
            passed++;
            System.out.println("  [PASS] " + name + " -> " + actual);
        } else {
            failed++;
            System.err.println("  [FAIL] " + name + " | esperado: " + expected + ", obtenido: " + actual);
        }
    }

    public static void main(String[] args) throws Exception {
        System.out.println("=== EJECUTANDO SUITE DE PRUEBAS UNITARIAS FASE 10 (v3.0.0) ===");

        testExplainableCashFlowForecastWithUncertainty();
        testSubscriptionAndRecurrenceDetection();
        testSmallExpensesSummary();
        testCsvImportPreviewAndDeduplication();
        testWidgetAndManifestV3Guardrails();

        System.out.println("=============================================================");
        System.out.println("RESULTADO FASE 10: " + passed + " pruebas exitosas, " + failed + " fallidas.");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static Transaction mkTx(String uuid, String type, long minor, String cat, String desc, String date, int isFixed) {
        return new Transaction(
                uuid, type, 1L, null, null,
                minor, "GTQ", 2, minor, "GTQ", 2, "1",
                cat, desc, date + " 10:00:00", date.substring(0, 7),
                isFixed, Transaction.SOURCE_MANUAL, null
        );
    }

    private static void testExplainableCashFlowForecastWithUncertainty() {
        System.out.println("\n--- 10.1 Predicción Explicable de Flujo de Caja con Incertidumbre ---");

        List<Transaction> txs = new ArrayList<>();
        // 15 variable expense days + 1 huge fixed rent (isFixed=1 must NOT be counted as variable!)
        for (int i = 0; i < 15; i++) {
            String day = LocalAnalyticsEngine.shiftDateIso("2026-12-02", -(i * 2));
            long amt = (i % 2 == 0) ? 10000L : 14000L; // Q100 / Q140
            txs.add(mkTx("v-" + i, Transaction.TYPE_EXPENSE, amt, "Alimentación", "Comida", day, 0));
        }
        txs.add(mkTx("fixed-rent", Transaction.TYPE_EXPENSE, 400000L, "Vivienda", "Alquiler", "2026-12-01", 1));

        FinancialPlanningUtils.ProjectionResult baseProj = FinancialPlanningUtils.computeCashFlowProjection(
                "2026-12-02", 30, 500000L,
                Collections.<FixedTransaction>emptyList(), Collections.<String>emptySet(),
                Collections.<ReminderItem>emptyList(), Collections.<AccountItem>emptyList(),
                Collections.<Long, Long>emptyMap(), Collections.<String, BigDecimal>emptyMap(), 2, null);

        LocalIntelligenceEngine.ExplainableForecast f = LocalIntelligenceEngine.computeExplainableCashFlowForecast(
                "2026-12-02", 30, "GTQ", baseProj, txs);

        assertEquals("Horizonte de predicción es 30 días", 30, f.horizonDays);
        assertEquals("Excluye gasto fijo de la base variable (15 días observados)", 15, f.observedVariableDays);
        assertTrue("Gasto variable esperado positivo sin duplicar alquiler fijo",
                f.expectedVariableSpendMinor > 100000L && f.expectedVariableSpendMinor < 300000L);
        assertTrue("Banda ordenada: conservador <= esperado <= optimista",
                f.conservativeEndingMinor <= f.expectedEndingMinor && f.expectedEndingMinor <= f.optimisticEndingMinor);
        assertTrue("Margen de incertidumbre positivo", f.uncertaintyMarginMinor > 0L);
        assertTrue("Incluye explicaciones transparentes y aclaración de no ser puntaje crediticio",
                f.explanations.size() >= 4 && f.explanations.get(f.explanations.size() - 1).contains("puntaje crediticio"));
    }

    private static void testSubscriptionAndRecurrenceDetection() {
        System.out.println("\n--- 10.2 Detección Local de Suscripciones y Recurrencias ---");

        List<Transaction> txs = new ArrayList<>();
        // Monthly subscription: Spotify (3 hits, 30 days apart, Q49.00)
        txs.add(mkTx("s1", Transaction.TYPE_EXPENSE, 4900L, "Ocio", "Spotify Premium", "2026-09-15", 0));
        txs.add(mkTx("s2", Transaction.TYPE_EXPENSE, 4900L, "Ocio", "Spotify Premium", "2026-10-15", 0));
        txs.add(mkTx("s3", Transaction.TYPE_EXPENSE, 4900L, "Ocio", "Spotify Premium", "2026-11-14", 0));

        // Monthly already tracked as fixed: Internet Fibra
        txs.add(mkTx("i1", Transaction.TYPE_EXPENSE, 35000L, "Servicios", "Internet Fibra", "2026-10-01", 0));
        txs.add(mkTx("i2", Transaction.TYPE_EXPENSE, 35000L, "Servicios", "Internet Fibra", "2026-11-01", 0));
        txs.add(mkTx("i3", Transaction.TYPE_EXPENSE, 35000L, "Servicios", "Internet Fibra", "2026-12-01", 0));

        // Irregular erratic purchases (should NOT be detected as subscription)
        txs.add(mkTx("r1", Transaction.TYPE_EXPENSE, 2000L, "Compras", "Ferretería", "2026-08-01", 0));
        txs.add(mkTx("r2", Transaction.TYPE_EXPENSE, 45000L, "Compras", "Ferretería", "2026-11-28", 0));

        List<FixedTransaction> fixed = new ArrayList<>();
        fixed.add(new FixedTransaction("Internet Fibra", Transaction.TYPE_EXPENSE, 35000L, "GTQ", 2, "Servicios", 1, "2026-09-01"));

        List<LocalIntelligenceEngine.DetectedRecurrence> detected =
                LocalIntelligenceEngine.detectSubscriptionsAndRecurrences("GTQ", txs, fixed);

        assertEquals("Detecta exactamente 2 recurrencias válidas (excluye Ferretería irregular)", 2, detected.size());
        assertEquals("Ordenado por impacto mensual: Internet Fibra primero", "Internet Fibra", detected.get(0).displayName);
        assertTrue("Internet Fibra se marca alreadyTrackedAsFixed=true", detected.get(0).alreadyTrackedAsFixed);
        assertEquals("Spotify Premium detectado como Mensual", "Mensual", detected.get(1).cadenceLabel);
        assertEquals("Spotify Premium confianza Alta (3 ocurrencias)", "Alta", detected.get(1).confidenceLabel);
        assertEquals("Spotify costo anualizado exacto (4900 * 12 = 58800)", 58800L, detected.get(1).estimatedAnnualMinor);
        assertTrue("Spotify NO está marcado aún como fijo", !detected.get(1).alreadyTrackedAsFixed);
    }

    private static void testSmallExpensesSummary() {
        System.out.println("\n--- 10.3 Resumen Descriptivo de Gastos Pequeños ---");

        List<Transaction> txs = new ArrayList<>();
        txs.add(mkTx("m1", Transaction.TYPE_EXPENSE, 2500L, "Alimentación", "Café", "2026-12-01", 0));
        txs.add(mkTx("m2", Transaction.TYPE_EXPENSE, 3000L, "Alimentación", "Café", "2026-12-02", 0));
        txs.add(mkTx("m3", Transaction.TYPE_EXPENSE, 4500L, "Transporte", "Parqueo", "2026-12-02", 0));
        txs.add(mkTx("m4", Transaction.TYPE_EXPENSE, 40000L, "Supermercado", "Despensa", "2026-12-02", 0)); // > 5000

        LocalIntelligenceEngine.SmallExpensesSummary sm = LocalIntelligenceEngine.analyzeSmallExpenses(
                "2026-12", "GTQ", 5000L, txs);

        assertEquals("Detecta 3 gastos <= Q50.00", 3, sm.smallCount);
        assertEquals("Acumulado pequeño exacto (25 + 30 + 45 = Q100.00)", 10000L, sm.smallTotalMinor);
        assertEquals("Total mensual de gastos Q500.00", 50000L, sm.monthTotalExpenseMinor);
        assertEquals("Participación exacta 20.0%", new BigDecimal("20.0"), sm.sharePercent);
        assertEquals("Principal concepto pequeño es Café (Q55.00)", "Café", sm.topDrivers.get(0).label);
        assertEquals("Café total exacto 5500", 5500L, sm.topDrivers.get(0).totalMinor);
    }

    private static void testCsvImportPreviewAndDeduplication() {
        System.out.println("\n--- 10.4 Importación CSV con Vista Previa, OWASP Unescape y Deduplicación ---");

        // 1. Round-trip with Argon's own CsvExportUtils (including formula prefix & quoted comma)
        List<Transaction> existing = new ArrayList<>();
        Transaction txExisting = mkTx("uuid-exist-001", Transaction.TYPE_EXPENSE, 12550L, "Alimentación", "Panadería, Central", "2026-12-01", 0);
        existing.add(txExisting);

        List<Transaction> exportedSource = new ArrayList<>();
        exportedSource.add(txExisting); // exact UUID duplicate
        exportedSource.add(mkTx("uuid-new-002", Transaction.TYPE_EXPENSE, 12550L, "Alimentación", "Panadería, Central", "2026-12-01", 0)); // probable duplicate
        exportedSource.add(mkTx("uuid-new-003", Transaction.TYPE_INCOME, 350000L, "Salario", "=Bono Anual", "2026-12-02", 0)); // valid new with formula char

        Map<Long, String> acctNames = new HashMap<>();
        acctNames.put(1L, "Banco Principal");
        String csv = CsvExportUtils.exportTransactionsToCsv(exportedSource, acctNames, true);

        Set<String> existingUuids = new HashSet<>();
        existingUuids.add("uuid-exist-001");
        Map<String, Long> acctByLower = new HashMap<>();
        acctByLower.put("banco principal", 1L);

        CsvImportUtils.CsvImportPlan plan = CsvImportUtils.prepareImportPlan(
                csv, MoneyUtils.DecimalConvention.DOT_DECIMAL, "GTQ", 2, 1L,
                acctByLower, existingUuids, existing);

        assertEquals("Total filas de datos leídas = 3", 3, plan.totalDataRows);
        assertEquals("Detecta exactamente 1 duplicado exacto por UUID", 1, plan.exactUuidDuplicateCount);
        assertEquals("Detecta exactamente 1 posible duplicado por firma", 1, plan.probableDuplicateTransactions.size());
        assertEquals("Prepara exactamente 1 movimiento nuevo válido", 1, plan.validNewTransactions.size());
        assertEquals("Revierte prefijo anti-fórmula OWASP ('=Bono Anual -> =Bono Anual)",
                "=Bono Anual", plan.validNewTransactions.get(0).description);
        assertEquals("Importe exacto importado 350000", 350000L, plan.validNewTransactions.get(0).originalAmountMinor);
        assertEquals("Sin errores de validación", 0, plan.rowErrors.size());

        // 2. Generic CSV with Spanish headers, comma decimals, and 1 malformed row
        String genericCsv = "fecha,tipo,categoria,concepto,monto\n"
                + "2026-12-02,GASTO,Café,Latte,\"45,50\"\n"
                + "fecha-mala,GASTO,Otros,Error,10\n";
        CsvImportUtils.CsvImportPlan genPlan = CsvImportUtils.prepareImportPlan(
                genericCsv, MoneyUtils.DecimalConvention.COMMA_DECIMAL, "GTQ", 2, 1L,
                acctByLower, Collections.<String>emptySet(), Collections.<Transaction>emptyList());
        assertEquals("CSV genérico importa 1 fila válida", 1, genPlan.validNewTransactions.size());
        assertEquals("CSV genérico parsea 45,50 -> 4550 minor", 4550L, genPlan.validNewTransactions.get(0).originalAmountMinor);
        assertEquals("CSV genérico reporta exactamente 1 error de fila", 1, genPlan.rowErrors.size());
    }

    private static void testWidgetAndManifestV3Guardrails() throws Exception {
        System.out.println("\n--- 10.5 Widget de Pantalla de Inicio y Reglas Offline v3.0.0 ---");
        String manifest = new String(Files.readAllBytes(new File("AndroidManifest.xml").toPath()), StandardCharsets.UTF_8);
        java.util.regex.Matcher vcMatcher = java.util.regex.Pattern
                .compile("android:versionCode=\"(\\d+)\"").matcher(manifest);
        int versionCode = vcMatcher.find() ? Integer.parseInt(vcMatcher.group(1)) : 0;
        assertTrue("Manifiesto usa versionCode >= 15 (" + versionCode + ")", versionCode >= 15);
        assertTrue("Manifiesto usa versionName 3.x", manifest.contains("android:versionName=\"3."));
        assertTrue("Widget ArgonSummaryWidgetProvider registrado", manifest.contains("com.controlgastos.argon.ArgonSummaryWidgetProvider"));
        assertTrue("Descriptor XML del widget existe", new File("res/xml/argon_summary_widget_info.xml").isFile());
        assertTrue("Layout del widget existe", new File("res/layout/widget_argon_summary.xml").isFile());
        assertTrue("Fase 10 mantiene cero permiso INTERNET (100% offline)", !manifest.contains("android.permission.INTERNET"));
    }
}
