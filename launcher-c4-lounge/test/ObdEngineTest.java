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
            dtc[0] = null;
            e3.requestClear();
            synchronized (dtc) { if (dtc[0] == null) dtc.wait(15000); }
            check(dtc[0] != null && Boolean.TRUE.equals(dtc[0].cleared) && dtc[0].items.isEmpty(),
                    "apagou os códigos e a releitura veio vazia");
            Thread.sleep(300);
            check(end3[0] == null, "continua lendo depois de ler/apagar os códigos");
            e3.stop();
            t3.join(5000);
            s3.close();
            check(rpmOk[0] >= 5 && end3[0] == null, "com duas centrais respondendo, lê rotação e consumo do motor"
                    + (end3[0] == null ? "" : " (parou: " + end3[0] + ")"));
        }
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

        System.out.println(fails == 0 ? "TUDO OK" : fails + " FALHA(S)");
        System.exit(fails == 0 ? 0 : 1);
    }
}
