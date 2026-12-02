package com.controlgastos.argon;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Atomic local pre-restore snapshot storage with write-sync-verify, retention policy,
 * and strict error propagation (Phase 6 — P0).
 *
 * Policy notes:
 * - Stored exclusively inside app-private directory (never external/shared storage).
 * - Contains unencrypted local JSON snapshot so revert works offline without requiring password entry;
 *   retention is strictly capped at MAX_RETENTION_COPIES (3) and user can purge snapshots at any time.
 * - Never swallows I/O errors: if atomic write or read-back verification fails, throws IOException
 *   so the caller aborts restoration BEFORE modifying SQLite.
 */
public final class AtomicSnapshotStore {

    public static final String PRIMARY_SNAPSHOT_NAME = "pre_restore_snapshot.json";
    public static final String TEMP_SNAPSHOT_NAME = "pre_restore_snapshot.json.tmp";
    public static final int MAX_RETENTION_COPIES = 3;

    private AtomicSnapshotStore() {}

    /**
     * Atomically writes `jsonContent` to `directory/pre_restore_snapshot.json`, fsyncs to disk,
     * verifies byte-for-byte recoverability, rotates up to MAX_RETENTION_COPIES previous snapshots,
     * and throws IOException on ANY failure.
     */
    public static File writeAtomicAndVerify(File directory, String jsonContent) throws IOException {
        if (directory == null || !directory.exists() || !directory.isDirectory()) {
            throw new IOException("Directorio privado de snapshots inaccesible.");
        }
        if (!directory.canWrite()) {
            throw new IOException("Sin permisos de escritura en el almacenamiento privado para guardar la copia previa.");
        }
        if (jsonContent == null || jsonContent.trim().isEmpty()) {
            throw new IOException("El contenido del snapshot previo está vacío.");
        }
        String trimmed = jsonContent.trim();
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) {
            throw new IOException("El snapshot previo no tiene estructura JSON válida.");
        }

        byte[] expectedBytes = jsonContent.getBytes(StandardCharsets.UTF_8);
        File tmpFile = new File(directory, TEMP_SNAPSHOT_NAME);
        File targetFile = new File(directory, PRIMARY_SNAPSHOT_NAME);

        // 1. Write completely to temporary file + fsync
        FileOutputStream fos = null;
        try {
            fos = new FileOutputStream(tmpFile, false);
            fos.write(expectedBytes);
            fos.flush();
            fos.getFD().sync();
        } catch (IOException ioe) {
            safeDelete(tmpFile);
            throw new IOException("No se pudo escribir la copia previa de seguridad (verifica el espacio disponible): " + ioe.getMessage(), ioe);
        } finally {
            if (fos != null) {
                try { fos.close(); } catch (IOException ignored) {}
            }
        }

        // 2. Verify temporary file is readable and matches expected bytes exactly BEFORE replacing target
        byte[] verifiedTmp = readAllBytesStrict(tmpFile, expectedBytes.length + 64);
        if (!Arrays.equals(expectedBytes, verifiedTmp)) {
            safeDelete(tmpFile);
            throw new IOException("Verificación fallida al guardar la copia previa: contenido truncado o inconsistente.");
        }

        // 3. Rotate existing snapshot into bounded retention ring (pre_restore_snapshot_1.json .. N-1)
        rotateRetentionRing(directory, targetFile);

        // 4. Atomically move temp file to primary snapshot location
        if (!tmpFile.renameTo(targetFile)) {
            // On some filesystems renameTo fails if target still exists; delete old target and retry once
            if (targetFile.exists()) {
                safeDelete(targetFile);
            }
            if (!tmpFile.renameTo(targetFile)) {
                safeDelete(tmpFile);
                throw new IOException("No se pudo confirmar atómicamente la copia previa de seguridad.");
            }
        }

        // 5. Final read-back verification on committed file
        if (!targetFile.exists() || targetFile.length() != expectedBytes.length) {
            throw new IOException("La copia previa confirmada no superó la comprobación de tamaño.");
        }
        return targetFile;
    }

    public static String readPrimarySnapshot(File directory, int maxBytes) throws IOException {
        File target = new File(directory, PRIMARY_SNAPSHOT_NAME);
        if (!target.exists() || target.length() <= 10) {
            throw new IOException("No existe una copia previa válida para revertir.");
        }
        byte[] bytes = readAllBytesStrict(target, maxBytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    public static boolean hasValidPrimarySnapshot(File directory) {
        if (directory == null) return false;
        File target = new File(directory, PRIMARY_SNAPSHOT_NAME);
        return target.exists() && target.isFile() && target.length() > 10;
    }

    public static int countSnapshots(File directory) {
        if (directory == null || !directory.exists()) return 0;
        int count = 0;
        if (hasValidPrimarySnapshot(directory)) count++;
        for (int i = 1; i < MAX_RETENTION_COPIES; i++) {
            File f = new File(directory, retentionFileName(i));
            if (f.exists() && f.isFile() && f.length() > 10) count++;
        }
        return count;
    }

    public static int clearAllSnapshots(File directory) {
        if (directory == null || !directory.exists()) return 0;
        int deleted = 0;
        if (safeDelete(new File(directory, PRIMARY_SNAPSHOT_NAME))) deleted++;
        safeDelete(new File(directory, TEMP_SNAPSHOT_NAME));
        for (int i = 1; i <= MAX_RETENTION_COPIES + 2; i++) {
            if (safeDelete(new File(directory, retentionFileName(i)))) deleted++;
        }
        return deleted;
    }

    private static void rotateRetentionRing(File directory, File currentPrimary) {
        // Delete oldest beyond retention cap
        int maxBackupSlot = MAX_RETENTION_COPIES - 1; // e.g., slots 1 and 2 (+ primary = 3 total)
        if (maxBackupSlot < 1) {
            safeDelete(currentPrimary);
            return;
        }
        safeDelete(new File(directory, retentionFileName(maxBackupSlot)));
        for (int i = maxBackupSlot - 1; i >= 1; i--) {
            File older = new File(directory, retentionFileName(i));
            File dest = new File(directory, retentionFileName(i + 1));
            if (older.exists()) {
                safeDelete(dest);
                older.renameTo(dest);
            }
        }
        if (currentPrimary.exists()) {
            File slot1 = new File(directory, retentionFileName(1));
            safeDelete(slot1);
            currentPrimary.renameTo(slot1);
        }
    }

    private static String retentionFileName(int slot) {
        return "pre_restore_snapshot_" + slot + ".json";
    }

    private static byte[] readAllBytesStrict(File file, int maxBytes) throws IOException {
        FileInputStream fis = new FileInputStream(file);
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            int total = 0;
            while ((n = fis.read(buf)) != -1) {
                total += n;
                if (total > maxBytes) {
                    throw new IOException("El archivo de snapshot supera el límite de seguridad permitido.");
                }
                baos.write(buf, 0, n);
            }
            return baos.toByteArray();
        } finally {
            try { fis.close(); } catch (IOException ignored) {}
        }
    }

    private static boolean safeDelete(File f) {
        return f != null && f.exists() && f.delete();
    }
}
