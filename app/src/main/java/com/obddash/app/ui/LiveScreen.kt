package com.obddash.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.obddash.app.DashViewModel
import com.obddash.app.data.Dash
import com.obddash.app.data.Fmt
import com.obddash.app.data.Glossary
import com.obddash.app.data.Reading

/** One row in the grouped list of live values. */
private data class LiveItem(val key: String, val label: String, val value: String, val unit: String, val explain: Explain)

@Composable
fun LiveScreen(vm: DashViewModel, d: Dash) {
    val history by vm.history.collectAsStateWithLifecycle()
    val g = vm.glossary
    val groups = liveGroups(d, g)

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Gauge("Engine speed", d["RPM"]?.value, 7000.0, "rpm", Modifier.weight(1f), redFrom = 6500.0, majorEvery = 1000.0,
                    tickLabel = { "%.0f".format(it / 1000) }, explain = explainFor(d["RPM"], g))
                Gauge("Road speed", d["SPEED"]?.value, 200.0, "km/h", Modifier.weight(1f), majorEvery = 40.0,
                    tickLabel = { "%.0f".format(it) }, explain = explainFor(d["SPEED"], g))
            }
            Spacer(Modifier.height(12.dp))
        }
        item { HeroTiles(d, history, g) }
        item { CylinderStrip(d, g, compact = true) }
        groups.forEach { (title, rows) ->
            item(key = "h_$title") { SectionTitle(title) }
            item(key = "c_$title") {
                PanelCard {
                    rows.forEachIndexed { i, r ->
                        if (i > 0) Divider()
                        LiveRow(r, history[r.key])
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun HeroTiles(d: Dash, history: Map<String, List<Float>>, g: Glossary) {
    data class Mini(val label: String, val r: Reading?, val note: (Double?) -> String?)
    val minis = listOf(
        Mini("Engine temperature", d["COOLANT_TEMP"] ?: d["HY_ECM_COOLANT_TEMP"]) { v -> v?.let { if (it < 70) "Warming up" else if (it <= 105) "Normal" else "Hot" } },
        Mini("Battery", d["ELM_VOLTAGE"] ?: d["CONTROL_MODULE_VOLTAGE"]) { v ->
            v?.let { if (it >= 13.5) "Charging" else if (it >= 12.4) "Good" else if (it >= 12) "Low" else "Very low" }
        },
        Mini("Engine effort", d["ENGINE_LOAD"]) { v -> v?.let { if (it < 35) "Easy" else if (it < 70) "Working" else "Hard" } },
        Mini("Accelerator", d["ACCELERATOR_POS_D"] ?: d["THROTTLE_POS"]) { v -> if (v != null && d["ACCELERATOR_POS_D"] != null && v < 16) "Foot off" else null },
    )
    TwoColumns(minis) { m ->
        val r = m.r
        val hot = m.label == "Engine temperature" && (r?.value ?: 0.0) > 105 ||
            m.label == "Battery" && r?.value != null && r.value < 12
        StatTile(
            label = m.label,
            value = r?.let { Fmt.num(it.value, it.unit, it.name) } ?: "—",
            unit = r?.unit ?: "",
            note = m.note(r?.value),
            alert = hot,
            spark = r?.let { history[it.name] },
            explain = explainFor(r, g),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
fun CylinderStrip(d: Dash, g: Glossary, compact: Boolean) {
    val cyl = d.cylinders
    if (cyl.isEmpty()) return
    val st = LocalStatus.current
    SectionTitle("Cylinder health", g.topic("cylinders")?.let { Explain(it.title, it.text) })
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        cyl.forEach { c ->
            val bad = (c.now ?: 0.0) > 0 || (c.avg ?: 0.0) > 0
            PanelCard(Modifier.weight(1f)) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    CylinderIcon(bad, Modifier.size(if (compact) 30.dp else 40.dp, if (compact) 40.dp else 54.dp))
                    Spacer(Modifier.height(6.dp))
                    Text("Cyl ${c.n}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(c.now?.let { "%.0f".format(it) } ?: "—", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    if (!compact) {
                        Text("this trip", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("avg ${c.avg?.let { Fmt.num(it) } ?: "—"}", style = MaterialTheme.typography.labelSmall)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (!c.pass) "Over limit" else if (bad) "OK" else "Perfect",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (!c.pass) st.bad else if (bad) st.warn else st.good,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveRow(r: LiveItem, spark: List<Float>?) {
    val open = LocalExplain.current
    Row(
        Modifier.fillMaxWidth().clickable { open(r.explain) }.padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(r.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (spark != null && spark.size > 1) {
            Sparkline(spark, Modifier.width(64.dp).height(22.dp), MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
        }
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.width(96.dp)) {
            Text(r.value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
            if (r.unit.isNotEmpty()) Text(r.unit, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

fun explainFor(r: Reading?, g: Glossary): Explain? {
    if (r == null) return null
    val f = g.field(r.name)
    val text = when {
        r.name.startsWith("DEC_") -> "Read from the maker's private engine data, which isn't part of standard OBD. " +
            "The dashboard worked out where it lives by watching it move with the standard readings while you drove." +
            (if ("CYL" in r.name) " Here the engine computer sets spark timing for each cylinder separately, which is how it backs off one cylinder at a time when it detects knock." else "")
        else -> f?.info ?: r.desc
    }
    val range = if (r.min != null && r.max != null && r.max > r.min) "  ·  this session ${Fmt.num(r.min, r.unit)}–${Fmt.num(r.max, r.unit)} ${r.unit}" else ""
    return Explain(f?.label ?: r.desc.ifBlank { r.name }, text, f?.normal, "${r.code}  ·  ${r.name}$range")
}

/** Live values grouped like the web dashboard: maker's hidden data first, then the standard groups, extras last. */
private fun liveGroups(d: Dash, g: Glossary): List<Pair<String, List<LiveItem>>> {
    val buckets = LinkedHashMap<String, MutableList<LiveItem>>()
    fun add(group: String, row: LiveItem) = buckets.getOrPut(group) { mutableListOf() }.add(row)
    // Some Hyundai formulas are for other models: on cars without a 48 V/AGM battery monitor these read
    // fixed defaults (6 V, -40 °C), so hide them unless the voltage is believable.
    val noBms = (d["HY_BMS_AUXILLARY_BATTERY_VOLTAGE"]?.value ?: 0.0) < 9.0
    for (r in d.live) {
        if (noBms && r.name.startsWith("HY_BMS_")) continue
        val f = g.field(r.name)
        val group = when {
            r.name.startsWith("DEC_") || r.name.startsWith("HY_") -> r.group ?: "Hidden data"
            f == null || f.more -> "More readings"
            else -> f.group ?: "More readings"
        }
        add(group, LiveItem(r.name, g.label(r), Fmt.num(r.value, r.unit, r.name), if (r.name == "RUN_TIME") "" else r.unit, explainFor(r, g)!!))
    }
    for (x in d.derived) {
        val e = g.derived(x.name)
        add("Calculated", LiveItem(x.name, e?.label ?: x.desc, Fmt.num(x.value, x.unit), x.unit, Explain(e?.label ?: x.desc, e?.info ?: x.desc, null, x.name)))
    }
    fun rank(name: String): Int = when {
        name.endsWith("secret data") || name == "Hidden data" -> 0
        name == "Calculated" -> 90
        name == "More readings" -> 99
        else -> Glossary.GROUP_ORDER.indexOf(name).let { if (it < 0) 80 else it + 1 }
    }
    return buckets.entries.sortedBy { rank(it.key) }.map { it.key to it.value.toList() }
}
