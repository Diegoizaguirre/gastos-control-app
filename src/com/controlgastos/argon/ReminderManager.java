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

    private static final int DAILY_CHECKIN_REQUEST_CODE = 90001;

    private static void setAlarmSafe(AlarmManager am, long triggerTime, PendingIntent pi) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pi);
            } else {
                am.setExact(AlarmManager.RTC_WAKEUP, triggerTime, pi);
            }
        } catch (SecurityException se) {
            // Android 12+ fallback if SCHEDULE_EXACT_ALARM is not granted
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pi);
            } else {
                am.set(AlarmManager.RTC_WAKEUP, triggerTime, pi);
            }
        }
    }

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

            setAlarmSafe(am, triggerTime, pi);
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

    public static void scheduleDailyCheckin(Context context) {
        DatabaseHelper db = DatabaseHelper.getInstance(context);
        boolean enabled = "1".equals(db.getSetting("daily_checkin_enabled", "0"));
        if (!enabled) {
            cancelDailyCheckin(context);
            return;
        }

        int hour = 21;
        int minute = 0;
        try {
            hour = Integer.parseInt(db.getSetting("daily_checkin_hour", "21"));
            minute = Integer.parseInt(db.getSetting("daily_checkin_minute", "0"));
        } catch (Exception ignored) {}

        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;

        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, hour);
        cal.set(Calendar.MINUTE, minute);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);

        // If today's time has already passed, schedule for tomorrow
        if (cal.getTimeInMillis() <= System.currentTimeMillis() + 5000) {
            cal.add(Calendar.DAY_OF_YEAR, 1);
        }

        Intent intent = new Intent(context, ReminderReceiver.class);
        intent.setAction(ReminderReceiver.ACTION_DAILY_CHECKIN);

        PendingIntent pi = PendingIntent.getBroadcast(
                context,
                DAILY_CHECKIN_REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? 0x04000000 : 0)
        );

        setAlarmSafe(am, cal.getTimeInMillis(), pi);
    }

    public static void cancelDailyCheckin(Context context) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;

        Intent intent = new Intent(context, ReminderReceiver.class);
        intent.setAction(ReminderReceiver.ACTION_DAILY_CHECKIN);

        PendingIntent pi = PendingIntent.getBroadcast(
                context,
                DAILY_CHECKIN_REQUEST_CODE,
                intent,
                PendingIntent.FLAG_NO_CREATE | (Build.VERSION.SDK_INT >= 23 ? 0x04000000 : 0)
        );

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
        scheduleDailyCheckin(context);
    }
}
