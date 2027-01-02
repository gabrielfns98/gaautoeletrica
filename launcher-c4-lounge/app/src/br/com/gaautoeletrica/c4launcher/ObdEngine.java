package br.com.gaautoeletrica.c4launcher;

import java.io.IOException;
import java.util.Locale;
import java.util.Map;

/**
 * Inicializa o ELM327, descobre os PIDs que o carro suporta e lê os dados em ciclo,
 * calculando o consumo instantâneo. Java puro: roda igual no Android e nos testes.
 */
final class ObdEngine {

    interface Params {
        int fuelType();
        double displacementL();
        double calibration(int fuelType);
    }

    interface Listener {
        void onStatus(String text);
        /** O adaptador respondeu ao ATI (mesmo com o carro desligado). */
        void onAdapter(String version);
        void onConnected(String info);
        void onReading(Reading r);
        /** Resultado de {@link #requestDtc()} / {@link #requestClear()}. */
        void onDtc(Dtc.Result r);
    }

    /** Uma leitura completa. NaN = não suportado ou sem resposta. */
    static final class Reading {
        double speed = Double.NaN, rpm = Double.NaN, maf = Double.NaN, map = Double.NaN;
        double iat = Double.NaN, coolant = Double.NaN, load = Double.NaN, volts = Double.NaN;
        double fuelLevel = Double.NaN, ethanol = Double.NaN, phi = Double.NaN;
        /** Temperatura de fora (PID 46), °C; NaN se o carro não informa. */
        double ambient = Double.NaN;
        double stft = 0, ltft = 0;
        int fuelStatus = -1;
        /** Luz de injeção acesa e quantos códigos gravados (0101); -1 = não leu. */
        boolean mil;
        int dtcCount = -1;
        double litersPerHour;
        boolean fuelCut, usingMaf;
        long time;

        Reading copy() {
            Reading r = new Reading();
            r.speed = speed; r.rpm = rpm; r.maf = maf; r.map = map; r.iat = iat; r.coolant = coolant;
            r.load = load; r.volts = volts; r.fuelLevel = fuelLevel; r.ethanol = ethanol; r.phi = phi;
            r.stft = stft; r.ltft = ltft; r.fuelStatus = fuelStatus; r.litersPerHour = litersPerHour;
            r.fuelCut = fuelCut; r.usingMaf = usingMaf; r.time = time;
            r.mil = mil; r.dtcCount = dtcCount; r.ambient = ambient;
            return r;
        }

        boolean engineRunning() { return rpm > 300; }
    }

    private final Elm elm;
    private final Params params;
    private final Listener listener;
    private final boolean[] supported = new boolean[0x61];
    private volatile boolean stop;
    /** Painel esportivo aberto: lê a carga a cada ciclo e a bateria com mais frequência. */
    volatile boolean sport;
    private int timeouts;
    /**
     * Quanto tempo vale o último valor bom quando uma leitura falha (sem resposta, NO DATA):
     * rotação, velocidade, ar e carga por 3 s; temperaturas e bateria por 1 min; tanque e
     * etanol, lidos de vez em quando, por 3 min. Assim uma falha de vez em quando não vira
     * "--" na tela nem consumo zero naquele trecho.
     */
    static final long HOLD_FAST_MS = 3000, HOLD_SLOW_MS = 60000, HOLD_RARE_MS = 180000;
    private final double[] good = new double[0x61];
    private final long[] goodAt = new long[0x61];

    /** O carro parou de responder com o adaptador ligado: ignição desligada, fim da viagem. */
    static final class CarSilent extends IOException {
        CarSilent(String m) { super(m); }
    }

    /** Leitura que falhou: o último valor bom, se ainda tiver no máximo maxMs; senão NaN. */
    static double hold(double fresh, double last, long lastAt, long now, long maxMs) {
        if (!Double.isNaN(fresh)) return fresh;
        return lastAt > 0 && now - lastAt <= maxMs ? last : Double.NaN;
    }

    private double kept(int pid, double fresh, long maxMs) {
        long now = System.currentTimeMillis();
        if (!Double.isNaN(fresh)) {
            good[pid] = fresh;
            goodAt[pid] = now;
            return fresh;
        }
        return hold(fresh, good[pid], goodAt[pid], now, maxMs);
    }
    /** 0 = nada; 1 = ler os códigos de falha; 2 = apagar e ler de novo. */
    private volatile int dtcRequest;
    /** Protocolo CAN (lê os códigos com cabeçalho para saber de qual central vieram). */
    private boolean can;
    /** Última resposta crua ao 010C (rotação), para mostrar no diagnóstico. */
    private String lastRpmRaw;
    /** Protocolo que funcionou da última vez (o processo todo); -1 = nenhum ainda. */
    private static volatile int lastGoodProtocol = -1;
    /** Se a tentativa anterior testou todos os protocolos, esta só tenta o automático. */
    private static volatile boolean fastFail;

    /**
     * Ordem dos protocolos: o que funcionou antes, o automático (0) e, se ele
     * falhar, CAN 11/500 (6, o do C4 Lounge), os outros CAN e os antigos.
     */
    /** Esquece o protocolo aprendido (para testes com outro "carro"). */
    static void forgetProtocol() {
        lastGoodProtocol = -1;
        fastFail = false;
    }

    private static int[] protocolOrder() {
        int[] base = {0, 6, 7, 8, 9, 3, 4, 5, 1, 2};
        int g = lastGoodProtocol;
        if (g <= 0) return base;
        int[] o = new int[base.length];
        o[0] = g;
        int k = 1;
        for (int p : base) if (p != g) o[k++] = p;
        return o;
    }

    ObdEngine(Elm elm, Params params, Listener listener) {
        this.elm = elm;
        this.params = params;
        this.listener = listener;
    }

    void stop() { stop = true; }

    /** Pede a leitura dos códigos de falha; o resultado vem em {@link Listener#onDtc}. */
    void requestDtc() { if (dtcRequest == 0) dtcRequest = 1; }

    /** Pede para apagar os códigos (e a luz de injeção) e ler de novo. */
    void requestClear() { dtcRequest = 2; }

    boolean supports(int pid) { return pid > 0 && pid < supported.length && supported[pid]; }

    /** Roda até {@link #stop()} ou até a conexão cair (lança IOException). */
    void run() throws IOException {
        listener.onStatus("Iniciando adaptador…");
        elm.wake();
        String z;
        try {
            z = elm.cmd("ATZ", 6000);
        } catch (Elm.Timeout t) {
            elm.wake();
            z = elm.cmd("ATZ", 8000); // segunda chance; se falhar de novo, desiste
        }
        // Configuração: um adaptador que não entende algum comando responde "?" e segue.
        for (String c : new String[]{"ATE0", "ATL0", "ATS0", "ATH0", "ATAT1"}) {
            try { elm.cmd(c, 2500); } catch (Elm.Timeout ignored) {}
        }
        String version;
        try {
            version = firstLine(elm.cmd("ATI", 2500));
        } catch (Elm.Timeout t) {
            version = firstLine(z);
        }
        listener.onAdapter(version);

        listener.onStatus("Procurando o protocolo do carro…");
        int[] b = null;
        String r0100 = null;
        String lastErr = null;
        boolean anyAnswer = false, first = true;
        for (int proto : protocolOrder()) {
            if (stop) return;
            try {
                elm.cmd("ATSP" + Integer.toHexString(proto).toUpperCase(Locale.ROOT), 2500);
                if (proto != 0) listener.onStatus("Testando protocolo " + proto + "…");
                String r = elm.cmd("0100", proto == 0 ? 20000 : 8000);
                anyAnswer = true;
                b = Elm.parse(r, 0x00);
                if (b != null && b.length >= 4) {
                    r0100 = r;
                    lastGoodProtocol = proto;
                    break;
                }
                String err = Elm.error(r);
                lastErr = err;
                // Ignição desligada: nenhum protocolo vai responder. Se algum já funcionou
                // (ou a tentativa anterior já testou todos), não adianta testar o resto.
                boolean silentCar = "UNABLETOCONNECT".equals(err) || "NODATA".equals(err) || "CANERROR".equals(err);
                if (first && silentCar && (lastGoodProtocol >= 0 || fastFail)) break;
            } catch (Elm.Timeout t) {
                lastErr = "TIMEOUT";
            }
            first = false;
            b = null;
        }
        if (b == null || b.length < 4) {
            // Alterna: numa tentativa testa todos os protocolos, na seguinte só o primeiro.
            fastFail = !fastFail;
            throw new IOException(!anyAnswer ? "O adaptador conectou mas não responde ao carro"
                    : "UNABLETOCONNECT".equals(lastErr) || "NODATA".equals(lastErr) || lastErr == null
                    ? "O carro não respondeu. A ignição está ligada?"
                    : "Erro do adaptador: " + lastErr);
        }
        fastFail = false;
        // Junta o que cada central diz que suporta: no C4 Lounge automático o câmbio também
        // responde ao 0100 e, se respondesse primeiro, parecia que o carro não tem rotação.
        bitmaps(0x00, r0100);
        if (supports(0x20)) bitmaps(0x20, elm.cmd("0120", 3000));
        if (supports(0x40)) bitmaps(0x40, elm.cmd("0140", 3000));
        // Rotação e velocidade são obrigatórias no OBD2: pergunta sempre, mesmo se o bitmap não disser.
        supported[0x0C] = true;
        supported[0x0D] = true;
        if (!supported[0x10] && !supported[0x0B]) {
            supported[0x0B] = true; // sem MAF nem MAP anunciados: tenta o MAP (o 2.0 Flex usa)
            supported[0x0F] = true;
        }
        // Temperatura de fora (0146): alguns carros respondem sem anunciar no bitmap. Pergunta uma vez.
        if (!supported[0x46]) {
            try {
                int[] t = Elm.parse(elm.cmd("0146", 2500), 0x46);
                supported[0x46] = t != null && t.length >= 1 && !Double.isNaN(ambient(t[0]));
            } catch (Elm.Timeout e) {
                // sem resposta: segue sem a temperatura de fora
            }
        }
        String proto = firstLine(elm.cmd("ATDP", 2000)).replace("AUTO,", "").trim();
        String pu = proto.toUpperCase(Locale.ROOT);
        can = pu.contains("15765") || pu.contains("CAN") || (lastGoodProtocol >= 6 && lastGoodProtocol <= 9);
        listener.onConnected((version.isEmpty() ? "ELM327" : version) + (proto.isEmpty() ? "" : " · " + proto));

        Reading cur = new Reading();
        int cycle = 0, silent = 0;
        while (!stop) {
            if (dtcRequest != 0) handleDtc();
            cur.speed = kept(0x0D, one(0x0D), HOLD_FAST_MS);
            cur.rpm = kept(0x0C, two(0x0C) / 4.0, HOLD_FAST_MS);
            cur.usingMaf = supports(0x10);
            if (cur.usingMaf) {
                cur.maf = kept(0x10, two(0x10) / 100.0, HOLD_FAST_MS);
            } else {
                cur.map = kept(0x0B, one(0x0B), HOLD_FAST_MS);
                if (cycle % 5 == 0 || Double.isNaN(cur.iat)) cur.iat = kept(0x0F, one(0x0F) - 40, HOLD_SLOW_MS);
            }
            if (supports(0x03)) {
                double fs = one(0x03);
                cur.fuelStatus = Double.isNaN(fs) ? -1 : (int) fs;
            }
            // Em malha aberta a carga decide se é corte de combustível: precisa ser atual.
            if (sport || cycle % 5 == 0 || cur.fuelStatus == 4) cur.load = kept(0x04, one(0x04) * 100.0 / 255.0, HOLD_FAST_MS);
            if (cycle % 5 == 0) {
                cur.coolant = kept(0x05, one(0x05) - 40, HOLD_SLOW_MS);
                cur.stft = trim(0x06);
                cur.ltft = trim(0x07);
                if (cur.usingMaf) cur.iat = kept(0x0F, one(0x0F) - 40, HOLD_SLOW_MS);
            }
            if (cycle % (sport ? 5 : 20) == 0) cur.volts = kept(0x42, supports(0x42) ? Elm.saneVolts(two(0x42) / 1000.0) : atrv(), HOLD_SLOW_MS);
            if (cycle % 20 == 0) {
                cur.fuelLevel = kept(0x2F, one(0x2F) * 100.0 / 255.0, HOLD_RARE_MS);
                cur.ethanol = kept(0x52, one(0x52) * 100.0 / 255.0, HOLD_RARE_MS);
                cur.phi = kept(0x44, two(0x44) * 2.0 / 65536.0, HOLD_RARE_MS);
                cur.ambient = kept(0x46, ambient(one(0x46)), HOLD_RARE_MS);
                readMil(cur);
            }
            compute(cur);
            cur.time = System.currentTimeMillis();
            listener.onReading(cur.copy());

            // Ignição desligada: o carro para de responder, mas o adaptador continua ligado.
            if (Double.isNaN(cur.speed) && Double.isNaN(cur.rpm)) {
                if (++silent >= 8) {
                    silent = 0;
                    // O carro ainda responde ao 0100? Então está ligado e só não informa esses dados.
                    String alive;
                    try {
                        alive = elm.cmd("0100", 4000);
                    } catch (Elm.Timeout t) {
                        alive = "";
                    }
                    String detail = lastRpmRaw == null ? "" : " · 010C: " + oneLine(lastRpmRaw);
                    if (Elm.parse(alive, 0x00) == null) {
                        throw new CarSilent("O carro parou de responder (ignição desligada?)" + detail);
                    }
                    listener.onStatus("Conectado, mas o carro não informa rotação/velocidade" + detail);
                    sleep(1000);
                }
            } else {
                silent = 0;
            }
            cycle++;
        }
    }

    /** Calcula litros/hora da leitura atual. */
    void compute(Reading r) {
        r.fuelCut = false;
        if (!r.engineRunning()) {
            r.litersPerHour = 0;
            return;
        }
        double air = r.maf;
        if (!(air >= 0) && r.map >= 0 && !Double.isNaN(r.iat)) {
            air = Fuel.airFromMap(r.map, r.rpm, r.iat, params.displacementL());
        }
        // Corte de combustível em desaceleração: malha aberta (status 4) com carga baixa.
        if (r.fuelStatus == 4 && r.load < 25 && r.rpm > 1000) {
            r.fuelCut = true;
            r.litersPerHour = 0;
            return;
        }
        int type = params.fuelType();
        double[] p = Fuel.props(type, Double.isNaN(r.ethanol) ? -1 : r.ethanol);
        double phi = r.phi > 0.5 && r.phi < 1.6 ? r.phi : 1.0;
        double trim = r.fuelStatus == 2 || r.fuelStatus == -1 ? r.stft + r.ltft : r.ltft;
        int calType = type == Fuel.AUTO ? (r.ethanol >= 60 ? Fuel.ETHANOL : Fuel.GASOLINE) : type;
        r.litersPerHour = Fuel.litersPerHour(air, p[0], p[1], trim, phi, params.calibration(calType));
    }

    /**
     * PID 46 (A − 40 °C). 0 (−40 °C) é o que muitas centrais mandam quando não têm o sensor e
     * acima de 70 °C não é tempo de rua: nos dois casos NaN.
     */
    static double ambient(double a) {
        return Double.isNaN(a) || a <= 0 || a - 40 > 70 ? Double.NaN : a - 40;
    }

    // ------------------------------------------------------------ PIDs

    /** 0101: luz de injeção e número de códigos, somando todas as centrais que responderem. */
    private void readMil(Reading cur) throws IOException {
        if (!supports(0x01)) return;
        String r;
        try {
            r = elm.cmd("0101", 2500);
        } catch (Elm.Timeout t) {
            return;
        }
        java.util.List<int[]> all = Elm.parseAll(r, 0x01);
        if (all.isEmpty()) return;
        boolean mil = false;
        int count = 0;
        for (int[] b : all) {
            if (b.length < 1) continue;
            mil |= (b[0] & 0x80) != 0;
            count += b[0] & 0x7F;
        }
        cur.mil = mil;
        cur.dtcCount = count;
    }

    /** Lê (e, se pedido, apaga) os códigos de falha de todas as centrais. */
    private void handleDtc() {
        boolean clear = dtcRequest == 2;
        dtcRequest = 0;
        Boolean cleared = null;
        java.util.List<Dtc.Item> items = new java.util.ArrayList<>();
        String error = null;
        Freeze freeze = null;
        try {
            if (clear) {
                listener.onStatus("Conectado · apagando os códigos de falha…");
                String r = elm.cmd("04", 6000);
                cleared = Elm.lines(r).length > 0 && r.toUpperCase(Locale.ROOT).replaceAll("\\s", "").contains("44");
            }
            if (can) elm.cmd("ATH1", 2500);
            try {
                String r3 = elm.cmd("03", 6000);
                String r7 = elm.cmd("07", 6000);
                items.addAll(can ? Dtc.parseCan(r3, 0x43) : Dtc.parsePlain(r3, 0x43));
                items.addAll(can ? Dtc.parseCan(r7, 0x47) : Dtc.parsePlain(r7, 0x47));
                if (!items.isEmpty()) {
                    listener.onStatus("Conectado · lendo como o carro estava na hora da falha…");
                    freeze = readFreeze();
                }
            } finally {
                if (can) elm.cmd("ATH0", 2500);
            }
        } catch (IOException e) {
            error = "Não deu para ler: " + e.getMessage();
        }
        Dtc.Result res = new Dtc.Result(items, error, cleared, System.currentTimeMillis());
        if (error == null) {
            res.freeze = freeze;
            readReadiness(res);
        }
        listener.onDtc(res);
        listener.onStatus("Conectado");
    }

    /**
     * Quadro congelado (modo 02) da falha gravada: de qual central e como o carro estava.
     * Com cabeçalhos (CAN) só vale a resposta da central escolhida. null se não tem ou não deu.
     */
    private Freeze readFreeze() {
        try {
            Map<String, String> who = Freeze.dtcs(elm.cmd("020200", 3000), can);
            if (who.isEmpty()) return null;
            String hdr = Freeze.pick(who);
            String only = can ? hdr : null;
            Freeze f = new Freeze(who.get(hdr), can ? Dtc.ecuName(hdr) : "");
            // Quais PIDs o quadro guarda (se a central não disser, pede só os principais).
            boolean[] has = new boolean[0x61];
            Freeze.bitmap(has, 0x00, Freeze.parse(elm.cmd("020000", 2500), 0x00, only));
            if (has[0x20]) Freeze.bitmap(has, 0x20, Freeze.parse(elm.cmd("022000", 2500), 0x20, only));
            if (has[0x40]) Freeze.bitmap(has, 0x40, Freeze.parse(elm.cmd("024000", 2500), 0x40, only));
            boolean known = false;
            for (boolean x : has) known |= x;
            for (int pid : known ? Freeze.PIDS : Freeze.BASIC) {
                if (known && !has[pid]) continue;
                int[] d = Freeze.parse(elm.cmd(String.format(Locale.ROOT, "02%02X00", pid), 2500), pid, only);
                if (d != null) f.values.put(pid, d);
            }
            return f;
        } catch (IOException e) {
            return null;
        }
    }

    /** Prontidão (0101) e desde quando as falhas foram apagadas (PIDs 31, 30, 4E, 21 e 4D). */
    private void readReadiness(Dtc.Result res) {
        try {
            res.ready = Ready.parse(Elm.parseAll(elm.cmd("0101", 2500), 0x01));
            res.sinceKm = count(two(0x31));
            res.sinceWarmups = count(one(0x30));
            res.sinceMinutes = count(two(0x4E));
            res.milKm = count(two(0x21));
            res.milMinutes = count(two(0x4D));
        } catch (IOException e) {
            // sem a prontidão: mostra só os códigos
        }
    }

    private static int count(double v) { return Double.isNaN(v) ? -1 : (int) v; }

    private void bitmaps(int base, String resp) {
        if (resp == null) return;
        for (int[] b : Elm.parseAll(resp, base)) bitmap(base, b);
    }

    private static String oneLine(String r) {
        String t = r.replaceAll("[\\r\\n>]+", " ").trim();
        return t.isEmpty() ? "(vazio)" : t.length() > 40 ? t.substring(0, 40) : t;
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    private void bitmap(int base, int[] b) {
        if (b == null) return;
        for (int i = 0; i < 32 && i / 8 < b.length; i++) {
            if ((b[i / 8] & (0x80 >> (i % 8))) != 0) {
                int pid = base + i + 1;
                if (pid < supported.length) supported[pid] = true;
            }
        }
    }

    private int[] query(int pid) throws IOException {
        if (!supports(pid)) return null;
        try {
            String r = elm.cmd(String.format(Locale.ROOT, "01%02X", pid), 2500);
            if (Elm.stale(r, pid)) r = late(r);
            if (pid == 0x0C) lastRpmRaw = r;
            timeouts = 0;
            return Elm.parse(r, pid);
        } catch (Elm.Timeout t) {
            if (++timeouts >= 3) throw new IOException("O adaptador parou de responder");
            return null;
        }
    }

    private double one(int pid) throws IOException {
        int[] b = query(pid);
        return b == null || b.length < 1 ? Double.NaN : b[0];
    }

    private double two(int pid) throws IOException {
        int[] b = query(pid);
        return b == null || b.length < 2 ? Double.NaN : b[0] * 256 + b[1];
    }

    private double trim(int pid) throws IOException {
        double v = one(pid);
        return Double.isNaN(v) ? 0 : (v - 128) * 100.0 / 128.0;
    }

    /** Veio a resposta atrasada de outro pedido: a certa costuma estar logo atrás. */
    private String late(String old) throws IOException {
        try {
            return elm.await("", 1000);
        } catch (Elm.Timeout t) {
            return old;
        }
    }

    private double atrv() throws IOException {
        try {
            String r = elm.cmd("ATRV", 2000);
            if (Elm.stale(r, -1)) r = late(r);
            return Elm.volts(r);
        } catch (Elm.Timeout t) {
            return Double.NaN;
        }
    }

    private static String firstLine(String resp) {
        for (String l : resp.split("[\r\n]+")) {
            String t = l.trim();
            if (!t.isEmpty() && !t.equalsIgnoreCase("OK") && !t.startsWith("AT")) return t;
        }
        return "";
    }
}
