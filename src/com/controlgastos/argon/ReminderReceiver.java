package com.controlgastos.argon;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.Locale;

public class ReminderReceiver extends BroadcastReceiver {

    public static final String ACTION_REMINDER = "com.controlgastos.argon.ACTION_REMINDER";
    private static final String CHANNEL_REMINDERS = "argon_reminders";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;

        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            // Restore all active reminders after reboot
            ReminderManager.rescheduleAll(context);
            return;
        }

        long reminderId = intent.getLongExtra("reminder_id", -1);
        String title = intent.getStringExtra("title");
        double amount = intent.getDoubleExtra("amount", 0);

        if (title == null || title.isEmpty()) {
            title = "Recordatorio de Pago";
        }

        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        BudgetManager.createNotificationChannelCompat(nm, CHANNEL_REMINDERS, "Recordatorios de Pagos y Gastos", 4);

        Intent openApp = new Intent(context, MainActivity.class);
        openApp.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(
                context,
                (int) reminderId,
                openApp,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? 0x04000000 : 0));

        Notification.Builder builder = BudgetManager.createBuilderCompat(context, CHANNEL_REMINDERS);

        String contentText = String.format(Locale.getDefault(), "Tienes un gasto programado de $%.2f pendiente de pago.", amount);

        builder.setContentTitle("⏰ Recordatorio: " + title)
                .setContentText(contentText)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setPriority(Notification.PRIORITY_HIGH)
                .setDefaults(Notification.DEFAULT_ALL);

        nm.notify((int) (2000 + reminderId), builder.build());
    }
}
