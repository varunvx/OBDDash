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
    public static final String ACTION_STOP = "com.obddash.app.STOP";
    public static final String EXTRA_MODE = "mode";          // "live" or "replay"
    public static final String EXTRA_ADDRESS = "address";
    public static final String EXTRA_AUTO = "auto";             // started by the car's Bluetooth, not a tap
    public static final String ACTION_CAR_GONE = "com.obddash.app.CAR_GONE";
    public static final String ACTION_CAR_BACK = "com.obddash.app.CAR_BACK";
    /** After the car's Bluetooth disconnects, wait this long (short dropouts) before ending the trip and stopping. */
    static final long CAR_GONE_GRACE_MS = 90_000;
    public static final int HTTP_PORT = 8327;
    private static final String CHANNEL = "obd";

    /** Non-null once started; the process must restart to change mode (Python runs once per process). */
    public static volatile String runningMode = null;
    static volatile BtBridge bridge = null;
    static volatile String pythonError = null;

    private PowerManager.WakeLock wakeLock;
    private com.obddash.app.auto.TripCompanion companion;
    private final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable carGone = () -> new Thread(() -> {
        try {
            java.net.HttpURLConnection c = (java.net.HttpURLConnection)
                    new java.net.URL("http://127.0.0.1:" + HTTP_PORT + "/api/trip/end").openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(2000);
            c.getResponseCode();
            c.disconnect();
        } catch (Exception e) {
            Log.w(TAG, "ending trip: " + e);
        }
        main.post(this::shutdown);
    }).start();
    private String title = "OBD Dash is reading your car", text = "Tap to open the dashboard";

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            shutdown();
            return START_NOT_STICKY;
        }
        SharedPreferences prefs = getSharedPreferences("obd", MODE_PRIVATE);
        if (!startInForeground()) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (intent != null && ACTION_CAR_GONE.equals(intent.getAction())) {
            main.removeCallbacks(carGone);
            main.postDelayed(carGone, CAR_GONE_GRACE_MS);
            return START_STICKY;
        }
        if (intent != null && ACTION_CAR_BACK.equals(intent.getAction())) {
            main.removeCallbacks(carGone);
            return START_STICKY;
        }
        if (runningMode != null) return "live".equals(runningMode) ? START_STICKY : START_NOT_STICKY;

        String mode, address;
        if (intent == null) {
            // Android restarted us after killing the process (START_STICKY): carry on reading the same car.
            if (!prefs.getBoolean("live_running", false) || prefs.getString("address", null) == null) {
                stopSelf();
                return START_NOT_STICKY;
            }
            mode = "live";
            address = prefs.getString("address", null);
            Log.i(TAG, "restarted by Android: resuming live reading");
        } else {
            mode = intent.getStringExtra(EXTRA_MODE);
            if (mode == null) mode = "live";
            address = intent.getStringExtra(EXTRA_ADDRESS);
        }
        runningMode = mode;
        prefs.edit().putBoolean("live_running", "live".equals(mode)).apply();
        if ("live".equals(mode)) {
            companion = new com.obddash.app.auto.TripCompanion(this, (t, x) -> {
                main.post(() -> { title = t; text = x; startInForeground(); });
                return kotlin.Unit.INSTANCE;
            });
            companion.start();
        }
        final String addr = address;

        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "obddash:engine");
        wakeLock.acquire();

        final String m = mode;
        new Thread(() -> {
            try {
                File root = installAssets();
                keepCarChoice(root, m);
                if ("live".equals(m)) {
                    bridge = new BtBridge(addr, new File(root, "logs/bridge_status.json"));
                    bridge.start();
                }
                runPython(root, "replay".equals(m) ? new String[]{"--replay"} : new String[]{});
            } catch (Throwable t) {
                Log.e(TAG, "dashboard stopped", t);
                pythonError = String.valueOf(t);
            }
        }, "python").start();
        return "live".equals(mode) ? START_STICKY : START_NOT_STICKY;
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

    /** Shows (or updates) the ongoing notification. False if Android refused a foreground start. */
    private boolean startInForeground() {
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
                .setContentTitle(title)
                .setContentText(text)
                .setOnlyAlertOnce(true)
                .setContentIntent(open)
                .addAction(new Notification.Action.Builder(null, "Stop", stop).build())
                .setOngoing(true)
                .build();
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                int type = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE;
                boolean loc = checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)
                        == android.content.pm.PackageManager.PERMISSION_GRANTED;
                try {
                    startForeground(1, n, loc ? type | ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION : type);
                } catch (SecurityException e) {
                    // Started from the background without "allow all the time" location: read the car, skip GPS.
                    startForeground(1, n, type);
                }
            } else {
                startForeground(1, n);
            }
            return true;
        } catch (Exception e) {
            Log.w(TAG, "foreground start refused: " + e);
            return false;
        }
    }

    /** Python's HTTP server cannot be restarted inside the same process, so stopping ends the process. */
    void shutdown() {
        getSharedPreferences("obd", MODE_PRIVATE).edit().putBoolean("live_running", false).apply();
        main.removeCallbacks(carGone);
        if (companion != null) companion.stop();
        try { if (bridge != null) bridge.stop(); } catch (Exception ignored) { }
        try { if (wakeLock != null && wakeLock.isHeld()) wakeLock.release(); } catch (Exception ignored) { }
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
        MainActivity.finishAllAndExit();
    }
}
