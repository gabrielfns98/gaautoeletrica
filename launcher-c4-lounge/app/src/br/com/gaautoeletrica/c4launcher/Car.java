package br.com.gaautoeletrica.c4launcher;

/**
 * O carro escolhido pelo dono: nome, modelos e cores do render, tanque, motores e marca.
 * Um APK só para todos os carros; quem escolhe é o Prefs (car_model), na primeira vez que o
 * app abre ou no menu Visual. Os campos mudam com {@link #use(int)}.
 */
final class Car {
    private Car() {}

    static final int C4_LOUNGE = 0, ONIX = 1, HB20 = 2, GOL = 3, STRADA = 4, COROLLA = 5, CIVIC = 6,
            HILUX = 7, P207 = 8, C4_HATCH_PALLAS = 9, C3 = 10, P2008 = 11, P408 = 12;
    /** Prefixo das imagens do render (menos o C4, que usa garage_render_on/off sem prefixo). */
    static final String[] IDS = {"c4", "onix", "hb20", "gol", "strada", "corolla", "civic", "hilux", "p207",
            "c4g1", "c3", "p2008", "p408"};
    /** Nomes na escolha do carro. */
    static final String[] MODELS = {"Citroën C4 Lounge", "Chevrolet Onix e Onix Plus", "Hyundai HB20 e HB20S",
            "Volkswagen Gol", "Fiat Strada", "Toyota Corolla", "Honda Civic", "Toyota Hilux", "Peugeot 207",
            "Citroën C4 Hatch e C4 Pallas", "Citroën C3", "Peugeot 2008", "Peugeot 408"};

    static int model = -1;
    /** Coisas que só existem no C4 Lounge: abertura da Citroën, faróis e personalização do render. */
    static boolean C4;
    /** Nome como aparece nos textos e em maiúsculas no topo da tela. */
    static String NAME, UPPER;
    /** Marca, nos textos sobre códigos de falha. */
    static String MAKER, MAKER_GROUP;
    /** Opções do render (cores, ou modelo + cor) e os nomes no menu. */
    static String[] KEYS, NAMES;
    /** Só a cor de cada opção (na escolha em duas etapas: primeiro o modelo, depois a cor). */
    static String[] COLORS;
    /**
     * Os modelos de um carro que tem mais de um (Onix e Onix Plus, os três C3...), na primeira
     * etapa da escolha; cada um tem as 6 cores, nesta ordem. null: um modelo só (ou o C4 Lounge,
     * que tem a escolha dele).
     */
    static String[] MODEL_NAMES;
    /**
     * C4 Lounge: as opções 0 a 6 são o 2017 em diante (as de sempre, com faróis e personalização);
     * a partir desta, o 2013 a 2016 (antes do facelift) nas 6 cores.
     */
    static final int C4_2013 = 7;
    /** Edição exclusiva: o carro do cliente vem depois das 6 cores do 2013 a 2016 (só nela). */
    static final int C4_EXCLUSIVO = C4_2013 + 6;
    /** Edição exclusiva: só os dois carros do casal, nesta ordem na escolha. */
    static final int[] EXCLUSIVO_CARROS = {C4_LOUNGE, P2008};

    /** Os carros que o dono pode escolher, na ordem do diálogo (todos, menos na edição exclusiva). */
    static int[] choices() {
        if (Edition.EXCLUSIVO) return EXCLUSIVO_CARROS;
        int[] all = new int[MODELS.length];
        for (int i = 0; i < all.length; i++) all[i] = i;
        return all;
    }

    static boolean offered(int m) {
        for (int c : choices()) if (c == m) return true;
        return false;
    }
    /** Os dois C4 Lounge, na primeira etapa da escolha (a ordem é a do diálogo). */
    static final String[] C4_MODELS = {"2013 a 2016", "2017 em diante"};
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

    private static final String[] CORES = {"branco", "prata", "cinza", "preto", "vermelho", "azul"};
    private static final String[] CORES_NOMES = {"branco", "prata", "cinza", "preto", "vermelho", "azul"};

    // depois das cores: use() já monta as opções com elas
    static { use(C4_LOUNGE); }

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
            case GOL:
                one("Gol", "GOL", "Volkswagen", "Volkswagen", "hatch", 55, 12.0, 8.4,
                        new String[]{"1.0 12V (999 cm³)", "1.6 8V (1598 cm³)"}, new double[]{0.999, 1.598});
                break;
            case STRADA:
                one("Strada", "STRADA", "Fiat", "Fiat/Stellantis", "cd", 55, 11.5, 8.0,
                        new String[]{"1.3 Firefly (1332 cm³)", "1.0 Turbo (999 cm³)", "1.4 Fire (1368 cm³)"},
                        new double[]{1.332, 0.999, 1.368});
                break;
            case COROLLA:
                one("Corolla", "COROLLA", "Toyota", "Toyota", "sedan", 60, 11.0, 7.7,
                        new String[]{"1.8 16V (1798 cm³)", "2.0 16V (1987 cm³)"}, new double[]{1.798, 1.987});
                break;
            case CIVIC:
                one("Civic", "CIVIC", "Honda", "Honda", "sedan", 50, 10.5, 7.3,
                        new String[]{"1.8 16V (1799 cm³)", "2.0 16V (1998 cm³)"}, new double[]{1.799, 1.998});
                break;
            case HILUX:
                // só flex: a conta de consumo pelo OBD vale para gasolina e etanol, não para diesel
                one("Hilux", "HILUX", "Toyota", "Toyota", "cd", 80, 8.5, 6.0,
                        new String[]{"2.7 16V Flex (2694 cm³)"}, new double[]{2.694});
                break;
            case P207:
                one("Peugeot 207", "PEUGEOT 207", "Peugeot", "Peugeot/PSA", "hatch", 50, 11.5, 8.0,
                        new String[]{"1.4 8V Flex (1360 cm³)", "1.6 16V Flex (1587 cm³)"},
                        new double[]{1.360, 1.587});
                break;
            case P2008:
                // a 1ª geração (2015 a 2023 aqui): o 1.6 aspirado e o 1.6 THP turbo
                one("Peugeot 2008", "PEUGEOT 2008", "Peugeot", "Peugeot/PSA", "suv", 55, 10.8, 7.5,
                        new String[]{"1.6 16V Flex (1587 cm³)", "1.6 THP Flex (1598 cm³)"},
                        new double[]{1.587, 1.598});
                break;
            case P408:
                // o sedã da 1ª geração (2011 a 2019 aqui): o 2.0 flex e, a partir de 2013, o 1.6 THP turbo
                one("Peugeot 408", "PEUGEOT 408", "Peugeot", "Peugeot/PSA", "sedan", 60, 10.0, 7.0,
                        new String[]{"2.0 16V Flex (1997 cm³)", "1.6 THP Flex (1598 cm³)"},
                        new double[]{1.997, 1.598});
                break;
            case C4_HATCH_PALLAS:
                // o C4 de antes do Lounge: a abertura e a personalização do render continuam só do Lounge
                NAME = "C4"; UPPER = "C4";
                MAKER = "Citroën"; MAKER_GROUP = "Citroën/PSA";
                models(new String[]{"hatch", "pallas"}, new String[]{"C4 Hatch", "C4 Pallas (sedã)"});
                CARD_ZOOM = 0.86f;
                CHOICE_TITLE = "Modelo e cor do C4"; CHOICE_ITEM = "Modelo e cor";
                tank(60);
                DEFAULT_GAS = 9.5; DEFAULT_ETH = 6.6;
                ENGINES = new String[]{"2.0 16V Flex (1997 cm³)", "1.6 16V Flex (1587 cm³)"};
                ENGINE_L = new double[]{1.997, 1.587};
                break;
            case C3:
                // as três gerações vendidas aqui; os motores de todas, na ordem em que vieram
                NAME = "C3"; UPPER = "C3";
                MAKER = "Citroën"; MAKER_GROUP = "Citroën/PSA";
                models(new String[]{"g1", "g2", "g3"},
                        new String[]{"C3 2003 a 2012", "C3 2013 a 2022", "C3 2023 em diante"});
                CARD_ZOOM = 0.86f;
                CHOICE_TITLE = "Modelo e cor do C3"; CHOICE_ITEM = "Modelo e cor";
                tank(47);
                DEFAULT_GAS = 11.5; DEFAULT_ETH = 8.0;
                ENGINES = new String[]{"1.4 8V Flex (1360 cm³)", "1.5 8V Flex (1449 cm³)", "1.6 16V Flex (1587 cm³)",
                        "1.2 PureTech (1199 cm³)", "1.0 Firefly (999 cm³)", "1.0 Turbo 200 (999 cm³)"};
                ENGINE_L = new double[]{1.360, 1.449, 1.587, 1.199, 0.999, 0.999};
                break;
            default:
                NAME = "C4 Lounge"; UPPER = "C4 LOUNGE";
                MAKER = "Citroën"; MAKER_GROUP = "Citroën/PSA";
                c4Lounge();
                CARD_ZOOM = 1f;
                CHOICE_TITLE = "Modelo e cor do C4 Lounge"; CHOICE_ITEM = "Modelo e cor";
                tank(60);
                DEFAULT_GAS = 10.0; DEFAULT_ETH = 7.0;
                ENGINES = new String[]{"2.0 16V Flex (1997 cm³)", "1.6 THP (1598 cm³)"};
                ENGINE_L = new double[]{1.997, 1.598};
        }
    }

    /** Carro com um modelo só, nas 6 cores. */
    private static void one(String name, String upper, String maker, String group, String key, double tankL,
                            double gas, double eth, String[] engines, double[] engineL) {
        NAME = name; UPPER = upper;
        MAKER = maker; MAKER_GROUP = group;
        models(new String[]{key}, new String[]{name});
        CARD_ZOOM = 0.86f;
        CHOICE_TITLE = "Cor do carro"; CHOICE_ITEM = "Cor do carro";
        tank(tankL);
        DEFAULT_GAS = gas; DEFAULT_ETH = eth;
        ENGINES = engines;
        ENGINE_L = engineL;
    }

    /** Opções "modelo_cor" para cada modelo nas 6 cores (menos o C4). */
    private static void models(String[] keys, String[] names) {
        KEYS = new String[keys.length * CORES.length];
        NAMES = new String[KEYS.length];
        COLORS = new String[KEYS.length];
        for (int i = 0; i < keys.length; i++) {
            for (int j = 0; j < CORES.length; j++) {
                KEYS[i * CORES.length + j] = keys[i] + "_" + CORES[j];
                NAMES[i * CORES.length + j] = names[i] + " " + CORES_NOMES[j];
                COLORS[i * CORES.length + j] = Character.toUpperCase(CORES_NOMES[j].charAt(0)) + CORES_NOMES[j].substring(1);
            }
        }
        MODEL_NAMES = keys.length > 1 ? names : null;
    }

    /**
     * C4 Lounge: as 7 cores do 2017 em diante (render com faróis; "preto" é o original) e depois o
     * 2013 a 2016 nas 6 cores (render pintado, como os outros carros). A ordem não muda: a cor
     * salva é o índice.
     */
    private static void c4Lounge() {
        MODEL_NAMES = null;
        String[] keys = {"preto", "prata", "grafite", "branco", "vermelho", "azul", "marrom"};
        String[] cores = {"Preto", "Prata", "Cinza grafite", "Branco", "Vermelho", "Azul", "Marrom"};
        KEYS = new String[C4_2013 + CORES.length + (Edition.EXCLUSIVO ? 1 : 0)];
        NAMES = new String[KEYS.length];
        COLORS = new String[KEYS.length];
        for (int i = 0; i < C4_2013; i++) {
            KEYS[i] = keys[i];
            COLORS[i] = cores[i];
        }
        for (int j = 0; j < CORES.length; j++) {
            KEYS[C4_2013 + j] = "c4l1_sedan_" + CORES[j];
            COLORS[C4_2013 + j] = Character.toUpperCase(CORES_NOMES[j].charAt(0)) + CORES_NOMES[j].substring(1);
        }
        if (Edition.EXCLUSIVO) {
            // preto com rodas diamantadas, as capas dos retrovisores e a frente do lip em vermelho
            KEYS[C4_EXCLUSIVO] = "c4l1_sedan_exclusivo";
            COLORS[C4_EXCLUSIVO] = "Preto com detalhes vermelhos";
        }
        for (int i = 0; i < KEYS.length; i++) {
            NAMES[i] = C4_MODELS[i < C4_2013 ? 1 : 0] + ", " + COLORS[i].toLowerCase(java.util.Locale.ROOT);
        }
    }

    /**
     * O render da opção i tem faróis para acender no toque e a personalização (cromados, rodas,
     * vidros, LED e placa): só o C4 Lounge 2017 em diante, para o qual as camadas foram feitas.
     */
    static boolean lights(int i) { return C4 && i >= 0 && i < C4_2013; }

    private static void tank(double l) {
        TANK_L = new double[KEYS.length];
        java.util.Arrays.fill(TANK_L, l);
    }

    /** Nome da imagem do render da opção i (null: sem versão apagada). */
    static String renderName(int i, boolean on) {
        if (i < 0 || i >= KEYS.length) i = 0;
        String base = on ? "garage_render_on" : "garage_render_off";
        if (C4 && i >= C4_2013) return on ? base + "_" + KEYS[i] : null;   // 2013 a 2016: sem faróis acesos
        if (C4) return i == 0 ? base : base + "_" + KEYS[i];
        return on ? base + "_" + IDS[model] + "_" + KEYS[i] : null;
    }
}
