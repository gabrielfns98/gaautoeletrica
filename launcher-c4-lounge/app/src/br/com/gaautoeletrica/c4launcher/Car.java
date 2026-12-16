package br.com.gaautoeletrica.c4launcher;

/**
 * O carro escolhido pelo dono: nome, modelos e cores do render, tanque, motores e marca.
 * Um APK só para todos os carros; quem escolhe é o Prefs (car_model), na primeira vez que o
 * app abre ou no menu Visual. Os campos mudam com {@link #use(int)}.
 */
final class Car {
    private Car() {}

    static final int C4_LOUNGE = 0, ONIX = 1, HB20 = 2;
    /** Prefixo das imagens do render (menos o C4, que usa garage_render_on/off sem prefixo). */
    static final String[] IDS = {"c4", "onix", "hb20"};
    /** Nomes na escolha do carro. */
    static final String[] MODELS = {"Citroën C4 Lounge", "Chevrolet Onix e Onix Plus", "Hyundai HB20 e HB20S"};

    static int model = -1;
    /** Coisas que só existem no C4 Lounge: abertura da Citroën, faróis e personalização do render. */
    static boolean C4;
    /** Nome como aparece nos textos e em maiúsculas no topo da tela. */
    static String NAME, UPPER;
    /** Marca, nos textos sobre códigos de falha. */
    static String MAKER, MAKER_GROUP;
    /** Opções do render (cores, ou modelo + cor) e os nomes no menu. */
    static String[] KEYS, NAMES;
    /** Tamanho do carro no cartão do visual Painel (1 = como o render do C4). */
    static float CARD_ZOOM;
    /** Título da escolha e o item no menu Visual. */
    static String CHOICE_TITLE, CHOICE_ITEM;
    /** Tanque em litros para cada opção acima. */
    static double[] TANK_L;
    /** Médias de referência (km/L, uso misto) enquanto não há medição. */
    static double DEFAULT_GAS, DEFAULT_ETH;
    /** Motores que o usuário pode escolher e as cilindradas em litros. */
    static String[] ENGINES;
    static double[] ENGINE_L;
    /** Autoria das fotos do carro, quando a licença pede (null: render próprio). */
    static final String CREDITS = null;

    static { use(C4_LOUNGE); }

    private static final String[] CORES = {"branco", "prata", "cinza", "preto", "vermelho", "azul"};
    private static final String[] CORES_NOMES = {"branco", "prata", "cinza", "preto", "vermelho", "azul"};

    static void use(int m) {
        if (m < 0 || m >= IDS.length) m = C4_LOUNGE;
        if (m == model) return;
        model = m;
        C4 = m == C4_LOUNGE;
        switch (m) {
            case ONIX:
                NAME = "Onix"; UPPER = "ONIX";
                MAKER = "Chevrolet"; MAKER_GROUP = "Chevrolet/GM";
                models(new String[]{"hatch", "plus"}, new String[]{"Hatch", "Plus (sedã)"});
                CARD_ZOOM = 0.86f;
                CHOICE_TITLE = "Modelo e cor do Onix"; CHOICE_ITEM = "Modelo e cor";
                tank(44);
                DEFAULT_GAS = 12.5; DEFAULT_ETH = 8.8;
                ENGINES = new String[]{"1.0 12V (999 cm³)", "1.0 Turbo 12V (999 cm³)"};
                ENGINE_L = new double[]{0.999, 0.999};
                break;
            case HB20:
                NAME = "HB20"; UPPER = "HB20";
                MAKER = "Hyundai"; MAKER_GROUP = "Hyundai";
                models(new String[]{"hatch", "sedan"}, new String[]{"HB20", "HB20S (sedã)"});
                CARD_ZOOM = 0.86f;
                CHOICE_TITLE = "Modelo e cor do HB20"; CHOICE_ITEM = "Modelo e cor";
                tank(50);
                DEFAULT_GAS = 12.0; DEFAULT_ETH = 8.4;
                ENGINES = new String[]{"1.0 12V (998 cm³)", "1.0 Turbo 12V (998 cm³)", "1.6 16V (1591 cm³)"};
                ENGINE_L = new double[]{0.998, 0.998, 1.591};
                break;
            default:
                NAME = "C4 Lounge"; UPPER = "C4 LOUNGE";
                MAKER = "Citroën"; MAKER_GROUP = "Citroën/PSA";
                KEYS = new String[]{"preto", "prata", "grafite", "branco", "vermelho", "azul", "marrom"};
                NAMES = new String[]{"Preto", "Prata", "Cinza grafite", "Branco", "Vermelho", "Azul", "Marrom"};
                CARD_ZOOM = 1f;
                CHOICE_TITLE = "Cor do carro"; CHOICE_ITEM = "Cor do carro (render 3D)";
                tank(60);
                DEFAULT_GAS = 10.0; DEFAULT_ETH = 7.0;
                ENGINES = new String[]{"2.0 16V Flex (1997 cm³)", "1.6 THP (1598 cm³)"};
                ENGINE_L = new double[]{1.997, 1.598};
        }
    }

    /** Opções "modelo_cor" para cada modelo nas 6 cores (Onix e HB20). */
    private static void models(String[] keys, String[] names) {
        KEYS = new String[keys.length * CORES.length];
        NAMES = new String[KEYS.length];
        for (int i = 0; i < keys.length; i++) {
            for (int j = 0; j < CORES.length; j++) {
                KEYS[i * CORES.length + j] = keys[i] + "_" + CORES[j];
                NAMES[i * CORES.length + j] = names[i] + " " + CORES_NOMES[j];
            }
        }
    }

    private static void tank(double l) {
        TANK_L = new double[KEYS.length];
        java.util.Arrays.fill(TANK_L, l);
    }

    /** Nome da imagem do render da opção i (null: sem versão apagada). */
    static String renderName(int i, boolean on) {
        if (i < 0 || i >= KEYS.length) i = 0;
        String base = on ? "garage_render_on" : "garage_render_off";
        if (C4) return i == 0 ? base : base + "_" + KEYS[i];
        return on ? base + "_" + IDS[model] + "_" + KEYS[i] : null;
    }
}
