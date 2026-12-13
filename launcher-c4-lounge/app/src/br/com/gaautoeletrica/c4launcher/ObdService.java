package br.com.gaautoeletrica.c4launcher;

import android.app.NotificationManager;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.UUID;

/**
 * Mantém a conexão com o adaptador OBD2 e registra o consumo mesmo com outro app
 * (Waze, Spotify...) na frente. Reconecta sozinho quando o carro liga de novo.
 */
public class ObdService extends Service implements ObdEngine.Params, ObdEngine.Listener {
    private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

    private Prefs prefs;
    private TripStore store;
    private Thread worker;
    private volatile boolean stopped;
    private volatile Closeable conn;
    private volatile ObdEngine engine;
    private long lastReadingAt, lastSave, lastNotify;
    /** Adaptador achado na busca automática; vira o escolhido quando responder. */
    private volatile String[] pendingAuto;
    private int searchRound;
    /** Tentativas seguidas em que o adaptador salvo nem respondeu. */
    private int silentStreak;
    /** O adaptador respondeu nesta tentativa (mesmo com o carro desligado). */
    private volatile boolean adapterAnswered;

    /** Endereços padrão dos adaptadores ELM327 Wi-Fi. */
    private static final String[] WIFI_DEFAULTS = {"192.168.0.10:35000", "192.168.1.10:35000"};

    static void start(Context c) { c.startService(new Intent(c, ObdService.class)); }

    static void stop(Context c) { c.stopService(new Intent(c, ObdService.class)); }

    static void restart(Context c) {
        stop(c);
        start(c);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = new Prefs(this);
        store = TripStore.get(this);
        startForeground(Compat.NOTIFICATION_ID,
                Compat.obdNotification(this, "Computador de bordo", "Conectando ao OBD2…"));
        Obd.running = true;
        worker = new Thread(new Runnable() {
            @Override public void run() { loop(); }
        }, "obd");
        worker.start();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) { return START_STICKY; }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public void onDestroy() {
        stopped = true;
        ObdEngine e = engine;
        if (e != null) e.stop();
        closeQuietly(conn);
        if (worker != null) worker.interrupt();
        store.save();
        Obd.running = false;
        Obd.setStatus(prefs.obdConfigured() ? "Desconectado" : "Nenhum adaptador OBD2 encontrado", false);
        super.onDestroy();
    }

    private void loop() {
        long backoff = 3000;
        while (!stopped) {
            adapterAnswered = false;
            try {
                connectAndRun();
                backoff = 3000;
            } catch (Exception e) {
                silentStreak = adapterAnswered ? 0 : silentStreak + 1;
                if (stopped) break;
                String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                Obd.setStatus(msg + " · tentando de novo em " + backoff / 1000 + " s", false);
                notifyText(msg);
            } finally {
                closeQuietly(conn);
                conn = null;
                engine = null;
                store.save();
            }
            try {
                Thread.sleep(backoff);
            } catch (InterruptedException ie) {
                break;
            }
            backoff = Math.min(backoff * 2, prefs.obdConfigured() ? 30000 : 60000);
        }
    }

    private void connectAndRun() throws IOException {
        if (!prefs.obdConfigured()) {
            if (!prefs.autoConnect()) {
                Obd.setStatus("Escolha o adaptador OBD2 em Ajustes", false);
                stopSelf();
                stopped = true;
                return;
            }
            searchAndRun(null, true);
            return;
        }
        // O adaptador salvo não responde há várias tentativas: procura outro
        // (pode ter sido escolhido o aparelho errado ou trocado de adaptador).
        if (prefs.autoConnect() && silentStreak >= 3 && silentStreak % 3 == 0) {
            if (searchAndRun(prefs.obdAddress(), false)) return;
        }
        String name = prefs.obdName() == null ? prefs.obdAddress() : prefs.obdName();
        Obd.setStatus("Conectando a " + name + "…", false);
        InputStream in;
        OutputStream out;
        if (Prefs.WIFI.equals(prefs.obdKind())) {
            String[] hp = prefs.obdAddress().split(":");
            Socket s = new Socket();
            conn = s;
            s.connect(new InetSocketAddress(hp[0], hp.length > 1 ? Integer.parseInt(hp[1]) : 35000), 6000);
            s.setTcpNoDelay(true);
            in = s.getInputStream();
            out = s.getOutputStream();
        } else {
            BluetoothSocket s = connectBluetooth(prefs.obdAddress());
            in = s.getInputStream();
            out = s.getOutputStream();
        }
        runEngine(in, out);
    }

    /**
     * Busca automática: tenta os aparelhos Bluetooth pareados com nome de OBD2
     * (OBDII, ELM327, V-LINK, Vgate...) e os endereços padrão dos adaptadores
     * Wi-Fi. O primeiro que responder como ELM327 fica salvo como o adaptador.
     */
    private boolean searchAndRun(String exclude, boolean failIfNone) throws IOException {
        Obd.setStatus("Procurando adaptador OBD2…", false);
        notifyText("Procurando adaptador OBD2…");
        java.util.List<BluetoothDevice> bt = new java.util.ArrayList<>();
        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        if (a != null && a.isEnabled()) {
            try {
                for (BluetoothDevice d : a.getBondedDevices()) {
                    if (Prefs.looksLikeObd(d.getName()) && !d.getAddress().equals(exclude)) bt.add(d);
                }
            } catch (SecurityException ignored) {}
        }
        // Começa por um candidato diferente a cada rodada, para um aparelho que
        // só parece OBD não travar a busca nos outros.
        int n = bt.size(), start = n == 0 ? 0 : searchRound++ % n;
        for (int i = 0; i < n && !stopped; i++) {
            BluetoothDevice d = bt.get((start + i) % n);
            Obd.setStatus("Tentando " + d.getName() + "…", false);
            BluetoothSocket s;
            try {
                s = connectBluetooth(d.getAddress());
            } catch (IOException e) {
                continue;
            }
            pendingAuto = new String[]{Prefs.BT, d.getAddress(), d.getName()};
            runEngine(s.getInputStream(), s.getOutputStream());
            return true;
        }
        for (String addr : WIFI_DEFAULTS) {
            if (stopped) return true;
            if (addr.equals(exclude)) continue;
            String[] hp = addr.split(":");
            Socket s = new Socket();
            conn = s;
            try {
                s.connect(new InetSocketAddress(hp[0], Integer.parseInt(hp[1])), 1500);
            } catch (IOException e) {
                closeQuietly(s);
                conn = null;
                continue;
            }
            s.setTcpNoDelay(true);
            pendingAuto = new String[]{Prefs.WIFI, addr, "Wi-Fi " + addr};
            runEngine(s.getInputStream(), s.getOutputStream());
            return true;
        }
        if (!failIfNone) return false;
        if (a == null) throw new IOException("Esta central não tem Bluetooth Android padrão. Use um adaptador Wi-Fi");
        if (!a.isEnabled()) throw new IOException("Bluetooth da central desligado");
        throw new IOException(n == 0
                ? "Nenhum adaptador OBD2 pareado. Pareie no Bluetooth da central (senha 1234 ou 0000)"
                : "Adaptador OBD2 não respondeu. Está ligado na tomada OBD?");
    }

    private void runEngine(InputStream in, OutputStream out) throws IOException {
        lastReadingAt = 0;
        ObdEngine e = new ObdEngine(new Elm(in, out), this, this);
        engine = e;
        if (stopped) return;
        try {
            e.run();
        } finally {
            pendingAuto = null;
        }
    }

    private BluetoothSocket connectBluetooth(String mac) throws IOException {
        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        if (a == null) throw new IOException("Esta central não tem Bluetooth Android padrão. Use um adaptador Wi-Fi");
        if (!a.isEnabled()) throw new IOException("Bluetooth desligado");
        a.cancelDiscovery();
        BluetoothDevice d = a.getRemoteDevice(mac);
        IOException last = null;
        for (int attempt = 0; attempt < 3 && !stopped; attempt++) {
            BluetoothSocket s = null;
            try {
                if (attempt == 0) s = d.createRfcommSocketToServiceRecord(SPP);
                else if (attempt == 1) s = d.createInsecureRfcommSocketToServiceRecord(SPP);
                else {
                    // Alguns adaptadores baratos só aceitam o canal 1 direto.
                    Method m = d.getClass().getMethod("createRfcommSocket", int.class);
                    s = (BluetoothSocket) m.invoke(d, 1);
                }
                conn = s;
                s.connect();
                return s;
            } catch (IOException e) {
                last = e;
                closeQuietly(s);
            } catch (ReflectiveOperationException | RuntimeException e) {
                last = new IOException(e.getMessage());
                closeQuietly(s);
            }
        }
        throw new IOException("Adaptador não respondeu. Está ligado na tomada OBD e pareado?", last);
    }

    // ------------------------------------------------------------ ObdEngine.Params

    @Override public int fuelType() { return prefs.fuelType(); }

    @Override public double displacementL() { return prefs.displacementL(); }

    @Override public double calibration(int fuelType) { return prefs.calibration(fuelType); }

    // ------------------------------------------------------------ ObdEngine.Listener

    @Override
    public void onStatus(String text) { Obd.setStatus(text, false); }

    @Override
    public void onAdapter(String version) {
        adapterAnswered = true;
        silentStreak = 0;
        String[] p = pendingAuto;
        if (p == null || version == null) return;
        String v = version.toUpperCase(java.util.Locale.ROOT);
        if (v.contains("ELM") || v.contains("OBD") || v.contains("STN") || v.contains("V1.") || v.contains("V2.")) {
            prefs.setObd(p[0], p[1], p[2]);
            pendingAuto = null;
            notifyText("Adaptador OBD2 encontrado: " + p[2]);
        }
    }

    @Override
    public void onConnected(String info) {
        Obd.info = info;
        store.onConnected(System.currentTimeMillis(), prefs.fuelType());
        Obd.setStatus("Conectado", true);
        notifyText("Conectado · " + info);
    }

    @Override
    public void onReading(ObdEngine.Reading r) {
        double dt = lastReadingAt == 0 ? 0 : (r.time - lastReadingAt) / 1000.0;
        if (dt > 5) dt = 0; // buraco nos dados: não inventa distância
        lastReadingAt = r.time;
        if (r.engineRunning() || r.speed > 0) {
            store.add(dt, Double.isNaN(r.speed) ? 0 : r.speed, r.litersPerHour, r.time);
        }
        if (!Obd.connected) Obd.setStatus("Conectado", true);
        Obd.update(r);
        if (r.time - lastSave > 15000) {
            lastSave = r.time;
            store.saveIfDirty();
        }
        if (r.time - lastNotify > 5000) {
            lastNotify = r.time;
            Accum t = store.trip;
            notifyText("Viagem: " + Ui.num(t.km, 1) + " km · média " + Ui.num(t.kmPerLiter(), 1) + " km/L");
        }
    }

    private void notifyText(String text) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.notify(Compat.NOTIFICATION_ID, Compat.obdNotification(this, "Computador de bordo", text));
    }

    private static void closeQuietly(Closeable c) {
        if (c == null) return;
        try {
            c.close();
        } catch (IOException | RuntimeException ignored) {}
    }
}
