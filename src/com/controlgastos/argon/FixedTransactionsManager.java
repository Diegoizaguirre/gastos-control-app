package com.controlgastos.argon;

import android.content.Context;
import java.util.List;

public class FixedTransactionsManager {

    public static int processMonthlyFixed(Context context) {
        DatabaseHelper db = DatabaseHelper.getInstance(context);
        String currentMonth = DatabaseHelper.getCurrentMonthYear();
        String currentDateTime = DatabaseHelper.getCurrentDateTime();

        List<FixedTransaction> fixedList = db.getAllFixed();
        int appliedCount = 0;

        for (FixedTransaction ft : fixedList) {
            if (ft.isActive == 1 && !currentMonth.equals(ft.lastAppliedMonth)) {
                // Apply this fixed transaction for the new month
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
}
