package br.com.gaautoeletrica.c4launcher;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Testa a navegação no PC: leitura das respostas reais (fixtures), textos e uma viagem simulada. */
public class NavTest {
    static int fails = 0;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "  ok  " : "  FALHOU ") + what);
        if (!ok) fails++;
    }

    static String read(String f) throws Exception {
        return new String(Files.readAllBytes(Paths.get("fixtures", f)), StandardCharsets.UTF_8);
    }

    static MediaPick.Player player(boolean playing, long lastPlay, boolean hasTitle) {
        MediaPick.Player p = new MediaPick.Player();
        p.playing = playing;
        p.lastPlay = lastPlay;
        p.hasTitle = hasTitle;
        return p;
    }

    public static void main(String[] a) throws Exception {
        System.out.println("== 15. JSON");
        Object j = Json.parse("{\"a\":[1,2.5,-3e2],\"b\":\"S\\u00e3o \\\"P\\\"\",\"c\":null,\"d\":true}");
        check(Json.list(j, "a").size() == 3 && ((Double) Json.list(j, "a").get(2)) == -300, "números e listas");
        check("São \"P\"".equals(Json.str(j, "b")), "texto com acento e aspas");
        check(Json.str(j, "c") == null && "true".equals(Json.str(j, "d")), "null e booleano");
        boolean threw = false;
        try { Json.parse("{\"a\":1,}x"); } catch (RuntimeException e) { threw = true; }
        check(threw, "JSON quebrado dá erro");

        System.out.println("== 16. Geometria e mapa");
        double[] p = Geo.decodePolyline("_p~iF~ps|U_ulLnnqC_mqNvxq`@");
        check(p.length == 6 && Math.abs(p[0] - 38.5) < 1e-9 && Math.abs(p[1] + 120.2) < 1e-9
                && Math.abs(p[4] - 43.252) < 1e-9 && Math.abs(p[5] + 126.453) < 1e-9, "polilinha do exemplo do Google");
        check((int) Geo.tileX(-47.8825, 15) == 12025 && (int) Geo.tileY(-15.7942, 15) == 17840, "bloco de Brasília no zoom 15");
        check(Math.abs(Geo.latOf(Geo.tileY(-15.7942, 17), 17) + 15.7942) < 1e-9
                && Math.abs(Geo.lonOf(Geo.tileX(-47.8825, 17), 17) + 47.8825) < 1e-9, "ida e volta lat/lon ↔ bloco");
        double d = Geo.distance(-15.7942, -47.8825, -15.8370, -47.9028);
        check(d > 5200 && d < 5400, "distância em linha reta (" + Math.round(d) + " m)");
        check(Geo.fmtDistance(347).equals("350 m") && Geo.fmtDistance(64).equals("60 m")
                && Geo.fmtDistance(1234).equals("1,2 km") && Geo.fmtDistance(15400).equals("15 km"), "distância na tela");
        check(Geo.fmtDuration(500).equals("8 min") && Geo.fmtDuration(3900).equals("1 h 05"), "tempo na tela");
        check(Nav.spokenDistance(310).equals("300 metros") && Nav.spokenDistance(1000).equals("1 quilômetro")
                && Nav.spokenDistance(1480).equals("1,5 quilômetros") && Nav.spokenDistance(12345).equals("12 quilômetros")
                && Nav.spokenDistance(42).equals("40 metros"), "distância falada");
        check(Nav.spokenDuration(500).equals("8 minutos") && Nav.spokenDuration(3600).equals("1 hora")
                && Nav.spokenDuration(3900).equals("1 hora e 5 minutos"), "tempo falado");

        System.out.println("== 17. Busca (Nominatim)");
        List<Places.Place> found = Places.parseNominatim(read("nominatim_busca.json"));
        check(found.size() == 3, "3 resultados");
        check(found.get(1).name.equals("Parque da Cidade Dona Sarah Kubitschek")
                && found.get(1).detail.contains("Brasília"), "nome e cidade: " + found.get(1).name + " — " + found.get(1).detail);
        Places.Place back = Places.Place.parse(found.get(1).serialize());
        check(back != null && back.name.equals(found.get(1).name) && back.lat == found.get(1).lat, "salvar e ler Casa/Trabalho");
        check(Places.Place.parse("lixo") == null && Places.Place.parse(null) == null, "Casa vazia");
        List<Places.Place> fuel = Places.parseNominatim(read("nominatim_postos.json"));
        Places.sortByDistance(fuel, -15.7942, -47.8825);
        check(fuel.size() == 15, "15 postos");
        boolean sorted = true;
        for (int i = 1; i < fuel.size(); i++) if (fuel.get(i).distance < fuel.get(i - 1).distance) sorted = false;
        check(sorted && fuel.get(0).distance < 2000, "postos em ordem de distância (o mais perto a " + Math.round(fuel.get(0).distance) + " m: " + fuel.get(0).name + ")");
        boolean unnamed = false;
        for (Places.Place f : fuel) if (f.name.equals("Posto")) unnamed = true;
        check(unnamed, "posto sem nome aparece como \"Posto\"");

        System.out.println("== 18. Rota (OSRM)");
        Route r = Route.parseOsrm(read("osrm_rota.json"));
        check(r.steps.size() == 15, "15 manobras");
        check(Math.abs(r.length - r.distance) / r.distance < 0.03, "linha (" + Math.round(r.length) + " m) bate com a distância (" + Math.round(r.distance) + " m)");
        check(r.steps.get(r.steps.size() - 1).along > r.length * 0.97, "última manobra no fim da linha");
        check(Math.abs(r.timeAt(r.length) - r.duration) < 1, "tempo total");
        Route.Step eor = r.steps.get(2);
        check(Nav.sentence(eor, 200.0).equals("Em 200 metros, no fim da via, vire à esquerda no Eixo W Central"), Nav.sentence(eor, 200.0));
        Route.Step merge = r.steps.get(13);
        check(Nav.sentence(merge, null).equals("Entre na Estrada Parque das Nações"), Nav.sentence(merge, null));
        Route.Step ramp = r.steps.get(6);
        check(Nav.sentence(ramp, null).equals("Pegue o acesso à direita"), Nav.sentence(ramp, null));
        check(!r.steps.get(3).significant() && r.steps.get(2).significant(), "\"novo nome\" não é manobra");
        check(r.steps.get(14).action().equals("O destino está à esquerda"), "chegada");
        check(Route.article("Rua X").equals("na") && Route.article("Eixo W Sul").equals("no")
                && Route.article("L2 Sul").equals("em") && Route.article("DF-004").equals("na")
                && Route.article("Avenida Amazonas").equals("na"), "artigo da via (na/no/em)");
        boolean err = false;
        try { Route.parseOsrm("{\"code\":\"NoRoute\",\"message\":\"x\"}"); } catch (IllegalStateException e) { err = e.getMessage().contains("caminho"); }
        check(err, "sem caminho: mensagem clara");

        Route rb = Route.parseOsrm(read("osrm_rotatoria.json"));
        Route.Step rot = new Route.Step("rotary", "right", 2, "Avenida Amazonas", 0, 0, 0, 0);
        check(Nav.sentence(rot, 150.0).equals("Em 150 metros, na rotatória, pegue a 2ª saída para Avenida Amazonas"), Nav.sentence(rot, 150.0));
        check(!rb.steps.get(3).significant(), "sair da rotatória não é aviso separado");

        System.out.println("== 19. Viagem simulada (Brasília, 40 km/h)");
        List<String> said = drive(r, 40, 0, null);
        for (String s : said) System.out.println("       » " + s);
        check(said.get(0).startsWith("Rota calculada: 7,4 quilômetros, cerca de 9 minutos"), "começa com o resumo");
        check(contains(said, "vire à esquerda no Eixo W Central"), "avisa o fim da via no Eixo W");
        check(contains(said, "Entre na Estrada Parque das Nações"), "avisa a entrada na DF-004");
        check(said.get(said.size() - 1).equals("Você chegou ao destino"), "termina com a chegada");
        check(!contains(said, "Continue"), "não fala \"continue\" à toa");
        check(!contains(said, "siga em frente em S3") && !contains(said, "Siga em frente"), "não fala \"siga em frente\" em cruzamento");
        boolean noRepeat = true;
        for (int i = 1; i < said.size(); i++) if (said.get(i).equals(said.get(i - 1))) noRepeat = false;
        check(noRepeat, "nunca repete a mesma frase em seguida");

        System.out.println("== 20. Saiu da rota");
        Nav n = new Nav(r, "Teste");
        n.update(r.pts[0], r.pts[1], 30, 10);
        n.update(r.pts[20], r.pts[21], 30, 10);
        check(!n.offRoute, "na rota");
        double offLat = r.pts[20] + 0.003; // ~330 m ao norte
        n.update(offLat, r.pts[21], 30, 10);
        n.update(offLat, r.pts[21], 30, 10);
        check(!n.offRoute, "1-2 leituras fora: espera (pode ser o GPS)");
        n.update(offLat, r.pts[21], 30, 10);
        check(n.offRoute, "3 leituras fora: recalcula");
        n.update(r.pts[22], r.pts[23], 30, 10);
        check(!n.offRoute, "voltou para a rota");

        System.out.println("== 21. GPS ruim (±15 m) e rodovia (90 km/h)");
        List<String> noisy = drive(r, 40, 15, new java.util.Random(7));
        check(noisy.get(noisy.size() - 1).equals("Você chegou ao destino") && noisy.size() < said.size() + 4,
                "com GPS oscilando chega igual (" + noisy.size() + " falas)");
        List<String> fast = drive(r, 90, 0, null);
        check(fast.get(0).startsWith("Rota calculada"), "rápido: começa com o resumo");
        check(contains(fast, "Em 1 quilômetro") || contains(fast, "Em 600 metros"), "rápido: avisa mais cedo");

        System.out.println("== 22. Endereço digitado do jeito comum");
        String c1 = Places.cleanQuery("R. Augusta, 500 - Consolação, São Paulo - SP, 01305-000");
        check(c1.equals("Rua Augusta, 500, Consolação, São Paulo"), "tira CEP e UF, abreviação por extenso: " + c1);
        String c2 = Places.cleanQuery("Av Paulista nº 1000, São Paulo/SP, Brasil");
        check(c2.equals("Avenida Paulista 1000, São Paulo"), "nº, /SP e Brasil: " + c2);
        check(Places.cleanQuery("Taguatinga Shopping").equals("Taguatinga Shopping"), "nome de lugar fica igual");
        check(Places.cleanQuery("BR-040 km 30").equals("BR-040 km 30"), "rodovia com hífen fica igual");
        check(Places.cleanQuery("Rua das Flores, 123, Centro, Goiânia - GO").equals("Rua das Flores, 123, Centro, Goiânia"),
                "Goiânia - GO");
        List<String> simp = Places.simpler("Rua das Flores, 123, Centro, Goiânia");
        check(simp.get(0).equals("Rua das Flores, 123, Goiânia") && simp.contains("Rua das Flores, Goiânia")
                && simp.contains("Rua das Flores 123, Goiânia") && simp.get(simp.size() - 1).equals("Rua das Flores"),
                "versões mais curtas: " + simp);
        check(Places.simpler("Parque da Cidade").isEmpty(), "sem vírgula, nada para encurtar");
        check(Places.simpler("Oficina da Cida, Rua das Flores 123, Maringá").contains("Rua das Flores 123, Maringá"),
                "nome do lugar + endereço: tenta só o endereço");

        System.out.println("== 23. Photon (resposta real)");
        List<Places.Place> ph = Places.parsePhoton(read("photon_augusta.json"));
        check(ph.size() >= 3, "lê os resultados (" + ph.size() + ")");
        check(ph.get(0).name.equals("Rua Augusta") && ph.get(0).detail.contains("São Paulo"), "rua: " + ph.get(0).name + " | " + ph.get(0).detail);
        check(Math.abs(ph.get(0).lat + 23.5515558) < 1e-6 && Math.abs(ph.get(0).lon + 46.6510846) < 1e-6, "coordenadas na ordem certa");
        check(ph.get(2).name.equals("Edifício Augusta Hype Living") && ph.get(2).detail.startsWith("Rua Augusta, 561"),
                "lugar com endereço: " + ph.get(2).detail);
        String foreign = "{\"features\":[{\"geometry\":{\"coordinates\":[-58.4,-34.6]},\"properties\":{\"name\":\"Av X\",\"countrycode\":\"AR\"}}]}";
        check(Places.parsePhoton(foreign).isEmpty(), "fora do Brasil fica de fora");
        Places.fillDistance(ph, -15.7942, -47.8822);
        check(ph.get(0).name.equals("Rua Augusta") && ph.get(0).distance > 800000, "distância sem mudar a ordem");

        System.out.println("== 24. Qual player o cartão de música mostra");
        List<MediaPick.Player> ps = new ArrayList<>();
        check(MediaPick.choose(ps) == -1, "sem player, nada");
        MediaPick.Player spotify = player(false, 0, true), central = player(false, 0, false), deezer = player(true, 500, true);
        ps.add(central); ps.add(spotify); ps.add(deezer);
        check(MediaPick.choose(ps) == 2, "o Deezer tocando vence o Spotify parado, mesmo sendo o último da lista");
        MediaPick.Player loading = player(true, 900, false);
        ps.add(loading);
        check(MediaPick.choose(ps) == 3, "dois tocando: o que começou por último");
        ps.remove(loading);
        deezer.playing = false; deezer.lastPlay = 800;
        spotify.lastPlay = 300;
        check(MediaPick.choose(ps) == 2, "Deezer pausado continua no cartão (foi o último a tocar)");
        List<MediaPick.Player> idle = new ArrayList<>();
        idle.add(player(false, 0, false)); idle.add(player(false, 0, true));
        check(MediaPick.choose(idle) == 1, "ninguém tocou: o que tem nome de música");

        System.out.println("== 25. Lugar compartilhado pelo Maps/Waze");
        Links.Shared ls = Links.parse("-15.7942, -47.8822");
        check(ls != null && Math.abs(ls.lat + 15.7942) < 1e-9 && Math.abs(ls.lon + 47.8822) < 1e-9, "coordenadas digitadas");
        check(Links.parse("Rua Augusta 500") == null && Links.parse("QI 5 10") == null && Links.parse("12 34") == null,
                "endereço comum continua sendo busca");
        ls = Links.parse("https://www.google.com/maps/place/Oficina+do+Z%C3%A9/@-15.80,-47.90,17z/data=!3m1!4b1!4m6!3m5!1s0x0:0x0!8m2!3d-15.8012345!4d-47.9012345!16s");
        check(ls != null && Math.abs(ls.lat + 15.8012345) < 1e-9 && Math.abs(ls.lon + 47.9012345) < 1e-9, "link longo do Maps: o ponto do lugar, não o centro da tela");
        check(ls != null && "Oficina do Zé".equals(ls.name), "nome do lugar no link: " + (ls == null ? null : ls.name));
        ls = Links.parse("Oficina Mecânica da Cida\nQNA 12 Casa 5 - Taguatinga, Brasília - DF, 72110-120\nhttps://maps.app.goo.gl/AbC123xyz");
        check(ls != null && !ls.hasPoint() && Links.isShortLink(ls.url), "link curto do Maps: precisa abrir");
        check(ls != null && "Oficina Mecânica da Cida".equals(ls.name)
                && "QNA 12 Casa 5 - Taguatinga, Brasília - DF, 72110-120".equals(ls.text), "nome e endereço do texto: " + (ls == null ? null : ls.name + " | " + ls.text));
        double[] gh = Links.geohash("ezs42");
        check(Math.abs(gh[0] - 42.60) < 0.03 && Math.abs(gh[1] + 5.60) < 0.03, "geohash (links do Waze)");
        ls = Links.parse("Vamos para Oficina X: https://waze.com/ul/h6vjbr9k2q");
        check(ls != null && ls.hasPoint() && ls.lat < -10 && ls.lat > -20 && ls.lon < -40 && ls.lon > -50 && "Oficina X".equals(ls.name),
                "texto do Waze: " + (ls == null ? null : ls.name + " " + ls.lat + "," + ls.lon));
        ls = Links.parse("https://waze.com/ul?ll=-23.55,-46.63&navigate=yes");
        check(ls != null && ls.lat == -23.55 && ls.lon == -46.63, "link do Waze com ll=");
        ls = Links.parse("geo:0,0?q=Rua+Augusta+500,+S%C3%A3o+Paulo");
        check(ls != null && !ls.hasPoint() && "Rua Augusta 500, São Paulo".equals(ls.text), "geo: com endereço: " + (ls == null ? null : ls.text));
        ls = Links.parse("geo:-15.8,-47.9?q=-15.8,-47.9(Oficina)");
        check(ls != null && ls.lat == -15.8 && ls.lon == -47.9, "geo: com ponto");
        check(!Links.isShortLink("https://www.google.com/maps/place/X") && Links.isShortLink("https://goo.gl/maps/abc"), "link curto ou não");
        ls = Links.parse("https://www.waze.com/live-map?to=ll.-23.333824%2C-51.15936");
        check(ls != null && ls.hasPoint() && Math.abs(ls.lat + 23.333824) < 1e-6 && Math.abs(ls.lon + 51.15936) < 1e-6, "Waze live-map to=ll.");
        ls = Links.parse("Use o Waze para chegar em Oficina da Cida: https://ul.waze.com/ul?venue_id=176423049.1764361565.2066546&overview=yes");
        check(ls != null && !ls.hasPoint() && Links.canOpen(ls.url) && "Oficina da Cida".equals(ls.name) && ls.raw.startsWith("Use o Waze"), "Waze venue: abre o link, nome sem o prefixo");
        Links.Shared pg = new Links.Shared();
        check(Links.pagePoint(pg, "<meta property=\"place:location:latitude\" content=\"-23.42\"><meta property=\"place:location:longitude\" content=\"-51.93\">") && pg.lat == -23.42 && pg.lon == -51.93, "página: meta latitude/longitude");
        pg = new Links.Shared();
        check(Links.pagePoint(pg, "{\"venue\":{\"lat\": -23.4201, \"lng\": -51.9333}}") && pg.lat == -23.4201 && pg.lon == -51.9333, "página: JSON lat/lng");
        pg = new Links.Shared();
        check(Links.pagePoint(pg, "{\"location\":{\"x\":-51.93,\"y\":-23.42}}") && pg.lat == -23.42 && pg.lon == -51.93, "página: JSON x/y do Waze");
        pg = new Links.Shared();
        check(!Links.pagePoint(pg, "<html>nada aqui {\"x\":1,\"y\":2}</html>") && !pg.hasPoint(), "página sem ponto");
        ls = Links.parse("Vou chegar em 16:42 às Av. Mei Mei, 1740 • 1740 Avenida Mei Mei, Paraíso. Acompanhe meu percurso no Waze: https://www.waze.com/ul?a=sd3&token=1BZK82aGYjBK4Ta3RyBgA&min_version=5.24");
        check(ls != null && ls.driving && !ls.hasPoint() && "Av. Mei Mei, 1740".equals(ls.name) && "Av. Mei Mei, 1740".equals(ls.text),
                "viagem do Waze: destino do texto (" + (ls == null ? null : ls.name + " / " + ls.text) + ")");
        ls = Links.parse("Vou chegar em 9:05 à Oficina da Cida • 12 Rua das Flores, Centro. Acompanhe meu percurso no Waze: https://www.waze.com/ul?a=sd3&token=x");
        check(ls != null && ls.driving && "Oficina da Cida".equals(ls.name) && "Oficina da Cida, 12 Rua das Flores, Centro".equals(ls.text),
                "viagem do Waze até um lugar: " + (ls == null ? null : ls.text));
        check(Places.cleanQuery("Av. Mei Mei, 1740").equals("Avenida Mei Mei, 1740")
                && Places.cleanQuery("1740 Avenida Mei Mei, Paraíso").equals("Avenida Mei Mei 1740, Paraíso"),
                "número antes da rua (Waze): " + Places.cleanQuery("1740 Avenida Mei Mei, Paraíso"));
        ls = Links.parse("Vou chegar em 16:03 ao G.A. Auto Elétrica - 40 Rua Sebastiana Tereza da Silva Montandon, Filinha Mendes. Acompanhe meu percurso no Waze: https://www.waze.com/ul?a=sd3&token=abc");
        check(ls != null && ls.driving && "G.A. Auto Elétrica".equals(ls.name)
                && "40 Rua Sebastiana Tereza da Silva Montandon, Filinha Mendes".equals(ls.addr) && ls.arriveMin == 16 * 60 + 3,
                "viagem do Waze com hífen: " + (ls == null ? null : ls.name + " / " + ls.addr + " / " + ls.arriveMin));
        List<String> tq = Places.tripQueries(ls.name, ls.addr);
        check(tq.get(0).equals("Rua Sebastiana Tereza da Silva Montandon 40, Filinha Mendes")
                && tq.contains("Rua Sebastiana Tereza da Silva Montandon 40") && tq.contains("Rua Sebastiana Tereza da Silva Montandon")
                && !tq.contains("G.A. Auto Elétrica"), "buscas da viagem: " + tq);
        Places.Place far = new Places.Place("AUTO ELÉTRICA DAMIÃO", "Edf Shcsw Qmsw 2 CJ A, Sudoeste e Octogonal", -15.8, -47.9);
        check(!Places.matches("G.A. Auto Elétrica, Rua Sebastiana Tereza da Silva Montandon 40, Filinha Mendes", far), "não aceita outra auto elétrica");
        check(Places.matches("Rua Sebastiana Tereza da Silva Montandon 40",
                new Places.Place("Rua Sebastiana Teresa da Silva Montandon", "Uberaba", -19.7, -47.9)), "aceita a rua (Tereza/Teresa)");
        check(!Places.matches("Rua Sebastiana Tereza da Silva Montandon",
                new Places.Place("Rua Sebastiana Constancia da Silva", "Santa Tereza, Parnamirim", -5.9, -35.3)), "não aceita rua parecida");
        check(Links.tripRadius(-1, 600) == 150000 && Links.tripRadius(16 * 60 + 3, 15 * 60 + 57) == 32000
                && Links.tripRadius(10, 23 * 60 + 50) == 60000 && Links.tripRadius(600, 601) == 150000, "raio pela hora de chegada");
        check(Places.tripQueries("Av. Mei Mei, 1740", "1740 Avenida Mei Mei, Paraíso").get(0).equals("Avenida Mei Mei 1740, Paraíso"), "viagem até endereço");

        // Rotas alternativas (alternatives=true): todas, a primeira é a de sempre.
        List<Route> alt = Route.parseOsrmAll(read("osrm_alternativas.json"));
        check(alt.size() == 2 && alt.get(0).distance == Route.parseOsrm(read("osrm_rota.json")).distance, "alternativas: lê as 2 rotas");
        String via0 = alt.get(0).via(alt.get(1)), via1 = alt.get(1).via(alt.get(0));
        check(!via0.isEmpty() && !via1.isEmpty() && !via0.equals(via1), "alternativas: via diferente " + via0 + " / " + via1);

        // Limite da rua (Overpass): rua de mão dupla com limite 60 e uma de mão única 40 cruzando.
        String ov = "{\"elements\":["
                + "{\"type\":\"way\",\"id\":1,\"tags\":{\"highway\":\"primary\",\"maxspeed\":\"60\"},"
                + "\"geometry\":[{\"lat\":-19.7500,\"lon\":-47.9400},{\"lat\":-19.7500,\"lon\":-47.9300}]},"
                + "{\"type\":\"way\",\"id\":2,\"tags\":{\"highway\":\"residential\",\"maxspeed\":\"40\",\"oneway\":\"yes\"},"
                + "\"geometry\":[{\"lat\":-19.7550,\"lon\":-47.9350},{\"lat\":-19.7450,\"lon\":-47.9350}]},"
                + "{\"type\":\"way\",\"id\":3,\"tags\":{\"highway\":\"trunk\",\"maxspeed:forward\":\"80\",\"maxspeed:backward\":\"70\"},"
                + "\"geometry\":[{\"lat\":-19.7600,\"lon\":-47.9400},{\"lat\":-19.7600,\"lon\":-47.9300}]},"
                + "{\"type\":\"way\",\"id\":4,\"tags\":{\"highway\":\"primary\",\"maxspeed\":\"BR:urban\"},"
                + "\"geometry\":[{\"lat\":-19.7700,\"lon\":-47.9400},{\"lat\":-19.7700,\"lon\":-47.9300}]}"
                + "]}";
        Roads rd = Roads.parse(ov);
        check(rd.ways.size() == 3, "limite: ignora rua sem número (BR:urban)");
        check(rd.limitAt(-19.75005, -47.9380, 90) == 60, "limite: indo para leste na rua de 60");
        check(rd.limitAt(-19.75005, -47.9380, 270) == 60, "limite: mão dupla, indo para oeste");
        check(rd.limitAt(-19.7480, -47.93502, 0) == 40, "limite: subindo a mão única de 40");
        check(rd.limitAt(-19.7480, -47.93502, 90) == 0, "limite: atravessando a rua (não é a do carro)");
        check(rd.limitAt(-19.7500, -47.93502, 90) == 60, "limite: no cruzamento, a rua da direção do carro");
        check(rd.limitAt(-19.7500, -47.93502, 0) == 40, "limite: no cruzamento, virando para a de 40");
        check(rd.limitAt(-19.76003, -47.9350, 90) == 80 && rd.limitAt(-19.76003, -47.9350, 270) == 70, "limite: um em cada sentido");
        check(rd.limitAt(-19.7520, -47.9380, 90) == 0, "limite: longe de qualquer rua");
        check(rd.limitAt(-19.75005, -47.9380, Double.NaN) == 60, "limite: parado, a rua mais perto");
        check(Roads.speed("60") == 60 && Roads.speed("60 mph") == 97 && Roads.speed("none") == 0
                && Roads.speed("80;60") == 80 && Roads.speed("signals") == 0, "limite: leitura do número");
        rd.lat = -19.75; rd.lon = -47.935; rd.half = 0.02;
        check(rd.covers(-19.751, -47.936) && !rd.covers(-19.761, -47.935), "limite: hora de baixar a área nova");
        check(Roads.query(-19.75, -47.935, 0.02).contains("maxspeed") && !Roads.query(-19.75, -47.935, 0.02).contains("camera"), "limite: pergunta do Overpass");

        // Busca do Google pelo Android: comércio, endereço com número e bairro.
        Places.Place ga = Places.fromAddress("G.A. Auto Elétrica", "Rua Sebastiana Tereza da Silva Montandon", "40",
                "Filinha Mendes", null, "Minas Gerais", -19.7, -47.9);
        check(ga.name.equals("G.A. Auto Elétrica") && ga.detail.equals("Rua Sebastiana Tereza da Silva Montandon, 40 · Filinha Mendes"), "google: comércio " + ga.name + " | " + ga.detail);
        Places.Place ad = Places.fromAddress("40", "Rua Sebastiana Tereza da Silva Montandon", "40", "Filinha Mendes", "Uberaba", "Minas Gerais", -19.7, -47.9);
        check(ad.name.equals("Rua Sebastiana Tereza da Silva Montandon, 40") && ad.detail.equals("Filinha Mendes · Uberaba"), "google: endereço " + ad.name + " | " + ad.detail);
        check(Places.matches("Rua Sebastiana Tereza da Silva Montandon 40, Filinha Mendes", ad), "google: endereço bate com a busca");
        Places.Place city = Places.fromAddress("Uberaba", null, null, null, "Uberaba", "Minas Gerais", -19.7, -47.9);
        check(city.name.equals("Uberaba") && city.detail.equals("Minas Gerais"), "google: cidade " + city.name + " | " + city.detail);
        check(Places.fromAddress("38082-000", "Rua X", null, null, "Uberaba", "MG", 0, 0).name.equals("Rua X"), "google: CEP não vira nome");
        // Juntar Google + mapa aberto sem repetir.
        List<Places.Place> g1 = new ArrayList<>();
        g1.add(new Places.Place("Padaria A", "", -19.70000, -47.90000));
        List<Places.Place> o1 = new ArrayList<>();
        o1.add(new Places.Place("Padaria A", "", -19.70010, -47.90010)); // 15 m: o mesmo
        o1.add(new Places.Place("Padaria B", "", -19.71000, -47.90000));
        List<Places.Place> mg = Places.merge(g1, o1, 12);
        check(mg.size() == 2 && mg.get(0).name.equals("Padaria A") && mg.get(1).name.equals("Padaria B"), "juntar sem repetir");
        check(Places.merge(null, o1, 1).size() == 1, "juntar: limite");
        // Nome de empresa que o Google do Android não acha perto: o mesmo nome em outro estado
        // não pode vir antes do que está perto do carro (Uberaba).
        List<Places.Place> mix = new ArrayList<>();
        mix.add(new Places.Place("Oficina Silva", "Porto Alegre", -30.03, -51.23));  // ~1.300 km
        mix.add(new Places.Place("Oficina Silva", "Uberlândia", -18.92, -48.28));    // ~95 km
        mix.add(new Places.Place("Oficina Silva", "Centro, Uberaba", -19.75, -47.93)); // ~6 km
        mix.add(new Places.Place("Rua Silva", "Uberaba", -19.70, -47.91));            // ~1 km
        Places.fillDistance(mix, -19.7472, -47.9381);
        List<Places.Place> nf = Places.nearFirst(mix, Places.NEAR_M);
        check(nf.get(0).detail.equals("Centro, Uberaba") && nf.get(1).name.equals("Rua Silva")
                && nf.get(2).detail.equals("Uberlândia") && nf.get(3).detail.equals("Porto Alegre"),
                "busca: perto primeiro (na ordem que veio), longe depois pela distância");
        check(Places.countNear(nf, Places.NEAR_M) == 2, "busca: dois perto");
        List<Places.Place> farOnly = Places.nearFirst(new ArrayList<>(mix.subList(0, 2)), Places.NEAR_M);
        check(Places.countNear(farOnly, Places.NEAR_M) == 0 && farOnly.get(0).detail.equals("Uberlândia"),
                "busca: nada perto");
        List<Places.Place> noGps = new ArrayList<>();
        noGps.add(new Places.Place("Padaria", "", -19.7, -47.9));
        check(Places.countNear(Places.nearFirst(noGps, Places.NEAR_M), Places.NEAR_M) == 1, "busca: sem GPS conta como perto");
        // Nome de empresa x endereço (decide se o Google Maps/Waze aparece em cima).
        String[] firms = {"Oficina da Neide", "padaria pão quente", "Auto Elétrica", "Bradesco", "Brasil Auto Peças",
                "Ruas e Cia"};
        for (String f : firms) check(!Places.looksLikeAddress(f), "empresa: " + f);
        String[] addrs = {"Rua das Flores 40", "Av. Leopoldino de Oliveira", "avenida santos dumont", "R. Tristão de Castro",
                "38082-000", "BR-050", "MG-427 km 5", "Praça Rui Barbosa", "Alameda Ipê, 12", "Posto 10"};
        for (String ad2 : addrs) check(Places.looksLikeAddress(ad2), "endereço: " + ad2);
        // CEP.
        check("38082000".equals(Places.cep("38082-000")) && "38082000".equals(Places.cep("rua x 40 38082000"))
                && Places.cep("(34) 99999-0000") == null && Places.cep("123.456.789-00") == null, "CEP: acha só CEP");
        String via = "{\"cep\":\"38082-000\",\"logradouro\":\"Rua das Flores\",\"bairro\":\"Centro\",\"localidade\":\"Uberaba\",\"uf\":\"MG\"}";
        check("Rua das Flores 40, Centro, Uberaba - MG".equals(Places.fromViaCep(via, "38082-000, 40")), "ViaCEP com número: " + Places.fromViaCep(via, "38082-000, 40"));
        check("Rua das Flores, Centro, Uberaba - MG".equals(Places.fromViaCep(via, "38082-000")), "ViaCEP sem número");
        check(Places.fromViaCep("{\"erro\": true}", "00000-000") == null, "ViaCEP: CEP que não existe");
        check("Uberaba - MG".equals(Places.fromViaCep("{\"logradouro\":\"\",\"bairro\":\"\",\"localidade\":\"Uberaba\",\"uf\":\"MG\"}", "38000000")), "ViaCEP: CEP da cidade");
        ls = Links.parse("Oficina X: https://waze.com/ul/h6vjbr9k2q");
        check(ls != null && !ls.driving, "link de lugar não é viagem");
        check(Links.canOpen("https://waze.com/ul/abc") && !Links.canOpen("geo:1,2") && !Links.canOpen(null), "canOpen");

        placeBase();
        addresses();

        System.out.println(fails == 0 ? "\nNAVEGAÇÃO OK" : "\n" + fails + " FALHA(S)");
        if (fails > 0) System.exit(1);
    }

    /** Base de lugares do launcher, com os arquivos de verdade (lugares/) lidos como file://. */
    static void placeBase() throws Exception {
        System.out.println("== Base de lugares (empresas)");
        check(" auto eletrica acao cia 2000".equals(new String(PlaceBase.fold("Auto Elétrica  Ação & Cia. 2000"), StandardCharsets.UTF_8)),
                "dobra: sem acento, minúsculas, palavras com espaço");
        check(" sao joao d oeste".equals(new String(PlaceBase.fold("São João d'Oeste"), StandardCharsets.UTF_8)), "dobra: apóstrofo");
        java.io.File data = new java.io.File("../lugares").getCanonicalFile();
        java.io.File[] vers = data.listFiles();
        check(vers != null && vers.length == 1, "uma versão da base em lugares/");
        if (vers == null || vers.length == 0) return;
        String url = new java.io.File(vers[0], "manifesto.txt").toURI().toString();
        java.io.File tmp = Files.createTempDirectory("lugares").toFile();
        PlaceBase pb = new PlaceBase(tmp, url);
        PlaceBase.Manifest m = pb.manifest(false);
        check(m != null && m.regions.length > 500 && m.cities.length > 3000 && m.category("Posto de combustível") > 0,
                "manifesto: regiões, cidades e categorias");
        if (m == null) return;
        check(m.base.endsWith(vers[0].getName() + "/"), "manifesto: pasta da versão");
        double ula = -19.7476, ulo = -47.9318; // centro de Uberaba
        long t0 = System.currentTimeMillis();
        PlaceBase.Result r = pb.search("Santana Pneus", ula, ulo);
        long ms = System.currentTimeMillis() - t0;
        check(!r.places.isEmpty() && r.places.get(0).name.equals("Santana Pneus Auto Center") && r.places.get(0).base
                        && r.places.get(0).strong && r.places.get(0).distance < 5000,
                "empresa pelo nome: " + (r.places.isEmpty() ? "nada" : r.places.get(0).name + " · " + r.places.get(0).detail)
                        + " (" + ms + " ms, baixando a região)");
        check(r.places.get(0).detail.startsWith("Pneus e borracharia · ") && r.places.get(0).detail.endsWith("Uberaba"),
                "empresa: tipo · endereço · cidade (" + r.places.get(0).detail + ")");
        t0 = System.currentTimeMillis();
        r = pb.search("status studio automotivo", ula, ulo);
        check(!r.places.isEmpty() && r.places.get(0).name.equals("Status Studio Automotivo"),
                "outra empresa (" + (System.currentTimeMillis() - t0) + " ms, já baixada)");
        r = pb.search("santanna pneus", ula, ulo);
        check(!r.places.isEmpty() && r.places.get(0).name.equals("Santana Pneus Auto Center"), "uma letra errada");
        r = pb.search("pneus santana", ula, ulo);
        check(!r.places.isEmpty() && r.places.get(0).name.equals("Santana Pneus Auto Center"),
                "\"santana\" no fim não vira a cidade de Santana (AP): " + (r.places.isEmpty() ? "nada" : r.places.get(0).detail));
        r = pb.search("borracharia", ula, ulo);
        boolean tires = r.places.size() >= 5;
        for (int i = 0; i < Math.min(5, r.places.size()); i++) {
            Places.Place p = r.places.get(i);
            tires &= p.detail.startsWith("Pneus e borracharia") || p.name.toLowerCase().contains("borrachar");
        }
        check(tires && r.places.get(0).distance < 4000, "por tipo: borracharias (" + r.places.size() + ", a 1ª a "
                + Math.round(r.places.get(0).distance) + " m)");
        r = pb.search("posto mais perto", ula, ulo);
        boolean sorted = r.places.size() >= 5;
        for (int i = 1; i < Math.min(6, r.places.size()); i++) sorted &= r.places.get(i).distance >= r.places.get(i - 1).distance - 1500;
        check(!r.places.isEmpty() && r.places.get(0).detail.startsWith("Posto de combustível") && sorted,
                "\"posto mais perto\": postos de combustível, os de perto primeiro (" + r.places.get(0).name + ")");
        r = pb.search("pizzaria franca", ula, ulo);
        boolean franca = !r.places.isEmpty();
        for (Places.Place p : r.places) franca &= p.target && p.detail.contains("Franca - SP") && p.distance > 80000;
        check(franca && "Franca - SP".equals(r.city), "cidade digitada: pizzarias em Franca (" + r.places.size() + ", "
                + (r.places.isEmpty() ? "" : r.places.get(0).name) + ")");
        check(Places.countNear(Places.nearFirst(r.places, Places.NEAR_M), Places.NEAR_M) == r.places.size(),
                "cidade digitada: conta como perto (número e pino no mapa)");
        r = pb.search("drogasil", -23.5614, -46.6559); // Av. Paulista
        boolean dro = r.places.size() >= 5;
        for (Places.Place p : r.places) dro &= p.name.toLowerCase().contains("drogasil");
        check(dro && r.places.get(0).distance < 2000, "São Paulo: Drogasil perto da Paulista (" + r.places.size() + ")");
        List<Places.Place> fuel = pb.nearestOf("Posto de combustível", ula, ulo, 15, 9);
        boolean fs = fuel.size() >= 3;
        for (int i = 1; i < fuel.size(); i++) fs &= fuel.get(i).distance >= fuel.get(i - 1).distance - 1;
        check(fs, "postos em volta, do mais perto ao mais longe (" + fuel.size() + ")");
        PlaceBase.Query q = PlaceBase.query("posto mais perto", m, ula, ulo);
        check(q.tokens.length == 1 && q.category && q.city == null, "\"posto mais perto\" = só \"posto\", por tipo");
        q = PlaceBase.query("Oficina do Zé em Uberlândia - MG", m, ula, ulo);
        check(q.city != null && q.city.name.equals("Uberlândia") && q.what.tokens.length == 2, "cidade e estado no fim");
        q = PlaceBase.query("lava jato", m, ula, ulo);
        check(q.category, "\"lava jato\" é tipo");
        // Sem internet e sem nada baixado: não quebra, só não acha.
        PlaceBase off = new PlaceBase(Files.createTempDirectory("vazio").toFile(), "file:///nao/existe/manifesto.txt");
        PlaceBase.Result none = off.search("padaria", ula, ulo);
        check(none.places.isEmpty() && !none.ready, "sem a base: busca segue sem ela");
        // Juntar com a internet: os da base que batem certinho primeiro.
        List<Places.Place> online = new ArrayList<>();
        online.add(new Places.Place("Santana Pneus", "Joinville", -26.3, -48.8));
        online.add(new Places.Place("Rua Santana", "Uberaba", -19.76, -47.93));
        List<Places.Place> local = new ArrayList<>(pb.search("santana pneus", ula, ulo).places);
        List<Places.Place> mixed = Places.mergeLocal(local, online, "santana pneus", true);
        check(mixed.get(0).base && mixed.get(0).name.equals("Santana Pneus Auto Center"), "junta: a base primeiro para empresa");
        mixed = Places.mergeLocal(local, online, "Rua Santana 40", false);
        check(!mixed.get(0).base, "junta: endereço vem da internet primeiro");
        // Região estragada no aparelho (mesmo tamanho, conteúdo errado): apaga e não quebra.
        java.io.File[] got = new java.io.File(tmp, vers[0].getName()).listFiles();
        check(got != null && got.length > 0, "regiões guardadas no aparelho (" + (got == null ? 0 : got.length) + ")");
        PlaceBase fresh = new PlaceBase(tmp, url);
        if (got != null && got.length > 0) {
            byte[] junk = new byte[(int) got[0].length()];
            java.util.Arrays.fill(junk, (byte) 7);
            Files.write(got[0].toPath(), junk);
            PlaceBase.Manifest fm = fresh.manifest(false);
            for (PlaceBase.Region reg : fm.regions) {
                if ((reg.name + ".lug").equals(got[0].getName())) check(fresh.leaf(fm, reg) == null && !got[0].exists(), "região estragada é apagada");
            }
        }
    }

    static String str(byte[] b) {
        return b == null ? null : new String(b, StandardCharsets.UTF_8).trim();
    }

    static String words(Streets.Query q) {
        StringBuilder sb = new StringBuilder();
        for (byte[] w : q.words) sb.append(sb.length() > 0 ? "+" : "").append(str(w));
        return sb.toString();
    }

    static String show(PlaceBase.Result r) {
        if (r.places.isEmpty()) return "nada";
        Places.Place p = r.places.get(0);
        return p.name + " · " + p.detail + (p.strong ? " (certo)" : "") + String.format(java.util.Locale.US, " %.5f,%.5f", p.lat, p.lon);
    }

    static boolean at(PlaceBase.Result r, String name, double lat, double lon, double meters) {
        if (r.places.isEmpty()) return false;
        Places.Place p = r.places.get(0);
        return p.name.equals(name) && p.addr && Geo.distance(p.lat, p.lon, lat, lon) < meters;
    }

    /** Endereços (rua e número) na base do IBGE, com os arquivos de verdade (lugares/<versão>/e/). */
    static void addresses() throws Exception {
        System.out.println("== Base de endereços (IBGE): o que se digitou");
        Streets.Query q = Streets.query("Rua 7");
        check(q != null && q.number == -1 && words(q).equals("7") && " rua".equals(new String(q.type, StandardCharsets.UTF_8)),
                "\"Rua 7\": o 7 é o nome da rua, não o número");
        q = Streets.query("Avenida 7 de Setembro 100");
        check(q != null && q.number == 100 && words(q).equals("7+setembro"), "\"Avenida 7 de Setembro 100\": número 100 (" + (q == null ? null : words(q)) + ")");
        q = Streets.query("Rua Sete de Setembro");
        check(q != null && q.number == -1 && words(q).equals("7+setembro"), "\"Sete de Setembro\" = \"7 de Setembro\"");
        q = Streets.query("Rua XV de Novembro, 200, Curitiba");
        check(q != null && q.number == 200 && words(q).equals("15+novembro") && q.rest.equals("Curitiba"), "XV = 15, cidade depois do número");
        q = Streets.query("Rodovia BR 050");
        check(q != null && q.number == -1, "\"BR 050\" não é número de casa");
        q = Streets.query("Rua Artur Machado, 500, Centro, Uberaba - MG");
        check(q != null && q.number == 500 && q.rest.equals("Centro, Uberaba") && words(q).equals("artur+machado"),
                "rua, número, bairro e cidade com vírgula (" + (q == null ? null : q.rest) + ")");
        q = Streets.query("R. Dr. Fulano de Tal nº 120 - Centro");
        check(q != null && q.number == 120 && words(q).equals("doutor+fulano+tal") && q.rest.equals("Centro"),
                "\"R. Dr.\" e \"nº\": " + (q == null ? null : words(q) + " | " + q.rest));
        q = Streets.query("Avenida Leopoldino de Oliveira 3500 Uberaba");
        check(q != null && q.number == 3500 && q.rest.equals("Uberaba"), "número no meio: o resto é a cidade");
        check(Streets.number("sete").equals("7") && Streets.number("xv").equals("15") && Streets.number("ix").equals("9")
                        && Streets.number("primeiro").equals("1") && Streets.number("civil").equals("civil") && Streets.number("i").equals("i"),
                "números por extenso e romanos");

        System.out.println("== Base de endereços (IBGE): busca");
        java.io.File data = new java.io.File("../lugares").getCanonicalFile();
        java.io.File[] vers = data.listFiles();
        if (vers == null || vers.length == 0) return;
        String url = new java.io.File(vers[0], "manifesto.txt").toURI().toString();
        java.io.File tmp = Files.createTempDirectory("enderecos").toFile();
        PlaceBase pb = new PlaceBase(tmp, url);
        PlaceBase.Manifest m = pb.manifest(false);
        int with = 0;
        for (PlaceBase.Region reg : m.regions) if (reg.abytes > 0) with++;
        check(m.hasAddresses && m.addrCredit != null && m.addrCredit.contains("IBGE") && with > 800,
                "manifesto: endereços do IBGE em " + with + " regiões");
        double ula = -19.7472, ulo = -47.9319; // centro de Uberaba
        long t0 = System.currentTimeMillis();
        PlaceBase.Result r = pb.searchAddress("Rua Artur Machado, 500", ula, ulo);
        long ms = System.currentTimeMillis() - t0;
        check(at(r, "Rua Artur Machado, 500", -19.74597, -47.93308, 30) && r.places.get(0).strong
                        && r.places.get(0).detail.equals("Uberaba"),
                "a casa, não o meio da rua: " + show(r) + " (" + ms + " ms, baixando)");
        double[] p500 = {r.places.get(0).lat, r.places.get(0).lon};
        r = pb.searchAddress("Rua Artur Machado, 520", ula, ulo);
        check(!r.places.isEmpty() && r.places.get(0).strong && Geo.distance(p500[0], p500[1], r.places.get(0).lat, r.places.get(0).lon) < 60,
                "número vizinho fica do lado (" + (r.places.isEmpty() ? "-" : Math.round(Geo.distance(p500[0], p500[1], r.places.get(0).lat, r.places.get(0).lon)) + " m") + ")");
        r = pb.searchAddress("Rua Artur Machado, 90000", ula, ulo);
        check(!r.places.isEmpty() && !r.places.get(0).strong && r.places.get(0).detail.contains("número aproximado"),
                "número que não existe: avisa que é aproximado (" + show(r) + ")");
        r = pb.searchAddress("Rua Artur Machado", ula, ulo);
        check(!r.places.isEmpty() && r.places.get(0).name.equals("Rua Artur Machado") && r.places.get(0).distance < 500,
                "sem número: o ponto da rua mais perto do carro");
        r = pb.searchAddress("Rua Artur Machado 500 Uberaba", ula, ulo);
        check(at(r, "Rua Artur Machado, 500", -19.74597, -47.93308, 30), "cidade no fim (sem vírgula): " + show(r));
        r = pb.searchAddress("R. Major Eustáquio 1200", ula, ulo);
        check(r.places.size() >= 1 && r.places.get(0).name.equals("Rua Major Eustáquio, 1200") && r.places.get(0).strong
                && r.places.get(0).detail.equals("Uberaba"), "\"R.\" e acento: " + show(r));
        r = pb.searchAddress("Av Santos Dumont 2000", ula, ulo);
        check(!r.places.isEmpty() && r.places.get(0).strong && r.places.get(0).detail.equals("Uberaba") && r.places.get(0).distance < 5000,
                "\"Santos Dumont\": a de Uberaba, não Dumont (SP) nem Barretos: " + show(r));
        r = pb.searchAddress("Rua Manoel Borges 300", ula, ulo);
        check(!r.places.isEmpty() && r.places.get(0).name.equals("Rua Coronel Manoel Borges, 300") && r.places.get(0).strong,
                "sem o título: acha a \"Rua Coronel Manoel Borges\"");
        r = pb.searchAddress("Avenida 7 de Setembro 100", ula, ulo);
        check(!r.places.isEmpty() && r.places.get(0).name.equals("Rua Sete de Setembro, 100") && r.places.get(0).distance < 1000,
                "\"7 de Setembro\" acha \"Sete de Setembro\" perto: " + show(r));
        r = pb.searchAddress("Rua Augusta 500, São Paulo", ula, ulo);
        check(at(r, "Rua Augusta, 500", -23.55148, -46.65080, 100) && r.places.get(0).strong && r.places.get(0).target
                        && "São Paulo - SP".equals(r.city) && r.places.get(0).detail.equals("São Paulo - SP"),
                "cidade digitada longe do carro: " + show(r));
        r = pb.searchAddress("Avenida Paulista 1000 São Paulo", ula, ulo);
        check(!r.places.isEmpty() && r.places.get(0).name.equals("Avenida Paulista, 1000") && r.places.get(0).strong
                && r.places.get(0).lat < -23.5 && r.places.get(0).lat > -23.6, "\"Avenida Paulista 1000 São Paulo\": " + show(r));
        double spla = -23.5614, splo = -46.6559; // carro na Av. Paulista
        r = pb.searchAddress("Rua Artur Machado Uberaba", spla, splo);
        check(at(r, "Rua Artur Machado", -19.7464, -47.9334, 2000) && r.places.get(0).detail.equals("Uberaba - MG"),
                "cidade grudada no nome, carro em São Paulo: " + show(r));
        r = pb.searchAddress("Rua Voluntários da Pátria 1500, Franca", ula, ulo);
        check(r.strong == 0, "rua que não existe na cidade digitada: nada certinho (a internet busca)");
        r = pb.searchAddress("Rua 7", ula, ulo);
        check(r.places.isEmpty() || !r.places.get(0).name.matches(".*, 7$"), "\"Rua 7\" não vira o número 7");

        // Sobrenome a mais: o IBGE tem "Rua Sebastiana Tereza da Silva" (casas 70 a 90); o nome
        // completo é "... da Silva Montandon". O 40 fica um pouco antes do 70, seguindo a rua.
        double[] h70 = {-19.75763, -47.88862}, h90 = {-19.75771, -47.88847};
        for (String typed : new String[]{"Rua Sebastiana Tereza da Silva Montandon, 40", "Rua Sebastiana Teresa da Silva Montandon 40",
                "Rua Sebastiana Thereza da Silva Montandon, 40", "Sebastiana Tereza da Silva Montandon 40"}) {
            r = pb.searchAddress(typed, ula, ulo);
            Places.Place p = r.places.isEmpty() ? null : r.places.get(0);
            double d70 = p == null ? -1 : Geo.distance(p.lat, p.lon, h70[0], h70[1]);
            check(p != null && p.name.equals("Rua Sebastiana Tereza da Silva, 40") && p.strong && p.similar && p.detail.equals("Uberaba")
                            && d70 > 10 && d70 < 60 && Geo.distance(p.lat, p.lon, h90[0], h90[1]) > d70,
                    "\"" + typed + "\": " + show(r) + " (" + Math.round(d70) + " m do 70)");
        }
        r = pb.searchAddress("Rua Sebastiana Tereza da Silva, 40", ula, ulo);
        check(!r.places.isEmpty() && r.places.get(0).strong && !r.places.get(0).similar, "nome como na base: não é \"parecido\"");
        r = pb.searchAddress("Rua Luis Soares 100", ula, ulo);
        check(!r.places.isEmpty() && r.places.get(0).name.equals("Rua Luiz Soares, 100") && r.places.get(0).strong, "Luis = Luiz: " + show(r));
        r = pb.searchAddress("Rua Coronel Manoel Borges Filho 300", ula, ulo);
        check(r.strong == 0, "\"Filho\" a mais é outra rua: " + show(r));
        r = pb.searchAddress("Rua Artur Machado Silva 500", ula, ulo);
        check(r.strong == 0, "palavra a mais com só 3 palavras: não aceita (" + show(r) + ")");
        check(Streets.spell("tereza").equals("teresa") && Streets.spell("thereza").equals("teresa") && Streets.spell("luiz").equals("luis")
                        && Streets.spell("mello").equals("melo") && Streets.spell("souza").equals("sousa") && Streets.spell("ypiranga").equals("ipiranga")
                        && Streets.spell("philomena").equals("filomena") && Streets.spell("zelia").equals("zelia") && Streets.spell("1500").equals("1500"),
                "grafias: Tereza/Teresa, Luiz/Luis, Mello/Melo, Souza/Sousa, Y/I, Ph/F");
        Streets.Query sq = Streets.query("Rua Sebastiana Tereza da Silva Montandon, 40");
        boolean[] sim = new boolean[1];
        byte[][] base3 = Streets.nameWords(PlaceBase.words(PlaceBase.fold("Sebastiana Tereza da Silva")), 0);
        byte[][] base4 = Streets.nameWords(PlaceBase.words(PlaceBase.fold("Sebastiana Tereza da Silva Montandon")), 0);
        double s3 = Streets.match(sq, base3, " rua".getBytes(StandardCharsets.UTF_8), sim);
        boolean sim3 = sim[0];
        double s4 = Streets.match(sq, base4, " rua".getBytes(StandardCharsets.UTF_8), sim);
        check(s3 > 7.5 && sim3 && s4 > s3 && !sim[0], "nota: nome inteiro (" + s4 + ") acima do sem sobrenome (" + s3 + ")");
        byte[][] other = Streets.nameWords(PlaceBase.words(PlaceBase.fold("Sebastiana Tereza da Costa")), 0);
        check(Streets.match(sq, other, null) == 0, "faltou palavra dos dois lados: é outra rua");

        // Empresa com o pino longe do próprio endereço: a página da Marcelin Auto Som tem o
        // endereço "Sebastiana Teresa da silva" e o pino 2 km a oeste. Vale a rua do IBGE.
        System.out.println("== Empresa com o pino longe do endereço");
        check(Streets.streetFirst("Ipiranga, Rua São Luís, 40").equals("Rua São Luís, 40, Ipiranga")
                        && Streets.streetFirst("Rua Artur Machado, 500").equals("Rua Artur Machado, 500")
                        && Streets.streetFirst("Centro, Uberaba").equals("Centro, Uberaba")
                        && Streets.streetFirst("Edifício Geraldino - R. Artur Machado, 174").equals("R. Artur Machado, 174, Edifício Geraldino"),
                "endereço com a rua no meio: a rua vem primeiro");
        r = pb.search("marcelin auto som", ula, ulo);
        int mc = 0;
        for (Places.Place p : r.places) if (p.name.startsWith("Marcelin Auto Som")) mc++;
        Places.Place mp = r.places.isEmpty() ? null : r.places.get(0);
        double dm = mp == null ? -1 : Geo.distance(mp.lat, mp.lon, h70[0], h70[1]);
        check(mp != null && mp.name.startsWith("Marcelin Auto Som") && mp.moved && dm < 60 && mc == 1,
                "Marcelin Auto Som na Rua Sebastiana Tereza da Silva, não a 2 km (" + Math.round(dm) + " m do 70, " + mc + "x)");
        r = pb.search("escola municipal reis junior", ula, ulo);
        mp = r.places.isEmpty() ? null : r.places.get(0);
        check(mp != null && !mp.moved && Geo.distance(mp.lat, mp.lon, -19.72522, -47.93954) < 30,
                "\"Praça Santa Vitória\" não é a \"Rua Santa Vitória\": o pino fica");
        r = pb.search("reserva zebu", ula, ulo);
        boolean zebu = false;
        for (Places.Place p : r.places) zebu |= p.name.equals("Reserva Zebu") && !p.moved;
        check(zebu, "rodovia, \"km 22\": o pino fica");
        r = pb.search("santana pneus", ula, ulo);
        check(!r.places.isEmpty() && !r.places.get(0).moved, "pino já na rua do endereço: fica");
        // A Rodoviária tem o endereço antigo (Rua Professor Terra, 291) e o pino no terminal.
        r = pb.search("rodoviaria uberaba", ula, ulo);
        boolean rod = false;
        for (Places.Place p : r.places) {
            if (p.name.equals("Rodoviaria Uberaba")) rod = !p.moved && Geo.distance(p.lat, p.lon, -19.76286, -47.94553) < 30;
        }
        check(rod, "cadastro muito confiável (Rodoviária): o pino fica no terminal");

        // Manifesto antigo (sem endereços): a busca de endereço não faz nada e as empresas continuam.
        java.io.File old = Files.createTempDirectory("antigo").toFile();
        StringBuilder sb = new StringBuilder();
        for (String line : Files.readAllLines(new java.io.File(vers[0], "manifesto.txt").toPath(), StandardCharsets.UTF_8)) {
            if (line.startsWith("credito_enderecos\t")) continue;
            String[] c = line.split("\t", -1);
            if (c.length == 9) line = String.join("\t", java.util.Arrays.copyOf(c, 7));
            sb.append(line).append('\n');
        }
        Files.write(new java.io.File(old, "manifesto.txt").toPath(), sb.toString().getBytes(StandardCharsets.UTF_8));
        PlaceBase pbOld = new PlaceBase(Files.createTempDirectory("antigo-dados").toFile(), new java.io.File(old, "manifesto.txt").toURI().toString());
        PlaceBase.Manifest mo = pbOld.manifest(false);
        check(mo != null && !mo.hasAddresses && mo.regions.length == m.regions.length && pbOld.searchAddress("Rua Artur Machado, 500", ula, ulo).places.isEmpty(),
                "manifesto sem endereços: lê as regiões e não busca endereço");

        // Endereços estragados no aparelho (mesmo tamanho, conteúdo errado): apaga e não quebra.
        java.io.File[] got = new java.io.File(tmp, vers[0].getName()).listFiles((dir, name) -> name.endsWith(".end"));
        check(got != null && got.length > 0, "endereços guardados no aparelho (" + (got == null ? 0 : got.length) + " regiões)");
        if (got != null && got.length > 0) {
            byte[] junk = new byte[(int) got[0].length()];
            java.util.Arrays.fill(junk, (byte) 7);
            Files.write(got[0].toPath(), junk);
            PlaceBase fresh = new PlaceBase(tmp, url);
            PlaceBase.Manifest fm = fresh.manifest(false);
            for (PlaceBase.Region reg : fm.regions) {
                if ((reg.name + ".end").equals(got[0].getName())) {
                    check(fresh.streets(fm, reg) == null && !got[0].exists(), "endereços estragados são apagados");
                }
            }
        }
    }

    static boolean contains(List<String> l, String part) {
        for (String s : l) if (s.contains(part)) return true;
        return false;
    }

    /** Anda pela linha da rota de 5 em 5 m (GPS a cada ~1 s) e junta o que seria falado. */
    static List<String> drive(Route r, double kmh, double noise, java.util.Random rnd) {
        Nav nav = new Nav(r, "Destino");
        List<String> out = new ArrayList<>();
        double step = kmh / 3.6; // metros por leitura de 1 s
        for (double at = 0; at <= r.length + 10 && !nav.arrived; at += step) {
            double[] ll = pointAt(r, Math.min(at, r.length));
            double lat = ll[0], lon = ll[1];
            if (rnd != null) {
                lat += rnd.nextGaussian() * noise / 111000;
                lon += rnd.nextGaussian() * noise / 107000;
            }
            String s = nav.update(lat, lon, kmh, noise);
            if (s != null) out.add(s);
        }
        return out;
    }

    static double[] pointAt(Route r, double along) {
        for (int k = 1; k < r.cum.length; k++) {
            if (r.cum[k] >= along) {
                double f = (along - r.cum[k - 1]) / Math.max(1e-9, r.cum[k] - r.cum[k - 1]);
                return new double[]{r.pts[2 * k - 2] + f * (r.pts[2 * k] - r.pts[2 * k - 2]),
                        r.pts[2 * k - 1] + f * (r.pts[2 * k + 1] - r.pts[2 * k - 1])};
            }
        }
        return new double[]{r.destLat, r.destLon};
    }

    @SuppressWarnings("unused")
    static Map<String, Object> unused() { return null; }
}
