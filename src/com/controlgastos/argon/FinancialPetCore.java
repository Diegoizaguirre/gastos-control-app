package com.controlgastos.argon;

import java.util.Locale;

/**
 * Núcleo puro de reglas y estado de FinancialPet (sin dependencias Android para pruebas unitarias en JVM).
 * Implementa exactamente el contrato de mascota_financiera.patch:
 * - Especies: 0=Perro (Milo), 1=Gato (Luna), 2=Conejo (Nube)
 * - Etapas: Bebé (0), Joven (60), Adulto (180), Experto (360) XP
 * - Revisión diaria: +1 ración por fecha (incluso sin movimientos); +3 extra cada 7 días consecutivos
 * - Cierre de mes: +5 raciones si reviews >= 7, límite válido sin cambios, misma moneda y gasto <= límite
 * - Alimentar: consume 1 ración y otorga +10 XP; sin pérdida de XP ni uso de dinero real.
 */
final class FinancialPetCore {

    static final String STATE_KEY = "financial_pet_v1";
    static final int MAX = 1000000;
    static final int[] STAGES = {0, 60, 180, 360};
    static final String[] AGE = {"Bebé", "Joven", "Adulto", "Experto"};
    static final String[] ANIMALS = {"Perro", "Gato", "Conejo"};
    static final String[] NAMES = {"Milo", "Luna", "Nube"};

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

        int stage() {
            int n = 0;
            while (n < 3 && xp >= STAGES[n + 1]) n++;
            return n;
        }

        boolean adopted() {
            return species >= 0 && species < 3;
        }
    }

    static final class SyncResult {
        final State state;
        final boolean changed;
        final boolean awardedMonthlyBonus;

        SyncResult(State state, boolean changed, boolean awardedMonthlyBonus) {
            this.state = state;
            this.changed = changed;
            this.awardedMonthlyBonus = awardedMonthlyBonus;
        }
    }

    static final class ReviewResult {
        final State state;
        final boolean granted;
        final int rewardRations;

        ReviewResult(State state, boolean granted, int rewardRations) {
            this.state = state;
            this.granted = granted;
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
        startMonth(s, currentMonth, limit, currency);
        return s;
    }

    /**
     * Sincroniza mes observado, cierre mensual (+5 raciones si elegible) e invalidación si cambia límite/moneda.
     */
    static SyncResult syncMonth(State s, String currentMonth, String currentCurrency,
                                double currentLimit, double closedMonthSpent) {
        if (s == null || !s.adopted()) {
            return new SyncResult(s == null ? new State() : s, false, false);
        }
        String curCode = currentCurrency == null ? "" : currentCurrency;
        if (s.month == null || s.month.isEmpty()) {
            startMonth(s, currentMonth, currentLimit, curCode);
            return new SyncResult(s, true, false);
        }
        if (currentMonth.compareTo(s.month) > 0) {
            boolean bonus = false;
            if (s.budgetEligible && curCode.equals(s.currency) && s.reviews >= 7
                    && closedMonthSpent >= 0 && closedMonthSpent <= s.limit) {
                s.food = bounded(s.food + 5);
                bonus = true;
            }
            startMonth(s, currentMonth, currentLimit, curCode);
            return new SyncResult(s, true, bonus);
        }
        if (currentMonth.equals(s.month) && s.budgetEligible
                && (!curCode.equals(s.currency) || Double.compare(s.limit, currentLimit) != 0)) {
            s.budgetEligible = false;
            return new SyncResult(s, true, false);
        }
        return new SyncResult(s, false, false);
    }

    /**
     * Confirmación explícita de revisión diaria: +1 ración por fecha; +3 extra cada 7 días consecutivos.
     */
    static ReviewResult confirmDailyReview(State s, String todayIso, String yesterdayIso, String currentMonth) {
        if (s == null || !s.adopted()) {
            return new ReviewResult(s == null ? new State() : s, false, 0);
        }
        if (todayIso == null || todayIso.compareTo(s.lastDay) <= 0 || !currentMonth.equals(s.month)) {
            return new ReviewResult(s, false, 0);
        }
        s.streak = (yesterdayIso != null && yesterdayIso.equals(s.lastDay)) ? bounded(s.streak + 1) : 1;
        s.lastDay = todayIso;
        s.reviews = Math.min(31, s.reviews + 1);
        int reward = 1 + (s.streak % 7 == 0 ? 3 : 0);
        s.food = bounded(s.food + reward);
        return new ReviewResult(s, true, reward);
    }

    /**
     * Alimenta a la mascota: consume 1 ración y otorga +10 XP.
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
