package br.com.gaautoeletrica.c4launcher;

/**
 * O que o dono escolhe mostrar nos dois lugares de dados da tela inicial (o da velocidade e o do
 * consumo), nos três visuais. Fora a velocidade (GPS ou OBD2) e a média na bomba, tudo vem do OBD2.
 */
final class HomeData {
    static final int SPEED = 0, AVG = 1, COOLANT = 2, VOLTS = 3, RANGE = 4;
    /** Nome na lista de escolha. */
    static final String[] NAMES = {"Velocidade", "Consumo médio", "Temperatura do motor", "Bateria", "Autonomia"};
    /** Título pequeno em cima do número (visuais Clássico e Garagem). */
    static final String[] LABELS = {"VELOCIDADE", "CONSUMO MÉDIO", "TEMP. DO MOTOR", "BATERIA", "AUTONOMIA"};
    static final String[] UNITS = {"km/h", "km/L", "°C", "V", "km"};

    private HomeData() {}
}
