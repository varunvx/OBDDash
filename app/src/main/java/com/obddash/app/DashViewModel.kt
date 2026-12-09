package com.obddash.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.obddash.app.data.Api
import com.obddash.app.data.CarChoice
import com.obddash.app.data.Dash
import com.obddash.app.data.Glossary
import com.obddash.app.data.SavedTrip
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Recent values per reading, newest last, for sparklines. */
typealias History = Map<String, List<Float>>

class DashViewModel(app: Application) : AndroidViewModel(app) {
    val glossary: Glossary = Glossary.load(app)

    private val _dash = MutableStateFlow<Dash?>(null)
    val dash: StateFlow<Dash?> = _dash.asStateFlow()

    private val _history = MutableStateFlow<History>(emptyMap())
    val history: StateFlow<History> = _history.asStateFlow()

    /** False while the app can't reach the dashboard program (starting up, or it stopped). */
    private val _reachable = MutableStateFlow(false)
    val reachable: StateFlow<Boolean> = _reachable.asStateFlow()

    private val _trips = MutableStateFlow<List<SavedTrip>?>(null)
    val trips: StateFlow<List<SavedTrip>?> = _trips.asStateFlow()

    private val _cars = MutableStateFlow<List<CarChoice>>(emptyList())
    val cars: StateFlow<List<CarChoice>> = _cars.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private var streamJob: Job? = null

    fun start() {
        if (streamJob?.isActive == true) return
        streamJob = viewModelScope.launch {
            while (isActive) {
                try {
                    val (first, hist) = Api.stateWithHistory()
                    seedHistory(hist)
                    accept(first)
                    _reachable.value = true
                    if (_cars.value.isEmpty()) loadCars()
                    if (_trips.value == null) loadTrips()
                    Api.stream().collect { accept(it) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _reachable.value = false
                }
                delay(1000)
            }
        }
    }

    private fun seedHistory(h: JSONObject?) {
        if (h == null) return
        val out = HashMap<String, List<Float>>()
        for (k in h.keys()) {
            val a = h.optJSONArray(k) ?: continue
            val from = (a.length() - MAX_POINTS).coerceAtLeast(0)
            out[k] = (from until a.length()).mapNotNull { i ->
                a.optJSONArray(i)?.let { p -> if (p.isNull(1)) null else p.optDouble(1).toFloat() }
            }
        }
        _history.value = out
    }

    private var lastVersion = -1L

    private fun accept(d: Dash) {
        val prev = _dash.value
        _dash.value = d
        if (d.version == lastVersion) return
        lastVersion = d.version
        val h = HashMap(_history.value)
        for (r in d.live) {
            val v = r.value ?: continue
            val old = h[r.name] ?: emptyList()
            h[r.name] = (if (old.size >= MAX_POINTS) old.drop(old.size - MAX_POINTS + 1) else old) + v.toFloat()
        }
        for (x in d.derived) {
            val v = x.value ?: continue
            val old = h[x.name] ?: emptyList()
            h[x.name] = (if (old.size >= MAX_POINTS) old.drop(old.size - MAX_POINTS + 1) else old) + v.toFloat()
        }
        _history.value = h
        // A trip that just ended shows up in the saved list.
        if (prev?.trip?.active == true && d.trip?.active == false) viewModelScope.launch { delay(700); loadTrips() }
        if (prev?.vehicle?.profile?.id != d.vehicle.profile?.id && prev != null) viewModelScope.launch { loadCars() }
    }

    fun loadTrips() = viewModelScope.launch {
        runCatching { Api.trips() }.onSuccess { _trips.value = it }
    }

    fun loadCars() = viewModelScope.launch {
        runCatching { Api.cars() }.onSuccess { _cars.value = it }
    }

    suspend fun trip(id: String): SavedTrip? = runCatching { Api.trip(id) }.getOrNull()

    /** Runs a dashboard action and reports a failure as a snackbar message. */
    fun act(what: String, block: suspend () -> Unit) = viewModelScope.launch {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _message.value = "$what failed: ${e.message}"
        }
    }

    fun say(msg: String) { _message.value = msg }
    fun messageShown() { _message.value = null }

    companion object {
        const val MAX_POINTS = 120
    }
}
