package br.com.gaautoeletrica.c4launcher;

/**
 * Edição do APK. A de teste (padrão) tem tudo. A de venda (./build.sh venda) troca este
 * arquivo por um com tudo false:
 * MANOBRA: sem a tela de câmera de ré, que ainda não foi validada.
 * FOTO_DO_DONO: sem a foto do carro do dono (tem a placa real); fica só o render 3D.
 * C4: coisas que só existem no C4 Lounge (abertura da Citroën, faróis e personalização do render).
 *     A de venda do C4 mantém; a do Onix (./build.sh onix) desliga.
 */
final class Edition {
    static final boolean MANOBRA = true;
    static final boolean FOTO_DO_DONO = true;
    static final boolean C4 = true;
    private Edition() {}
}
