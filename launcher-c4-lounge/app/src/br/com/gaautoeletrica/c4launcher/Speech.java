package br.com.gaautoeletrica.c4launcher;

/** Transforma os textos da tela em frases para falar (sem símbolos e unidades abreviadas). Java puro. */
final class Speech {
    private Speech() {}

    static String normalize(String s) {
        if (s == null) return "";
        String t = s;
        // Instruções de tela não fazem sentido faladas.
        t = t.replaceAll("\\.?\\s*Toque [^.]*", "");
        t = t.replaceAll("R\\$ ?(\\d+),(\\d\\d)", "$1 reais e $2 centavos").replace(" e 00 centavos", "");
        t = t.replaceAll("(\\d)–(\\d)", "$1 a $2");
        t = t.replace("°C", " graus").replace("km/h", "quilômetros por hora").replace("km/L", "quilômetros por litro");
        t = t.replaceAll("(\\d) ?km\\b", "$1 quilômetros").replaceAll("(\\d) ?V\\b", "$1 volts").replaceAll("(\\d) ?L\\b", "$1 litros");
        t = t.replaceAll("(\\d) ?rpm\\b", "$1 rotações por minuto");
        t = t.replace("≈ ", "cerca de ").replace("≈", "cerca de ");
        t = t.replace("/", " ou ").replace(" · ", ", ").replace("·", ",");
        t = t.replaceAll("\\s+", " ").trim();
        return t;
    }
}
