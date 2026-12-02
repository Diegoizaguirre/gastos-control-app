package com.controlgastos.argon;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Suite de pruebas unitarias para la Fase 3 (v1.6.0):
 * - 3.1 Presupuestos por categoría y general (gasto diario disponible, sobregasto explícito, alertas 80/100 sin duplicados)
 * - 3.2 Análisis: tasa de ahorro, tendencia mensual (3/6/12M), evolución de saldo, comparativa mes anterior y monedas sin tasa
 * - 3.3 Movimientos: búsqueda, filtros multicriterio y ordenamiento
 * - 3.4 Exportación CSV UTF-8 segura (RFC 4180 + mitigación de inyección de fórmulas)
 */
public class Phase3TestSuite {

    private static int passed = 0;
    private static int failed = 0;

    private static void assertEquals(String label, Object expected, Object actual) {
        boolean eq = (expected == null && actual == null) || (expected != null && expected.equals(actual));
        if (eq) {
            passed++;
            System.out.println("  [PASS] " + label + " -> " + actual);
        } else {
            failed++;
            System.out.println("  [FAIL] " + label + " | esperado=" + expected + " | actual=" + actual);
        }
    }

    private static void assertTrue(String label, boolean cond) {
        if (cond) {
            passed++;
            System.out.println("  [PASS] " + label);
        } else {
            failed++;
            System.out.println("  [FAIL] " + label);
        }
    }

    private static Transaction mkTx(long id, String uuid, String type, Long acctId, String cat, String desc,
                                    long origMinor, String cur, long baseMinor, String date, String month, String src) {
        Transaction t = new Transaction(
                uuid, type, acctId, null, null,
                origMinor, cur, 2,
                baseMinor, "GTQ", 2,
                "1", cat, desc, date, month, 0, src, null);
        t.id = id;
        return t;
    }

    public static void main(String[] args) {
        System.out.println("=== EJECUTANDO SUITE DE PRUEBAS UNITARIAS FASE 3 (v1.6.0) ===");

        // 3.1 Presupuestos, días restantes, gasto diario disponible y alertas sin duplicados
        System.out.println("\n--- 3.1 Presupuestos por Categoría y General ---");
        assertEquals("Días restantes en dic 2026 desde 2026-12-01 (incl. hoy)", 31,
                BudgetAnalyticsUtils.computeRemainingDaysIncludingToday("2026-12-01", "2026-12"));
        assertEquals("Último día del mes (2026-12-31) cuenta como 1 día restante", 1,
                BudgetAnalyticsUtils.computeRemainingDaysIncludingToday("2026-12-31", "2026-12"));
        assertEquals("Mes pasado devuelve 0 días restantes", 0,
                BudgetAnalyticsUtils.computeRemainingDaysIncludingToday("2026-12-10", "2026-11"));
        assertEquals("Febrero bisiesto futuro (2028-02) tiene 29 días", 29,
                BudgetAnalyticsUtils.computeRemainingDaysIncludingToday("2026-12-01", "2028-02"));

        BudgetAnalyticsUtils.BudgetStatus stNormal = BudgetAnalyticsUtils.computeBudgetStatus("Alimentación", 100000L, 40000L, 10);
        assertEquals("Restante normal Q600.00", 60000L, stNormal.remainingMinor);
        assertEquals("Porcentaje consumido 40.0%", new BigDecimal("40.0"), stNormal.percentUsed);
        assertEquals("Gasto diario disponible Q60.00/día", 6000L, stNormal.dailyAvailableMinor);
        assertTrue("No está en sobregasto", !stNormal.isOverBudget);

        BudgetAnalyticsUtils.BudgetStatus stOver = BudgetAnalyticsUtils.computeBudgetStatus("Compras", 50000L, 65000L, 10);
        assertTrue("Sobregasto detectado", stOver.isOverBudget);
        assertEquals("Restante negativo explícito (-Q150.00, nunca oculto)", -15000L, stOver.remainingMinor);
        assertEquals("Monto de sobregasto Q150.00", 15000L, stOver.overBudgetMinor);
        assertEquals("Disponible diario en sobregasto es 0", 0L, stOver.dailyAvailableMinor);

        // Alert deduplication 80% / 100%
        BudgetAnalyticsUtils.BudgetStatus st80 = BudgetAnalyticsUtils.computeBudgetStatus("Transporte", 100000L, 82000L, 10);
        assertEquals("Dispara alerta 80% la primera vez en el mes", 80,
                BudgetAnalyticsUtils.determineBudgetAlertLevelToFire(st80, true, true, "", "", "2026-12"));
        assertEquals("NO duplica alerta 80% si ya se envió en 2026-12", 0,
                BudgetAnalyticsUtils.determineBudgetAlertLevelToFire(st80, true, true, "2026-12", "", "2026-12"));
        assertEquals("Dispara alerta 100% aunque 80% ya se envió", 100,
                BudgetAnalyticsUtils.determineBudgetAlertLevelToFire(stOver, true, true, "2026-12", "", "2026-12"));
        assertEquals("NO duplica alerta 100% en el mismo mes", 0,
                BudgetAnalyticsUtils.determineBudgetAlertLevelToFire(stOver, true, true, "2026-12", "2026-12", "2026-12"));
        assertEquals("Nuevo mes vuelve a habilitar alerta 100%", 100,
                BudgetAnalyticsUtils.determineBudgetAlertLevelToFire(stOver, true, true, "2026-12", "2026-12", "2027-01"));

        // Overview: excludes INCOME and TRANSFER legs; sums subcategories under parent; separates unbudgeted
        List<Transaction> budgetTxs = Arrays.asList(
                mkTx(1, "u1", Transaction.TYPE_EXPENSE, 1L, "Alimentación", "Super", 30000L, "GTQ", 30000L, "2026-12-02", "2026-12", Transaction.SOURCE_MANUAL),
                mkTx(2, "u2", Transaction.TYPE_EXPENSE, 1L, "Alimentación / Cafetería", "Café", 10000L, "GTQ", 10000L, "2026-12-03", "2026-12", Transaction.SOURCE_WALLET),
                mkTx(3, "u3", Transaction.TYPE_EXPENSE, 1L, "Entretenimiento", "Cine", 20000L, "GTQ", 20000L, "2026-12-04", "2026-12", Transaction.SOURCE_MANUAL),
                mkTx(4, "u4", Transaction.TYPE_INCOME, 1L, "Alimentación", "Reembolso ingreso", 15000L, "GTQ", 15000L, "2026-12-05", "2026-12", Transaction.SOURCE_MANUAL),
                mkTx(5, "u5", Transaction.TYPE_TRANSFER_OUT, 1L, "Transferencia", "Ahorro", 50000L, "GTQ", 50000L, "2026-12-05", "2026-12", Transaction.SOURCE_MANUAL)
        );
        List<CategoryBudgetItem> catBudgets = Arrays.asList(
                new CategoryBudgetItem(1, "b1", "Alimentación", null, 50000L, "GTQ", 2, true, true, "", "", 1)
        );
        BudgetAnalyticsUtils.BudgetOverview overview = BudgetAnalyticsUtils.computeBudgetOverview(
                "2026-12", "2026-12-10", 100000L, catBudgets, budgetTxs);
        assertEquals("Gasto total excluye ingreso y transferencia (Q600.00)", 60000L, overview.totalExpenseMinor);
        assertEquals("Categoría Alimentación suma padre + subcategoría (Q400.00)", 40000L, overview.categoryStatuses.get(0).spentMinor);
        assertEquals("Gasto no presupuestado (Entretenimiento = Q200.00)", 20000L, overview.unbudgetedSpentMinor);

        // 3.2 Análisis: Tasa de ahorro, tendencia mensual, evolución de saldo y comparativa
        System.out.println("\n--- 3.2 Análisis Financiero y Tendencias ---");
        assertEquals("Tasa de ahorro normal (1000 - 750)/1000 = 25.0%", new BigDecimal("25.0"),
                BudgetAnalyticsUtils.computeSavingsRatePercent(100000L, 75000L));
        assertEquals("Tasa de ahorro con ingresos = 0 devuelve null (No disponible)", null,
                BudgetAnalyticsUtils.computeSavingsRatePercent(0L, 50000L));
        assertEquals("Tasa de ahorro negativa en déficit (-20.0%)", new BigDecimal("-20.0"),
                BudgetAnalyticsUtils.computeSavingsRatePercent(100000L, 120000L));

        List<Transaction> trendTxs = Arrays.asList(
                mkTx(10, "t10", Transaction.TYPE_INCOME, 1L, "Salario", "Nomina Nov", 500000L, "GTQ", 500000L, "2026-11-01", "2026-11", Transaction.SOURCE_MANUAL),
                mkTx(11, "t11", Transaction.TYPE_EXPENSE, 1L, "Vivienda", "Renta Nov", 200000L, "GTQ", 200000L, "2026-11-05", "2026-11", Transaction.SOURCE_MANUAL),
                mkTx(12, "t12", Transaction.TYPE_INCOME, 1L, "Salario", "Nomina Dic", 500000L, "GTQ", 500000L, "2026-12-01", "2026-12", Transaction.SOURCE_MANUAL),
                mkTx(13, "t13", Transaction.TYPE_EXPENSE, 1L, "Vivienda", "Renta Dic", 250000L, "GTQ", 250000L, "2026-12-05", "2026-12", Transaction.SOURCE_MANUAL),
                mkTx(14, "t14", Transaction.TYPE_TRANSFER_OUT, 1L, "Transferencia", "Propia", 100000L, "GTQ", 100000L, "2026-12-06", "2026-12", Transaction.SOURCE_MANUAL)
        );
        List<BudgetAnalyticsUtils.MonthlyTrendPoint> trend3m = BudgetAnalyticsUtils.computeMonthlyTrend("2026-12", 3, 100000L, trendTxs);
        assertEquals("Ventana 3M genera 3 puntos", 3, trend3m.size());
        assertEquals("Mes 1 (2026-10) sin movimientos conserva saldo inicial Q1,000.00", 100000L, trend3m.get(0).cumulativeFlowMinor);
        assertEquals("Mes 2 (2026-11) ahorro +Q3,000 -> acumulado Q4,000.00", 400000L, trend3m.get(1).cumulativeFlowMinor);
        assertEquals("Mes 3 (2026-12) ahorro +Q2,500 -> acumulado Q6,500.00", 650000L, trend3m.get(2).cumulativeFlowMinor);

        BudgetAnalyticsUtils.MonthComparison cmp = BudgetAnalyticsUtils.computeMonthComparison("2026-12", trendTxs);
        assertEquals("Variación gasto Dic vs Nov (+Q500.00)", 50000L, cmp.expenseDeltaMinor);
        assertEquals("Variación porcentual gasto (+25.0%)", new BigDecimal("25.0"), cmp.expenseDeltaPercent);
        BudgetAnalyticsUtils.MonthComparison cmpZero = BudgetAnalyticsUtils.computeMonthComparison("2026-11", trendTxs);
        assertEquals("Comparativa contra mes sin gastos (Oct=0) devuelve porcentaje null", null, cmpZero.expenseDeltaPercent);

        // Unconverted currency accounts separated cleanly
        AccountItem usdAcct = new AccountItem();
        usdAcct.id = 2L; usdAcct.name = "Ahorro USD"; usdAcct.type = AccountItem.TYPE_SAVINGS; usdAcct.currencyCode = "USD"; usdAcct.isArchived = 0;
        Map<Long, Long> bals = new HashMap<>();
        bals.put(2L, 25000L);
        Map<String, Long> unconv = BudgetAnalyticsUtils.computeUnconvertedAccountBalancesByCurrency(
                Arrays.asList(usdAcct), bals, "GTQ", new HashMap<String, BigDecimal>());
        assertEquals("Saldo USD sin tasa válida se reporta separado ($250.00)", Long.valueOf(25000L), unconv.get("USD"));

        // 3.3 Búsqueda, Filtros y Ordenamiento
        System.out.println("\n--- 3.3 Búsqueda, Filtros y Ordenamiento de Movimientos ---");
        TransactionFilterUtils.FilterCriteria fc = new TransactionFilterUtils.FilterCriteria();
        fc.monthYear = "2026-12";
        fc.type = Transaction.TYPE_EXPENSE;
        fc.searchQuery = "café";
        List<Transaction> filtered = TransactionFilterUtils.filterAndSort(budgetTxs, fc);
        assertEquals("Búsqueda 'café' devuelve exactamente 1 gasto", 1, filtered.size());
        assertEquals("Coincide transacción u2", "u2", filtered.get(0).uuid);

        TransactionFilterUtils.FilterCriteria fcSort = new TransactionFilterUtils.FilterCriteria();
        fcSort.type = Transaction.TYPE_EXPENSE;
        fcSort.sortBy = TransactionFilterUtils.SORT_AMOUNT_DESC;
        List<Transaction> sorted = TransactionFilterUtils.filterAndSort(budgetTxs, fcSort);
        assertEquals("Orden mayor monto primero devuelve Q300.00 (u1)", "u1", sorted.get(0).uuid);
        assertEquals("Último en orden mayor monto es Q100.00 (u2)", "u2", sorted.get(sorted.size() - 1).uuid);

        // 3.4 Exportación CSV UTF-8 segura y mitigación de inyección de fórmulas
        System.out.println("\n--- 3.4 Exportación CSV UTF-8 y Mitigación de Inyección de Fórmulas ---");
        Map<Long, String> acctNames = new HashMap<>();
        acctNames.put(1L, "Cuenta, \"Principal\"");
        List<Transaction> csvTxs = Arrays.asList(
                mkTx(99, "uuid-csv-1", Transaction.TYPE_EXPENSE, 1L, "Alimentación", "=SUM(A1:A2)", 12550L, "GTQ", 12550L, "2026-12-01 14:30:00", "2026-12", Transaction.SOURCE_MANUAL),
                mkTx(100, "uuid-csv-2", Transaction.TYPE_EXPENSE, 1L, "+Compras", "@CMD|test", 5000L, "GTQ", 5000L, "2026-12-02", "2026-12", Transaction.SOURCE_WALLET)
        );
        String csv = CsvExportUtils.exportTransactionsToCsv(csvTxs, acctNames, true);
        assertTrue("CSV incluye BOM UTF-8 cuando se solicita", csv.startsWith(CsvExportUtils.UTF8_BOM));
        assertTrue("CSV incluye cabecera estable exacta", csv.contains(CsvExportUtils.CSV_HEADER));
        assertTrue("Fecha normalizada a ISO yyyy-MM-dd", csv.contains(",2026-12-01,"));
        assertTrue("Escape RFC 4180 para comas y comillas en cuenta", csv.contains("\"Cuenta, \"\"Principal\"\"\""));
        assertTrue("Mitiga fórmula '=SUM(A1:A2)' prefijando apóstrofo", csv.contains("'=SUM(A1:A2)"));
        assertTrue("Mitiga fórmula '+Compras' prefijando apóstrofo", csv.contains("'+Compras"));
        assertTrue("Mitiga fórmula '@CMD|test' prefijando apóstrofo", csv.contains("'@CMD|test"));
        assertTrue("Montos numéricos permanecen sin apóstrofo", csv.contains(",125.50,GTQ,125.50,GTQ,1,"));

        System.out.println("=============================================================");
        System.out.println("RESULTADO FASE 3: " + passed + " pruebas exitosas, " + failed + " fallidas.");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
