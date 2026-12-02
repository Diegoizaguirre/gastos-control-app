package com.controlgastos.argon;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * Gráfico nativo ligero (sin dependencias externas) para Análisis (Fase 3 — v1.6.0).
 * Soporta dos modos:
 * - MODE_INCOME_EXPENSE: barras agrupadas mensuales de Ingresos vs Gastos.
 * - MODE_BALANCE_LINE: línea de evolución de saldo acumulado.
 */
public class AnalyticsChartView extends View {

    public static final int MODE_INCOME_EXPENSE = 0;
    public static final int MODE_BALANCE_LINE = 1;

    private int mode = MODE_INCOME_EXPENSE;
    private boolean darkMode = false;
    private List<BudgetAnalyticsUtils.MonthlyTrendPoint> points = new ArrayList<>();

    private final Paint incomePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint expensePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF barRect = new RectF();
    private final Path linePath = new Path();

    public AnalyticsChartView(Context context) {
        super(context);
        init();
    }

    public AnalyticsChartView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public AnalyticsChartView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        incomePaint.setColor(Color.parseColor("#35C98B"));
        incomePaint.setStyle(Paint.Style.FILL);

        expensePaint.setColor(Color.parseColor("#F57078"));
        expensePaint.setStyle(Paint.Style.FILL);

        linePaint.setColor(Color.parseColor("#7357E8"));
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(dp(2.5f));

        dotPaint.setColor(Color.parseColor("#56B9EF"));
        dotPaint.setStyle(Paint.Style.FILL);

        gridPaint.setStyle(Paint.Style.STROKE);
        gridPaint.setStrokeWidth(dp(1f));

        textPaint.setTextSize(sp(10f));
        textPaint.setTextAlign(Paint.Align.CENTER);
        applyThemeColors();
    }

    public void setDarkMode(boolean dark) {
        this.darkMode = dark;
        applyThemeColors();
        invalidate();
    }

    private void applyThemeColors() {
        gridPaint.setColor(darkMode ? Color.parseColor("#2D3548") : Color.parseColor("#E6E2EF"));
        textPaint.setColor(darkMode ? Color.parseColor("#A0AEC0") : Color.parseColor("#53556B"));
        linePaint.setColor(darkMode ? Color.parseColor("#A78BFA") : Color.parseColor("#7357E8"));
    }

    public void setData(List<BudgetAnalyticsUtils.MonthlyTrendPoint> data, int chartMode) {
        this.points = (data == null) ? new ArrayList<BudgetAnalyticsUtils.MonthlyTrendPoint>() : new ArrayList<>(data);
        this.mode = chartMode;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float padLeft = dp(12);
        float padRight = dp(12);
        float padTop = dp(14);
        float padBottom = dp(26);
        float chartW = w - padLeft - padRight;
        float chartH = h - padTop - padBottom;
        if (chartW <= 0 || chartH <= 0) return;

        // Horizontal grid lines
        for (int i = 0; i <= 3; i++) {
            float y = padTop + (chartH * i / 3f);
            canvas.drawLine(padLeft, y, w - padRight, y, gridPaint);
        }

        if (points == null || points.isEmpty()) {
            canvas.drawText("Sin datos en el período seleccionado", w / 2f, padTop + chartH / 2f, textPaint);
            return;
        }

        if (mode == MODE_BALANCE_LINE) {
            drawBalanceLine(canvas, padLeft, padTop, chartW, chartH, h - dp(8));
        } else {
            drawIncomeExpenseBars(canvas, padLeft, padTop, chartW, chartH, h - dp(8));
        }
    }

    private void drawIncomeExpenseBars(Canvas canvas, float padLeft, float padTop, float chartW, float chartH, float labelY) {
        long maxVal = 1L;
        for (BudgetAnalyticsUtils.MonthlyTrendPoint p : points) {
            if (p.incomeMinor > maxVal) maxVal = p.incomeMinor;
            if (p.expenseMinor > maxVal) maxVal = p.expenseMinor;
        }

        int n = points.size();
        float groupW = chartW / n;
        float barW = Math.min(dp(16), groupW * 0.34f);
        float gap = dp(3);
        float baseLineY = padTop + chartH;
        float radius = dp(3);

        for (int i = 0; i < n; i++) {
            BudgetAnalyticsUtils.MonthlyTrendPoint p = points.get(i);
            float centerX = padLeft + groupW * i + groupW / 2f;

            float incH = (float) ((double) Math.max(0L, p.incomeMinor) / (double) maxVal * chartH);
            float expH = (float) ((double) Math.max(0L, p.expenseMinor) / (double) maxVal * chartH);

            if (incH > 0) {
                barRect.set(centerX - barW - gap / 2f, baseLineY - Math.max(dp(2), incH), centerX - gap / 2f, baseLineY);
                canvas.drawRoundRect(barRect, radius, radius, incomePaint);
            }
            if (expH > 0) {
                barRect.set(centerX + gap / 2f, baseLineY - Math.max(dp(2), expH), centerX + barW + gap / 2f, baseLineY);
                canvas.drawRoundRect(barRect, radius, radius, expensePaint);
            }

            // Show month label (MM) — skip every other label if 12 months on narrow screen
            if (n <= 6 || i % 2 == 0 || i == n - 1) {
                String lbl = shortMonthLabel(p.monthYear);
                canvas.drawText(lbl, centerX, labelY, textPaint);
            }
        }
    }

    private void drawBalanceLine(Canvas canvas, float padLeft, float padTop, float chartW, float chartH, float labelY) {
        long minVal = Long.MAX_VALUE;
        long maxVal = Long.MIN_VALUE;
        for (BudgetAnalyticsUtils.MonthlyTrendPoint p : points) {
            if (p.cumulativeFlowMinor < minVal) minVal = p.cumulativeFlowMinor;
            if (p.cumulativeFlowMinor > maxVal) maxVal = p.cumulativeFlowMinor;
        }
        if (minVal == maxVal) {
            minVal -= 100;
            maxVal += 100;
        }
        long span = Math.max(1L, maxVal - minVal);

        int n = points.size();
        float stepX = (n == 1) ? 0f : (chartW / (n - 1));
        linePath.reset();

        for (int i = 0; i < n; i++) {
            BudgetAnalyticsUtils.MonthlyTrendPoint p = points.get(i);
            float x = (n == 1) ? (padLeft + chartW / 2f) : (padLeft + stepX * i);
            float ratio = (float) ((double) (p.cumulativeFlowMinor - minVal) / (double) span);
            float y = padTop + chartH - (ratio * chartH);
            if (i == 0) {
                linePath.moveTo(x, y);
            } else {
                linePath.lineTo(x, y);
            }
        }
        canvas.drawPath(linePath, linePaint);

        for (int i = 0; i < n; i++) {
            BudgetAnalyticsUtils.MonthlyTrendPoint p = points.get(i);
            float x = (n == 1) ? (padLeft + chartW / 2f) : (padLeft + stepX * i);
            float ratio = (float) ((double) (p.cumulativeFlowMinor - minVal) / (double) span);
            float y = padTop + chartH - (ratio * chartH);
            canvas.drawCircle(x, y, dp(3.5f), dotPaint);
            if (n <= 6 || i % 2 == 0 || i == n - 1) {
                canvas.drawText(shortMonthLabel(p.monthYear), x, labelY, textPaint);
            }
        }
    }

    private String shortMonthLabel(String monthYear) {
        if (monthYear == null || monthYear.length() < 7) return "";
        String mm = monthYear.substring(5, 7);
        String[] names = {"", "Ene", "Feb", "Mar", "Abr", "May", "Jun", "Jul", "Ago", "Sep", "Oct", "Nov", "Dic"};
        try {
            int m = Integer.parseInt(mm);
            if (m >= 1 && m <= 12) return names[m];
        } catch (Exception ignored) {}
        return mm;
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    private float sp(float v) {
        return v * getResources().getDisplayMetrics().scaledDensity;
    }
}
