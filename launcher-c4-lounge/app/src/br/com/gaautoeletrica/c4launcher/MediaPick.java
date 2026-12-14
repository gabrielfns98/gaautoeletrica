package br.com.gaautoeletrica.c4launcher;

import java.util.List;

/**
 * Qual player o cartão de música mostra quando há vários (Deezer, Spotify, rádio da central...).
 * Java puro, testado no PC (NavTest).
 */
final class MediaPick {
    private MediaPick() {}

    static class Player {
        /** Tocando agora (ou carregando a faixa para tocar). */
        boolean playing;
        /** Quando foi visto tocando pela última vez (relógio que só anda); 0 = nunca. */
        long lastPlay;
        /** Tem nome de música para mostrar. */
        boolean hasTitle;
    }

    /**
     * 1. O que está tocando (se forem vários, o que começou por último);
     * 2. senão, o último que tocou (pausar o Deezer não troca para outro app parado);
     * 3. senão, o primeiro que tem nome de música; 4. senão, o primeiro da lista.
     * -1 se a lista está vazia.
     */
    static int choose(List<? extends Player> list) {
        int best = -1;
        for (int i = 0; i < list.size(); i++) {
            Player p = list.get(i);
            if (!p.playing) continue;
            if (best < 0 || better(p, list.get(best))) best = i;
        }
        if (best >= 0) return best;
        for (int i = 0; i < list.size(); i++) {
            Player p = list.get(i);
            if (p.lastPlay > 0 && (best < 0 || better(p, list.get(best)))) best = i;
        }
        if (best >= 0) return best;
        for (int i = 0; i < list.size(); i++) if (list.get(i).hasTitle) return i;
        return list.isEmpty() ? -1 : 0;
    }

    private static boolean better(Player a, Player b) {
        if (a.lastPlay != b.lastPlay) return a.lastPlay > b.lastPlay;
        return a.hasTitle && !b.hasTitle;
    }
}
