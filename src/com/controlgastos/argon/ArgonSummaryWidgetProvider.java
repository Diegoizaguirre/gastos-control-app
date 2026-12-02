package com.controlgastos.argon;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.widget.RemoteViews;

/**
 * Lightweight 100% offline Android Home Screen Summary Widget (Phase 10 — v3.0.0).
 * Displays Net Worth and current-month Income/Expense (respecting privacy lockscreen masking)
 * plus quick-launch actions into Argon.
 */
public class ArgonSummaryWidgetProvider extends AppWidgetProvider {

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        if (context == null || appWidgetManager == null || appWidgetIds == null) return;
        for (int widgetId : appWidgetIds) {
            updateSingleWidget(context, appWidgetManager, widgetId);
        }
    }

    public static void requestRefreshAll(Context context) {
        if (context == null) return;
        try {
            AppWidgetManager mgr = AppWidgetManager.getInstance(context);
            if (mgr == null) return;
            ComponentName cn = new ComponentName(context, ArgonSummaryWidgetProvider.class);
            int[] ids = mgr.getAppWidgetIds(cn);
            if (ids != null && ids.length > 0) {
                for (int id : ids) {
                    updateSingleWidget(context, mgr, id);
                }
            }
        } catch (Exception ignored) {}
    }

    private static void updateSingleWidget(Context context, AppWidgetManager mgr, int widgetId) {
        try {
            RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_argon_summary);
            DatabaseHelper db = DatabaseHelper.getInstance(context);
            CurrencyItem defCur = db.getDefaultCurrency();
            String monthKey = DatabaseHelper.getCurrentMonthYear();
            boolean hideSensitive = db.isAppLockEnabled();

            if (hideSensitive) {
                views.setTextViewText(R.id.tvWidgetNetWorth, "••••••");
                views.setTextViewText(R.id.tvWidgetMonthFlow, "Bloqueo local activo • Toca para abrir");
            } else {
                DatabaseHelper.NetWorthSummary nw = db.getNetWorthSummaryMinor();
                long mInc = db.getMonthIncomeMinor(monthKey);
                long mExp = db.getMonthExpenseMinor(monthKey);
                String nwFmt = MoneyUtils.formatMoneyWithCode(nw.netWorthBaseMinor, defCur.scale, defCur.symbol, defCur.code);
                String incFmt = MoneyUtils.formatMoney(mInc, defCur.scale, defCur.symbol);
                String expFmt = MoneyUtils.formatMoney(mExp, defCur.scale, defCur.symbol);

                views.setTextViewText(R.id.tvWidgetNetWorth, nwFmt);
                views.setTextViewText(R.id.tvWidgetMonthFlow, "▲ " + incFmt + "   •   ▼ " + expFmt);
            }

            int piFlags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) {
                piFlags |= PendingIntent.FLAG_IMMUTABLE;
            }

            Intent openIntent = new Intent(context, MainActivity.class);
            openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent openPi = PendingIntent.getActivity(context, 9101, openIntent, piFlags);
            views.setOnClickPendingIntent(R.id.widgetRoot, openPi);

            Intent quickExpIntent = new Intent(context, MainActivity.class);
            quickExpIntent.putExtra(WalletNotificationService.EXTRA_OPEN_ACTION, ReminderReceiver.ACTION_QUICK_EXPENSE);
            quickExpIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent quickExpPi = PendingIntent.getActivity(context, 9102, quickExpIntent, piFlags);
            views.setOnClickPendingIntent(R.id.btnWidgetQuickExpense, quickExpPi);

            mgr.updateAppWidget(widgetId, views);
        } catch (Exception ignored) {}
    }
}
