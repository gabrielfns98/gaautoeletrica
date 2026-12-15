package br.com.gaautoeletrica.c4launcher;

/**
 * Edição do APK. A de teste (padrão) tem tudo. A de venda (./build.sh venda) troca este
 * arquivo por um com MANOBRA = false: sem a tela de câmera de ré, que ainda não foi validada.
 */
final class Edition {
    static final boolean MANOBRA = true;
    private Edition() {}
}
