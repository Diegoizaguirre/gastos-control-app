package com.controlgastos.argon;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Locale;

public class BudgetManager {

    private static final String CHANNEL_BUDGET = "argon_budget_alerts";
    private static final int NOTIFICATION_ID_BUDGET = 1001;

    public static void checkBudgetAndNotify(Context context, double newlyAddedAmount) {
        DatabaseHelper db = DatabaseHelper.getInstance(context);
        String currentMonth = DatabaseHelper.getCurrentMonthYear();

        String limitStr = db.getSetting("monthly_expense_limit", "0");
        double limit = 0;
        try {
            limit = Double.parseDouble(limitStr);
        } catch (Exception ignored) {}

        if (limit <= 0) {
            return; // No limit configured
        }

        double totalExpenses = db.getMonthExpense(currentMonth);

        // Check if exceeded or reached
        if (totalExpenses >= limit) {
            sendBudgetNotification(context,
                    "⚠️ ¡LÍMITE DE GASTOS ALCANZADO!",
                    String.format(Locale.getDefault(),
                            "Has gastado %s de tu límite mensual de %s. ¡Cuidado con tus gastos este mes!",
                            db.formatBaseMoney(totalExpenses), db.formatBaseMoney(limit)),
                    true);
        } else if (totalExpenses >= (limit * 0.90)) {
            // Warning at 90%
            sendBudgetNotification(context,
                    "⚡ Alerta de Presupuesto (90%)",
                    String.format(Locale.getDefault(),
                            "Estás muy cerca de tu límite: %s gastados de %s (%.1f%%).",
                            db.formatBaseMoney(totalExpenses), db.formatBaseMoney(limit), (totalExpenses / limit) * 100),
                    false);
        }
    }

    private static void sendBudgetNotification(Context context, String title, String message, boolean isUrgent) {
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        createNotificationChannelCompat(nm, CHANNEL_BUDGET, "Alertas de Límite de Gastos", isUrgent ? 4 : 3);

        Intent intent = new Intent(context, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? 0x04000000 : 0));

        Notification.Builder builder = createBuilderCompat(context, CHANNEL_BUDGET);

        builder.setContentTitle(title)
                .setContentText(message)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setPriority(Notification.PRIORITY_HIGH)
                .setDefaults(Notification.DEFAULT_ALL);

        nm.notify(NOTIFICATION_ID_BUDGET, builder.build());
    }

    public static void createNotificationChannelCompat(NotificationManager nm, String channelId, String name, int importance) {
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                Class<?> channelClass = Class.forName("android.app.NotificationChannel");
                Constructor<?> constructor = channelClass.getConstructor(String.class, CharSequence.class, int.class);
                Object channel = constructor.newInstance(channelId, name, importance);

                Method setEnableLights = channelClass.getMethod("enableLights", boolean.class);
                setEnableLights.invoke(channel, true);

                Method setEnableVibration = channelClass.getMethod("enableVibration", boolean.class);
                setEnableVibration.invoke(channel, true);

                Method createChannel = NotificationManager.class.getMethod("createNotificationChannel", channelClass);
                createChannel.invoke(nm, channel);
            } catch (Exception ignored) {}
        }
    }

    public static Notification.Builder createBuilderCompat(Context context, String channelId) {
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                Constructor<Notification.Builder> ctor = Notification.Builder.class.getConstructor(Context.class, String.class);
                return ctor.newInstance(context, channelId);
            } catch (Exception ignored) {}
        }
        return new Notification.Builder(context);
    }
}
