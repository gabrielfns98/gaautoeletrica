package br.com.gaautoeletrica.c4launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.CornerPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/**
 * Porta aberta, em desenho: o carro visto de cima, como a luz do painel. A porta aberta sai do
 * carro em laranja e pisca; o porta-malas aberto aparece levantado atrás. Some com tudo fechado
 * (sem mexer no resto da tela).
 */
final class DoorIcon extends View {
    static final int ORANGE = 0xFFFFB13B;
    private static final int BODY = 0xFFDCE2EA, GLASS = 0xA6B9C4D0;
    /** Ângulo da porta aberta. */
    private static final double OPEN = Math.toRadians(52);

    private int doors; // o que desenhar (DoorMap.drawn)
    private boolean dim;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glass = new Paint(Paint.ANTI_ALIAS_FLAG), halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF r = new RectF();

    DoorIcon(Context c) {
        super(c);
        setVisibility(INVISIBLE); // guarda o lugar: nada pula na tela quando a porta abre
        setContentDescription("Porta aberta"); // só para leitor de tela; na tela é só o desenho
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        glass.setStyle(Paint.Style.FILL);
    }

    /** Portas abertas ({@link DoorMap#mask}); 0 esconde. */
    void setDoors(int mask) {
        int d = DoorMap.drawn(mask);
        if (d == doors) return;
        doors = d;
        dim = false;
        removeCallbacks(blink);
        setVisibility(d == 0 ? INVISIBLE : VISIBLE);
        if (d != 0) postDelayed(blink, 650);
        invalidate();
    }

    int doors() { return doors; }

    private final Runnable blink = new Runnable() {
        @Override public void run() {
            if (doors == 0) return;
            dim = !dim;
            invalidate();
            postDelayed(this, dim ? 380 : 650);
        }
    };

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        removeCallbacks(blink);
        if (doors != 0) postDelayed(blink, 650);
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(blink);
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas cv) {
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0 || doors == 0) return;
        // Carro de 0,42 x 1; folga dos lados para as portas abertas e atrás para o porta-malas.
        float bh = Math.min(h / 1.17f, w / 0.80f);
        float bw = bh * 0.42f;
        float cx = w / 2f, top = (h - bh * 1.13f) / 2f + bh * 0.01f;
        float l = cx - bw / 2f, rt = cx + bw / 2f, b = top + bh;
        float s = Math.max(1.5f, bw * 0.06f);

        // Sombra suave atrás, para o desenho aparecer em cima de qualquer foto (some antes da borda).
        float rad = Math.min(w, h) * 0.5f;
        halo.setShader(new RadialGradient(cx, h / 2f, rad, 0x99000000, 0x00000000, Shader.TileMode.CLAMP));
        cv.drawCircle(cx, h / 2f, rad, halo);

        int orange = dim ? 0x55FFB13B : ORANGE;
        int orangeSoft = dim ? 0x18FFB13B : 0x40FFB13B;

        // Porta-malas levantado: atrás do carro (desenha antes, a carroceria fica por cima).
        if ((doors & DoorMap.TRUNK) != 0) {
            r.set(cx - bw * 0.37f, b - bh * 0.05f, cx + bw * 0.37f, b + bh * 0.115f);
            line.setColor(orangeSoft);
            line.setStrokeWidth(bw * 0.14f);
            cv.drawRoundRect(r, bw * 0.12f, bw * 0.12f, line);
            fill.setColor(orange);
            cv.drawRoundRect(r, bw * 0.12f, bw * 0.12f, fill);
        }

        // Carroceria: frente mais redonda que a traseira.
        float fx = bw * 0.42f, fy = bh * 0.12f, rx = bw * 0.30f, ry = bh * 0.07f;
        path.reset();
        r.set(l, top, rt, b);
        path.addRoundRect(r, new float[]{fx, fy, fx, fy, rx, ry, rx, ry}, Path.Direction.CW);
        fill.setColor(0x33FFFFFF);
        cv.drawPath(path, fill);
        line.setColor(BODY);
        line.setStrokeWidth(s);
        cv.drawPath(path, line);

        // Retrovisores
        fill.setColor(BODY);
        float my = top + bh * 0.255f, mh = bh * 0.045f;
        r.set(l - bw * 0.13f, my, l + s * 0.5f, my + mh);
        cv.drawRoundRect(r, mh / 2f, mh / 2f, fill);
        r.set(rt - s * 0.5f, my, rt + bw * 0.13f, my + mh);
        cv.drawRoundRect(r, mh / 2f, mh / 2f, fill);

        // Para-brisa e vidro de trás
        glass.setColor(GLASS);
        glass.setPathEffect(new CornerPathEffect(bw * 0.07f));
        trapezoid(cv, cx, top + bh * 0.25f, bw * 0.39f, top + bh * 0.385f, bw * 0.33f);
        trapezoid(cv, cx, top + bh * 0.74f, bw * 0.33f, top + bh * 0.85f, bw * 0.37f);

        // Portas: dianteiras de 36% a 55,5% do comprimento, traseiras de 55,5% a 72%.
        float f1 = top + bh * 0.36f, f2 = top + bh * 0.555f, r2 = top + bh * 0.72f;
        line.setColor(0xB3DCE2EA);
        line.setStrokeWidth(s * 0.7f);
        for (float y : new float[]{f1, f2, r2}) {
            cv.drawLine(l + s * 0.4f, y, l + bw * 0.15f, y, line);
            cv.drawLine(rt - s * 0.4f, y, rt - bw * 0.15f, y, line);
        }
        door(cv, DoorMap.FL, l, f1, f2 - f1, -1, s, bw, orange, orangeSoft);
        door(cv, DoorMap.FR, rt, f1, f2 - f1, 1, s, bw, orange, orangeSoft);
        door(cv, DoorMap.RL, l, f2, r2 - f2, -1, s, bw, orange, orangeSoft);
        door(cv, DoorMap.RR, rt, f2, r2 - f2, 1, s, bw, orange, orangeSoft);
    }

    private void trapezoid(Canvas cv, float cx, float y1, float half1, float y2, float half2) {
        path.reset();
        path.moveTo(cx - half1, y1);
        path.lineTo(cx + half1, y1);
        path.lineTo(cx + half2, y2);
        path.lineTo(cx - half2, y2);
        path.close();
        cv.drawPath(path, glass);
    }

    /**
     * Porta aberta: gira na dobradiça da frente ({@code side} -1 = esquerda, 1 = direita), com a
     * espessura para fora, como a porta de verdade vista de cima.
     */
    private void door(Canvas cv, int which, float x, float y, float len, int side, float s, float bw,
                      int orange, int orangeSoft) {
        if ((doors & which) == 0) return;
        float sin = (float) Math.sin(OPEN), cos = (float) Math.cos(OPEN);
        float dx = side * sin, dy = cos;          // ao longo da porta
        float nx = side * cos, ny = -sin;         // para fora da porta
        float t = bw * 0.15f;                      // espessura
        float x1 = x + dx * len, y1 = y + dy * len;
        path.reset();
        path.moveTo(x, y);
        path.lineTo(x1, y1);
        path.lineTo(x1 + nx * t, y1 + ny * t);
        path.lineTo(x + nx * t * 0.6f, y + ny * t * 0.6f);
        path.close();
        // Brilho em volta
        line.setColor(orangeSoft);
        line.setStrokeWidth(bw * 0.16f);
        cv.drawPath(path, line);
        // Vão da porta na lateral
        line.setColor(orange);
        line.setStrokeWidth(s * 1.2f);
        cv.drawLine(x, y, x, y + len, line);
        // Porta
        fill.setColor(orange);
        fill.setPathEffect(new CornerPathEffect(t * 0.35f));
        cv.drawPath(path, fill);
        fill.setPathEffect(null);
    }
}
