package br.com.gaautoeletrica.c4launcher;

/** Gerado por tools/render_farois.py: posições no render 3D, na grade de 1280×720. */
final class RenderSpec {
    private RenderSpec() {}

    /** Área do carro (toque acende/apaga os faróis). */
    static final float CAR_L = 254.0f, CAR_T = 243.3f, CAR_R = 994.0f, CAR_B = 598.2f;

    /** Cada luz: x, y, raio do brilho, força (0–1). */
    static final float[] LIGHTS = {
            624.0f, 416.8f, 121.3f, 1.00f,
            290.0f, 419.0f, 58.0f, 0.80f,
            613.0f, 496.8f, 63.3f, 0.90f,
            279.9f, 496.8f, 55.4f, 0.70f,
    };
}
