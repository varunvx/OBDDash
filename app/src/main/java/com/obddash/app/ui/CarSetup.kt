package com.obddash.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.obddash.app.DashViewModel
import com.obddash.app.data.Api
import com.obddash.app.data.CarPreset
import com.obddash.app.data.CarVariant
import com.obddash.app.data.Dash
import com.obddash.app.data.fuelLabel
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.Calendar

/** What the "My car" setup is doing: adding a new car (id = null) or editing one. */
data class CarSetupRequest(val id: String? = null)

/** Opens the "My car" setup from anywhere in the app. */
val LocalCarSetup = androidx.compose.runtime.compositionLocalOf<(CarSetupRequest) -> Unit> { {} }

private val FUELS = listOf("petrol", "diesel", "cng", "hybrid", "lpg")

/** The editable fields of a car profile. Kept as text so half-typed values survive. */
private class CarForm {
    var name by mutableStateOf("")
    var make by mutableStateOf("")
    var model by mutableStateOf("")
    var variant by mutableStateOf("")
    var year by mutableStateOf("")
    var fuel by mutableStateOf("petrol")
    var cc by mutableStateOf("")
    var cylinders by mutableStateOf("")
    var tank by mutableStateOf("")
    var price by mutableStateOf("")
    var currency by mutableStateOf("₹")
    var preset by mutableStateOf<String?>(null)
    var linked by mutableStateOf(false)
    var fromList by mutableStateOf(false)

    val unit get() = if (fuel == "cng") "kg" else "L"
    val ccOk get() = cc.isBlank() || cc.toIntOrNull()?.let { it in 50..10000 } == true
    val yearOk get() = year.isBlank() || year.toIntOrNull()?.let { it in 1980..Calendar.getInstance().get(Calendar.YEAR) + 1 } == true
    val priceOk get() = price.isBlank() || price.toDoubleOrNull()?.let { it in 1.0..10000.0 } == true
    val ok get() = (model.isNotBlank() || name.isNotBlank()) && ccOk && yearOk && priceOk

    fun use(p: CarPreset, v: CarVariant) {
        make = p.make; model = p.model; variant = v.name; fuel = v.fuel
        cc = v.engineCc?.toString() ?: ""; cylinders = v.cylinders?.toString() ?: ""
        tank = v.tank?.let { if (it % 1.0 == 0.0) "%.0f".format(it) else it.toString() } ?: ""
        preset = p.id; fromList = true
        if (year.isBlank()) year = (p.to ?: Calendar.getInstance().get(Calendar.YEAR)).toString()
    }

    fun load(o: JSONObject) {
        fun s(k: String) = if (o.isNull(k)) "" else o.optString(k)
        name = s("name"); make = s("make"); model = s("model"); variant = s("variant"); year = s("year")
        fuel = o.optString("fuel", "petrol"); cc = s("engine_cc"); cylinders = s("cylinders")
        tank = o.optDouble("tank").takeIf { !it.isNaN() }?.let { if (it % 1.0 == 0.0) "%.0f".format(it) else it.toString() } ?: ""
        price = o.optDouble("fuel_price").takeIf { !it.isNaN() }?.let { perLitre(it) } ?: ""
        currency = o.optString("currency", "₹"); preset = s("preset").ifBlank { null }; linked = o.optBoolean("linked")
    }

    fun json(id: String?) = JSONObject().apply {
        id?.let { put("id", it) }
        put("name", name.trim().ifBlank { listOf(make, model).filter { it.isNotBlank() }.joinToString(" ") })
        put("make", make.trim()); put("model", model.trim()); put("variant", variant.trim())
        put("year", year.toIntOrNull() ?: JSONObject.NULL); put("fuel", fuel)
        put("engine_cc", cc.toIntOrNull() ?: JSONObject.NULL); put("cylinders", cylinders.toIntOrNull() ?: JSONObject.NULL)
        put("tank", tank.toDoubleOrNull() ?: JSONObject.NULL); put("fuel_price", price.toDoubleOrNull() ?: JSONObject.NULL)
        put("currency", currency.trim().ifBlank { "₹" }); put("preset", preset ?: JSONObject.NULL)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CarSetupDialog(vm: DashViewModel, d: Dash, req: CarSetupRequest, onDone: () -> Unit) {
    val form = remember { CarForm() }
    var step by remember { mutableStateOf(if (req.id == null) 0 else 1) }
    var presets by remember { mutableStateOf<List<CarPreset>?>(null) }
    var saving by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(req.id == null) }
    val scope = rememberCoroutineScope()
    val v = d.vehicle
    // A VIN only counts when it comes from a real car, not the recorded drive.
    val liveVin = v.vin?.takeIf { !d.conn.replay && !d.conn.demo && d.conn.status == "connected" }

    LaunchedEffect(Unit) {
        runCatching { Api.presets() }.onSuccess { presets = it }.onFailure { presets = emptyList() }
        if (req.id != null) {
            runCatching { Api.car(req.id) }.onSuccess { form.load(it); loaded = true }.onFailure { vm.say("Couldn't load the car: ${it.message}"); onDone() }
        } else {
            if (liveVin != null) {
                v.make?.let { form.make = it }
                v.modelYears.maxOrNull()?.let { form.year = it.toString() }
                form.linked = true
            }
            d.vehicle.profile?.takeIf { !it.unset }?.let { p -> p.fuelPrice?.let { form.price = perLitre(it) }; form.currency = p.currency }
        }
    }

    Dialog(onDismissRequest = onDone, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text(if (req.id == null) (if (step == 0) "Which car is it?" else "Check the details") else "Edit car") },
                        navigationIcon = {
                            if (step == 1 && req.id == null) IconButton(onClick = { step = 0 }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                            else IconButton(onClick = onDone) { Icon(Icons.Filled.Close, "Close") }
                        },
                        actions = {
                            if (step == 1) TextButton(enabled = form.ok && !saving, onClick = {
                                saving = true
                                scope.launch {
                                    try {
                                        val body = form.json(req.id)
                                        if (req.id == null) body.put("activate", true)
                                        when {
                                            form.linked && liveVin != null -> body.put("vin", liveVin)
                                            !form.linked && req.id != null -> body.put("vin", "")
                                        }
                                        Api.saveCar(body)
                                        vm.loadCars()
                                        vm.say(when {
                                            req.id != null -> "Saved"
                                            d.conn.replay -> "${body.optString("name")} added. It's used when you connect to your car."
                                            else -> "${body.optString("name")} added and in use"
                                        })
                                        onDone()
                                    } catch (e: Exception) {
                                        vm.say("Couldn't save: ${e.message}")
                                    } finally { saving = false }
                                }
                            }) { Text("Save") }
                        },
                    )
                },
            ) { inner ->
                Column(Modifier.padding(inner).fillMaxSize().imePadding()) {
                    if (saving) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (step == 0) PickStep(d, liveVin, presets, form,
                        onPicked = { step = 1 }, onManual = { form.fromList = false; step = 1 })
                    else if (!loaded) LinearProgressIndicator(Modifier.fillMaxWidth())
                    else DetailsStep(form, liveVin, req.id != null, presets, onChangeModel = { step = 0 })
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PickStep(d: Dash, liveVin: String?, presets: List<CarPreset>?, form: CarForm, onPicked: () -> Unit, onManual: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var open by remember { mutableStateOf<String?>(null) }
    val v = d.vehicle
    val shown = remember(presets, query, v.make) {
        val words = query.lowercase().split(" ").filter { it.isNotBlank() }
        (presets ?: emptyList())
            .filter { p -> words.all { w -> "${p.make} ${p.model} ${p.from}".lowercase().contains(w) } }
            // the make read from the VIN first
            .sortedBy { p -> if (v.make != null && liveVin != null && makeMatches(p.make, v.make)) 0 else 1 }
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (liveVin != null) item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(16.dp).fillMaxWidth()) {
                    Text("Read from the connected car", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    Text(listOfNotNull(v.maker ?: "Maker not recognised", v.modelYears.takeIf { it.isNotEmpty() }?.let { "model year ${it.joinToString(" or ")}" })
                        .joinToString(" · "), style = MaterialTheme.typography.titleMedium)
                    Text("VIN $liveVin", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                    if (v.ecuNames.isNotEmpty()) Text("Engine computer: ${v.ecuNames.joinToString(", ")}", style = MaterialTheme.typography.bodySmall)
                    if (v.calibrationIds.isNotEmpty()) Text("Software: ${v.calibrationIds.joinToString(", ")}", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                    Text("The VIN doesn't say the model, so pick it below. It stays on this phone.", style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
        item {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("Search, e.g. i20, Swift, Nexon") }, leadingIcon = { Icon(Icons.Filled.Search, null) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None))
        }
        if (presets == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        items(shown, key = { it.id }) { p ->
            Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Column(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().clickable { open = if (open == p.id) null else p.id }.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.DirectionsCar, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.title, style = MaterialTheme.typography.titleMedium)
                            Text("${p.years} · ${p.variants.map { fuelLabel(it.fuel) }.distinct().joinToString(", ")}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(if (open == p.id) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null)
                    }
                    if (open == p.id) {
                        Text("Which engine?", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 16.dp))
                        FlowRow(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            p.variants.forEach { va ->
                                FilterChip(selected = false, onClick = { form.use(p, va); onPicked() }, label = {
                                    Text(listOfNotNull(va.name, va.engineCc?.let { "%,d cc".format(it) }).joinToString(" · "))
                                })
                            }
                        }
                    }
                }
            }
        }
        item {
            Spacer(Modifier.height(4.dp))
            OutlinedButton(onClick = onManual, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Edit, null); Spacer(Modifier.width(8.dp)); Text("My car isn't listed: enter the details")
            }
            Text("Any petrol car from about 2008 on (diesel from about 2010) gives the standard live data, whatever the model.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

private fun makeMatches(a: String, b: String) = a.lowercase().let { x -> val y = b.lowercase(); x.startsWith(y) || y.startsWith(x) || (x.contains("suzuki") && y.contains("suzuki")) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailsStep(form: CarForm, liveVin: String?, editing: Boolean, presets: List<CarPreset>?, onChangeModel: () -> Unit) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (form.fromList || form.preset != null) item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer), shape = RoundedCornerShape(16.dp)) {
                Text("Engine size and tank are typical values for this model. Check them against your owner's manual or registration papers.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
            }
        }
        if (editing) item {
            TextButton(onClick = onChangeModel, enabled = presets != null) { Text("Pick a different model from the list") }
        }
        item { Field("Nickname (optional)", form.name, { form.name = it }, placeholder = listOf(form.make, form.model).filter { it.isNotBlank() }.joinToString(" ")) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Field("Make", form.make, { form.make = it }, Modifier.weight(1f))
                Field("Model", form.model, { form.model = it }, Modifier.weight(1f), error = form.model.isBlank() && form.name.isBlank())
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Field("Variant", form.variant, { form.variant = it }, Modifier.weight(1.6f))
                Field("Year", form.year, { form.year = it.filter(Char::isDigit).take(4) }, Modifier.weight(1f), number = true, error = !form.yearOk)
            }
        }
        item {
            Text("Fuel", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FUELS.forEach { f ->
                    FilterChip(selected = form.fuel == f, onClick = { form.fuel = f },
                        label = { Text(if (f == "hybrid") "Hybrid" else fuelLabel(f)) })
                }
            }
            if (form.fuel == "diesel") Hint("Diesel fuel use is a rough estimate unless the car reports its own fuel rate. A fill-up calibration on the Trip tab makes it accurate.")
            if (form.fuel == "cng") Hint("Costs and mileage are per kg of CNG.")
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Field("Engine size", form.cc, { form.cc = it.filter(Char::isDigit).take(5) }, Modifier.weight(1.2f), number = true, suffix = "cc", error = !form.ccOk)
                Field("Cylinders", form.cylinders, { form.cylinders = it.filter(Char::isDigit).take(2) }, Modifier.weight(1f), number = true)
            }
            Hint("Engine size is used to estimate fuel use when the car has no airflow sensor.")
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Field("Fuel tank", form.tank, { form.tank = it.filter { c -> c.isDigit() || c == '.' }.take(5) }, Modifier.weight(1f), number = true, suffix = form.unit)
                Field("${fuelLabel(form.fuel)} price", form.price, { form.price = it.filter { c -> c.isDigit() || c == '.' }.take(8) }, Modifier.weight(1.2f),
                    number = true, prefix = form.currency, suffix = "/ ${form.unit}", error = !form.priceOk)
            }
        }
        item { Field("Currency symbol", form.currency, { form.currency = it.take(4) }, Modifier.width(160.dp)) }
        if (liveVin != null || (editing && form.linked)) item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Recognise this car automatically", style = MaterialTheme.typography.bodyLarge)
                    Text(if (liveVin != null) "Links this profile to the connected car's VIN, so it's picked by itself next time. Stored on this phone only."
                         else "Linked to a car's VIN. Turn off to unlink.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(form.linked, { form.linked = it })
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun Hint(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(top = 4.dp))

@Composable
private fun Field(
    label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier.fillMaxWidth(),
    number: Boolean = false, prefix: String? = null, suffix: String? = null, error: Boolean = false, placeholder: String? = null,
) = OutlinedTextField(
    value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true, isError = error, modifier = modifier,
    prefix = prefix?.let { { Text(it) } }, suffix = suffix?.let { { Text(it) } },
    placeholder = placeholder?.takeIf { it.isNotBlank() }?.let { { Text(it) } },
    keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text,
        capitalization = if (number) KeyboardCapitalization.None else KeyboardCapitalization.Words),
)
