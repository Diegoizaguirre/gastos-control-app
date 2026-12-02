package com.controlgastos.argon;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;

/**
 * Optional local device-credential / biometric app lock (Phase 10 — v3.0.0).
 * Uses Android API 21+ KeyguardManager.createConfirmDeviceCredentialIntent so fingerprint,
 * face unlock, PIN, pattern, or device password work natively offline with zero external libraries.
 */
public final class AppLockManager {

    public static final int REQ_CONFIRM_DEVICE_CREDENTIAL = 5099;
    public static final String SETTING_APP_LOCK_ENABLED = "app_lock_enabled";
    private static final long GRACE_PERIOD_MS = 30_000L; // Avoid re-locking during quick SAF picker switches

    private boolean unlockedInSession = false;
    private boolean awaitingCredentialResult = false;
    private long lastBackgroundedUptimeMs = 0L;

    public static boolean isDeviceSecurityConfigured(Context context) {
        if (context == null) return false;
        KeyguardManager km = (KeyguardManager) context.getSystemService(Context.KEYGUARD_SERVICE);
        if (km == null) return false;
        try {
            return km.isKeyguardSecure();
        } catch (Exception e) {
            return false;
        }
    }

    public boolean isUnlocked() {
        return unlockedInSession;
    }

    public void markBackgrounded() {
        if (!awaitingCredentialResult) {
            lastBackgroundedUptimeMs = SystemClock.uptimeMillis();
        }
    }

    public void markUnlocked() {
        unlockedInSession = true;
        awaitingCredentialResult = false;
        lastBackgroundedUptimeMs = 0L;
    }

    public void markCredentialCancelled() {
        awaitingCredentialResult = false;
        unlockedInSession = false;
    }

    public boolean shouldPromptUnlock(DatabaseHelper db) {
        if (db == null || !db.isAppLockEnabled()) return false;
        if (awaitingCredentialResult) return false;
        if (!unlockedInSession) return true;
        if (lastBackgroundedUptimeMs > 0L) {
            long elapsed = SystemClock.uptimeMillis() - lastBackgroundedUptimeMs;
            if (elapsed >= GRACE_PERIOD_MS) {
                unlockedInSession = false;
                return true;
            }
        }
        return false;
    }

    /**
     * Launches the OS biometric / PIN / pattern confirmation screen.
     * Returns true if launched, false if the device has no secure lock screen configured.
     */
    @SuppressWarnings("deprecation")
    public boolean launchDeviceCredentialPrompt(Activity activity) {
        if (activity == null) return false;
        KeyguardManager km = (KeyguardManager) activity.getSystemService(Context.KEYGUARD_SERVICE);
        if (km == null || !km.isKeyguardSecure()) {
            unlockedInSession = true;
            return false;
        }
        try {
            Intent intent = km.createConfirmDeviceCredentialIntent(
                    "Desbloquear Control de gastos Argon",
                    "Confirma tu huella, rostro, PIN o patrón para acceder a tus finanzas locales.");
            if (intent == null) {
                unlockedInSession = true;
                return false;
            }
            awaitingCredentialResult = true;
            activity.startActivityForResult(intent, REQ_CONFIRM_DEVICE_CREDENTIAL);
            return true;
        } catch (Exception e) {
            awaitingCredentialResult = false;
            unlockedInSession = true;
            return false;
        }
    }
}
