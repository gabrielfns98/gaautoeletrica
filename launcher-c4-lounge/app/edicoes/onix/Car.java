package br.com.gaautoeletrica.c4launcher;

/** Edição do Onix (./build.sh onix): este arquivo entra no lugar de src/.../Car.java. */
final class Car {
    private Car() {}

    static final String NAME = "Onix", UPPER = "ONIX";
    static final String MAKER = "Chevrolet", MAKER_GROUP = "Chevrolet/GM";

    /** Onix hatch e Onix Plus (sedã) da geração 2020 em diante: garage_render_on (hatch) e
     *  garage_render_on_plus. Renders 3D no mesmo estúdio e ângulo do C4 (tools/onix_render.py). */
    static final String[] KEYS = {
            "hatch", "hatch_prata", "hatch_cinza", "hatch_preto", "hatch_vermelho", "hatch_azul",
            "plus", "plus_branco", "plus_cinza", "plus_preto", "plus_vermelho", "plus_azul"};
    static final String[] NAMES = {
            "Hatch branco", "Hatch prata", "Hatch cinza", "Hatch preto", "Hatch vermelho", "Hatch azul",
            "Plus (sedã) prata", "Plus (sedã) branco", "Plus (sedã) cinza", "Plus (sedã) preto", "Plus (sedã) vermelho", "Plus (sedã) azul"};
    /** Tamanho do carro no cartão do visual Painel (1 = como o render do C4). */
    static final float CARD_ZOOM = 0.86f;
    static final String CHOICE_TITLE = "Modelo e cor do Onix", CHOICE_ITEM = "Carro";

    static final double[] TANK_L = {44, 44, 44, 44, 44, 44, 44, 44, 44, 44, 44, 44};
    static final double DEFAULT_GAS = 12.5, DEFAULT_ETH = 8.8;
    static final String[] ENGINES = {"1.0 12V (999 cm³)", "1.0 Turbo 12V (999 cm³)"};
    static final double[] ENGINE_L = {0.999, 0.999};
    /** Renders gerados para o app: não há foto de terceiros para creditar. */
    static final String CREDITS = null;
}
