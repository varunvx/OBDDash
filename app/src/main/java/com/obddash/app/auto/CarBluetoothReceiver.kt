package com.obddash.app.auto

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

/** Bluetooth link to the car's head unit came up / went down. (ACL broadcasts may be received from the manifest.) */
class CarBluetoothReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val dev: BluetoothDevice? = if (Build.VERSION.SDK_INT >= 33)
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        else @Suppress("DEPRECATION") intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        val addr = dev?.address ?: return
        when (intent.action) {
            BluetoothDevice.ACTION_ACL_CONNECTED -> AutoStart.carConnected(ctx, addr, "bluetooth")
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> AutoStart.carDisconnected(ctx, addr)
        }
    }
}
