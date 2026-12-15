package br.com.gaautoeletrica.c4launcher;

/**
 * Perspectiva das linhas-guia da câmera de ré, num quadro de 720x480 (o tamanho da imagem
 * das câmeras analógicas). xn = lado (-1 esquerda, 1 direita, na largura do carro);
 * dist = metros atrás do para-choque.
 */
final class Guide {
    private Guide() {}

    static void project(double xn, double dist, float[] out) {
        double z = dist + 0.9, u = xn * 1.1 / z, v = 1.05 / z;
        out[0] = (float) (360 + u * 360);
        out[1] = (float) (480 * 0.40 + v * 480 * 0.47);
    }
}
