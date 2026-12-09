package com.obddash.app.car

import org.json.JSONObject

/** What the car screen shows, from GET /api/brief. */
data class Brief(
    val status: String?, val replay: Boolean, val car: String?,
    val tripActive: Boolean, val km: Double?, val avgKmpl: Double?, val kmplNow: Double?, val speed: Double?,
    val cost: Double?, val currency: String, val started: Double?, val fuelL: Double?, val lph: Double?,
    val rpm: Double?, val load: Double?, val pedal: Double?, val coolant: Double?, val volts: Double?, val now: Double,
) {
    companion object {
        fun parse(o: JSONObject): Brief {
            fun d(k: String) = if (o.isNull(k) || !o.has(k)) null else o.optDouble(k).takeUnless { it.isNaN() }
            return Brief(
                status = o.optString("status").ifBlank { null }, replay = o.optBoolean("replay"),
                car = if (o.isNull("car")) null else o.optString("car"),
                tripActive = o.optBoolean("trip_active"), km = d("km"), avgKmpl = d("avg_kmpl"), kmplNow = d("kmpl_now"),
                speed = d("speed"), cost = d("cost"), currency = o.optString("currency", "₹"), started = d("started"),
                fuelL = d("fuel_l"), lph = d("lph"), rpm = d("rpm"), load = d("load"), pedal = d("pedal"),
                coolant = d("coolant"), volts = d("volts"), now = d("now") ?: (System.currentTimeMillis() / 1000.0),
            )
        }
    }
}

enum class Tone { GOOD, NEUTRAL, WARN, BAD }

/**
 * Mileage coach: one short hint at a time, chosen from the live values. Keeps a little state (how long the car has
 * been idling, recent instant km/L) so the hint doesn't flicker.
 */
class Coach {
    private var idleSince: Double? = null
    private val recent = ArrayDeque<Double>()

    /** Instant km/L smoothed over the last few seconds (the raw value jumps with every pedal move). */
    var smoothKmpl: Double? = null
        private set

    fun update(b: Brief?): Pair<String, Tone> {
        if (b == null) return "OBD Dash isn't reading the car. Tap Start." to Tone.NEUTRAL
        when (b.status) {
            "parked" -> return "Car is off. Start the engine to begin a trip." to Tone.NEUTRAL
            "connected" -> {}
            else -> return "Connecting to the OBD adapter…" to Tone.NEUTRAL
        }
        val spd = b.speed ?: 0.0
        val rpm = b.rpm ?: 0.0
        b.kmplNow?.let { recent.addLast(it); while (recent.size > 5) recent.removeFirst() } ?: recent.clear()
        smoothKmpl = if (recent.isEmpty()) null else recent.average()

        if (spd < 1 && rpm > 300) {
            val since = idleSince ?: b.now.also { idleSince = it }
            val s = b.now - since
            return if (s > 60) "Idling ${(s / 60).toInt()} min. Switch off if you're waiting." to Tone.WARN
            else "Idling" to Tone.NEUTRAL
        }
        idleSince = null
        val avg = b.avgKmpl
        val now = smoothKmpl
        return when {
            rpm > 3000 -> "Shift up. Keep it under 2,500 rpm." to Tone.BAD
            spd > 90 -> "Ease off. Above 90 km/h costs a lot of fuel." to Tone.WARN
            (b.pedal ?: 0.0) > 55 && spd < 60 -> "Gentle on the pedal." to Tone.WARN
            (b.lph ?: 1.0) < 0.3 && spd > 20 -> "Coasting: no fuel used. Nice." to Tone.GOOD
            avg != null && now != null && now >= avg * 1.1 -> "Better than your trip average. Keep it steady." to Tone.GOOD
            avg != null && now != null && now < avg * 0.6 && spd > 10 -> "Using more than usual. Lift off a little." to Tone.WARN
            else -> "Steady speed, early gear changes." to Tone.NEUTRAL
        }
    }
}
