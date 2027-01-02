package br.com.gaautoeletrica.c4launcher;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Prontidão do OBD2 (0101, bytes B a D): os testes que a injeção faz sozinha enquanto o carro roda
 * (catalisador, sonda lambda, cânister...). Depois de apagar as falhas ou desligar a bateria eles
 * voltam a "não terminou" e levam alguns dias de uso para ficar prontos. Java puro.
 */
final class Ready {

    static final class Monitor {
        final String name;
        final boolean ready;

        Monitor(String name, boolean ready) {
            this.name = name;
            this.ready = ready;
        }
    }

    /** Testes contínuos (byte B: bits 0 a 2 = tem o teste; bits 4 a 6 = ainda não terminou). */
    private static final String[] CONTINUOUS = {"Falhas de combustão", "Sistema de combustível",
            "Sensores e componentes"};
    /** Byte C (tem o teste) e byte D (ainda não terminou) nos motores a gasolina/etanol. */
    private static final String[] SPARK = {"Catalisador", "Catalisador aquecido", "Cânister (vapores do tanque)",
            "Ar secundário", "Gás do ar-condicionado", "Sonda lambda", "Aquecimento da sonda lambda", "Válvula EGR"};
    /** Os mesmos bytes nos motores diesel (bit 3 do byte B ligado). */
    private static final String[] DIESEL = {"Catalisador do diesel", "Controle de NOx (Arla 32)", null,
            "Pressão do turbo", null, "Sensor dos gases do escape", "Filtro de partículas", "EGR e comando variável"};

    /** Primeiro os testes que demoram a terminar, depois os contínuos. */
    final List<Monitor> monitors;

    private Ready(List<Monitor> monitors) { this.monitors = monitors; }

    /**
     * Junta as respostas ao 0101 de todas as centrais (motor, câmbio...): um teste está pronto
     * só se todas as centrais que fazem esse teste disserem que terminou. null se nenhuma
     * resposta trouxe os 4 bytes.
     */
    static Ready parse(List<int[]> all) {
        Map<String, Boolean> slow = new LinkedHashMap<>(), cont = new LinkedHashMap<>();
        boolean any = false;
        for (int[] r : all) {
            if (r == null || r.length < 4) continue;
            any = true;
            int b = r[1], c = r[2], d = r[3];
            String[] names = (b & 0x08) != 0 ? DIESEL : SPARK;
            for (int i = 0; i < 8; i++) {
                if ((c & (1 << i)) != 0 && names[i] != null) put(slow, names[i], (d & (1 << i)) == 0);
            }
            for (int i = 0; i < 3; i++) {
                if ((b & (1 << i)) != 0) put(cont, CONTINUOUS[i], (b & (0x10 << i)) == 0);
            }
        }
        if (!any) return null;
        List<Monitor> out = new ArrayList<>();
        for (Map.Entry<String, Boolean> e : slow.entrySet()) out.add(new Monitor(e.getKey(), e.getValue()));
        for (Map.Entry<String, Boolean> e : cont.entrySet()) out.add(new Monitor(e.getKey(), e.getValue()));
        return new Ready(out);
    }

    private static void put(Map<String, Boolean> m, String name, boolean ready) {
        Boolean old = m.get(name);
        m.put(name, old == null ? ready : old && ready);
    }

    int notReady() {
        int n = 0;
        for (Monitor m : monitors) if (!m.ready) n++;
        return n;
    }

    /** "Todos os 7 testes prontos" ou "2 de 7 testes ainda não terminaram". */
    String summary() {
        int n = monitors.size(), bad = notReady();
        if (n == 0) return "O carro não informou quais testes faz";
        if (bad == 0) return n == 1 ? "O teste está pronto" : "Todos os " + n + " testes prontos";
        return bad + " de " + n + (bad == 1 ? " testes ainda não terminou" : " testes ainda não terminaram");
    }

    private static final Locale PT_BR = new Locale("pt", "BR");

    /**
     * Desde quando as falhas foram apagadas (PIDs 31, 30 e 4E; -1 = o carro não informa):
     * "1.234 km · 56 partidas a frio · 20 h de motor ligado". null se o carro não informa nada.
     */
    static String since(int km, int warmups, int minutes) {
        StringBuilder b = new StringBuilder();
        if (km >= 0) b.append(String.format(PT_BR, "%,d km", km));
        if (warmups >= 0) sep(b).append(warmups).append(warmups == 1 ? " partida a frio" : " partidas a frio");
        if (minutes >= 0) sep(b).append(minutes < 60 ? minutes + " min" : String.format(PT_BR, "%,d h", minutes / 60))
                .append(" de motor ligado");
        return b.length() == 0 ? null : b.toString();
    }

    /** Quanto rodou com a luz de injeção acesa (PIDs 21 e 4D); null se nada ou o carro não informa. */
    static String withMil(int km, int minutes) {
        StringBuilder b = new StringBuilder();
        if (km > 0) b.append(String.format(PT_BR, "%,d km", km));
        if (minutes > 0) sep(b).append(minutes < 60 ? minutes + " min" : String.format(PT_BR, "%,d h", minutes / 60));
        return b.length() == 0 ? null : b.toString();
    }

    private static StringBuilder sep(StringBuilder b) {
        return b.length() == 0 ? b : b.append(" · ");
    }
}
