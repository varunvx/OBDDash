package com.obddash.app.data

import org.json.JSONArray
import org.json.JSONObject

/*
 * Typed views of the JSON the Python dashboard serves (assets/obd/obd_dashboard.py, State.snapshot()).
 * Only the fields the native screens use are parsed; everything is nullable because the car may not
 * report a value yet.
 */

data class Conn(
    val status: String,
    val source: String?,
    val protocol: String?,
    val elmVersion: String?,
    val voltage: Double?,
    val since: Double?,
    val error: String?,
    val pidsPerSec: Double?,
    val replay: Boolean,
    val demo: Boolean,
    val focusUntil: Double?,
    val parkedNote: String?,
)

data class Profile(
    val id: String?,
    val name: String?,
    val short: String?,
    val make: String?,
    val variant: String?,
    val year: Int?,
    val engine: String?,
    val battery: String?,
    val fuelTank: String?,
    val fuelPrice: Double?,
    val currency: String,
    val source: String?,
    val model: String? = null,
    val fuel: String = "petrol",
    val fuelUnit: String = "L",
    val engineCc: Int? = null,
    val cylinders: Int? = null,
    val tank: Double? = null,
    /** No car set up yet: the engine uses generic petrol values. */
    val unset: Boolean = false,
) {
    /** "Petrol", "Diesel", "CNG" ... for labels like "Petrol price". */
    val fuelName: String get() = fuelLabel(fuel)
}

fun fuelLabel(fuel: String?): String = when (fuel) {
    "cng" -> "CNG"; "lpg" -> "LPG"; "diesel" -> "Diesel"; "hybrid" -> "Petrol"; else -> "Petrol"
}

data class Vehicle(
    val vin: String?,
    val maker: String?,
    val calibrationIds: List<String>,
    val cvn: List<String>,
    val ecuNames: List<String>,
    val modelYears: List<Int>,
    val profile: Profile?,
    /** Make guessed from the VIN's first three characters, e.g. "Hyundai". */
    val make: String? = null,
    /** The connected car's VIN belongs to none of the saved cars (and the active one has another VIN). */
    val otherCar: Boolean = false,
)

data class Reading(
    val name: String,
    val desc: String,
    val unit: String,
    val group: String?,
    val mode: Int?,
    val pid: String?,
    val tag: String?,
    val min: Double?,
    val max: Double?,
    val value: Double?,
) {
    /** OBD request shown under the explanation, e.g. "01 0C" or "21 02 byte 12". */
    val code: String
        get() = tag ?: if (mode != null) "%02d %s".format(mode, pid?.let { pidHex(it) } ?: "") else "AT RV"

    private fun pidHex(p: String): String = p.toIntOrNull()?.let { "%02X".format(it) } ?: p
}

data class DerivedValue(val name: String, val desc: String, val value: Double?, val unit: String)

data class ReadinessTest(val name: String, val available: Boolean, val complete: Boolean?)

data class Status(val mil: Boolean?, val dtcCount: Int?, val tests: List<ReadinessTest>)

data class Dtc(val code: String, val desc: String?)

data class Dtcs(val stored: List<Dtc>, val pending: List<Dtc>, val permanent: List<Dtc>, val updated: Double?) {
    val total get() = stored.size + pending.size + permanent.size
}

data class MonitorTest(
    val desc: String,
    val value: Double?,
    val min: Double?,
    val max: Double?,
    val unit: String,
    val passed: Boolean,
)

data class Monitor(val monitor: String, val desc: String?, val tests: List<MonitorTest>) {
    val passed get() = tests.all { it.passed }
}

data class Cylinder(val n: Int, val now: Double?, val avg: Double?, val pass: Boolean)

data class Ident(val label: String, val value: String)

/** A fault code from one of the car's computers. [active] = failing now, pending or confirmed; otherwise only history. */
data class ModuleDtc(val code: String, val desc: String?, val active: Boolean, val flags: List<String>)

data class CarModule(
    val address: String,
    val name: String,
    val present: Boolean,
    val ident: List<Ident>,
    val dtcs: List<ModuleDtc>,
    val dtcMethod: String?,
) {
    val activeDtcs get() = dtcs.filter { it.active }
    val pastDtcs get() = dtcs.filter { !it.active }
}

data class Modules(val running: Boolean, val progress: String?, val list: List<CarModule>, val unsupported: String? = null)

data class FillLast(
    val at: Double?,
    val pumpedL: Double?,
    val estimatedL: Double?,
    val km: Double?,
    val realKmpl: Double?,
    val factor: Double?,
)

data class Fill(val since: Double?, val estL: Double, val km: Double, val last: FillLast?)

data class Trip(
    val started: Double?,
    val ended: Double?,
    val active: Boolean,
    val distanceKm: Double,
    val fuelL: Double,
    val engineS: Double,
    val idleS: Double,
    val movingS: Double,
    val maxSpeed: Double,
    val maxRpm: Double,
    val maxCoolant: Double?,
    val best060: Double?,
    val best0100: Double?,
    val lph: Double?,
    val kmplNow: Double?,
    val avgKmpl: Double?,
    val idleFuelL: Double?,
    val cost: Double,
    val price: Double?,
    val fuelUnit: String = "L",
    val currency: String,
    val method: String?,
    val fill: Fill?,
)

data class InfoItem(val key: String, val desc: String, val value: String)

data class Dash(
    val version: Long,
    val now: Double,
    val conn: Conn,
    val vehicle: Vehicle,
    val live: List<Reading>,
    val derived: List<DerivedValue>,
    val info: List<InfoItem>,
    val status: Status?,
    val statusCycle: Status?,
    val dtcs: Dtcs,
    val mode06: List<Monitor>,
    val modules: Modules,
    val trip: Trip?,
) {
    private val byName = live.associateBy { it.name }
    operator fun get(name: String): Reading? = byName[name]

    /** Per-cylinder misfire counters from Mode 06 (same rule as cylData() in dashboard.html). */
    val cylinders: List<Cylinder>
        get() = mode06.mapNotNull { mon ->
            val m = Regex("^MISFIRE_CYLINDER_(\\d)$").find(mon.monitor) ?: return@mapNotNull null
            val avg = mon.tests.firstOrNull { it.desc.contains("ten", true) }
            val cur = mon.tests.firstOrNull { it.desc.contains("current", true) }
            Cylinder(m.groupValues[1].toInt(), cur?.value, avg?.value, mon.passed)
        }.sortedBy { it.n }
}

data class CarChoice(
    val id: String,
    val name: String,
    val variant: String?,
    val year: Int?,
    val active: Boolean,
    val make: String? = null,
    val model: String? = null,
    val fuel: String? = null,
    /** A bundled car from the recorded drives, not the user's. */
    val sample: Boolean = false,
    /** Linked to a VIN, so it is picked automatically when that car connects. */
    val linked: Boolean = false,
)

data class CarVariant(val name: String, val fuel: String, val engineCc: Int?, val cylinders: Int?, val tank: Double?)

data class CarPreset(val id: String, val make: String, val model: String, val from: Int?, val to: Int?, val variants: List<CarVariant>) {
    val years: String get() = "${from ?: ""}–${to ?: "now"}"
    val title: String get() = "$make $model"
}

data class Highlight(val value: Double?, val at: Double?, val unit: String?)

data class Band(val label: String, val seconds: Double)

data class TripHighlights(
    val topSpeed: Highlight?,
    val maxRpm: Highlight?,
    val hardestAccel: Highlight?,
    val hardestBrake: Highlight?,
    val longestStop: Highlight?,
    val stops: Int?,
    val speedBands: List<Band>,
    val rpmBands: List<Band>,
)

data class SavedTrip(
    val id: String,
    val started: Double,
    val ended: Double,
    val summary: Trip,
    val highlights: TripHighlights?,
    /** Present only when loaded from /api/trips/<id>: "t" plus one array per reading. */
    val series: Map<String, List<Double?>> = emptyMap(),
)

// ---------------------------------------------------------------------- parsing

internal fun JSONObject.dbl(k: String): Double? =
    if (!has(k) || isNull(k)) null else optDouble(k).takeUnless { it.isNaN() }

internal fun JSONObject.str(k: String): String? = if (!has(k) || isNull(k)) null else optString(k)
internal fun JSONObject.int(k: String): Int? = if (!has(k) || isNull(k)) null else optInt(k)
internal fun JSONObject.bool(k: String): Boolean? = if (!has(k) || isNull(k)) null else optBoolean(k)
internal fun JSONObject.obj(k: String): JSONObject? = if (!has(k) || isNull(k)) null else optJSONObject(k)
internal fun JSONObject.arr(k: String): JSONArray = optJSONArray(k) ?: JSONArray()

internal inline fun <T> JSONArray.mapObj(f: (JSONObject) -> T?): List<T> =
    (0 until length()).mapNotNull { i -> optJSONObject(i)?.let(f) }

internal fun JSONArray.strings(): List<String> = (0 until length()).mapNotNull { i -> if (isNull(i)) null else optString(i) }

object Parse {
    fun dash(o: JSONObject): Dash = Dash(
        version = o.optLong("version"),
        now = o.optDouble("now"),
        conn = conn(o.optJSONObject("conn") ?: JSONObject()),
        vehicle = vehicle(o.optJSONObject("vehicle") ?: JSONObject()),
        live = o.arr("live").mapObj(::reading),
        derived = o.arr("derived").mapObj {
            DerivedValue(it.optString("name"), it.optString("desc"), it.dbl("value"), it.optString("unit"))
        },
        info = o.obj("info")?.let { inf ->
            inf.keys().asSequence().mapNotNull { k ->
                inf.optJSONObject(k)?.let { InfoItem(k, it.optString("desc"), it.optString("value")) }
            }.toList()
        } ?: emptyList(),
        status = o.obj("status")?.let(::status),
        statusCycle = o.obj("status_cycle")?.let(::status),
        dtcs = dtcs(o.optJSONObject("dtcs") ?: JSONObject()),
        mode06 = o.arr("mode06").mapObj(::monitor),
        modules = (o.optJSONObject("modules") ?: JSONObject()).let { m ->
            Modules(m.optBoolean("running"), m.str("progress"), m.arr("list").mapObj(::module), m.str("unsupported"))
        },
        trip = o.obj("trip")?.let(::trip),
    )

    private fun conn(c: JSONObject) = Conn(
        status = c.optString("status", "starting"),
        source = c.str("source"),
        protocol = c.str("protocol"),
        elmVersion = c.str("elm_version"),
        voltage = c.dbl("voltage"),
        since = c.dbl("since"),
        error = c.str("error"),
        pidsPerSec = c.dbl("pids_per_sec"),
        replay = c.optBoolean("replay"),
        demo = c.optBoolean("demo"),
        focusUntil = c.dbl("focus_until"),
        parkedNote = c.str("parked_note"),
    )

    private fun vehicle(v: JSONObject) = Vehicle(
        vin = v.str("vin"),
        maker = v.str("maker"),
        calibrationIds = v.arr("calibration_ids").strings(),
        cvn = v.arr("cvn").strings(),
        ecuNames = v.arr("ecu_names").strings(),
        modelYears = v.arr("model_year_candidates").let { a -> (0 until a.length()).map { a.optInt(it) } },
        profile = v.obj("profile")?.let(::profile),
        make = v.str("make"),
        otherCar = v.optBoolean("other_car"),
    )

    private fun profile(p: JSONObject) = Profile(
        id = p.str("id"),
        name = p.str("name"),
        short = p.str("short"),
        make = p.str("make"),
        variant = p.str("variant"),
        year = p.int("year"),
        engine = p.str("engine"),
        battery = p.str("battery"),
        fuelTank = p.str("fuel_tank"),
        fuelPrice = p.dbl("fuel_price"),
        currency = p.optString("currency", "₹"),
        source = p.str("source"),
        model = p.str("model"),
        fuel = p.optString("fuel", "petrol"),
        fuelUnit = p.optString("fuel_unit", "L"),
        engineCc = p.int("engine_cc"),
        cylinders = p.int("cylinders"),
        tank = p.dbl("tank"),
        unset = p.optBoolean("unset"),
    )

    private fun reading(r: JSONObject) = Reading(
        name = r.optString("name"),
        desc = r.optString("desc"),
        unit = r.optString("unit"),
        group = r.str("group"),
        mode = r.int("mode"),
        pid = r.str("pid"),
        tag = r.str("tag"),
        min = r.dbl("min"),
        max = r.dbl("max"),
        value = r.dbl("value"),
    )

    private fun status(s: JSONObject) = Status(
        mil = s.bool("mil"),
        dtcCount = s.int("dtc_count"),
        tests = s.arr("tests").mapObj {
            ReadinessTest(it.optString("name"), it.optBoolean("available"), it.bool("complete"))
        },
    )

    private fun dtcList(a: JSONArray): List<Dtc> = (0 until a.length()).mapNotNull { i ->
        when (val x = a.opt(i)) {
            is JSONArray -> Dtc(x.optString(0), if (x.length() > 1 && !x.isNull(1)) x.optString(1) else null)
            is JSONObject -> Dtc(x.optString("code"), x.str("desc"))
            is String -> Dtc(x, null)
            else -> null
        }
    }

    private fun dtcs(d: JSONObject) = Dtcs(
        stored = dtcList(d.arr("stored")),
        pending = dtcList(d.arr("pending")),
        permanent = dtcList(d.arr("permanent")),
        updated = d.dbl("updated"),
    )

    private fun monitor(m: JSONObject) = Monitor(
        monitor = m.optString("monitor"),
        desc = m.str("desc"),
        tests = m.arr("tests").mapObj {
            MonitorTest(it.optString("desc"), it.dbl("value"), it.dbl("min"), it.dbl("max"), it.optString("unit"), it.optBoolean("passed", true))
        },
    )

    private fun module(m: JSONObject) = CarModule(
        address = m.optString("address"),
        name = m.optString("name"),
        present = m.optBoolean("present"),
        ident = m.arr("ident").mapObj { Ident(it.optString("label"), it.optString("value")) },
        dtcs = m.arr("dtcs").let { a ->
            val uds = m.optString("dtc_method").contains("UDS")
            (0 until a.length()).mapNotNull { i ->
                when (val x = a.opt(i)) {
                    is JSONObject -> {
                        // Older saved scans have no "active": work it out from the UDS status byte.
                        val st = x.optString("status").toIntOrNull(16)
                        val active = if (x.has("active")) x.optBoolean("active") else !(uds && st != null) || (st!! and 0x0D) != 0
                        ModuleDtc(x.optString("code"), x.str("desc"), active,
                            x.optJSONArray("flags")?.let { f -> (0 until f.length()).map { f.optString(it) } }.orEmpty())
                    }
                    is JSONArray -> ModuleDtc(x.optString(0), x.optString(1).ifBlank { null }, true, emptyList())
                    is String -> ModuleDtc(x, null, true, emptyList())
                    else -> null
                }
            }.distinctBy { it.code to it.active }
        },
        dtcMethod = m.str("dtc_method"),
    )

    fun trip(t: JSONObject) = Trip(
        started = t.dbl("started"),
        ended = t.dbl("ended"),
        active = t.optBoolean("active"),
        distanceKm = t.dbl("distance_km") ?: 0.0,
        fuelL = t.dbl("fuel_l") ?: 0.0,
        engineS = t.dbl("engine_s") ?: 0.0,
        idleS = t.dbl("idle_s") ?: 0.0,
        movingS = t.dbl("moving_s") ?: 0.0,
        maxSpeed = t.dbl("max_speed") ?: 0.0,
        maxRpm = t.dbl("max_rpm") ?: 0.0,
        maxCoolant = t.dbl("max_coolant"),
        best060 = t.dbl("best_0_60"),
        best0100 = t.dbl("best_0_100"),
        lph = t.dbl("lph"),
        kmplNow = t.dbl("kmpl_now"),
        avgKmpl = t.dbl("avg_kmpl"),
        idleFuelL = t.dbl("idle_fuel_l"),
        cost = t.dbl("cost") ?: 0.0,
        price = t.dbl("price"),
        fuelUnit = t.optString("fuel_unit", "L"),
        currency = t.optString("currency", "₹"),
        method = t.str("method"),
        fill = t.obj("fill")?.let { f ->
            Fill(
                since = f.dbl("since"),
                estL = f.dbl("est_l") ?: 0.0,
                km = f.dbl("km") ?: 0.0,
                last = f.obj("last")?.let { l ->
                    FillLast(l.dbl("at"), l.dbl("pumped_l"), l.dbl("estimated_l"), l.dbl("km"), l.dbl("real_kmpl"), l.dbl("factor"))
                },
            )
        },
    )

    fun presets(o: JSONObject): List<CarPreset> = o.arr("cars").mapObj { c ->
        CarPreset(c.optString("id"), c.optString("make"), c.optString("model"), c.int("from"), c.int("to"),
            c.arr("variants").mapObj { v -> CarVariant(v.optString("name"), v.optString("fuel", "petrol"), v.int("engine_cc"), v.int("cylinders"), v.dbl("tank")) })
    }

    fun cars(a: JSONArray): List<CarChoice> = a.mapObj {
        CarChoice(it.optString("id"), it.optString("name"), it.str("variant"), it.int("year"), it.optBoolean("active"),
            it.str("make"), it.str("model"), it.str("fuel"), it.optBoolean("sample"), it.optBoolean("linked"))
    }

    private fun highlight(o: JSONObject?): Highlight? =
        o?.let { Highlight(it.dbl("value"), it.dbl("at"), it.str("unit")) }

    private fun bands(a: JSONArray): List<Band> = a.mapObj { Band(it.optString("label"), it.dbl("seconds") ?: 0.0) }

    fun savedTrip(o: JSONObject): SavedTrip {
        val h = o.obj("highlights")
        val series = o.obj("series")?.let { s ->
            s.keys().asSequence().associateWith { k ->
                val a = s.optJSONArray(k) ?: JSONArray()
                (0 until a.length()).map { i -> if (a.isNull(i)) null else a.optDouble(i).takeUnless { it.isNaN() } }
            }
        } ?: emptyMap()
        return SavedTrip(
            id = o.optString("id"),
            started = o.optDouble("started"),
            ended = o.optDouble("ended"),
            summary = trip(o.optJSONObject("summary") ?: JSONObject()),
            highlights = h?.let {
                TripHighlights(
                    topSpeed = highlight(it.obj("top_speed")),
                    maxRpm = highlight(it.obj("max_rpm")),
                    hardestAccel = highlight(it.obj("hardest_accel")),
                    hardestBrake = highlight(it.obj("hardest_brake")),
                    longestStop = highlight(it.obj("longest_stop")),
                    stops = it.int("stops"),
                    speedBands = bands(it.arr("speed_bands")),
                    rpmBands = bands(it.arr("rpm_bands")),
                )
            },
            series = series,
        )
    }
}
