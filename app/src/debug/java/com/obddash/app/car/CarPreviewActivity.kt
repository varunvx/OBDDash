package com.obddash.app.car

import android.app.Activity
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.SurfaceHolder
import android.view.SurfaceView
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/** Debug only: draws the Android Auto driving screen on the phone, at an 800x480 car-display shape. */
class CarPreviewActivity : Activity() {
    private val coach = Coach()
    private var brief: Brief? = null
    private var hint = "" to Tone.NEUTRAL
    private lateinit var view: SurfaceView
    private val h = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        view = SurfaceView(this)
        setContentView(view)
        view.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) = tick()
            override fun surfaceChanged(holder: SurfaceHolder, f: Int, w: Int, hh: Int) = draw()
            override fun surfaceDestroyed(holder: SurfaceHolder) { h.removeCallbacksAndMessages(null) }
        })
    }

    private fun tick() {
        thread {
            brief = try {
                val c = URL("http://127.0.0.1:8327/api/brief").openConnection() as HttpURLConnection
                c.connectTimeout = 800
                Brief.parse(JSONObject(c.inputStream.bufferedReader().readText())).also { c.disconnect() }
            } catch (_: Exception) { null }
            hint = coach.update(brief)
            h.post { draw(); h.postDelayed({ tick() }, 1000) }
        }
    }

    private fun draw() {
        val holder = view.holder
        val c = holder.lockCanvas() ?: return
        try {
            val w = c.width; val hh = c.height
            val ch = minOf(hh, w * 480 / 800); val cw = ch * 800 / 480
            val r = Rect((w - cw) / 2, (hh - ch) / 2, (w - cw) / 2 + cw, (hh - ch) / 2 + ch)
            c.drawColor(android.graphics.Color.BLACK)
            c.save(); c.clipRect(r)
            CarDashRenderer.draw(c, r, brief, coach.smoothKmpl, hint)
            c.restore()
        } finally {
            holder.unlockCanvasAndPost(c)
        }
    }
}
