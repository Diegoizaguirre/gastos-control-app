package com.controlgastos.argon;

import com.controlgastos.argon.domain.TransactionsPageSnapshot;
import com.controlgastos.argon.presentation.DomainInvalidationBus;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Phase 6 Verification & Synthetic Performance Benchmark Suite (v2.1.0).
 * Pure JVM tests — zero fabricated metrics; reports real measured timings.
 */
public class Phase6TestSuite {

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

    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    private static void assertThrows(String name, Class<? extends Throwable> expectedType, ThrowingRunnable action) {
        try {
            action.run();
            failed++;
            System.err.println("  [FAIL] " + name + " | no lanzó excepción");
        } catch (Throwable t) {
            if (expectedType.isInstance(t)) {
                passed++;
                System.out.println("  [PASS] " + name + " -> lanzó " + t.getClass().getSimpleName());
            } else {
                failed++;
                System.err.println("  [FAIL] " + name + " | lanzó " + t.getClass().getSimpleName() + ": " + t.getMessage());
            }
        }
    }

    public static void main(String[] args) throws Exception {
        System.out.println("=== EJECUTANDO SUITE DE PRUEBAS UNITARIAS FASE 6 (v2.1.0) ===");

        testDecimalConventionsAndPrecision();
        testBackupCryptoV2AndCompat();
        testAtomicSnapshotStore();
        testDomainInvalidationBus();
        testPaginationAndDateGrouping();
        runSyntheticPerformanceBenchmarks();

        System.out.println("=============================================================");
        System.out.println("RESULTADO FASE 6: " + passed + " pruebas exitosas, " + failed + " fallidas.");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void testDecimalConventionsAndPrecision() {
        System.out.println("\n--- 6.1 Convención Decimal Explícita, Escala, Redondeo y Límites ---");

        assertEquals("Locale es-GT usa DOT_DECIMAL",
                MoneyUtils.DecimalConvention.DOT_DECIMAL,
                MoneyUtils.defaultConventionForLocale(new Locale("es", "GT")));
        assertEquals("Locale es-ES usa COMMA_DECIMAL",
                MoneyUtils.DecimalConvention.COMMA_DECIMAL,
                MoneyUtils.defaultConventionForLocale(new Locale("es", "ES")));

        // DOT_DECIMAL valid cases
        assertEquals("DOT: 1,500 -> 150000 minor", 150000L,
                MoneyUtils.parseFormPositiveMajorToMinor("1,500", 2, MoneyUtils.DecimalConvention.DOT_DECIMAL));
        assertEquals("DOT: 1,500.25 -> 150025 minor", 150025L,
                MoneyUtils.parseFormPositiveMajorToMinor("1,500.25", 2, MoneyUtils.DecimalConvention.DOT_DECIMAL));
        assertEquals("DOT: 0.50 -> 50 minor", 50L,
                MoneyUtils.parseFormPositiveMajorToMinor("0.50", 2, MoneyUtils.DecimalConvention.DOT_DECIMAL));
        assertEquals("DOT: 0 aceptado en non-negative", 0L,
                MoneyUtils.parseFormNonNegativeMajorToMinor("0", 2, MoneyUtils.DecimalConvention.DOT_DECIMAL));
        assertEquals("DOT: -125.50 aceptado en signed", -12550L,
                MoneyUtils.parseFormSignedMajorToMinor("-125.50", 2, MoneyUtils.DecimalConvention.DOT_DECIMAL));

        // DOT_DECIMAL rejections (ambiguous, wrong convention, spaces, zero, negative, excessive precision, overflow)
        assertThrows("DOT rechaza ambiguo 0,500", IllegalArgumentException.class, new ThrowingRunnable() {
            @Override public void run() {
                MoneyUtils.parseFormPositiveMajorToMinor("0,500", 2, MoneyUtils.DecimalConvention.DOT_DECIMAL);
            }
        });
        assertThrows("DOT rechaza formato europeo 1.500,25", IllegalArgumentException.class, new ThrowingRunnable() {
            @Override public void run() {
                MoneyUtils.parseFormPositiveMajorToMinor("1.500,25", 2, MoneyUtils.DecimalConvention.DOT_DECIMAL);
            }
        });
        assertThrows("DOT rechaza coma decimal 1,50", IllegalArgumentException.class, new ThrowingRunnable() {
            @Override public void run() {
                MoneyUtils.parseFormPositiveMajorToMinor("1,50", 2, MoneyUtils.DecimalConvention.DOT_DECIMAL);
            }
        });
        assertThrows("DOT rechaza espacios internos '1 500.25'", IllegalArgumentException.class, new ThrowingRunnable() {
            @Override public void run() {
                MoneyUtils.parseFormPositiveMajorToMinor("1 500.25", 2, MoneyUtils.DecimalConvention.DOT_DECIMAL);
            }
        });
        assertThrows("DOT rechaza cero en monto positivo", IllegalArgumentException.class, new ThrowingRunnable() {
            @Override public void run() {
                MoneyUtils.parseFormPositiveMajorToMinor("0", 2, MoneyUtils.DecimalConvention.DOT_DECIMAL);
            }
        });
        assertThrows("DOT rechaza negativo en monto positivo", IllegalArgumentException.class, new ThrowingRunnable() {
            @Override public void run() {
                MoneyUtils.parseFormPositiveMajorToMinor("-5.00", 2, MoneyUtils.DecimalConvention.DOT_DECIMAL);
            }
        });
        assertThrows("DOT rechaza precisión excesiva 10.125 en escala 2", IllegalArgumentException.class, new ThrowingRunnable() {
            @Override public void run() {
                MoneyUtils.parseFormPositiveMajorToMinor("10.125", 2, MoneyUtils.DecimalConvention.DOT_DECIMAL);
            }
        });
        assertThrows("DOT rechaza positivo que redondearía a 0 (0.001 en escala 2)", IllegalArgumentException.class, new ThrowingRunnable() {
            @Override public void run() {
                MoneyUtils.parseFormPositiveMajorToMinor("0.001", 2, MoneyUtils.DecimalConvention.DOT_DECIMAL);
            }
        });
        assertThrows("DOT rechaza decimales en escala 0 (CLP 0.4)", IllegalArgumentException.class, new ThrowingRunnable() {
            @Override public void run() {
                MoneyUtils.parseFormPositiveMajorToMinor("0.4", 0, MoneyUtils.DecimalConvention.DOT_DECIMAL);
            }
        });
        assertThrows("DOT rechaza valor extremo (overflow)", IllegalArgumentException.class, new ThrowingRunnable() {
            @Override public void run() {
                MoneyUtils.parseFormPositiveMajorToMinor("99999999999.99", 2, MoneyUtils.DecimalConvention.DOT_DECIMAL);
            }
        });

        // COMMA_DECIMAL valid cases
        assertEquals("COMMA: 1.500 -> 150000 minor", 150000L,
                MoneyUtils.parseFormPositiveMajorToMinor("1.500", 2, MoneyUtils.DecimalConvention.COMMA_DECIMAL));
        assertEquals("COMMA: 1.500,25 -> 150025 minor", 150025L,
                MoneyUtils.parseFormPositiveMajorToMinor("1.500,25", 2, MoneyUtils.DecimalConvention.COMMA_DECIMAL));
        assertEquals("COMMA: 1,500 -> 150 minor (1.50)", 150L,
                MoneyUtils.parseFormPositiveMajorToMinor("1,500", 2, MoneyUtils.DecimalConvention.COMMA_DECIMAL));
        assertEquals("COMMA: 0,500 -> 50 minor (0.50)", 50L,
                MoneyUtils.parseFormPositiveMajorToMinor("0,500", 2, MoneyUtils.DecimalConvention.COMMA_DECIMAL));

        // COMMA_DECIMAL rejections
        assertThrows("COMMA rechaza ambiguo 0.500", IllegalArgumentException.class, new ThrowingRunnable() {
            @Override public void run() {
                MoneyUtils.parseFormPositiveMajorToMinor("0.500", 2, MoneyUtils.DecimalConvention.COMMA_DECIMAL);
            }
        });
        assertThrows("COMMA rechaza formato US 1,500.25", IllegalArgumentException.class, new ThrowingRunnable() {
            @Override public void run() {
                MoneyUtils.parseFormPositiveMajorToMinor("1,500.25", 2, MoneyUtils.DecimalConvention.COMMA_DECIMAL);
            }
        });
        assertThrows("COMMA rechaza punto decimal 1.50", IllegalArgumentException.class, new ThrowingRunnable() {
            @Override public void run() {
                MoneyUtils.parseFormPositiveMajorToMinor("1.50", 2, MoneyUtils.DecimalConvention.COMMA_DECIMAL);
            }
        });
        assertThrows("COMMA rechaza precisión excesiva 10,125 en escala 2", IllegalArgumentException.class, new ThrowingRunnable() {
            @Override public void run() {
                MoneyUtils.parseFormPositiveMajorToMinor("10,125", 2, MoneyUtils.DecimalConvention.COMMA_DECIMAL);
            }
        });

        assertEquals("Formato editable DOT para 150025", "1500.25",
                MoneyUtils.formatMinorForFormInput(150025L, 2, MoneyUtils.DecimalConvention.DOT_DECIMAL));
        assertEquals("Formato editable COMMA para 150025", "1500,25",
                MoneyUtils.formatMinorForFormInput(150025L, 2, MoneyUtils.DecimalConvention.COMMA_DECIMAL));
        assertEquals("Tasa positiva con COMMA 7,75", new BigDecimal("7.75"),
                MoneyUtils.parseFormPositiveRate("7,75", MoneyUtils.DecimalConvention.COMMA_DECIMAL));
    }

    private static void testBackupCryptoV2AndCompat() throws Exception {
        System.out.println("\n--- 6.2 BackupCrypto v2 (12+ chars, KDF versionada, compat v1 y límites DoS) ---");

        assertThrows("Nuevo respaldo rechaza contraseña < 12 caracteres", IllegalArgumentException.class, new ThrowingRunnable() {
            @Override public void run() throws Exception {
                BackupCrypto.encryptNewBackup("{\"test\":1}", "corta12345".toCharArray());
            }
        });

        String payload = "{\"schema_version\":6,\"app\":\"Argon\",\"transactions\":[{\"uuid\":\"u1\",\"base_amount_minor\":25000}]}";
        char[] strongPwd = "ArgonSeguro!2026".toCharArray();

        long t0 = System.nanoTime();
        final BackupCrypto.EncryptedPayload encV2 = BackupCrypto.encryptNewBackup(payload, strongPwd);
        long encMs = (System.nanoTime() - t0) / 1_000_000L;

        assertEquals("Cifrado nuevo usa crypto_version 2", BackupCrypto.CRYPTO_VERSION_V2, encV2.version);
        assertEquals("Cifrado nuevo usa 150k iteraciones PBKDF2", BackupCrypto.PBKDF2_ITERATIONS_V2, encV2.iterations);

        long t1 = System.nanoTime();
        String decV2 = BackupCrypto.decrypt(encV2, "ArgonSeguro!2026".toCharArray());
        long decMs = (System.nanoTime() - t1) / 1_000_000L;
        assertEquals("Descifrado v2 recupera payload exacto (enc=" + encMs + "ms, dec=" + decMs + "ms)", payload, decV2);

        // Legacy v1 compatibility (4+ chars, 100k iterations)
        BackupCrypto.EncryptedPayload encV1 = BackupCrypto.encrypt(payload, "legacy6".toCharArray());
        assertEquals("Compatibilidad v1 conserva crypto_version 1", BackupCrypto.CRYPTO_VERSION_V1, encV1.version);
        assertEquals("Descifrado v1 sigue funcionando", payload,
                BackupCrypto.decrypt(encV1, "legacy6".toCharArray()));

        // Wrong password rejected
        assertThrows("Contraseña incorrecta rechazada en v2", java.security.GeneralSecurityException.class, new ThrowingRunnable() {
            @Override public void run() throws Exception {
                BackupCrypto.decrypt(encV2, "OtraClaveIncorrecta123".toCharArray());
            }
        });

        // Tampered ciphertext rejected
        final byte[] tampered = encV2.ciphertext.clone();
        tampered[0] ^= 0x55;
        final BackupCrypto.EncryptedPayload tamperedPayload = new BackupCrypto.EncryptedPayload(
                encV2.version, encV2.iterations, encV2.salt, encV2.iv, tampered);
        assertThrows("Ciphertext alterado rechazado por AES-GCM", java.security.GeneralSecurityException.class, new ThrowingRunnable() {
            @Override public void run() throws Exception {
                BackupCrypto.decrypt(tamperedPayload, "ArgonSeguro!2026".toCharArray());
            }
        });

        // DoS KDF bounds checks
        final BackupCrypto.EncryptedPayload tooManyIters = new BackupCrypto.EncryptedPayload(
                2, 9_000_000, encV2.salt, encV2.iv, encV2.ciphertext);
        assertThrows("Rechaza archivo no confiable con iteraciones KDF excesivas (DoS)", java.security.GeneralSecurityException.class, new ThrowingRunnable() {
            @Override public void run() throws Exception {
                BackupCrypto.decrypt(tooManyIters, "ArgonSeguro!2026".toCharArray());
            }
        });

        final BackupCrypto.EncryptedPayload tooFewIters = new BackupCrypto.EncryptedPayload(
                2, 100, encV2.salt, encV2.iv, encV2.ciphertext);
        assertThrows("Rechaza archivo con iteraciones KDF inseguramente bajas", java.security.GeneralSecurityException.class, new ThrowingRunnable() {
            @Override public void run() throws Exception {
                BackupCrypto.decrypt(tooFewIters, "ArgonSeguro!2026".toCharArray());
            }
        });
    }

    private static void testAtomicSnapshotStore() throws Exception {
        System.out.println("\n--- 6.3 AtomicSnapshotStore (escritura atómica, verificación, retención y errores explícitos) ---");

        File tmpBase = new File(System.getProperty("java.io.tmpdir"), "argon_snap_test_" + System.nanoTime());
        assertTrue("Directorio temporal creado", tmpBase.mkdirs());
        try {
            // Write 5 consecutive snapshots and verify retention cap of 3
            for (int i = 1; i <= 5; i++) {
                String content = "{\"snapshot_index\":" + i + ",\"data\":\"ok_" + i + "\"}";
                AtomicSnapshotStore.writeAtomicAndVerify(tmpBase, content);
            }
            assertTrue("Existe snapshot primario válido", AtomicSnapshotStore.hasValidPrimarySnapshot(tmpBase));
            assertEquals("Política de retención limita copias locales a 3",
                    AtomicSnapshotStore.MAX_RETENTION_COPIES,
                    AtomicSnapshotStore.countSnapshots(tmpBase));
            assertEquals("Snapshot primario corresponde exactamente al último guardado (#5)",
                    "{\"snapshot_index\":5,\"data\":\"ok_5\"}",
                    AtomicSnapshotStore.readPrimarySnapshot(tmpBase, 1024 * 1024));

            // Clear removes all copies
            AtomicSnapshotStore.clearAllSnapshots(tmpBase);
            assertEquals("Limpieza elimina todas las copias", 0, AtomicSnapshotStore.countSnapshots(tmpBase));
            assertTrue("Sin snapshot válido tras limpieza", !AtomicSnapshotStore.hasValidPrimarySnapshot(tmpBase));

            // Fail-loudly when base directory is blocked by a regular file (simulating unwritable/corrupt storage)
            final File blockingFile = new File(tmpBase, "not_a_dir");
            FileOutputStream fos = new FileOutputStream(blockingFile);
            try {
                fos.write(1);
            } finally {
                fos.close();
            }
            assertThrows("Falla explícitamente (nunca silenciosamente) ante ruta no escribible", IOException.class, new ThrowingRunnable() {
                @Override public void run() throws Exception {
                    AtomicSnapshotStore.writeAtomicAndVerify(blockingFile, "{\"test\":true}");
                }
            });
        } finally {
            deleteRecursive(tmpBase);
        }
    }

    private static void testDomainInvalidationBus() {
        System.out.println("\n--- 6.4 DomainInvalidationBus (invalidación selectiva y coalescing) ---");

        DomainInvalidationBus bus = new DomainInvalidationBus();
        for (DomainInvalidationBus.Domain d : DomainInvalidationBus.Domain.values()) {
            bus.markClean(d);
        }

        final AtomicInteger callbackCount = new AtomicInteger(0);
        bus.setListener(new DomainInvalidationBus.InvalidationListener() {
            @Override
            public void onDomainsInvalidated(Set<DomainInvalidationBus.Domain> invalidatedDomains) {
                callbackCount.incrementAndGet();
            }
        });

        bus.invalidate(DomainInvalidationBus.Domain.PLANNING);
        assertTrue("PLANNING marcado dirty", bus.isDirty(DomainInvalidationBus.Domain.PLANNING));
        assertTrue("TRANSACTIONS permanece limpio tras cambio de PLANNING", !bus.isDirty(DomainInvalidationBus.Domain.TRANSACTIONS));
        assertTrue("consumeDirty devuelve true la primera vez", bus.consumeDirty(DomainInvalidationBus.Domain.PLANNING));
        assertTrue("consumeDirty devuelve false si ya fue consumido", !bus.consumeDirty(DomainInvalidationBus.Domain.PLANNING));

        // Coalesced batch
        int before = callbackCount.get();
        bus.beginBatch();
        bus.invalidate(DomainInvalidationBus.Domain.DASHBOARD);
        bus.invalidate(DomainInvalidationBus.Domain.TRANSACTIONS);
        bus.invalidate(DomainInvalidationBus.Domain.DASHBOARD);
        bus.invalidate(DomainInvalidationBus.Domain.ANALYTICS);
        assertEquals("Durante batch no se dispara ningún refresco prematuro", before, callbackCount.get());
        bus.endBatch();
        assertEquals("Al cerrar batch se dispara exactamente 1 notificación coalescida", before + 1, callbackCount.get());
    }

    private static void testPaginationAndDateGrouping() {
        System.out.println("\n--- 6.5 Paginación Incremental y Agrupación por Fecha ---");

        List<Transaction> txs = generateSyntheticTransactions(125);
        CurrencyItem gtq = new CurrencyItem("GTQ", "Q", "Quetzal", 2, "1", "2026-12-01", 1);
        TransactionFilterUtils.FilterCriteria criteria = new TransactionFilterUtils.FilterCriteria();
        criteria.sortBy = TransactionFilterUtils.SORT_DATE_DESC;

        TransactionsPageSnapshot page1 = TransactionsPageSnapshot.buildPage(
                "2026-12", gtq, 500000L, 200000L, txs, criteria, 50);
        assertEquals("Página 1 devuelve exactamente 50 elementos", 50, page1.visibleTransactions.size());
        assertEquals("Total filtrado es 125", 125, page1.totalFilteredCount);
        assertTrue("hasMore es true cuando faltan elementos", page1.hasMore);
        assertTrue("Agrupación por fecha genera grupos no vacíos", !page1.dateGroups.isEmpty());

        TransactionsPageSnapshot pageAll = TransactionsPageSnapshot.buildPage(
                "2026-12", gtq, 500000L, 200000L, txs, criteria, 150);
        assertEquals("Página de 150 devuelve todos los 125 elementos", 125, pageAll.visibleTransactions.size());
        assertTrue("hasMore es false cuando se muestran todos", !pageAll.hasMore);
    }

    private static void runSyntheticPerformanceBenchmarks() {
        System.out.println("\n--- 6.6 Benchmark Sintético de Rendimiento (100 / 1,000 / 10,000 movimientos) ---");
        CurrencyItem gtq = new CurrencyItem("GTQ", "Q", "Quetzal", 2, "1", "2026-12-01", 1);
        Map<Long, String> acctNames = new HashMap<>();
        acctNames.put(1L, "Banco Principal");
        acctNames.put(2L, "Tarjeta Crédito");

        int[] sizes = new int[]{100, 1000, 10000};
        for (int n : sizes) {
            List<Transaction> dataset = generateSyntheticTransactions(n);

            TransactionFilterUtils.FilterCriteria c = new TransactionFilterUtils.FilterCriteria();
            c.searchQuery = "Super";
            c.sortBy = TransactionFilterUtils.SORT_DATE_DESC;

            long t0 = System.nanoTime();
            TransactionsPageSnapshot page = TransactionsPageSnapshot.buildPage(
                    "2026-12", gtq, 0L, 0L, dataset, c, 50);
            double pageMs = (System.nanoTime() - t0) / 1_000_000.0;

            long t1 = System.nanoTime();
            LocalAnalyticsEngine.DailyExpenseStats stats = LocalAnalyticsEngine.computeDailyExpenseStats(
                    "2026-11-03", "2026-12-02", "GTQ", dataset);
            double statsMs = (System.nanoTime() - t1) / 1_000_000.0;

            long t2 = System.nanoTime();
            List<LocalAnalyticsEngine.CategoryIqrReport> iqr = LocalAnalyticsEngine.detectUnusualExpensesByCategory(
                    "GTQ", dataset, LocalAnalyticsEngine.DEFAULT_MIN_IQR_SAMPLE, Collections.<String>emptySet());
            double iqrMs = (System.nanoTime() - t2) / 1_000_000.0;

            long t3 = System.nanoTime();
            String csv = CsvExportUtils.exportTransactionsToCsv(dataset, acctNames, true);
            double csvMs = (System.nanoTime() - t3) / 1_000_000.0;

            System.out.printf(Locale.US,
                    "  [BENCH N=%5d] page50=%.2f ms (hits=%d, groups=%d) | dailyStats=%.2f ms | iqr=%.2f ms (cats=%d) | csv=%.2f ms (bytes=%d)%n",
                    n, pageMs, page.totalFilteredCount, page.dateGroups.size(),
                    statsMs, iqrMs, iqr.size(), csvMs, csv.length());

            assertTrue("Benchmark N=" + n + " paginación completó con grupos válidos", page.visibleTransactions.size() <= 50);
            assertEquals("Benchmark N=" + n + " dailyStats cubre 30 días", 30, stats.totalDays);
            assertTrue("Benchmark N=" + n + " CSV generado no vacío", csv.length() > 100);
        }
    }

    private static List<Transaction> generateSyntheticTransactions(int count) {
        String[] cats = new String[]{"Alimentación", "Transporte", "Servicios", "Salud", "Ocio", "Supermercado"};
        String[] descs = new String[]{"Supermercado La Torre", "Uber viaje", "Café local", "Farmacia", "Recibo luz", "Restaurante"};
        List<Transaction> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int monthOffset = i % 12; // 2026-01 .. 2026-12
            int month = 12 - monthOffset;
            int day = (i % 28) + 1;
            String ym = String.format(Locale.US, "2026-%02d", month);
            String dt = String.format(Locale.US, "%s-%02d %02d:%02d:00", ym, day, (i % 23), (i % 59));
            boolean isIncome = (i % 15 == 0);
            long minor = isIncome ? 250000L : (1500L + ((i * 73L) % 18000L));
            if (!isIncome && i % 97 == 0) minor = 95000L; // synthetic outlier
            Transaction t = new Transaction(
                    "syn-" + i,
                    isIncome ? Transaction.TYPE_INCOME : Transaction.TYPE_EXPENSE,
                    (i % 2 == 0) ? 1L : 2L,
                    null,
                    null,
                    minor,
                    "GTQ",
                    2,
                    minor,
                    "GTQ",
                    2,
                    "1",
                    cats[i % cats.length],
                    descs[i % descs.length],
                    dt,
                    ym,
                    (i % 20 == 0) ? 1 : 0,
                    Transaction.SOURCE_MANUAL,
                    null
            );
            t.id = i + 1L;
            list.add(t);
        }
        return list;
    }

    private static void deleteRecursive(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) {
                for (File c : children) deleteRecursive(c);
            }
        }
        f.delete();
    }
}
