package com.obddash.app.auto

import android.companion.AssociationInfo
import android.companion.CompanionDeviceService
import android.os.Build
import androidx.annotation.RequiresApi

/** CompanionDeviceManager tells us when the linked car Bluetooth connects or disconnects (Android 12+). */
@RequiresApi(31)
class CarPresenceService : CompanionDeviceService() {
    @Deprecated("Android 12 callback")
    override fun onDeviceAppeared(address: String) = AutoStart.carConnected(this, address, "companion")

    @Deprecated("Android 12 callback")
    override fun onDeviceDisappeared(address: String) = AutoStart.carDisconnected(this, address)

    @RequiresApi(33)
    override fun onDeviceAppeared(info: AssociationInfo) =
        AutoStart.carConnected(this, info.deviceMacAddress?.toString(), "companion")

    @RequiresApi(33)
    override fun onDeviceDisappeared(info: AssociationInfo) =
        AutoStart.carDisconnected(this, info.deviceMacAddress?.toString())
}
