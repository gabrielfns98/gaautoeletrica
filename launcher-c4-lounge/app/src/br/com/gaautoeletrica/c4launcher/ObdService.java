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
        Obd.setStatus(prefs.obdConfigured() ? "Desconectado" : "Escolha o adaptador OBD2 em Ajustes", false);
        super.onDestroy();
    }

    private void loop() {
        long backoff = 3000;
        while (!stopped) {
            try {
                connectAndRun();
                backoff = 3000;
            } catch (Exception e) {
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
            backoff = Math.min(backoff * 2, 30000);
        }
    }

    private void connectAndRun() throws IOException {
        if (!prefs.obdConfigured()) {
            Obd.setStatus("Escolha o adaptador OBD2 em Ajustes", false);
            stopSelf();
            stopped = true;
            return;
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
        lastReadingAt = 0;
        ObdEngine e = new ObdEngine(new Elm(in, out), this, this);
        engine = e;
        if (stopped) return;
        e.run();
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
