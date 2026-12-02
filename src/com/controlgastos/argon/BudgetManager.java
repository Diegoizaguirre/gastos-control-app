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
    private static final int NOTIFICATION_ID_CAT_BUDGET_BASE = 1600;
    private static final int NOTIFICATION_ID_CASHFLOW_RISK = 1801;

    /**
     * Fase 4: Evalúa riesgo de déficit en la proyección confirmada a 30 días y notifica una vez al día.
     * Respeta la preferencia de privacidad en pantalla bloqueada (por defecto oculta montos sensibles).
     */
    public static void checkCashFlowRiskAndNotify(Context context) {
        DatabaseHelper db = DatabaseHelper.getInstance(context);
        if (!db.isRiskAlertsEnabled()) return;

        String todayIso = DatabaseHelper.getTodayDatePrefix();
        if (todayIso.equals(db.getSetting("last_cashflow_risk_alert_date", ""))) {
            return; // Deduplicado por fecha
        }

        CurrencyItem defCur = db.getDefaultCurrency();
        int baseScale = defCur != null ? defCur.scale : 2;
        DatabaseHelper.NetWorthSummary nw = db.getNetWorthSummaryMinor();
        FinancialPlanningUtils.ProjectionResult proj = FinancialPlanningUtils.computeCashFlowProjection(
                todayIso, 30, nw.liquidAssetsBaseMinor,
                db.getAllFixed(), db.getAppliedOccurrenceKeysSet(),
                db.getAllReminders(), db.getAllAccounts(false),
                db.getCreditCardDebtsBaseMap(), db.getCurrencyRatesToBaseMap(),
                baseScale, null);

        if (!proj.hasDeficitRisk()) return;

        db.setSetting("last_cashflow_risk_alert_date", todayIso);
        boolean hideAmounts = db.isHideAmountsLockscreen();
        String privateTitle = "⚠️ Riesgo de saldo proyectado (30 días)";
        String privateBody = "Tu proyección estimada indica posible déficit a partir del " + proj.firstDeficitDateIso
                + " (mínimo proyectado: " + db.formatBaseMoneyMinorWithCode(proj.minProjectedBalanceMinor) + ").";
        String publicBody = "Tienes compromisos próximos que podrían requerir revisión en tu proyección financiera.";

        sendPrivacyAwareNotification(context, NOTIFICATION_ID_CASHFLOW_RISK,
                privateTitle, hideAmounts ? publicBody : privateBody,
                "Control de gastos", publicBody, hideAmounts, true);
    }

    private static void sendPrivacyAwareNotification(Context context, int notifId,
                                                     String title, String body,
                                                     String publicTitle, String publicBody,
                                                     boolean hideOnLockscreen, boolean isUrgent) {
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        createNotificationChannelCompat(nm, CHANNEL_BUDGET, "Alertas Financieras y Proyecciones", isUrgent ? 4 : 3);
        Intent intent = new Intent(context, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(
                context, notifId, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? 0x04000000 : 0));

        Notification.Builder builder = createBuilderCompat(context, CHANNEL_BUDGET);
        builder.setContentTitle(title)
                .setContentText(body)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setPriority(Notification.PRIORITY_HIGH)
                .setDefaults(Notification.DEFAULT_ALL);

        if (hideOnLockscreen && Build.VERSION.SDK_INT >= 21) {
            Notification publicNotif = createBuilderCompat(context, CHANNEL_BUDGET)
                    .setContentTitle(publicTitle)
                    .setContentText(publicBody)
                    .setSmallIcon(android.R.drawable.ic_dialog_alert)
                    .build();
            builder.setVisibility(Notification.VISIBILITY_PRIVATE);
            builder.setPublicVersion(publicNotif);
        }

        nm.notify(notifId, builder.build());
    }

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
        String todayIso = DatabaseHelper.getTodayDatePrefix();

        boolean alert80Enabled = db.isBudgetAlertEnabled(80);
        boolean alert100Enabled = db.isBudgetAlertEnabled(100);

        // 1. Presupuesto General (alertas 80% y 100% deduplicadas por mes)
        long limitMinor = db.getMonthlyExpenseLimitMinor();
        if (limitMinor > 0) {
            long totalExpensesMinor = db.getMonthExpenseMinor(currentMonth);
            int daysRem = BudgetAnalyticsUtils.computeRemainingDaysIncludingToday(todayIso, currentMonth);
            BudgetAnalyticsUtils.BudgetStatus generalStatus = BudgetAnalyticsUtils.computeBudgetStatus(
                    "Presupuesto General", limitMinor, totalExpensesMinor, daysRem);

            int levelToFire = BudgetAnalyticsUtils.determineBudgetAlertLevelToFire(
                    generalStatus,
                    alert80Enabled, alert100Enabled,
                    db.getGeneralBudgetLastAlertMonth(80),
                    db.getGeneralBudgetLastAlertMonth(100),
                    currentMonth);

            if (levelToFire == 100) {
                db.markGeneralBudgetAlertSent(100, currentMonth);
                String extra = generalStatus.isOverBudget
                        ? " Sobregasto: -" + db.formatBaseMoneyMinorWithCode(generalStatus.overBudgetMinor) + "."
                        : "";
                sendBudgetNotificationWithId(context, NOTIFICATION_ID_BUDGET,
                        "⚠️ ¡Presupuesto Mensual Alcanzado (100%)!",
                        String.format(Locale.getDefault(),
                                "Has gastado %s de tu límite de %s.%s",
                                db.formatBaseMoneyMinorWithCode(totalExpensesMinor),
                                db.formatBaseMoneyMinorWithCode(limitMinor),
                                extra),
                        true);
            } else if (levelToFire == 80) {
                db.markGeneralBudgetAlertSent(80, currentMonth);
                sendBudgetNotificationWithId(context, NOTIFICATION_ID_BUDGET,
                        "⚡ Alerta de Presupuesto (80%)",
                        String.format(Locale.getDefault(),
                                "Llevas %s de %s (%s%%). Disponible diario: %s.",
                                db.formatBaseMoneyMinorWithCode(totalExpensesMinor),
                                db.formatBaseMoneyMinorWithCode(limitMinor),
                                generalStatus.percentUsed != null ? generalStatus.percentUsed.toPlainString() : "80",
                                db.formatBaseMoneyMinorWithCode(generalStatus.dailyAvailableMinor)),
                        false);
            }
        }

        // 2. Presupuestos por Categoría (alertas 80% y 100% deduplicadas por mes)
        java.util.List<CategoryBudgetItem> catBudgets = db.getAllCategoryBudgets(false);
        if (catBudgets == null || catBudgets.isEmpty()) return;

        java.util.List<Transaction> monthTxs = db.getTransactions(currentMonth, Transaction.TYPE_EXPENSE, 0);
        BudgetAnalyticsUtils.BudgetOverview overview = BudgetAnalyticsUtils.computeBudgetOverview(
                currentMonth, todayIso, limitMinor, catBudgets, monthTxs);

        for (int i = 0; i < catBudgets.size() && i < overview.categoryStatuses.size(); i++) {
            CategoryBudgetItem item = catBudgets.get(i);
            BudgetAnalyticsUtils.BudgetStatus st = overview.categoryStatuses.get(i);
            int catLevel = BudgetAnalyticsUtils.determineBudgetAlertLevelToFire(
                    st,
                    alert80Enabled && item.alert80Enabled,
                    alert100Enabled && item.alert100Enabled,
                    item.lastAlert80Month,
                    item.lastAlert100Month,
                    currentMonth);

            int notifId = (int) (NOTIFICATION_ID_CAT_BUDGET_BASE + (item.id % 1000));
            if (catLevel == 100) {
                db.markCategoryBudgetAlertSent(item.id, 100, currentMonth);
                String extra = st.isOverBudget
                        ? " Sobregasto: -" + db.formatBaseMoneyMinorWithCode(st.overBudgetMinor) + "."
                        : "";
                sendBudgetNotificationWithId(context, notifId,
                        "⚠️ Presupuesto agotado: " + item.categoryName,
                        String.format(Locale.getDefault(),
                                "Gastado %s de %s (%s%%).%s",
                                db.formatBaseMoneyMinorWithCode(st.spentMinor),
                                db.formatBaseMoneyMinorWithCode(st.plannedMinor),
                                st.percentUsed != null ? st.percentUsed.toPlainString() : "100",
                                extra),
                        true);
            } else if (catLevel == 80) {
                db.markCategoryBudgetAlertSent(item.id, 80, currentMonth);
                sendBudgetNotificationWithId(context, notifId,
                        "⚡ 80% del presupuesto en " + item.categoryName,
                        String.format(Locale.getDefault(),
                                "Llevas %s de %s (%s%%). Restante: %s.",
                                db.formatBaseMoneyMinorWithCode(st.spentMinor),
                                db.formatBaseMoneyMinorWithCode(st.plannedMinor),
                                st.percentUsed != null ? st.percentUsed.toPlainString() : "80",
                                db.formatBaseMoneyMinorWithCode(Math.max(0L, st.remainingMinor))),
                        false);
            }
        }
    }

    private static void sendBudgetNotificationWithId(Context context, int notifId, String title, String message, boolean isUrgent) {
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        createNotificationChannelCompat(nm, CHANNEL_BUDGET, "Alertas de Presupuesto", isUrgent ? 4 : 3);

        Intent intent = new Intent(context, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(
                context,
                notifId,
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

        nm.notify(notifId, builder.build());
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
