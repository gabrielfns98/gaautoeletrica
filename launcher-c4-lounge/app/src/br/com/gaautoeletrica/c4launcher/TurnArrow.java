package br.com.gaautoeletrica.c4launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Seta da próxima manobra no cartão de navegação (grade de 48×48). */
final class TurnArrow extends View {
    private int arrow = Route.ARROW_STRAIGHT;
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path p = new Path();
    private final RectF r = new RectF();

    TurnArrow(Context c, int color) {
        super(c);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(5.5f);
        stroke.setStrokeCap(Paint.Cap.BUTT);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setColor(color);
        fill.setColor(color);
    }

    void setArrow(int a) {
        if (a == arrow) return;
        arrow = a;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float s = Math.min(getWidth(), getHeight()) / 48f;
        c.save();
        c.translate((getWidth() - 48 * s) / 2f, (getHeight() - 48 * s) / 2f);
        c.scale(s, s);
        p.reset();
        switch (arrow) {
            case Route.ARROW_ARRIVE:
                p.moveTo(24, 44); p.cubicTo(15, 34, 11, 27, 11, 20); p.cubicTo(11, 12, 17, 6, 24, 6);
                p.cubicTo(31, 6, 37, 12, 37, 20); p.cubicTo(37, 27, 33, 34, 24, 44); p.close();
                c.drawPath(p, fill);
                Paint hole = new Paint(Paint.ANTI_ALIAS_FLAG);
                hole.setColor(0xFF16181C);
                c.drawCircle(24, 20, 5.5f, hole);
                break;
            case Route.ARROW_ROUNDABOUT:
                c.drawCircle(24, 22, 8.5f, stroke);
                c.drawLine(24, 44, 24, 30.5f, stroke);
                arrowLine(c, 30, 16, 39, 7);
                break;
            case Route.ARROW_UTURN:
                p.moveTo(30, 44); p.lineTo(30, 18);
                r.set(14, 8, 30, 24); p.arcTo(r, 0, -180);
                p.lineTo(14, 30);
                c.drawPath(p, stroke);
                head(c, 14, 38, 90);
                break;
            default:
                // Haste que vem de baixo e dobra para o lado da manobra.
                float ang; // 0 = em frente; positivo = direita
                switch (arrow) {
                    case Route.ARROW_SLIGHT_RIGHT: ang = 40; break;
                    case Route.ARROW_RIGHT: ang = 90; break;
                    case Route.ARROW_SHARP_RIGHT: ang = 135; break;
                    case Route.ARROW_SLIGHT_LEFT: ang = -40; break;
                    case Route.ARROW_LEFT: ang = -90; break;
                    case Route.ARROW_SHARP_LEFT: ang = -135; break;
                    default: ang = 0;
                }
                if (ang == 0) {
                    arrowLine(c, 24, 44, 24, 6);
                    break;
                }
                float bendY = Math.abs(ang) > 100 ? 18 : 24;
                float bx = 24 - Math.signum(ang) * (Math.abs(ang) >= 90 ? 6 : 0);
                double rad = Math.toRadians(ang);
                float len = Math.abs(ang) >= 90 ? 17 : 19;
                float ex = bx + (float) Math.sin(rad) * len, ey = bendY - (float) Math.cos(rad) * len;
                p.moveTo(bx, 44); p.lineTo(bx, bendY); p.lineTo(ex, ey);
                c.drawPath(p, stroke);
                head(c, ex, ey, ang - 90);
                break;
        }
        c.restore();
    }

    private void arrowLine(Canvas c, float x0, float y0, float x1, float y1) {
        double a = Math.toDegrees(Math.atan2(y1 - y0, x1 - x0));
        float bx = x1 - (float) Math.cos(Math.toRadians(a)) * 6, by = y1 - (float) Math.sin(Math.toRadians(a)) * 6;
        c.drawLine(x0, y0, bx, by, stroke);
        head(c, x1, y1, (float) a);
    }

    /** Ponta da seta em (x, y) apontando para o ângulo dado (graus, 0 = direita, 90 = para baixo). */
    private void head(Canvas c, float x, float y, float deg) {
        c.save();
        c.rotate(deg, x, y);
        p.reset();
        p.moveTo(x + 4, y);
        p.lineTo(x - 9, y - 9.5f);
        p.lineTo(x - 9, y + 9.5f);
        p.close();
        c.drawPath(p, fill);
        c.restore();
    }
}
