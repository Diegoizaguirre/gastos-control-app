package com.controlgastos.argon;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;
import java.util.Set;

/**
 * Mascota financiera (Argon Pets — compatible con mascota_financiera.patch, DESIGN_v2.md y Fase 8 v2.3.0).
 * Motor único de mascotas: Android API 21+, Java 8, Canvas vectorial offline, persistencia conjunta
 * atómica en settings.financial_pet_v1 + pet_reward_events sin permisos adicionales.
 */
public final class FinancialPet {
    public static final String STATE_KEY = FinancialPetCore.STATE_KEY;

    // Color ámbar para medalla/chispas vectoriales del PetView
    private static final int REWARD_BG = 0xfff4b740;

    // Tokens Fase 7/8 WCAG 2.1 resueltos dinámicamente según el tema activo (Claro / Oscuro)
    private final int colorPrimary;
    private final int colorPrimaryDark;
    private final int colorPrimarySoft;
    private final int colorPrimaryBorder;
    private final int colorSurface;
    private final int colorBorder;
    private final int colorTitle;
    private final int colorBody;
    private final int colorRewardText;

    private final Activity activity;
    private final DatabaseHelper db;
    private final LinearLayout card;
    private final TextView headline, summary;
    private final ProgressBar cardProgress;
    private final Button btnCardFeed, open;
    private final PetView miniature;
    private LinearLayout embeddedTabContainer;
    private Runnable onStateChangedCallback;

    /** Instalar después de initViews, debajo de la tarjeta de presupuesto en Inicio. */
    public FinancialPet(Activity activity, DatabaseHelper db, LinearLayout dashboard) {
        this.activity = activity;
        this.db = db;
        this.colorPrimary = resolveColor(activity, R.color.primary);
        this.colorPrimaryDark = resolveColor(activity, R.color.primary_dark);
        this.colorPrimarySoft = resolveColor(activity, R.color.primary_soft);
        this.colorPrimaryBorder = resolveColor(activity, R.color.primary_border);
        this.colorSurface = resolveColor(activity, R.color.surface);
        this.colorBorder = resolveColor(activity, R.color.border);
        this.colorTitle = resolveColor(activity, R.color.text_primary);
        this.colorBody = resolveColor(activity, R.color.text_secondary);
        this.colorRewardText = resolveColor(activity, R.color.reward_on_fill);

        card = column(activity);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(rounded(colorPrimarySoft, colorPrimaryBorder, 20));
        card.setElevation(dp(2));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
        cp.topMargin = dp(14);
        dashboard.addView(card, Math.min(2, dashboard.getChildCount()), cp);

        TextView label = text("TU COMPAÑERO FINANCIERO", 11, colorPrimaryDark, true);
        card.addView(label);

        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
        rp.topMargin = dp(6);
        row.setLayoutParams(rp);

        miniature = new PetView(activity, 0, 0);
        miniature.setContentDescription("Ilustración de tu mascota financiera");
        row.addView(miniature, new LinearLayout.LayoutParams(dp(92), dp(92)));

        LinearLayout words = column(activity);
        words.setPadding(dp(12), 0, 0, 0);
        headline = text("", 16, colorTitle, true);
        summary = text("", 12, colorBody, false);
        cardProgress = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        cardProgress.setProgressTintList(ColorStateList.valueOf(colorPrimaryDark));
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(-1, dp(10));
        pp.topMargin = dp(6);
        cardProgress.setLayoutParams(pp);
        words.addView(headline);
        words.addView(summary);
        words.addView(cardProgress);
        row.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        card.addView(row);

        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-1, -2);
        ap.topMargin = dp(10);
        actions.setLayoutParams(ap);

        btnCardFeed = rewardButton("Alimentar (+10 XP)");
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(0, -2, 1);
        fp.rightMargin = dp(8);
        btnCardFeed.setLayoutParams(fp);
        btnCardFeed.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                feedOnce(miniature);
            }
        });

        open = button("Elegir mascota", true);
        LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(0, -2, 1);
        open.setLayoutParams(op);
        open.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showHome();
            }
        });

        actions.addView(btnCardFeed);
        actions.addView(open);
        card.addView(actions);
    }

    public void setOnStateChangedCallback(Runnable callback) {
        this.onStateChangedCallback = callback;
    }

    public void attachTabContainer(LinearLayout container) {
        this.embeddedTabContainer = container;
        renderEmbeddedTab(sync());
    }

    public boolean isPetEnabled() {
        return db.isPetEnabled();
    }

    public void setPetEnabled(boolean enabled) {
        db.setPetEnabled(enabled);
        FinancialPetCore.State s = load();
        if (s.adopted()) {
            FinancialPetCore.setEnabled(s, enabled);
            save(s);
        }
        refresh();
    }

    public String getHeaderBadgeText() {
        return FinancialPetCore.formatHeaderBadge(load(), DatabaseHelper.getTodayDatePrefix(), yesterday());
    }

    private FinancialPetCore.State load() {
        FinancialPetCore.State s = new FinancialPetCore.State();
        s.enabled = db.isPetEnabled();
        try {
            JSONObject j = new JSONObject(db.getSetting(STATE_KEY, "{}"));
            s.species = j.optInt("species", -1);
            if (!s.adopted()) return s;
            s.name = j.optString("name", FinancialPetCore.NAMES[s.species]);
            s.food = FinancialPetCore.bounded(j.optInt("food", 0));
            s.xp = FinancialPetCore.bounded(j.optInt("xp", 0));
            s.streak = FinancialPetCore.bounded(j.optInt("streak", 0));
            s.reviews = Math.min(31, FinancialPetCore.bounded(j.optInt("reviews", 0)));
            s.lastDay = j.optString("lastDay", "");
            s.month = j.optString("month", "");
            s.currency = j.optString("currency", "");
            s.limit = j.optDouble("limit", 0);
            s.budgetEligible = j.optBoolean("budgetEligible", false) && FinancialPetCore.validLimit(s.limit);
            JSONArray keysArr = j.optJSONArray("grantedEventKeys");
            if (keysArr != null) {
                for (int i = 0; i < keysArr.length(); i++) {
                    s.recordEventKey(keysArr.optString(i, ""));
                }
            }
            // Merge persisted SQLite idempotency ledger so duplicates remain blocked across restarts/restores
            try {
                Set<String> dbKeys = db.getAllPetRewardEventKeys();
                for (String k : dbKeys) s.recordEventKey(k);
            } catch (Exception ignored) {}
        } catch (JSONException e) {
            return s;
        }
        return s;
    }

    private String serializeState(FinancialPetCore.State s) {
        try {
            JSONObject j = new JSONObject();
            j.put("species", s.species);
            j.put("name", s.name);
            j.put("food", s.food);
            j.put("xp", s.xp);
            j.put("streak", s.streak);
            j.put("reviews", s.reviews);
            j.put("lastDay", s.lastDay);
            j.put("month", s.month);
            j.put("currency", s.currency);
            j.put("limit", FinancialPetCore.validLimit(s.limit) ? s.limit : 0);
            j.put("budgetEligible", s.budgetEligible);
            j.put("enabled", s.enabled);
            JSONArray keysArr = new JSONArray();
            for (String k : s.grantedEventKeys) {
                keysArr.put(k);
            }
            j.put("grantedEventKeys", keysArr);
            return j.toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private void save(FinancialPetCore.State s) {
        db.setSetting(STATE_KEY, serializeState(s));
    }

    private double currentLimit() {
        CurrencyItem defCur = db.getDefaultCurrency();
        long limitMinor = db.getMonthlyExpenseLimitMinor();
        if (limitMinor > 0 && defCur != null) {
            double v = MoneyUtils.minorToMajor(limitMinor, defCur.scale).doubleValue();
            return FinancialPetCore.validLimit(v) ? v : 0;
        }
        try {
            double n = Double.parseDouble(db.getSetting("monthly_expense_limit", "0"));
            return FinancialPetCore.validLimit(n) ? n : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    private double getMonthExpenseMajor(String monthYear) {
        CurrencyItem defCur = db.getDefaultCurrency();
        long minor = db.getMonthExpenseMinor(monthYear);
        return MoneyUtils.minorToMajor(minor, defCur != null ? defCur.scale : 2).doubleValue();
    }

    private static String yesterday() {
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DAY_OF_YEAR, -1);
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(c.getTime());
    }

    /** Recompensa al cerrar el mes (reglas exactas de mascota_financiera.patch). */
    private FinancialPetCore.State sync() {
        FinancialPetCore.State s = load();
        if (!s.adopted()) return s;
        String month = DatabaseHelper.getCurrentMonthYear();
        String currency = db.getDefaultCurrency().code;
        double limit = currentLimit();
        double closedSpent = (!s.month.isEmpty() && month.compareTo(s.month) > 0)
                ? getMonthExpenseMajor(s.month) : 0.0;

        String closedMonth = s.month;
        FinancialPetCore.SyncResult res = FinancialPetCore.syncMonth(s, month, currency, limit, closedSpent);
        if (res.changed) {
            if (res.awardedMonthlyBonus && res.awardedEventKey != null) {
                boolean committed = db.commitPetRewardEventAtomic(
                        res.awardedEventKey,
                        FinancialPetCore.EVENT_MONTHLY_BUDGET,
                        closedMonth,
                        "",
                        5,
                        serializeState(res.state));
                if (committed && isPetEnabled()) {
                    toast("¡Presupuesto del mes cumplido! +5 raciones");
                }
            } else {
                save(res.state);
            }
        }
        return res.state;
    }

    /** Llamar tras cambios financieros o al regresar a la Activity. */
    public void refresh() {
        FinancialPetCore.State s = sync();
        render(s);
        renderEmbeddedTab(s);
        if (onStateChangedCallback != null) onStateChangedCallback.run();
    }

    private void render(FinancialPetCore.State s) {
        if (!isPetEnabled()) {
            card.setVisibility(View.GONE);
            return;
        }
        card.setVisibility(View.VISIBLE);
        int st = s.stage();
        miniature.setPet(s.adopted() ? s.species : 0, st);
        headline.setText(s.adopted() ? s.name + " · " + FinancialPetCore.AGE[st] : "Adopta un compañero");
        if (s.adopted()) {
            int activeStreak = FinancialPetCore.computeActiveStreak(s, DatabaseHelper.getTodayDatePrefix(), yesterday());
            String revStatus = DatabaseHelper.getTodayDatePrefix().equals(s.lastDay)
                    ? "Revisión de hoy lista" : "Revisa tus finanzas hoy";
            summary.setText(s.food + " raciones · " + s.xp + " XP · Racha " + activeStreak + "d\n" + revStatus);
            cardProgress.setVisibility(View.VISIBLE);
            cardProgress.setMax(st == 3 ? 1 : FinancialPetCore.STAGES[st + 1] - FinancialPetCore.STAGES[st]);
            cardProgress.setProgress(st == 3 ? 1 : s.xp - FinancialPetCore.STAGES[st]);
            btnCardFeed.setVisibility(View.VISIBLE);
            btnCardFeed.setEnabled(s.food > 0);
            btnCardFeed.setAlpha(s.food > 0 ? 1f : 0.48f);
            btnCardFeed.setText(s.food > 0 ? "Alimentar (1)" : "Sin raciones");
            open.setText("Cuidar");
        } else {
            summary.setText("Milo, Luna o Nube. Haz crecer a tu compañero con buenos hábitos.");
            cardProgress.setVisibility(View.GONE);
            btnCardFeed.setVisibility(View.GONE);
            open.setText("Elegir mascota");
        }
    }

    /** Confirmación explícita de revisión diaria con transacción atómica idempotente (Fase 8). */
    public void confirmDailyReview() {
        FinancialPetCore.State s = sync();
        String todayIso = DatabaseHelper.getTodayDatePrefix();
        FinancialPetCore.ReviewResult res = FinancialPetCore.confirmDailyReview(
                s, todayIso, yesterday(), DatabaseHelper.getCurrentMonthYear());
        if (!res.granted || res.dailyEventKey == null) return;
        boolean committed = db.commitPetRewardEventAtomic(
                res.dailyEventKey,
                FinancialPetCore.EVENT_DAILY_REVIEW,
                todayIso,
                "",
                res.rewardRations,
                serializeState(res.state));
        if (!committed) return;
        render(res.state);
        renderEmbeddedTab(res.state);
        if (onStateChangedCallback != null) onStateChangedCallback.run();
        if (isPetEnabled()) {
            toast("Revisión completada: +" + res.rewardRations + " raciones");
        }
    }

    /**
     * Fase 8: Recompensa idempotente (+1 ración máx. 1 vez/día) al conciliar elementos
     * de la Bandeja de Revisión (nunca por gastar dinero).
     */
    public void onReconciliationHabitCompleted() {
        if (!isPetEnabled()) return;
        FinancialPetCore.State s = sync();
        if (!s.adopted()) return;
        String todayIso = DatabaseHelper.getTodayDatePrefix();
        FinancialPetCore.EventGrantResult res = FinancialPetCore.grantIdempotentEvent(
                s, FinancialPetCore.EVENT_RECONCILE_TRAY, todayIso, "tray", 1);
        if (!res.granted) return;
        boolean committed = db.commitPetRewardEventAtomic(
                res.eventKey,
                FinancialPetCore.EVENT_RECONCILE_TRAY,
                todayIso,
                "tray",
                res.rewardRations,
                serializeState(res.state));
        if (!committed) return;
        render(res.state);
        renderEmbeddedTab(res.state);
        if (onStateChangedCallback != null) onStateChangedCallback.run();
        toast("¡Conciliación al día! +1 ración para " + res.state.name);
    }

    /**
     * Fase 8: Recompensa idempotente por avance o cumplimiento de meta de ahorro:
     * +1 ración máx. 1 vez/mes por meta al aportar, y +3 raciones única vez al completarla.
     */
    public void onSavingsGoalMilestone(String goalUuid, boolean completed) {
        if (!isPetEnabled() || goalUuid == null || goalUuid.trim().isEmpty()) return;
        FinancialPetCore.State s = sync();
        if (!s.adopted()) return;
        String month = DatabaseHelper.getCurrentMonthYear();
        String eventType = completed ? FinancialPetCore.EVENT_GOAL_COMPLETED : FinancialPetCore.EVENT_GOAL_CONTRIB;
        String period = completed ? "once" : month;
        int rations = completed ? 3 : 1;

        FinancialPetCore.EventGrantResult res = FinancialPetCore.grantIdempotentEvent(
                s, eventType, period, goalUuid.trim(), rations);
        if (!res.granted) return;
        boolean committed = db.commitPetRewardEventAtomic(
                res.eventKey,
                eventType,
                period,
                goalUuid.trim(),
                res.rewardRations,
                serializeState(res.state));
        if (!committed) return;
        render(res.state);
        renderEmbeddedTab(res.state);
        if (onStateChangedCallback != null) onStateChangedCallback.run();
        toast(completed
                ? "🏆 ¡Meta completada! +3 raciones para " + res.state.name
                : "🎯 ¡Aporte de ahorro! +1 ración para " + res.state.name);
    }

    private void feedOnce(PetView viewToCelebrate) {
        FinancialPetCore.State a = sync();
        FinancialPetCore.FeedResult res = FinancialPetCore.feed(a);
        if (!res.fed) return;
        save(res.state);
        render(res.state);
        renderEmbeddedTab(res.state);
        if (viewToCelebrate != null) {
            if (res.evolved) viewToCelebrate.celebrateLevelUp();
            else viewToCelebrate.celebrateFeed();
        }
        if (onStateChangedCallback != null) onStateChangedCallback.run();
        if (res.evolved) {
            toast("🎉 ¡" + res.state.name + " subió a " + FinancialPetCore.AGE[res.newStage] + "!");
        } else {
            toast("+10 XP para " + res.state.name);
        }
    }

    /** Renderiza la pantalla dedicada de Mascota. */
    public void renderEmbeddedTab(FinancialPetCore.State s) {
        if (embeddedTabContainer == null) return;
        embeddedTabContainer.removeAllViews();

        if (!isPetEnabled()) {
            LinearLayout box = column(activity);
            box.setBackground(rounded(colorSurface, colorPrimaryBorder, 20));
            box.setPadding(dp(18), dp(18), dp(18), dp(18));
            box.addView(text("🐾 Mascota financiera desactivada", 17, colorTitle, true));
            TextView msg = text(
                    "Tu compañero financiero está oculto por preferencia. "
                            + (s.adopted()
                            ? ("Tu progreso con " + s.name + " (" + s.xp + " XP, " + s.food
                            + " raciones) sigue guardado de forma segura sin penalizaciones.")
                            : "Puedes reactivarlo cuando gustes sin afectar tus datos financieros."),
                    13, colorBody, false);
            msg.setPadding(0, dp(8), 0, dp(10));
            box.addView(msg);
            Button btnReactivate = button("Reactivar mascota financiera", true);
            btnReactivate.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { setPetEnabled(true); }
            });
            box.addView(btnReactivate);
            embeddedTabContainer.addView(box);
            return;
        }

        if (!s.adopted()) {
            buildAdoptionUi(embeddedTabContainer, null);
        } else {
            buildCompanionUi(embeddedTabContainer, s, null);
        }
    }

    public void showHome() {
        FinancialPetCore.State s = sync();
        render(s);
        if (!s.adopted()) {
            showAdoption();
            return;
        }
        ScrollView scroll = new ScrollView(activity);
        LinearLayout root = column(activity);
        root.setPadding(dp(18), dp(10), dp(18), dp(16));
        scroll.addView(root);
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("Tu compañero financiero")
                .setView(scroll)
                .setNegativeButton("Cerrar", null)
                .create();
        buildCompanionUi(root, s, dialog);
        dialog.show();
    }

    private void buildCompanionUi(LinearLayout root, FinancialPetCore.State initial, final AlertDialog hostDialog) {
        final TextView name = text("", 22, colorTitle, true);
        name.setGravity(Gravity.CENTER);
        root.addView(name);

        final PetView pet = new PetView(activity, initial.species, initial.stage());
        pet.setBackground(rounded(colorPrimarySoft, colorPrimaryBorder, 20));
        pet.setContentDescription("Mascota animada: " + FinancialPetCore.ANIMALS[initial.species] + ". Toca para acariciar.");
        LinearLayout.LayoutParams petLp = new LinearLayout.LayoutParams(-1, dp(210));
        petLp.topMargin = dp(8);
        root.addView(pet, petLp);
        pet.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pet.celebrate();
            }
        });

        final TextView stats = text("", 14, colorTitle, true);
        stats.setGravity(Gravity.CENTER);
        stats.setPadding(0, dp(10), 0, dp(6));
        root.addView(stats);

        final ProgressBar growth = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        growth.setProgressTintList(ColorStateList.valueOf(colorPrimaryDark));
        root.addView(growth, new LinearLayout.LayoutParams(-1, dp(12)));

        final TextView next = text("", 12, colorBody, false);
        next.setPadding(0, dp(4), 0, dp(6));
        root.addView(next);

        final Button feed = rewardButton("");
        root.addView(feed);

        final Button review = button("", true);
        root.addView(review);

        final Button rename = button("Cambiar nombre", false);
        root.addView(rename);

        final TextView habitCard = text("", 12, colorBody, false);
        habitCard.setBackground(rounded(colorSurface, colorBorder, 16));
        habitCard.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, -2);
        hp.topMargin = dp(12);
        habitCard.setLayoutParams(hp);
        root.addView(habitCard);

        final Runnable update = new Runnable() {
            @Override
            public void run() {
                FinancialPetCore.State a = sync();
                if (!a.adopted()) {
                    if (hostDialog != null) hostDialog.dismiss();
                    return;
                }
                int stage = a.stage();
                name.setText(a.name + " · " + FinancialPetCore.ANIMALS[a.species]);
                pet.setPet(a.species, stage);
                int activeStreak = FinancialPetCore.computeActiveStreak(a, DatabaseHelper.getTodayDatePrefix(), yesterday());
                stats.setText(FinancialPetCore.AGE[stage] + " · " + a.food + " raciones · " + a.xp + " XP\nRacha: " + activeStreak + " días");
                growth.setMax(stage == 3 ? 1 : FinancialPetCore.STAGES[stage + 1] - FinancialPetCore.STAGES[stage]);
                growth.setProgress(stage == 3 ? 1 : a.xp - FinancialPetCore.STAGES[stage]);
                next.setText(stage == 3
                        ? "Etapa máxima alcanzada. Puedes seguir cuidándola."
                        : "Siguiente etapa: " + FinancialPetCore.AGE[stage + 1] + " · faltan " + (FinancialPetCore.STAGES[stage + 1] - a.xp) + " XP");

                feed.setText("Alimentar · 1 ración (+10 XP)");
                feed.setEnabled(a.food > 0);
                feed.setAlpha(a.food > 0 ? 1f : 0.48f);

                boolean available = DatabaseHelper.getTodayDatePrefix().compareTo(a.lastDay) > 0;
                review.setText(available ? "Revisar finanzas de hoy (+1 ración)" : "✓ Revisión de hoy completada");
                review.setEnabled(available);
                review.setAlpha(available ? 1f : 0.55f);

                String dailyCheck = available ? "Pendiente hoy" : "✓ Obtenida hoy";
                String monthStatus = a.budgetEligible
                        ? ("Elegible (" + a.reviews + "/7 revisiones en " + a.month + ")")
                        : "Sin límite fijo sin cambios este mes";
                habitCard.setText("HÁBITOS Y RECOMPENSAS (IDEMPOTENTES — FASE 8)\n"
                        + "• Revisión diaria (+1 ración): " + dailyCheck + "\n"
                        + "• Racha de 7 días (+3 raciones): " + activeStreak + " días seguidos\n"
                        + "• Conciliación en bandeja (+1 ración/día) y metas de ahorro (+1 aporte mensual / +3 al completar)\n"
                        + "• Cierre mensual en presupuesto (+5 raciones): " + monthStatus + "\n\n"
                        + "Cada ración aporta +10 XP (Etapas: 0 / 60 / 180 / 360 XP). "
                        + "Nunca recompensa gastar dinero ni penaliza pausas o gastos esenciales; tu mascota nunca muere.");
                render(a);
                if (onStateChangedCallback != null) onStateChangedCallback.run();
            }
        };

        feed.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FinancialPetCore.State a = sync();
                FinancialPetCore.FeedResult res = FinancialPetCore.feed(a);
                if (!res.fed) return;
                save(res.state);
                update.run();
                if (res.evolved) {
                    pet.celebrateLevelUp();
                    toast("🎉 ¡" + res.state.name + " subió a " + FinancialPetCore.AGE[res.newStage] + "!");
                } else {
                    pet.celebrateFeed();
                    toast("+10 XP para " + res.state.name);
                }
            }
        });

        review.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String message = "Ingresos de hoy: " + db.formatBaseMoneyMinorWithCode(db.getTodayTotalMinorByType(Transaction.TYPE_INCOME))
                        + "\nGastos de hoy: " + db.formatBaseMoneyMinorWithCode(db.getTodayTotalMinorByType(Transaction.TYPE_EXPENSE))
                        + "\n\nConfirma solo si ya anotaste y revisaste todos los movimientos de hoy. Puedes registrar gastos necesarios sin perder progreso.";
                new AlertDialog.Builder(activity)
                        .setTitle("Revisión diaria")
                        .setMessage(message)
                        .setNegativeButton("Aún no", null)
                        .setPositiveButton("Confirmar", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                confirmDailyReview();
                                update.run();
                            }
                        })
                        .show();
            }
        });

        rename.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final EditText input = new EditText(activity);
                input.setSingleLine(true);
                input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(24)});
                input.setText(load().name);
                new AlertDialog.Builder(activity)
                        .setTitle("Nombre de tu mascota")
                        .setView(input)
                        .setNegativeButton("Cancelar", null)
                        .setPositiveButton("Guardar", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                FinancialPetCore.State a = load();
                                String n = input.getText().toString().trim();
                                if (a.adopted() && !n.isEmpty()) {
                                    a.name = n;
                                    save(a);
                                    update.run();
                                }
                            }
                        })
                        .show();
            }
        });

        update.run();
    }

    private void showAdoption() {
        ScrollView scroll = new ScrollView(activity);
        LinearLayout root = column(activity);
        root.setPadding(dp(16), dp(8), dp(16), dp(12));
        scroll.addView(root);
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("Adopta tu mascota")
                .setView(scroll)
                .setNegativeButton("Cancelar", null)
                .create();
        buildAdoptionUi(root, dialog);
        dialog.show();
    }

    private void buildAdoptionUi(LinearLayout root, final AlertDialog hostDialog) {
        root.addView(text("Elige un compañero. Los tres tienen exactamente las mismas recompensas y etapas de crecimiento.", 13, colorBody, false));
        String[] descriptions = {
                "Constancia · Pelaje miel, orejas caídas y collar violeta.",
                "Planificación · Pelaje lavanda, cola curva y lazo coral.",
                "Ahorro · Pelaje crema, orejas largas y pañuelo menta."
        };
        for (int i = 0; i < 3; i++) {
            final int choice = i;
            LinearLayout row = new LinearLayout(activity);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(rounded(colorSurface, colorBorder, 18));
            row.setPadding(dp(10), dp(10), dp(10), dp(10));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            rlp.topMargin = dp(10);
            row.setLayoutParams(rlp);

            PetView art = new PetView(activity, i, 0);
            row.addView(art, new LinearLayout.LayoutParams(dp(92), dp(100)));

            LinearLayout desc = column(activity);
            desc.setPadding(dp(10), 0, 0, 0);
            desc.addView(text(FinancialPetCore.ANIMALS[i] + " · " + FinancialPetCore.NAMES[i], 16, colorTitle, true));
            desc.addView(text(descriptions[i], 12, colorBody, false));
            Button adopt = button("Adoptar a " + FinancialPetCore.NAMES[i], true);
            desc.addView(adopt);
            row.addView(desc, new LinearLayout.LayoutParams(0, -2, 1));
            root.addView(row);

            adopt.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    new AlertDialog.Builder(activity)
                            .setTitle("¿Adoptar a " + FinancialPetCore.NAMES[choice] + "?")
                            .setMessage("La elección de especie es permanente en esta versión. Podrás cambiar su nombre cuando quieras.")
                            .setNegativeButton("Volver", null)
                            .setPositiveButton("Adoptar", new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface d, int w) {
                                    if (load().adopted()) return;
                                    FinancialPetCore.State a = FinancialPetCore.adopt(
                                            choice,
                                            DatabaseHelper.getCurrentMonthYear(),
                                            currentLimit(),
                                            db.getDefaultCurrency().code);
                                    save(a);
                                    render(a);
                                    renderEmbeddedTab(a);
                                    if (onStateChangedCallback != null) onStateChangedCallback.run();
                                    if (hostDialog != null) {
                                        hostDialog.dismiss();
                                        showHome();
                                    }
                                }
                            })
                            .show();
                }
            });
        }
    }

    private int dp(float n) {
        return Math.round(n * activity.getResources().getDisplayMetrics().density);
    }

    private static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView t = new TextView(activity);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    private GradientDrawable rounded(int color, int border, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        d.setStroke(dp(1), border);
        return d;
    }

    @SuppressWarnings("deprecation")
    private static int resolveColor(Context c, int resId) {
        return c.getResources().getColor(resId);
    }

    private Button button(String label, boolean primary) {
        Button b = new Button(activity);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(13);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setTextColor(primary ? Color.WHITE : colorPrimaryDark);
        b.setBackgroundResource(primary ? R.drawable.bg_button_primary : R.drawable.bg_button_secondary);
        b.setMinHeight(dp(48));
        b.setMinimumHeight(dp(48));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        b.setLayoutParams(lp);
        return b;
    }

    private Button rewardButton(String label) {
        Button b = new Button(activity);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(13);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setTextColor(colorRewardText);
        b.setBackgroundResource(R.drawable.bg_button_reward);
        b.setMinHeight(dp(48));
        b.setMinimumHeight(dp(48));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        b.setLayoutParams(lp);
        return b;
    }

    private void toast(String message) {
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show();
    }

    /**
     * Ilustración vectorial original (adaptada a la paleta DESIGN_v2.md sección 7.1):
     * - Milo (Perro): #E9BA80 cuerpo, #A66A40 orejas, #F7DFC0 hocico, collar violeta #7357E8 y medalla dorada #FFC857.
     * - Luna (Gato): #AFA3DA cuerpo, #8D83B8 cola, #E9E2FA pecho, #F2ADC9 orejas, lazo coral #F57078.
     * - Nube (Conejo): #FBF5E9 cuerpo, #E6DCD0 sombras/contorno, #F1B1BA orejas, pañuelo menta #35C98B.
     * Respeta movimiento reducido y detiene animación cuando no es visible.
     */
    private static final class PetView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private static final float[] SIZES = {.73f, .85f, .96f, 1f};
        private static final int[] SIDES = {-1, 1};
        private static final int ANIM_IDLE = 0;
        private static final int ANIM_FEED = 1;
        private static final int ANIM_LEVEL_UP = 2;
        private int species, stage;
        private int animMode = ANIM_IDLE;
        private long celebration;

        PetView(Context c, int species, int stage) {
            super(c);
            this.species = species;
            this.stage = stage;
        }

        void setPet(int species, int stage) {
            this.species = species;
            this.stage = stage;
            invalidate();
        }

        void celebrate() {
            celebrateFeed();
        }

        void celebrateFeed() {
            animMode = ANIM_FEED;
            celebration = SystemClock.uptimeMillis();
            invalidate();
        }

        void celebrateLevelUp() {
            animMode = ANIM_LEVEL_UP;
            celebration = SystemClock.uptimeMillis();
            invalidate();
        }

        private boolean isReducedMotion() {
            try {
                return Settings.Global.getFloat(getContext().getContentResolver(),
                        Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f;
            } catch (Exception e) {
                return false;
            }
        }

        private void oval(Canvas c, int color, float x, float y, float rx, float ry) {
            p.setColor(color);
            p.setStyle(Paint.Style.FILL);
            c.drawOval(x - rx, y - ry, x + rx, y + ry, p);
        }

        private void line(Canvas c, int color, float width, float... xy) {
            p.setColor(color);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(width);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            path.reset();
            path.moveTo(xy[0], xy[1]);
            for (int i = 2; i < xy.length; i += 2) path.lineTo(xy[i], xy[i + 1]);
            c.drawPath(path, p);
            p.setStyle(Paint.Style.FILL);
        }

        private void poly(Canvas c, int color, float... xy) {
            p.setColor(color);
            p.setStyle(Paint.Style.FILL);
            path.reset();
            path.moveTo(xy[0], xy[1]);
            for (int i = 2; i < xy.length; i += 2) path.lineTo(xy[i], xy[i + 1]);
            path.close();
            c.drawPath(path, p);
        }

        private void ear(Canvas c, float x, float y, float angle, float rx, float ry, int base, int inner) {
            c.save();
            c.rotate(angle, x, y);
            oval(c, base, x, y, rx, ry);
            oval(c, inner, x, y, rx * .52f, ry * .72f);
            c.restore();
        }

        private void heart(Canvas c, float x, float y, float scale, int color) {
            c.save();
            c.translate(x, y);
            c.scale(scale, scale);
            oval(c, color, -5, -3, 6, 6);
            oval(c, color, 5, -3, 6, 6);
            poly(c, color, -11, 0, 11, 0, 0, 13);
            c.restore();
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            if (getWidth() == 0 || getHeight() == 0) return;

            boolean reducedMotion = isReducedMotion();
            long now = SystemClock.uptimeMillis();
            float t = reducedMotion ? 0f : (now % 6000) / 1000f;
            float elapsed = (celebration == 0 || reducedMotion) ? 99f : (now - celebration) / 1000f;
            boolean isLevelUp = (animMode == ANIM_LEVEL_UP && elapsed < 1.8f);
            boolean isFeeding = (animMode == ANIM_FEED && elapsed < 1.3f);
            float wave = reducedMotion ? 0f : (float) Math.sin(t * 3.1);
            float jump = 0f;
            if (isLevelUp) {
                jump = 18f * Math.abs((float) Math.sin(Math.PI * elapsed * 2.2));
            } else if (isFeeding && elapsed < 0.75f) {
                jump = 14f * (float) Math.sin(Math.PI * elapsed / 0.75f);
            }
            float scale = Math.min(getWidth(), getHeight()) / 220f;

            c.save();
            c.translate(getWidth() / 2f, getHeight() / 2f);
            c.scale(scale, scale);
            c.translate(-110, -110);

            // Radiant golden aura behind pet during level-up animation
            if (isLevelUp) {
                float pulseR = 64f + 18f * (float) Math.sin(elapsed * Math.PI * 1.5);
                oval(c, 0x36f4b740, 110, 125, pulseR, pulseR);
                oval(c, 0x267357e8, 110, 125, pulseR * 0.78f, pulseR * 0.78f);
            }

            // Soft ground shadow
            oval(c, 0x1853556b, 110, 190, 56, 9);
            float size = SIZES[stage];
            c.translate(110, 187 - jump);
            c.scale(size, size * (1 + wave * .012f));
            c.translate(-110, -187);

            // Exact DESIGN_v2.md Section 7.1 palette
            int base = species == 0 ? 0xffe9ba80 : species == 1 ? 0xffafa3da : 0xfffbf5e9;
            int dark = species == 0 ? 0xffa66a40 : species == 1 ? 0xff8d83b8 : 0xffe6dcd0;
            int light = species == 0 ? 0xfff7dfc0 : species == 1 ? 0xffe9e2fa : 0xffffffff;
            int ink = 0xff302a38;
            int pink = species == 1 ? 0xfff2adc9 : 0xfff1b1ba;
            int scarf = species == 0 ? 0xff7357e8 : species == 1 ? 0xfff57078 : 0xff35c98b;

            // Tail behind body
            c.save();
            c.rotate(wave * 8, 150, 158);
            if (species == 0) {
                ear(c, 168, 145, 35, 10, 24, dark, base);
            } else if (species == 1) {
                p.setColor(dark);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(15);
                p.setStrokeCap(Paint.Cap.ROUND);
                path.reset();
                path.moveTo(150, 165);
                path.cubicTo(195, 170, 191, 115, 167, 113);
                c.drawPath(path, p);
                p.setStyle(Paint.Style.FILL);
            } else {
                oval(c, dark, 161, 164, 17, 16);
                oval(c, Color.WHITE, 161, 163, 15, 14);
            }
            c.restore();

            // Body & paws
            oval(c, dark, 110, 151, 49, 38);
            oval(c, base, 110, 147, 46, 38);
            oval(c, light, 110, 152, 28, 30);
            oval(c, dark, 79, 177, 23, 12);
            oval(c, dark, 141, 177, 23, 12);
            oval(c, base, 79, 174, 22, 11);
            oval(c, base, 141, 174, 22, 11);

            // Ears & head
            float headY = stage >= 2 ? 96 : 101;
            float headRx = stage >= 2 ? 47 : 53;
            if (species == 0) {
                ear(c, 63, headY + 1, 22, 19, 34, dark, 0xffc78660);
                ear(c, 157, headY + 1, -22, 19, 34, dark, 0xffc78660);
            } else if (species == 1) {
                poly(c, dark, 60, headY - 5, 65, headY - 54, 98, headY - 29);
                poly(c, dark, 160, headY - 5, 155, headY - 54, 122, headY - 29);
                poly(c, pink, 69, headY - 19, 70, headY - 42, 88, headY - 29);
                poly(c, pink, 151, headY - 19, 150, headY - 42, 132, headY - 29);
            } else {
                ear(c, 85, headY - 49, -12 + wave * 2, 15, 42, dark, pink);
                ear(c, 134, headY - 49, 12 - wave * 2, 15, 42, dark, pink);
                ear(c, 85, headY - 49, -12 + wave * 2, 13, 39, base, pink);
                ear(c, 134, headY - 49, 12 - wave * 2, 13, 39, base, pink);
            }
            oval(c, dark, 110, headY + 2, headRx + 1.5f, 42.5f);
            oval(c, base, 110, headY, headRx, 41);

            if (species == 0) oval(c, light, 110, headY - 23, 13, 15);
            if (species == 1) {
                line(c, dark, 3, 100, headY - 33, 105, headY - 24);
                line(c, dark, 3, 110, headY - 36, 110, headY - 25);
                line(c, dark, 3, 120, headY - 33, 115, headY - 24);
            }
            oval(c, light, 110, headY + 17, 27, 17);

            boolean blink = !reducedMotion && (now % 3900 > 3700);
            for (int side : SIDES) {
                float x = 110 + side * 21;
                if (blink) {
                    line(c, ink, 3, x - 5, headY - 3, x + 5, headY - 3);
                } else {
                    oval(c, ink, x, headY - 3, 5.7f, 7);
                    oval(c, Color.WHITE, x - 1.4f, headY - 5, 1.8f, 2.2f);
                }
                oval(c, pink, 110 + side * 33, headY + 12, 8, 4);
            }

            if (species == 0) oval(c, ink, 110, headY + 10, 8, 5);
            else poly(c, ink, 104, headY + 8, 116, headY + 8, 110, headY + 14);
            line(c, ink, 2, 110, headY + 13, 110, headY + 20, 105, headY + 23, 101, headY + 21);
            line(c, ink, 2, 110, headY + 20, 115, headY + 23, 119, headY + 21);

            if (species == 1) {
                for (int side : SIDES) {
                    line(c, dark, 1.7f, 110 + side * 29, headY + 14, 110 + side * 44, headY + 10);
                    line(c, dark, 1.7f, 110 + side * 29, headY + 19, 110 + side * 45, headY + 21);
                }
            }
            if (species == 2) {
                oval(c, Color.WHITE, 110, headY + 25, 5, 4);
                line(c, dark, 1, 110, headY + 23, 110, headY + 28);
            }

            // Stage accessories: 1+ collar/scarf, 2+ gold medal, 3 gold star badge
            if (stage >= 1) {
                oval(c, scarf, 110, headY + 40, 31, 7);
                poly(c, scarf, 93, headY + 39, 127, headY + 39, 117, headY + 63);
            }
            if (stage >= 2) {
                oval(c, REWARD_BG, 117, headY + 52, 6.5f, 6.5f);
                oval(c, 0xffffe7a8, 116, headY + 51, 3, 3);
            }
            if (stage == 3) {
                float[] pts = new float[20];
                for (int i = 0; i < 10; i++) {
                    double a = -Math.PI / 2 + i * Math.PI / 5;
                    float r = i % 2 == 0 ? 12 : 5.5f;
                    pts[i * 2] = 151 + (float) Math.cos(a) * r;
                    pts[i * 2 + 1] = 143 + (float) Math.sin(a) * r;
                }
                poly(c, REWARD_BG, pts);
            }

            if (isLevelUp) {
                // Celebration starburst sparkles around pet on stage evolution
                for (int i = 0; i < 6; i++) {
                    double ang = (Math.PI * 2 * i / 6.0) + elapsed * 1.8;
                    float dist = 56f + elapsed * 24f;
                    float sx = 110f + (float) Math.cos(ang) * dist;
                    float sy = 110f + (float) Math.sin(ang) * dist - elapsed * 10f;
                    oval(c, (i % 2 == 0) ? REWARD_BG : 0xff51d9a2, sx, sy, 5.5f, 5.5f);
                }
                heart(c, 64, 54 - elapsed * 22, 0.9f, 0xffc53d52);
                heart(c, 156, 46 - elapsed * 22, 1.05f, 0xfff4b740);
            } else if (isFeeding) {
                heart(c, 66, 58 - elapsed * 26, .75f, 0xffc53d52);
                heart(c, 155, 48 - elapsed * 23, 1f, 0xff51d9a2);
            }
            c.restore();

            if (!reducedMotion && isShown() && getWindowVisibility() == View.VISIBLE) {
                postInvalidateDelayed(50);
            }
        }
    }
}
