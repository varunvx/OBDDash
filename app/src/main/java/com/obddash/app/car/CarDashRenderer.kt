package com.obddash.app.car

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Draws the driving screen on a Canvas (the Android Auto surface, or the phone preview). Big, high-contrast,
 * glanceable: speed on the left, mileage now and a coaching hint in the middle, trip totals along the bottom.
 */
object CarDashRenderer {
    private val BG = Color.rgb(12, 15, 20)
    private val PANEL = Color.rgb(27, 32, 40)
    private val DIM = Color.rgb(150, 160, 175)
    private val TEXT = Color.WHITE
    private val TRACK = Color.rgb(45, 52, 63)

    fun kmplColor(k: Double?): Int = when {
        k == null -> Color.rgb(150, 150, 150)
        k < 8 -> Color.rgb(239, 83, 80)
        k < 12 -> Color.rgb(255, 152, 0)
        k < 16 -> Color.rgb(205, 220, 57)
        k < 20 -> Color.rgb(102, 187, 106)
        else -> Color.rgb(38, 166, 154)
    }

    private fun toneColor(t: Tone) = when (t) {
        Tone.GOOD -> Color.rgb(46, 125, 50)
        Tone.NEUTRAL -> Color.rgb(55, 71, 79)
        Tone.WARN -> Color.rgb(230, 126, 34)
        Tone.BAD -> Color.rgb(198, 40, 40)
    }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bold = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)

    fun draw(c: Canvas, area: Rect, b: Brief?, kmplNow: Double?, hint: Pair<String, Tone>) {
        c.drawColor(BG)
        val w = area.width().toFloat()
        val h = area.height().toFloat()
        val x0 = area.left.toFloat()
        val y0 = area.top.toFloat()
        val pad = h * 0.04f
        val u = min(w / 16f, h / 9f)                  // layout unit, keeps proportions on any screen

        // ---------------- status line
        text(c, (b?.car ?: "OBD Dash"), x0 + pad, y0 + pad + u * 0.45f, u * 0.42f, DIM)
        val status = when {
            b == null -> "Not reading"
            b.replay -> "Recorded drive"
            b.status == "connected" -> if (b.tripActive) "Trip in progress" else "Connected"
            b.status == "parked" -> "Car off"
            else -> "Connecting…"
        } + (b?.coolant?.let { "  ·  engine ${it.toInt()}°C" } ?: "")
        text(c, status, x0 + w - pad, y0 + pad + u * 0.45f, u * 0.42f, DIM, align = Paint.Align.RIGHT)

        val top = y0 + pad + u * 0.9f
        val bottomH = u * 2.1f
        val bottom = y0 + h - pad - bottomH

        // ---------------- speed gauge (left)
        val gSize = min(w * 0.36f, bottom - top - pad * 0.5f)
        val gx = x0 + pad + gSize / 2f
        val gy = top + gSize / 2f
        val spd = b?.speed ?: 0.0
        arcGauge(c, gx, gy, gSize / 2f, (spd / 160.0).toFloat(), Color.rgb(100, 181, 246), u * 0.32f)
        text(c, if (b?.speed != null) "${spd.toInt()}" else "–", gx, gy + u * 0.55f, u * 1.7f, TEXT, bold, Paint.Align.CENTER)
        text(c, "km/h", gx, gy + u * 1.15f, u * 0.42f, DIM, align = Paint.Align.CENTER)
        b?.rpm?.let {
            val rc = if (it > 3000) Color.rgb(239, 83, 80) else DIM
            text(c, String.format(Locale.US, "%,d rpm", it.toInt()), gx, gy + gSize * 0.42f, u * 0.4f, rc, align = Paint.Align.CENTER)
        }

        // ---------------- mileage now + coach (right)
        val rx = x0 + pad + gSize + pad * 1.5f
        val rw = x0 + w - pad - rx
        val idle = b != null && (b.speed ?: 0.0) < 1 && (b.rpm ?: 0.0) > 300
        text(c, if (idle) "FUEL NOW" else "MILEAGE NOW", rx, top + u * 0.45f, u * 0.38f, DIM)
        val big = when {
            idle -> b?.lph?.let { String.format(Locale.US, "%.1f", it) } ?: "–"
            kmplNow != null -> String.format(Locale.US, "%.1f", kmplNow)
            else -> "–"
        }
        val bigUnit = if (idle) "L/h idling" else "km/L"
        val col = if (idle) Color.rgb(150, 150, 150) else kmplColor(kmplNow)
        val bigSize = u * 1.9f
        p.typeface = bold; p.textSize = bigSize
        val bw = p.measureText(big)
        text(c, big, rx, top + u * 0.5f + bigSize * 0.85f, bigSize, col, bold)
        text(c, bigUnit, rx + bw + u * 0.25f, top + u * 0.5f + bigSize * 0.85f, u * 0.5f, DIM)

        // now vs trip average bar
        val barY = top + u * 0.5f + bigSize + u * 0.35f
        val avg = b?.avgKmpl
        val scale = 25.0
        p.typeface = Typeface.DEFAULT
        round(c, rx, barY, rw, u * 0.28f, TRACK)
        kmplNow?.takeIf { !idle }?.let { round(c, rx, barY, (rw * min(it / scale, 1.0)).toFloat(), u * 0.28f, kmplColor(it)) }
        avg?.let {
            val ax = rx + (rw * min(it / scale, 1.0)).toFloat()
            p.color = TEXT; p.strokeWidth = u * 0.07f
            c.drawLine(ax, barY - u * 0.15f, ax, barY + u * 0.43f, p)
            text(c, String.format(Locale.US, "trip avg %.1f", it), min(ax, rx + rw - u * 2.4f), barY + u * 0.85f, u * 0.34f, DIM)
        }

        // coach pill
        val pillY = barY + u * 1.15f
        val pillH = max(u * 1.05f, min(bottom - pillY - pad * 0.5f, u * 1.4f))
        if (pillH > u * 0.6f) {
            round(c, rx, pillY, rw, pillH, toneColor(hint.second), radius = pillH / 2.2f)
            fitText(c, hint.first, rx + u * 0.45f, pillY + pillH / 2f + u * 0.17f, rw - u * 0.9f, u * 0.5f, TEXT)
        }

        // ---------------- trip tiles (bottom)
        val tiles = listOf(
            "Trip avg" to (avg?.let { String.format(Locale.US, "%.1f", it) } ?: "–") + " km/L",
            "Distance" to (b?.km?.let { String.format(Locale.US, "%.1f", it) } ?: "–") + " km",
            "Cost" to (b?.cost?.let { (b.currency) + String.format(Locale.US, "%.0f", it) } ?: "–"),
            "Time" to (b?.let { t -> if (t.tripActive && t.started != null) dur(t.now - t.started) else "–" } ?: "–"),
        )
        val gap = u * 0.3f
        val tw = (w - pad * 2 - gap * (tiles.size - 1)) / tiles.size
        tiles.forEachIndexed { i, (label, value) ->
            val tx = x0 + pad + i * (tw + gap)
            round(c, tx, bottom, tw, bottomH, PANEL, radius = u * 0.35f)
            text(c, label, tx + u * 0.35f, bottom + u * 0.65f, u * 0.36f, DIM)
            fitText(c, value, tx + u * 0.35f, bottom + u * 1.6f, tw - u * 0.7f, u * 0.75f, TEXT, bold)
        }
    }

    private fun dur(s: Double): String {
        val m = (s / 60).toInt()
        return if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m"
    }

    private fun arcGauge(c: Canvas, cx: Float, cy: Float, r: Float, frac: Float, color: Int, stroke: Float) {
        val box = RectF(cx - r + stroke, cy - r + stroke, cx + r - stroke, cy + r - stroke)
        p.style = Paint.Style.STROKE; p.strokeWidth = stroke; p.strokeCap = Paint.Cap.ROUND
        p.color = TRACK
        c.drawArc(box, 135f, 270f, false, p)
        p.color = color
        if (frac > 0.005f) c.drawArc(box, 135f, 270f * frac.coerceIn(0f, 1f), false, p)
        p.style = Paint.Style.FILL
    }

    private fun round(c: Canvas, x: Float, y: Float, w: Float, h: Float, color: Int, radius: Float = h / 2f) {
        if (w <= 0f) return
        p.style = Paint.Style.FILL; p.color = color
        c.drawRoundRect(RectF(x, y, x + w, y + h), radius, radius, p)
    }

    private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int,
                     face: Typeface = Typeface.DEFAULT, align: Paint.Align = Paint.Align.LEFT) {
        p.style = Paint.Style.FILL; p.color = color; p.textSize = size; p.typeface = face; p.textAlign = align
        c.drawText(s, x, y, p)
        p.textAlign = Paint.Align.LEFT
    }

    /** Draws [s] shrunk to fit [maxW]. */
    private fun fitText(c: Canvas, s: String, x: Float, y: Float, maxW: Float, size: Float, color: Int, face: Typeface = Typeface.DEFAULT) {
        p.typeface = face; p.textSize = size
        val m = p.measureText(s)
        text(c, s, x, y, if (m > maxW) size * maxW / m else size, color, face)
    }
}
