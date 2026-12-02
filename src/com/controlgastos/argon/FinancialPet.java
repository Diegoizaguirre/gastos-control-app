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

import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;

/**
 * Mascota financiera (Argon Pets — compatible con mascota_financiera.patch y DESIGN_v2.md).
 * Motor único de mascotas: Android API 21+, Java 8, Canvas vectorial offline, persistencia en
 * settings.financial_pet_v1 sin tablas nuevas ni permisos adicionales.
 */
public final class FinancialPet {
    public static final String STATE_KEY = FinancialPetCore.STATE_KEY;

    // Tokens DESIGN_v2.md
    private static final int PRIMARY = 0xff7357e8;
    private static final int PRIMARY_DARK = 0xff5540b8;
    private static final int PRIMARY_SOFT = 0xffede9ff;
    private static final int PRIMARY_BORDER = 0xffd9d2fa;
    private static final int TITLE = 0xff24253d;
    private static final int BODY = 0xff53556b;
    private static final int REWARD_BG = 0xffffc857;
    private static final int REWARD_TEXT = 0xff61420b;
    private static final int REWARD_BORDER = 0xffd39a25;
    private static final int INCOME_DARK = 0xff18764d;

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

        card = column(activity);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(rounded(PRIMARY_SOFT, PRIMARY_BORDER, 20));
        card.setElevation(dp(2));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
        cp.topMargin = dp(14);
        dashboard.addView(card, Math.min(2, dashboard.getChildCount()), cp);

        TextView label = text("TU COMPAÑERO FINANCIERO", 11, PRIMARY_DARK, true);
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
        headline = text("", 16, TITLE, true);
        summary = text("", 12, BODY, false);
        cardProgress = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        cardProgress.setProgressTintList(ColorStateList.valueOf(PRIMARY));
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

    public String getHeaderBadgeText() {
        return FinancialPetCore.formatHeaderBadge(load(), DatabaseHelper.getTodayDatePrefix(), yesterday());
    }

    private FinancialPetCore.State load() {
        FinancialPetCore.State s = new FinancialPetCore.State();
        try {
            JSONObject j = new JSONObject(db.getSetting(STATE_KEY, "{}"));
            s.species = j.optInt("species", -1);
            if (!s.adopted()) return new FinancialPetCore.State();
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
        } catch (JSONException e) {
            return new FinancialPetCore.State();
        }
        return s;
    }

    private void save(FinancialPetCore.State s) {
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
            db.setSetting(STATE_KEY, j.toString());
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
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

        FinancialPetCore.SyncResult res = FinancialPetCore.syncMonth(s, month, currency, limit, closedSpent);
        if (res.changed) {
            save(res.state);
        }
        if (res.awardedMonthlyBonus) {
            toast("¡Presupuesto del mes cumplido! +5 raciones");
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

    /** Confirmación explícita de que todos los movimientos del día están revisados. */
    public void confirmDailyReview() {
        FinancialPetCore.State s = sync();
        FinancialPetCore.ReviewResult res = FinancialPetCore.confirmDailyReview(
                s, DatabaseHelper.getTodayDatePrefix(), yesterday(), DatabaseHelper.getCurrentMonthYear());
        if (!res.granted) return;
        save(res.state);
        render(res.state);
        renderEmbeddedTab(res.state);
        if (onStateChangedCallback != null) onStateChangedCallback.run();
        toast("Revisión completada: +" + res.rewardRations + " raciones");
    }

    private void feedOnce(PetView viewToCelebrate) {
        FinancialPetCore.State a = sync();
        FinancialPetCore.FeedResult res = FinancialPetCore.feed(a);
        if (!res.fed) return;
        save(res.state);
        render(res.state);
        renderEmbeddedTab(res.state);
        if (viewToCelebrate != null) viewToCelebrate.celebrate();
        if (onStateChangedCallback != null) onStateChangedCallback.run();
        if (res.evolved) {
            toast("¡" + res.state.name + " creció! " + FinancialPetCore.AGE[res.newStage]);
        } else {
            toast("+10 XP para " + res.state.name);
        }
    }

    /** Renderiza la pantalla dedicada de Mascota (destino Mascota en barra inferior de DESIGN_v2.md). */
    public void renderEmbeddedTab(FinancialPetCore.State s) {
        if (embeddedTabContainer == null) return;
        embeddedTabContainer.removeAllViews();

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
        final TextView name = text("", 22, TITLE, true);
        name.setGravity(Gravity.CENTER);
        root.addView(name);

        final PetView pet = new PetView(activity, initial.species, initial.stage());
        pet.setBackground(rounded(PRIMARY_SOFT, PRIMARY_BORDER, 20));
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

        final TextView stats = text("", 14, TITLE, true);
        stats.setGravity(Gravity.CENTER);
        stats.setPadding(0, dp(10), 0, dp(6));
        root.addView(stats);

        final ProgressBar growth = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        growth.setProgressTintList(ColorStateList.valueOf(PRIMARY));
        root.addView(growth, new LinearLayout.LayoutParams(-1, dp(12)));

        final TextView next = text("", 12, BODY, false);
        next.setPadding(0, dp(4), 0, dp(6));
        root.addView(next);

        final Button feed = rewardButton("");
        root.addView(feed);

        final Button review = button("", true);
        root.addView(review);

        final Button rename = button("Cambiar nombre", false);
        root.addView(rename);

        final TextView habitCard = text("", 12, BODY, false);
        habitCard.setBackground(rounded(Color.WHITE, 0xffe6e2ef, 16));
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
                habitCard.setText("HÁBITOS Y RECOMPENSAS\n"
                        + "• Revisión diaria (+1 ración): " + dailyCheck + "\n"
                        + "• Racha de 7 días (+3 raciones): " + activeStreak + " días seguidos\n"
                        + "• Cierre mensual en presupuesto (+5 raciones): " + monthStatus + "\n\n"
                        + "Cada ración aporta +10 XP (Etapas: 0 / 60 / 180 / 360 XP). "
                        + "Tu mascota nunca pierde XP ni usa dinero real.");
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
                pet.celebrate();
                if (res.evolved) {
                    toast("¡" + res.state.name + " creció! " + FinancialPetCore.AGE[res.newStage]);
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
        root.addView(text("Elige un compañero. Los tres tienen exactamente las mismas recompensas y etapas de crecimiento.", 13, BODY, false));
        String[] descriptions = {
                "Constancia · Pelaje miel, orejas caídas y collar violeta.",
                "Planificación · Pelaje lavanda, cola curva y lazo coral.",
                "Ahorro · Pelaje crema, orejas largas y pañuelo menta."
        };
        for (int i = 0; i < 3; i++) {
            final int choice = i;
            LinearLayout row = new LinearLayout(activity);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(rounded(Color.WHITE, 0xffe6e2ef, 18));
            row.setPadding(dp(10), dp(10), dp(10), dp(10));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            rlp.topMargin = dp(10);
            row.setLayoutParams(rlp);

            PetView art = new PetView(activity, i, 0);
            row.addView(art, new LinearLayout.LayoutParams(dp(92), dp(100)));

            LinearLayout desc = column(activity);
            desc.setPadding(dp(10), 0, 0, 0);
            desc.addView(text(FinancialPetCore.ANIMALS[i] + " · " + FinancialPetCore.NAMES[i], 16, TITLE, true));
            desc.addView(text(descriptions[i], 12, BODY, false));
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

    private Button button(String label, boolean primary) {
        Button b = new Button(activity);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(13);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setTextColor(primary ? Color.WHITE : PRIMARY_DARK);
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
        b.setTextColor(REWARD_TEXT);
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
        private int species, stage;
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
            float wave = reducedMotion ? 0f : (float) Math.sin(t * 3.1);
            float jump = elapsed < .65f ? 13f * (float) Math.sin(Math.PI * elapsed / .65f) : 0;
            float scale = Math.min(getWidth(), getHeight()) / 220f;

            c.save();
            c.translate(getWidth() / 2f, getHeight() / 2f);
            c.scale(scale, scale);
            c.translate(-110, -110);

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

            if (elapsed < 1.3f) {
                heart(c, 66, 58 - elapsed * 26, .75f, 0xfff57078);
                heart(c, 155, 48 - elapsed * 23, 1f, 0xfff2adc9);
            }
            c.restore();

            if (!reducedMotion && isShown() && getWindowVisibility() == View.VISIBLE) {
                postInvalidateDelayed(50);
            }
        }
    }
}
