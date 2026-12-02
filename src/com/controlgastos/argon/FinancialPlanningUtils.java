package com.controlgastos.argon;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Motor puro de Planificación Financiera (Fase 4 — v1.7.0):
 * - Metas de ahorro (avance, aporte periódico requerido, prevención de doble asignación de liquidez)
 * - Calendario financiero (fijos, vencimientos de tarjeta, recordatorios con estados PAGADO/PENDIENTE/VENCIDO)
 * - Proyección de flujo de efectivo a 30/60/90 días separando datos confirmados y escenarios What-If sin tocar SQLite.
 */
public final class FinancialPlanningUtils {

    private FinancialPlanningUtils() {}

    public static final String STATUS_PAID = "PAGADO";
    public static final String STATUS_PENDING = "PENDIENTE";
    public static final String STATUS_OVERDUE = "VENCIDO";

    public static final String KIND_RECURRING_EXPENSE = "RECURRING_EXPENSE";
    public static final String KIND_RECURRING_INCOME = "RECURRING_INCOME";
    public static final String KIND_REMINDER = "REMINDER";
    public static final String KIND_CARD_DUE = "CARD_DUE";

    public static final class GoalRequirement {
        public final long remainingMinor;
        public final int daysRemaining;
        public final long requiredDailyMinor;
        public final long requiredMonthlyMinor;
        public final boolean isPastTargetDate;

        public GoalRequirement(long remainingMinor, int daysRemaining, long requiredDailyMinor,
                               long requiredMonthlyMinor, boolean isPastTargetDate) {
            this.remainingMinor = remainingMinor;
            this.daysRemaining = daysRemaining;
            this.requiredDailyMinor = requiredDailyMinor;
            this.requiredMonthlyMinor = requiredMonthlyMinor;
            this.isPastTargetDate = isPastTargetDate;
        }
    }

    public static final class CalendarEvent {
        public final String dateIso;       // yyyy-MM-dd
        public final String title;
        public final String kind;          // KIND_*
        public final String status;        // PAGADO, PENDIENTE, VENCIDO
        public final long amountBaseMinor; // siempre positivo
        public final boolean isIncome;
        public final String sourceKey;     // identificador único para deduplicación

        public CalendarEvent(String dateIso, String title, String kind, String status,
                             long amountBaseMinor, boolean isIncome, String sourceKey) {
            this.dateIso = dateIso;
            this.title = title;
            this.kind = kind;
            this.status = status;
            this.amountBaseMinor = Math.max(0L, amountBaseMinor);
            this.isIncome = isIncome;
            this.sourceKey = sourceKey;
        }
    }

    public static final class ScenarioAdjustment {
        public final String label;
        public final long oneTimeExtraIncomeMinor;
        public final long oneTimeExtraExpenseMinor;
        public final long monthlyExtraSavingsOrCutMinor; // positivo reduce gasto proyectado mensual

        public ScenarioAdjustment(String label, long oneTimeExtraIncomeMinor,
                                  long oneTimeExtraExpenseMinor, long monthlyExtraSavingsOrCutMinor) {
            this.label = label == null ? "Escenario personalizado" : label;
            this.oneTimeExtraIncomeMinor = Math.max(0L, oneTimeExtraIncomeMinor);
            this.oneTimeExtraExpenseMinor = Math.max(0L, oneTimeExtraExpenseMinor);
            this.monthlyExtraSavingsOrCutMinor = monthlyExtraSavingsOrCutMinor;
        }
    }

    public static final class ProjectionResult {
        public final int horizonDays;
        public final String startDateIso;
        public final String endDateIso;
        public final long startingLiquidMinor;
        public final long totalProjectedIncomeMinor;
        public final long totalProjectedExpenseMinor;
        public final long endingBalanceMinor;
        public final long minProjectedBalanceMinor;
        public final String minBalanceDateIso;
        public final String firstDeficitDateIso; // null si nunca cae por debajo de 0
        public final boolean isScenario;
        public final String scenarioLabel;
        public final List<CalendarEvent> pendingEvents;
        public final List<String> assumptions;

        public ProjectionResult(int horizonDays, String startDateIso, String endDateIso,
                                long startingLiquidMinor, long totalProjectedIncomeMinor,
                                long totalProjectedExpenseMinor, long endingBalanceMinor,
                                long minProjectedBalanceMinor, String minBalanceDateIso,
                                String firstDeficitDateIso, boolean isScenario, String scenarioLabel,
                                List<CalendarEvent> pendingEvents, List<String> assumptions) {
            this.horizonDays = horizonDays;
            this.startDateIso = startDateIso;
            this.endDateIso = endDateIso;
            this.startingLiquidMinor = startingLiquidMinor;
            this.totalProjectedIncomeMinor = totalProjectedIncomeMinor;
            this.totalProjectedExpenseMinor = totalProjectedExpenseMinor;
            this.endingBalanceMinor = endingBalanceMinor;
            this.minProjectedBalanceMinor = minProjectedBalanceMinor;
            this.minBalanceDateIso = minBalanceDateIso;
            this.firstDeficitDateIso = firstDeficitDateIso;
            this.isScenario = isScenario;
            this.scenarioLabel = scenarioLabel;
            this.pendingEvents = pendingEvents;
            this.assumptions = assumptions;
        }

        public boolean hasDeficitRisk() {
            return firstDeficitDateIso != null;
        }
    }

    // ==================== 4.1 METAS DE AHORRO (SIN DOBLE ASIGNACIÓN) ====================

    /**
     * Calcula cuánto saldo líquido sigue disponible para asignar a metas sin contar
     * el mismo dinero dos veces entre metas activas distintas.
     */
    public static long computeUnallocatedLiquidityMinor(long totalLiquidAssetsBaseMinor,
                                                        List<SavingsGoalItem> activeGoals,
                                                        Map<String, BigDecimal> ratesToBase,
                                                        int baseScale) {
        long totalAllocated = 0L;
        if (activeGoals != null) {
            for (SavingsGoalItem g : activeGoals) {
                if (g == null || g.isArchived == 1) continue;
                BigDecimal rate = ratesToBase != null && ratesToBase.containsKey(g.currencyCode)
                        ? ratesToBase.get(g.currencyCode) : BigDecimal.ONE;
                totalAllocated += MoneyUtils.convertMinor(g.savedAmountMinor, g.currencyScale, rate, baseScale);
            }
        }
        return totalLiquidAssetsBaseMinor - totalAllocated;
    }

    /**
     * Aplica un aporte o retiro a una meta en memoria (para validación antes de persistir):
     * - CONTRIBUTE: suma al acumulado y verifica que no exceda la liquidez no asignada cuando se exige control estricto.
     * - WITHDRAW: resta sin permitir saldo negativo en la meta.
     */
    public static long applyGoalContribution(long currentSavedMinor, String type, long amountMinor) {
        if (amountMinor <= 0) {
            throw new IllegalArgumentException("El monto debe ser mayor a cero.");
        }
        if (GoalContributionItem.TYPE_WITHDRAW.equalsIgnoreCase(type)) {
            if (amountMinor > currentSavedMinor) {
                throw new IllegalArgumentException("No puedes retirar más de lo acumulado en esta meta.");
            }
            return currentSavedMinor - amountMinor;
        }
        return MoneyUtils.safeAdd(currentSavedMinor, amountMinor);
    }

    /**
     * Calcula el aporte diario y mensual requerido para alcanzar una meta antes de {@code goal.targetDate}.
     */
    public static GoalRequirement computeGoalRequirement(SavingsGoalItem goal, String todayIso) {
        if (goal == null) {
            return new GoalRequirement(0L, 0, 0L, 0L, false);
        }
        long remaining = goal.getRemainingMinor();
        if (remaining <= 0 || goal.targetDate == null || goal.targetDate.length() < 10) {
            return new GoalRequirement(remaining, 0, 0L, 0L, false);
        }
        int days = computeSignedDaysBetweenIsoDates(todayIso, goal.targetDate);
        if (days <= 0) {
            return new GoalRequirement(remaining, 0, remaining, remaining, true);
        }
        long reqDaily = BigDecimal.valueOf(remaining)
                .divide(BigDecimal.valueOf(days), 0, RoundingMode.CEILING)
                .longValue();
        BigDecimal months = BigDecimal.valueOf(days)
                .divide(new BigDecimal("30.0"), 4, RoundingMode.HALF_UP);
        long reqMonthly = months.compareTo(BigDecimal.ONE) <= 0
                ? remaining
                : BigDecimal.valueOf(remaining).divide(months, 0, RoundingMode.CEILING).longValue();
        return new GoalRequirement(remaining, days, reqDaily, reqMonthly, false);
    }

    // ==================== 4.2 CALENDARIO FINANCIERO ====================

    /**
     * Construye la lista cronológica de eventos financieros dentro de [windowStartIso, windowEndIso]:
     * - Movimientos fijos activos (distinguiendo PAGADO si existe en appliedOccurrenceKeys "recurringId|yyyy-MM",
     *   VENCIDO si date < todayIso sin aplicar, o PENDIENTE).
     * - Recordatorios (PAGADO si isPaid==1, VENCIDO si dueDate < todayIso y !isPaid, o PENDIENTE).
     * - Vencimientos de tarjetas de crédito activas con deuda pendiente > 0.
     */
    public static List<CalendarEvent> buildCalendarEvents(
            String todayIso,
            String windowStartIso,
            String windowEndIso,
            List<FixedTransaction> fixedList,
            Set<String> appliedOccurrenceKeys,
            List<ReminderItem> reminders,
            List<AccountItem> creditCards,
            Map<Long, Long> cardDebtsBaseMinor,
            Map<String, BigDecimal> ratesToBase,
            int baseScale) {

        List<CalendarEvent> events = new ArrayList<>();
        Set<String> applied = appliedOccurrenceKeys == null ? Collections.<String>emptySet() : appliedOccurrenceKeys;

        // 1. Recurring rules across every month intersecting [windowStartIso, windowEndIso]
        if (fixedList != null) {
            List<String> coveredMonths = listMonthsBetween(windowStartIso, windowEndIso);
            for (FixedTransaction ft : fixedList) {
                if (ft == null || ft.isActive == 0) continue;
                BigDecimal rate = ratesToBase != null && ratesToBase.containsKey(ft.currencyCode)
                        ? ratesToBase.get(ft.currencyCode) : BigDecimal.ONE;
                long baseAmt = MoneyUtils.convertMinor(ft.amountMinor, ft.currencyScale, rate, baseScale);
                boolean isIncome = Transaction.TYPE_INCOME.equals(ft.type);

                for (String ym : coveredMonths) {
                    String schedDate = RecurrenceCalendarUtils.formatScheduledDate(ym, ft.dayOfMonth);
                    if (ft.startDate != null && ft.startDate.length() >= 10 && schedDate.compareTo(ft.startDate.substring(0, 10)) < 0) {
                        continue;
                    }
                    if (schedDate.compareTo(windowStartIso) < 0 || schedDate.compareTo(windowEndIso) > 0) {
                        continue;
                    }
                    String occKey = ft.id + "|" + ym;
                    boolean alreadyPaid = applied.contains(occKey) || ym.equals(ft.lastAppliedMonth);
                    String status = alreadyPaid ? STATUS_PAID
                            : (schedDate.compareTo(todayIso) < 0 ? STATUS_OVERDUE : STATUS_PENDING);
                    events.add(new CalendarEvent(
                            schedDate,
                            (isIncome ? "Ingreso fijo: " : "Gasto fijo: ") + ft.title,
                            isIncome ? KIND_RECURRING_INCOME : KIND_RECURRING_EXPENSE,
                            status, baseAmt, isIncome, "fixed:" + occKey
                    ));
                }
            }
        }

        // 2. Reminders
        if (reminders != null) {
            for (ReminderItem r : reminders) {
                if (r == null || r.dueDate == null || r.dueDate.length() < 10) continue;
                String d = r.dueDate.substring(0, 10);
                if (d.compareTo(windowStartIso) < 0 || d.compareTo(windowEndIso) > 0) continue;
                BigDecimal rate = ratesToBase != null && ratesToBase.containsKey(r.currencyCode)
                        ? ratesToBase.get(r.currencyCode) : BigDecimal.ONE;
                long baseAmt = MoneyUtils.convertMinor(r.amountMinor, r.currencyScale, rate, baseScale);
                String status = (r.isPaid == 1) ? STATUS_PAID
                        : (d.compareTo(todayIso) < 0 ? STATUS_OVERDUE : STATUS_PENDING);
                events.add(new CalendarEvent(
                        d, "Recordatorio: " + r.title, KIND_REMINDER,
                        status, baseAmt, false, "rem:" + r.id
                ));
            }
        }

        // 3. Credit card due dates (only when card has positive debt)
        if (creditCards != null && cardDebtsBaseMinor != null) {
            for (AccountItem card : creditCards) {
                if (card == null || !card.isCreditCard() || card.isArchived == 1 || card.paymentDueDay <= 0) continue;
                Long debtObj = cardDebtsBaseMinor.get(card.id);
                long debt = debtObj == null ? 0L : debtObj;
                if (debt <= 0) continue;

                String dueIso = AccountLedgerUtils.computeNextCardCycleDate(todayIso, card.paymentDueDay);
                if (dueIso.compareTo(windowStartIso) >= 0 && dueIso.compareTo(windowEndIso) <= 0) {
                    String status = dueIso.compareTo(todayIso) < 0 ? STATUS_OVERDUE : STATUS_PENDING;
                    events.add(new CalendarEvent(
                            dueIso, "Pago tarjeta: " + card.name, KIND_CARD_DUE,
                            status, debt, false, "card:" + card.id + "|" + dueIso
                    ));
                }
            }
        }

        Collections.sort(events, new Comparator<CalendarEvent>() {
            @Override
            public int compare(CalendarEvent a, CalendarEvent b) {
                int cmp = a.dateIso.compareTo(b.dateIso);
                if (cmp != 0) return cmp;
                return a.title.compareToIgnoreCase(b.title);
            }
        });
        return events;
    }

    // ==================== 4.3 PROYECCIÓN DE FLUJO 30 / 60 / 90 DÍAS ====================

    /**
     * Proyecta el saldo líquido día a día desde {@code todayIso} durante {@code horizonDays} (30, 60 o 90).
     * - Excluye estrictamente eventos ya PAGADOS (evita doble conteo de recurrencias aplicadas/adelantadas).
     * - Si {@code scenario} no es null, calcula un escenario simulado sin modificar jamás la base real.
     */
    public static ProjectionResult computeCashFlowProjection(
            String todayIso,
            int horizonDays,
            long currentLiquidBaseMinor,
            List<FixedTransaction> fixedList,
            Set<String> appliedOccurrenceKeys,
            List<ReminderItem> reminders,
            List<AccountItem> creditCards,
            Map<Long, Long> cardDebtsBaseMinor,
            Map<String, BigDecimal> ratesToBase,
            int baseScale,
            ScenarioAdjustment scenario) {

        int safeDays = (horizonDays == 60 || horizonDays == 90) ? horizonDays : 30;
        String endIso = addDaysIso(todayIso, safeDays);

        List<CalendarEvent> allWindowEvents = buildCalendarEvents(
                todayIso, todayIso, endIso,
                fixedList, appliedOccurrenceKeys, reminders,
                creditCards, cardDebtsBaseMinor, ratesToBase, baseScale);

        // Include ONLY unpaid/pending events (never double-count confirmed/paid occurrences!)
        List<CalendarEvent> pending = new ArrayList<>();
        Map<String, Long> deltaByDay = new HashMap<>();
        long totalInc = 0L;
        long totalExp = 0L;

        for (CalendarEvent ev : allWindowEvents) {
            if (STATUS_PAID.equals(ev.status)) continue;
            pending.add(ev);
            long signed = ev.isIncome ? ev.amountBaseMinor : -ev.amountBaseMinor;
            if (ev.isIncome) totalInc += ev.amountBaseMinor;
            else totalExp += ev.amountBaseMinor;
            Long prev = deltaByDay.get(ev.dateIso);
            deltaByDay.put(ev.dateIso, (prev == null ? 0L : prev) + signed);
        }

        // Apply temporary in-memory scenario if requested (never touches SQLite)
        boolean isScenario = (scenario != null);
        String scenarioLabel = isScenario ? scenario.label : "Base confirmada";
        if (isScenario) {
            if (scenario.oneTimeExtraIncomeMinor > 0) {
                totalInc += scenario.oneTimeExtraIncomeMinor;
                Long prev = deltaByDay.get(todayIso);
                deltaByDay.put(todayIso, (prev == null ? 0L : prev) + scenario.oneTimeExtraIncomeMinor);
            }
            if (scenario.oneTimeExtraExpenseMinor > 0) {
                totalExp += scenario.oneTimeExtraExpenseMinor;
                Long prev = deltaByDay.get(todayIso);
                deltaByDay.put(todayIso, (prev == null ? 0L : prev) - scenario.oneTimeExtraExpenseMinor);
            }
            if (scenario.monthlyExtraSavingsOrCutMinor != 0) {
                int monthsCount = Math.max(1, safeDays / 30);
                for (int m = 1; m <= monthsCount; m++) {
                    String dIso = addDaysIso(todayIso, Math.min(safeDays, m * 30));
                    if (scenario.monthlyExtraSavingsOrCutMinor > 0) {
                        totalInc += scenario.monthlyExtraSavingsOrCutMinor;
                    } else {
                        totalExp += Math.abs(scenario.monthlyExtraSavingsOrCutMinor);
                    }
                    Long prev = deltaByDay.get(dIso);
                    deltaByDay.put(dIso, (prev == null ? 0L : prev) + scenario.monthlyExtraSavingsOrCutMinor);
                }
            }
        }

        long running = currentLiquidBaseMinor;
        long minBalance = running;
        String minDate = todayIso;
        String firstDeficit = (running < 0) ? todayIso : null;

        for (int i = 0; i <= safeDays; i++) {
            String dayIso = addDaysIso(todayIso, i);
            Long d = deltaByDay.get(dayIso);
            if (d != null) {
                running += d;
            }
            if (running < minBalance) {
                minBalance = running;
                minDate = dayIso;
            }
            if (firstDeficit == null && running < 0) {
                firstDeficit = dayIso;
            }
        }

        List<String> assumptions = new ArrayList<>();
        assumptions.add("Saldo inicial basado en liquidez actual de cuentas activas (sin crédito disponible).");
        assumptions.add("Incluye únicamente recurrencias activas aún no aplicadas, recordatorios impagos y deuda actual de tarjetas.");
        assumptions.add("No incluye gastos variables futuros no programados ni altera tus movimientos reales.");
        if (isScenario) {
            assumptions.add("Escenario simulado temporal activo: " + scenarioLabel + " (no guardado en base de datos).");
        }

        return new ProjectionResult(
                safeDays, todayIso, endIso,
                currentLiquidBaseMinor, totalInc, totalExp,
                running, minBalance, minDate, firstDeficit,
                isScenario, scenarioLabel, pending, assumptions
        );
    }

    // ==================== DATE HELPERS (PURE JAVA, ZERO LOCALE DRIFT) ====================

    public static String addDaysIso(String startIso, int daysToAdd) {
        int[] ymd = RecurrenceCalendarUtils.parseYearMonthDay(startIso);
        int y = ymd[0], m = ymd[1], d = ymd[2];
        int remaining = daysToAdd;
        while (remaining > 0) {
            int dim = RecurrenceCalendarUtils.daysInMonth(y, m);
            if (d + remaining <= dim) {
                d += remaining;
                remaining = 0;
            } else {
                remaining -= (dim - d + 1);
                d = 1;
                m++;
                if (m > 12) {
                    m = 1;
                    y++;
                }
            }
        }
        return String.format(Locale.US, "%04d-%02d-%02d", y, m, d);
    }

    public static int computeSignedDaysBetweenIsoDates(String startIso, String endIso) {
        int[] s = RecurrenceCalendarUtils.parseYearMonthDay(startIso);
        int[] e = RecurrenceCalendarUtils.parseYearMonthDay(endIso);
        long j1 = toJulianDay(s[0], s[1], s[2]);
        long j2 = toJulianDay(e[0], e[1], e[2]);
        return (int) (j2 - j1);
    }

    private static long toJulianDay(int y, int m, int d) {
        int a = (14 - m) / 12;
        int yy = y + 4800 - a;
        int mm = m + 12 * a - 3;
        return d + (153L * mm + 2) / 5 + 365L * yy + yy / 4 - yy / 100 + yy / 400 - 32045;
    }

    private static List<String> listMonthsBetween(String startIso, String endIso) {
        List<String> list = new ArrayList<>();
        if (startIso == null || endIso == null || startIso.length() < 7 || endIso.length() < 7) return list;
        String cur = startIso.substring(0, 7);
        String end = endIso.substring(0, 7);
        int guard = 0;
        while (cur.compareTo(end) <= 0 && guard < 36) {
            list.add(cur);
            cur = RecurrenceCalendarUtils.addMonths(cur, 1);
            guard++;
        }
        return list;
    }
}
