package com.controlgastos.argon;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Pure civil-calendar logic for monthly/periodic recurring transactions.
 * Handles days 29, 30, 31 in short months and leap/non-leap February without drift.
 */
public final class RecurrenceCalendarUtils {

    private RecurrenceCalendarUtils() {}

    public static boolean isLeapYear(int year) {
        return (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0);
    }

    public static int daysInMonth(int year, int month1Based) {
        switch (month1Based) {
            case 1: case 3: case 5: case 7: case 8: case 10: case 12:
                return 31;
            case 4: case 6: case 9: case 11:
                return 30;
            case 2:
                return isLeapYear(year) ? 29 : 28;
            default:
                throw new IllegalArgumentException("Mes inválido: " + month1Based);
        }
    }

    public static int clampDesiredDay(int desiredDay) {
        if (desiredDay < 1) return 1;
        if (desiredDay > 31) return 31;
        return desiredDay;
    }

    /**
     * Returns the valid civil day of month for (year, month1Based) given desiredDay (1..31).
     * Example: desiredDay=31 in Feb 2026 -> 28; Feb 2028 -> 29; Apr 2026 -> 30.
     */
    public static int resolveValidDayOfMonth(int year, int month1Based, int desiredDay) {
        int clamped = clampDesiredDay(desiredDay);
        int maxDay = daysInMonth(year, month1Based);
        return Math.min(clamped, maxDay);
    }

    public static String formatScheduledDate(String periodKey, int desiredDay) {
        int[] ym = parseYearMonth(periodKey);
        int validDay = resolveValidDayOfMonth(ym[0], ym[1], desiredDay);
        return String.format(Locale.US, "%04d-%02d-%02d", ym[0], ym[1], validDay);
    }

    public static int[] parseYearMonth(String periodKey) {
        if (periodKey == null || periodKey.length() < 7 || periodKey.charAt(4) != '-') {
            throw new IllegalArgumentException("Período inválido (se esperaba YYYY-MM): " + periodKey);
        }
        int y = Integer.parseInt(periodKey.substring(0, 4));
        int m = Integer.parseInt(periodKey.substring(5, 7));
        if (m < 1 || m > 12) {
            throw new IllegalArgumentException("Mes fuera de rango en período: " + periodKey);
        }
        return new int[]{y, m};
    }

    public static int[] parseYearMonthDay(String isoDate) {
        if (isoDate == null || isoDate.length() < 10 || isoDate.charAt(4) != '-' || isoDate.charAt(7) != '-') {
            throw new IllegalArgumentException("Fecha inválida (se esperaba YYYY-MM-DD): " + isoDate);
        }
        int y = Integer.parseInt(isoDate.substring(0, 4));
        int m = Integer.parseInt(isoDate.substring(5, 7));
        int d = Integer.parseInt(isoDate.substring(8, 10));
        if (m < 1 || m > 12 || d < 1 || d > daysInMonth(y, m)) {
            throw new IllegalArgumentException("Fecha calendario inexistente: " + isoDate);
        }
        return new int[]{y, m, d};
    }

    public static String addMonths(String periodKey, int deltaMonths) {
        int[] ym = parseYearMonth(periodKey);
        int totalMonths = ym[0] * 12 + (ym[1] - 1) + deltaMonths;
        int newYear = totalMonths / 12;
        int newMonth = (totalMonths % 12) + 1;
        if (newMonth <= 0) {
            newMonth += 12;
            newYear -= 1;
        }
        return String.format(Locale.US, "%04d-%02d", newYear, newMonth);
    }

    /**
     * Computes all monthly periods (YYYY-MM) that are due on or before todayIsoDate ("YYYY-MM-DD"),
     * starting no earlier than activationStartMonth ("YYYY-MM") and after lastAppliedMonth (if any),
     * excluding any period already present in existingOccurrencePeriods.
     */
    public static List<String> computeDueMonthlyPeriods(
            String activationStartDate,
            String lastAppliedMonth,
            int desiredDayOfMonth,
            String todayIsoDate,
            Set<String> existingOccurrencePeriods) {

        List<String> due = new ArrayList<>();
        int[] todayYmd = parseYearMonthDay(todayIsoDate);
        String currentMonth = String.format(Locale.US, "%04d-%02d", todayYmd[0], todayYmd[1]);

        String earliestMonth = currentMonth;
        if (activationStartDate != null && activationStartDate.length() >= 7) {
            try {
                parseYearMonth(activationStartDate.substring(0, 7));
                earliestMonth = activationStartDate.substring(0, 7);
            } catch (Exception ignored) {}
        }

        if (lastAppliedMonth != null && lastAppliedMonth.length() >= 7) {
            try {
                String nextAfterLast = addMonths(lastAppliedMonth.substring(0, 7), 1);
                if (nextAfterLast.compareTo(earliestMonth) > 0) {
                    earliestMonth = nextAfterLast;
                }
            } catch (Exception ignored) {}
        }

        // Guard against unreasonable historical spans (cap at 36 months)
        String minCap = addMonths(currentMonth, -36);
        if (earliestMonth.compareTo(minCap) < 0) {
            earliestMonth = minCap;
        }

        String cursor = earliestMonth;
        while (cursor.compareTo(currentMonth) <= 0) {
            boolean alreadyRecorded = existingOccurrencePeriods != null && existingOccurrencePeriods.contains(cursor);
            if (!alreadyRecorded) {
                String schedDate = formatScheduledDate(cursor, desiredDayOfMonth);
                // Check if scheduled date is >= activationStartDate (if full date provided) and <= todayIsoDate
                boolean onOrAfterStart = true;
                if (activationStartDate != null && activationStartDate.length() >= 10) {
                    // Only skip the initial month if activation happened strictly AFTER that month's scheduled day
                    // AND lastAppliedMonth is empty (meaning brand new rule created mid-month after its day)
                    if ((lastAppliedMonth == null || lastAppliedMonth.isEmpty())
                            && schedDate.compareTo(activationStartDate.substring(0, 10)) < 0
                            && cursor.compareTo(currentMonth) < 0) {
                        onOrAfterStart = false;
                    }
                }
                if (onOrAfterStart && schedDate.compareTo(todayIsoDate.substring(0, 10)) <= 0) {
                    due.add(cursor);
                }
            }
            cursor = addMonths(cursor, 1);
        }

        return due;
    }

    /**
     * Determines the next period (YYYY-MM) that has not yet been applied/advanced.
     */
    public static String computeNextTargetPeriod(
            String currentMonth,
            String lastAppliedMonth,
            Set<String> existingOccurrencePeriods) {

        String candidate = currentMonth;
        if (lastAppliedMonth != null && lastAppliedMonth.length() >= 7 && lastAppliedMonth.compareTo(currentMonth) >= 0) {
            candidate = addMonths(lastAppliedMonth.substring(0, 7), 1);
        }
        int safety = 0;
        while (existingOccurrencePeriods != null && existingOccurrencePeriods.contains(candidate) && safety < 120) {
            candidate = addMonths(candidate, 1);
            safety++;
        }
        return candidate;
    }
}
