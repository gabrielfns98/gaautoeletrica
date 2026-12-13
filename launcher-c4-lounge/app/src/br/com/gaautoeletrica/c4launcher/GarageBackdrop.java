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
 * Fundo do visual "Garagem".
 * <ul>
 * <li>{@link Prefs#CAR_SCENE}: a foto inteira do carro, com o fundo já escurecido
 *     e desfocado no arquivo; preenche a tela cortando as sobras.</li>
 * <li>{@link Prefs#CAR_CUTOUT}: estúdio escuro com uma luz atrás do carro, brilho
 *     no chão, sombra embaixo das rodas e a foto recortada no centro.</li>
 * <li>{@link Prefs#CAR_NONE}: só o estúdio.</li>
 * </ul>
 * O estúdio é desenhado numa grade de 1280×720 escalada para a tela.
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
    private final Paint photoPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final RectF photoRect = new RectF();
    private final int mode;
    private Bitmap car, photo;

    GarageBackdrop(Context c, int accent, int mode) {
        super(c);
        this.accent = accent;
        int m = mode;
        if (m == Prefs.CAR_SCENE) {
            photo = decode(c, R.drawable.garage_photo);
            if (photo == null) m = Prefs.CAR_CUTOUT;
        }
        if (m == Prefs.CAR_CUTOUT) {
            car = decode(c, R.drawable.garage_car);
        }
        this.mode = m;
        // BlurMaskFilter só funciona sem aceleração por hardware.
        if (m != Prefs.CAR_SCENE) setLayerType(LAYER_TYPE_SOFTWARE, null);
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

    private static Bitmap decode(Context c, int res) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inScaled = false;
            return BitmapFactory.decodeResource(c.getResources(), res, o);
        } catch (OutOfMemoryError | RuntimeException e) {
            return null;
        }
    }

    private static float scale(int w, int h) { return Math.min(w / DW, h / DH); }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (mode == Prefs.CAR_SCENE && photo != null) {
            // Preenche a tela inteira, centralizado, cortando o que sobrar.
            float ps = Math.max(w / (float) photo.getWidth(), h / (float) photo.getHeight());
            float pw = photo.getWidth() * ps, ph = photo.getHeight() * ps;
            photoRect.set((w - pw) / 2f, (h - ph) / 2f, (w + pw) / 2f, (h + ph) / 2f);
            c.drawBitmap(photo, null, photoRect, photoPaint);
            return;
        }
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

        if (car != null) {
            c.drawPath(soft, shadowSoft);
            c.drawPath(hard, shadowHard);
            float ch = CAR_W * car.getHeight() / car.getWidth();
            carRect.set(CAR_LEFT, CAR_TOP, CAR_LEFT + CAR_W, CAR_TOP + ch);
            c.drawBitmap(car, null, carRect, carPaint);
        }
        c.restore();
    }
}
