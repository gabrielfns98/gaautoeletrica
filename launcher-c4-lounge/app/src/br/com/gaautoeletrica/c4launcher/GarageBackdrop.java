package br.com.gaautoeletrica.c4launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.animation.ValueAnimator;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

/**
 * Fundo do visual "Garagem".
 * <ul>
 * <li>{@link Prefs#CAR_SCENE}: a foto inteira do carro, com o fundo já escurecido
 *     e desfocado no arquivo; preenche a tela cortando as sobras.</li>
 * <li>{@link Prefs#CAR_CUTOUT}: estúdio escuro com uma luz atrás do carro, brilho
 *     no chão, sombra embaixo das rodas e a foto recortada no centro.</li>
 * <li>{@link Prefs#CAR_NONE}: só o estúdio.</li>
 * <li>{@link Prefs#CAR_RENDER}: o carro em render 3D. Tocar no carro acende ou
 *     apaga os faróis (troca entre duas imagens alinhadas, mais um brilho
 *     somado em cima de cada luz, com uma piscada de xenônio ao acender).</li>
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

    // ---- render 3D com faróis
    /** Carro no render, na grade de 1280×720 (área de toque). */
    static final float[] RENDER_CAR = {RenderSpec.CAR_L, RenderSpec.CAR_T, RenderSpec.CAR_R, RenderSpec.CAR_B};
    private Bitmap renderOff, renderOn;
    private final Paint onPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Prefs prefs;
    private boolean lightsOn;
    /** O render na tela tem faróis para acender no toque (C4 Lounge 2017 em diante: Car.lights). */
    private boolean lights;
    /** 0 = apagado, 1 = aceso; passa de 1 na piscada de quem acende. */
    private float level;
    private ValueAnimator anim;
    private boolean pressedOnCar;
    /** Dentro do cartão do visual Painel: o render ocupa a largura do cartão, deslocado como na prévia. */
    private boolean card;

    void setCardMode(boolean c) {
        card = c;
        invalidate();
    }

    /** Tela em pé: o carro fica centralizado nesta faixa (em px da view), com o fundo esfumado. */
    private float bandTop = -1, bandBottom = -1;
    private final Paint fade = new Paint();

    private int bandColor = 0xFF06090C;

    void setBand(float top, float bottom) { setBand(top, bottom, 0xFF06090C); }

    /** Igual, com a cor do fundo onde a imagem some (a do cartão, dentro de um cartão). */
    void setBand(float top, float bottom, int color) {
        if (top == bandTop && bottom == bandBottom && color == bandColor) return;
        bandTop = top;
        bandBottom = bottom;
        bandColor = color;
        invalidate();
    }

    GarageBackdrop(Context c, int accent, int mode, Prefs prefs) {
        super(c);
        this.accent = accent;
        this.prefs = prefs;
        int m = mode;
        if (m == Prefs.CAR_RENDER) {
            int color = prefs.carColor();
            if (color > 0 || !Car.C4) {
                // Imagem do carro e da cor escolhidos (Car.renderName); a apagada é opcional.
                android.content.res.Resources r = c.getResources();
                // Pacote da tabela de recursos (pode ser outro que o nome do app).
                String pkg = r.getResourcePackageName(R.drawable.garage_render_on);
                String onName = Car.renderName(color, true), offName = Car.renderName(color, false);
                int on = r.getIdentifier(onName, "drawable", pkg);
                int off = offName == null ? 0 : r.getIdentifier(offName, "drawable", pkg);
                if (on != 0) {
                    // Sem a versão apagada (carros sem faróis acesos): a mesma imagem nas duas.
                    renderOn = decode(c, on);
                    renderOff = off != 0 ? decode(c, off) : renderOn;
                }
            }
            if (renderOff == null || renderOn == null) {
                renderOff = decode(c, R.drawable.garage_render_off);
                renderOn = decode(c, R.drawable.garage_render_on);
            }
            if (renderOff == null || renderOn == null) {
                renderOff = renderOn = null;
                m = Prefs.CAR_SCENE;
            } else {
                lights = Car.lights(prefs.carColor());
                if (lights) {
                    applyMods(c, prefs);
                    lightsOn = prefs.headlights();
                    level = lightsOn ? 1f : 0f;
                    glowPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
                    setContentDescription("Carro: toque para acender ou apagar os faróis");
                } else {
                    // Outros carros e o C4 Lounge 2013 a 2016: uma imagem só, sem faróis para acender.
                    renderOn = renderOff;
                    setContentDescription(Car.NAME);
                }
            }
        }
        if ((!Edition.FOTO_DO_DONO || !Car.C4) && (m == Prefs.CAR_SCENE || m == Prefs.CAR_CUTOUT)) m = Prefs.CAR_NONE;
        if (m == Prefs.CAR_SCENE) {
            photo = decode(c, R.drawable.garage_photo);
            if (photo == null) m = Prefs.CAR_CUTOUT;
        }
        if (m == Prefs.CAR_CUTOUT) {
            car = decode(c, R.drawable.garage_car);
        }
        this.mode = m;
        // BlurMaskFilter só funciona sem aceleração por hardware.
        if (m != Prefs.CAR_SCENE && m != Prefs.CAR_RENDER) setLayerType(LAYER_TYPE_SOFTWARE, null);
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

    /**
     * Acessórios escolhidos em Visual → Personalizar o carro: camadas PNG (1280×720) desenhadas
     * por cima do render apagado e do aceso, e o texto da placa.
     */
    private void applyMods(Context c, Prefs prefs) {
        boolean cromo = prefs.carMod(0), rodas = prefs.carMod(1), vidro = prefs.carMod(2), led = prefs.carMod(3);
        String plate = prefs.plateText();
        if (!cromo && !rodas && !vidro && !led && plate.length() == 0) return;
        Bitmap off = mutable(renderOff), on = mutable(renderOn);
        if (off == null || on == null) return;   // sem memória: fica o render sem acessórios
        renderOff = off;
        renderOn = on;
        Bitmap[] layers = {
                rodas ? decode(c, R.drawable.car_mod_rodas_prata) : null,
                vidro ? decode(c, R.drawable.car_mod_vidro) : null,
        };
        for (Bitmap l : layers) { layer(off, l); layer(on, l); }
        if (cromo) {
            layer(off, decode(c, R.drawable.car_mod_cromo_off));
            layer(on, decode(c, R.drawable.car_mod_cromo_on));
        }
        if (led) layer(on, decode(c, R.drawable.car_mod_led));
        if (plate.length() > 0) { plate(off, plate); plate(on, plate); }
    }

    private static Bitmap mutable(Bitmap b) {
        if (b == null) return null;
        if (b.isMutable()) return b;
        try {
            Bitmap m = b.copy(Bitmap.Config.ARGB_8888, true);
            if (m != null) b.recycle();
            return m;
        } catch (OutOfMemoryError e) {
            return null;
        }
    }

    private static final Paint LAYER = new Paint(Paint.FILTER_BITMAP_FLAG);

    private static void layer(Bitmap dst, Bitmap l) {
        if (l == null) return;
        new Canvas(dst).drawBitmap(l, null, new RectF(0, 0, dst.getWidth(), dst.getHeight()), LAYER);
    }

    /** Placa: área branca do render (em 1280×720) com o texto escolhido. */
    static void plate(Bitmap dst, String text) {
        float k = dst.getWidth() / 1280f;
        Canvas cv = new Canvas(dst);
        cv.scale(k, k);
        Paint bgp = new Paint(Paint.ANTI_ALIAS_FLAG);
        bgp.setShader(new LinearGradient(0, 445, 0, 470, 0xFFE2E3E8, 0xFFD6D7DC, Shader.TileMode.CLAMP));
        cv.drawRect(498.5f, 445.5f, 608.5f, 470.5f, bgp);
        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(0xFF2E2F33);
        tp.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        tp.setTextAlign(Paint.Align.CENTER);
        tp.setTextSize(22f);
        float w = tp.measureText(text);
        if (w > 100f) tp.setTextScaleX(100f / w);
        // as maiúsculas ocupam ~0,72 do tamanho: centra pela altura delas
        cv.drawText(text, 553.5f, 458f + 22f * 0.36f, tp);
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

    /** O render 3D com faróis está na tela (as imagens carregaram). */
    boolean isRender() { return renderOff != null; }

    /** O carro na tela acende os faróis no toque (só o render do C4 Lounge 2017 em diante). */
    boolean lights() { return lights; }

    /** Escala de "preencher a tela" usada pelas fotos de 1280×720. */
    private float coverScale() { return Math.max(getWidth() / DW, getHeight() / DH); }

    // ------------------------------------------------------------ faróis

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (renderOff == null || !lights) return super.onTouchEvent(e);
        float s = renderRect(getWidth(), getHeight());
        float x = (e.getX() - photoRect.left) / s;
        float y = (e.getY() - photoRect.top) / s;
        boolean onCar = x >= RENDER_CAR[0] && x <= RENDER_CAR[2] && y >= RENDER_CAR[1] && y <= RENDER_CAR[3];
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pressedOnCar = onCar;
                return onCar;
            case MotionEvent.ACTION_UP:
                if (pressedOnCar && onCar) {
                    performClick();
                    toggleLights();
                }
                pressedOnCar = false;
                return true;
            case MotionEvent.ACTION_CANCEL:
                pressedOnCar = false;
                return true;
            default:
                return pressedOnCar;
        }
    }

    @Override
    public boolean performClick() { return super.performClick(); }

    private void toggleLights() {
        lightsOn = !lightsOn;
        prefs.setHeadlights(lightsOn);
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        if (anim != null) anim.cancel();
        if (lightsOn) {
            // Acende como xenônio: estala, apaga um instante, volta forte e assenta.
            anim = ValueAnimator.ofFloat(level, 1f, 0.15f, 1.35f, 1f);
            anim.setDuration(520);
        } else {
            anim = ValueAnimator.ofFloat(level, 0f);
            anim.setDuration(260);
        }
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                level = (Float) a.getAnimatedValue();
                invalidate();
            }
        });
        anim.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (anim != null) anim.cancel();
        super.onDetachedFromWindow();
    }

    /** Onde o render de 1280×720 fica na view (em photoRect); devolve a escala. */
    private float renderRect(int w, int h) {
        if (card) {
            // Igual à prévia: 560×315 num cartão de 524 de largura, em (-34, -43).
            float s = w * (560f / 524f) / DW;
            float l = -w * 34f / 524f, t = -w * 43f / 524f;
            if (Car.CARD_ZOOM != 1f) {
                // Carro mais alto que o C4 (Onix hatch): diminui com as rodas no mesmo lugar,
                // para o teto não passar por cima do texto do cartão.
                float cx = (RENDER_CAR[0] + RENDER_CAR[2]) / 2f, by = RENDER_CAR[3];
                float px = l + cx * s, py = t + by * s;
                s *= Car.CARD_ZOOM;
                l = px - cx * s; t = py - by * s;
            }
            photoRect.set(l, t, l + DW * s, t + DH * s);
            return s;
        }
        if (bandBottom > bandTop) {
            // O carro (não a imagem toda) cabe na faixa e fica no meio dela.
            float cw = RENDER_CAR[2] - RENDER_CAR[0], ch = RENDER_CAR[3] - RENDER_CAR[1];
            float s = Math.min(w * 0.94f / cw, (bandBottom - bandTop) * 0.92f / ch);
            float cx = (RENDER_CAR[0] + RENDER_CAR[2]) / 2f, cy = (RENDER_CAR[1] + RENDER_CAR[3]) / 2f;
            float l = w / 2f - cx * s, t = (bandTop + bandBottom) / 2f - cy * s;
            photoRect.set(l, t, l + DW * s, t + DH * s);
            return s;
        }
        float s = coverScale();
        photoRect.set((w - DW * s) / 2f, (h - DH * s) / 2f, (w + DW * s) / 2f, (h + DH * s) / 2f);
        return s;
    }

    /** Em cima e embaixo da imagem do render: some aos poucos no fundo da tela. */
    private void fadeEdges(Canvas c, int w) {
        float r = photoRect.height() * 0.22f;
        int edge = bandColor;
        fade.setShader(new android.graphics.LinearGradient(0, photoRect.top, 0, photoRect.top + r,
                edge, edge & 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawRect(0, photoRect.top - 1, w, photoRect.top + r, fade);
        fade.setShader(new android.graphics.LinearGradient(0, photoRect.bottom - r, 0, photoRect.bottom,
                edge & 0x00FFFFFF, edge, Shader.TileMode.CLAMP));
        c.drawRect(0, photoRect.bottom - r, w, photoRect.bottom + 1, fade);
        // Dos lados também: com a faixa baixa (ícones maiores) a imagem fica mais estreita que a
        // tela e a borda dela aparecia. Some só na sobra depois do carro, sem escurecer o carro.
        float sx = photoRect.width() / DW;
        float rr = (DW - RENDER_CAR[2]) * sx * 0.9f;
        if (photoRect.right < w && rr > 1f) {
            fade.setShader(new android.graphics.LinearGradient(photoRect.right - rr, 0, photoRect.right, 0,
                    edge & 0x00FFFFFF, edge, Shader.TileMode.CLAMP));
            c.drawRect(photoRect.right - rr, photoRect.top - 1, photoRect.right + 1, photoRect.bottom + 1, fade);
        }
        float lr = Math.min(RENDER_CAR[0] * sx * 0.9f, rr * 3f);
        if (photoRect.left > 0 && lr > 1f) {
            fade.setShader(new android.graphics.LinearGradient(photoRect.left, 0, photoRect.left + lr, 0,
                    edge, edge & 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawRect(photoRect.left - 1, photoRect.top - 1, photoRect.left + lr, photoRect.bottom + 1, fade);
        }
    }

    private void drawRender(Canvas c, int w, int h) {
        float s = renderRect(w, h);
        float lv = Math.max(0f, level);
        float img = Math.min(1f, lv);
        boolean band = !card && bandBottom > bandTop;
        if (band) c.drawColor(bandColor);
        if (img < 1f) c.drawBitmap(renderOff, null, photoRect, photoPaint);
        if (img > 0f) {
            onPaint.setAlpha(Math.round(img * 255));
            c.drawBitmap(renderOn, null, photoRect, onPaint);
        }
        if (band) fadeEdges(c, w);
        if (lv <= 0f) return;
        // Brilho somado em cima de cada luz; na piscada passa de 100%.
        c.save();
        c.translate(photoRect.left, photoRect.top);
        c.scale(s, s);
        float[] L = RenderSpec.LIGHTS;
        for (int i = 0; i + 3 < L.length; i += 4) {
            float x = L[i], y = L[i + 1], r = L[i + 2], strength = L[i + 3];
            int a = Math.min(255, Math.round(255 * strength * Math.min(lv, 1.4f) * 0.55f));
            glowPaint.setShader(new RadialGradient(x, y, r,
                    new int[]{(a << 24) | 0xEAF4FF, ((a / 3) << 24) | 0xBFDCFF, 0x00BFDCFF},
                    new float[]{0f, 0.35f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, r, glowPaint);
        }
        c.restore();
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (mode == Prefs.CAR_RENDER && renderOff != null) {
            drawRender(c, w, h);
            return;
        }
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
