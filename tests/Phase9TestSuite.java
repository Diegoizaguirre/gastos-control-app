package com.controlgastos.argon;

import com.controlgastos.argon.backup.CloudSafBackupPolicy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Phase 9 Verification Suite — Optional Cloud SAF Backup (.argonbackup encrypted-only,
 * read-back verification, error classification, bounded 7-entry history & offline zero-INTERNET guarantee) (v2.4.0).
 */
public class Phase9TestSuite {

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
        System.out.println("=== EJECUTANDO SUITE DE PRUEBAS UNITARIAS FASE 9 (v2.4.0) ===");

        testEncryptedOnlyAndExtensionPolicy();
        testReadBackEnvelopeVerification();
        testErrorClassificationAndHistoryRetention();
        testZeroInternetPermissionPreserved();

        System.out.println("=============================================================");
        System.out.println("RESULTADO FASE 9: " + passed + " pruebas exitosas, " + failed + " fallidas.");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void testEncryptedOnlyAndExtensionPolicy() {
        System.out.println("\n--- 9.1 Política .argonbackup y Cifrado Obligatorio (12+ chars) ---");
        String suggested = CloudSafBackupPolicy.suggestCloudBackupFilename("20261202_1530");
        assertEquals("Sugiere extensión .argonbackup", "argon_respaldo_20261202_1530.argonbackup", suggested);
        assertTrue("Reconoce extensión .argonbackup", CloudSafBackupPolicy.hasArgonBackupExtension(suggested));
        assertTrue("Rechaza extensión .json como .argonbackup", !CloudSafBackupPolicy.hasArgonBackupExtension("backup.json"));

        boolean rejectedNull = false;
        try {
            CloudSafBackupPolicy.validateCloudExportPassword(null);
        } catch (IllegalArgumentException e) {
            rejectedNull = true;
        }
        assertTrue("Bloquea exportación sin contraseña en nube/SAF", rejectedNull);

        boolean rejectedShort = false;
        try {
            CloudSafBackupPolicy.validateCloudExportPassword("corta12345".toCharArray());
        } catch (IllegalArgumentException e) {
            rejectedShort = true;
        }
        assertTrue("Bloquea contraseña menor a 12 caracteres", rejectedShort);

        CloudSafBackupPolicy.validateCloudExportPassword("ClaveNubeSegura!2026".toCharArray());
        assertTrue("Acepta contraseña fuerte >= 12 caracteres", true);
    }

    private static void testReadBackEnvelopeVerification() throws Exception {
        System.out.println("\n--- 9.2 Verificación Post-Escritura (Read-Back & Bloqueo de Texto Plano) ---");
        String validEnc = "{\"app\":\"Control de gastos\",\"encrypted\":true,\"crypto_version\":2,\"kdf\":\"PBKDF2-HMAC-SHA256\",\"iterations\":150000,\"cipher\":\"AES-256-GCM\",\"salt_b64\":\"AA==\",\"iv_b64\":\"BB==\",\"ciphertext_b64\":\"CC==\"}";
        byte[] validBytes = validEnc.getBytes(StandardCharsets.UTF_8);

        CloudSafBackupPolicy.verifyEncryptedEnvelopeBytes(validBytes, validBytes);
        assertTrue("Sobre cifrado válido (*_b64 de BackupManager) verificado byte-a-byte", true);

        boolean rejectedEmpty = false;
        try {
            CloudSafBackupPolicy.verifyEncryptedEnvelopeBytes(new byte[0], validBytes);
        } catch (IOException e) {
            rejectedEmpty = true;
        }
        assertTrue("Rechaza archivo vacío leído del proveedor", rejectedEmpty);

        boolean rejectedTruncated = false;
        try {
            CloudSafBackupPolicy.verifyEncryptedEnvelopeBytes("{\"encrypted\":true}".getBytes(StandardCharsets.UTF_8), validBytes);
        } catch (IOException e) {
            rejectedTruncated = true;
        }
        assertTrue("Rechaza archivo truncado / distinto al escrito", rejectedTruncated);

        String leakedPlain = "{\"encrypted\":true,\"salt_b64\":\"A\",\"iv_b64\":\"B\",\"ciphertext_b64\":\"C\",\"transactions\":[{\"amount\":100}]}";
        byte[] leakedBytes = leakedPlain.getBytes(StandardCharsets.UTF_8);
        boolean rejectedPlain = false;
        try {
            CloudSafBackupPolicy.verifyEncryptedEnvelopeBytes(leakedBytes, leakedBytes);
        } catch (IOException e) {
            rejectedPlain = true;
        }
        assertTrue("Bloquea cualquier fuga de texto plano financiero en .argonbackup", rejectedPlain);
    }

    private static void testErrorClassificationAndHistoryRetention() {
        System.out.println("\n--- 9.3 Clasificación de Errores SAF y Retención Acotada (máx. 7) ---");
        String secMsg = CloudSafBackupPolicy.classifySafIoError(new SecurityException("Permission Denial"));
        assertTrue("Clasifica SecurityException como permiso revocado", secMsg.toLowerCase().contains("permiso revocado"));

        String netMsg = CloudSafBackupPolicy.classifySafIoError(new IOException("Provider network offline timeout"));
        assertTrue("Clasifica falta de red del proveedor sin perder modo offline", netMsg.toLowerCase().contains("offline"));

        String spcMsg = CloudSafBackupPolicy.classifySafIoError(new IOException("write failed: ENOSPC (No space left on device)"));
        assertTrue("Clasifica falta de espacio claramente", spcMsg.toLowerCase().contains("espacio insuficiente"));

        List<CloudSafBackupPolicy.CloudBackupRecord> history = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            history = CloudSafBackupPolicy.appendBoundedRecord(history,
                    new CloudSafBackupPolicy.CloudBackupRecord("2026-12-0" + (i % 9 + 1) + " 10:00:00",
                            "argon_respaldo_" + i + ".argonbackup", 1024L * i, 2));
        }
        assertEquals("Historial de copias confirmadas acotado exactamente a 7 registros",
                CloudSafBackupPolicy.MAX_HISTORY_RECORDS, history.size());
        assertEquals("Registro más reciente (#10) queda primero", "argon_respaldo_10.argonbackup", history.get(0).fileName);

        String serialized = CloudSafBackupPolicy.serializeHistory(history);
        List<CloudSafBackupPolicy.CloudBackupRecord> parsed = CloudSafBackupPolicy.parseHistory(serialized);
        assertEquals("Round-trip serialización/lectura conserva los 7 registros", 7, parsed.size());
        assertEquals("Nombre y bytes exactos recuperados", 10240L, parsed.get(0).bytes);
    }

    private static void testZeroInternetPermissionPreserved() throws Exception {
        System.out.println("\n--- 9.4 Garantía Offline (SAF sin INTERNET en Manifiesto) ---");
        String manifest = new String(Files.readAllBytes(new File("AndroidManifest.xml").toPath()), StandardCharsets.UTF_8);
        assertTrue("Fase 9 Iteración 1 mantiene cero permiso INTERNET", !manifest.contains("android.permission.INTERNET"));
        assertTrue("Manifiesto mantiene allowBackup=false", manifest.contains("android:allowBackup=\"false\""));
    }
}
