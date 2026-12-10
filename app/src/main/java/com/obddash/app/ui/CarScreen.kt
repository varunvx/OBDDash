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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import com.obddash.app.data.CarChoice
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
                    if (p?.unset == true && !d.conn.replay) {
                        Text("Not set up yet. Standard data works; set up your car for its name, fuel type and accurate mileage.",
                            style = MaterialTheme.typography.bodyMedium)
                        val setup = LocalCarSetup.current
                        FilledTonalButton(onClick = { setup(CarSetupRequest()) }, modifier = Modifier.padding(top = 8.dp)) { Text("Set up my car") }
                    }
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
                FuelPriceRow(vm, p?.fuelPrice, p?.currency ?: "₹", p?.fuelName ?: "Petrol", p?.fuelUnit ?: "L")
                v.maker?.let { KeyValue("Made by", it) }
                if (v.modelYears.isNotEmpty()) KeyValue("Model year (from VIN)", v.modelYears.joinToString(" or "))
                p?.source?.let {
                    Text("Details from: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
        item { MyCars(vm, d, cars) }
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
                if (m.unsupported != null) EmptyNote("A scan of the other computers isn't available for ${m.unsupported} yet. Live data, fault codes and the engine computer above use the standard OBD and work as usual.")
                else if (present.isEmpty() && !m.running) EmptyNote("Not scanned yet.")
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

@Composable
private fun MyCars(vm: DashViewModel, d: Dash, cars: List<CarChoice>) {
    val setup = LocalCarSetup.current
    var deleting by remember { mutableStateOf<CarChoice?>(null) }
    val replay = d.conn.replay
    val mine = cars.filter { !it.sample }
    SectionTitle("My cars")
    PanelCard {
        if (mine.isEmpty()) EmptyNote("No car set up yet.")
        mine.forEachIndexed { i, c ->
            if (i > 0) Divider()
            Row(
                Modifier.fillMaxWidth()
                    .selectable(selected = c.active, role = Role.RadioButton, enabled = !replay) {
                        if (!c.active) vm.act("Switch car") { Api.switchCar(c.id); vm.loadCars() }
                    }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = c.active && !replay, onClick = null, enabled = !replay)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(c.name, style = MaterialTheme.typography.bodyLarge)
                    Text(listOfNotNull(c.variant, c.year?.toString(), if (c.linked) "recognised by VIN" else null).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { setup(CarSetupRequest(c.id)) }) { Icon(Icons.Outlined.Edit, "Edit ${c.name}") }
                IconButton(onClick = { deleting = c }) { Icon(Icons.Outlined.Delete, "Delete ${c.name}") }
            }
        }
        Spacer(Modifier.height(8.dp))
        FilledTonalButton(onClick = { setup(CarSetupRequest()) }) {
            Icon(Icons.Filled.Add, null); Spacer(Modifier.width(8.dp)); Text("Add a car")
        }
        Text(
            if (replay) "Playing a recorded drive with its sample car (${cars.firstOrNull { it.active }?.name ?: ""}). Your cars come back when you connect."
            else "The car linked to the connected car's VIN is picked by itself.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
        )
    }
    deleting?.let { c ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete ${c.name}?") },
            text = { Text("Removes the car's profile from this phone. Its saved trips are kept and come back if you set the car up again with the same name.") },
            confirmButton = { TextButton(onClick = { deleting = null; vm.act("Delete") { Api.deleteCar(c.id); vm.loadCars(); vm.say("${c.name} deleted") } }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}
