package br.com.gaautoeletrica.c4launcher;

/**
 * Edição do APK. A de teste (padrão) tem tudo. A de venda (./build.sh venda) troca este
 * arquivo por um com tudo false:
 * MANOBRA: sem a tela de câmera de ré, que ainda não foi validada.
 * FOTO_DO_DONO: sem a foto do carro do dono (tem a placa real); fica só o render 3D.
 * O carro (C4 Lounge, Onix, HB20...) não é mais edição: o dono escolhe no app (Car, Prefs).
 * SO_C4: edição só do C4 Lounge (./build.sh c4 e c4-vertical): o carro fica fixo no C4 e o menu
 * Visual não oferece trocar de carro.
 * EXCLUSIVO: edição feita para um casal de clientes (./build.sh c4-exclusivo), só com os dois carros
 * deles (Car.EXCLUSIVO_CARROS): o C4 Lounge abre com o render do carro (app/res-exclusivo), que fica
 * como mais uma cor do C4 Lounge 2013 a 2016; o Peugeot 2008 escolhe a cor como no Car Launcher.
 */
final class Edition {
    static final boolean MANOBRA = true;
    static final boolean FOTO_DO_DONO = true;
    static final boolean SO_C4 = false;
    static final boolean EXCLUSIVO = false;
    private Edition() {}
}
