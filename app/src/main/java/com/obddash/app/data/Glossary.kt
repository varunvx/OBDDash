package com.obddash.app.data

import android.content.Context
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/** Plain-English wording shared with the web dashboard (assets/glossary.json, made by tools/make_glossary.js). */
class Glossary(private val root: JSONObject) {
    data class Entry(val label: String, val info: String?, val normal: String?, val group: String?, val more: Boolean)
    data class Topic(val title: String, val text: String)
    data class ModuleName(val name: String, val what: String)

    private fun section(k: String) = root.optJSONObject(k) ?: JSONObject()

    fun field(name: String): Entry? = section("F").optJSONObject(name)?.let {
        Entry(it.optString("label"), it.str("info"), it.str("normal"), it.str("group"), it.optBoolean("more"))
    }

    fun derived(name: String): Entry? = section("DERIVED").optJSONObject(name)?.let {
        Entry(it.optString("label"), it.str("info"), null, "Calculated", false)
    }

    fun topic(key: String): Topic? = section("INFO").optJSONObject(key)?.let { Topic(it.optString("t"), it.optString("d")) }
    fun readiness(name: String): String = section("READY").optString(name, name)
    fun monitor(name: String): String = section("MON").str(name)
        ?: name.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }

    fun module(address: String): ModuleName? = section("MODNAME").optJSONArray(address)?.let {
        ModuleName(it.optString(0), it.optString(1))
    }

    fun label(r: Reading): String = field(r.name)?.label ?: r.desc.ifBlank { r.name }

    companion object {
        /** Order of the groups on the Live screen (GROUPS in dashboard.html). */
        val GROUP_ORDER = listOf("Engine", "Driving", "Fuel & air", "Exhaust", "Temperatures", "Electrical", "History")

        fun load(ctx: Context): Glossary = Glossary(
            JSONObject(ctx.assets.open("glossary.json").bufferedReader(Charsets.UTF_8).use { it.readText() })
        )
    }
}

// ---------------------------------------------------------------------- formatting

object Fmt {
    fun num(v: Double?, unit: String = "", name: String = ""): String {
        if (v == null) return "—"
        if (name == "RUN_TIME") return dur(v)
        val a = abs(v)
        return when {
            unit == "rpm" || unit == "km/h" || unit == "km" && a >= 100 -> "%,d".format(v.roundToLong())
            unit == "V" -> "%.1f".format(v)
            unit == "°C" || unit == "kPa" -> "%.0f".format(v)
            unit == "λ" -> "%.2f".format(v)
            a >= 1000 -> "%,d".format(v.roundToLong())
            a >= 100 -> "%.0f".format(v)
            a >= 10 -> "%.1f".format(v)
            a == 0.0 -> "0"
            else -> "%.2f".format(v)
        }
    }

    fun dur(seconds: Double?): String {
        if (seconds == null) return "—"
        val s = seconds.roundToLong().coerceAtLeast(0)
        val h = s / 3600
        val m = s % 3600 / 60
        return when {
            h > 0 -> "${h}h ${m}m"
            m > 0 -> "${m}m ${s % 60}s"
            else -> "${s}s"
        }
    }

    fun ago(t: Double?, now: Double = System.currentTimeMillis() / 1000.0): String {
        if (t == null) return "never"
        val d = (now - t).coerceAtLeast(0.0)
        return when {
            d < 10 -> "just now"
            d < 90 -> "${d.roundToLong()} s ago"
            d < 5400 -> "${(d / 60).roundToLong()} min ago"
            d < 172800 -> "${(d / 3600).roundToLong()} h ago"
            else -> "${(d / 86400).roundToLong()} days ago"
        }
    }

    fun date(t: Double): String = SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(Date((t * 1000).toLong()))
    fun time(t: Double): String = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date((t * 1000).toLong()))
    fun clock(t: Double): String = SimpleDateFormat("h:mm:ss a", Locale.getDefault()).format(Date((t * 1000).toLong()))

    fun elapsed(s: Double): String {
        val x = s.roundToLong().coerceAtLeast(0)
        val h = x / 3600
        val m = x % 3600 / 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, x % 60) else "%d:%02d".format(m, x % 60)
    }

    fun money(cur: String, v: Double): String = cur + if (v < 10) "%.2f".format(v) else "%,d".format(v.roundToLong())

    fun fuel(l: Double): Pair<String, String> = if (l < 1) "%d".format((l * 1000).roundToLong()) to "ml" else "%.2f".format(l) to "L"
}
