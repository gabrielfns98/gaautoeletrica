package br.com.gaautoeletrica.c4launcher;

/** Edição do Onix (./build.sh onix): este arquivo entra no lugar de src/.../Car.java. */
final class Car {
    private Car() {}

    static final String NAME = "Onix", UPPER = "ONIX";
    static final String MAKER = "Chevrolet", MAKER_GROUP = "Chevrolet/GM";

    /** Cada geração tem a sua imagem: garage_render_on (a primeira) e garage_render_on_KEY. */
    static final String[] KEYS = {"g2", "g2plus", "g3", "g3plus", "g1", "g1b"};
    static final String[] NAMES = {
            "Onix 2020 a 2024 (hatch)",
            "Onix Plus 2020 a 2024 (sedã)",
            "Onix 2025 em diante (hatch)",
            "Onix Plus 2025 em diante (sedã)",
            "Onix 2013 a 2016",
            "Onix 2017 a 2019",
    };
    static final String CHOICE_TITLE = "Modelo do Onix", CHOICE_ITEM = "Modelo do carro";

    static final double[] TANK_L = {44, 44, 44, 44, 54, 54};
    static final double DEFAULT_GAS = 12.5, DEFAULT_ETH = 8.8;
    static final String[] ENGINES = {"1.0 12V (999 cm³)", "1.0 Turbo 12V (999 cm³)", "1.4 8V (1389 cm³)", "1.0 8V (999 cm³)"};
    static final double[] ENGINE_L = {0.999, 0.999, 1.389, 0.999};
}
