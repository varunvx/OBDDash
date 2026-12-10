package com.obddash.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.material3.IconButton
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.obddash.app.DashViewModel
import com.obddash.app.data.Api
import com.obddash.app.data.Band
import com.obddash.app.data.Dash
import com.obddash.app.data.Fmt
import com.obddash.app.data.SavedTrip
import com.obddash.app.data.Trip
import kotlin.math.roundToInt

@Composable
fun TripScreen(vm: DashViewModel, d: Dash, onOpenTrip: (String) -> Unit) {
    val trips by vm.trips.collectAsStateWithLifecycle()
    val t = d.trip
    val g = vm.glossary
    fun topic(k: String) = g.topic(k)?.let { Explain(it.title, it.text) }
    var confirmReset by remember { mutableStateOf(false) }

    LazyColumn(contentPadding = PaddingValues(16.dp)) {
        if (t == null) {
            item { EmptyNote("Waiting for the first readings…") }
        } else {
            item {
                val cur = t.currency
                // Trips start by themselves when the engine runs and are saved when it stops (Python auto_trip),
                // so the manual controls live in the ⋮ menu as overrides.
                val (headline, sub) = when {
                    t.active && t.started != null -> "Trip running · ${Fmt.dur(d.now - t.started)}" to
                        "Started automatically with the engine. It's saved by itself when you switch off."
                    t.ended != null && t.started != null -> "Last trip · ${Fmt.dur(t.ended - t.started)}, ended ${Fmt.ago(t.ended, d.now)}" to
                        "The next trip starts by itself when you start the engine."
                    else -> "Waiting for the engine to start" to
                        "A trip starts by itself when the engine runs. Figures below count since the app connected."
                }
                var menu by remember { mutableStateOf(false) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (t.active) { StatusDot(LocalStatus.current.good); Spacer(Modifier.width(8.dp)) }
                            Text(headline, style = MaterialTheme.typography.titleMedium)
                        }
                        Text(sub + (t.method?.let { " Fuel from $it." } ?: ""), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Trip options") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            if (t.active) {
                                DropdownMenuItem(text = { Text("End trip now") }, leadingIcon = { Icon(Icons.Filled.Stop, null) },
                                    onClick = { menu = false; vm.act("End trip") { Api.endTrip() } })
                                DropdownMenuItem(text = { Text("Split: start a new trip here") }, leadingIcon = { Icon(Icons.Filled.RestartAlt, null) },
                                    onClick = { menu = false; confirmReset = true })
                            } else {
                                DropdownMenuItem(text = { Text("Start a trip now") }, leadingIcon = { Icon(Icons.Filled.PlayArrow, null) },
                                    onClick = { menu = false; vm.act("Start trip") { Api.startTrip() } })
                            }
                        }
                    }
                }
                FuelPriceRow(vm, t.price, cur, d.vehicle.profile?.fuelName ?: "Petrol", t.fuelUnit)
                Spacer(Modifier.height(12.dp))
            }
            item { TripHero(t, topic("mileage")) }
            item { TripGrid(t) }
            item {
                SectionTitle("Where the time went", topic("timesplit"))
                TimeSplit(t.movingS, t.idleS)
            }
            item {
                SectionTitle("Make mileage exact with a fill-up", topic("fillcal"))
                FillCard(vm, t, d.now)
            }
        }
        item { SectionTitle("Past trips") }
        val list = trips
        when {
            list == null -> item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
            list.isEmpty() -> item {
                PanelCard { EmptyNote("No trips yet. Press Start trip before your next drive and End trip when you park. Each trip is saved here.") }
            }
            else -> items(list, key = { it.id }) { x -> TripCard(x) { onOpenTrip(x.id) }; Spacer(Modifier.height(10.dp)) }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    if (confirmReset) AlertDialog(
        onDismissRequest = { confirmReset = false },
        title = { Text("Start a new trip here?") },
        text = { Text("The trip so far is saved, and a new one starts from now.") },
        confirmButton = { TextButton(onClick = { confirmReset = false; vm.act("New trip") { Api.endTrip(); Api.startTrip() } }) { Text("New trip") } },
        dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } },
    )
}

@Composable
private fun TripHero(t: Trip, mileage: Explain?) {
    val (fuelV, fuelU) = if (t.fuelUnit == "kg") (if (t.fuelL < 1) "%d".format((t.fuelL * 1000).toLong()) to "g" else "%.2f".format(t.fuelL) to "kg") else Fmt.fuel(t.fuelL)
    val tiles = listOf(
        listOf("Mileage now", t.kmplNow?.let { "%.1f".format(it) } ?: if (t.lph != null) "idle" else "—", if (t.kmplNow != null) "km/${t.fuelUnit}" else "",
            t.lph?.let { "burning %.1f ${t.fuelUnit} per hour".format(it) } ?: ""),
        listOf("Trip average", t.avgKmpl?.let { "%.1f".format(it) } ?: "—", if (t.avgKmpl != null) "km/${t.fuelUnit}" else "",
            t.avgKmpl?.let { "%.1f L/100 km".format(100 / it) } ?: "needs a few hundred metres"),
        listOf("Fuel used", fuelV, fuelU, "including ${Fmt.dur(t.idleS)} of idling"),
        listOf("Trip cost", Fmt.money(t.currency, t.cost), "", "%.1f km driven".format(t.distanceKm)),
    )
    TwoColumns(tiles) { x ->
        StatTile(x[0], x[1], x[2], note = x[3], explain = if (x[0] == "Mileage now" || x[0] == "Trip average") mileage else null,
            modifier = Modifier.weight(1f))
    }
}

@Composable
private fun TripGrid(t: Trip) {
    Spacer(Modifier.height(12.dp))
    PanelCard {
        KeyValue("Distance", "%.2f km".format(t.distanceKm))
        KeyValue("Engine on", Fmt.dur(t.engineS))
        KeyValue("Top speed", "${t.maxSpeed.roundToInt()} km/h")
        KeyValue("Highest rpm", "%,d rpm".format(t.maxRpm.roundToInt()))
        KeyValue("0–60 km/h best", t.best060?.let { "%.1f s".format(it) } ?: "—")
        KeyValue("0–100 km/h best", t.best0100?.let { "%.1f s".format(it) } ?: "—")
        KeyValue("Hottest engine", t.maxCoolant?.let { "${it.roundToInt()} °C" } ?: "—")
        KeyValue("Spent standing still", t.price?.let { Fmt.money(t.currency, (t.idleFuelL ?: 0.0) * it) } ?: "—")
    }
}

@Composable
private fun TimeSplit(moving: Double, idle: Double) {
    val tot = (moving + idle).coerceAtLeast(1.0)
    val mv = (moving / tot).toFloat()
    PanelCard {
        LinearProgressIndicator(progress = { mv }, modifier = Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp)),
            drawStopIndicator = {}, gapSize = 0.dp)
        Spacer(Modifier.height(8.dp))
        Row {
            Text("Moving ${Fmt.dur(moving)} (${(mv * 100).roundToInt()}%)", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            Text("Idling ${Fmt.dur(idle)} (${100 - (mv * 100).roundToInt()}%)", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun FillCard(vm: DashViewModel, t: Trip, now: Double) {
    val f = t.fill
    var litres by rememberSaveable { mutableStateOf("") }
    PanelCard {
        if (f?.since == null) {
            ListRow("Step 1", "At the pump, fill the tank until it clicks off, then press Tank is full now.")
            ListRow("Step 2", "Drive normally for a few days with the app running.")
            ListRow("Step 3", "Fill to full again and enter the litres the pump shows.")
            FilledTonalButton(onClick = { vm.act("Fill-up") { Api.fillStart() } }) {
                Icon(Icons.Filled.Flag, null); Spacer(Modifier.width(8.dp)); Text("Tank is full now")
            }
        } else {
            KeyValue("Tank filled to full", Fmt.ago(f.since, now))
            KeyValue("Driven since", "%.1f km".format(f.km))
            KeyValue("App's fuel estimate since", "%.2f L".format(f.estL))
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = litres, onValueChange = { litres = it.filter { c -> c.isDigit() || c == '.' } },
                    label = { Text("Litres pumped") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                Button(onClick = {
                    val l = litres.toDoubleOrNull()
                    if (l == null || l <= 0) vm.say("Enter the litres shown on the pump.")
                    else vm.act("Calibrate") {
                        val r = Api.fillDone(l)
                        if (!r.optBoolean("ok")) vm.say(r.optString("why")) else { litres = ""; vm.say("Calibrated. Real mileage ${r.optString("real_kmpl")} km/L.") }
                    }
                }) { Text("Calibrate") }
            }
            TextButton(onClick = { vm.act("Fill-up") { Api.fillStart() } }) { Text("Restart from full tank") }
        }
        f?.last?.let { last ->
            Divider()
            Text("Last fill-up", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 10.dp))
            last.at?.let { KeyValue("Date", Fmt.date(it)) }
            KeyValue("Pump said", "${Fmt.num(last.pumpedL)} L")
            KeyValue("App had estimated", "${Fmt.num(last.estimatedL)} L")
            KeyValue("Real mileage over ${Fmt.num(last.km)} km", "${Fmt.num(last.realKmpl)} km/L")
            last.factor?.let { KeyValue("Correction applied", "estimate was ${((1 - it).let { x -> kotlin.math.abs(x) } * 100).roundToInt()}% ${if (it < 1) "high" else "low"}") }
        }
    }
}

@Composable
private fun TripCard(x: SavedTrip, onClick: () -> Unit) {
    val s = x.summary
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("${Fmt.date(x.started)} · ${Fmt.time(x.started)}", style = MaterialTheme.typography.titleMedium)
            val stops = x.highlights?.stops?.let { " · $it stop${if (it == 1) "" else "s"}" } ?: ""
            Text(Fmt.dur(x.ended - x.started) + stops, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Metric("%.1f".format(s.distanceKm), "km")
                Metric(s.avgKmpl?.let { "%.1f".format(it) } ?: "—", "km/L")
                Metric(Fmt.money(s.currency, s.cost), "")
            }
        }
    }
}

@Composable
private fun Metric(v: String, u: String) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(v, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        if (u.isNotEmpty()) { Spacer(Modifier.width(3.dp)); Text(u, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 3.dp)) }
    }
}

// ---------------------------------------------------------------------- one saved trip

private data class ChartSpec(val key: String, val label: String, val unit: String, val decimals: Int)

private val CHARTS = listOf(
    ChartSpec("SPEED", "Road speed", "km/h", 0),
    ChartSpec("KMPL", "Mileage at that moment", "km/L", 1),
    ChartSpec("RPM", "Engine speed", "rpm", 0),
    ChartSpec("LPH", "Fuel being burned", "L/h", 1),
    ChartSpec("ENGINE_LOAD", "Engine effort", "%", 0),
    ChartSpec("THROTTLE_POS", "Throttle opening", "%", 0),
    ChartSpec("TIMING_ADVANCE", "Spark timing", "°", 1),
)

@Composable
fun TripDetailScreen(vm: DashViewModel, id: String) {
    var trip by remember(id) { mutableStateOf<SavedTrip?>(null) }
    var failed by remember(id) { mutableStateOf(false) }
    var hover by remember(id) { mutableStateOf<Int?>(null) }
    LaunchedEffect(id) { trip = vm.trip(id); failed = trip == null }

    val d = trip
    if (d == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (failed) Text("Couldn't load this trip.") else CircularProgressIndicator()
        }
        return
    }
    val s = d.summary
    val h = d.highlights
    val t = d.series["t"].orEmpty().map { it ?: 0.0 }
    val series = remember(d) { d.series + ("KMPL" to instantKmpl(d.series)) }
    val ctx = LocalContext.current
    fun rel(at: Double?) = at?.let { "at ${Fmt.elapsed(it - d.started)} into the trip · ${Fmt.clock(it)}" }

    LazyColumn(contentPadding = PaddingValues(16.dp)) {
        item {
            Text("${Fmt.date(d.started)}, ${Fmt.time(d.started)}", style = MaterialTheme.typography.headlineSmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${Fmt.dur(d.ended - d.started)} · ${Fmt.time(d.started)} to ${Fmt.time(d.ended)}",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f))
                TextButton(onClick = { vm.act("Export") { shareCsv(ctx, d.id, Api.tripCsv(d.id)) } }) {
                    Icon(Icons.Filled.Share, null); Spacer(Modifier.width(6.dp)); Text("CSV")
                }
            }
            Spacer(Modifier.height(12.dp))
            val (fv, fu) = Fmt.fuel(s.fuelL)
            TwoColumns(
                listOf(
                    Triple("Distance", "%.1f".format(s.distanceKm), "km"),
                    Triple("Fuel", fv, fu),
                    Triple("Cost", Fmt.money(s.currency, s.cost), ""),
                    Triple("Mileage", s.avgKmpl?.let { "%.1f".format(it) } ?: "—", "km/L"),
                    Triple("Top speed", "${s.maxSpeed.roundToInt()}", "km/h"),
                    Triple("Highest rpm", "%,d".format(s.maxRpm.roundToInt()), "rpm"),
                    Triple("Standing still", Fmt.dur(s.idleS), ""),
                    Triple("Moving", Fmt.dur(s.movingS), ""),
                )
            ) { x -> StatTile(x.first, x.second, x.third, modifier = Modifier.weight(1f)) }
        }
        if (hasRoute(d.series)) item {
            SectionTitle("Route")
            RouteMap(d.series, hover)
        }
        if (t.size > 1) item {
            SectionTitle("The drive, second by second")
            PanelCard {
                Text(
                    hover?.let { "${Fmt.elapsed(t[it] - t[0])} into the trip · ${Fmt.clock(t[it])}" } ?: "Touch and drag across a chart to see the exact second.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                CHARTS.forEach { c ->
                    val v = series[c.key] ?: return@forEach
                    if (v.none { it != null }) return@forEach
                    Spacer(Modifier.height(12.dp))
                    Row {
                        Text(c.label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                        fun num(x: Double) = "%.${c.decimals}f".format(x) + " " + c.unit
                        val read = hover?.let { i -> v.getOrNull(i) }?.let { num(it) } ?: ("max " + num(v.filterNotNull().max()))
                        Text(read, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    }
                    LineChart(t, v, hover, onHover = { hover = it }, modifier = Modifier.fillMaxWidth().height(110.dp))
                }
            }
        }
        if (h != null) item {
            SectionTitle("Highlights")
            PanelCard {
                h.topSpeed?.let { ListRow("Top speed", rel(it.at), trailing = { Text("${(it.value ?: 0.0).roundToInt()} km/h") }) }
                h.hardestAccel?.takeIf { it.at != null }?.let { ListRow("Hardest acceleration", rel(it.at), trailing = { Text("+${Fmt.num(it.value)} km/h/s") }) }
                h.hardestBrake?.takeIf { it.at != null }?.let { ListRow("Hardest braking", rel(it.at), trailing = { Text("−${Fmt.num(it.value)} km/h/s") }) }
                h.maxRpm?.let { ListRow("Highest engine speed", rel(it.at), trailing = { Text("%,d rpm".format((it.value ?: 0.0).roundToInt())) }) }
                h.longestStop?.takeIf { (it.value ?: 0.0) > 0 }?.let { ListRow("Longest stop, engine running", rel(it.at), trailing = { Text(Fmt.dur(it.value)) }) }
                h.stops?.let { ListRow("Stop-and-go", trailing = { Text("$it full stop${if (it == 1) "" else "s"}") }) }
            }
        }
        if (h != null && h.speedBands.isNotEmpty()) item { Bands("Time at each speed", h.speedBands) }
        if (h != null && h.rpmBands.isNotEmpty()) item { Bands("Time at each engine speed", h.rpmBands) }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun Bands(title: String, bands: List<Band>) {
    SectionTitle(title)
    PanelCard {
        val mx = bands.maxOf { it.seconds }.coerceAtLeast(1.0)
        bands.forEach { b ->
            Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(b.label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(96.dp))
                LinearProgressIndicator(progress = { (b.seconds / mx).toFloat() }, modifier = Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(5.dp)),
                    drawStopIndicator = {}, gapSize = 0.dp)
                Text(Fmt.dur(b.seconds), style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(64.dp).padding(start = 8.dp))
            }
        }
    }
}

@Composable
private fun LineChart(t: List<Double>, v: List<Double?>, hover: Int?, onHover: (Int?) -> Unit, modifier: Modifier) {
    val ink = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val n = t.size
    fun idx(x: Float, w: Float) = ((x / w) * (n - 1)).roundToInt().coerceIn(0, n - 1)
    Canvas(
        modifier
            .pointerInput(n) { detectTapGestures { onHover(idx(it.x, size.width.toFloat())) } }
            .pointerInput(n) {
                detectDragGestures(onDragEnd = {}) { change, _ -> onHover(idx(change.position.x, size.width.toFloat())) }
            }
    ) {
        val vals = v.filterNotNull()
        if (vals.isEmpty() || n < 2) return@Canvas
        var lo = minOf(0.0, vals.min())
        var hi = vals.max()
        if (hi - lo < 1e-6) hi = lo + 1
        val t0 = t.first()
        val span = (t.last() - t0).coerceAtLeast(1.0)
        fun X(i: Int) = ((t[i] - t0) / span * size.width).toFloat()
        fun Y(y: Double) = ((1 - (y - lo) / (hi - lo)) * size.height).toFloat()
        for (f in listOf(0.0, .5, 1.0)) {
            val y = Y(lo + (hi - lo) * f)
            drawLine(grid, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
        }
        val p = Path()
        var started = false
        val step = (n / 600).coerceAtLeast(1)        // long trips: thin out to ~600 points
        var i = 0
        while (i < n) {
            val y = v.getOrNull(i)
            if (y != null) { if (started) p.lineTo(X(i), Y(y)) else { p.moveTo(X(i), Y(y)); started = true } }
            i += step
        }
        drawPath(p, ink, style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round))
        if (hover != null) {
            val x = X(hover)
            drawLine(ink, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
            v.getOrNull(hover)?.let { drawCircle(ink, 4.dp.toPx(), Offset(x, Y(it))) }
        }
    }
}

/** Writes the trip's second-by-second CSV (with GPS) to the cache and opens the share sheet. */
private fun shareCsv(ctx: android.content.Context, id: String, csv: String) {
    val dir = java.io.File(ctx.cacheDir, "exports").apply { mkdirs() }
    val f = java.io.File(dir, "obd-trip-$id.csv").apply { writeText(csv) }
    val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
    val send = android.content.Intent(android.content.Intent.ACTION_SEND)
        .setType("text/csv")
        .putExtra(android.content.Intent.EXTRA_STREAM, uri)
        .putExtra(android.content.Intent.EXTRA_SUBJECT, "OBD Dash trip $id")
        .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    ctx.startActivity(android.content.Intent.createChooser(send, "Export trip").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
}
