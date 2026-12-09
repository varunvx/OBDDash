package com.obddash.app.car

import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.util.Log
import android.view.Surface
import androidx.car.app.AppManager
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarColor
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.validation.HostValidator
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.obddash.app.EngineService
import com.obddash.app.auto.AutoStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * OBD Dash in Android Auto: one glanceable driving screen (speed, mileage now vs trip average, a coaching hint and
 * trip totals), drawn on the car display. It is declared as a navigation app because only those may draw their own
 * screen; it never navigates. Personal, sideloaded use: Android Auto must allow unknown sources (developer settings).
 */
class ObdCarAppService : CarAppService() {
    override fun createHostValidator(): HostValidator = HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
    override fun onCreateSession(): Session = object : Session() {
        override fun onCreateScreen(intent: Intent): Screen = DriveScreen(carContext)
    }
}

class DriveScreen(ctx: CarContext) : Screen(ctx), DefaultLifecycleObserver {
    private var surface: Surface? = null
    private var area = Rect()
    private val coach = Coach()
    private var brief: Brief? = null
    private var hint = "" to Tone.NEUTRAL
    private var running = EngineService.runningMode != null
    private var loop: Job? = null

    private val callback = object : SurfaceCallback {
        override fun onSurfaceAvailable(c: SurfaceContainer) {
            surface = c.surface
            if (area.isEmpty) area = Rect(0, 0, c.width, c.height)
            render()
        }
        override fun onVisibleAreaChanged(r: Rect) { area = Rect(r); render() }
        override fun onStableAreaChanged(r: Rect) {}
        override fun onSurfaceDestroyed(c: SurfaceContainer) { surface = null }
    }

    init { lifecycle.addObserver(this) }

    override fun onCreate(owner: LifecycleOwner) {
        carContext.getCarService(AppManager::class.java).setSurfaceCallback(callback)
    }

    override fun onStart(owner: LifecycleOwner) {
        loop = lifecycleScope.launch {
            while (isActive) {
                brief = withContext(Dispatchers.IO) { fetch() }
                hint = coach.update(brief)
                val nowRunning = brief != null || EngineService.runningMode != null
                if (nowRunning != running) { running = nowRunning; invalidate() }
                render()
                delay(1000)
            }
        }
    }

    override fun onStop(owner: LifecycleOwner) { loop?.cancel() }

    private fun fetch(): Brief? = try {
        val c = URL("http://127.0.0.1:${EngineService.HTTP_PORT}/api/brief").openConnection() as HttpURLConnection
        c.connectTimeout = 800; c.readTimeout = 1500
        try { Brief.parse(JSONObject(c.inputStream.bufferedReader().readText())) } finally { c.disconnect() }
    } catch (_: Exception) { null }

    private fun render() {
        val s = surface ?: return
        if (!s.isValid || area.isEmpty) return
        try {
            val canvas = if (Build.VERSION.SDK_INT >= 26) s.lockHardwareCanvas() else s.lockCanvas(null)
            try {
                CarDashRenderer.draw(canvas, area, brief, coach.smoothKmpl, hint)
            } finally {
                s.unlockCanvasAndPost(canvas)
            }
        } catch (e: Exception) {
            Log.w("DriveScreen", "draw: $e")
        }
    }

    override fun onGetTemplate(): Template {
        val strip = ActionStrip.Builder()
        if (!running) {
            strip.addAction(Action.Builder().setTitle("Start").setBackgroundColor(CarColor.GREEN)
                .setOnClickListener { startReading() }.build())
        } else {
            // Trips start and stop with the engine; this is only an override to split a trip.
            strip.addAction(Action.Builder().setTitle("New trip")
                .setOnClickListener { post("/api/trip/end", "/api/trip/start") }.build())
        }
        return NavigationTemplate.Builder()
            .setActionStrip(strip.build())
            .setBackgroundColor(CarColor.createCustom(0xFF0C0F14.toInt(), 0xFF0C0F14.toInt()))
            .build()
    }

    /** Start live reading with the adapter chosen on the phone. */
    private fun startReading() {
        val adapter = AutoStart.adapter(carContext)
        if (adapter == null) {
            hint = "Connect once from the phone app first." to Tone.WARN; render(); return
        }
        try {
            carContext.startForegroundService(
                Intent(carContext, EngineService::class.java)
                    .putExtra(EngineService.EXTRA_MODE, "live")
                    .putExtra(EngineService.EXTRA_ADDRESS, adapter)
            )
            running = true
            invalidate()
        } catch (e: Exception) {
            hint = "Couldn't start: open OBD Dash on the phone." to Tone.WARN; render()
        }
    }

    /** POSTs the paths one after the other. */
    private fun post(vararg paths: String) = lifecycleScope.launch(Dispatchers.IO) {
        for (path in paths) runCatching {
            val c = URL("http://127.0.0.1:${EngineService.HTTP_PORT}$path").openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.connectTimeout = 1000; c.responseCode; c.disconnect()
        }
    }
}
