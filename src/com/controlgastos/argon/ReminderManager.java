package com.controlgastos.argon;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class ReminderManager {

    public static void scheduleReminder(Context context, ReminderItem item) {
        if (item.isPaid == 1 || item.notifyEnabled == 0) return;

        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;

        try {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());
            Date targetDate = sdf.parse(item.dueDate + " " + item.dueTime);
            if (targetDate == null) return;

            long triggerTime = targetDate.getTime();
            if (triggerTime <= System.currentTimeMillis()) {
                // If it's in the past and monthly recurring, add a month
                if (item.recurringMonthly == 1) {
                    Calendar cal = Calendar.getInstance();
                    cal.setTime(targetDate);
                    cal.add(Calendar.MONTH, 1);
                    triggerTime = cal.getTimeInMillis();
                } else {
                    return; // Past one-time reminder
                }
            }

            Intent intent = new Intent(context, ReminderReceiver.class);
            intent.setAction(ReminderReceiver.ACTION_REMINDER);
            intent.putExtra("reminder_id", item.id);
            intent.putExtra("title", item.title);
            intent.putExtra("amount", item.amount);

            PendingIntent pi = PendingIntent.getBroadcast(
                    context,
                    (int) item.id,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? 0x04000000 : 0));

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pi);
            } else {
                am.setExact(AlarmManager.RTC_WAKEUP, triggerTime, pi);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public static void cancelReminder(Context context, long reminderId) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;

        Intent intent = new Intent(context, ReminderReceiver.class);
        intent.setAction(ReminderReceiver.ACTION_REMINDER);

        PendingIntent pi = PendingIntent.getBroadcast(
                context,
                (int) reminderId,
                intent,
                PendingIntent.FLAG_NO_CREATE | (Build.VERSION.SDK_INT >= 23 ? 0x04000000 : 0));

        if (pi != null) {
            am.cancel(pi);
            pi.cancel();
        }
    }

    public static void rescheduleAll(Context context) {
        DatabaseHelper db = DatabaseHelper.getInstance(context);
        List<ReminderItem> list = db.getAllReminders();
        for (ReminderItem item : list) {
            if (item.isPaid == 0) {
                scheduleReminder(context, item);
            }
        }
    }
}
