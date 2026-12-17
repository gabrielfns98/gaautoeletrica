package br.com.gaautoeletrica.c4launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;

/** Gráfico do consumo instantâneo (km/L) dos últimos 2 minutos. */
final class Sparkline extends View {
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint area = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grid = new Paint();
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path p = new Path(), a = new Path();
    private final int accent;
    private float[] values = new float[0];
    /** Sem grade nem números: só a linha (cartão do visual Garagem). */
    private boolean compact;

    Sparkline(Context c, int accent) {
        super(c);
        this.accent = accent;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Ui.dp(c, 2));
        line.setStrokeJoin(Paint.Join.ROUND);
        line.setColor(accent);
        grid.setColor(Ui.LINE);
        grid.setStrokeWidth(Math.max(1, Ui.dp(c, 1) / 2f));
        label.setColor(Ui.TEXT_FAINT);
        label.setTextSize(Ui.dp(c, Ui.t(11)));
        label.setTypeface(Ui.medium());
    }

    Sparkline compact() {
        compact = true;
        return this;
    }

    void setValues(float[] v) {
        values = v;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        area.setShader(new LinearGradient(0, 0, 0, h, Ui.alpha(accent, 0.28f), Ui.alpha(accent, 0f),
                Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        float max = 20;
        for (float v : values) if (!Float.isNaN(v) && v > max) max = v;
        max = Math.min(40, (float) Math.ceil(max / 5f) * 5);
        float labelW = compact ? 0 : label.measureText("40") + Ui.dp(getContext(), 6);
        float plotW = w - labelW;

        if (!compact) {
            for (int g = 5; g <= max; g += 5) {
                float y = h - g / max * h;
                c.drawLine(labelW, y, w, y, grid);
                c.drawText(String.valueOf(g), 0, y + label.getTextSize() / 3, label);
            }
            c.drawLine(labelW, h - 1, w, h - 1, grid);
        }

        int n = Obd.SPARK;
        float step = plotW / (n - 1);
        int offset = n - values.length;
        p.reset();
        a.reset();
        boolean open = false;
        float startX = 0, lastX = 0;
        for (int i = 0; i < values.length; i++) {
            float v = values[i];
            float x = labelW + (offset + i) * step;
            if (Float.isNaN(v)) {
                if (open) closeArea(lastX, h, startX);
                open = false;
                continue;
            }
            float y = h - Math.min(v, max) / max * h;
            if (!open) {
                p.moveTo(x, y);
                a.moveTo(x, h);
                a.lineTo(x, y);
                startX = x;
                open = true;
            } else {
                p.lineTo(x, y);
                a.lineTo(x, y);
            }
            lastX = x;
        }
        if (open) closeArea(lastX, h, startX);
        c.drawPath(a, area);
        c.drawPath(p, line);
    }

    private void closeArea(float lastX, float h, float startX) {
        a.lineTo(lastX, h);
        a.lineTo(startX, h);
        a.close();
    }
}
