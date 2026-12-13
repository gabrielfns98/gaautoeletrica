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
            final ObdEngine e3 = new ObdEngine(elm3, new ObdEngine.Params() {
                public int fuelType() { return Fuel.GASOLINE; }
                public double displacementL() { return 1.997; }
                public double calibration(int t) { return 1.0; }
            }, new ObdEngine.Listener() {
                public void onStatus(String t) { System.out.println("status: " + t); }
                public void onAdapter(String v) {}
                public void onConnected(String i) {}
                public void onReading(ObdEngine.Reading r) { if (r.rpm > 300 && r.litersPerHour > 0) rpmOk[0]++; }
            });
            Thread t3 = new Thread(new Runnable() { public void run() {
                try { e3.run(); } catch (Exception e) { end3[0] = e.getMessage(); }
            }});
            t3.start();
            for (int i = 0; i < 60 && rpmOk[0] < 5 && end3[0] == null; i++) Thread.sleep(100);
            e3.stop();
            t3.join(5000);
            s3.close();
            check(rpmOk[0] >= 5 && end3[0] == null, "com duas centrais respondendo, lê rotação e consumo do motor"
                    + (end3[0] == null ? "" : " (parou: " + end3[0] + ")"));
        }
        System.out.println(fails == 0 ? "TUDO OK" : fails + " FALHA(S)");
        System.exit(fails == 0 ? 0 : 1);
    }
}
