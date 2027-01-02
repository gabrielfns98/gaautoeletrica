package br.com.gaautoeletrica.c4launcher;

import java.net.Socket;

/** Roda o ObdEngine real contra o ELM327 simulado e confere os números. */
public class ObdEngineTest {
    static int fails = 0;
    static void check(boolean ok, String what) {
        System.out.println((ok ? "  OK   " : "  FALHA ") + what);
        if (!ok) fails++;
    }

    public static void main(String[] a) throws Exception {
        // 1) Física do combustível
        double[] gas = Fuel.props(Fuel.GASOLINE, -1), eth = Fuel.props(Fuel.ETHANOL, -1);
        System.out.printf("gasolina E27: AFR %.2f dens %.0f | etanol: AFR %.2f dens %.0f%n", gas[0], gas[1], eth[0], eth[1]);
        double air = Fuel.airFromMap(55, 2500, 30, 1.997);
        double lph = Fuel.litersPerHour(air, gas[0], gas[1], 0, 1, 1);
        System.out.printf("cruzeiro 100 km/h: ar %.1f g/s, %.2f L/h, %.1f km/L%n", air, lph, 100 / lph);
        check(100 / lph > 10 && 100 / lph < 16, "gasolina a 100 km/h entre 10 e 16 km/L");
        double lphE = Fuel.litersPerHour(air, eth[0], eth[1], 0, 1, 1);
        check(lphE / lph > 1.3 && lphE / lph < 1.5, String.format("etanol gasta ~30-50%% a mais (%.2fx)", lphE / lph));
        check(Math.abs(Fuel.calibrationRatio(44, 40) - 1.1) < 1e-9, "calibração: 44 L reais / 40 L estimados");
        check(Double.isNaN(Fuel.calibrationRatio(45, 15)), "calibração: tanque anterior não estava cheio, não mexe");
        check(Double.isNaN(Fuel.calibrationRatio(40, 3)), "calibração: estimativa pequena demais");
        check(Fuel.suspiciousCalibration(1.6) && !Fuel.suspiciousCalibration(1.1), "calibração de 160% é suspeita");
        // Pela média da bomba (km do painel nos dois tanques cheios): o caso do C4 que marcava 8,3 km/L
        // e fez 4,9 de verdade. 400 km no painel, 81,6 L na bomba; o app acompanhou 396 km e estimou 47,7 L.
        double byKm = Fuel.calibrationRatioByKm(81.6, 400, 47.7, 396);
        check(Math.abs(byKm - (81.6 / 400) / (47.7 / 396)) < 1e-9 && byKm > 1.6 && byKm < 1.8,
                String.format("calibração pela bomba corrige 8,3 → 4,9 km/L (%.2fx)", byKm));
        check(Double.isNaN(Fuel.calibrationRatio(81.6, 47.7)), "só pelos litros essa diferença não seria corrigida");
        // App desligado em parte do caminho: compara médias, não litros totais.
        double half = Fuel.calibrationRatioByKm(40, 400, 18, 240); // real 10 km/L; app 240 km com 18 L (13,3)
        check(Math.abs(half - (40 / 400.0) / (18 / 240.0)) < 1e-9, String.format("app ligado em 60%% do caminho: %.2fx", half));
        check(Double.isNaN(Fuel.calibrationRatioByKm(40, 400, 8, 120)), "app acompanhou menos da metade: não mexe");
        check(Double.isNaN(Fuel.calibrationRatioByKm(80, 400, 18, 396)), "diferença acima de 2x (digitado errado?): não mexe");
        check(Double.isNaN(Fuel.calibrationRatioByKm(5, 40, 3, 40)), "tanque curto demais: não mexe");
        check(Double.isNaN(Fuel.calibrationRatioByKm(40, Double.NaN, 30, 300)), "sem o km do painel: não usa este jeito");
        double idleAir = Fuel.airFromMap(33, 750, 45, 1.997);
        double idleLph = Fuel.litersPerHour(idleAir, gas[0], gas[1], 0, 1, 1);
        System.out.printf("marcha lenta: VE %.2f, %.2f L/h%n", Fuel.ve(33), idleLph);
        check(idleLph > 0.8 && idleLph < 1.25, String.format("marcha lenta do 2.0 perto de 1 L/h (%.2f)", idleLph));
        check(Fuel.ve(55) == Fuel.VE && Fuel.ve(20) == Fuel.VE_IDLE, "VE: 0,80 andando, 0,65 em marcha lenta");
        Accum ac = new Accum(0, Fuel.GASOLINE);
        ac.add(1800, 0, 1.0, 1);      // meia hora parado: 0,5 L
        ac.add(1800, 30, 4.0, 2);     // meia hora a 30 km/h: 15 km, 2 L
        check(Math.abs(ac.idleLiters - 0.5) < 1e-9 && Math.abs(ac.kmPerLiter() - 6.0) < 1e-9
                && Math.abs(ac.kmPerLiterMoving() - 7.5) < 1e-9, "tempo parado: média 6,0, sem ele 7,5 km/L");
        Accum ac2 = Accum.parse(ac.serialize());
        check(ac2 != null && Math.abs(ac2.idleLiters - 0.5) < 1e-9, "litros parado salvos e lidos de volta");
        check(Accum.parse("1;2;3;4;5;0;6;7;8;9;10;11;12").idleLiters == 0, "viagem salva antes da 2.9.22 abre");

        // 2) Protocolo contra o simulador
        Socket s = new Socket("127.0.0.1", Integer.parseInt(a[0]));
        // Como em algumas centrais: available() sempre 0 no Bluetooth.
        final java.io.InputStream raw = s.getInputStream();
        java.io.InputStream noAvail = new java.io.FilterInputStream(raw) {
            @Override public int available() { return 0; }
        };
        Elm elm = new Elm(noAvail, s.getOutputStream());
        final Accum trip = new Accum(System.currentTimeMillis(), Fuel.GASOLINE);
        final String[] info = {null};
        final double[] cruiseKmL = {0}, decelLph = {-1};
        final boolean[] sawCut = {false};
        final int[] falseCut = {0};
        final long[] last = {0};
        final double[] amb = {Double.NaN};
        final ObdEngine[] eng = new ObdEngine[1];
        eng[0] = new ObdEngine(elm, new ObdEngine.Params() {
            public int fuelType() { return Fuel.GASOLINE; }
            public double displacementL() { return 1.997; }
            public double calibration(int t) { return 1.0; }
        }, new ObdEngine.Listener() {
            public void onStatus(String t) { System.out.println("status: " + t); }
            public void onAdapter(String v) { System.out.println("adaptador: " + v); }
            public void onConnected(String i) { info[0] = i; System.out.println("conectado: " + i); }
            public void onDtc(Dtc.Result r) {}
            public void onReading(ObdEngine.Reading r) {
                if (last[0] != 0) trip.add((r.time - last[0]) / 1000.0, r.speed, r.litersPerHour, r.time);
                last[0] = r.time;
                if (!Double.isNaN(r.ambient)) amb[0] = r.ambient;
                if (r.speed == 100 && r.fuelStatus == 2 && r.litersPerHour > 0) cruiseKmL[0] = r.speed / r.litersPerHour;
                if (r.fuelCut) { sawCut[0] = true; decelLph[0] = r.litersPerHour; if (r.speed != 80 && r.speed != 100) falseCut[0]++; }
                System.out.printf("  v=%3.0f rpm=%5.0f map=%3.0f iat=%3.0f fs=%d L/h=%5.2f corte=%s carga=%s V=%s etanol=%s%n",
                        r.speed, r.rpm, r.map, r.iat, r.fuelStatus, r.litersPerHour, r.fuelCut,
                        Double.isNaN(r.load) ? "-" : String.format("%.0f", r.load),
                        Double.isNaN(r.volts) ? "-" : String.format("%.1f", r.volts),
                        Double.isNaN(r.ethanol) ? "-" : String.format("%.0f", r.ethanol));
            }
        });
        Thread t = new Thread(new Runnable() { public void run() {
            try { eng[0].run(); } catch (Exception e) { System.out.println("fim: " + e.getMessage()); }
        }});
        t.start();
        Thread.sleep(11000);
        eng[0].stop();
        t.join(5000);
        s.close();

        check(info[0] != null && info[0].contains("ELM327 v1.5") && info[0].contains("15765"), "identificou adaptador e protocolo: " + info[0]);
        check(!eng[0].supports(0x10) && eng[0].supports(0x0B), "detectou que não há MAF e usa MAP");
        check(eng[0].supports(0x52) && eng[0].supports(0x2F), "leu bitmaps 0120/0140 (etanol, nível)");
        check(eng[0].supports(0x46) && amb[0] == 27, "leu a temperatura de fora do carro (0146): " + amb[0] + " °C");
        check(cruiseKmL[0] > 10 && cruiseKmL[0] < 16, String.format("consumo em cruzeiro %.1f km/L", cruiseKmL[0]));
        check(sawCut[0] && decelLph[0] == 0, "detectou corte de combustível no freio-motor");
        check(falseCut[0] == 0, "nenhum corte falso fora do freio-motor (" + falseCut[0] + ")");
        System.out.printf("viagem: %.3f km, %.4f L, %.0f s, média %.1f km/L%n", trip.km, trip.liters, trip.seconds, trip.kmPerLiter());
        double expectedKm = (30.0 * 4 / 2 * 0 + (0.5 * 60 * 4) + 100 * 4 + 80 * 2) / 3600.0; // ~0.193 km
        check(Math.abs(trip.km - expectedKm) < 0.06, String.format("distância integrada %.3f km (esperado ~%.3f)", trip.km, expectedKm));

        // 3) Carro em que a busca automática de protocolo falha: tem que achar o CAN 11/500.
        if (a.length > 1) {
            ObdEngine.forgetProtocol();
            Socket s2 = new Socket("127.0.0.1", Integer.parseInt(a[1]));
            Elm elm2 = new Elm(s2.getInputStream(), s2.getOutputStream());
            final String[] info2 = {null};
            final ObdEngine e2 = new ObdEngine(elm2, new ObdEngine.Params() {
                public int fuelType() { return Fuel.GASOLINE; }
                public double displacementL() { return 1.997; }
                public double calibration(int t) { return 1.0; }
            }, new ObdEngine.Listener() {
                public void onStatus(String t) { System.out.println("status: " + t); }
                public void onAdapter(String v) {}
                public void onConnected(String i) { info2[0] = i; }
                public void onReading(ObdEngine.Reading r) {}
                public void onDtc(Dtc.Result r) {}
            });
            Thread t2 = new Thread(new Runnable() { public void run() {
                try { e2.run(); } catch (Exception e) { System.out.println("fim: " + e.getMessage()); }
            }});
            t2.start();
            for (int i = 0; i < 100 && info2[0] == null; i++) Thread.sleep(100);
            e2.stop();
            t2.join(5000);
            s2.close();
            check(info2[0] != null, "achou o protocolo 6 quando o automático falha: " + info2[0]);
        }
        // 4) Câmbio automático responde ao 0100 antes do motor (C4 Lounge AT6): tem que ler rotação.
        if (a.length > 2) {
            ObdEngine.forgetProtocol();
            Socket s3 = new Socket("127.0.0.1", Integer.parseInt(a[2]));
            Elm elm3 = new Elm(s3.getInputStream(), s3.getOutputStream());
            final int[] rpmOk = {0};
            final String[] end3 = {null};
            final boolean[] milSeen = {false};
            final Dtc.Result[] dtc = {null};
            final ObdEngine e3 = new ObdEngine(elm3, new ObdEngine.Params() {
                public int fuelType() { return Fuel.GASOLINE; }
                public double displacementL() { return 1.997; }
                public double calibration(int t) { return 1.0; }
            }, new ObdEngine.Listener() {
                public void onStatus(String t) { System.out.println("status: " + t); }
                public void onAdapter(String v) {}
                public void onConnected(String i) {}
                public void onReading(ObdEngine.Reading r) {
                    if (r.rpm > 300 && r.litersPerHour > 0) rpmOk[0]++;
                    if (r.mil && r.dtcCount == 2) milSeen[0] = true;
                }
                public void onDtc(Dtc.Result r) { synchronized (dtc) { dtc[0] = r; dtc.notifyAll(); } }
            });
            Thread t3 = new Thread(new Runnable() { public void run() {
                try { e3.run(); } catch (Exception e) { end3[0] = e.getMessage(); }
            }});
            t3.start();
            for (int i = 0; i < 60 && rpmOk[0] < 5 && end3[0] == null; i++) Thread.sleep(100);
            check(milSeen[0], "leu a luz de injeção acesa com 2 códigos (0101)");

            // Códigos de falha: motor em quadro único, câmbio em vários quadros (cabeçalhos ligados).
            e3.requestDtc();
            synchronized (dtc) { if (dtc[0] == null) dtc.wait(15000); }
            Dtc.Result got = dtc[0];
            StringBuilder codes = new StringBuilder();
            if (got != null) for (Dtc.Item it : got.items) codes.append(it.code).append('/').append(it.ecu).append(' ');
            System.out.println("códigos: " + codes);
            String cs = codes.toString();
            check(got != null && got.error == null && cs.contains("P0133/Motor") && cs.contains("P0301/Motor")
                    && cs.contains("P0700/Câmbio") && cs.contains("P0720/Câmbio") && got.items.size() == 7,
                    "leu 2 códigos do motor e 5 do câmbio (vários quadros)");
            String ft = got == null || got.freeze == null ? "" : got.freeze.text();
            System.out.println("quadro congelado: " + (got == null || got.freeze == null ? "(nada)"
                    : got.freeze.dtc + " / " + got.freeze.ecu + " · " + ft));
            check(got != null && got.freeze != null && "P0133".equals(got.freeze.dtc) && "Motor".equals(got.freeze.ecu)
                    && ft.startsWith("Rotação 2.350 rpm · Velocidade 62 km/h · Motor 88 °C · Carga 45% · Acelerador 18%")
                    && ft.contains("Injeção: normal (malha fechada)") && ft.contains("Correção curta +3%")
                    && ft.contains("Correção longa +12%") && ft.contains("Coletor 45 kPa") && ft.contains("Ar da admissão 32 °C")
                    && ft.contains("Bateria 13,9 V") && ft.contains("Lá fora 27 °C") && !ft.contains("1.000 rpm"),
                    "quadro congelado da P0133: como o motor estava, sem misturar o quadro do câmbio");
            check(got != null && got.ready != null && got.ready.monitors.size() == 8 && got.ready.notReady() == 0
                    && "Todos os 8 testes prontos".equals(got.ready.summary())
                    && "Catalisador".equals(got.ready.monitors.get(0).name)
                    && "Sensores e componentes".equals(got.ready.monitors.get(7).name),
                    "prontidão: 8 testes, todos prontos" + (got == null || got.ready == null ? "" : " (" + got.ready.summary() + ")"));
            check(got != null && got.sinceKm == 1234 && got.sinceWarmups == 56 && got.sinceMinutes == 1200
                    && got.milKm == 12 && got.milMinutes == 20
                    && "1.234 km · 56 partidas a frio · 20 h de motor ligado".equals(Ready.since(got.sinceKm, got.sinceWarmups, got.sinceMinutes))
                    && "12 km · 20 min".equals(Ready.withMil(got.milKm, got.milMinutes)),
                    "desde que apagaram: 1.234 km, 56 partidas a frio, 20 h; 12 km com a luz acesa");
            dtc[0] = null;
            e3.requestClear();
            synchronized (dtc) { if (dtc[0] == null) dtc.wait(15000); }
            check(dtc[0] != null && Boolean.TRUE.equals(dtc[0].cleared) && dtc[0].items.isEmpty(),
                    "apagou os códigos e a releitura veio vazia");
            check(dtc[0] != null && dtc[0].freeze == null && dtc[0].ready != null && dtc[0].ready.notReady() == 5
                    && "5 de 8 testes ainda não terminaram".equals(dtc[0].ready.summary())
                    && dtc[0].sinceKm == 0 && Ready.withMil(dtc[0].milKm, dtc[0].milMinutes) == null,
                    "depois de apagar: sem quadro congelado, 5 testes voltam a \"não terminou\" e 0 km desde então");
            Thread.sleep(300);
            check(end3[0] == null, "continua lendo depois de ler/apagar os códigos");
            e3.stop();
            t3.join(5000);
            s3.close();
            check(rpmOk[0] >= 5 && end3[0] == null, "com duas centrais respondendo, lê rotação e consumo do motor"
                    + (end3[0] == null ? "" : " (parou: " + end3[0] + ")"));
        }
        // 4b) Adaptador que às vezes não traz a resposta: fica o último valor bom, sem "--" nem consumo zero.
        if (a.length > 3) {
            ObdEngine.forgetProtocol();
            Socket s4 = new Socket("127.0.0.1", Integer.parseInt(a[3]));
            Elm elm4 = new Elm(s4.getInputStream(), s4.getOutputStream());
            final int[] n4 = {0}, holes = {0}, zeroLph = {0};
            final boolean[] amb4 = {false};
            final String[] end4 = {null};
            final ObdEngine e4 = new ObdEngine(elm4, new ObdEngine.Params() {
                public int fuelType() { return Fuel.GASOLINE; }
                public double displacementL() { return 1.997; }
                public double calibration(int t) { return 1.0; }
            }, new ObdEngine.Listener() {
                public void onStatus(String t) {}
                public void onAdapter(String v) {}
                public void onConnected(String i) {}
                public void onDtc(Dtc.Result r) {}
                public void onReading(ObdEngine.Reading r) {
                    if (r.ambient == 27) amb4[0] = true;
                    if (++n4[0] <= 5) return; // a temperatura só é lida a cada 5 ciclos
                    if (Double.isNaN(r.coolant) || Double.isNaN(r.map) || Double.isNaN(r.rpm)) holes[0]++;
                    if (r.fuelStatus == 2 && !(r.litersPerHour > 0)) zeroLph[0]++;
                }
            });
            Thread t4 = new Thread(new Runnable() { public void run() {
                try { e4.run(); } catch (Exception e) { end4[0] = e.getMessage(); }
            }});
            t4.start();
            for (int i = 0; i < 80 && n4[0] < 30 && end4[0] == null; i++) Thread.sleep(100);
            e4.stop();
            t4.join(5000);
            s4.close();
            check(n4[0] >= 30 && end4[0] == null && holes[0] == 0,
                    "com leituras falhando, temperatura, pressão e rotação não somem (" + n4[0] + " leituras, "
                            + holes[0] + " com buraco" + (end4[0] == null ? "" : ", parou: " + end4[0]) + ")");
            check(zeroLph[0] == 0, "e o consumo não cai para zero quando a pressão do coletor falha (" + zeroLph[0] + ")");
            check(e4.supports(0x46) && amb4[0], "carro que não anuncia a temperatura de fora mas responde: pergunta e usa");
        }
        check(ObdEngine.hold(Double.NaN, 90, 1000, 61000, 60000) == 90
                && Double.isNaN(ObdEngine.hold(Double.NaN, 90, 1000, 61001, 60000))
                && Double.isNaN(ObdEngine.hold(Double.NaN, 90, 0, 2000, 60000))
                && ObdEngine.hold(85, 90, 1000, 2000, 60000) == 85,
                "último valor bom vale pelo tempo certo e nunca passa por cima de leitura nova");
        check(new ObdEngine.CarSilent("x") instanceof java.io.IOException, "ignição desligada é um caso à parte");

        // 4c) Quedas da conexão anotadas: hora, motivo e em quanto tempo voltou.
        java.util.TimeZone spTz = java.util.TimeZone.getTimeZone("America/Sao_Paulo");
        long d0 = 1798379520000L; // 27/12/2026 10:52 em São Paulo
        String dl = Drops.add("", d0, "O adaptador parou de responder");
        dl = Drops.back(dl, d0 + 6200);
        dl = Drops.add(dl, d0 + 60000, "Conexão caiu");
        java.util.List<String> dls = Drops.lines(dl, spTz);
        check(dls.size() == 2 && dls.get(0).equals("27/12 10:53 · Conexão caiu")
                && dls.get(1).equals("27/12 10:52 · O adaptador parou de responder · voltou em 6 s"),
                "lista as quedas, a mais nova primeiro: " + dls);
        check(Drops.back(dl, d0 + 60000 + Drops.BACK_MAX_MS + 1).equals(dl), "reconectar em outra viagem não fecha a queda");
        String many = "";
        for (int i = 0; i < Drops.MAX + 5; i++) many = Drops.add(many, d0 + i * 1000L, "q" + i);
        check(Drops.count(many) == Drops.MAX && Drops.lines(many, spTz).get(0).contains("q" + (Drops.MAX + 4)),
                "guarda só as " + Drops.MAX + " últimas");
        check(Drops.count(Drops.add("", d0, "a\tb\nc")) == 1, "motivo com tab ou quebra de linha não estraga a lista");

        // 4d) Prontidão, quadro congelado e temperatura de fora (Java puro)
        java.util.List<int[]> rdy = new java.util.ArrayList<>();
        rdy.add(new int[]{0x00, 0x07, 0xE5, 0x21});     // motor: catalisador e sonda lambda não terminaram
        rdy.add(new int[]{0x00, 0x04, 0x00, 0x00});     // câmbio: só "componentes", pronto
        Ready rd = Ready.parse(rdy);
        StringBuilder rn = new StringBuilder();
        for (Ready.Monitor m : rd.monitors) rn.append(m.name).append(m.ready ? "=ok " : "=não ");
        check(rd.notReady() == 2 && "2 de 8 testes ainda não terminaram".equals(rd.summary())
                && !rd.monitors.get(0).ready && rd.monitors.get(0).name.equals("Catalisador"),
                "prontidão junta motor e câmbio: " + rn.toString().trim());
        rdy.clear();
        rdy.add(new int[]{0x00, 0x04, 0x00, 0x00});
        rdy.add(new int[]{0x00, 0x44, 0x00, 0x00});     // outra central diz que "componentes" não terminou
        check(Ready.parse(rdy).notReady() == 1 && "1 de 1 testes ainda não terminou".equals(Ready.parse(rdy).summary()),
                "um teste só fica pronto se todas as centrais que fazem terminaram");
        rdy.clear();
        rdy.add(new int[]{0x00, 0x0F, 0xE9, 0x40});     // diesel: catalisador, turbo, sensor do escape, filtro, EGR
        Ready dz = Ready.parse(rdy);
        StringBuilder dn = new StringBuilder();
        for (Ready.Monitor m : dz.monitors) dn.append(m.name).append(m.ready ? "=ok, " : "=não, ");
        check(dn.toString().equals("Catalisador do diesel=ok, Pressão do turbo=ok, Sensor dos gases do escape=ok, "
                + "Filtro de partículas=não, EGR e comando variável=ok, Falhas de combustão=ok, Sistema de combustível=ok, "
                + "Sensores e componentes=ok, "), "prontidão de motor diesel: " + dn);
        check(Ready.parse(new java.util.ArrayList<int[]>()) == null && Ready.parse(java.util.Collections.singletonList(new int[]{0x82})) == null,
                "sem os 4 bytes não inventa prontidão");
        check(Ready.since(-1, -1, -1) == null && "45 min de motor ligado".equals(Ready.since(-1, -1, 45))
                && "1 partida a frio".equals(Ready.since(-1, 1, -1)), "textos de desde quando apagaram");
        int[] fz = Freeze.parse("42 0C 00 24 B8\r\r", 0x0C, null);
        check(fz != null && fz.length == 2 && fz[0] == 0x24 && fz[1] == 0xB8, "quadro congelado sem cabeçalho (protocolos antigos)");
        check(Freeze.parse("7E9 05 42 0C 00 0F A0\r7E8 05 42 0C 00 24 B8", 0x0C, "7E8")[0] == 0x24,
                "com cabeçalho, só a resposta da central escolhida");
        check(Freeze.parse("18DAF110 05 42 0C 00 24 B8", 0x0C, "18DAF110") != null, "cabeçalho de 29 bits");
        check(Freeze.parse("7E8 06 42 0C 00 24 B8 55 55", 0x0C, "7E8").length == 3
                || Freeze.parse("7E8 05 42 0C 00 24 B8 55 55", 0x0C, "7E8").length == 2, "ignora o enchimento depois do tamanho");
        check(Freeze.parse("NO DATA", 0x0C, null) == null && Freeze.parse("7F 02 12", 0x0C, null) == null,
                "central sem quadro congelado: nada");
        check(Freeze.dtcs("42 02 00 00 00", false).isEmpty(), "quadro 00 00 = não tem quadro congelado");
        java.util.Map<String, String> who = Freeze.dtcs("7E9 05 42 02 00 07 00\r7E8 05 42 02 00 03 01", true);
        check(who.size() == 2 && "7E8".equals(Freeze.pick(who)) && "P0301".equals(who.get("7E8")),
                "quadro do motor vem antes do quadro do câmbio");
        Freeze fq = new Freeze("P0300", "");
        fq.values.put(0x05, new int[]{0x28});
        fq.values.put(0x03, new int[]{0x01, 0x00});
        fq.values.put(0x46, new int[]{0x00});            // central sem o sensor manda 0 (−40 °C): não mostra
        fq.values.put(0x42, new int[]{0x00, 0x05});      // tensão impossível: não mostra
        check("Motor 0 °C · Injeção: motor frio (malha aberta)".equals(fq.text()), "texto do quadro congelado: " + fq.text());
        check(ObdEngine.ambient(0x43) == 27 && Double.isNaN(ObdEngine.ambient(0)) && Double.isNaN(ObdEngine.ambient(0xFF))
                && Double.isNaN(ObdEngine.ambient(Double.NaN)) && ObdEngine.ambient(0x23) == -5,
                "temperatura de fora: 0 e 215 °C são \"sem sensor\"");

        // 5) Decodificação de códigos e descrições
        check("P0133".equals(Dtc.decode(0x01, 0x33)) && "C0035".equals(Dtc.decode(0x40, 0x35))
                && "U0100".equals(Dtc.decode(0xC1, 0x00)) && "P2187".equals(Dtc.decode(0x21, 0x87)), "decodifica P/C/U");
        check(Dtc.describe("P0301").contains("cilindro 1") && Dtc.describe("P1336").contains("Citroën")
                && Dtc.describe("P0799").contains("Câmbio"), "descrições em português e por faixa");
        check(Dtc.parsePlain("43 01 33 00 00 00 00", 0x43).size() == 1, "lê códigos em protocolo antigo");
        check(Dtc.parseCan("18DAF110 04 43 01 03 00", 0x43).get(0).ecu.equals("Motor"), "lê códigos em CAN 29 bits");

        // 6) Alertas
        Alerts al = new Alerts();
        ObdEngine.Reading rr = new ObdEngine.Reading();
        rr.rpm = 800; rr.coolant = 95; rr.volts = 14.1;
        check(al.update(rr, 0) == null && al.active() == null, "sem alerta com tudo normal");
        rr.coolant = 110;
        String a1 = al.update(rr, 1000);
        check(a1 != null && a1.startsWith("Motor esquentando: 110"), "alerta de motor esquentando: " + a1);
        rr.coolant = 111;
        check(al.update(rr, 2000) == null && al.active() != null, "não repete o aviso do mesmo alerta");
        rr.coolant = 105;
        al.update(rr, 3000);
        check(al.active() != null, "histerese: 105 °C ainda está quente");
        rr.coolant = 95;
        al.update(rr, 4000);
        check(al.active() == null, "alerta some quando esfria");
        rr.volts = 12.3;
        check(al.update(rr, 5000) == null, "tensão baixa por instantes não avisa");
        String a2 = al.update(rr, 26000);
        check(a2 != null && a2.startsWith("Bateria/alternador: 12,3"), "tensão baixa por 20 s avisa: " + a2);
        rr.rpm = 0;
        al.update(rr, 27000);
        check(al.active() == null, "motor desligado: bateria a 12,3 V não é alerta");
        rr.rpm = 4000; rr.coolant = 40; rr.volts = 14;
        String a3 = al.update(rr, 28000);
        check(a3 != null && a3.startsWith("Motor frio"), "rotação alta com motor frio: " + a3);
        rr.rpm = 900; rr.mil = true; rr.dtcCount = 1;
        String a4 = al.update(rr, 29000);
        check(a4 != null && a4.startsWith("Luz de injeção acesa (1 código)"), "luz de injeção: " + a4);

        // 6b) Tensão falsa: a resposta atrasada do PID 07 ("41 07 74") era lida como 410.774 volts
        check(Elm.volts("12.6V\r\r") == 12.6 && Elm.volts("ATRV\r14.2V\r") == 14.2 && Elm.volts("14.2") == 14.2, "lê a tensão do ATRV");
        check(Double.isNaN(Elm.volts("41 07 74\r\r")) && Double.isNaN(Elm.volts("410774")), "41 07 74 não é tensão");
        check(Double.isNaN(Elm.volts("99.9V")) && Double.isNaN(Elm.volts("0.0V")) && Double.isNaN(Elm.volts("?")), "tensão impossível é ignorada");
        check(Elm.stale("41 07 74", 0x05) && !Elm.stale("41 05 7B", 0x05) && !Elm.stale("NO DATA", 0x05) && !Elm.stale("14.2V", -1), "reconhece resposta de outro pedido");
        java.io.PipedInputStream pin = new java.io.PipedInputStream();
        final java.io.PipedOutputStream pout = new java.io.PipedOutputStream(pin);
        Elm slow = new Elm(pin, new java.io.OutputStream() {
            @Override public void write(int b) throws java.io.IOException {
                if (b == '\r') { pout.write("41 07 74\r\r>14.2V\r\r>".getBytes("US-ASCII")); pout.flush(); }
            }
        });
        String r1 = slow.cmd("ATRV", 1000);
        check(Elm.stale(r1, -1) && Elm.volts(slow.await("", 1000)) == 14.2, "resposta atrasada: a tensão certa vem logo atrás");
        Alerts hv = new Alerts();
        ObdEngine.Reading hr = new ObdEngine.Reading();
        hr.rpm = 900; hr.coolant = 90; hr.volts = 15.6;
        check(hv.update(hr, 0) == null, "tensão alta por instantes não avisa");
        hr.volts = 14.2; hv.update(hr, 10000);
        hr.volts = 15.6;
        check(hv.update(hr, 21000) == null, "tensão alta recomeça a contagem");
        String h2 = hv.update(hr, 41000);
        check(h2 != null && h2.startsWith("Tensão alta: 15,6"), "tensão alta por 20 s avisa: " + h2);

        // 6c) Tensão corrigida pela pessoa e avisos de tensão desligados
        check(Math.abs(Alerts.fixVolts(16.4, -2.1) - 14.3) < 1e-9 && Double.isNaN(Alerts.fixVolts(Double.NaN, -2.1)),
                "corrige a tensão lida (16,4 V com -2,1 V vira 14,3 V)");
        check(Math.abs(Alerts.voltsFix(16.4, 14.3) + 2.1) < 1e-9, "diferença da correção: " + Alerts.voltsFix(16.4, 14.3));
        check(Double.isNaN(Alerts.voltsFix(Double.NaN, 14.3)) && Double.isNaN(Alerts.voltsFix(16.4, 143))
                && Double.isNaN(Alerts.voltsFix(19.9, 14.3)), "sem leitura, número errado ou diferença acima de 3 V: não corrige");
        Alerts fixed = new Alerts();
        ObdEngine.Reading fr = new ObdEngine.Reading();
        fr.rpm = 900; fr.coolant = 90; fr.volts = Alerts.fixVolts(16.4, Alerts.voltsFix(16.4, 14.3));
        fixed.update(fr, 0);
        check(fixed.update(fr, 30000) == null, "com a correção, 16,4 V lidos (14,3 V certos) não avisam");
        Alerts off = new Alerts();
        off.setVoltageAlerts(false);
        ObdEngine.Reading or = new ObdEngine.Reading();
        or.rpm = 900; or.coolant = 90; or.volts = 16.4;
        off.update(or, 0);
        check(off.update(or, 30000) == null, "avisos de tensão desligados: 16,4 V por 30 s não avisa");
        or.volts = 11.9;
        off.update(or, 31000);
        check(off.update(or, 60000) == null, "avisos de tensão desligados: bateria fraca também não avisa");
        or.coolant = 110;
        String oh = off.update(or, 61000);
        check(oh != null && oh.startsWith("Motor esquentando"), "os outros avisos continuam: " + oh);
        off.setVoltageAlerts(true);
        or.coolant = 90; or.volts = 16.4;
        off.update(or, 62000);
        String on2 = off.update(or, 83000);
        check(on2 != null && on2.startsWith("Tensão alta"), "religando, o aviso de tensão volta: " + on2);

        // 7) Autonomia e álcool ou gasolina
        java.util.List<Accum> trips = new java.util.ArrayList<>();
        Accum g1 = new Accum(0, Fuel.GASOLINE); g1.km = 200; g1.liters = 20; trips.add(g1);   // 10 km/L
        double[] m = FuelPlan.measured(trips);
        check(Math.abs(m[0] - 10) < 1e-9 && Double.isNaN(m[1]), "média medida só da gasolina");
        double ratio = FuelPlan.ethanolToGasoline(1, 1);
        check(ratio > 0.66 && ratio < 0.73, String.format("etanol rende %.2f da gasolina", ratio));
        FuelPlan.Advice adv = FuelPlan.advise(m, 6.29, 3.99, 1, 1);
        System.out.printf("gasolina R$ %.3f/km  etanol R$ %.3f/km (%.1f km/L estimado) -> %s%n",
                adv.costGas, adv.costEth, adv.kmLEth, adv.headline());
        FuelPlan.Advice tie = FuelPlan.advise(m, 6.29, 4.29, 1, 1);
        check(tie.best < 0, "etanol a 68% do preço (rende 70%): tanto faz");
        check(adv.best == Fuel.ETHANOL && adv.measuredGas && !adv.measuredEth, "etanol a 63% do preço compensa");
        FuelPlan.Advice adv2 = FuelPlan.advise(m, 6.29, 4.79, 1, 1);
        check(adv2.best == Fuel.GASOLINE, "etanol a 76% do preço não compensa: " + adv2.headline());
        Accum e1 = new Accum(0, Fuel.ETHANOL); e1.km = 160; e1.liters = 20; trips.add(e1);    // 8 km/L medido
        FuelPlan.Advice adv3 = FuelPlan.advise(FuelPlan.measured(trips), 6.29, 4.79, 1, 1);
        check(adv3.measuredEth && Math.abs(adv3.kmLEth - 8) < 1e-9 && adv3.best == Fuel.ETHANOL,
                "com o etanol medido (8 km/L) passa a valer: " + adv3.headline());
        check(Math.abs(FuelPlan.litersLeft(50, -1, 0) - 30) < 1e-9, "nível do sensor 50% = 30 L");
        check(Math.abs(FuelPlan.litersLeft(Double.NaN, 60, 12.5) - 47.5) < 1e-9, "tanque cheio menos o gasto");
        check(Double.isNaN(FuelPlan.litersLeft(Double.NaN, -1, 3)), "sem tanque cheio não inventa autonomia");
        Accum tk = new Accum(0, Fuel.GASOLINE); tk.km = 5; tk.liters = 0.6;
        check(FuelPlan.rangeKmL(tk, m) == 10, "tanque com poucos km usa a média medida");
        Alerts ar = new Alerts();
        ObdEngine.Reading rq = new ObdEngine.Reading(); rq.rpm = 800; rq.coolant = 90; rq.volts = 14;
        String res = ar.update(rq, 0, 60, "etanol");
        check(res != null && res.startsWith("Reserva: ≈ 60 km") && res.contains("etanol"), "alerta de reserva: " + res);
        ar.update(rq, 1000, 90, null);
        check(ar.active() != null, "reserva continua até passar de 100 km");
        ar.update(rq, 2000, 400, null);
        check(ar.active() == null, "reserva some depois de abastecer");
        // Abastecimento não marcado em ABASTECI: a conta do tanque zera com o carro andando.
        check(FuelPlan.refuelMissed(Double.NaN, 60, 61), "conta do tanque passou do que havia: abastecimento não marcado");
        check(!FuelPlan.refuelMissed(Double.NaN, 60, 59.5), "ainda tem combustível na conta: não pergunta");
        check(!FuelPlan.refuelMissed(30, 60, 61), "com o nível vindo do carro nunca pergunta");
        check(!FuelPlan.refuelMissed(Double.NaN, -1, 100), "sem saber quanto tinha no tanque não pergunta");
        check(Double.isNaN(FuelPlan.reserveRangeKm(Double.NaN, 40)), "sem o nível vindo do carro a reserva não avisa");
        check(FuelPlan.reserveRangeKm(12, 40) == 40, "com o nível vindo do carro a reserva continua avisando");
        Alerts ar2 = new Alerts();
        check(ar2.update(rq, 0, FuelPlan.reserveRangeKm(Double.NaN, 0), "etanol") == null && ar2.active() == null,
                "conta do tanque zerada (esqueceu de marcar) não manda aviso de reserva");
        ar.update(rq, 3000, 60, null);
        ar.update(rq, 4000, FuelPlan.reserveRangeKm(Double.NaN, 60), null);
        check(ar.active() == null, "aviso de reserva que já estava na tela some quando o nível do carro some");

        // 8) Nota de direção
        Eco.Detector det = new Eco.Detector();
        int ev = 0, acc = 0, brk = 0;
        long tm = 0;
        double[] sp = {0, 0, 5, 12, 20, 28, 30, 31, 32, 33, 33, 33, 20, 5, 0, 0};
        for (double v : sp) { ev = det.sample(v, tm); if (ev > 0) acc++; if (ev < 0) brk++; tm += 1000; }
        check(acc == 1 && brk == 1, "conta 1 arrancada forte e 1 freada forte (" + acc + "/" + brk + ")");
        Eco.Detector det2 = new Eco.Detector();
        int calm = 0; tm = 0;
        for (int i = 0; i < 60; i++) { if (det2.sample(Math.min(80, i * 2.5), tm) != 0) calm++; tm += 500; }
        check(calm == 0, "aceleração normal (5 km/h por s) não conta");
        Accum good = new Accum(0, Fuel.GASOLINE);
        for (int i = 0; i < 1200; i++) good.addDriving(1, 60, 2000, 0); // 20 km a 60 km/h
        good.km = 20;
        Eco.Score gs = Eco.score(good);
        check(gs != null && gs.value == 100 && gs.tip.startsWith("Direção econômica"), "viagem tranquila: nota 100");
        Accum bad = new Accum(0, Fuel.GASOLINE);
        for (int i = 0; i < 600; i++) bad.addDriving(1, 50, i % 3 == 0 ? 4000 : 2500, 0);
        for (int i = 0; i < 6; i++) { bad.addDriving(0, 50, 2500, 1); bad.addDriving(0, 50, 2500, -1); }
        bad.km = 8;
        Eco.Score bs = Eco.score(bad);
        check(bs != null && bs.value < 60, "arrancadas, freadas e rotação alta: nota " + (bs == null ? "-" : bs.value + " (" + bs.tip + ")"));
        Accum shortT = new Accum(0, Fuel.GASOLINE); shortT.km = 0.5;
        check(Eco.score(shortT) == null, "viagem curta demais não tem nota");
        Accum rt = Accum.parse(bad.serialize());
        check(rt != null && rt.hardAccel == 6 && rt.hardBrake == 6 && Math.abs(rt.highRpmSec - 200) < 1e-6,
                "salva e lê os dados de direção");
        check(Accum.parse("1.0;0.1;60.0;0;60000;0") != null, "lê viagens salvas pela versão anterior");

        // 9) 0 a 100
        Sprint spr = new Sprint();
        spr.sample(0, 0); spr.sample(0, 400);
        boolean done = false;
        long t0 = 400;
        for (int i = 1; i <= 30 && !done; i++) done = spr.sample(i * 10.0 - 5, t0 + i * 400L); // 25 km/h por s
        check(done && Math.abs(spr.lastMs - 4200) <= 50, "0 a 100 km/h cronometrado: " + spr.lastMs + " ms");
        check(spr.bestMs == spr.lastMs, "guarda o melhor tempo");
        Sprint spr2 = new Sprint();
        spr2.sample(0, 0); spr2.sample(20, 500); spr2.sample(40, 1000); spr2.sample(30, 1500);
        boolean d2 = spr2.sample(110, 2000);
        check(!d2 && spr2.lastMs < 0, "aliviar no meio cancela a medição");

        // 10) Relatório do mês
        Months mo = new Months();
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.set(2026, 10, 15, 12, 0); long nov = cal.getTimeInMillis();
        cal.set(2026, 11, 3, 12, 0); long dez = cal.getTimeInMillis();
        mo.add(nov, 100, 10, 7200, 62.9); mo.add(dez, 50, 4, 3600, 25); mo.add(dez, 50, 4, 3600, 25);
        mo.addTrip(dez, 100, 80); mo.addTrip(dez, 50, -1); mo.addRefuel(dez, 40, 251.6);
        Months mo2 = Months.parse(mo.serialize());
        java.util.List<Months.Month> ml = mo2.snapshot();
        check(ml.size() == 2 && ml.get(0).month == 11 && ml.get(1).month == 10, "meses em ordem, mais recente primeiro");
        Months.Month dm = ml.get(0);
        check(Math.abs(dm.km - 100) < 1e-9 && Math.abs(dm.kmPerLiter() - 12.5) < 1e-9 && dm.trips == 2 && dm.score() == 80
                && Math.abs(dm.refuelCost - 251.6) < 1e-9, "totais do mês: km, média, viagens, nota e abastecido");
        check("Dezembro de 2026".equals(Months.name(dm)), "nome do mês: " + Months.name(dm));

        // 11) Manutenção
        cal.set(2026, 0, 10, 12, 0); long jan = cal.getTimeInMillis();
        Maint.Item[] mi = Maint.defaults();
        Maint.Item oil = mi[0];
        oil.lastKm = 80000; oil.lastAt = jan;
        Maint.Status ms1 = Maint.status(oil, 89500, jan + 30 * Maint.DAY);
        check(ms1.level == Maint.SOON && ms1.text.equals("Faltam 500 km ou 11 meses"), "óleo vencendo por km: " + ms1.text);
        Maint.Status ms2 = Maint.status(oil, 90300, jan + 30 * Maint.DAY);
        check(ms2.level == Maint.OVERDUE && ms2.text.equals("Venceu há 300 km"), "óleo vencido: " + ms2.text);
        Maint.Status ms3 = Maint.status(oil, Double.NaN, jan + 350 * Maint.DAY);
        check(ms3.level == Maint.SOON && ms3.text.startsWith("Faltam") && ms3.text.contains("dia"), "sem km do painel conta pela data: " + ms3.text);
        Maint.Item brake = mi[7];
        brake.lastAt = jan - 800 * Maint.DAY;
        check(Maint.status(brake, 85000, jan).level == Maint.OVERDUE, "fluido de freio vence só por tempo");
        check(Maint.status(mi[1], 85000, jan).level == Maint.UNKNOWN, "item sem última troca: pede para informar");
        String rem = Maint.reminder(mi, 90300, jan + 30 * Maint.DAY);
        check("Fluido de freio: venceu há 3 meses".equals(rem), "lembrete mais urgente (vencido há mais tempo): " + rem);
        check("Óleo do motor: faltam 500 km ou 11 meses".equals(Maint.reminder(new Maint.Item[]{oil}, 89500, jan + 30 * Maint.DAY)),
                "lembrete do óleo");
        check(Maint.countDue(mi, 90300, jan + 30 * Maint.DAY) == 2, "conta 2 itens vencendo");
        Maint.Item[] back = Maint.parse(Maint.serialize(mi));
        check(back[0].lastKm == 80000 && back[0].lastAt == jan && back[7].lastAt == brake.lastAt, "salva e lê a manutenção");
        boolean c4Antes = Car.C4;
        Car.C4 = false;
        Maint.Item[] gen = Maint.defaults();
        Car.C4 = true;
        Maint.Item[] c4m = Maint.defaults();
        Car.C4 = c4Antes;
        check(gen.length == c4m.length && "Óleo do câmbio".equals(gen[6].name) && c4m[6].name.endsWith("AT6")
                && gen[5].name.contains("se o motor tiver"), "manutenção: câmbio AT6 só no C4 Lounge, comum nos outros carros");
        for (int i = 0; i < gen.length; i++) check(gen[i].key.equals(c4m[i].key), "mesmas chaves salvas nos dois: " + gen[i].key);

        // 12) Aviso de velocidade
        SpeedWarn sw = new SpeedWarn();
        sw.limit = 110;
        boolean w1 = sw.update(115, 0), w2 = sw.update(115, 1000), w3 = sw.update(116, 2100);
        check(!w1 && !w2 && w3 && sw.over(), "avisa depois de 2 s acima de 110 (+3 de folga)");
        check(!sw.update(118, 30000) && sw.update(118, 62200), "repete a cada minuto se continuar acima");
        sw.update(109, 63000);
        check(sw.over(), "continua acima até baixar de 107 (histerese)");
        sw.update(105, 64000);
        check(!sw.over(), "desarma abaixo de 107");
        SpeedWarn sw2 = new SpeedWarn(); sw2.limit = 110;
        sw2.update(114, 0); sw2.update(111, 1500);
        check(!sw2.update(114, 2500), "passou rapidinho do limite: não avisa");
        sw2.limit = 0;
        check(!sw2.update(200, 9000) && !sw2.over(), "desligado não avisa");

        // 13) Pôr do sol (São Paulo, 21/12): nascer ~05:15 e pôr ~18:57 (horário de Brasília)
        double riseH = Sun.utcHour(true, 355, -23.55, -46.63) - 3, setH = Sun.utcHour(false, 355, -23.55, -46.63) - 3;
        check(Math.abs(riseH - 5.25) < 0.17 && Math.abs(setH - 18.95) < 0.17,
                String.format("nascer %.2f h, pôr %.2f h (esperado ~5,25 e ~18,95)", riseH, setH));
        java.util.Calendar u = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"));
        u.clear(); u.set(2026, 11, 21, 23, 0); // 20:00 em Brasília
        boolean n1 = Sun.isNight(u.getTimeInMillis(), -23.55, -46.63);
        u.set(2026, 11, 21, 15, 0); // 12:00
        boolean n2 = Sun.isNight(u.getTimeInMillis(), -23.55, -46.63);
        u.set(2026, 11, 22, 3, 0); // 00:00
        boolean n3 = Sun.isNight(u.getTimeInMillis(), -23.55, -46.63);
        check(n1 && !n2 && n3, "noite às 20h e meia-noite, dia ao meio-dia");

        // 14) Frases faladas
        String s1 = Speech.normalize("Motor esquentando: 110 °C. Pare em local seguro e desligue o motor");
        check(s1.equals("Motor esquentando: 110 graus. Pare em local seguro e desligue o motor"), "fala: " + s1);
        String s2 = Speech.normalize("Bateria/alternador: 12,3 V com o motor ligado (normal 13,5–14,7 V)");
        check(s2.equals("Bateria ou alternador: 12,3 volts com o motor ligado (normal 13,5 a 14,7 volts)"), "fala: " + s2);
        String s3 = Speech.normalize("Luz de injeção acesa (2 códigos). Toque em FALHAS para ver");
        check(s3.equals("Luz de injeção acesa (2 códigos)"), "fala: " + s3);
        String s4 = Speech.normalize("Fim da viagem: 23,4 km, média de 11,2 km/L, custo de R$ 13,15. Nota de direção 78.");
        check(s4.equals("Fim da viagem: 23,4 quilômetros, média de 11,2 quilômetros por litro, custo de 13 reais e 15 centavos. Nota de direção 78."),
                "fala: " + s4);
        String s5 = Speech.normalize("Reserva: ≈ 60 km de autonomia. Compensa abastecer com etanol");
        check(s5.equals("Reserva: cerca de 60 quilômetros de autonomia. Compensa abastecer com etanol"), "fala: " + s5);

        // Linhas-guia da câmera: simétricas, fecham com a distância e sobem na tela.
        float[] ga = new float[2], gb = new float[2], cL = new float[2], cR = new float[2];
        Guide.project(-1, 0.55, cL); Guide.project(1, 0.55, cR);
        check(Math.abs((cL[0] + cR[0]) / 2 - 360) < 0.01 && Math.abs(cL[1] - cR[1]) < 0.01, "guia simétrica");
        Guide.project(-1, 0.30, ga); Guide.project(-1, 2.10, gb);
        check(gb[0] > ga[0] && gb[1] < ga[1], "guia fecha e sobe com a distância");
        check(ga[1] < 480 && ga[0] > 0 && gb[1] > 0, "guia dentro do quadro: " + ga[0] + "," + ga[1] + " / " + gb[1]);

        System.out.println(fails == 0 ? "TUDO OK" : fails + " FALHA(S)");
        System.exit(fails == 0 ? 0 : 1);
    }
}
