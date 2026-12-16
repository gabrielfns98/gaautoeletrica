package br.com.gaautoeletrica.c4launcher;

/**
 * O carro desta edição do app: nome, modelos (ou cores) do render, tanque, motores e marca.
 * A edição do Onix (./build.sh onix) troca este arquivo por edicoes/onix/Car.java.
 */
final class Car {
    private Car() {}

    /** Nome como aparece nos textos e em maiúsculas no topo da tela. */
    static final String NAME = "C4 Lounge", UPPER = "C4 LOUNGE";
    /** Marca, nos textos sobre códigos de falha. */
    static final String MAKER = "Citroën", MAKER_GROUP = "Citroën/PSA";

    /**
     * Opções do render: a primeira é garage_render_on/off; as outras, garage_render_on_KEY e
     * garage_render_off_KEY. No C4 são as cores do mesmo render.
     */
    static final String[] KEYS = {"preto", "prata", "grafite", "branco", "vermelho", "azul", "marrom"};
    static final String[] NAMES = {"Preto", "Prata", "Cinza grafite", "Branco", "Vermelho", "Azul", "Marrom"};
    /** Título da escolha e o item no menu Visual. */
    /** Tamanho do carro no cartão do visual Painel (1 = como o render do C4). */
    static final float CARD_ZOOM = 1f;
    static final String CHOICE_TITLE = "Cor do carro", CHOICE_ITEM = "Cor do carro (render 3D)";

    /** Tanque em litros para cada opção acima. */
    static final double[] TANK_L = {60, 60, 60, 60, 60, 60, 60};
    /** Médias de referência (km/L, uso misto) enquanto não há medição. */
    static final double DEFAULT_GAS = 10.0, DEFAULT_ETH = 7.0;
    /** Motores que o usuário pode escolher e as cilindradas em litros. */
    static final String[] ENGINES = {"2.0 16V Flex (1997 cm³)", "1.6 THP (1598 cm³)"};
    static final double[] ENGINE_L = {1.997, 1.598};
    /** Autoria das fotos do carro, quando a licença pede (null: render próprio). */
    static final String CREDITS = null;
}
