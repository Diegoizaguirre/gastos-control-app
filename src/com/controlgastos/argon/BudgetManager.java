package com.controlgastos.argon;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

public class BudgetManager {

    private static final String CHANNEL_BUDGET = "argon_budget_alerts";
    private static final int NOTIFICATION_ID_BUDGET = 1001;
    private static final int NOTIFICATION_ID_CARD_BASE = 1200;
    private static final int NOTIFICATION_ID_CARD_DUE_BASE = 1400;

    public static void checkAllUpcomingCardPaymentAlerts(Context context) {
        DatabaseHelper db = DatabaseHelper.getInstance(context);
        String todayIso = DatabaseHelper.getTodayDatePrefix();
        for (AccountItem card : db.getAllAccounts(false)) {
            if (!card.isCreditCard() || card.paymentDueDay <= 0) continue;
            long debtMinor = db.getAccountBalanceOrDebtMinor(card);
            if (debtMinor <= 0) continue;

            String nextDue = AccountLedgerUtils.computeNextCardCycleDate(todayIso, card.paymentDueDay);
            int daysLeft = AccountLedgerUtils.computeDaysBetweenIsoDates(todayIso, nextDue);
            if (daysLeft >= 0 && daysLeft <= 3) {
                String settingKey = "card_due_notif_" + card.id;
                if (todayIso.equals(db.getSetting(settingKey, ""))) {
                    continue; // Already alerted today
                }
                db.setSetting(settingKey, todayIso);
                String sym = db.getCurrencySymbol(card.currencyCode);
                String debtFmt = MoneyUtils.formatMoneyWithCode(debtMinor, card.currencyScale, sym, card.currencyCode);
                String when = (daysLeft == 0) ? "¡Vence HOY (" + nextDue + ")!" : "Vence en " + daysLeft + " día(s) (" + nextDue + ").";
                sendCardNotification(context, (int) (NOTIFICATION_ID_CARD_DUE_BASE + card.id),
                        "💳 Fecha de Pago Próxima: " + card.name,
                        when + " Saldo pendiente: " + debtFmt + ".",
                        daysLeft == 0);
            }
        }
    }

    public static void checkCreditCardAlerts(Context context, Long accountId) {
        if (accountId == null || accountId <= 0) return;
        DatabaseHelper db = DatabaseHelper.getInstance(context);
        AccountItem card = db.getAccountById(accountId);
        if (card == null || !card.isCreditCard() || card.isArchived == 1 || card.creditLimitMinor <= 0) {
            return;
        }
        long debtMinor = db.getAccountBalanceOrDebtMinor(card);
        if (debtMinor <= 0) return;

        BigDecimal pct = AccountLedgerUtils.computeCreditUtilizationPercent(card.creditLimitMinor, debtMinor);
        String sym = db.getCurrencySymbol(card.currencyCode);
        String debtFmt = MoneyUtils.formatMoneyWithCode(debtMinor, card.currencyScale, sym, card.currencyCode);
        String limFmt = MoneyUtils.formatMoneyWithCode(card.creditLimitMinor, card.currencyScale, sym, card.currencyCode);

        if (debtMinor >= card.creditLimitMinor) {
            sendCardNotification(context, (int) (NOTIFICATION_ID_CARD_BASE + card.id),
                    "💳 ¡Límite de Tarjeta Alcanzado! (" + card.name + ")",
                    "Saldo pendiente: " + debtFmt + " de " + limFmt + " (" + pct.toPlainString() + "%). Crédito disponible agotado.",
                    true);
        } else if (pct.compareTo(new BigDecimal("80")) >= 0) {
            long avail = AccountLedgerUtils.computeAvailableCreditMinor(card.creditLimitMinor, debtMinor);
            String availFmt = MoneyUtils.formatMoneyWithCode(avail, card.currencyScale, sym, card.currencyCode);
            sendCardNotification(context, (int) (NOTIFICATION_ID_CARD_BASE + card.id),
                    "💳 Uso alto en " + card.name + " (" + pct.toPlainString() + "%)",
                    "Deuda actual: " + debtFmt + " • Crédito disponible: " + availFmt + ".",
                    false);
        }
    }

    private static void sendCardNotification(Context context, int notifId, String title, String message, boolean isUrgent) {
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        createNotificationChannelCompat(nm, CHANNEL_BUDGET, "Alertas de Presupuesto y Tarjetas", isUrgent ? 4 : 3);
        Intent intent = new Intent(context, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(
                context, notifId, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? 0x04000000 : 0));

        Notification.Builder builder = createBuilderCompat(context, CHANNEL_BUDGET);
        builder.setContentTitle(title)
                .setContentText(message)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setPriority(Notification.PRIORITY_HIGH)
                .setDefaults(Notification.DEFAULT_ALL);

        nm.notify(notifId, builder.build());
    }

    public static void checkBudgetAndNotify(Context context) {
        DatabaseHelper db = DatabaseHelper.getInstance(context);
        String currentMonth = DatabaseHelper.getCurrentMonthYear();

        long limitMinor = db.getMonthlyExpenseLimitMinor();
        if (limitMinor <= 0) {
            return; // No limit configured
        }

        long totalExpensesMinor = db.getMonthExpenseMinor(currentMonth);

        // Exact threshold calculation: 90% = limitMinor * 9 / 10
        long threshold90Minor = BigDecimal.valueOf(limitMinor)
                .multiply(new BigDecimal("0.90"))
                .setScale(0, RoundingMode.HALF_UP)
                .longValue();

        if (totalExpensesMinor >= limitMinor) {
            sendBudgetNotification(context,
                    "⚠️ ¡LÍMITE DE GASTOS ALCANZADO!",
                    String.format(Locale.getDefault(),
                            "Has gastado %s de tu límite mensual de %s. ¡Cuidado con tus gastos este mes!",
                            db.formatBaseMoneyMinorWithCode(totalExpensesMinor),
                            db.formatBaseMoneyMinorWithCode(limitMinor)),
                    true);
        } else if (totalExpensesMinor >= threshold90Minor) {
            BigDecimal pct = BigDecimal.valueOf(totalExpensesMinor)
                    .multiply(new BigDecimal("100"))
                    .divide(BigDecimal.valueOf(limitMinor), 1, RoundingMode.HALF_UP);
            sendBudgetNotification(context,
                    "⚡ Alerta de Presupuesto (90%)",
                    String.format(Locale.getDefault(),
                            "Estás cerca de tu límite: %s gastados de %s (%s%%).",
                            db.formatBaseMoneyMinorWithCode(totalExpensesMinor),
                            db.formatBaseMoneyMinorWithCode(limitMinor),
                            pct.toPlainString()),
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
