package com.obddash.app.auto

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * Runs beside the Python engine in EngineService (live mode):
 * - every few seconds reads /api/brief and shows the trip in the notification;
 * - while a trip is running, sends the phone's GPS position to /api/gps about once a second, so every second
 *   of the trip has a position next to speed, fuel flow and km/L. GPS is off when no trip is running.
 */
class TripCompanion(private val ctx: Context, private val notify: (title: String, text: String) -> Unit) {
    private val thread = HandlerThread("trip-companion").apply { start() }
    private val h = Handler(thread.looper)
    private var gpsOn = false
    @Volatile private var stopped = false
    private var lastText = ""

    private val listener = object : LocationListener {
        override fun onLocationChanged(l: Location) = sendFix(l)
        @Deprecated("old API") override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
        override fun onProviderEnabled(p: String) {}
        override fun onProviderDisabled(p: String) {}
    }

    fun start() { h.post(poll) }

    fun stop() {
        stopped = true
        h.post { gps(false); thread.quitSafely() }
    }

    private val poll = object : Runnable {
        override fun run() {
            if (stopped) return
            try {
                val b = JSONObject(get("/api/brief"))
                val trip = b.optBoolean("trip_active")
                gps(trip)
                val (title, text) = describe(b, trip)
                if (text != lastText) { notify(title, text); lastText = text }
            } catch (_: Exception) {
                // dashboard still starting
            }
            h.postDelayed(this, 5000)
        }
    }

    private fun describe(b: JSONObject, trip: Boolean): Pair<String, String> {
        val status = b.optString("status")
        if (trip) {
            val km = b.optDouble("km", 0.0)
            val avg = if (b.isNull("avg_kmpl")) null else b.optDouble("avg_kmpl")
            val cur = b.optString("currency", "")
            val cost = if (b.isNull("cost")) null else b.optDouble("cost")
            val parts = mutableListOf(String.format(Locale.US, "%.1f km", km))
            avg?.let { parts += String.format(Locale.US, "%.1f km/L", it) }
            cost?.let { parts += String.format(Locale.US, "%s%.0f", cur, it) }
            if (!gpsAllowed()) parts += "no GPS permission"
            return "Trip in progress" to parts.joinToString(" · ")
        }
        return when (status) {
            "parked" -> "Waiting for the engine" to "Car is off. A trip starts by itself when you start the engine."
            "connected" -> "Connected to your car" to "A trip starts when the engine runs."
            else -> "OBD Dash is reading your car" to "Connecting to the adapter…"
        }
    }

    private fun gpsAllowed() =
        ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    private fun gps(on: Boolean) {
        if (on == gpsOn) return
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return
        if (on) {
            if (!gpsAllowed()) return
            try {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener, thread.looper)
                gpsOn = true
                Log.i(TAG, "GPS on for the trip")
            } catch (e: Exception) {
                Log.w(TAG, "GPS: $e")
            }
        } else {
            lm.removeUpdates(listener)
            gpsOn = false
            Log.i(TAG, "GPS off")
        }
    }

    private fun sendFix(l: Location) {
        val q = StringBuilder("/api/gps?lat=${l.latitude}&lon=${l.longitude}")
        if (l.hasSpeed()) q.append("&speed=${l.speed * 3.6}")              // m/s -> km/h
        if (l.hasAltitude()) q.append("&alt=${l.altitude}")
        if (l.hasAccuracy()) q.append("&acc=${l.accuracy}")
        try { post(q.toString()) } catch (_: Exception) { }
    }

    private fun get(path: String) = call(path, "GET")
    private fun post(path: String) = call(path, "POST")

    private fun call(path: String, method: String): String {
        val c = URL("http://127.0.0.1:8327$path").openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 2000
        c.readTimeout = 3000
        try {
            return c.inputStream.bufferedReader().readText()
        } finally {
            c.disconnect()
        }
    }

    companion object { private const val TAG = "TripCompanion" }
}
