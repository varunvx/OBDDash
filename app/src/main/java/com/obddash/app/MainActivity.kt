package com.obddash.app

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.obddash.app.ui.Adapter
import com.obddash.app.ui.DashApp
import com.obddash.app.ui.ObdTheme
import com.obddash.app.ui.StartScreen
import java.lang.ref.WeakReference

/** Start screen (pick adapter, connect or replay), then the native dashboard. */
class MainActivity : ComponentActivity() {

    private val vm: DashViewModel by viewModels()

    private var running by mutableStateOf(EngineService.runningMode != null)
    private var adapters by mutableStateOf(listOf<Adapter>())
    private var selected by mutableIntStateOf(0)
    private var status by mutableStateOf<String?>(null)

    private val askPerms = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { loadDevices() }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        current = WeakReference(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // Back from the dashboard keeps reading in the background; stop from the menu or the notification.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (running) moveTaskToBack(true) else finish()
            }
        })

        setContent {
            ObdTheme {
                if (running) {
                    DashApp(
                        vm = vm,
                        startupNote = ::startupNote,
                        onBluetoothSettings = ::openBluetoothSettings,
                        onStop = ::stopEngine,
                        onBackToStart = { RestartActivity.restart(this) },
                    )
                } else {
                    StartScreen(
                        adapters = adapters,
                        selected = selected,
                        onSelect = { selected = it },
                        status = status,
                        onConnect = { startEngine("live") },
                        onReplay = { startEngine("replay") },
                        onBluetoothSettings = ::openBluetoothSettings,
                    )
                }
            }
        }
        if (!running) ensurePermissions()
    }

    override fun onResume() {
        super.onResume()
        if (!running) loadDevices()      // back from Bluetooth settings
    }

    private fun startupNote(): String {
        EngineService.pythonError?.let { return "The dashboard stopped:\n$it" }
        val base = "Starting the dashboard… (first start takes up to a minute)"
        return EngineService.bridge?.let { "$base\n\n${it.summary()}" } ?: base
    }

    // ------------------------------------------------------------------ bluetooth

    private fun btAllowed() = Build.VERSION.SDK_INT < 31 ||
        checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    private fun ensurePermissions() {
        val need = buildList {
            if (Build.VERSION.SDK_INT >= 31 && !btAllowed()) add(Manifest.permission.BLUETOOTH_CONNECT)
            if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (need.isNotEmpty()) askPerms.launch(need.toTypedArray()) else loadDevices()
    }

    @SuppressLint("MissingPermission")
    private fun loadDevices() {
        val ad: BluetoothAdapter? = getSystemService(BluetoothManager::class.java)?.adapter
        if (ad == null) { status = "This phone has no Bluetooth."; return }
        if (!btAllowed()) { status = "Allow the Nearby devices (Bluetooth) permission to connect to the adapter."; return }
        status = if (!ad.isEnabled) "Bluetooth is off. Turn it on, then come back." else null

        val list = mutableListOf<Adapter>()
        var best = -1
        var score = -1
        for (d in ad.bondedDevices.orEmpty()) {
            // OBDII-style adapters are Bluetooth Classic; skip the BLE twin some adapters also advertise.
            if (d.type == BluetoothDevice.DEVICE_TYPE_LE) continue
            val n = d.name ?: d.address
            val up = n.uppercase()
            val s = when {
                n == "OBDII" -> 3
                Regex("^(OBD|ELM|V-?LINK|VGATE|VEEPEAK).*").matches(up) && "BLE" !in up -> 2
                else -> 0
            }
            list += Adapter(n, d.address)
            if (s > score) { score = s; best = list.size - 1 }
        }
        val last = getSharedPreferences("obd", MODE_PRIVATE).getString("address", null)
        list.indexOfFirst { it.address == last }.takeIf { it >= 0 }?.let { best = it }
        adapters = list
        selected = best.coerceAtLeast(0)
        if (list.isEmpty() && status == null) status = "No paired adapter. Tap Open Bluetooth settings and pair OBDII."
    }

    private fun startEngine(mode: String) {
        var address: String? = null
        if (mode == "live") {
            val a = adapters.getOrNull(selected)
            if (!btAllowed() || a == null) {
                status = "Pair the adapter (OBDII) in Bluetooth settings first, and allow the Bluetooth permission."
                ensurePermissions()
                return
            }
            address = a.address
            getSharedPreferences("obd", MODE_PRIVATE).edit().putString("address", address).apply()
        }
        startForegroundService(
            Intent(this, EngineService::class.java)
                .putExtra(EngineService.EXTRA_MODE, mode)
                .putExtra(EngineService.EXTRA_ADDRESS, address)
        )
        running = true
    }

    private fun stopEngine() {
        startService(Intent(this, EngineService::class.java).setAction(EngineService.ACTION_STOP))
    }

    private fun openBluetoothSettings() {
        startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
    }

    companion object {
        private var current = WeakReference<MainActivity>(null)

        /** Called by EngineService when the user stops reading: Python can't restart in-process, so the process ends. */
        @JvmStatic
        fun finishAllAndExit() {
            current.get()?.finishAndRemoveTask()
            Handler(Looper.getMainLooper()).postDelayed({ System.exit(0) }, 300)
        }
    }
}
