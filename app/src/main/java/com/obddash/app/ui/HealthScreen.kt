package com.obddash.app.ui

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.obddash.app.DashViewModel
import com.obddash.app.data.Api
import com.obddash.app.data.Dash
import com.obddash.app.data.Dtc
import com.obddash.app.data.Fmt
import kotlin.math.roundToInt

@Composable
fun HealthScreen(vm: DashViewModel, d: Dash) {
    val g = vm.glossary
    val st = d.status
    val dt = d.dtcs
    val mods = d.modules.list.filter { it.present }
    val modCodes = mods.sumOf { it.activeDtcs.size }
    val past = mods.flatMap { m -> m.pastDtcs.map { m to it } }
    val mil = st?.mil
    val bad = mil == true || dt.total > 0 || modCodes > 0
    val colors = LocalStatus.current
    fun topic(k: String) = g.topic(k)?.let { Explain(it.title, it.text) }

    LazyColumn(contentPadding = PaddingValues(16.dp)) {
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (bad) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                ),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (bad) Icons.Filled.ErrorOutline else Icons.Filled.CheckCircle, null, Modifier.size(44.dp))
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text(if (st == null) "Checking…" else if (bad) "Needs attention" else "All good",
                            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            when {
                                st == null -> "Reading the car's fault memory."
                                bad -> listOfNotNull(
                                    if (mil == true) "The check-engine light is on." else null,
                                    if (dt.total > 0) "${dt.total} engine fault code${if (dt.total > 1) "s" else ""} stored." else null,
                                    if (modCodes > 0) "$modCodes fault code${if (modCodes > 1) "s" else ""} in other systems." else null,
                                ).joinToString(" ")
                                else -> "No fault codes in the engine" + (if (mods.size > 1) " or the other systems that answered" else "") +
                                    ". Check-engine light is off."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            TwoColumns(
                listOf(
                    Triple("check", "Check-engine light", if (mil == null) "—" else if (mil) "ON" else "Off") to (mil == true),
                    Triple("stored", "Confirmed faults", "${dt.stored.size}") to dt.stored.isNotEmpty(),
                    Triple("pending", "Developing faults", "${dt.pending.size}") to dt.pending.isNotEmpty(),
                    Triple("permanent", "Permanent faults", "${dt.permanent.size}") to dt.permanent.isNotEmpty(),
                )
            ) { (t, alert) ->
                StatTile(t.second, t.third, alert = alert, explain = topic(t.first), modifier = Modifier.weight(1f))
            }
        }

        item {
            SectionTitle("Fault codes", topic("codes"))
            PanelCard {
                if (dt.total == 0) {
                    ListRow("No fault codes stored", trailing = { Pill("Clear", color = colors.good) })
                } else {
                    DtcBlock("Confirmed", dt.stored)
                    DtcBlock("Developing", dt.pending)
                    DtcBlock("Permanent", dt.permanent)
                }
                Text("Checked ${Fmt.ago(dt.updated, d.now)}", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                FilledTonalButton(onClick = { vm.act("Check again") { Api.refresh() } }) {
                    Icon(Icons.Filled.Refresh, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Check again")
                }
                Text("Reading only: this app never clears codes.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            }
        }

        val activeMods = mods.filter { it.activeDtcs.isNotEmpty() }
        if (activeMods.isNotEmpty()) item {
            SectionTitle("Faults in the car's computers")
            PanelCard {
                activeMods.forEach { m ->
                    m.activeDtcs.forEach { c ->
                        ListRow(c.code + (c.desc?.let { " · $it" } ?: ""), sub = "${g.module(m.address)?.name ?: m.name} · ${c.flags.joinToString(", ")}",
                            trailing = { Pill("Active", strong = true) })
                    }
                }
            }
        }

        if (past.isNotEmpty()) item {
            SectionTitle("Past codes (not active)")
            PanelCard {
                Text("These failed at some point in the car's life (or their test hasn't run since), but aren't failing now, " +
                    "aren't pending and didn't turn on the check-engine light. Nothing to fix unless they come back as active.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                past.forEachIndexed { i, (m, c) ->
                    if (i > 0) Divider()
                    ListRow(c.code + (c.desc?.let { " · $it" } ?: ""),
                        sub = "${g.module(m.address)?.name ?: m.name} · " + (c.flags.ifEmpty { listOf("history") }.joinToString(", ")),
                        trailing = { Pill("Past") })
                }
            }
        }

        item {
            SectionTitle("Self-tests", topic("readiness"))
            PanelCard {
                val tests = st?.tests?.filter { it.available }.orEmpty()
                val cycle = d.statusCycle?.tests?.associateBy { it.name }.orEmpty()
                if (tests.isEmpty()) EmptyNote("Waiting for the car…")
                tests.forEachIndexed { i, t ->
                    if (i > 0) Divider()
                    val c = cycle[t.name]
                    val now = if (c?.available == true) c.complete else null
                    ListRow(
                        g.readiness(t.name),
                        sub = when (now) { null -> null; true -> "Also passed on this drive"; false -> "Not yet run on this drive" },
                        trailing = { if (t.complete == true) Pill("Passed", color = colors.good) else Pill("Waiting for a drive") },
                    )
                }
            }
        }

        item { CylinderStrip(d, g, compact = false) }

        if (d.mode06.isNotEmpty()) item {
            SectionTitle("Engine's own test results", topic("mode06"))
            PanelCard {
                d.mode06.forEachIndexed { i, mon ->
                    if (i > 0) Divider()
                    val misfire = mon.monitor.startsWith("MISFIRE")
                    val t = mon.tests.firstOrNull()
                    val span = t?.let { if (it.max != null && it.min != null && it.max > it.min && it.value != null) (it.value - it.min) / (it.max - it.min) else null }
                    val detail = when {
                        misfire -> (mon.tests.firstOrNull { it.desc.contains("current", true) } ?: t)?.let { "${Fmt.num(it.value)} misfires this trip" }
                        span != null -> "Result sits ${(span * 100).roundToInt()}% into the allowed range"
                        else -> "${mon.tests.size} check${if (mon.tests.size > 1) "s" else ""}"
                    }
                    val techText = mon.tests.joinToString("\n") { x -> "${x.desc}: ${Fmt.num(x.value)} ${x.unit} [${Fmt.num(x.min)}–${Fmt.num(x.max)}]" }
                    val open = LocalExplain.current
                    ListRow(
                        g.monitor(mon.monitor),
                        sub = detail,
                        onClick = { open(Explain(g.monitor(mon.monitor), mon.desc, null, techText)) },
                        trailing = {
                            Column(horizontalAlignment = Alignment.End) {
                                Pill(if (mon.passed) "Pass" else "Fail", strong = !mon.passed, color = if (mon.passed) colors.good else null)
                                if (span != null && !misfire) {
                                    Spacer(Modifier.height(6.dp))
                                    LinearProgressIndicator(progress = { span.toFloat().coerceIn(0.02f, 1f) }, modifier = Modifier.width(72.dp))
                                }
                            }
                        },
                    )
                }
            }
        }

        val others = mods.filter { it.address != "7E0" }
        if (others.isNotEmpty()) item {
            SectionTitle("Other systems", topic("moduleFaults"))
            PanelCard {
                others.forEachIndexed { i, m ->
                    if (i > 0) Divider()
                    val nm = g.module(m.address)
                    val readable = m.dtcMethod != null && !m.dtcMethod.contains("not")
                    ListRow(nm?.name ?: m.name, sub = nm?.what, trailing = {
                        when {
                            m.activeDtcs.isNotEmpty() -> Pill("${m.activeDtcs.size} fault${if (m.activeDtcs.size > 1) "s" else ""}: ${m.activeDtcs.joinToString(", ") { it.code }}", strong = true)
                            readable -> Pill("No faults", color = colors.good)
                            else -> Pill("Needs dealer tool")
                        }
                    })
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun DtcBlock(title: String, list: List<Dtc>) {
    if (list.isEmpty()) return
    Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp, bottom = 4.dp))
    list.forEach { c ->
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        ) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(c.code, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                Text(c.desc ?: "Manufacturer-specific code", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
