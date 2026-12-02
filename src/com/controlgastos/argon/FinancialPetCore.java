package com.controlgastos.argon;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Núcleo puro de reglas y estado de FinancialPet (sin dependencias Android para pruebas unitarias en JVM).
 * Conserva íntegramente el contrato base (Milo/Luna/Nube, etapas 0/60/180/360 XP, +1 revisión diaria,
 * +3 racha 7 días, +5 cierre mensual, +10 XP por ración) y agrega en Fase 8 (v2.3.0):
 * - Claves de evento idempotentes únicas por tipo/período/entidad (sin duplicación por reintentos ni cambio de zona horaria).
 * - Lista blanca ética de hábitos saludables (nunca recompensa gastar dinero ni ocultar gastos; nunca penaliza ni muere).
 * - Bandera `enabled` para ocultar/desactivar la mascota sin borrar especie, XP, raciones ni historial.
 */
final class FinancialPetCore {

    static final String STATE_KEY = "financial_pet_v1";
    static final String PET_ENABLED_SETTING_KEY = "pet_enabled";
    static final int MAX = 1000000;
    static final int MAX_TRACKED_EVENT_KEYS = 256;
    static final int[] STAGES = {0, 60, 180, 360};
    static final String[] AGE = {"Bebé", "Joven", "Adulto", "Experto"};
    static final String[] ANIMALS = {"Perro", "Gato", "Conejo"};
    static final String[] NAMES = {"Milo", "Luna", "Nube"};

    // Phase 8 canonical idempotent reward event types (ethical whitelist: habits only, NEVER spending)
    static final String EVENT_DAILY_REVIEW = "DAILY_REVIEW";
    static final String EVENT_STREAK_7D = "STREAK_7D";
    static final String EVENT_MONTHLY_BUDGET = "MONTHLY_BUDGET";
    static final String EVENT_RECONCILE_TRAY = "RECONCILE_TRAY";
    static final String EVENT_GOAL_CONTRIB = "GOAL_CONTRIB";
    static final String EVENT_GOAL_COMPLETED = "GOAL_COMPLETED";

    static final class State {
        int species = -1;
        int food;
        int xp;
        int streak;
        int reviews;
        String name = "";
        String lastDay = "";
        String month = "";
        String currency = "";
        double limit;
        boolean budgetEligible;
        boolean enabled = true;
        final LinkedHashSet<String> grantedEventKeys = new LinkedHashSet<>();

        int stage() {
            int n = 0;
            while (n < 3 && xp >= STAGES[n + 1]) n++;
            return n;
        }

        boolean adopted() {
            return species >= 0 && species < 3;
        }

        void recordEventKey(String key) {
            if (key == null || key.trim().isEmpty()) return;
            grantedEventKeys.add(key.trim());
            while (grantedEventKeys.size() > MAX_TRACKED_EVENT_KEYS) {
                String oldest = grantedEventKeys.iterator().next();
                grantedEventKeys.remove(oldest);
            }
        }
    }

    static final class SyncResult {
        final State state;
        final boolean changed;
        final boolean awardedMonthlyBonus;
        final String awardedEventKey;

        SyncResult(State state, boolean changed, boolean awardedMonthlyBonus) {
            this(state, changed, awardedMonthlyBonus, null);
        }

        SyncResult(State state, boolean changed, boolean awardedMonthlyBonus, String awardedEventKey) {
            this.state = state;
            this.changed = changed;
            this.awardedMonthlyBonus = awardedMonthlyBonus;
            this.awardedEventKey = awardedEventKey;
        }
    }

    static final class ReviewResult {
        final State state;
        final boolean granted;
        final int rewardRations;
        final String dailyEventKey;
        final String streakEventKey;

        ReviewResult(State state, boolean granted, int rewardRations) {
            this(state, granted, rewardRations, null, null);
        }

        ReviewResult(State state, boolean granted, int rewardRations, String dailyEventKey, String streakEventKey) {
            this.state = state;
            this.granted = granted;
            this.rewardRations = rewardRations;
            this.dailyEventKey = dailyEventKey;
            this.streakEventKey = streakEventKey;
        }
    }

    static final class EventGrantResult {
        final State state;
        final boolean granted;
        final boolean duplicate;
        final String eventKey;
        final int rewardRations;

        EventGrantResult(State state, boolean granted, boolean duplicate, String eventKey, int rewardRations) {
            this.state = state;
            this.granted = granted;
            this.duplicate = duplicate;
            this.eventKey = eventKey;
            this.rewardRations = rewardRations;
        }
    }

    static final class FeedResult {
        final State state;
        final boolean fed;
        final boolean evolved;
        final int newStage;

        FeedResult(State state, boolean fed, boolean evolved, int newStage) {
            this.state = state;
            this.fed = fed;
            this.evolved = evolved;
            this.newStage = newStage;
        }
    }

    private FinancialPetCore() {}

    static int bounded(int n) {
        return Math.min(MAX, Math.max(0, n));
    }

    static boolean validLimit(double n) {
        return n > 0 && !Double.isNaN(n) && !Double.isInfinite(n);
    }

    /**
     * Ethical whitelist (Phase 8): only healthy review, reconciliation, budget adherence,
     * and savings-goal milestones can earn pet food. Spending money or hiding expenses is never rewarded.
     */
    static boolean isAllowedRewardEventType(String eventType) {
        return EVENT_DAILY_REVIEW.equals(eventType)
                || EVENT_STREAK_7D.equals(eventType)
                || EVENT_MONTHLY_BUDGET.equals(eventType)
                || EVENT_RECONCILE_TRAY.equals(eventType)
                || EVENT_GOAL_CONTRIB.equals(eventType)
                || EVENT_GOAL_COMPLETED.equals(eventType);
    }

    /**
     * Builds a canonical unique idempotency key per (type, period, entity).
     */
    static String buildEventKey(String eventType, String periodKey, String entityKey) {
        String t = eventType == null ? "" : eventType.trim().toUpperCase(Locale.US);
        String p = periodKey == null ? "" : periodKey.trim();
        String e = entityKey == null ? "" : entityKey.trim();
        if (e.isEmpty()) {
            return t + ":" + p;
        }
        return t + ":" + p + ":" + e;
    }

    static void startMonth(State s, String month, double limit, String currency) {
        s.month = month == null ? "" : month;
        s.reviews = 0;
        s.limit = validLimit(limit) ? limit : 0;
        s.currency = currency == null ? "" : currency;
        s.budgetEligible = validLimit(limit);
    }

    static State adopt(int species, String currentMonth, double limit, String currency) {
        if (species < 0 || species >= 3) {
            throw new IllegalArgumentException("Especie inválida: " + species);
        }
        State s = new State();
        s.species = species;
        s.name = NAMES[species];
        s.enabled = true;
        startMonth(s, currentMonth, limit, currency);
        return s;
    }

    /**
     * Sincroniza mes observado, cierre mensual (+5 raciones si elegible e idempotente)
     * e invalidación si cambia límite/moneda. Resiste cambios de fecha/zona horaria hacia atrás.
     */
    static SyncResult syncMonth(State s, String currentMonth, String currentCurrency,
                                double currentLimit, double closedMonthSpent) {
        if (s == null || !s.adopted()) {
            return new SyncResult(s == null ? new State() : s, false, false, null);
        }
        String curCode = currentCurrency == null ? "" : currentCurrency;
        if (s.month == null || s.month.isEmpty()) {
            startMonth(s, currentMonth, currentLimit, curCode);
            return new SyncResult(s, true, false, null);
        }
        // Ignore backward clock/timezone jumps to earlier months without losing state
        if (currentMonth == null || currentMonth.compareTo(s.month) < 0) {
            return new SyncResult(s, false, false, null);
        }
        if (currentMonth.compareTo(s.month) > 0) {
            boolean bonus = false;
            String monthlyKey = buildEventKey(EVENT_MONTHLY_BUDGET, s.month, "");
            if (s.budgetEligible && curCode.equals(s.currency) && s.reviews >= 7
                    && closedMonthSpent >= 0 && closedMonthSpent <= s.limit
                    && !s.grantedEventKeys.contains(monthlyKey)) {
                s.food = bounded(s.food + 5);
                s.recordEventKey(monthlyKey);
                bonus = true;
            }
            startMonth(s, currentMonth, currentLimit, curCode);
            return new SyncResult(s, true, bonus, bonus ? monthlyKey : null);
        }
        if (currentMonth.equals(s.month) && s.budgetEligible
                && (!curCode.equals(s.currency) || Double.compare(s.limit, currentLimit) != 0)) {
            s.budgetEligible = false;
            return new SyncResult(s, true, false, null);
        }
        return new SyncResult(s, false, false, null);
    }

    /**
     * Confirmación explícita de revisión diaria: +1 ración por fecha; +3 extra cada 7 días consecutivos.
     * Estrictamente idempotente por clave DAILY_REVIEW:<yyyy-MM-dd> y resistente a saltos de reloj/zona horaria.
     */
    static ReviewResult confirmDailyReview(State s, String todayIso, String yesterdayIso, String currentMonth) {
        if (s == null || !s.adopted()) {
            return new ReviewResult(s == null ? new State() : s, false, 0, null, null);
        }
        if (todayIso == null || todayIso.trim().isEmpty() || !currentMonth.equals(s.month)) {
            return new ReviewResult(s, false, 0, null, null);
        }
        String dailyKey = buildEventKey(EVENT_DAILY_REVIEW, todayIso, "");
        if (todayIso.compareTo(s.lastDay) <= 0 || s.grantedEventKeys.contains(dailyKey)) {
            return new ReviewResult(s, false, 0, null, null);
        }
        s.streak = (yesterdayIso != null && yesterdayIso.equals(s.lastDay)) ? bounded(s.streak + 1) : 1;
        s.lastDay = todayIso;
        s.reviews = Math.min(31, s.reviews + 1);
        s.recordEventKey(dailyKey);

        int reward = 1;
        String streakKey = null;
        if (s.streak % 7 == 0) {
            String candidateStreakKey = buildEventKey(EVENT_STREAK_7D, todayIso, "s" + s.streak);
            if (!s.grantedEventKeys.contains(candidateStreakKey)) {
                reward += 3;
                s.recordEventKey(candidateStreakKey);
                streakKey = candidateStreakKey;
            }
        }
        s.food = bounded(s.food + reward);
        return new ReviewResult(s, true, reward, dailyKey, streakKey);
    }

    /**
     * Grants an idempotent habit reward (reconciliation, savings goal contribution/completion)
     * strictly deduplicated by unique (eventType, periodKey, entityKey).
     * Rejects non-whitelisted event types (e.g., spending money) and duplicate events.
     */
    static EventGrantResult grantIdempotentEvent(
            State s, String eventType, String periodKey, String entityKey, int rations) {
        if (s == null || !s.adopted()) {
            return new EventGrantResult(s == null ? new State() : s, false, false, null, 0);
        }
        if (!isAllowedRewardEventType(eventType)) {
            throw new IllegalArgumentException("Tipo de evento de recompensa no permitido: " + eventType);
        }
        if (rations <= 0 || rations > 10) {
            throw new IllegalArgumentException("Cantidad de raciones fuera de rango: " + rations);
        }
        String key = buildEventKey(eventType, periodKey, entityKey);
        if (s.grantedEventKeys.contains(key)) {
            return new EventGrantResult(s, false, true, key, 0);
        }
        s.food = bounded(s.food + rations);
        s.recordEventKey(key);
        return new EventGrantResult(s, true, false, key, rations);
    }

    /**
     * Alimenta a la mascota: consume 1 ración y otorga +10 XP. Nunca penaliza ni reduce XP.
     */
    static FeedResult feed(State s) {
        if (s == null || !s.adopted() || s.food <= 0) {
            return new FeedResult(s == null ? new State() : s, false, false, s == null ? 0 : s.stage());
        }
        int oldStage = s.stage();
        s.food--;
        s.xp = bounded(s.xp + 10);
        int newStage = s.stage();
        return new FeedResult(s, true, newStage > oldStage, newStage);
    }

    /**
     * Enables or disables pet UI visibility without erasing species, XP, food, streak, or reward keys.
     */
    static void setEnabled(State s, boolean enabled) {
        if (s != null) {
            s.enabled = enabled;
        }
    }

    static Set<String> mergeGrantedEventKeys(Set<String> localKeys, Set<String> incomingKeys) {
        LinkedHashSet<String> merged = new LinkedHashSet<>();
        if (localKeys != null) merged.addAll(localKeys);
        if (incomingKeys != null) merged.addAll(incomingKeys);
        return Collections.unmodifiableSet(merged);
    }

    static int computeActiveStreak(State s, String todayIso, String yesterdayIso) {
        if (s == null || !s.adopted()) return 0;
        return (s.lastDay.equals(todayIso) || s.lastDay.equals(yesterdayIso)) ? s.streak : 0;
    }

    /**
     * Determina si la clave settings.financial_pet_v1 debe omitirse durante una restauración.
     * - Combinar (isMerge=true): nunca sobrescribe una mascota local existente.
     * - Reemplazar (isMerge=false): adopta la mascota del respaldo si viene presente.
     */
    static boolean shouldKeepExistingLocalPetOnRestore(boolean isMerge, String existingLocalValue) {
        return isMerge && existingLocalValue != null && !existingLocalValue.trim().isEmpty();
    }

    static String formatHeaderBadge(State s, String todayIso, String yesterdayIso) {
        if (s == null || !s.adopted()) {
            return "🐾 Mascota";
        }
        int st = computeActiveStreak(s, todayIso, yesterdayIso);
        return String.format(Locale.US, "🔥%d · 🥣%d", st, s.food);
    }
}
