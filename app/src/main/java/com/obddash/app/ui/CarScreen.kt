package com.obddash.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.obddash.app.DashViewModel
import com.obddash.app.data.Api
import com.obddash.app.data.Dash
import com.obddash.app.data.Fmt

@Composable
fun CarScreen(vm: DashViewModel, d: Dash) {
    val cars by vm.cars.collectAsStateWithLifecycle()
    val v = d.vehicle
    val p = v.profile
    val g = vm.glossary
    val live = d.conn.status == "connected" && !d.conn.replay && !d.conn.demo

    LazyColumn(contentPadding = PaddingValues(16.dp)) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(20.dp)) {
                    Text(p?.name ?: "Your car", style = MaterialTheme.typography.headlineSmall)
                    Text(listOfNotNull(p?.variant, p?.year?.toString()).joinToString(" · "), style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(12.dp))
                    Text("Vehicle identification number", style = MaterialTheme.typography.labelMedium)
                    Text(v.vin ?: "Not reported yet", style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace)
                    Text(
                        if (d.conn.replay) "From the recorded drive, not your car."
                        else if (v.vin != null) "Read from your car's engine computer (OBD mode 09)." else "",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        item {
            SectionTitle("About this car")
            PanelCard {
                KeyValue("Engine", p?.engine ?: "—")
                KeyValue("Fuel tank", p?.fuelTank ?: "—")
                KeyValue("Battery", p?.battery ?: "—")
                FuelPriceRow(vm, p?.fuelPrice, p?.currency ?: "₹")
                v.maker?.let { KeyValue("Made by", it) }
                if (v.modelYears.isNotEmpty()) KeyValue("Model year (from VIN)", v.modelYears.joinToString(" or "))
                p?.source?.let {
                    Text("Details from: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
        item {
            SectionTitle("Car profile")
            PanelCard {
                Text("Pick the car this phone is plugged into. The recorded drive uses its own sample car and puts yours back afterwards.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                cars.forEach { c ->
                    Row(
                        Modifier.fillMaxWidth()
                            .selectable(selected = c.active, role = Role.RadioButton, enabled = !d.conn.replay) {
                                if (!c.active) vm.act("Switch car") { Api.switchCar(c.id); vm.loadCars() }
                            }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = c.active, onClick = null, enabled = !d.conn.replay)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(c.name, style = MaterialTheme.typography.bodyLarge)
                            Text(listOfNotNull(c.variant, c.year?.toString()).joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        item {
            SectionTitle("Engine computer")
            PanelCard {
                if (v.ecuNames.isNotEmpty()) KeyValue("Name", v.ecuNames.joinToString(", "))
                if (v.calibrationIds.isNotEmpty()) KeyValue("Software (calibration)", v.calibrationIds.joinToString("\n"), mono = true)
                if (v.cvn.isNotEmpty()) KeyValue("Software checksum", v.cvn.joinToString(", "), mono = true)
                d.info.forEach { KeyValue(it.desc, it.value) }
                Divider()
                KeyValue("Protocol", d.conn.protocol ?: "—")
                KeyValue("Adapter", d.conn.elmVersion ?: "—")
                d.conn.pidsPerSec?.let { KeyValue("Readings per second", Fmt.num(it)) }
            }
        }
        item {
            SectionTitle("Computers in the car", g.topic("modules")?.let { Explain(it.title, it.text) })
            PanelCard {
                val m = d.modules
                if (m.running) {
                    Text(m.progress ?: "Scanning…", style = MaterialTheme.typography.bodyMedium)
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp))
                }
                val present = m.list.filter { it.present }
                if (present.isEmpty() && !m.running) EmptyNote("Not scanned yet.")
                present.forEachIndexed { i, mod ->
                    if (i > 0) Divider()
                    val nm = g.module(mod.address)
                    val open = LocalExplain.current
                    ListRow(
                        nm?.name ?: mod.name,
                        sub = listOfNotNull(nm?.what, "address ${mod.address}").joinToString(" · "),
                        onClick = if (mod.ident.isEmpty()) null else ({
                            open(Explain(nm?.name ?: mod.name, nm?.what, null,
                                mod.ident.joinToString("\n") { "${it.label}: ${it.value}" }))
                        }),
                        trailing = {
                            val a = mod.activeDtcs.size
                            if (a > 0) Pill("$a fault${if (a > 1) "s" else ""}", strong = true)
                            else if (mod.pastDtcs.isNotEmpty()) Pill("${mod.pastDtcs.size} past")
                        },
                    )
                }
                Spacer(Modifier.height(8.dp))
                FilledTonalButton(onClick = { vm.act("Scan") { Api.scanModules() } }, enabled = live && !m.running) {
                    Icon(Icons.Filled.Search, null); Spacer(Modifier.width(8.dp)); Text("Scan the car's computers")
                }
                Text("Only asks each computer to identify itself and report faults. Takes about a minute with the engine running.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}
