package com.controlgastos.argon.backup;

import android.content.Context;
import android.net.Uri;

import com.controlgastos.argon.BackupManager;
import com.controlgastos.argon.CsvExportUtils;
import com.controlgastos.argon.DatabaseHelper;
import com.controlgastos.argon.Transaction;
import com.controlgastos.argon.data.FinanceRepository;
import com.controlgastos.argon.presentation.AsyncTaskDispatcher;

import java.io.ByteArrayOutputStream;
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
 * and CSV serialization (Phase 6 — P0/P1).
 */
public final class BackupCoordinator {

    public static final class BackupViewSummary {
        public final DatabaseHelper.BackupStats stats;
        public final boolean hasPreRestoreSnapshot;
        public final int localSnapshotCount;

        public BackupViewSummary(DatabaseHelper.BackupStats stats, boolean hasPreRestoreSnapshot, int localSnapshotCount) {
            this.stats = stats;
            this.hasPreRestoreSnapshot = hasPreRestoreSnapshot;
            this.localSnapshotCount = localSnapshotCount;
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
                return new BackupViewSummary(stats, hasSnap, count);
            }
        }, callback);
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
                InputStream is = appContext.getContentResolver().openInputStream(uri);
                if (is == null) {
                    throw new IllegalStateException("No se pudo abrir el archivo seleccionado.");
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
                return new String(baos.toByteArray(), StandardCharsets.UTF_8);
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
