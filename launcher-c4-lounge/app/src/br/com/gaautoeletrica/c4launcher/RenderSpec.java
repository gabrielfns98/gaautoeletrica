package br.com.gaautoeletrica.c4launcher;

/** Gerado por tools/render_farois.py: posições no render 3D, na grade de 1280×720. */
final class RenderSpec {
    private RenderSpec() {}

    /** Área do carro (toque acende/apaga os faróis). */
    static final float CAR_L = 378.0f, CAR_T = 194.5f, CAR_R = 1218.0f, CAR_B = 596.0f;

    /** Cada luz: x, y, raio do brilho, força (0–1). */
    static final float[] LIGHTS = {
            798.0f, 390.8f, 138.2f, 1.00f,
            417.5f, 393.3f, 66.1f, 0.80f,
            785.5f, 481.9f, 72.1f, 0.90f,
            406.0f, 481.9f, 63.1f, 0.70f,
    };
}
