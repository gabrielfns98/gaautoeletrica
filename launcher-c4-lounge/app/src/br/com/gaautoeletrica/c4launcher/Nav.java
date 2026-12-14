package br.com.gaautoeletrica.c4launcher;

/**
 * Navegação curva a curva sobre uma rota do OSRM: encaixa a posição do GPS na linha,
 * acha a próxima manobra, decide o que falar e percebe quando o carro saiu da rota.
 * Sem Android: dá para testar no PC.
 */
final class Nav {
    final Route route;
    final String destName;

    /** Estado depois do último update(). */
    double along, offset = Double.NaN, remainingM, remainingS;
    int next = -1;          // índice da próxima manobra que vale avisar
    double toNext;          // metros até ela
    boolean offRoute, arrived;
    double snapLat = Double.NaN, snapLon = Double.NaN;

    private int segment;
    private int offCount;
    private boolean started;
    private final int[] spoken; // por passo: 0 nada, 1 aviso longe, 2 aviso perto, 3 "agora"

    private final boolean rerouted;

    Nav(Route route, String destName) { this(route, destName, false); }

    Nav(Route route, String destName, boolean rerouted) {
        this.route = route;
        this.destName = destName;
        this.rerouted = rerouted;
        this.spoken = new int[route.steps.size()];
    }

    /**
     * Nova posição. Devolve a frase para falar agora (ou null).
     * accuracy em metros (0 se não se sabe), speed em km/h.
     */
    String update(double lat, double lon, double speedKmh, double accuracy) {
        if (arrived) return null;
        int n = route.pts.length / 2;
        // Procura primeiro perto de onde estava (para a frente); se ficou longe, na rota toda.
        Geo.Snap s = Geo.snap(route.pts, route.cum, lat, lon, segment - 2, segment + 80);
        if (s.offset > 35) {
            Geo.Snap all = Geo.snap(route.pts, route.cum, lat, lon, 0, n - 1);
            // Só aceita voltar para trás na rota se for bem mais perto (vias paralelas, ida e volta).
            if (all.offset + 15 < s.offset || all.along >= along) s = all;
        }
        offset = s.offset;
        double tol = Math.max(40, accuracy * 1.5);
        offCount = s.offset > tol ? offCount + 1 : 0;
        offRoute = offCount >= 3;
        if (offRoute) return null;

        segment = s.segment;
        // Não volta para trás por oscilação do GPS (só se recuou de verdade, mais de 30 m).
        if (s.along >= along || along - s.along > 30) along = s.along;
        snapLat = s.lat;
        snapLon = s.lon;
        remainingM = Math.max(0, route.length - along);
        remainingS = Math.max(0, route.timeAt(route.length) - route.timeAt(along));

        if (remainingM < 25 || Geo.distance(lat, lon, route.destLat, route.destLon) < 25) {
            arrived = true;
            next = route.steps.size() - 1;
            toNext = 0;
            return "Você chegou ao destino";
        }

        next = -1;
        for (int i = 1; i < route.steps.size(); i++) {
            Route.Step st = route.steps.get(i);
            if (st.along > along + 3 && (st.significant() || st.isArrive())) {
                next = i;
                break;
            }
        }
        if (next < 0) next = route.steps.size() - 1;
        Route.Step st = route.steps.get(next);
        toNext = Math.max(0, st.along - along);

        if (!started) {
            started = true;
            spokenUpTo(next);
            String first = rerouted ? "Rota recalculada."
                    : "Rota calculada: " + spokenDistance(remainingM) + ", cerca de " + spokenDuration(remainingS) + ".";
            // Se a primeira manobra já está perto, emenda o aviso dela.
            String now = prompt(st, speedKmh);
            return now == null ? first : first + " " + now;
        }
        return prompt(st, speedKmh);
    }

    /** Marca como já falados os avisos de passos antes de "i" (depois de recalcular, por exemplo). */
    private void spokenUpTo(int i) {
        for (int k = 0; k < i && k < spoken.length; k++) spoken[k] = 3;
    }

    private String prompt(Route.Step st, double speedKmh) {
        if (st.isArrive()) {
            if (spoken[next] < 2 && toNext <= 150) {
                spoken[next] = 2;
                return "Em " + spokenDistance(toNext) + ", " + lower(st.action());
            }
            return null;
        }
        double v = Double.isNaN(speedKmh) ? 40 : speedKmh;
        double far = v > 80 ? 1000 : v > 50 ? 600 : 400;
        double near = v > 80 ? 400 : v > 50 ? 200 : 120;
        double now = Math.max(30, v / 3.6 * 3.5); // ~3,5 s antes
        int done = spoken[next];
        if (toNext <= now && done < 3) {
            spoken[next] = 3;
            return sentence(st, null);
        }
        if (toNext <= near && toNext > now && done < 2) {
            spoken[next] = 2;
            return sentence(st, toNext);
        }
        if (toNext <= far && toNext > near * 1.6 && done < 1) {
            spoken[next] = 1;
            return sentence(st, toNext);
        }
        return null;
    }

    /** "Em 200 metros, vire à direita na Rua X" ou, sem distância, "Vire à direita na Rua X". */
    static String sentence(Route.Step st, Double meters) {
        String a = st.action();
        String road = st.onRoad();
        // "Entre na Estrada X" e "Continue na Rua X" (e não "Entre na via na Estrada X").
        if (!road.isEmpty() && (st.type.equals("merge") || st.type.equals("new name"))) {
            a = (st.type.equals("merge") ? "Entre " : "Continue ") + road;
            return meters == null ? a : "Em " + spokenDistance(meters) + ", " + lower(a);
        }
        // "Pegue o acesso à direita para a Rua X" soa melhor com "para".
        if (!road.isEmpty()) {
            boolean para = st.type.equals("on ramp") || st.type.equals("off ramp") || st.type.equals("fork")
                    || st.type.equals("roundabout") || st.type.equals("rotary");
            a = a + (para ? " para " + st.road() : " " + road);
        }
        if (meters == null) return a;
        return "Em " + spokenDistance(meters) + ", " + lower(a);
    }

    /** "300 metros", "1 quilômetro", "1,5 quilômetros". */
    static String spokenDistance(double m) {
        if (m < 950) {
            long r = m < 100 ? Math.max(10, Math.round(m / 10) * 10) : Math.round(m / 50) * 50;
            return r + " metros";
        }
        double km = Math.round(m / 100) / 10.0;
        if (km >= 10) km = Math.round(km);
        String t = km == Math.floor(km) ? String.valueOf((long) km) : String.valueOf(km).replace('.', ',');
        return t + (km == 1 ? " quilômetro" : " quilômetros");
    }

    /** "8 minutos", "1 hora e 5 minutos". */
    static String spokenDuration(double sec) {
        long min = Math.max(1, Math.round(sec / 60));
        if (min < 60) return min + (min == 1 ? " minuto" : " minutos");
        long h = min / 60, m = min % 60;
        String hs = h + (h == 1 ? " hora" : " horas");
        return m == 0 ? hs : hs + " e " + m + (m == 1 ? " minuto" : " minutos");
    }

    private static String lower(String s) {
        return s.isEmpty() ? s : Character.toLowerCase(s.charAt(0)) + s.substring(1);
    }

    /** Hora estimada de chegada, a partir de "agora" em ms. */
    long etaMillis(long nowMs) {
        return nowMs + (long) (remainingS * 1000);
    }
}
