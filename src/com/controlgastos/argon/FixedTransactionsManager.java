package com.controlgastos.argon;

import android.content.Context;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

public class FixedTransactionsManager {

    private static Transaction buildTransactionFromFixed(DatabaseHelper db, FixedTransaction ft, String desc, String currentDateTime, String currentMonth) {
        CurrencyItem cur = db.getCurrencyByCode(ft.currencyCode);
        if (cur == null) cur = db.getDefaultCurrency();
        double rate = cur.exchangeRate > 0 ? cur.exchangeRate : 1.0;
        double convertedAmount = ft.amount * rate;

        return new Transaction(
                ft.type,
                convertedAmount,
                ft.category != null && !ft.category.trim().isEmpty() ? ft.category : "Fijo Mensual",
                desc,
                currentDateTime,
                currentMonth,
                1, // isFixed
                "FIXED_RECURRING",
                cur.code,
                ft.amount,
                rate
        );
    }

    public static int processMonthlyFixed(Context context) {
        DatabaseHelper db = DatabaseHelper.getInstance(context);
        String currentMonth = DatabaseHelper.getCurrentMonthYear();
        String currentDateTime = DatabaseHelper.getCurrentDateTime();
        int currentDay = Calendar.getInstance().get(Calendar.DAY_OF_MONTH);

        List<FixedTransaction> fixedList = db.getAllFixed();
        int appliedCount = 0;

        for (FixedTransaction ft : fixedList) {
            boolean notYetAppliedForCurrentMonth = ft.lastAppliedMonth == null
                    || ft.lastAppliedMonth.isEmpty()
                    || ft.lastAppliedMonth.compareTo(currentMonth) < 0;

            if (ft.isActive == 1 && notYetAppliedForCurrentMonth && currentDay >= ft.dayOfMonth) {
                Transaction t = buildTransactionFromFixed(db, ft, ft.title, currentDateTime, currentMonth);
                db.insertTransaction(t);
                db.updateFixedLastApplied(ft.id, currentMonth);
                appliedCount++;

                if (Transaction.TYPE_EXPENSE.equals(ft.type)) {
                    BudgetManager.checkBudgetAndNotify(context, t.amount);
                }
            }
        }

        return appliedCount;
    }

    /**
     * Calcula qué mes (YYYY-MM) está pendiente por aplicar o adelantar para un movimiento fijo.
     */
    public static String getTargetAdvanceMonth(FixedTransaction ft) {
        String currentMonth = DatabaseHelper.getCurrentMonthYear();
        if (ft.lastAppliedMonth == null || ft.lastAppliedMonth.isEmpty() || ft.lastAppliedMonth.compareTo(currentMonth) < 0) {
            return currentMonth;
        }
        try {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM", Locale.getDefault());
            Calendar cal = Calendar.getInstance();
            cal.setTime(sdf.parse(ft.lastAppliedMonth));
            cal.add(Calendar.MONTH, 1);
            return sdf.format(cal.getTime());
        } catch (Exception e) {
            return currentMonth;
        }
    }

    /**
     * Registra por adelantado (o manualmente hoy) un gasto o ingreso fijo,
     * reflejándolo en los movimientos del mes actual y marcando el periodo como cubierto.
     */
    public static String applyFixedNowOrAdvance(Context context, FixedTransaction ft) {
        DatabaseHelper db = DatabaseHelper.getInstance(context);
        String currentMonth = DatabaseHelper.getCurrentMonthYear();
        String currentDateTime = DatabaseHelper.getCurrentDateTime();
        String targetPeriod = getTargetAdvanceMonth(ft);

        boolean isNextMonthAdvance = targetPeriod.compareTo(currentMonth) > 0;
        String desc = isNextMonthAdvance
                ? ft.title + " (Adelanto " + targetPeriod + ")"
                : ft.title + " (Adelantado)";

        Transaction t = buildTransactionFromFixed(db, ft, desc, currentDateTime, currentMonth);
        db.insertTransaction(t);
        db.updateFixedLastApplied(ft.id, targetPeriod);

        if (Transaction.TYPE_EXPENSE.equals(ft.type)) {
            BudgetManager.checkBudgetAndNotify(context, t.amount);
        }

        return targetPeriod;
    }
}
