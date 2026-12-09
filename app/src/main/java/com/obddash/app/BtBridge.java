package com.obddash.app;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.util.Log;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Android version of bt_bridge.py: keeps one Bluetooth serial (SPP) link to the ELM327 open,
 * serves its byte stream on tcp://127.0.0.1:35000 for the Python dashboard, writes
 * logs/bridge_status.json in the format the dashboard expects, and re-opens the link by itself
 * when it drops or the adapter stops answering.
 */
public class BtBridge {
    private static final String TAG = "BtBridge";
    private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private static final long STALL_MS = 6000;
    static final int TCP_PORT = 35000;

    private final String address;
    private final File statusFile;
    private volatile boolean running = true;

    private final Object linkLock = new Object();
    private BluetoothSocket bt;
    private OutputStream btOut;

    private final Object clientLock = new Object();
    private Socket client;

    private ByteArrayOutputStream probeBuf;   // when not null, adapter replies go here (link self-test)
    private volatile boolean pending = false;
    private volatile long lastTx = 0;
    private volatile int fails = 0;

    // status fields (same names as bt_bridge.py)
    private String state = "starting", device, lastError, adapterIdent, clientName;
    private int generation = 0, reconnects = 0, stalls = 0;
    private long bytesTx = 0, bytesRx = 0;
    private double since = 0;

    BtBridge(String address, File statusFile) {
        this.address = address;
        this.statusFile = statusFile;
    }

    void start() {
        Thread t = new Thread(this::tcpServer, "bridge-tcp");
        t.setDaemon(true);
        t.start();
        Thread m = new Thread(this::mainLoop, "bridge-main");
        m.setDaemon(true);
        m.start();
    }

    void stop() {
        running = false;
        closeLink("stopped");
        setState("stopped", null);
    }

    // ------------------------------------------------------------------ bluetooth
    private void mainLoop() {
        long backoff = 1000;
        long lastStatus = 0;
        while (running) {
            boolean up;
            synchronized (linkLock) { up = bt != null; }
            if (!up) {
                try {
                    openLink();
                    backoff = 1000;
                    fails = 0;
                } catch (Exception e) {
                    fails++;
                    Log.w(TAG, "connect failed: " + e);
                    setState("down", e.getMessage() != null ? e.getMessage() : e.toString());
                    sleep(backoff);
                    backoff = Math.min(backoff * 2, 15000);
                    continue;
                }
            }
            if (pending && System.currentTimeMillis() - lastTx > STALL_MS) {
                Log.w(TAG, "adapter stopped answering; recycling Bluetooth link");
                stalls++;
                pending = false;
                closeLink("adapter stopped answering");
                continue;
            }
            if (System.currentTimeMillis() - lastStatus > 1000) {
                writeStatus();
                lastStatus = System.currentTimeMillis();
            }
            sleep(50);
        }
    }

    @SuppressLint("MissingPermission")
    private void openLink() throws Exception {
        setState("connecting", null);
        BluetoothAdapter ad = BluetoothAdapter.getDefaultAdapter();
        if (ad == null) throw new IOException("This phone has no Bluetooth");
        if (!ad.isEnabled()) throw new IOException("Bluetooth is off");
        BluetoothDevice dev = ad.getRemoteDevice(address);
        device = dev.getName();
        try { ad.cancelDiscovery(); } catch (Exception ignored) { }

        BluetoothSocket s = null;
        Exception last = null;
        // 1) standard SPP, 2) insecure SPP, 3) channel 1 directly (needed by many ELM327 clones)
        for (int attempt = 0; attempt < 3 && s == null; attempt++) {
            BluetoothSocket cand = null;
            try {
                if (attempt == 0) cand = dev.createRfcommSocketToServiceRecord(SPP);
                else if (attempt == 1) cand = dev.createInsecureRfcommSocketToServiceRecord(SPP);
                else {
                    Method m = dev.getClass().getMethod("createRfcommSocket", int.class);
                    cand = (BluetoothSocket) m.invoke(dev, 1);
                }
                cand.connect();
                s = cand;
            } catch (Exception e) {
                last = e;
                if (cand != null) try { cand.close(); } catch (IOException ignored) { }
            }
        }
        if (s == null) throw new IOException("Could not connect to the adapter. Is it plugged in, with the ignition ON? (" + last + ")");

        synchronized (linkLock) {
            bt = s;
            btOut = s.getOutputStream();
        }
        final InputStream in = s.getInputStream();
        final BluetoothSocket mine = s;
        Thread r = new Thread(() -> readerLoop(mine, in), "bridge-bt-reader");
        r.setDaemon(true);
        r.start();

        // Self-test: make sure bytes really flow both ways.
        String reply = probe("ATI\r", 4000);
        if (!reply.contains(">")) {
            closeLink("adapter connected but silent");
            throw new IOException("Adapter connected but did not answer");
        }
        adapterIdent = reply.replace("\r", " ").replace(">", "").trim();
        generation++;
        if (generation > 1) reconnects++;
        since = now();
        Log.i(TAG, "link up: " + device + " " + address + " -> " + adapterIdent + " (generation " + generation + ")");
        setState("up", null);
    }

    private String probe(String cmd, long timeoutMs) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        synchronized (this) { probeBuf = buf; }
        writeBt(cmd.getBytes(StandardCharsets.US_ASCII));
        long end = System.currentTimeMillis() + timeoutMs;
        String out = "";
        while (System.currentTimeMillis() < end) {
            synchronized (this) { out = buf.toString(); }
            if (out.contains(">")) break;
            sleep(20);
        }
        synchronized (this) { probeBuf = null; }
        pending = false;
        return out;
    }

    private void readerLoop(BluetoothSocket s, InputStream in) {
        byte[] b = new byte[1024];
        try {
            while (running) {
                int n = in.read(b);
                if (n < 0) break;
                if (n == 0) continue;
                pending = false;
                bytesRx += n;
                synchronized (this) {
                    if (probeBuf != null) { probeBuf.write(b, 0, n); continue; }
                }
                Socket c;
                synchronized (clientLock) { c = client; }
                if (c != null) {
                    try { c.getOutputStream().write(b, 0, n); c.getOutputStream().flush(); } catch (IOException ignored) { }
                }
            }
        } catch (IOException e) {
            Log.w(TAG, "bluetooth read ended: " + e);
        }
        synchronized (linkLock) {
            if (bt == s) closeLink("Bluetooth link closed");
        }
    }

    private void writeBt(byte[] data) throws IOException {
        OutputStream o;
        synchronized (linkLock) { o = btOut; }
        if (o == null) throw new IOException("link down");
        o.write(data);
        o.flush();
        bytesTx += data.length;
        if (!pending) {
            pending = true;
            lastTx = System.currentTimeMillis();
        }
    }

    private void closeLink(String why) {
        dropClient();
        BluetoothSocket s;
        synchronized (linkLock) {
            s = bt;
            bt = null;
            btOut = null;
        }
        if (s != null) {
            try { s.close(); } catch (IOException ignored) { }
            if (running) setState("down", why);
        }
    }

    // ------------------------------------------------------------------ tcp
    private void tcpServer() {
        ServerSocket srv = null;
        while (running && srv == null) {
            try {
                srv = new ServerSocket();
                srv.setReuseAddress(true);
                srv.bind(new java.net.InetSocketAddress(InetAddress.getByName("127.0.0.1"), TCP_PORT));
            } catch (IOException e) {
                Log.e(TAG, "cannot listen on " + TCP_PORT + ": " + e);
                srv = null;
                sleep(2000);
            }
        }
        Log.i(TAG, "serving ELM327 on tcp://127.0.0.1:" + TCP_PORT);
        while (running) {
            try {
                Socket c = srv.accept();
                c.setTcpNoDelay(true);
                Socket old;
                synchronized (clientLock) { old = client; client = c; }
                if (old != null) try { old.close(); } catch (IOException ignored) { }
                clientName = c.getInetAddress().getHostAddress() + ":" + c.getPort();
                Thread t = new Thread(() -> clientReader(c), "bridge-client");
                t.setDaemon(true);
                t.start();
            } catch (IOException e) {
                sleep(200);
            }
        }
    }

    private void clientReader(Socket c) {
        byte[] b = new byte[4096];
        try {
            InputStream in = c.getInputStream();
            while (running) {
                int n = in.read(b);
                if (n < 0) break;
                byte[] d = new byte[n];
                System.arraycopy(b, 0, d, 0, n);
                try {
                    writeBt(d);
                } catch (IOException e) {
                    break;   // link is down: let the client fail fast and reconnect
                }
            }
        } catch (IOException ignored) {
        }
        synchronized (clientLock) {
            if (client == c) { client = null; clientName = null; }
        }
        try { c.close(); } catch (IOException ignored) { }
    }

    private void dropClient() {
        Socket c;
        synchronized (clientLock) { c = client; client = null; clientName = null; }
        if (c != null) try { c.close(); } catch (IOException ignored) { }
    }

    // ------------------------------------------------------------------ status
    private synchronized void setState(String st, String err) {
        state = st;
        if (err != null) lastError = err;
        else if ("up".equals(st)) lastError = null;
        writeStatus();
    }

    private synchronized void writeStatus() {
        try {
            JSONObject j = new JSONObject();
            j.put("state", state);
            j.put("device", device == null ? JSONObject.NULL : device);
            j.put("address", address);
            j.put("rfcomm_channel", JSONObject.NULL);
            j.put("link_generation", generation);
            j.put("reconnects", reconnects);
            j.put("stalls", stalls);
            j.put("client", clientName == null ? JSONObject.NULL : clientName);
            j.put("bytes_tx", bytesTx);
            j.put("bytes_rx", bytesRx);
            j.put("last_error", lastError == null ? JSONObject.NULL : lastError);
            j.put("since", since == 0 ? JSONObject.NULL : since);
            j.put("adapter", adapterIdent == null ? JSONObject.NULL : adapterIdent);
            j.put("tcp_port", TCP_PORT);
            j.put("platform", "android");
            j.put("updated", now());
            statusFile.getParentFile().mkdirs();
            File tmp = new File(statusFile.getPath() + ".tmp");
            try (FileOutputStream f = new FileOutputStream(tmp)) {
                f.write(j.toString().getBytes(StandardCharsets.UTF_8));
            }
            if (!tmp.renameTo(statusFile)) Log.w(TAG, "could not write " + statusFile);
        } catch (Exception e) {
            Log.w(TAG, "status write failed: " + e);
        }
    }

    String summary() {
        if ("up".equals(state)) return "Connected to " + (device != null ? device : address);
        if ("connecting".equals(state)) return "Connecting to " + (device != null ? device : address) + "…";
        return lastError != null ? "Waiting for adapter: " + lastError : "Waiting for adapter";
    }

    private static double now() { return System.currentTimeMillis() / 1000.0; }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) { }
    }
}
