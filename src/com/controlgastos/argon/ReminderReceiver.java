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
    public static final String ACTION_DAILY_CHECKIN = "com.controlgastos.argon.ACTION_DAILY_CHECKIN";
    public static final String ACTION_QUICK_EXPENSE = "ACTION_QUICK_EXPENSE";
    public static final String ACTION_QUICK_INCOME = "ACTION_QUICK_INCOME";

    private static final String CHANNEL_REMINDERS = "argon_reminders";
    private static final String CHANNEL_DAILY_CHECKIN = "argon_daily_checkin";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;

        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)
                || Intent.ACTION_TIME_CHANGED.equals(action)) {
            // Reconcile all active reminders and daily check-in on reboot, timezone change, or clock change
            ReminderManager.rescheduleAll(context);
            return;
        }

        if (ACTION_DAILY_CHECKIN.equals(action)) {
            showDailyCheckinNotification(context);
            ReminderManager.scheduleDailyCheckin(context);
            return;
        }

        long reminderId = intent.getLongExtra("reminder_id", -1);
        String title = intent.getStringExtra("title");
        long amountMinor = intent.getLongExtra("amount_minor", 0L);
        String curCode = intent.getStringExtra("currency_code");
        int curScale = intent.getIntExtra("currency_scale", 2);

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

        DatabaseHelper db = DatabaseHelper.getInstance(context);
        if (curCode == null || curCode.isEmpty()) {
            CurrencyItem def = db.getDefaultCurrency();
            curCode = def.code;
            curScale = def.scale;
        }
        String sym = db.getCurrencySymbol(curCode);
        String formattedAmt = MoneyUtils.formatMoneyWithCode(amountMinor, curScale, sym, curCode);
        String contentText = "Tienes un pago programado de " + formattedAmt + " pendiente.";

        builder.setContentTitle("⏰ Recordatorio: " + title)
                .setContentText(contentText)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setPriority(Notification.PRIORITY_HIGH)
                .setDefaults(Notification.DEFAULT_ALL);

        nm.notify((int) (2000 + reminderId), builder.build());
    }

    public static void showDailyCheckinNotification(Context context) {
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        BudgetManager.createNotificationChannelCompat(nm, CHANNEL_DAILY_CHECKIN, "Resumen Diario de Ingresos y Egresos", 4);

        DatabaseHelper db = DatabaseHelper.getInstance(context);
        int todayIncomes = db.getTodayCountByType(Transaction.TYPE_INCOME);
        int todayExpenses = db.getTodayCountByType(Transaction.TYPE_EXPENSE);

        int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? 0x04000000 : 0);

        Intent openCheckin = new Intent(context, MainActivity.class);
        openCheckin.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        openCheckin.putExtra(WalletNotificationService.EXTRA_OPEN_ACTION, ACTION_DAILY_CHECKIN);
        PendingIntent piMain = PendingIntent.getActivity(context, 91001, openCheckin, flags);

        Intent openExp = new Intent(context, MainActivity.class);
        openExp.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        openExp.putExtra(WalletNotificationService.EXTRA_OPEN_ACTION, ACTION_QUICK_EXPENSE);
        PendingIntent piExp = PendingIntent.getActivity(context, 91002, openExp, flags);

        Intent openInc = new Intent(context, MainActivity.class);
        openInc.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        openInc.putExtra(WalletNotificationService.EXTRA_OPEN_ACTION, ACTION_QUICK_INCOME);
        PendingIntent piInc = PendingIntent.getActivity(context, 91003, openInc, flags);

        String msg = String.format(Locale.getDefault(),
                "Hoy llevas %d ingresos y %d egresos registrados. ¿Cuántos ingresos o egresos más tuviste hoy? Toca para anotarlos.",
                todayIncomes, todayExpenses);

        Notification.Builder builder = BudgetManager.createBuilderCompat(context, CHANNEL_DAILY_CHECKIN);
        builder.setContentTitle("📊 ¿Cuántos ingresos o egresos tuviste hoy?")
                .setContentText(msg)
                .setSmallIcon(android.R.drawable.ic_menu_edit)
                .setContentIntent(piMain)
                .setAutoCancel(true)
                .setPriority(Notification.PRIORITY_HIGH)
                .setDefaults(Notification.DEFAULT_ALL);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
            builder.setStyle(new Notification.BigTextStyle().bigText(msg));
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT_WATCH) {
            builder.addAction(new Notification.Action.Builder(
                    android.R.drawable.ic_input_add, "+ Egreso", piExp).build());
            builder.addAction(new Notification.Action.Builder(
                    android.R.drawable.ic_input_add, "+ Ingreso", piInc).build());
        }

        nm.notify(9001, builder.build());
    }
}
