package com.controlgastos.argon;

import android.content.Context;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

public class FixedTransactionsManager {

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
                // Apply this fixed transaction for the new month once its scheduled day is reached
                Transaction t = new Transaction(
                        ft.type,
                        ft.amount,
                        ft.category != null ? ft.category : "Fijo Mensual",
                        ft.title,
                        currentDateTime,
                        currentMonth,
                        1, // isFixed
                        "FIXED_RECURRING"
                );

                db.insertTransaction(t);
                db.updateFixedLastApplied(ft.id, currentMonth);
                appliedCount++;

                if (Transaction.TYPE_EXPENSE.equals(ft.type)) {
                    BudgetManager.checkBudgetAndNotify(context, ft.amount);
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

        Transaction t = new Transaction(
                ft.type,
                ft.amount,
                ft.category != null && !ft.category.trim().isEmpty() ? ft.category : "Fijo Mensual",
                desc,
                currentDateTime,
                currentMonth,
                1,
                "FIXED_RECURRING"
        );

        db.insertTransaction(t);
        db.updateFixedLastApplied(ft.id, targetPeriod);

        if (Transaction.TYPE_EXPENSE.equals(ft.type)) {
            BudgetManager.checkBudgetAndNotify(context, ft.amount);
        }

        return targetPeriod;
    }
}
