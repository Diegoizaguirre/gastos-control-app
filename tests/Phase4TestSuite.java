package com.controlgastos.argon;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Suite de pruebas unitarias para Mascota Financiera (FinancialPetCore) y Fase 4 (v1.7.0):
 * - P.1 Mascota financiera: adopción Milo/Luna/Nube, revisión diaria (+1), duplicado mismo día, racha 7d (+3),
 *       cierre mensual elegible (+5) e invalidación si cambia límite/moneda, alimentar (+10 XP), etapas 0/60/180/360,
 *       regla de respaldo merge vs replace.
 * - 4.1 Metas de ahorro: avance, aporte/retiro, prevención de doble conteo de liquidez y aporte periódico requerido.
 * - 4.2 Calendario financiero: estados PAGADO / PENDIENTE / VENCIDO en fijos, recordatorios y tarjetas.
 * - 4.3 Proyección de flujo 30/60/90d: exclusión de recurrencias ya aplicadas, detección de déficit, escenarios What-If.
 */
public class Phase4TestSuite {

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

    public static void main(String[] args) {
        System.out.println("=== EJECUTANDO SUITE DE PRUEBAS: MASCOTA FINANCIERA + FASE 4 (v1.7.0) ===");

        // P.1 FinancialPetCore (reglas exactas de mascota_financiera.patch)
        System.out.println("\n--- P.1 Mascota Financiera (FinancialPetCore) ---");
        FinancialPetCore.State milo = FinancialPetCore.adopt(0, "2026-12", 5000.0, "GTQ");
        assertTrue("Adopción de Milo (especie 0)", milo.adopted() && "Milo".equals(milo.name));
        assertEquals("Etapa inicial Bebé (0)", 0, milo.stage());
        assertEquals("Luna es especie 1", "Luna", FinancialPetCore.adopt(1, "2026-12", 5000.0, "GTQ").name);
        assertEquals("Nube es especie 2", "Nube", FinancialPetCore.adopt(2, "2026-12", 5000.0, "GTQ").name);

        // Revisión diaria: +1 una vez por día, +3 extra el día 7 consecutivo
        FinancialPetCore.ReviewResult r1 = FinancialPetCore.confirmDailyReview(milo, "2026-12-01", "2026-11-30", "2026-12");
        assertTrue("Día 1 otorga recompensa", r1.granted);
        assertEquals("Día 1 da +1 ración", 1, r1.rewardRations);
        FinancialPetCore.ReviewResult r1Dup = FinancialPetCore.confirmDailyReview(milo, "2026-12-01", "2026-11-30", "2026-12");
        assertTrue("Repetir confirmación mismo día NO otorga segunda ración", !r1Dup.granted);

        // Simular días 2..7 consecutivos
        for (int d = 2; d <= 6; d++) {
            String today = String.format("2026-12-%02d", d);
            String yest = String.format("2026-12-%02d", d - 1);
            FinancialPetCore.ReviewResult rd = FinancialPetCore.confirmDailyReview(milo, today, yest, "2026-12");
            assertEquals("Día " + d + " da +1 ración", 1, rd.rewardRations);
        }
        FinancialPetCore.ReviewResult r7 = FinancialPetCore.confirmDailyReview(milo, "2026-12-07", "2026-12-06", "2026-12");
        assertEquals("Día 7 consecutivo da +4 raciones (1 diaria + 3 bonus racha)", 4, r7.rewardRations);
        assertEquals("Inventario acumulado tras 7 días (6*1 + 4 = 10)", 10, milo.food);

        // Alimentar: consume 1 ración, suma +10 XP, evoluciona exactamente en 60 / 180 / 360 XP
        for (int i = 0; i < 5; i++) {
            FinancialPetCore.FeedResult f = FinancialPetCore.feed(milo);
            assertTrue("Alimentación #" + (i + 1) + " exitosa sin evolucionar aún", f.fed && !f.evolved);
        }
        assertEquals("Tras 5 raciones tiene 50 XP (Bebé)", 50, milo.xp);
        FinancialPetCore.FeedResult f6 = FinancialPetCore.feed(milo);
        assertTrue("Alimentación #6 alcanza 60 XP y evoluciona a Joven (1)", f6.fed && f6.evolved && f6.newStage == 1);
        assertEquals("Raciones restantes tras 6 alimentaciones (10 - 6 = 4)", 4, milo.food);

        // Cierre de mes con >= 7 revisiones y gasto dentro del límite -> +5 raciones
        FinancialPetCore.SyncResult closeOk = FinancialPetCore.syncMonth(milo, "2027-01", "GTQ", 5000.0, 4200.0);
        assertTrue("Cierre de mes elegible otorga bonus +5 raciones", closeOk.awardedMonthlyBonus);
        assertEquals("Raciones suben de 4 a 9 tras cierre de mes", 9, milo.food);

        // Si el usuario cambia el límite durante el mes, pierde elegibilidad mensual
        FinancialPetCore.SyncResult changedLim = FinancialPetCore.syncMonth(milo, "2027-01", "GTQ", 9000.0, 0.0);
        assertTrue("Cambiar límite invalida elegibilidad del mes", changedLim.changed && !milo.budgetEligible);
        milo.reviews = 10;
        FinancialPetCore.SyncResult closeInvalid = FinancialPetCore.syncMonth(milo, "2027-02", "GTQ", 9000.0, 1000.0);
        assertTrue("Mes con límite modificado NO otorga bonus de cierre", !closeInvalid.awardedMonthlyBonus);

        // Etapas 180 (Adulto) y 360 (Experto)
        milo.xp = 180;
        assertEquals("180 XP corresponde a etapa Adulto (2)", 2, milo.stage());
        milo.xp = 360;
        assertEquals("360 XP corresponde a etapa Experto (3)", 3, milo.stage());

        // Regla de respaldo: merge conserva mascota local existente; replace adopta la del respaldo
        assertTrue("Merge conserva mascota local si ya existe",
                FinancialPetCore.shouldKeepExistingLocalPetOnRestore(true, "{\"species\":0}"));
        assertTrue("Merge permite importar si no hay mascota local",
                !FinancialPetCore.shouldKeepExistingLocalPetOnRestore(true, ""));
        assertTrue("Reemplazar sí adopta mascota del respaldo",
                !FinancialPetCore.shouldKeepExistingLocalPetOnRestore(false, "{\"species\":0}"));

        // 4.1 Metas de ahorro y prevención de doble asignación
        System.out.println("\n--- 4.1 Metas de Ahorro (Sin Doble Conteo) ---");
        SavingsGoalItem g1 = new SavingsGoalItem(1, "g1", "Fondo emergencia", 100000L, 40000L, "GTQ", 2, "2027-02-01", null, 0, "2026-12-01");
        SavingsGoalItem g2 = new SavingsGoalItem(2, "g2", "Viaje", 50000L, 20000L, "GTQ", 2, "2027-01-01", null, 0, "2026-12-01");
        Map<String, BigDecimal> rates = new HashMap<>();
        rates.put("GTQ", BigDecimal.ONE);
        long unallocated = FinancialPlanningUtils.computeUnallocatedLiquidityMinor(100000L, Arrays.asList(g1, g2), rates, 2);
        assertEquals("Liquidez libre tras asignar Q400 + Q200 de Q1,000 es Q400.00", 40000L, unallocated);
        assertEquals("Avance meta g1 es 40.0%", new BigDecimal("40.0"), g1.getProgressPercent());

        long afterContribute = FinancialPlanningUtils.applyGoalContribution(g1.savedAmountMinor, GoalContributionItem.TYPE_CONTRIBUTE, 15000L);
        assertEquals("Aporte de Q150 sube acumulado a Q550.00", 55000L, afterContribute);
        long afterWithdraw = FinancialPlanningUtils.applyGoalContribution(afterContribute, GoalContributionItem.TYPE_WITHDRAW, 5000L);
        assertEquals("Retiro de Q50 baja acumulado a Q500.00", 50000L, afterWithdraw);

        boolean rejectedOverWithdraw = false;
        try {
            FinancialPlanningUtils.applyGoalContribution(50000L, GoalContributionItem.TYPE_WITHDRAW, 60000L);
        } catch (IllegalArgumentException e) {
            rejectedOverWithdraw = true;
        }
        assertTrue("Rechaza retiro mayor al saldo acumulado en la meta", rejectedOverWithdraw);

        FinancialPlanningUtils.GoalRequirement req = FinancialPlanningUtils.computeGoalRequirement(g1, "2026-12-02");
        assertEquals("Días entre 2026-12-02 y 2027-02-01 == 61", 61, req.daysRemaining);
        assertTrue("Aporte diario y mensual requeridos son positivos", req.requiredDailyMinor > 0 && req.requiredMonthlyMinor > 0);

        // 4.2 Calendario financiero y 4.3 Proyección 30/60/90 días
        System.out.println("\n--- 4.2 Calendario Financiero y 4.3 Proyección 30/60/90 Días ---");
        FixedTransaction fixedSalary = new FixedTransaction("Salario", Transaction.TYPE_INCOME, 300000L, "GTQ", 2, "Salario", 15, "2026-12-01");
        fixedSalary.id = 10L;
        FixedTransaction fixedRent = new FixedTransaction("Renta", Transaction.TYPE_EXPENSE, 250000L, "GTQ", 2, "Vivienda", 5, "2026-12-01");
        fixedRent.id = 11L;
        FixedTransaction fixedAlreadyPaid = new FixedTransaction("Internet", Transaction.TYPE_EXPENSE, 50000L, "GTQ", 2, "Servicios", 3, "2026-12-01");
        fixedAlreadyPaid.id = 12L;

        Set<String> appliedKeys = new HashSet<>();
        appliedKeys.add("12|2026-12"); // Internet dic ya fue aplicado -> NO debe volver a proyectarse en dic

        ReminderItem remOverdue = new ReminderItem();
        remOverdue.id = 20L; remOverdue.title = "Agua"; remOverdue.amountMinor = 20000L; remOverdue.currencyCode = "GTQ"; remOverdue.currencyScale = 2;
        remOverdue.dueDate = "2026-12-01"; remOverdue.isPaid = 0;

        ReminderItem remPaid = new ReminderItem();
        remPaid.id = 21L; remPaid.title = "Luz"; remPaid.amountMinor = 30000L; remPaid.currencyCode = "GTQ"; remPaid.currencyScale = 2;
        remPaid.dueDate = "2026-12-10"; remPaid.isPaid = 1;

        AccountItem card = new AccountItem();
        card.id = 30L; card.name = "Visa"; card.type = AccountItem.TYPE_CREDIT_CARD; card.currencyCode = "GTQ"; card.currencyScale = 2;
        card.paymentDueDay = 20; card.isArchived = 0;
        Map<Long, Long> cardDebts = new HashMap<>();
        cardDebts.put(30L, 100000L);

        List<FinancialPlanningUtils.CalendarEvent> cal = FinancialPlanningUtils.buildCalendarEvents(
                "2026-12-02", "2026-12-01", "2026-12-31",
                Arrays.asList(fixedSalary, fixedRent, fixedAlreadyPaid),
                appliedKeys,
                Arrays.asList(remOverdue, remPaid),
                Arrays.asList(card), cardDebts, rates, 2);

        boolean foundPaidInternet = false, foundOverdueWater = false, foundPendingCard = false;
        for (FinancialPlanningUtils.CalendarEvent ev : cal) {
            if ("fixed:12|2026-12".equals(ev.sourceKey) && FinancialPlanningUtils.STATUS_PAID.equals(ev.status)) foundPaidInternet = true;
            if ("rem:20".equals(ev.sourceKey) && FinancialPlanningUtils.STATUS_OVERDUE.equals(ev.status)) foundOverdueWater = true;
            if (ev.sourceKey.startsWith("card:30") && FinancialPlanningUtils.STATUS_PENDING.equals(ev.status)) foundPendingCard = true;
        }
        assertTrue("Calendario marca recurrencia aplicada como PAGADO", foundPaidInternet);
        assertTrue("Calendario marca recordatorio pasado impago como VENCIDO", foundOverdueWater);
        assertTrue("Calendario incluye vencimiento de tarjeta como PENDIENTE", foundPendingCard);

        // Proyección 30 días desde 2026-12-02 con liquidez inicial Q1,000.00 (100000):
        // Pendientes en ventana [2026-12-02 .. 2027-01-01]:
        //   - 2026-12-05 Renta -Q2,500 -> saldo cae a -Q1,500 (DÉFICIT en 2026-12-05!)
        //   - 2026-12-15 Salario +Q3,000 -> saldo sube a +Q1,500
        //   - 2026-12-20 Visa -Q1,000 -> saldo baja a +Q500
        //   (Internet 2026-12-03 ya pagado y Luz ya pagada se EXCLUYEN!)
        FinancialPlanningUtils.ProjectionResult p30 = FinancialPlanningUtils.computeCashFlowProjection(
                "2026-12-02", 30, 100000L,
                Arrays.asList(fixedSalary, fixedRent, fixedAlreadyPaid),
                appliedKeys,
                Arrays.asList(remPaid),
                Arrays.asList(card), cardDebts, rates, 2, null);

        assertEquals("Proyección 30d ingresos previstos (+Q3,000.00)", 300000L, p30.totalProjectedIncomeMinor);
        assertEquals("Proyección 30d gastos previstos excluye pagados (Q2,500 + Q1,000 = Q3,500.00)", 350000L, p30.totalProjectedExpenseMinor);
        assertEquals("Proyección 30d saldo final Q500.00", 50000L, p30.endingBalanceMinor);
        assertEquals("Proyección 30d saldo mínimo -Q1,500.00", -150000L, p30.minProjectedBalanceMinor);
        assertEquals("Fecha de primer déficit detectada exactamente el 2026-12-05", "2026-12-05", p30.firstDeficitDateIso);
        assertTrue("Base confirmada marcada isScenario=false", !p30.isScenario);

        // Escenario What-If: ingreso extra temporal de Q2,000 elimina déficit SIN modificar datos base
        FinancialPlanningUtils.ScenarioAdjustment sc = new FinancialPlanningUtils.ScenarioAdjustment("Bono temporal", 200000L, 0L, 0L);
        FinancialPlanningUtils.ProjectionResult p30Scenario = FinancialPlanningUtils.computeCashFlowProjection(
                "2026-12-02", 30, 100000L,
                Arrays.asList(fixedSalary, fixedRent, fixedAlreadyPaid),
                appliedKeys,
                Arrays.asList(remPaid),
                Arrays.asList(card), cardDebts, rates, 2, sc);

        assertTrue("Escenario temporal marcado isScenario=true", p30Scenario.isScenario);
        assertEquals("Escenario elimina déficit (firstDeficitDateIso == null)", null, p30Scenario.firstDeficitDateIso);
        assertEquals("Escenario termina en Q2,500.00", 250000L, p30Scenario.endingBalanceMinor);

        // Proyección 60 y 90 días cubre meses futuros (enero y febrero)
        FinancialPlanningUtils.ProjectionResult p90 = FinancialPlanningUtils.computeCashFlowProjection(
                "2026-12-02", 90, 500000L,
                Arrays.asList(fixedSalary, fixedRent),
                Collections.<String>emptySet(),
                Collections.<ReminderItem>emptyList(),
                Collections.<AccountItem>emptyList(),
                Collections.<Long, Long>emptyMap(), rates, 2, null);
        assertEquals("Proyección 90d termina exactamente en 2027-03-02", "2027-03-02", p90.endDateIso);
        assertTrue("Proyección 90d proyecta 3 salarios (Q9,000.00)", p90.totalProjectedIncomeMinor == 900000L);

        System.out.println("=============================================================");
        System.out.println("RESULTADO MASCOTA + FASE 4: " + passed + " pruebas exitosas, " + failed + " fallidas.");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
