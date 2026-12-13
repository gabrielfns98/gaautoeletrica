package br.com.gaautoeletrica.c4launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Relógio redondo do painel esportivo: arco de 270°, faixa vermelha, ponteiro animado e marca de pico. */
final class GaugeView extends View {
    private final String label, unit;
    private final double min, max, redFrom, major;
    private final int decimals;
    /** Divide os números da escala (ex.: rotação em x1000). */
    private final double scaleDiv;
    /** Faixa vermelha embaixo (motor frio, bateria fraca) em vez de em cima. */
    private double redBelow = Double.NaN;
    private final int accent;
    private double target = Double.NaN, shown = Double.NaN, peak = Double.NaN;
    private boolean showPeak;

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint red = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint needle = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();

    private static final float START = 135, SWEEP = 270;

    GaugeView(Context c, String label, String unit, double min, double max, double redFrom, double major,
              double scaleDiv, int decimals, int accent) {
        super(c);
        this.label = label;
        this.unit = unit;
        this.min = min;
        this.max = max;
        this.redFrom = redFrom;
        this.major = major;
        this.scaleDiv = scaleDiv;
        this.decimals = decimals;
        this.accent = accent;
        track.setStyle(Paint.Style.STROKE);
        track.setColor(Ui.LINE);
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeCap(Paint.Cap.BUTT);
        red.setStyle(Paint.Style.STROKE);
        red.setColor(0xFFE5484D);
        tick.setStrokeCap(Paint.Cap.ROUND);
        txt.setTextAlign(Paint.Align.CENTER);
        needle.setStrokeCap(Paint.Cap.ROUND);
        needle.setColor(0xFFFF5A3C);
    }

    GaugeView redBelow(double v) {
        redBelow = v;
        return this;
    }

    GaugeView withPeak() {
        showPeak = true;
        return this;
    }

    void setValue(double v) {
        target = v;
        if (!Double.isNaN(v) && (Double.isNaN(peak) || v > peak)) peak = v;
        invalidate();
    }

    void resetPeak() {
        peak = target;
        invalidate();
    }

    double peak() { return peak; }

    private float angle(double v) {
        double f = (Math.max(min, Math.min(max, v)) - min) / (max - min);
        return (float) (START + f * SWEEP);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float size = Math.min(w, h * 1.08f);
        float cx = w / 2, cy = h / 2 + size * 0.04f;
        float r = size / 2 * 0.9f;
        float stroke = Math.max(4, size * 0.035f);

        // Animação do ponteiro (≈ 0,2 s para chegar).
        if (Double.isNaN(target)) {
            shown = Double.NaN;
        } else if (Double.isNaN(shown)) {
            shown = target;
        } else {
            double d = target - shown;
            shown += d * 0.28;
            if (Math.abs(d) > (max - min) * 0.002) postInvalidateOnAnimation();
            else shown = target;
        }

        oval.set(cx - r, cy - r, cx + r, cy + r);
        track.setStrokeWidth(stroke);
        c.drawArc(oval, START, SWEEP, false, track);
        red.setStrokeWidth(stroke);
        if (!Double.isNaN(redFrom)) c.drawArc(oval, angle(redFrom), START + SWEEP - angle(redFrom), false, red);
        if (!Double.isNaN(redBelow)) c.drawArc(oval, START, angle(redBelow) - START, false, red);
        if (!Double.isNaN(shown)) {
            arc.setStrokeWidth(stroke);
            arc.setColor(Ui.alpha(accent, 0.9f));
            c.drawArc(oval, START, angle(shown) - START, false, arc);
        }

        // Escala
        tick.setColor(Ui.TEXT_DIM);
        txt.setColor(Ui.TEXT_DIM);
        txt.setTypeface(Ui.medium());
        txt.setTextSize(size * 0.065f);
        double minor = major / 2;
        for (double v = min; v <= max + 1e-6; v += minor) {
            boolean big = Math.abs(Math.round((v - min) / major) * major - (v - min)) < 1e-6;
            double a = Math.toRadians(angle(v));
            float r1 = r - stroke * 0.9f, r2 = r1 - (big ? size * 0.06f : size * 0.03f);
            tick.setStrokeWidth(big ? Math.max(2, size * 0.012f) : Math.max(1, size * 0.006f));
            c.drawLine(cx + (float) Math.cos(a) * r1, cy + (float) Math.sin(a) * r1,
                    cx + (float) Math.cos(a) * r2, cy + (float) Math.sin(a) * r2, tick);
            if (big) {
                float rt = r2 - size * 0.065f;
                String s = Ui.num(v / scaleDiv, 0);
                c.drawText(s, cx + (float) Math.cos(a) * rt, cy + (float) Math.sin(a) * rt + txt.getTextSize() * 0.35f, txt);
            }
        }

        // Pico
        if (showPeak && !Double.isNaN(peak) && peak > min) {
            double a = Math.toRadians(angle(peak));
            tick.setColor(0xFFFFB020);
            tick.setStrokeWidth(Math.max(3, size * 0.018f));
            float r1 = r + stroke * 0.5f, r2 = r - stroke * 0.5f;
            c.drawLine(cx + (float) Math.cos(a) * r1, cy + (float) Math.sin(a) * r1,
                    cx + (float) Math.cos(a) * r2, cy + (float) Math.sin(a) * r2, tick);
        }

        // Valor no vão de baixo, encolhido se for largo para não encostar nos números da escala;
        // embaixo dele, o nome e a unidade numa linha só (em cima ficava sobre a escala).
        txt.setColor(Ui.TEXT);
        txt.setTypeface(Ui.light());
        float vs = size * 0.17f;
        txt.setTextSize(vs);
        String val = Double.isNaN(target) ? "--" : Ui.num(target, decimals);
        float vw = txt.measureText(val), maxW = r * 0.64f;
        if (vw > maxW) txt.setTextSize(vs * maxW / vw);
        c.drawText(val, cx, cy + r * 0.62f, txt);
        float ls = size * 0.05f;
        txt.setTextSize(ls);
        txt.setTypeface(Ui.bold());
        String name = label + "  ";
        float nw = txt.measureText(name);
        txt.setTypeface(Ui.medium());
        float uw = txt.measureText(unit);
        float x0 = cx - (nw + uw) / 2, ly = cy + r * 0.8f;
        txt.setTextAlign(Paint.Align.LEFT);
        txt.setTypeface(Ui.bold());
        txt.setColor(Ui.TEXT_DIM);
        c.drawText(name, x0, ly, txt);
        txt.setTypeface(Ui.medium());
        txt.setColor(accent);
        c.drawText(unit, x0 + nw, ly, txt);
        txt.setTextAlign(Paint.Align.CENTER);

        // Ponteiro
        if (!Double.isNaN(shown)) {
            double a = Math.toRadians(angle(shown));
            needle.setStrokeWidth(Math.max(3, size * 0.016f));
            float rn = r - stroke * 1.4f, rb = size * 0.05f;
            c.drawLine(cx - (float) Math.cos(a) * rb, cy - (float) Math.sin(a) * rb,
                    cx + (float) Math.cos(a) * rn, cy + (float) Math.sin(a) * rn, needle);
        }
        needle.setStyle(Paint.Style.FILL);
        c.drawCircle(cx, cy, Math.max(5, size * 0.035f), needle);
        tick.setColor(Ui.PANEL);
        c.drawCircle(cx, cy, Math.max(2, size * 0.015f), tick);
    }
}
