package br.com.gaautoeletrica.c4launcher;

/**
 * Edição do APK. A de teste (padrão) tem tudo. A de venda (./build.sh venda) troca este
 * arquivo por um com tudo false:
 * MANOBRA: sem a tela de câmera de ré, que ainda não foi validada.
 * FOTO_DO_DONO: sem a foto do carro do dono (tem a placa real); fica só o render 3D.
 * O carro (C4 Lounge, Onix, HB20...) não é mais edição: o dono escolhe no app (Car, Prefs).
 */
final class Edition {
    static final boolean MANOBRA = true;
    static final boolean FOTO_DO_DONO = true;
    private Edition() {}
}
