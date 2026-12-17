package br.com.gaautoeletrica.c4launcher;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Rota calculada pelo OSRM: a linha no mapa e as manobras, com os textos em português. */
final class Route {

    /** Setas do cartão de navegação. */
    static final int ARROW_STRAIGHT = 0, ARROW_SLIGHT_RIGHT = 1, ARROW_RIGHT = 2, ARROW_SHARP_RIGHT = 3,
            ARROW_SLIGHT_LEFT = 4, ARROW_LEFT = 5, ARROW_SHARP_LEFT = 6, ARROW_UTURN = 7,
            ARROW_ROUNDABOUT = 8, ARROW_ARRIVE = 9;

    static final class Step {
        final String type, modifier, name;
        final int exit;
        final double lat, lon, distance, duration;
        double along;      // metros desde o início da rota até esta manobra
        double timeBefore; // segundos desde o início até esta manobra

        Step(String type, String modifier, int exit, String name, double lat, double lon,
             double distance, double duration) {
            this.type = type == null ? "" : type;
            this.modifier = modifier == null ? "" : modifier;
            this.exit = exit;
            this.name = name == null ? "" : name;
            this.lat = lat; this.lon = lon; this.distance = distance; this.duration = duration;
        }

        /** Manobra que vale avisar (mudar de nome ou sair da rotatória, não). */
        boolean significant() {
            switch (type) {
                case "new name":
                case "notification":
                case "exit roundabout":
                case "exit rotary":
                case "depart":
                    return false;
                case "turn":         // "vire em frente" no cruzamento: nada a fazer
                case "continue":
                case "use lane":
                    return !(modifier.isEmpty() || modifier.equals("straight"));
                default:
                    return true;
            }
        }

        boolean isArrive() { return type.equals("arrive"); }

        int arrow() {
            if (isArrive()) return ARROW_ARRIVE;
            if (type.equals("roundabout") || type.equals("rotary")) return ARROW_ROUNDABOUT;
            switch (modifier) {
                case "slight right": return ARROW_SLIGHT_RIGHT;
                case "right": return ARROW_RIGHT;
                case "sharp right": return ARROW_SHARP_RIGHT;
                case "slight left": return ARROW_SLIGHT_LEFT;
                case "left": return ARROW_LEFT;
                case "sharp left": return ARROW_SHARP_LEFT;
                case "uturn": return ARROW_UTURN;
                default: return ARROW_STRAIGHT;
            }
        }

        /** Texto curto do cartão: "Vire à direita", "Na rotatória, pegue a 2ª saída". */
        String action() {
            String side = side(modifier);
            switch (type) {
                case "arrive":
                    return side.isEmpty() ? "Você chegou ao destino" : "O destino está " + side;
                case "depart":
                    return "Siga em frente";
                case "roundabout":
                case "rotary":
                    return exit > 0 ? "Na rotatória, pegue a " + exit + "ª saída" : "Entre na rotatória";
                case "roundabout turn":
                    return side.isEmpty() ? "Na rotatória, siga em frente" : "Na rotatória, vire " + side;
                case "exit roundabout":
                case "exit rotary":
                    return "Saia da rotatória";
                case "fork":
                    return side.isEmpty() ? "Na bifurcação, siga em frente" : "Na bifurcação, mantenha-se " + side;
                case "merge":
                    return "Entre na via";
                case "on ramp":
                    return side.isEmpty() ? "Pegue o acesso" : "Pegue o acesso " + side;
                case "off ramp":
                    return side.isEmpty() ? "Pegue a saída" : "Pegue a saída " + side;
                case "end of road":
                    return side.isEmpty() ? "No fim da via, siga em frente" : "No fim da via, vire " + side;
                case "new name":
                case "notification":
                    return "Continue";
                default: // turn, continue, use lane
                    return turn(modifier);
            }
        }

        /** "na Rua X", "no Eixo W Sul", "em L2 Sul", ou "" sem nome. */
        String onRoad() {
            String n = road();
            return n.isEmpty() ? "" : article(n) + " " + n;
        }

        /** Nome da via depois da manobra. */
        String road() {
            String n = name;
            int semi = n.indexOf(';');
            if (semi > 0) n = n.substring(0, semi);
            return n.trim();
        }
    }

    final double[] pts;   // lat, lon, lat, lon...
    final double[] cum;   // metros acumulados por ponto
    final double length;  // metros pela linha desenhada
    final double distance, duration; // como o OSRM informou
    final List<Step> steps;
    final double destLat, destLon;

    private Route(double[] pts, double distance, double duration, List<Step> steps) {
        this.pts = pts;
        this.cum = Geo.cumulative(pts);
        this.length = cum.length == 0 ? 0 : cum[cum.length - 1];
        this.distance = distance;
        this.duration = duration;
        this.steps = steps;
        this.destLat = pts.length >= 2 ? pts[pts.length - 2] : Double.NaN;
        this.destLon = pts.length >= 2 ? pts[pts.length - 1] : Double.NaN;
        // A distância de cada passo é do OSRM; ajusta para bater com o comprimento da linha.
        double k = distance > 0 ? length / distance : 1, a = 0, t = 0;
        for (Step s : steps) {
            s.along = a;
            s.timeBefore = t;
            a += s.distance * k;
            t += s.duration;
        }
    }

    /** Lê a resposta do /route/v1/driving do OSRM (geometries=polyline, steps=true): a primeira rota. */
    static Route parseOsrm(String json) { return parseOsrmAll(json).get(0); }

    /** Todas as rotas da resposta (com alternatives=true vêm até 3), a mais rápida primeiro. */
    static List<Route> parseOsrmAll(String json) {
        Object root = Json.parse(json);
        String code = Json.str(root, "code");
        if (!"Ok".equals(code)) {
            String msg = Json.str(root, "message");
            throw new IllegalStateException("NoRoute".equals(code) ? "Não há caminho de carro até lá"
                    : "Rota indisponível" + (msg == null ? "" : " (" + msg + ")"));
        }
        List<Object> routes = Json.list(root, "routes");
        if (routes.isEmpty()) throw new IllegalStateException("Não há caminho de carro até lá");
        List<Route> out = new ArrayList<>();
        for (Object r : routes) {
            Route one = parseOne(r);
            if (one != null) out.add(one);
        }
        if (out.isEmpty()) throw new IllegalStateException("Rota vazia");
        return out;
    }

    private static Route parseOne(Object r) {
        String geom = Json.str(r, "geometry");
        double[] pts = geom == null ? new double[0] : Geo.decodePolyline(geom);
        List<Step> steps = new ArrayList<>();
        for (Object leg : Json.list(r, "legs")) {
            for (Object st : Json.list(leg, "steps")) {
                Map<String, Object> m = Json.obj(st, "maneuver");
                List<Object> loc = Json.list(m, "location");
                double lon = loc.size() == 2 ? (Double) loc.get(0) : Double.NaN;
                double lat = loc.size() == 2 ? (Double) loc.get(1) : Double.NaN;
                double exit = Json.num(m, "exit");
                String name = Json.str(st, "name");
                if (name == null || name.isEmpty()) name = Json.str(st, "ref");
                if ((name == null || name.isEmpty()) && Json.str(st, "rotary_name") != null) name = Json.str(st, "rotary_name");
                steps.add(new Step(Json.str(m, "type"), Json.str(m, "modifier"),
                        Double.isNaN(exit) ? 0 : (int) exit, name, lat, lon,
                        Json.num(st, "distance"), Json.num(st, "duration")));
            }
        }
        if (pts.length < 4) return null;
        return new Route(pts, Json.num(r, "distance"), Json.num(r, "duration"), steps);
    }

    /**
     * Via principal, para diferenciar as rotas: a rua onde se anda mais. Se ela for a mesma da
     * outra rota (other), a rua mais longa que a outra não usa. "" se não souber.
     */
    String via(Route other) {
        java.util.Map<String, Double> km = new java.util.HashMap<>();
        for (Step s : steps) {
            String n = s.road();
            if (n.isEmpty()) continue;
            Double v = km.get(n);
            km.put(n, (v == null ? 0 : v) + s.distance);
        }
        java.util.Set<String> skip = new java.util.HashSet<>();
        if (other != null) for (Step s : other.steps) skip.add(s.road());
        String best = "", any = "";
        double bestM = 0, anyM = 0;
        for (java.util.Map.Entry<String, Double> e : km.entrySet()) {
            if (e.getValue() > anyM) { anyM = e.getValue(); any = e.getKey(); }
            if (!skip.contains(e.getKey()) && e.getValue() > bestM) { bestM = e.getValue(); best = e.getKey(); }
        }
        return bestM >= 150 ? best : any;
    }

    /** Segundos de viagem até o ponto "along" metros da rota (interpolado no passo). */
    double timeAt(double along) {
        for (int i = steps.size() - 1; i >= 0; i--) {
            Step s = steps.get(i);
            if (along >= s.along) {
                double len = i + 1 < steps.size() ? steps.get(i + 1).along - s.along : 0;
                double f = len > 0 ? Math.min(1, (along - s.along) / len) : 0;
                return s.timeBefore + f * s.duration;
            }
        }
        return 0;
    }

    // ------------------------------------------------------------ textos

    static String side(String modifier) {
        switch (modifier) {
            case "right":
            case "slight right":
            case "sharp right":
                return "à direita";
            case "left":
            case "slight left":
            case "sharp left":
                return "à esquerda";
            default:
                return "";
        }
    }

    static String turn(String modifier) {
        switch (modifier) {
            case "right": return "Vire à direita";
            case "left": return "Vire à esquerda";
            case "slight right": return "Mantenha-se à direita";
            case "slight left": return "Mantenha-se à esquerda";
            case "sharp right": return "Vire bem à direita";
            case "sharp left": return "Vire bem à esquerda";
            case "uturn": return "Faça o retorno";
            default: return "Siga em frente";
        }
    }

    private static final String[] FEM = {"rua", "avenida", "av", "av.", "alameda", "travessa", "rodovia", "estrada",
            "via", "praça", "ladeira", "quadra", "ponte", "marginal", "viela", "rotatória", "rótula", "passagem",
            "servidão", "vicinal", "ciclovia", "saída", "entrada", "pista", "faixa", "transversal"};
    private static final String[] MASC = {"viaduto", "túnel", "tunel", "largo", "anel", "eixo", "eixão", "contorno",
            "acesso", "setor", "trevo", "elevado", "corredor", "boulevard", "bulevar", "parque", "retorno", "beco",
            "caminho", "ramal", "arco", "complexo"};

    /** "na" (Rua, Avenida, BR-040...), "no" (Eixo, Viaduto...) ou "em" (nome sem tipo). */
    static String article(String road) {
        String first = road.split("[\\s]+")[0].toLowerCase(new java.util.Locale("pt", "BR"));
        for (String f : FEM) if (first.equals(f)) return "na";
        for (String m : MASC) if (first.equals(m)) return "no";
        if (road.matches("^[A-Z]{2,3}-?\\d{2,3}.*")) return "na"; // BR-040, DF-004, SP-280
        return "em";
    }
}
