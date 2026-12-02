package com.controlgastos.argon.backup;

import com.controlgastos.argon.BackupCrypto;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Pure-Java policy and verification helpers for Phase 9 Iteration 1:
 * Optional Cloud Backup via Android Storage Access Framework (SAF) — 100% offline in Argon (no INTERNET).
 *
 * Enforces:
 * - Encrypted-only exports with `.argonbackup` extension and >= 12-char password (never plaintext).
 * - Post-write read-back verification before confirming success.
 * - Bounded metadata audit trail (up to 7 confirmed exports; never deletes user/provider files).
 * - Clear error classification for cancelled picker, revoked permissions, offline provider, or write failure.
 */
public final class CloudSafBackupPolicy {

    public static final String ARGON_BACKUP_EXTENSION = ".argonbackup";
    public static final String SETTING_LAST_CLOUD_AT = "cloud_saf_last_backup_at";
    public static final String SETTING_CLOUD_HISTORY = "cloud_saf_backup_history";
    public static final int MAX_HISTORY_RECORDS = 7;

    public static final class CloudBackupRecord {
        public final String timestamp;
        public final String fileName;
        public final long bytes;
        public final int cryptoVersion;

        public CloudBackupRecord(String timestamp, String fileName, long bytes, int cryptoVersion) {
            this.timestamp = timestamp != null ? timestamp : "";
            this.fileName = fileName != null ? fileName : "";
            this.bytes = Math.max(0L, bytes);
            this.cryptoVersion = cryptoVersion;
        }
    }

    private CloudSafBackupPolicy() {}

    public static String suggestCloudBackupFilename(String compactDateTime) {
        String stamp = (compactDateTime != null && !compactDateTime.trim().isEmpty())
                ? compactDateTime.trim().replaceAll("[^0-9A-Za-z_-]", "")
                : "copia";
        return "argon_respaldo_" + stamp + ARGON_BACKUP_EXTENSION;
    }

    public static boolean hasArgonBackupExtension(String fileName) {
        return fileName != null && fileName.trim().toLowerCase().endsWith(ARGON_BACKUP_EXTENSION);
    }

    /**
     * Strictly enforces encrypted-only export policy for Cloud/SAF backups.
     */
    public static void validateCloudExportPassword(char[] password) {
        if (password == null || password.length == 0) {
            throw new IllegalArgumentException(
                    "Los respaldos en nube (.argonbackup) siempre deben ir cifrados con contraseña.");
        }
        if (password.length < BackupCrypto.MIN_NEW_PASSWORD_LENGTH) {
            throw new IllegalArgumentException(
                    "Usa una contraseña de al menos " + BackupCrypto.MIN_NEW_PASSWORD_LENGTH
                            + " caracteres (la recuperación depende exclusivamente de ti).");
        }
    }

    /**
     * Verifies that bytes read back from the SAF provider after writing:
     * 1. Are non-empty and match the exact written payload byte-for-byte.
     * 2. Represent an encrypted Argon v2 envelope (never plaintext financial data!).
     */
    public static void verifyEncryptedEnvelopeBytes(byte[] readBackBytes, byte[] expectedWrittenBytes) throws IOException {
        if (readBackBytes == null || readBackBytes.length == 0) {
            throw new IOException("Verificación fallida: el archivo creado en el proveedor aparece vacío.");
        }
        if (expectedWrittenBytes == null || !Arrays.equals(readBackBytes, expectedWrittenBytes)) {
            throw new IOException("Verificación fallida: el archivo leído del proveedor no coincide con los datos escritos (posible escritura incompleta).");
        }
        String text = new String(readBackBytes, StandardCharsets.UTF_8).trim();
        if (!text.startsWith("{") || !text.endsWith("}")) {
            throw new IOException("Verificación fallida: estructura de sobre cifrado inválida.");
        }
        if (!text.contains("\"encrypted\"")
                || !text.contains("\"ciphertext_b64\"")
                || !text.contains("\"salt_b64\"")
                || !text.contains("\"iv_b64\"")) {
            throw new IOException("Verificación fallida: el archivo no contiene los metadatos de cifrado AES-GCM esperados.");
        }
        // Guardrail: ensure sensitive plaintext arrays never leaked into a cloud export
        if (text.contains("\"transactions\"") || text.contains("\"savings_goals\"") || text.contains("\"accounts\"")) {
            throw new IOException("Bloqueo de seguridad: se detectaron datos sin cifrar en un archivo .argonbackup.");
        }
    }

    /**
     * Classifies SAF / ContentResolver exceptions into clear, honest Spanish feedback.
     */
    public static String classifySafIoError(Throwable error) {
        if (error == null) {
            return "Error desconocido al acceder al proveedor de archivos.";
        }
        if (error instanceof SecurityException) {
            return "Permiso revocado o denegado por el proveedor de almacenamiento. Vuelve a seleccionar el archivo o carpeta.";
        }
        if (error instanceof IllegalArgumentException) {
            return error.getMessage() != null ? error.getMessage() : "Parámetros o archivo inválido.";
        }
        String msg = error.getMessage() != null ? error.getMessage() : error.getClass().getSimpleName();
        String lower = msg.toLowerCase();
        if (lower.contains("enospc") || lower.contains("no space") || lower.contains("space")) {
            return "Espacio insuficiente en el dispositivo o proveedor destino: " + msg;
        }
        if (lower.contains("network") || lower.contains("offline") || lower.contains("timeout") || lower.contains("connect")) {
            return "El proveedor de nube no tiene conexión o no respondió (Argon sigue funcionando offline): " + msg;
        }
        return "No se pudo completar la operación con el proveedor de archivos: " + msg;
    }

    /**
     * Appends a confirmed export record keeping at most MAX_HISTORY_RECORDS (7) most recent entries.
     */
    public static List<CloudBackupRecord> appendBoundedRecord(
            List<CloudBackupRecord> existing, CloudBackupRecord latest) {
        List<CloudBackupRecord> list = new ArrayList<>();
        if (latest != null) list.add(latest);
        if (existing != null) {
            for (CloudBackupRecord r : existing) {
                if (r != null && list.size() < MAX_HISTORY_RECORDS) {
                    list.add(r);
                }
            }
        }
        return Collections.unmodifiableList(list);
    }

    public static String serializeHistory(List<CloudBackupRecord> records) {
        if (records == null || records.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        int count = 0;
        for (CloudBackupRecord r : records) {
            if (r == null) continue;
            if (count >= MAX_HISTORY_RECORDS) break;
            if (sb.length() > 0) sb.append("\n");
            String safeName = r.fileName.replace("|", "_").replace("\n", " ");
            String safeTs = r.timestamp.replace("|", "_").replace("\n", " ");
            sb.append(safeTs).append("|").append(safeName).append("|").append(r.bytes).append("|").append(r.cryptoVersion);
            count++;
        }
        return sb.toString();
    }

    public static List<CloudBackupRecord> parseHistory(String raw) {
        if (raw == null || raw.trim().isEmpty()) return Collections.emptyList();
        List<CloudBackupRecord> out = new ArrayList<>();
        String[] lines = raw.split("\\r?\\n");
        for (String line : lines) {
            if (line == null || line.trim().isEmpty()) continue;
            String[] parts = line.split("\\|");
            if (parts.length < 4) continue;
            try {
                long bytes = Long.parseLong(parts[2].trim());
                int cv = Integer.parseInt(parts[3].trim());
                out.add(new CloudBackupRecord(parts[0].trim(), parts[1].trim(), bytes, cv));
                if (out.size() >= MAX_HISTORY_RECORDS) break;
            } catch (NumberFormatException ignored) {}
        }
        return out;
    }
}
