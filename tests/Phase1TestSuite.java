package com.controlgastos.argon;

import java.math.BigDecimal;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Automated Unit Test Suite for Phase 1 Acceptance Criteria (1.1 - 1.5).
 * Runs directly on OpenJDK without external test runners.
 */
public class Phase1TestSuite {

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

    public static void main(String[] args) throws Exception {
        System.out.println("=== EJECUTANDO SUITE DE PRUEBAS UNITARIAS FASE 1 ===");

        testMoneyPrecision();
        testCurrencyConversionAndScales();
        testBackupCryptoAesGcm();
        testRecurrenceCalendarEdgeCases();
        testNotificationIdempotencyAndAmbiguity();

        System.out.println("====================================================");
        System.out.println("RESULTADO: " + passed + " pruebas exitosas, " + failed + " fallidas.");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void testMoneyPrecision() {
        System.out.println("\n--- 1.2 Precisión Monetaria (long minor units + BigDecimal) ---");
        long a = MoneyUtils.parsePositiveMajorToMinor("0.10", 2);
        long b = MoneyUtils.parsePositiveMajorToMinor("0.20", 2);
        long sum = MoneyUtils.safeAdd(a, b);
        assertEquals("0.10 + 0.20 exacto en centavos", 30L, sum);
        assertEquals("Formato exacto 0.10 + 0.20 == 0.30", "0.30", MoneyUtils.formatMinorPlain(sum, 2));

        // Suma masiva de 5,000 importes comparada contra BigDecimal exacto
        BigDecimal ref = BigDecimal.ZERO;
        long minorAcc = 0L;
        for (int i = 1; i <= 5000; i++) {
            String valStr = (i % 100) + "." + String.format("%02d", i % 97);
            ref = ref.add(new BigDecimal(valStr));
            minorAcc = MoneyUtils.safeAdd(minorAcc, MoneyUtils.parsePositiveMajorToMinor(valStr, 2));
        }
        assertEquals("Suma de 5,000 importes coincide exactamente con BigDecimal",
                ref.toPlainString(), MoneyUtils.formatMinorPlain(minorAcc, 2));

        // Migración de artefacto binario double (0.1d + 0.2d = 0.30000000000000004)
        double floatArtifact = 0.1d + 0.2d;
        assertEquals("Migración limpia de artefacto IEEE-754 double", 30L, MoneyUtils.legacyDoubleToMinor(floatArtifact, 2));

        // Rechazo de cero, negativos y overflow
        boolean rejectedZero = false;
        try { MoneyUtils.parsePositiveMajorToMinor("0.00", 2); } catch (IllegalArgumentException e) { rejectedZero = true; }
        assertTrue("Rechaza gasto/ingreso de 0.00", rejectedZero);

        boolean rejectedNegative = false;
        try { MoneyUtils.parsePositiveMajorToMinor("-15.50", 2); } catch (IllegalArgumentException e) { rejectedNegative = true; }
        assertTrue("Rechaza gasto/ingreso negativo", rejectedNegative);

        boolean rejectedOverflow = false;
        try { MoneyUtils.parsePositiveMajorToMinor("99999999999999.99", 2); } catch (IllegalArgumentException e) { rejectedOverflow = true; }
        assertTrue("Rechaza importe fuera de rango (overflow)", rejectedOverflow);
    }

    private static void testCurrencyConversionAndScales() {
        System.out.println("\n--- 1.5 Monedas, Escalas (GTQ/USD/CLP) y Conversión Directa/Inversa ---");
        assertEquals("Escala predeterminada GTQ", 2, MoneyUtils.getDefaultScaleForCurrency("GTQ"));
        assertEquals("Escala predeterminada CLP", 0, MoneyUtils.getDefaultScaleForCurrency("CLP"));

        // 10.00 USD -> GTQ a tasa 7.75 = Q77.50 (7750 centavos)
        long usdMinor = MoneyUtils.parsePositiveMajorToMinor("10.00", 2);
        BigDecimal rateUsdToGtq = MoneyUtils.parsePositiveRate("7.75");
        long gtqMinor = MoneyUtils.convertMinor(usdMinor, 2, rateUsdToGtq, 2);
        assertEquals("Conversión directa 10.00 USD @ 7.75 -> Q77.50 GTQ", 7750L, gtqMinor);
        assertEquals("Formato con símbolo y código GTQ", "Q77.50 GTQ",
                MoneyUtils.formatMoneyWithCode(gtqMinor, 2, "Q", "GTQ"));

        // CLP sin decimales: 1,000 CLP @ 0.008 -> Q8.00 GTQ (800 centavos)
        long clpMinor = MoneyUtils.parsePositiveMajorToMinor("1000", 0);
        long clpToGtq = MoneyUtils.convertMinor(clpMinor, 0, MoneyUtils.parsePositiveRate("0.008"), 2);
        assertEquals("Conversión moneda escala 0 (1000 CLP @ 0.008 -> Q8.00 GTQ)", 800L, clpToGtq);
    }

    private static void testBackupCryptoAesGcm() throws Exception {
        System.out.println("\n--- 1.1 Cifrado Autenticado de Respaldo (AES-256-GCM + PBKDF2-SHA256) ---");
        String sampleBackup = "{\"app\":\"Control de gastos\",\"schema_version\":3,\"transactions\":[{\"uuid\":\"abc\",\"base_amount_minor\":12550}]}";
        char[] password = "ClaveSegura2026!".toCharArray();

        BackupCrypto.EncryptedPayload enc1 = BackupCrypto.encrypt(sampleBackup, password);
        BackupCrypto.EncryptedPayload enc2 = BackupCrypto.encrypt(sampleBackup, password);

        assertTrue("Sal aleatoria distinta en cada cifrado", !Arrays.equals(enc1.salt, enc2.salt));
        assertTrue("Nonce/IV aleatorio distinto en cada cifrado", !Arrays.equals(enc1.iv, enc2.iv));

        String decrypted = BackupCrypto.decrypt(enc1, password);
        assertEquals("Descifrado exacto recupera JSON íntegro", sampleBackup, decrypted);

        boolean wrongPasswordRejected = false;
        try {
            BackupCrypto.decrypt(enc1, "ClaveIncorrecta".toCharArray());
        } catch (GeneralSecurityException expected) {
            wrongPasswordRejected = true;
        }
        assertTrue("Contraseña errónea lanza excepción de autenticación sin devolver datos corruptos", wrongPasswordRejected);

        // Alteración de 1 bit en el ciphertext debe fallar GCM tag
        byte[] tampered = enc1.ciphertext.clone();
        tampered[0] ^= 0x01;
        boolean tamperRejected = false;
        try {
            BackupCrypto.decrypt(new BackupCrypto.EncryptedPayload(enc1.version, enc1.iterations, enc1.salt, enc1.iv, tampered), password);
        } catch (GeneralSecurityException expected) {
            tamperRejected = true;
        }
        assertTrue("Archivo cifrado alterado es rechazado por etiqueta GCM", tamperRejected);
    }

    private static void testRecurrenceCalendarEdgeCases() {
        System.out.println("\n--- 1.4 Recurrencias: Febrero Bisiesto/No Bisiesto, Meses 30/31, Cierre de Año y Adelantos ---");
        assertEquals("Día 31 en febrero no bisiesto (2026-02)", "2026-02-28",
                RecurrenceCalendarUtils.formatScheduledDate("2026-02", 31));
        assertEquals("Día 29 en febrero no bisiesto (2026-02)", "2026-02-28",
                RecurrenceCalendarUtils.formatScheduledDate("2026-02", 29));
        assertEquals("Día 31 en febrero bisiesto (2028-02)", "2028-02-29",
                RecurrenceCalendarUtils.formatScheduledDate("2028-02", 31));
        assertEquals("Día 31 en abril (mes de 30 días)", "2026-04-30",
                RecurrenceCalendarUtils.formatScheduledDate("2026-04", 31));
        assertEquals("Cierre de diciembre a enero", "2027-01",
                RecurrenceCalendarUtils.addMonths("2026-12", 1));

        // Ausencia de varios meses sin generar antes de start_date
        Set<String> applied = new HashSet<>();
        List<String> due = RecurrenceCalendarUtils.computeDueMonthlyPeriods(
                "2026-09-15", "", 15, "2026-12-20", applied);
        assertEquals("Detecta exactamente los 4 períodos vencidos desde activación (sep..dic)",
                Arrays.asList("2026-09", "2026-10", "2026-11", "2026-12"), due);

        // Si diciembre fue adelantado, no se duplica cuando llega su vencimiento
        applied.add("2026-09");
        applied.add("2026-10");
        applied.add("2026-11");
        applied.add("2026-12"); // Adelantado
        List<String> dueAfterAdvance = RecurrenceCalendarUtils.computeDueMonthlyPeriods(
                "2026-09-15", "2026-12", 15, "2026-12-31", applied);
        assertTrue("Cuota adelantada no vuelve a generarse al llegar la fecha de vencimiento", dueAfterAdvance.isEmpty());
        assertEquals("Siguiente período objetivo tras cubrir 2026-12 salta a 2027-01",
                "2027-01", RecurrenceCalendarUtils.computeNextTargetPeriod("2026-12", "2026-12", applied));
    }

    private static void testNotificationIdempotencyAndAmbiguity() {
        System.out.println("\n--- 1.3 Idempotencia Persistente Wallet, Ambigüedad y Categoría vs Origen ---");
        long t0 = 1764600000000L;
        String fp1 = NotificationIdempotencyUtils.computeEventFingerprint(
                "com.google.android.apps.walletnfcrel", "0|wallet|101", t0, "Pagaste Q50.00 en Café");
        String fpReemit = NotificationIdempotencyUtils.computeEventFingerprint(
                "com.google.android.apps.walletnfcrel", "0|wallet|101", t0 + 2000L, "Pagaste Q50.00 en Café");
        assertEquals("Reemisión de la misma notificación produce idéntica huella", fp1, fpReemit);

        String fpSecondCoffee = NotificationIdempotencyUtils.computeEventFingerprint(
                "com.google.android.apps.walletnfcrel", "0|wallet|102", t0 + 120000L, "Pagaste Q50.00 en Café");
        assertTrue("Segunda compra legítima del mismo monto minutos después produce huella distinta", !fp1.equals(fpSecondCoffee));

        List<String> codes = Arrays.asList("GTQ", "USD", "EUR", "MXN", "BRL", "CLP");
        NotificationIdempotencyUtils.ParsedNotificationAmount clear =
                NotificationIdempotencyUtils.parseNotificationAmount("Google Wallet: Pagaste Q125.50 GTQ en Supermercado La Torre", codes);
        assertTrue("Notificación clara detectada sin ambigüedad", clear.found && !clear.ambiguous);
        assertEquals("Monto extraído exacto", new BigDecimal("125.50"), clear.amountMajor);
        assertEquals("Moneda detectada GTQ", "GTQ", clear.detectedCurrencyCode);

        NotificationIdempotencyUtils.ParsedNotificationAmount ambig =
                NotificationIdempotencyUtils.parseNotificationAmount("Promoción $50.00 o $120.00 en tu tarjeta", codes);
        assertTrue("Notificación con múltiples importes sin verbo claro se marca ambigua", ambig.ambiguous);

        assertEquals("Separación origen vs categoría financiera (Supermercado)",
                "Supermercado", NotificationIdempotencyUtils.inferFinancialCategory("Supermercado La Torre", "Compras"));
    }
}
