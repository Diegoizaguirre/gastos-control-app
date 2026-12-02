package com.controlgastos.argon.backup;

import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import com.controlgastos.argon.BackupCrypto;
import com.controlgastos.argon.BackupManager;
import com.controlgastos.argon.CsvExportUtils;
import com.controlgastos.argon.DatabaseHelper;
import com.controlgastos.argon.Transaction;
import com.controlgastos.argon.data.FinanceRepository;
import com.controlgastos.argon.presentation.AsyncTaskDispatcher;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;

/**
 * Off-UI-thread coordinator for Backup export, decryption/pre-flight validation,
 * atomic restore with pre-restore snapshot verification, snapshot rollback/purge,
 * Phase 9 encrypted SAF (.argonbackup) cloud export/read-back verification,
 * and CSV serialization.
 */
public final class BackupCoordinator {

    public static final class BackupViewSummary {
        public final DatabaseHelper.BackupStats stats;
        public final boolean hasPreRestoreSnapshot;
        public final int localSnapshotCount;
        public final String lastCloudSafBackupAt;
        public final List<CloudSafBackupPolicy.CloudBackupRecord> cloudSafHistory;

        public BackupViewSummary(
                DatabaseHelper.BackupStats stats,
                boolean hasPreRestoreSnapshot,
                int localSnapshotCount,
                String lastCloudSafBackupAt,
                List<CloudSafBackupPolicy.CloudBackupRecord> cloudSafHistory) {
            this.stats = stats;
            this.hasPreRestoreSnapshot = hasPreRestoreSnapshot;
            this.localSnapshotCount = localSnapshotCount;
            this.lastCloudSafBackupAt = lastCloudSafBackupAt != null ? lastCloudSafBackupAt : "";
            this.cloudSafHistory = cloudSafHistory;
        }
    }

    public static final class CloudSafExportResult {
        public final String fileName;
        public final long writtenBytes;
        public final String timestamp;

        public CloudSafExportResult(String fileName, long writtenBytes, String timestamp) {
            this.fileName = fileName;
            this.writtenBytes = writtenBytes;
            this.timestamp = timestamp;
        }
    }

    public static final class CsvExportResult {
        public final int exportedCount;
        public final String csvContent;

        public CsvExportResult(int exportedCount, String csvContent) {
            this.exportedCount = exportedCount;
            this.csvContent = csvContent;
        }
    }

    private final Context appContext;
    private final FinanceRepository repository;
    private final AsyncTaskDispatcher dispatcher;

    public BackupCoordinator(Context context, FinanceRepository repository, AsyncTaskDispatcher dispatcher) {
        this.appContext = context.getApplicationContext();
        this.repository = repository;
        this.dispatcher = dispatcher;
    }

    public void loadBackupSummaryAsync(final AsyncTaskDispatcher.Callback<BackupViewSummary> callback) {
        dispatcher.submitLatestRead("backup_summary", new Callable<BackupViewSummary>() {
            @Override
            public BackupViewSummary call() {
                DatabaseHelper.BackupStats stats = repository.getBackupStatsFast();
                boolean hasSnap = BackupManager.hasPreRestoreSnapshot(appContext);
                int count = BackupManager.getLocalSnapshotCount(appContext);
                DatabaseHelper dbHelper = DatabaseHelper.getInstance(appContext);
                String lastCloud = dbHelper.getSetting(CloudSafBackupPolicy.SETTING_LAST_CLOUD_AT, "");
                List<CloudSafBackupPolicy.CloudBackupRecord> history =
                        CloudSafBackupPolicy.parseHistory(dbHelper.getSetting(CloudSafBackupPolicy.SETTING_CLOUD_HISTORY, ""));
                return new BackupViewSummary(stats, hasSnap, count, lastCloud, history);
            }
        }, callback);
    }

    /**
     * Phase 9 Iteration 1: Exports an encrypted-only `.argonbackup` file via SAF ContentResolver streams,
     * immediately reads it back to confirm existence, exact byte integrity, encrypted envelope format,
     * and decryptability BEFORE reporting success or recording confirmation timestamp.
     * Argon remains 100% offline with zero INTERNET permission.
     */
    public boolean exportEncryptedCloudSafAsync(
            final Uri uri,
            final char[] password,
            final AsyncTaskDispatcher.Callback<CloudSafExportResult> callback) {
        final char[] pwdCopy = password != null ? Arrays.copyOf(password, password.length) : null;
        return dispatcher.submitSerializedAction("cloud_saf_export", new Callable<CloudSafExportResult>() {
            @Override
            public CloudSafExportResult call() throws Exception {
                try {
                    CloudSafBackupPolicy.validateCloudExportPassword(pwdCopy);
                    String encryptedJson = BackupManager.createBackupJson(appContext, pwdCopy);
                    byte[] payloadBytes = encryptedJson.getBytes(StandardCharsets.UTF_8);

                    // 1. Write via ContentResolver stream (no assumed filesystem paths)
                    OutputStream os = null;
                    try {
                        os = appContext.getContentResolver().openOutputStream(uri, "wt");
                    } catch (Exception ignored) {}
                    if (os == null) {
                        os = appContext.getContentResolver().openOutputStream(uri);
                    }
                    if (os == null) {
                        throw new IOException("El proveedor de almacenamiento no abrió flujo de escritura.");
                    }
                    try {
                        os.write(payloadBytes);
                        os.flush();
                    } finally {
                        os.close();
                    }

                    // 2. Mandatory read-back verification from the SAF provider BEFORE reporting success
                    byte[] readBackBytes = readUriBytesStrict(uri);
                    CloudSafBackupPolicy.verifyEncryptedEnvelopeBytes(readBackBytes, payloadBytes);

                    // 3. Cryptographic round-trip check to guarantee the written copy is truly recoverable
                    String readBackStr = new String(readBackBytes, StandardCharsets.UTF_8);
                    String verifiedPlain = BackupManager.decryptBackupIfNeeded(readBackStr, pwdCopy);
                    if (verifiedPlain == null || !verifiedPlain.trim().startsWith("{")) {
                        throw new IOException("La verificación de descifrado devolvió un contenido inesperado.");
                    }

                    // 4. Best-effort persistable URI permission (ignore if provider does not support it)
                    try {
                        appContext.getContentResolver().takePersistableUriPermission(
                                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                    } catch (Exception ignored) {}

                    String displayName = resolveDisplayName(uri);
                    String timestamp = DatabaseHelper.getCurrentDateTime();
                    DatabaseHelper dbHelper = DatabaseHelper.getInstance(appContext);
                    List<CloudSafBackupPolicy.CloudBackupRecord> prev =
                            CloudSafBackupPolicy.parseHistory(dbHelper.getSetting(CloudSafBackupPolicy.SETTING_CLOUD_HISTORY, ""));
                    List<CloudSafBackupPolicy.CloudBackupRecord> updated =
                            CloudSafBackupPolicy.appendBoundedRecord(prev,
                                    new CloudSafBackupPolicy.CloudBackupRecord(
                                            timestamp, displayName, payloadBytes.length, BackupCrypto.CRYPTO_VERSION_V2));
                    dbHelper.setSetting(CloudSafBackupPolicy.SETTING_LAST_CLOUD_AT, timestamp);
                    dbHelper.setSetting(CloudSafBackupPolicy.SETTING_CLOUD_HISTORY,
                            CloudSafBackupPolicy.serializeHistory(updated));

                    return new CloudSafExportResult(displayName, payloadBytes.length, timestamp);
                } catch (Exception e) {
                    throw new IOException(CloudSafBackupPolicy.classifySafIoError(e), e);
                } finally {
                    if (pwdCopy != null) Arrays.fill(pwdCopy, '\0');
                }
            }
        }, callback);
    }

    private byte[] readUriBytesStrict(Uri uri) throws IOException {
        InputStream is = appContext.getContentResolver().openInputStream(uri);
        if (is == null) {
            throw new IOException("No se pudo reabrir el archivo en el proveedor para verificar su lectura.");
        }
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try {
            byte[] buf = new byte[8192];
            int n;
            int total = 0;
            while ((n = is.read(buf)) != -1) {
                total += n;
                if (total > BackupManager.MAX_BACKUP_BYTES) {
                    throw new IllegalArgumentException("El archivo supera el límite de seguridad de 15 MB.");
                }
                baos.write(buf, 0, n);
            }
        } finally {
            is.close();
        }
        return baos.toByteArray();
    }

    private String resolveDisplayName(Uri uri) {
        if (uri == null) return "respaldo.argonbackup";
        Cursor c = null;
        try {
            c = appContext.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (c != null && c.moveToFirst()) {
                String name = c.getString(0);
                if (name != null && !name.trim().isEmpty()) return name.trim();
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
        }
        String lastSeg = uri.getLastPathSegment();
        return (lastSeg != null && !lastSeg.trim().isEmpty()) ? lastSeg.trim() : "respaldo.argonbackup";
    }

    public boolean createBackupJsonAsync(final char[] password, final AsyncTaskDispatcher.Callback<String> callback) {
        final char[] pwdCopy = password != null ? Arrays.copyOf(password, password.length) : null;
        return dispatcher.submitSerializedAction("backup_create", new Callable<String>() {
            @Override
            public String call() throws Exception {
                try {
                    return BackupManager.createBackupJson(appContext, pwdCopy);
                } finally {
                    if (pwdCopy != null) Arrays.fill(pwdCopy, '\0');
                }
            }
        }, callback);
    }

    public boolean exportBackupToUriAsync(final Uri uri, final char[] password, final AsyncTaskDispatcher.Callback<Boolean> callback) {
        final char[] pwdCopy = password != null ? Arrays.copyOf(password, password.length) : null;
        final boolean encrypted = pwdCopy != null && pwdCopy.length > 0;
        return dispatcher.submitSerializedAction("backup_export_uri", new Callable<Boolean>() {
            @Override
            public Boolean call() throws Exception {
                try {
                    String json = BackupManager.createBackupJson(appContext, pwdCopy);
                    OutputStream os = appContext.getContentResolver().openOutputStream(uri);
                    if (os == null) {
                        throw new IllegalStateException("No se pudo abrir el destino para escribir el respaldo.");
                    }
                    try {
                        os.write(json.getBytes(StandardCharsets.UTF_8));
                        os.flush();
                    } finally {
                        os.close();
                    }
                    return encrypted;
                } finally {
                    if (pwdCopy != null) Arrays.fill(pwdCopy, '\0');
                }
            }
        }, callback);
    }

    public boolean readBackupFromUriAsync(final Uri uri, final AsyncTaskDispatcher.Callback<String> callback) {
        return dispatcher.submitSerializedAction("backup_read_uri", new Callable<String>() {
            @Override
            public String call() throws Exception {
                try {
                    return new String(readUriBytesStrict(uri), StandardCharsets.UTF_8);
                } catch (Exception e) {
                    throw new IOException(CloudSafBackupPolicy.classifySafIoError(e), e);
                }
            }
        }, callback);
    }

    public boolean decryptAndValidateAsync(
            final String rawContent,
            final char[] password,
            final AsyncTaskDispatcher.Callback<BackupManager.ValidatedBackupPlan> callback) {
        final char[] pwdCopy = password != null ? Arrays.copyOf(password, password.length) : null;
        return dispatcher.submitSerializedAction("backup_validate", new Callable<BackupManager.ValidatedBackupPlan>() {
            @Override
            public BackupManager.ValidatedBackupPlan call() throws Exception {
                try {
                    String decrypted = BackupManager.decryptBackupIfNeeded(rawContent, pwdCopy);
                    return BackupManager.validateAndPreparePlan(appContext, decrypted);
                } finally {
                    if (pwdCopy != null) Arrays.fill(pwdCopy, '\0');
                }
            }
        }, callback);
    }

    public boolean executeRestoreAsync(
            final BackupManager.ValidatedBackupPlan plan,
            final int mode,
            final boolean skipLegacyMatches,
            final boolean createPreSnapshot,
            final AsyncTaskDispatcher.Callback<String> callback) {
        return dispatcher.submitSerializedAction("backup_restore", new Callable<String>() {
            @Override
            public String call() throws Exception {
                return BackupManager.executeValidatedPlanAtomic(
                        appContext, plan, mode, skipLegacyMatches, createPreSnapshot);
            }
        }, callback);
    }

    public boolean revertLastRestoreAsync(final AsyncTaskDispatcher.Callback<String> callback) {
        return dispatcher.submitSerializedAction("backup_revert", new Callable<String>() {
            @Override
            public String call() throws Exception {
                return BackupManager.revertLastRestore(appContext);
            }
        }, callback);
    }

    public boolean clearLocalSnapshotsAsync(final AsyncTaskDispatcher.Callback<Boolean> callback) {
        return dispatcher.submitSerializedAction("backup_clear_snapshots", new Callable<Boolean>() {
            @Override
            public Boolean call() {
                BackupManager.clearLocalSnapshots(appContext);
                return Boolean.TRUE;
            }
        }, callback);
    }

    public boolean exportCsvToUriAsync(final Uri uri, final AsyncTaskDispatcher.Callback<Integer> callback) {
        return dispatcher.submitSerializedAction("csv_export_uri", new Callable<Integer>() {
            @Override
            public Integer call() throws Exception {
                List<Transaction> allTxs = repository.getTransactions(null, null, 0);
                Map<Long, String> accountNames = repository.getAccountNamesMap();
                String csv = CsvExportUtils.exportTransactionsToCsv(allTxs, accountNames, true);
                OutputStream os = appContext.getContentResolver().openOutputStream(uri);
                if (os == null) {
                    throw new IllegalStateException("No se pudo abrir el destino para escribir el CSV.");
                }
                try {
                    os.write(csv.getBytes(StandardCharsets.UTF_8));
                    os.flush();
                } finally {
                    os.close();
                }
                return allTxs.size();
            }
        }, callback);
    }

    public boolean buildCsvForShareAsync(final AsyncTaskDispatcher.Callback<CsvExportResult> callback) {
        return dispatcher.submitSerializedAction("csv_share", new Callable<CsvExportResult>() {
            @Override
            public CsvExportResult call() {
                List<Transaction> allTxs = repository.getTransactions(null, null, 0);
                Map<Long, String> accountNames = repository.getAccountNamesMap();
                String csv = CsvExportUtils.exportTransactionsToCsv(allTxs, accountNames, true);
                return new CsvExportResult(allTxs.size(), csv);
            }
        }, callback);
    }
}
