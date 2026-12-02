package com.controlgastos.argon;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Phase 8 Verification Suite — Idempotent Financial Pet Events, Ethical Guardrails,
 * Timezone/Clock Resilience & Pet Disable/Enable Persistence (v2.3.0).
 */
public class Phase8TestSuite {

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

    public static void main(String[] args) {
        System.out.println("=== EJECUTANDO SUITE DE PRUEBAS UNITARIAS FASE 8 (v2.3.0) ===");

        testIdempotentEventKeysAndDeduplication();
        testEthicalWhitelistForbidsSpendingRewards();
        testDateTimezoneJumpAndMonthlyDeduplication();
        testDisableEnablePreservesProgressAndRestoreUnion();

        System.out.println("=============================================================");
        System.out.println("RESULTADO FASE 8: " + passed + " pruebas exitosas, " + failed + " fallidas.");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void testIdempotentEventKeysAndDeduplication() {
        System.out.println("\n--- 8.1 Eventos Idempotentes por (Tipo, Período, Entidad) ---");
        FinancialPetCore.State s = FinancialPetCore.adopt(1, "2026-12", 5000.0, "GTQ"); // Luna

        assertEquals("Clave canónica con entidad", "GOAL_CONTRIB:2026-12:goal-1",
                FinancialPetCore.buildEventKey(FinancialPetCore.EVENT_GOAL_CONTRIB, "2026-12", "goal-1"));
        assertEquals("Clave canónica sin entidad", "DAILY_REVIEW:2026-12-02",
                FinancialPetCore.buildEventKey(FinancialPetCore.EVENT_DAILY_REVIEW, "2026-12-02", ""));

        FinancialPetCore.EventGrantResult r1 = FinancialPetCore.grantIdempotentEvent(
                s, FinancialPetCore.EVENT_RECONCILE_TRAY, "2026-12-02", "tray", 1);
        assertTrue("Primera conciliación diaria otorga ración", r1.granted && !r1.duplicate);
        assertEquals("Alimento sube a 1", 1, s.food);

        // Repeat same event same day -> strictly rejected
        FinancialPetCore.EventGrantResult r2 = FinancialPetCore.grantIdempotentEvent(
                s, FinancialPetCore.EVENT_RECONCILE_TRAY, "2026-12-02", "tray", 1);
        assertTrue("Repetición del mismo evento en mismo día se rechaza como duplicado", !r2.granted && r2.duplicate);
        assertEquals("Alimento permanece exactamente en 1", 1, s.food);

        // Goal contribution & completion
        FinancialPetCore.EventGrantResult g1 = FinancialPetCore.grantIdempotentEvent(
                s, FinancialPetCore.EVENT_GOAL_CONTRIB, "2026-12", "goal-abc", 1);
        assertTrue("Aporte mensual a meta otorga +1 ración", g1.granted);
        FinancialPetCore.EventGrantResult g1Dup = FinancialPetCore.grantIdempotentEvent(
                s, FinancialPetCore.EVENT_GOAL_CONTRIB, "2026-12", "goal-abc", 1);
        assertTrue("Segundo aporte mismo mes misma meta no duplica premio", !g1Dup.granted && g1Dup.duplicate);

        FinancialPetCore.EventGrantResult gDone = FinancialPetCore.grantIdempotentEvent(
                s, FinancialPetCore.EVENT_GOAL_COMPLETED, "once", "goal-abc", 3);
        assertTrue("Completar meta otorga +3 raciones", gDone.granted);
        FinancialPetCore.EventGrantResult gDoneDup = FinancialPetCore.grantIdempotentEvent(
                s, FinancialPetCore.EVENT_GOAL_COMPLETED, "once", "goal-abc", 3);
        assertTrue("Completar misma meta dos veces nunca duplica premio", !gDoneDup.granted && gDoneDup.duplicate);
        assertEquals("Total acumulado exacto = 1 + 1 + 3 = 5 raciones", 5, s.food);
    }

    private static void testEthicalWhitelistForbidsSpendingRewards() {
        System.out.println("\n--- 8.2 Reglas Éticas (Nunca Recompensa Gastar ni Penaliza/Mata Mascota) ---");
        FinancialPetCore.State s = FinancialPetCore.adopt(0, "2026-12", 4000.0, "GTQ"); // Milo

        assertTrue("Lista blanca rechaza evento EXPENSE_SPENT", !FinancialPetCore.isAllowedRewardEventType("EXPENSE_SPENT"));
        assertTrue("Lista blanca rechaza evento HIDE_EXPENSE", !FinancialPetCore.isAllowedRewardEventType("HIDE_EXPENSE"));

        boolean threw = false;
        try {
            FinancialPetCore.grantIdempotentEvent(s, "EXPENSE_SPENT", "2026-12-02", "tx1", 1);
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        assertTrue("Intento de premiar un gasto lanza IllegalArgumentException", threw);
        assertEquals("Alimento no aumenta por gastar dinero", 0, s.food);

        // Pausas / inactividad nunca reducen XP ni matan la mascota
        s.xp = 180;
        assertEquals("Racha se reinicia a 0 tras pausa larga sin penalizar XP", 0,
                FinancialPetCore.computeActiveStreak(s, "2027-03-10", "2027-03-09"));
        assertEquals("XP permanece intacto en 180 (Adulto) tras pausa", 180, s.xp);
        assertEquals("Etapa permanece intacta en Adulto (2)", 2, s.stage());
        assertTrue("Mascota sigue adoptada y viva", s.adopted());
    }

    private static void testDateTimezoneJumpAndMonthlyDeduplication() {
        System.out.println("\n--- 8.3 Cambio de Fecha / Zona Horaria y Cierre Mensual Idempotente ---");
        FinancialPetCore.State s = FinancialPetCore.adopt(2, "2026-12", 3000.0, "GTQ"); // Nube

        FinancialPetCore.ReviewResult d1 = FinancialPetCore.confirmDailyReview(s, "2026-12-10", "2026-12-09", "2026-12");
        assertTrue("Revisión 2026-12-10 concedida (+1)", d1.granted && d1.rewardRations == 1);

        // Simulate backward timezone shift to 2026-12-09
        FinancialPetCore.ReviewResult tzBack = FinancialPetCore.confirmDailyReview(s, "2026-12-09", "2026-12-08", "2026-12");
        assertTrue("Salto hacia atrás de zona horaria no duplica revisión", !tzBack.granted);

        // Same day repeated
        FinancialPetCore.ReviewResult sameDay = FinancialPetCore.confirmDailyReview(s, "2026-12-10", "2026-12-09", "2026-12");
        assertTrue("Misma fecha repetida rechazada por clave idempotente", !sameDay.granted);

        // Complete 7 reviews in month and close month
        s.reviews = 7;
        FinancialPetCore.SyncResult close1 = FinancialPetCore.syncMonth(s, "2027-01", "GTQ", 3000.0, 2500.0);
        assertTrue("Cierre de 2026-12 otorga bono +5 raciones", close1.awardedMonthlyBonus);
        assertEquals("Alimento tras bono mensual (1 + 5 = 6)", 6, s.food);

        // Backward clock jump to 2026-12 followed by forward to 2027-01 must NOT double-award 2026-12!
        FinancialPetCore.SyncResult backMonth = FinancialPetCore.syncMonth(s, "2026-12", "GTQ", 3000.0, 2500.0);
        assertTrue("Salto de reloj a mes anterior se ignora sin borrar estado", !backMonth.changed && !backMonth.awardedMonthlyBonus);
        assertEquals("Mes actual permanece en 2027-01", "2027-01", s.month);

        // Even if someone manually reverted s.month to 2026-12, grantedEventKeys still blocks duplicate monthly bonus
        s.month = "2026-12";
        s.reviews = 7;
        s.budgetEligible = true;
        FinancialPetCore.SyncResult closeDup = FinancialPetCore.syncMonth(s, "2027-01", "GTQ", 3000.0, 2500.0);
        assertTrue("Clave MONTHLY_BUDGET:2026-12 impide duplicar bono mensual", !closeDup.awardedMonthlyBonus);
        assertEquals("Alimento sigue exactamente en 6", 6, s.food);
    }

    private static void testDisableEnablePreservesProgressAndRestoreUnion() {
        System.out.println("\n--- 8.4 Desactivar/Reactivar Mascota y Unión de Claves en Restauración ---");
        FinancialPetCore.State s = FinancialPetCore.adopt(0, "2026-12", 5000.0, "GTQ");
        s.food = 4;
        s.xp = 190;
        s.recordEventKey("DAILY_REVIEW:2026-12-01");

        FinancialPetCore.setEnabled(s, false);
        assertTrue("Mascota marcada desactivada", !s.enabled);
        assertEquals("Especie conservada al desactivar", 0, s.species);
        assertEquals("XP conservado al desactivar", 190, s.xp);
        assertEquals("Alimento conservado al desactivar", 4, s.food);
        assertTrue("Eventos previos conservados al desactivar", s.grantedEventKeys.contains("DAILY_REVIEW:2026-12-01"));

        FinancialPetCore.setEnabled(s, true);
        assertTrue("Mascota reactivada conservando 100% progreso", s.enabled && s.xp == 190 && s.food == 4);

        Set<String> local = new HashSet<>(Arrays.asList("DAILY_REVIEW:2026-12-01", "GOAL_COMPLETED:once:g1"));
        Set<String> incoming = new HashSet<>(Arrays.asList("DAILY_REVIEW:2026-12-02", "GOAL_COMPLETED:once:g1"));
        Set<String> merged = FinancialPetCore.mergeGrantedEventKeys(local, incoming);
        assertEquals("Unión de claves en restauración conserva las 3 claves únicas", 3, merged.size());
    }
}
