package com.obddash.app.auto

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.util.Log
import com.obddash.app.EngineService

/**
 * "Start automatically in the car": when the phone connects to the car's own Bluetooth (the head unit or
 * hands-free), start reading the OBD adapter in the background, with no tap. Trips then start and end by
 * themselves (the Python engine starts a trip when the engine runs and ends it when it stops).
 *
 * Starting a foreground service from the background is allowed here because the user turns off battery
 * optimisation for the app (and, where possible, the car is linked through CompanionDeviceManager).
 */
object AutoStart {
    private const val TAG = "AutoStart"
    private const val PREFS = "obd"
    const val KEY_ON = "auto_on"
    const val KEY_TRIGGER = "auto_trigger"            // car Bluetooth address
    const val KEY_TRIGGER_NAME = "auto_trigger_name"
    const val KEY_ADAPTER = "address"                 // OBD adapter, saved by the start screen

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun enabled(ctx: Context) = prefs(ctx).getBoolean(KEY_ON, false)
    fun trigger(ctx: Context): String? = prefs(ctx).getString(KEY_TRIGGER, null)
    fun triggerName(ctx: Context): String? = prefs(ctx).getString(KEY_TRIGGER_NAME, null)
    fun adapter(ctx: Context): String? = prefs(ctx).getString(KEY_ADAPTER, null)

    fun setEnabled(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean(KEY_ON, on).apply()
    fun setTrigger(ctx: Context, address: String, name: String) =
        prefs(ctx).edit().putString(KEY_TRIGGER, address).putString(KEY_TRIGGER_NAME, name).apply()

    fun batteryUnrestricted(ctx: Context): Boolean =
        ctx.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(ctx.packageName) == true

    /** The trigger device connected (or appeared): start live reading if it isn't running yet. */
    fun carConnected(ctx: Context, address: String?, how: String) {
        if (!enabled(ctx)) return
        val t = trigger(ctx) ?: return
        if (address != null && !address.equals(t, ignoreCase = true)) return
        val obd = adapter(ctx) ?: run { Log.w(TAG, "no adapter chosen yet"); return }
        if (EngineService.runningMode != null) {
            send(ctx, Intent(ctx, EngineService::class.java).setAction(EngineService.ACTION_CAR_BACK))
            return
        }
        Log.i(TAG, "car connected ($how): starting live reading")
        send(ctx, Intent(ctx, EngineService::class.java)
            .putExtra(EngineService.EXTRA_MODE, "live")
            .putExtra(EngineService.EXTRA_ADDRESS, obd)
            .putExtra(EngineService.EXTRA_AUTO, true), foreground = true)
    }

    /** The car's Bluetooth went away (engine off and door opened, usually): end the trip and stop soon. */
    fun carDisconnected(ctx: Context, address: String?) {
        if (!enabled(ctx) || EngineService.runningMode != "live") return
        val t = trigger(ctx) ?: return
        if (address != null && !address.equals(t, ignoreCase = true)) return
        send(ctx, Intent(ctx, EngineService::class.java).setAction(EngineService.ACTION_CAR_GONE))
    }

    @SuppressLint("NewApi")
    private fun send(ctx: Context, i: Intent, foreground: Boolean = false) {
        try {
            if (foreground && Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
        } catch (e: Exception) {
            // Android refuses background starts when battery optimisation is still on for the app.
            Log.w(TAG, "could not start the reader: $e")
        }
    }
}
