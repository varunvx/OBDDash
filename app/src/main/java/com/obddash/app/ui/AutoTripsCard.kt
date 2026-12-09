package com.obddash.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.companion.AssociationRequest
import android.companion.BluetoothDeviceFilter
import android.companion.CompanionDeviceManager
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.obddash.app.auto.AutoStart

/**
 * Settings for hands-free trips: start reading when the phone connects to the car's Bluetooth, keep running in
 * the background, and record the route with GPS.
 */
@Composable
fun AutoTripsCard() {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }            // re-read permissions when the user comes back
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    @Suppress("UNUSED_EXPRESSION") tick

    val on = AutoStart.enabled(ctx)
    val trigger = AutoStart.triggerName(ctx)
    val battery = AutoStart.batteryUnrestricted(ctx)
    val fine = granted(ctx, Manifest.permission.ACCESS_FINE_LOCATION)
    val always = Build.VERSION.SDK_INT < 29 || granted(ctx, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
    val hasAdapter = AutoStart.adapter(ctx) != null

    val askBackground = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { tick++ }
    val linkResult = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { tick++ }

    PanelCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Start automatically in the car", style = MaterialTheme.typography.titleMedium)
                Text(
                    "When your phone connects to the car's Bluetooth, OBD Dash starts reading by itself. A trip starts when " +
                        "the engine runs and is saved when it stops, even with the phone locked or another app open.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            Switch(checked = on, enabled = trigger != null && hasAdapter, onCheckedChange = {
                AutoStart.setEnabled(ctx, it); tick++
            })
        }
        if (!hasAdapter) Note("Connect to the car once from the start screen first, so the app knows your OBD adapter.")
        Spacer(Modifier.padding(top = 8.dp))
        CarPicker(ctx, trigger) { addr, name ->
            AutoStart.setTrigger(ctx, addr, name)
            AutoStart.setEnabled(ctx, true)
            tick++
            link(ctx, addr) { sender -> linkResult.launch(IntentSenderRequest.Builder(sender).build()) }
        }
        Step(Icons.Filled.BatteryChargingFull, "Run in the background", battery,
            if (battery) "Battery optimisation is off for OBD Dash." else "Needed so Android lets the app start and keep running by itself.") {
            @SuppressLint("BatteryLife")
            val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
            runCatching { ctx.startActivity(i) }.onFailure { ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        }
        Step(Icons.Filled.LocationOn, "Trip route on a map", fine && always,
            when {
                !fine -> "Allow location so each trip records where you drove, with the mileage at each point."
                !always -> "Choose \"Allow all the time\" so the route is also recorded when the app started by itself."
                else -> "GPS is used only while a trip is running."
            }) {
            if (!fine) askLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            else if (Build.VERSION.SDK_INT >= 29) askBackground.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }
    }
}

@Composable
private fun Note(t: String) = Text(t, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
    modifier = Modifier.padding(top = 6.dp))

@Composable
private fun Step(icon: ImageVector, title: String, done: Boolean, sub: String, onFix: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (done) Icons.Filled.CheckCircle else icon, null,
            tint = if (done) LocalStatus.current.good else MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!done) {
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = onFix) { Text("Allow") }
        }
    }
}

@SuppressLint("MissingPermission")
@Composable
private fun CarPicker(ctx: Context, current: String?, onPick: (String, String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val adapter = AutoStart.adapter(ctx)
    val devices = remember(open) {
        runCatching {
            ctx.getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty()
                .filter { it.address != adapter && it.type != BluetoothDevice.DEVICE_TYPE_LE }
                .map { (it.name ?: it.address) to it.address }
                .filterNot { (n, _) -> n.uppercase().startsWith("OBD") }
                .sortedBy { it.first.lowercase() }
        }.getOrDefault(emptyList())
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (current != null) Icons.Filled.CheckCircle else Icons.Filled.Bluetooth, null,
            tint = if (current != null) LocalStatus.current.good else MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Car's Bluetooth", style = MaterialTheme.typography.bodyLarge)
            Text(current ?: "Pick your car's audio / hands-free from the paired devices.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Column {
            OutlinedButton(onClick = { open = true }) { Text(if (current == null) "Pick" else "Change") }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                if (devices.isEmpty()) DropdownMenuItem(text = { Text("No paired devices: pair the car in Bluetooth settings") }, onClick = { open = false })
                devices.forEach { (name, addr) ->
                    DropdownMenuItem(text = { Text(name) }, onClick = { open = false; onPick(addr, name) })
                }
            }
        }
    }
}

private fun granted(ctx: Context, p: String) = ctx.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

/**
 * Best effort: link the car with CompanionDeviceManager, so Android reports when it connects (Android 12+) and
 * lets the app start from the background. Without it, the Bluetooth broadcast + no battery optimisation still work.
 */
@SuppressLint("MissingPermission")
private fun link(ctx: Context, address: String, confirm: (IntentSender) -> Unit) {
    if (Build.VERSION.SDK_INT < 33) return
    val cdm = ctx.getSystemService(CompanionDeviceManager::class.java) ?: return
    runCatching {
        if (cdm.myAssociations.any { it.deviceMacAddress?.toString().equals(address, true) }) {
            observe(cdm, address); return
        }
        val req = AssociationRequest.Builder()
            .addDeviceFilter(BluetoothDeviceFilter.Builder().setAddress(address).build())
            .setSingleDevice(true)
            .build()
        cdm.associate(req, ctx.mainExecutor, object : CompanionDeviceManager.Callback() {
            override fun onAssociationPending(sender: IntentSender) = confirm(sender)
            override fun onAssociationCreated(info: android.companion.AssociationInfo) = observe(cdm, address)
            override fun onFailure(error: CharSequence?) {}
        })
    }
}

@Suppress("DEPRECATION")
private fun observe(cdm: CompanionDeviceManager, address: String) {
    runCatching { cdm.startObservingDevicePresence(address) }
}
