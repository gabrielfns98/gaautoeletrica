package br.com.gaautoeletrica.c4launcher;

import android.annotation.TargetApi;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.os.Build;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Adaptador ELM327 Bluetooth 4.0 (BLE), os vendidos como "compatível com iPhone"
 * (Vgate iCar Pro BLE, Vlink BLE, "IOS-Vlink", "OBDBLE"...). Eles não aparecem como
 * porta serial: o texto vai e volta por uma característica GATT (FFE1, FFF1/FFF2...).
 * Aqui isso vira um InputStream/OutputStream comum para o {@link Elm}.
 */
@TargetApi(18)
final class BleLink implements Closeable {
    private static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    /** Serviços conhecidos dos ELM327 BLE, na ordem de preferência. */
    private static final String[] KNOWN_SERVICES = {"fff0", "ffe0", "18f0", "e7810a71", "6e400001", "beef"};

    private final Pipe in = new Pipe();
    private final Out out = new Out();
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic tx, rx;
    private volatile boolean closed;
    private volatile int writeStatus;
    private final Object writeLock = new Object();
    private volatile CountDownLatch writeDone;
    private final CountDownLatch connected = new CountDownLatch(1);
    private final CountDownLatch discovered = new CountDownLatch(1);
    private final CountDownLatch descWritten = new CountDownLatch(1);
    private volatile boolean connectOk;

    InputStream input() { return in; }

    OutputStream output() { return out; }

    /** Procura adaptadores BLE com nome de OBD2 por até ms milissegundos. */
    static List<BluetoothDevice> scan(BluetoothAdapter a, long ms, final String exclude) {
        final List<BluetoothDevice> found = new ArrayList<>();
        if (Build.VERSION.SDK_INT < 18 || a == null) return found;
        BluetoothAdapter.LeScanCallback cb = new BluetoothAdapter.LeScanCallback() {
            @Override public void onLeScan(BluetoothDevice d, int rssi, byte[] record) {
                if (d == null || d.getAddress().equals(exclude)) return;
                String nm;
                try { nm = d.getName(); } catch (SecurityException e) { nm = null; }
                if (nm == null) nm = nameFromRecord(record);
                if (!Prefs.looksLikeObd(nm) && !advertisesObdService(record)) return;
                synchronized (found) {
                    for (BluetoothDevice f : found) if (f.getAddress().equals(d.getAddress())) return;
                    found.add(d);
                }
            }
        };
        try {
            if (!a.startLeScan(cb)) return found;
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException ignored) {
        } finally {
            try { a.stopLeScan(cb); } catch (RuntimeException ignored) {}
        }
        synchronized (found) { return new ArrayList<>(found); }
    }

    /** Nome do aparelho dentro do anúncio BLE (tipos 0x08/0x09). */
    private static String nameFromRecord(byte[] r) {
        if (r == null) return null;
        int i = 0;
        while (i < r.length - 1) {
            int len = r[i] & 0xFF;
            if (len == 0 || i + len >= r.length) break;
            int type = r[i + 1] & 0xFF;
            if (type == 0x08 || type == 0x09) {
                try {
                    return new String(r, i + 2, len - 1, "UTF-8");
                } catch (java.io.UnsupportedEncodingException e) {
                    return null;
                }
            }
            i += len + 1;
        }
        return null;
    }

    /** Anuncia o serviço FFF0/FFE0/18F0 de 16 bits (típico dos ELM327 BLE). */
    private static boolean advertisesObdService(byte[] r) {
        if (r == null) return false;
        int i = 0;
        while (i < r.length - 1) {
            int len = r[i] & 0xFF;
            if (len == 0 || i + len >= r.length) break;
            int type = r[i + 1] & 0xFF;
            if (type == 0x02 || type == 0x03) {
                for (int k = i + 2; k + 1 <= i + len; k += 2) {
                    int u = (r[k] & 0xFF) | ((r[k + 1] & 0xFF) << 8);
                    if (u == 0xFFF0 || u == 0xFFE0 || u == 0x18F0) return true;
                }
            }
            i += len + 1;
        }
        return false;
    }

    /** Conecta, acha as características de ida e volta e liga as notificações. */
    void connect(Context c, BluetoothDevice d) throws IOException {
        BluetoothGattCallback cb = new BluetoothGattCallback() {
            @Override public void onConnectionStateChange(BluetoothGatt g, int status, int state) {
                if (state == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                    connectOk = true;
                    connected.countDown();
                } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                    connected.countDown();
                    discovered.countDown();
                    descWritten.countDown();
                    closed = true;
                    in.finish();
                    CountDownLatch w = writeDone;
                    if (w != null) w.countDown();
                }
            }

            @Override public void onServicesDiscovered(BluetoothGatt g, int status) { discovered.countDown(); }

            @Override public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor dsc, int status) {
                descWritten.countDown();
            }

            @Override public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic ch, int status) {
                writeStatus = status;
                CountDownLatch w = writeDone;
                if (w != null) w.countDown();
            }

            @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic ch) {
                byte[] v = ch.getValue();
                if (v != null) in.feed(v);
            }
        };
        try {
            if (Build.VERSION.SDK_INT >= 23) {
                // connectGatt(ctx, autoConnect, cb, TRANSPORT_LE): força BLE em adaptadores "dual mode".
                gatt = (BluetoothGatt) BluetoothDevice.class
                        .getMethod("connectGatt", Context.class, boolean.class, BluetoothGattCallback.class, int.class)
                        .invoke(d, c, false, cb, 2);
            } else {
                gatt = d.connectGatt(c, false, cb);
            }
        } catch (Exception e) {
            try {
                gatt = d.connectGatt(c, false, cb);
            } catch (RuntimeException e2) {
                throw new IOException("Não deu para abrir o Bluetooth 4.0 (BLE)");
            }
        }
        if (gatt == null) throw new IOException("Não deu para abrir o Bluetooth 4.0 (BLE)");
        try {
            if (!connected.await(10, TimeUnit.SECONDS) || !connectOk) throw new IOException("Adaptador BLE não aceitou a conexão");
            if (!gatt.discoverServices()) throw new IOException("Adaptador BLE não mostrou os serviços");
            if (!discovered.await(10, TimeUnit.SECONDS) || closed) throw new IOException("Adaptador BLE não mostrou os serviços");
            pickCharacteristics();
            if (rx == null || tx == null) throw new IOException("Isto não parece um adaptador OBD2 BLE");
            gatt.setCharacteristicNotification(rx, true);
            BluetoothGattDescriptor dsc = rx.getDescriptor(CCCD);
            if (dsc != null) {
                boolean indicate = (rx.getProperties() & BluetoothGattCharacteristic.PROPERTY_NOTIFY) == 0;
                dsc.setValue(indicate ? BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                        : BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                if (gatt.writeDescriptor(dsc)) descWritten.await(5, TimeUnit.SECONDS);
            }
            if (closed) throw new IOException("Adaptador BLE desconectou");
        } catch (InterruptedException e) {
            close();
            throw new IOException("Interrompido");
        } catch (IOException e) {
            close();
            throw e;
        }
    }

    /** Escolhe as características: primeiro nos serviços conhecidos, depois em qualquer um. */
    private void pickCharacteristics() {
        List<BluetoothGattService> services = gatt.getServices();
        if (services == null) return;
        for (int pass = 0; pass < 2 && (rx == null || tx == null); pass++) {
            for (BluetoothGattService s : services) {
                String u = s.getUuid().toString().toLowerCase(Locale.ROOT);
                boolean known = false;
                for (String k : KNOWN_SERVICES) if (u.startsWith(k) || u.startsWith("0000" + k)) known = true;
                if (pass == 0 && !known) continue;
                if (u.startsWith("00001800") || u.startsWith("00001801") || u.startsWith("0000180a")) continue;
                BluetoothGattCharacteristic n = null, w = null;
                for (BluetoothGattCharacteristic ch : s.getCharacteristics()) {
                    int p = ch.getProperties();
                    if (n == null && (p & (BluetoothGattCharacteristic.PROPERTY_NOTIFY
                            | BluetoothGattCharacteristic.PROPERTY_INDICATE)) != 0) n = ch;
                    if (w == null && (p & (BluetoothGattCharacteristic.PROPERTY_WRITE
                            | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) != 0) w = ch;
                }
                if (n != null && w != null) {
                    rx = n;
                    tx = w;
                    return;
                }
            }
        }
    }

    private void writeChunk(byte[] b, int off, int len) throws IOException {
        if (closed || gatt == null) throw new IOException("Conexão caiu");
        byte[] part = new byte[len];
        System.arraycopy(b, off, part, 0, len);
        boolean noResp = (tx.getProperties() & BluetoothGattCharacteristic.PROPERTY_WRITE) == 0;
        tx.setWriteType(noResp ? BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                : BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
        tx.setValue(part);
        CountDownLatch done = new CountDownLatch(1);
        writeDone = done;
        boolean ok = false;
        for (int i = 0; i < 5 && !ok; i++) {
            ok = gatt.writeCharacteristic(tx);
            if (!ok) sleep(40); // a pilha BLE ainda está ocupada com a escrita anterior
        }
        if (!ok) throw new IOException("Adaptador BLE recusou o comando");
        try {
            done.await(noResp ? 300 : 2000, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            throw new IOException("Interrompido");
        }
        if (closed) throw new IOException("Conexão caiu");
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    @Override
    public void close() {
        closed = true;
        in.finish();
        BluetoothGatt g = gatt;
        if (g != null) {
            try { g.disconnect(); } catch (RuntimeException ignored) {}
            try { g.close(); } catch (RuntimeException ignored) {}
        }
    }

    /** Fila de bytes recebidos por notificação. */
    private static final class Pipe extends InputStream {
        private final byte[] q = new byte[8192];
        private int head, size;
        private boolean done;

        synchronized void feed(byte[] v) {
            for (byte b : v) {
                if (size == q.length) { head = (head + 1) % q.length; size--; } // descarta o mais antigo
                q[(head + size) % q.length] = b;
                size++;
            }
            notifyAll();
        }

        synchronized void finish() {
            done = true;
            notifyAll();
        }

        @Override public synchronized int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 0xFF;
        }

        @Override public synchronized int read(byte[] b, int off, int len) throws IOException {
            while (size == 0) {
                if (done) return -1;
                try { wait(); } catch (InterruptedException e) { throw new IOException("Interrompido"); }
            }
            int n = Math.min(len, size);
            for (int i = 0; i < n; i++) {
                b[off + i] = q[head];
                head = (head + 1) % q.length;
            }
            size -= n;
            return n;
        }
    }

    /** Envia em pedaços de 20 bytes (o máximo garantido de um pacote BLE). */
    private final class Out extends OutputStream {
        @Override public void write(int b) throws IOException { write(new byte[]{(byte) b}, 0, 1); }

        @Override public void write(byte[] b, int off, int len) throws IOException {
            synchronized (writeLock) {
                for (int i = 0; i < len; i += 20) writeChunk(b, off + i, Math.min(20, len - i));
            }
        }
    }
}
