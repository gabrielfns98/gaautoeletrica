package br.com.gaautoeletrica.c4launcher;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/** Fundo grafite com um brilho suave na cor de destaque, como a iluminação do painel. */
final class Backdrop extends Drawable {
    private final int accent;
    private final Paint base = new Paint();
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow2 = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lines = new Paint();

    Backdrop(int accent) { this.accent = accent; }

    @Override
    protected void onBoundsChange(Rect b) {
        base.setShader(new LinearGradient(0, b.top, 0, b.bottom, Ui.BG_TOP, Ui.BG_BOTTOM, Shader.TileMode.CLAMP));
        float r = Math.max(b.width(), b.height()) * 0.55f;
        glow.setShader(new RadialGradient(b.width() * 0.12f, b.height() * 1.05f, r,
                Ui.alpha(accent, 0.20f), 0x00000000, Shader.TileMode.CLAMP));
        glow2.setShader(new RadialGradient(b.width() * 0.95f, b.height() * -0.1f, r * 0.8f,
                Ui.alpha(accent, 0.07f), 0x00000000, Shader.TileMode.CLAMP));
        lines.setColor(0x08FFFFFF);
    }

    @Override
    public void draw(Canvas c) {
        Rect b = getBounds();
        c.drawRect(b, base);
        // Linhas horizontais bem discretas, textura de painel.
        for (int y = b.top; y < b.bottom; y += 4) c.drawRect(b.left, y, b.right, y + 1, lines);
        c.drawRect(b, glow);
        c.drawRect(b, glow2);
    }

    @Override public void setAlpha(int a) {}
    @Override public void setColorFilter(ColorFilter cf) {}
    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
