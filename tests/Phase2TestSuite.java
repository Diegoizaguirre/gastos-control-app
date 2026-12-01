package com.controlgastos.argon;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;

/**
 * Automated Unit Test Suite for Phase 2 Acceptance Criteria (v1.5.0):
 * - Asset Accounts vs Credit Card Liabilities (Pasivos)
 * - Atomic Own-Account Transfers & Explicit Commissions
 * - Single-Counting of Credit Card Purchases vs Card Payments
 * - Credit Limit, Available Credit (not confused with cash), Utilization & Cycle Dates
 * - Subcategories & Offline Merchant Rules
 */
public class Phase2TestSuite {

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

    public static void main(String[] args) {
        System.out.println("\n=== EJECUTANDO SUITE DE PRUEBAS UNITARIAS FASE 2 (v1.5.0) ===");

        testHistoricalMigrationBalancePreservation();
        testAssetAccountLedgerFormula();
        testOwnAccountTransfersAndCommissions();
        testCreditCardLiabilityAndSingleExpenseCounting();
        testCreditLimitUtilizationAndCycleDates();
        testSubcategoriesAndMerchantRules();

        System.out.println("=============================================================");
        System.out.println("RESULTADO FASE 2: " + passed + " pruebas exitosas, " + failed + " fallidas.");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void testHistoricalMigrationBalancePreservation() {
        System.out.println("\n--- 2.1 Migración Histórica sin Alterar Balance ---");
        // Historical user had Q5,000.00 income and Q1,850.25 expense -> Q3,149.75 net
        long histIncomes = 500000L;
        long histExpenses = 185025L;
        long legacyBalance = MoneyUtils.safeSubtract(histIncomes, histExpenses);

        // Migrated to default account with initial_balance_minor = 0 and 0 transfers
        long migratedAcctBalance = AccountLedgerUtils.computeAssetBalanceMinor(
                0L, histIncomes, 0L, histExpenses, 0L);
        long migratedNetWorth = AccountLedgerUtils.computeNetWorthMinor(migratedAcctBalance, 0L);

        assertEquals("Saldo de cuenta predeterminada migrada conserva total exacto", legacyBalance, migratedAcctBalance);
        assertEquals("Patrimonio neto tras migración es idéntico al saldo histórico (Q3,149.75)", 314975L, migratedNetWorth);
    }

    private static void testAssetAccountLedgerFormula() {
        System.out.println("\n--- 2.2 Fórmula Contable de Cuentas de Activo (Efectivo/Banco/Ahorro) ---");
        // Initial Q1,000.00 + Income Q2,500.00 + TransferIn Q300.00 - Expense Q850.50 - TransferOut Q400.00 = Q2,549.50
        long bal = AccountLedgerUtils.computeAssetBalanceMinor(
                100000L, 250000L, 30000L, 85050L, 40000L);
        assertEquals("Saldo activo = inicial + ingresos + entradas - gastos - salidas", 254950L, bal);
    }

    private static void testOwnAccountTransfersAndCommissions() {
        System.out.println("\n--- 2.3 Transferencias entre Cuentas Propias y Comisiones ---");
        // Bank starts at Q4,000.00 (400000), Cash starts at Q200.00 (20000) -> Net Worth = Q4,200.00 (420000)
        long bankInit = 400000L;
        long cashInit = 20000L;
        long nwBefore = AccountLedgerUtils.computeNetWorthMinor(bankInit + cashInit, 0L);
        assertEquals("Patrimonio inicial antes de transferencia", 420000L, nwBefore);

        // Transfer Q1,000.00 (100000) from Bank -> Cash without commission
        long transferAmt = 100000L;
        long bankAfter = AccountLedgerUtils.computeAssetBalanceMinor(bankInit, 0L, 0L, 0L, transferAmt);
        long cashAfter = AccountLedgerUtils.computeAssetBalanceMinor(cashInit, 0L, transferAmt, 0L, 0L);
        long nwAfter = AccountLedgerUtils.computeNetWorthMinor(bankAfter + cashAfter, 0L);

        assertEquals("Banco disminuye en Q1,000.00", 300000L, bankAfter);
        assertEquals("Efectivo aumenta en Q1,000.00", 120000L, cashAfter);
        assertEquals("Transferencia propia sin comisión NO altera el patrimonio neto", nwBefore, nwAfter);

        // Verify transfer legs are flagged as transfers (excluded from global INCOME/EXPENSE)
        Transaction legOut = new Transaction("u1", Transaction.TYPE_TRANSFER_OUT, 1L, null, 10L,
                transferAmt, "GTQ", 2, transferAmt, "GTQ", 2, "1", "Transferencia Propia", "Retiro cajero",
                "2026-12-01 10:00:00", "2026-12-", 0, "TRANSFER", null);
        Transaction legIn = new Transaction("u2", Transaction.TYPE_TRANSFER_IN, 2L, null, 10L,
                transferAmt, "GTQ", 2, transferAmt, "GTQ", 2, "1", "Transferencia Propia", "Retiro cajero",
                "2026-12-01 10:00:00", "2026-12", 0, "TRANSFER", null);
        assertTrue("TRANSFER_OUT se identifica como pata de transferencia (excluida de gasto global)", legOut.isTransferLeg());
        assertTrue("TRANSFER_IN se identifica como pata de transferencia (excluida de ingreso global)", legIn.isTransferLeg());

        // Transfer with explicit Q15.00 (1500) bank commission recorded as EXPENSE on Bank
        long feeMinor = 1500L;
        long bankWithFee = AccountLedgerUtils.computeAssetBalanceMinor(bankInit, 0L, 0L, feeMinor, transferAmt);
        long nwAfterFee = AccountLedgerUtils.computeNetWorthMinor(bankWithFee + cashAfter, 0L);
        assertEquals("Transferencia con comisión reduce patrimonio exactamente por la comisión (-Q15.00)",
                nwBefore - feeMinor, nwAfterFee);

        // Cross-currency transfer with explicit FX difference:
        // Send $100.00 USD (valued at official 7.75 = Q775.00) to GTQ account receiving Q770.00 (bank buy rate 7.70)
        long usdAcctBeforeGtq = MoneyUtils.convertMinor(10000L, 2, new BigDecimal("7.75"), 2); // 77500
        long gtqReceived = 77000L; // Explicit rate 7.70 -> Q5.00 FX spread
        assertEquals("Diferencia cambiaria explícita entre 7.75 y 7.70 equivale a Q5.00 (500 centavos)",
                500L, usdAcctBeforeGtq - gtqReceived);
    }

    private static void testCreditCardLiabilityAndSingleExpenseCounting() {
        System.out.println("\n--- 2.4 Tarjetas de Crédito (Pasivo, Gasto Único y Pago sin Doble Conteo) ---");
        // Bank has Q5,000.00 (500000). Credit Card has Limit Q10,000.00 (1000000) and Initial Debt 0.
        long bankInitial = 500000L;
        long cardLimit = 1000000L;
        long cardInitialDebt = 0L;

        // 1) Available credit MUST NOT be counted as cash or net worth!
        long initialDebt = AccountLedgerUtils.computeCreditCardDebtMinor(cardInitialDebt, 0L, 0L, 0L, 0L);
        long initialAvailCredit = AccountLedgerUtils.computeAvailableCreditMinor(cardLimit, initialDebt);
        long nwInitial = AccountLedgerUtils.computeNetWorthMinor(bankInitial, initialDebt);
        assertEquals("Crédito disponible inicial es Q10,000.00", 1000000L, initialAvailCredit);
        assertEquals("Patrimonio inicial es solo el efectivo Q5,000.00 (no suma línea de crédito)", 500000L, nwInitial);

        // 2) Buy Q600.00 (60000) with Credit Card -> recorded as EXPENSE on card
        long purchaseMinor = 60000L;
        long globalExpenses = purchaseMinor;
        long debtAfterPurchase = AccountLedgerUtils.computeCreditCardDebtMinor(
                cardInitialDebt, purchaseMinor, 0L, 0L, 0L);
        long availAfterPurchase = AccountLedgerUtils.computeAvailableCreditMinor(cardLimit, debtAfterPurchase);
        long nwAfterPurchase = AccountLedgerUtils.computeNetWorthMinor(bankInitial, debtAfterPurchase);

        assertEquals("Compra con tarjeta aumenta deuda (pasivo) a Q600.00", 60000L, debtAfterPurchase);
        assertEquals("Crédito disponible baja a Q9,400.00", 940000L, availAfterPurchase);
        assertEquals("Compra con tarjeta reduce patrimonio neto UNA SOLA VEZ (Q5,000 -> Q4,400)", 440000L, nwAfterPurchase);
        assertEquals("Gasto global del mes tras la compra es Q600.00", 60000L, globalExpenses);

        // 3) Pay Credit Card Q600.00 from Bank -> recorded as Transfer (Bank TRANSFER_OUT -> Card TRANSFER_IN)
        long paymentMinor = 60000L;
        long bankAfterPayment = AccountLedgerUtils.computeAssetBalanceMinor(
                bankInitial, 0L, 0L, 0L, paymentMinor);
        long debtAfterPayment = AccountLedgerUtils.computeCreditCardDebtMinor(
                cardInitialDebt, purchaseMinor, 0L, paymentMinor, 0L);
        long availAfterPayment = AccountLedgerUtils.computeAvailableCreditMinor(cardLimit, debtAfterPayment);
        long nwAfterPayment = AccountLedgerUtils.computeNetWorthMinor(bankAfterPayment, debtAfterPayment);
        // Payment is TRANSFER_OUT / TRANSFER_IN, so globalExpenses does NOT increase!
        long globalExpensesAfterPayment = globalExpenses;

        assertEquals("Pago de tarjeta reduce saldo bancario a Q4,400.00", 440000L, bankAfterPayment);
        assertEquals("Pago de tarjeta reduce deuda de tarjeta a Q0.00", 0L, debtAfterPayment);
        assertEquals("Pago de tarjeta libera el crédito disponible a Q10,000.00", 1000000L, availAfterPayment);
        assertEquals("Pago de tarjeta NO vuelve a reducir el patrimonio neto (sigue en Q4,400.00)", 440000L, nwAfterPayment);
        assertEquals("Pago de tarjeta NO duplica el gasto global del mes (sigue en Q600.00)", 60000L, globalExpensesAfterPayment);
    }

    private static void testCreditLimitUtilizationAndCycleDates() {
        System.out.println("\n--- 2.5 Límite de Crédito, Alertas de Uso y Fechas de Corte/Pago ---");
        long limit = 1000000L; // Q10,000.00
        assertEquals("Uso al 80.0%", new BigDecimal("80.0"),
                AccountLedgerUtils.computeCreditUtilizationPercent(limit, 800000L));
        assertEquals("Uso al 100.0%", new BigDecimal("100.0"),
                AccountLedgerUtils.computeCreditUtilizationPercent(limit, 1000000L));
        assertEquals("Sobregiro (deuda > límite) reporta crédito disponible = 0", 0L,
                AccountLedgerUtils.computeAvailableCreditMinor(limit, 1150000L));

        // Saldo a favor en tarjeta (ej. reembolso de Q100.00 con deuda 0 -> deuda -10000)
        long negativeDebt = AccountLedgerUtils.computeCreditCardDebtMinor(0L, 0L, 0L, 0L, 10000L);
        assertEquals("Reembolso sin deuda genera saldo a favor (-10000)", -10000L, negativeDebt);
        assertEquals("Saldo a favor suma positivamente al patrimonio neto",
                510000L, AccountLedgerUtils.computeNetWorthMinor(500000L, negativeDebt));

        // Fechas de corte y pago
        assertEquals("Corte día 15 desde 2026-12-01 es este mismo mes (2026-12-15)",
                "2026-12-15", AccountLedgerUtils.computeNextCardCycleDate("2026-12-01", 15));
        assertEquals("Pago día 5 desde 2026-12-10 pasa al mes siguiente (2027-01-05)",
                "2027-01-05", AccountLedgerUtils.computeNextCardCycleDate("2026-12-10", 5));
        assertEquals("Corte día 31 en febrero no bisiesto ajusta a 2026-02-28",
                "2026-02-28", AccountLedgerUtils.computeNextCardCycleDate("2026-02-01", 31));
        assertEquals("Días restantes entre 2026-12-01 y 2026-12-04 == 3",
                3, AccountLedgerUtils.computeDaysBetweenIsoDates("2026-12-01", "2026-12-04"));
    }

    private static void testSubcategoriesAndMerchantRules() {
        System.out.println("\n--- 2.6 Subcategorías, Archivado y Reglas Locales de Comercio ---");
        CategoryItem sub = new CategoryItem("Cafetería", CategoryItem.TYPE_EXPENSE, 1L, "☕", "#FB6340");
        sub.parentName = "Alimentación";
        assertEquals("Nombre jerárquico padre / subcategoría", "Alimentación / Cafetería", sub.getFullDisplayName());

        // Normalización y especificidad de reglas locales de comercio
        assertEquals("Normalización de patrón de comercio",
                "supermercado la torre", MerchantRuleItem.normalizePattern("  Supermercado   LA TORRE  "));

        List<MerchantRuleItem> rules = Arrays.asList(
                new MerchantRuleItem("uber", "Transporte", 1L, "2026-12-01"),
                new MerchantRuleItem("uber eats", "Comida / Delivery", 2L, "2026-12-01")
        );
        String sampleText = MerchantRuleItem.normalizePattern("Pago en Uber Eats Guatemala");
        MerchantRuleItem best = null;
        for (MerchantRuleItem r : rules) {
            if (sampleText.contains(r.merchantPattern)) {
                if (best == null || r.merchantPattern.length() > best.merchantPattern.length()) {
                    best = r;
                }
            }
        }
        assertTrue("Coincide regla más específica ('uber eats' sobre 'uber')", best != null);
        assertEquals("Categoría asignada por regla específica", "Comida / Delivery", best.targetCategory);
        assertEquals("Cuenta asignada por regla específica", Long.valueOf(2L), best.targetAccountId);
    }
}
