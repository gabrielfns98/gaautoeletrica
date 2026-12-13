package br.com.gaautoeletrica.c4launcher;

import java.io.IOException;
import java.util.Locale;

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
    }

    /** Uma leitura completa. NaN = não suportado ou sem resposta. */
    static final class Reading {
        double speed = Double.NaN, rpm = Double.NaN, maf = Double.NaN, map = Double.NaN;
        double iat = Double.NaN, coolant = Double.NaN, load = Double.NaN, volts = Double.NaN;
        double fuelLevel = Double.NaN, ethanol = Double.NaN, phi = Double.NaN;
        double stft = 0, ltft = 0;
        int fuelStatus = -1;
        double litersPerHour;
        boolean fuelCut, usingMaf;
        long time;

        Reading copy() {
            Reading r = new Reading();
            r.speed = speed; r.rpm = rpm; r.maf = maf; r.map = map; r.iat = iat; r.coolant = coolant;
            r.load = load; r.volts = volts; r.fuelLevel = fuelLevel; r.ethanol = ethanol; r.phi = phi;
            r.stft = stft; r.ltft = ltft; r.fuelStatus = fuelStatus; r.litersPerHour = litersPerHour;
            r.fuelCut = fuelCut; r.usingMaf = usingMaf; r.time = time;
            return r;
        }

        boolean engineRunning() { return rpm > 300; }
    }

    private final Elm elm;
    private final Params params;
    private final Listener listener;
    private final boolean[] supported = new boolean[0x61];
    private volatile boolean stop;
    private int timeouts;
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
        String proto = firstLine(elm.cmd("ATDP", 2000)).replace("AUTO,", "").trim();
        listener.onConnected((version.isEmpty() ? "ELM327" : version) + (proto.isEmpty() ? "" : " · " + proto));

        Reading cur = new Reading();
        int cycle = 0, silent = 0;
        while (!stop) {
            cur.speed = one(0x0D);
            cur.rpm = two(0x0C) / 4.0;
            cur.usingMaf = supports(0x10);
            if (cur.usingMaf) {
                cur.maf = two(0x10) / 100.0;
            } else {
                cur.map = one(0x0B);
                if (cycle % 5 == 0 || Double.isNaN(cur.iat)) cur.iat = one(0x0F) - 40;
            }
            if (supports(0x03)) {
                double fs = one(0x03);
                cur.fuelStatus = Double.isNaN(fs) ? -1 : (int) fs;
            }
            // Em malha aberta a carga decide se é corte de combustível: precisa ser atual.
            if (cycle % 5 == 0 || cur.fuelStatus == 4) cur.load = one(0x04) * 100.0 / 255.0;
            if (cycle % 5 == 0) {
                cur.coolant = one(0x05) - 40;
                cur.stft = trim(0x06);
                cur.ltft = trim(0x07);
                if (cur.usingMaf) cur.iat = one(0x0F) - 40;
            }
            if (cycle % 20 == 0) {
                cur.volts = supports(0x42) ? two(0x42) / 1000.0 : atrv();
                cur.fuelLevel = one(0x2F) * 100.0 / 255.0;
                cur.ethanol = one(0x52) * 100.0 / 255.0;
                cur.phi = two(0x44) * 2.0 / 65536.0;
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
                        throw new IOException("O carro parou de responder (ignição desligada?)" + detail);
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

    // ------------------------------------------------------------ PIDs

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

    private double atrv() throws IOException {
        try {
            return Elm.volts(elm.cmd("ATRV", 2000));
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
