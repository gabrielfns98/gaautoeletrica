package br.com.gaautoeletrica.c4launcher;

/** Gerado por tools/render_farois.py: posições no render 3D, na grade de 1280×720. */
final class RenderSpec {
    private RenderSpec() {}

    /** Área do carro (toque acende/apaga os faróis). */
    static final float CAR_L = 378.0f, CAR_T = 182.6f, CAR_R = 1218.0f, CAR_B = 595.5f;

    /** Cada luz: x, y, raio do brilho, força (0–1). */
    static final float[] LIGHTS = {
            777.5f, 373.8f, 186.7f, 1.00f,
            427.7f, 388.8f, 66.2f, 0.80f,
            784.0f, 469.1f, 57.2f, 0.90f,
            404.1f, 469.1f, 48.2f, 0.70f,
    };
}
