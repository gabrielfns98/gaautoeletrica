package br.com.gaautoeletrica.c4launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/**
 * Fundo do visual "Garagem": estúdio escuro com uma luz atrás do carro, brilho
 * no chão, sombra embaixo das rodas e a foto recortada do carro no centro.
 * Desenhado numa grade de 1280×720 escalada para a tela.
 */
final class GarageBackdrop extends View {
    private static final float DW = 1280f, DH = 720f;
    /** Posição do carro na grade de 1280×720. */
    private static final float CAR_LEFT = 290f, CAR_TOP = 228f, CAR_W = 680f;

    private final int accent;
    private final Paint bg = new Paint(Paint.DITHER_FLAG);
    private final Paint spot = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint floor = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint shadowSoft = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowHard = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint carPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Path soft = new Path(), hard = new Path();
    private final RectF carRect = new RectF();
    private Bitmap car;

    GarageBackdrop(Context c, int accent) {
        super(c);
        this.accent = accent;
        // BlurMaskFilter só funciona sem aceleração por hardware.
        setLayerType(LAYER_TYPE_SOFTWARE, null);
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inScaled = false;
            car = BitmapFactory.decodeResource(c.getResources(), R.drawable.garage_car, o);
        } catch (OutOfMemoryError | RuntimeException e) {
            car = null;
        }
        shadowSoft.setColor(0xBF000000);
        shadowHard.setColor(0xF2000000);

        soft.moveTo(300, 566); soft.lineTo(770, 560); soft.lineTo(985, 528);
        soft.lineTo(940, 508); soft.lineTo(560, 516); soft.lineTo(320, 536); soft.close();
        hard.moveTo(330, 560); hard.lineTo(760, 554); hard.lineTo(970, 524);
        hard.lineTo(930, 512); hard.lineTo(560, 520); hard.lineTo(340, 538); hard.close();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        bg.setShader(new RadialGradient(w * 0.5f, h * 0.6f, Math.max(w, h) * 0.75f,
                new int[]{0xFF16212B, 0xFF0C1218, 0xFF06090C}, new float[]{0f, 0.5f, 1f},
                Shader.TileMode.CLAMP));
        // O raio do desfoque acompanha a escala do Canvas (grade de 1280×720).
        shadowSoft.setMaskFilter(new BlurMaskFilter(22f, BlurMaskFilter.Blur.NORMAL));
        shadowHard.setMaskFilter(new BlurMaskFilter(9f, BlurMaskFilter.Blur.NORMAL));
        spot.setShader(new RadialGradient(640, 390, 500,
                Ui.alpha(accent, 0.13f), Ui.alpha(accent, 0f), Shader.TileMode.CLAMP));
        floor.setShader(new RadialGradient(640, 570, 550,
                0x1F78AAD2, 0x0078AAD2, Shader.TileMode.CLAMP));
    }

    private static float scale(int w, int h) { return Math.min(w / DW, h / DH); }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        c.drawRect(0, 0, w, h, bg);

        float s = scale(w, h);
        c.save();
        c.translate((w - DW * s) / 2f, (h - DH * s) / 2f);
        c.scale(s, s);

        // Luz atrás do carro e brilho no chão: círculos achatados na vertical.
        c.save();
        c.scale(1f, 0.44f, 640, 390);
        c.drawCircle(640, 390, 500, spot);
        c.restore();
        c.save();
        c.scale(1f, 0.18f, 640, 570);
        c.drawCircle(640, 570, 550, floor);
        c.restore();

        c.drawPath(soft, shadowSoft);
        c.drawPath(hard, shadowHard);

        if (car != null) {
            float ch = CAR_W * car.getHeight() / car.getWidth();
            carRect.set(CAR_LEFT, CAR_TOP, CAR_LEFT + CAR_W, CAR_TOP + ch);
            c.drawBitmap(car, null, carRect, carPaint);
        }
        c.restore();
    }
}
