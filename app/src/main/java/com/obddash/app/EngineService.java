package com.obddash.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.ServiceInfo;
import android.content.res.AssetManager;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.util.Log;

import com.chaquo.python.PyObject;
import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.TimeZone;

/**
 * Foreground service that owns the Bluetooth bridge and the Python dashboard server, so reading
 * continues with the screen off. The dashboard itself is shown by MainActivity in a WebView.
 */
public class EngineService extends Service {
    static final String TAG = "EngineService";
    static final String ACTION_STOP = "com.obddash.app.STOP";
    static final String EXTRA_MODE = "mode";          // "live" or "replay"
    static final String EXTRA_ADDRESS = "address";
    static final int HTTP_PORT = 8327;
    private static final String CHANNEL = "obd";

    /** Non-null once started; the process must restart to change mode (Python runs once per process). */
    static volatile String runningMode = null;
    static volatile BtBridge bridge = null;
    static volatile String pythonError = null;

    private PowerManager.WakeLock wakeLock;

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            shutdown();
            return START_NOT_STICKY;
        }
        startInForeground();
        if (runningMode != null || intent == null) return START_NOT_STICKY;

        String mode = intent.getStringExtra(EXTRA_MODE);
        if (mode == null) mode = "live";
        runningMode = mode;
        final String address = intent.getStringExtra(EXTRA_ADDRESS);

        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "obddash:engine");
        wakeLock.acquire();

        final String m = mode;
        new Thread(() -> {
            try {
                File root = installAssets();
                keepCarChoice(root, m);
                if ("live".equals(m)) {
                    bridge = new BtBridge(address, new File(root, "logs/bridge_status.json"));
                    bridge.start();
                }
                runPython(root, "replay".equals(m) ? new String[]{"--replay"} : new String[]{});
            } catch (Throwable t) {
                Log.e(TAG, "dashboard stopped", t);
                pythonError = String.valueOf(t);
            }
        }, "python").start();
        return START_NOT_STICKY;
    }

    /** Replay switches the active car to a recorded one (Creta/Swift); put the user's own car back for live use. */
    private void keepCarChoice(File root, String mode) {
        File active = new File(root, "cars/active.txt");
        SharedPreferences prefs = getSharedPreferences("obd", MODE_PRIVATE);
        try {
            if ("replay".equals(mode)) {
                // Only the first replay remembers the user's car: a second replay in a row would
                // otherwise remember the sample car (Creta) and live mode would start as that car.
                if (active.exists() && !prefs.contains("car_before_replay"))
                    prefs.edit().putString("car_before_replay", readText(active)).apply();
            } else {
                String saved = prefs.getString("car_before_replay", null);
                if (saved != null) {
                    try (OutputStream o = new FileOutputStream(active)) { o.write(saved.getBytes("UTF-8")); }
                    prefs.edit().remove("car_before_replay").apply();
                }
            }
        } catch (IOException e) {
            Log.w(TAG, "car choice: " + e);
        }
    }

    private static String readText(File f) throws IOException {
        try (InputStream in = new java.io.FileInputStream(f)) {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int n;
            while ((n = in.read(b)) > 0) bo.write(b, 0, n);
            return bo.toString("UTF-8").trim();
        }
    }

    private void runPython(File root, String[] args) {
        if (!Python.isStarted()) Python.start(new AndroidPlatform(this));
        Python py = Python.getInstance();
        PyObject launcher = py.getModule("launcher");
        String tz = TimeZone.getDefault().getID();
        launcher.callAttr("run", root.getAbsolutePath(), args, tz);   // blocks: serve_forever()
    }

    /** Copy assets/obd to files/obd. Code is refreshed on every app update; logs/ and trips are kept. */
    private File installAssets() throws Exception {
        File root = new File(getFilesDir(), "obd");
        SharedPreferences prefs = getSharedPreferences("obd", MODE_PRIVATE);
        PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
        long stamp = pi.lastUpdateTime;
        if (!root.exists() || prefs.getLong("assets_stamp", -1) != stamp) {
            boolean first = !new File(root, "cars/active.txt").exists();
            copyAsset(getAssets(), "obd", root, first);
            prefs.edit().putLong("assets_stamp", stamp).apply();
        }
        new File(root, "logs").mkdirs();
        return root;
    }

    private static void copyAsset(AssetManager am, String path, File dest, boolean first) throws IOException {
        String[] kids = am.list(path);
        if (kids != null && kids.length > 0) {
            dest.mkdirs();
            for (String k : kids) copyAsset(am, path + "/" + k, new File(dest, k), first);
            return;
        }
        // keep the user's chosen car across updates
        if (!first && dest.getName().equals("active.txt") && dest.exists()) return;
        try (InputStream in = am.open(path); OutputStream out = new FileOutputStream(dest)) {
            byte[] b = new byte[64 * 1024];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
        }
    }

    private void startInForeground() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Car connection", NotificationManager.IMPORTANCE_LOW));
        }
        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), piFlags);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, EngineService.class).setAction(ACTION_STOP), piFlags);
        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
                .setContentTitle("OBD Dash is reading your car")
                .setContentText("Tap to open the dashboard")
                .setContentIntent(open)
                .addAction(new Notification.Action.Builder(null, "Stop", stop).build())
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        } else {
            startForeground(1, n);
        }
    }

    /** Python's HTTP server cannot be restarted inside the same process, so stopping ends the process. */
    void shutdown() {
        try { if (bridge != null) bridge.stop(); } catch (Exception ignored) { }
        try { if (wakeLock != null && wakeLock.isHeld()) wakeLock.release(); } catch (Exception ignored) { }
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
        MainActivity.finishAllAndExit();
    }
}
