package com.obddash.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Start screen (pick adapter, connect or replay), then the full-screen dashboard in a WebView. */
public class MainActivity extends Activity {
    private static final int REQ_PERMS = 1;
    private static final String URL = "http://127.0.0.1:" + EngineService.HTTP_PORT + "/";
    private static WeakReference<MainActivity> current = new WeakReference<>(null);

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<BluetoothDevice> devices = new ArrayList<>();
    private Spinner picker;
    private TextView status;
    private WebView web;
    private TextView overlay;
    private boolean pageLoaded = false;

    static void finishAllAndExit() {
        MainActivity a = current.get();
        if (a != null) a.finishAndRemoveTask();
        new Handler(Looper.getMainLooper()).postDelayed(() -> System.exit(0), 300);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        current = new WeakReference<>(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (EngineService.runningMode != null) showDashboard();
        else showStart();
    }

    // ------------------------------------------------------------------ start screen
    private void showStart() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(24);
        col.setPadding(pad, pad * 2, pad, pad);
        col.setBackgroundColor(Color.parseColor("#0F172A"));

        TextView title = text("OBD Dash", 28, "#F8FAFC");
        col.addView(title);
        col.addView(text("Live data, health check and trips from your car's OBD port.", 15, "#94A3B8"));

        col.addView(spacer(24));
        col.addView(text("Adapter (pair \"OBDII\" in Bluetooth settings first, PIN 1234):", 14, "#CBD5E1"));
        picker = new Spinner(this);
        picker.setBackgroundColor(Color.parseColor("#1E293B"));
        col.addView(picker, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        col.addView(spacer(16));
        Button connect = button("Connect to car", "#0284C7");
        connect.setOnClickListener(v -> startEngine("live"));
        col.addView(connect);

        col.addView(spacer(10));
        Button replay = button("Try with a recorded drive (no car)", "#334155");
        replay.setOnClickListener(v -> startEngine("replay"));
        col.addView(replay);

        col.addView(spacer(10));
        Button bt = button("Open Bluetooth settings", "#334155");
        bt.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)));
        col.addView(bt);

        col.addView(spacer(16));
        status = text("", 14, "#FBBF24");
        col.addView(status);

        col.addView(spacer(24));
        col.addView(text("Read only: never clears codes or changes anything in the car. Ignition ON or engine running. Don't look at the phone while driving.", 12, "#64748B"));

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Color.parseColor("#0F172A"));
        sv.addView(col);
        setContentView(sv);
        fitSystemBars(sv);
        ensurePermissions();
    }

    private void ensurePermissions() {
        List<String> need = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.BLUETOOTH_CONNECT);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.POST_NOTIFICATIONS);
        if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), REQ_PERMS);
        else loadDevices();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        loadDevices();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (picker != null && EngineService.runningMode == null) loadDevices();   // back from Bluetooth settings
    }

    private boolean btAllowed() {
        return Build.VERSION.SDK_INT < 31 || checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
    }

    @SuppressLint("MissingPermission")
    private void loadDevices() {
        devices.clear();
        List<String> names = new ArrayList<>();
        BluetoothAdapter ad = BluetoothAdapter.getDefaultAdapter();
        if (ad == null) { status.setText("This phone has no Bluetooth."); return; }
        if (!btAllowed()) { status.setText("Allow Nearby devices / Bluetooth permission to connect to the adapter."); return; }
        if (!ad.isEnabled()) status.setText("Bluetooth is off. Turn it on, then come back.");
        else status.setText("");
        Set<BluetoothDevice> paired = ad.getBondedDevices();
        int best = -1, score = -1;
        if (paired != null) {
            for (BluetoothDevice d : paired) {
                // OBDII-style adapters are Bluetooth Classic; skip the BLE twin some adapters also advertise
                if (d.getType() == BluetoothDevice.DEVICE_TYPE_LE) continue;
                String n = d.getName() == null ? d.getAddress() : d.getName();
                int s = n.equals("OBDII") ? 3 : n.toUpperCase().matches("^(OBD|ELM|V-?LINK|VGATE|VEEPEAK).*") && !n.toUpperCase().contains("BLE") ? 2 : 0;
                devices.add(d);
                names.add(n + "  (" + d.getAddress() + ")");
                if (s > score) { score = s; best = devices.size() - 1; }
            }
        }
        SharedPreferences p = getSharedPreferences("obd", MODE_PRIVATE);
        String last = p.getString("address", null);
        for (int i = 0; i < devices.size(); i++) if (devices.get(i).getAddress().equals(last)) best = i;
        if (devices.isEmpty()) {
            names.add("No paired adapter: tap Open Bluetooth settings and pair OBDII");
        }
        ArrayAdapter<String> a = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item, names) {
            @Override
            public View getView(int pos, View cv, ViewGroup parent) {
                View v = super.getView(pos, cv, parent);
                ((TextView) v).setTextColor(Color.parseColor("#F8FAFC"));
                return v;
            }
        };
        picker.setAdapter(a);
        if (best >= 0) picker.setSelection(best);
    }

    private void startEngine(String mode) {
        String address = null;
        if ("live".equals(mode)) {
            int i = picker.getSelectedItemPosition();
            if (!btAllowed() || devices.isEmpty() || i < 0 || i >= devices.size()) {
                status.setText("Pair the adapter (OBDII) in Bluetooth settings first, and allow the Bluetooth permission.");
                ensurePermissions();
                return;
            }
            address = devices.get(i).getAddress();
            getSharedPreferences("obd", MODE_PRIVATE).edit().putString("address", address).apply();
        }
        Intent it = new Intent(this, EngineService.class)
                .putExtra(EngineService.EXTRA_MODE, mode)
                .putExtra(EngineService.EXTRA_ADDRESS, address);
        startForegroundService(it);
        showDashboard();
    }

    // ------------------------------------------------------------------ dashboard
    @SuppressLint("SetJavaScriptEnabled")
    private void showDashboard() {
        android.widget.FrameLayout frame = new android.widget.FrameLayout(this);
        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onReceivedError(WebView v, WebResourceRequest req, WebResourceError err) {
                if (req.isForMainFrame()) {          // server still starting: try again shortly
                    pageLoaded = false;
                    ui.postDelayed(() -> web.loadUrl(URL), 1000);
                }
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                if (url != null && url.startsWith("http://127.0.0.1")) {
                    pageLoaded = true;
                    ui.postDelayed(() -> { if (pageLoaded) overlay.setVisibility(View.GONE); }, 300);
                }
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                String u = req.getUrl().toString();
                if (u.startsWith("http://127.0.0.1")) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, req.getUrl())); } catch (Exception ignored) { }
                return true;    // external links (credits etc.) open in the browser
            }
        });
        frame.addView(web);

        overlay = text("Starting the dashboard…", 16, "#F8FAFC");
        overlay.setGravity(Gravity.CENTER);
        overlay.setBackgroundColor(Color.parseColor("#0F172A"));
        overlay.setPadding(dp(24), 0, dp(24), 0);
        frame.addView(overlay, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        frame.setBackgroundColor(Color.parseColor("#0F172A"));
        setContentView(frame);
        fitSystemBars(frame);
        web.loadUrl(URL);
        tickOverlay();
    }

    private void tickOverlay() {
        if (overlay == null || overlay.getVisibility() != View.VISIBLE) return;
        String msg = "Starting the dashboard… (first start takes up to a minute)";
        if (EngineService.pythonError != null) msg = "The dashboard stopped:\n" + EngineService.pythonError;
        else if (EngineService.bridge != null) msg += "\n\n" + EngineService.bridge.summary();
        overlay.setText(msg);
        ui.postDelayed(this::tickOverlay, 1000);
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack();
        else moveTaskToBack(true);       // keep reading in the background; stop from the notification
    }

    // ------------------------------------------------------------------ helpers
    /** targetSdk 35+ is always edge-to-edge: keep content out from under the status and navigation bars. */
    private void fitSystemBars(View root) {
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int l, t, r, btm;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets i = insets.getInsets(android.view.WindowInsets.Type.systemBars()
                        | android.view.WindowInsets.Type.displayCutout() | android.view.WindowInsets.Type.ime());
                l = i.left; t = i.top; r = i.right; btm = i.bottom;
            } else {
                l = insets.getSystemWindowInsetLeft(); t = insets.getSystemWindowInsetTop();
                r = insets.getSystemWindowInsetRight(); btm = insets.getSystemWindowInsetBottom();
            }
            v.setPadding(l, t, r, btm);
            return insets;
        });
        root.requestApplyInsets();
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private View spacer(int h) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(h)));
        return v;
    }

    private TextView text(String t, int sp, String color) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(sp);
        v.setTextColor(Color.parseColor(color));
        return v;
    }

    private Button button(String t, String color) {
        Button b = new Button(this);
        b.setText(t);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setBackgroundColor(Color.parseColor(color));
        return b;
    }
}
