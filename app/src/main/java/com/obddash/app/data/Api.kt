package com.obddash.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Talks to the Python dashboard server that EngineService runs inside the app (127.0.0.1:8327).
 * Every call here only reads data or changes the dashboard's own bookkeeping (trips, fill-ups,
 * car profile). Nothing reaches the car except the read-only polling the Python side already does.
 */
object Api {
    const val PORT = 8327
    const val BASE = "http://127.0.0.1:$PORT"

    private fun open(path: String, method: String = "GET", readTimeoutMs: Int = 10_000): HttpURLConnection =
        (URL(BASE + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 3_000
            readTimeout = readTimeoutMs
            useCaches = false
            if (method == "POST") {
                doOutput = true
                setFixedLengthStreamingMode(0)
            }
        }

    private suspend fun call(path: String, method: String = "GET"): String = withContext(Dispatchers.IO) {
        val c = open(path, method)
        try {
            if (method == "POST") c.outputStream.close()
            val code = c.responseCode
            val body = (if (code < 400) c.inputStream else c.errorStream)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code >= 400) throw ApiError(code, body)
            body
        } finally {
            c.disconnect()
        }
    }

    class ApiError(val code: Int, body: String) : Exception(
        runCatching { JSONObject(body).optString("error") }.getOrNull()?.takeIf { it.isNotBlank() } ?: "HTTP $code"
    )

    suspend fun stateWithHistory(): Pair<Dash, JSONObject?> {
        val o = JSONObject(call("/api/state?history=1"))
        return Parse.dash(o) to o.optJSONObject("history")
    }

    /** Server-sent events: one full state snapshot each time the reader updates it (about every second). */
    fun stream(): Flow<Dash> = flow {
        val c = open("/api/stream", readTimeoutMs = 30_000)
        try {
            BufferedReader(InputStreamReader(c.inputStream, Charsets.UTF_8), 1 shl 16).use { r ->
                while (true) {
                    val line = r.readLine() ?: break
                    if (line.startsWith("data: ")) emit(Parse.dash(JSONObject(line.substring(6))))
                }
            }
        } finally {
            c.disconnect()
        }
    }.flowOn(Dispatchers.IO)

    suspend fun cars(): List<CarChoice> = Parse.cars(JSONArray(call("/api/cars")))
    suspend fun trips(): List<SavedTrip> = JSONArray(call("/api/trips")).mapObj { Parse.savedTrip(it) }
    suspend fun tripCsv(id: String): String = call("/api/trips/" + enc(id) + ".csv")
    suspend fun trip(id: String): SavedTrip = Parse.savedTrip(JSONObject(call("/api/trips/" + enc(id))))

    suspend fun post(path: String): JSONObject = JSONObject(call(path, "POST").ifBlank { "{}" })

    /** POST with a JSON body. */
    suspend fun postJson(path: String, body: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        val bytes = body.toString().toByteArray(Charsets.UTF_8)
        val c = open(path, "GET").apply {
            requestMethod = "POST"; doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setFixedLengthStreamingMode(bytes.size)
        }
        try {
            c.outputStream.use { it.write(bytes) }
            val code = c.responseCode
            val text = (if (code < 400) c.inputStream else c.errorStream)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code >= 400) throw ApiError(code, text)
            JSONObject(text.ifBlank { "{}" })
        } finally {
            c.disconnect()
        }
    }

    /** Popular cars with typical specs (assets/obd/cars_presets.json). */
    suspend fun presets(): List<CarPreset> = Parse.presets(JSONObject(call("/api/presets")))
    suspend fun car(id: String): JSONObject = JSONObject(call("/api/cars/" + enc(id)))
    /** Adds (no "id") or edits a car; returns its id. */
    suspend fun saveCar(car: JSONObject): String = postJson("/api/cars/save", car).optString("id")
    suspend fun deleteCar(id: String) = post("/api/cars/delete?id=" + enc(id))

    suspend fun startTrip() = post("/api/trip/start")
    suspend fun endTrip() = post("/api/trip/end")
    suspend fun resetTrip() = post("/api/trip/reset")
    suspend fun fillStart() = post("/api/fill/start")
    suspend fun fillDone(litres: Double) = post("/api/fill/done?litres=$litres")
    suspend fun refresh() = post("/api/refresh")
    suspend fun scanModules() = post("/api/modules")
    suspend fun wake() = post("/api/wake")
    suspend fun focus(minutes: Int) = post("/api/focus?minutes=$minutes")
    suspend fun setFuelPrice(perLitre: Double) = post("/api/price?value=$perLitre")
    suspend fun switchCar(id: String) = post("/api/car?id=" + enc(id))

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
}
