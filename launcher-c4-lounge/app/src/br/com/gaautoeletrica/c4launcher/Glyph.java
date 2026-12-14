package br.com.gaautoeletrica.c4launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Ícones desenhados em código (grade de 24x24), na cor de destaque. */
final class Glyph extends View {
    static final int NAV = 0, WAZE = 1, MUSIC = 2, RADIO = 3, PHONE = 4, VIDEO = 5, CAMERA = 6,
            SETTINGS = 7, PREV = 8, PLAY = 9, NEXT = 10, APPS = 11, PALETTE = 12, CLOSE = 13, RESET = 14,
            PLUG = 15, LIST = 16, FUEL = 17, ENGINE = 18, GAUGE = 19, MORE = 20,
            SEARCH = 21, HOME = 22, PIN = 23, PLUS = 24, MINUS = 25, LOCATE = 26, SOUND = 27, MUTE = 28,
            PAUSE = 29, PLAY_ONLY = 30, STAR = 31;

    private int kind;
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path p = new Path();
    private final RectF r = new RectF();

    Glyph(Context c, int kind, int color) {
        super(c);
        this.kind = kind;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setStrokeWidth(1.7f);
        fill.setStyle(Paint.Style.FILL);
        setColor(color);
    }

    void setKind(int k) {
        if (k == kind) return;
        kind = k;
        invalidate();
    }

    void setColor(int color) {
        stroke.setColor(color);
        fill.setColor(color);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float s = Math.min(getWidth(), getHeight()) / 24f;
        c.save();
        c.translate((getWidth() - 24 * s) / 2f, (getHeight() - 24 * s) / 2f);
        c.scale(s, s);
        p.reset();
        switch (kind) {
            case NAV:
                p.moveTo(12, 2.5f); p.lineTo(19.5f, 21); p.lineTo(12, 17); p.lineTo(4.5f, 21); p.close();
                c.drawPath(p, stroke);
                break;
            case WAZE:
                r.set(3.5f, 3.5f, 20.5f, 17.5f); c.drawRoundRect(r, 7, 7, stroke);
                c.drawCircle(9.5f, 9.5f, 1.1f, fill); c.drawCircle(14.5f, 9.5f, 1.1f, fill);
                r.set(8.5f, 9.5f, 15.5f, 14.5f); c.drawArc(r, 20, 140, false, stroke);
                c.drawCircle(7.5f, 20, 1.6f, stroke); c.drawCircle(16.5f, 20, 1.6f, stroke);
                break;
            case MUSIC:
                p.moveTo(9, 18); p.lineTo(9, 5.5f); p.lineTo(19, 3.5f); p.lineTo(19, 16);
                c.drawPath(p, stroke);
                c.drawCircle(6.5f, 18, 2.5f, stroke); c.drawCircle(16.5f, 16, 2.5f, stroke);
                break;
            case RADIO:
                r.set(2.5f, 8, 21.5f, 20.5f); c.drawRoundRect(r, 2.5f, 2.5f, stroke);
                c.drawLine(6, 8, 17, 3, stroke);
                c.drawCircle(16, 14.25f, 3, stroke);
                c.drawLine(6, 12, 10, 12, stroke); c.drawLine(6, 14.25f, 10, 14.25f, stroke);
                c.drawLine(6, 16.5f, 10, 16.5f, stroke);
                break;
            case PHONE:
                p.moveTo(5, 3.5f); p.lineTo(9, 3.5f); p.lineTo(11, 8.5f); p.lineTo(8.5f, 10.2f);
                p.quadTo(10.3f, 13.8f, 13.8f, 15.5f); p.lineTo(15.5f, 13); p.lineTo(20.5f, 15);
                p.lineTo(20.5f, 19); p.quadTo(20.5f, 21, 18.5f, 21); p.quadTo(4, 20, 3, 5.5f);
                p.quadTo(3, 3.5f, 5, 3.5f); p.close();
                c.drawPath(p, stroke);
                break;
            case VIDEO:
                r.set(2, 5, 22, 19); c.drawRoundRect(r, 4, 4, stroke);
                p.moveTo(10, 8.8f); p.lineTo(15.5f, 12); p.lineTo(10, 15.2f); p.close();
                c.drawPath(p, fill);
                break;
            case CAMERA:
                p.moveTo(3, 8.5f); p.lineTo(7.5f, 8.5f); p.lineTo(9.5f, 5.5f); p.lineTo(14.5f, 5.5f);
                p.lineTo(16.5f, 8.5f); p.lineTo(21, 8.5f); p.lineTo(21, 19); p.lineTo(3, 19); p.close();
                c.drawPath(p, stroke);
                c.drawCircle(12, 13.5f, 3.5f, stroke);
                break;
            case SETTINGS:
                c.drawCircle(12, 12, 3, stroke);
                c.drawCircle(12, 12, 6.5f, stroke);
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI / 4 * i;
                    c.drawLine(12 + (float) Math.cos(a) * 6.5f, 12 + (float) Math.sin(a) * 6.5f,
                            12 + (float) Math.cos(a) * 9.5f, 12 + (float) Math.sin(a) * 9.5f, stroke);
                }
                break;
            case PREV:
                r.set(5, 6, 7, 18); c.drawRoundRect(r, 1, 1, fill);
                p.moveTo(19, 6); p.lineTo(9, 12); p.lineTo(19, 18); p.close();
                c.drawPath(p, fill);
                break;
            case NEXT:
                r.set(17, 6, 19, 18); c.drawRoundRect(r, 1, 1, fill);
                p.moveTo(5, 6); p.lineTo(15, 12); p.lineTo(5, 18); p.close();
                c.drawPath(p, fill);
                break;
            case PLAY:
                p.moveTo(4, 6); p.lineTo(12, 12); p.lineTo(4, 18); p.close();
                c.drawPath(p, fill);
                r.set(14, 6, 16.5f, 18); c.drawRoundRect(r, 1, 1, fill);
                r.set(18.5f, 6, 21, 18); c.drawRoundRect(r, 1, 1, fill);
                break;
            case APPS:
                for (int y = 0; y < 3; y++)
                    for (int x = 0; x < 3; x++)
                        c.drawCircle(5 + x * 7, 5 + y * 7, 1.9f, fill);
                break;
            case PALETTE:
                c.drawCircle(12, 12, 8.5f, stroke);
                c.drawCircle(12, 12, 4.5f, fill);
                break;
            case CLOSE:
                c.drawLine(6, 6, 18, 18, stroke); c.drawLine(18, 6, 6, 18, stroke);
                break;
            case PLUG: // conector OBD
                p.moveTo(3.5f, 7); p.lineTo(20.5f, 7); p.lineTo(18.5f, 17); p.lineTo(5.5f, 17); p.close();
                c.drawPath(p, stroke);
                for (int i = 0; i < 4; i++) {
                    c.drawCircle(7.5f + i * 3, 10.5f, 0.9f, fill);
                    c.drawCircle(8.5f + i * 2.4f, 13.7f, 0.9f, fill);
                }
                break;
            case LIST:
                for (int i = 0; i < 3; i++) {
                    c.drawCircle(4.5f, 6 + i * 6, 1.2f, fill);
                    c.drawLine(8.5f, 6 + i * 6, 20.5f, 6 + i * 6, stroke);
                }
                break;
            case FUEL: // bomba de combustível
                r.set(4, 3.5f, 14, 21); c.drawRoundRect(r, 1.5f, 1.5f, stroke);
                c.drawLine(4, 10, 14, 10, stroke);
                p.moveTo(14, 9); p.lineTo(17, 9); p.lineTo(17, 17); p.quadTo(17, 19, 18.5f, 19);
                p.quadTo(20, 19, 20, 17); p.lineTo(20, 8); p.lineTo(17.5f, 5.5f);
                c.drawPath(p, stroke);
                break;
            case ENGINE: // luz de injeção (bloco do motor)
                p.moveTo(3, 10); p.lineTo(5, 10); p.lineTo(5, 8); p.lineTo(8, 8); p.lineTo(8, 6);
                p.lineTo(14, 6); p.lineTo(14, 8); p.lineTo(17, 8); p.lineTo(17, 10); p.lineTo(19, 10);
                p.lineTo(19, 8.5f); p.lineTo(21, 8.5f); p.lineTo(21, 16); p.lineTo(19, 16); p.lineTo(19, 14);
                p.lineTo(17, 14); p.lineTo(17, 18); p.lineTo(8, 18); p.lineTo(6, 16); p.lineTo(5, 16);
                p.lineTo(5, 14); p.lineTo(3, 14); p.close();
                c.drawPath(p, stroke);
                break;
            case GAUGE: // velocímetro
                r.set(3, 5, 21, 23);
                c.drawArc(r, 150, 240, false, stroke);
                c.drawLine(12, 14, 16.5f, 9.5f, stroke);
                c.drawCircle(12, 14, 1.4f, fill);
                c.drawLine(6, 17.5f, 7.2f, 17, stroke);
                c.drawLine(18, 17.5f, 16.8f, 17, stroke);
                break;
            case MORE: // três pontos
                c.drawCircle(5, 12, 1.8f, fill);
                c.drawCircle(12, 12, 1.8f, fill);
                c.drawCircle(19, 12, 1.8f, fill);
                break;
            case SEARCH:
                c.drawCircle(10.5f, 10.5f, 6.5f, stroke);
                c.drawLine(15.3f, 15.3f, 20.5f, 20.5f, stroke);
                break;
            case HOME:
                p.moveTo(3.5f, 11); p.lineTo(12, 3.8f); p.lineTo(20.5f, 11);
                c.drawPath(p, stroke);
                p.reset();
                p.moveTo(6, 9.5f); p.lineTo(6, 20); p.lineTo(10, 20); p.lineTo(10, 14.5f); p.lineTo(14, 14.5f);
                p.lineTo(14, 20); p.lineTo(18, 20); p.lineTo(18, 9.5f);
                c.drawPath(p, stroke);
                break;
            case PIN:
                p.moveTo(12, 21.5f); p.cubicTo(7, 16, 5, 12.5f, 5, 9.5f); p.cubicTo(5, 5.5f, 8, 2.5f, 12, 2.5f);
                p.cubicTo(16, 2.5f, 19, 5.5f, 19, 9.5f); p.cubicTo(19, 12.5f, 17, 16, 12, 21.5f); p.close();
                c.drawPath(p, stroke);
                c.drawCircle(12, 9.5f, 2.6f, stroke);
                break;
            case PLUS:
                c.drawLine(5, 12, 19, 12, stroke); c.drawLine(12, 5, 12, 19, stroke);
                break;
            case MINUS:
                c.drawLine(5, 12, 19, 12, stroke);
                break;
            case LOCATE: // mira: voltar para o carro
                c.drawCircle(12, 12, 6.5f, stroke);
                c.drawCircle(12, 12, 2.2f, fill);
                c.drawLine(12, 2, 12, 5.5f, stroke); c.drawLine(12, 18.5f, 12, 22, stroke);
                c.drawLine(2, 12, 5.5f, 12, stroke); c.drawLine(18.5f, 12, 22, 12, stroke);
                break;
            case SOUND:
            case MUTE:
                p.moveTo(3.5f, 9); p.lineTo(7.5f, 9); p.lineTo(12.5f, 4.5f); p.lineTo(12.5f, 19.5f);
                p.lineTo(7.5f, 15); p.lineTo(3.5f, 15); p.close();
                c.drawPath(p, stroke);
                if (kind == SOUND) {
                    r.set(11, 8, 17, 16); c.drawArc(r, -55, 110, false, stroke);
                    r.set(11, 4.5f, 21, 19.5f); c.drawArc(r, -55, 110, false, stroke);
                } else {
                    c.drawLine(16, 9, 21, 15, stroke); c.drawLine(21, 9, 16, 15, stroke);
                }
                break;
            case PAUSE:
                r.set(6.5f, 5, 10, 19); c.drawRoundRect(r, 1, 1, fill);
                r.set(14, 5, 17.5f, 19); c.drawRoundRect(r, 1, 1, fill);
                break;
            case PLAY_ONLY:
                p.moveTo(7, 4.5f); p.lineTo(19.5f, 12); p.lineTo(7, 19.5f); p.close();
                c.drawPath(p, fill);
                break;
            case STAR:
                for (int i = 0; i < 10; i++) {
                    double a = -Math.PI / 2 + Math.PI / 5 * i;
                    float rr = i % 2 == 0 ? 9.5f : 4f;
                    float x = 12 + (float) Math.cos(a) * rr, y = 12.8f + (float) Math.sin(a) * rr;
                    if (i == 0) p.moveTo(x, y); else p.lineTo(x, y);
                }
                p.close();
                c.drawPath(p, stroke);
                break;
            case RESET:
                r.set(4.5f, 4.5f, 19.5f, 19.5f);
                c.drawArc(r, -40, 290, false, stroke);
                p.moveTo(18.2f, 2.8f); p.lineTo(18.6f, 8.6f); p.lineTo(13, 7.8f);
                c.drawPath(p, stroke);
                break;
        }
        c.restore();
    }
}
