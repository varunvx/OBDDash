package com.obddash.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.obddash.app.DashViewModel
import com.obddash.app.data.Api
import com.obddash.app.data.Conn
import com.obddash.app.data.Dash
import com.obddash.app.data.SavedTrip
import kotlinx.coroutines.launch

enum class Tab(val label: String, val on: ImageVector, val off: ImageVector) {
    Live("Live", Icons.Filled.Speed, Icons.Outlined.Speed),
    Health("Health", Icons.Filled.HealthAndSafety, Icons.Outlined.HealthAndSafety),
    Trip("Trip", Icons.Filled.Route, Icons.Outlined.Route),
    Car("Car", Icons.Filled.DirectionsCar, Icons.Outlined.DirectionsCar),
    More("More", Icons.Filled.MoreHoriz, Icons.Outlined.MoreHoriz),
}

/** Short status for the top bar, plus a colour key: 0 good, 1 waiting, 2 trouble. */
fun connLabel(c: Conn): Pair<String, Int> = when {
    c.demo -> "Demo data" to 0
    c.replay -> "Recorded drive" to 0
    c.status == "connected" -> (if (c.focusUntil != null) "Live · decoding" else "Live") to 0
    c.status == "parked" -> ("Parked" + (c.voltage?.let { " · %.1f V".format(it) } ?: "")) to 1
    c.status == "waiting for bluetooth" -> "Connecting…" to 1
    c.status == "starting" -> "Starting…" to 1
    else -> "Reconnecting…" to 2
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashApp(
    vm: DashViewModel,
    startupNote: () -> String,
    onBluetoothSettings: () -> Unit,
    onStop: () -> Unit,
    onBackToStart: () -> Unit,
) {
    val dash by vm.dash.collectAsStateWithLifecycle()
    val reachable by vm.reachable.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(Tab.Live) }
    var tripOpen by remember { mutableStateOf<String?>(null) }
    var explain by remember { mutableStateOf<Explain?>(null) }
    val snack = remember { SnackbarHostState() }
    var carSetup by remember { mutableStateOf<CarSetupRequest?>(null) }
    var setupOffered by rememberSaveable { mutableStateOf(false) }
    // First connection to a real car with no car set up: open the setup once.
    LaunchedEffect(dash?.vehicle?.profile?.unset, dash?.conn?.status) {
        val d = dash ?: return@LaunchedEffect
        if (!setupOffered && d.vehicle.profile?.unset == true && !d.conn.replay && !d.conn.demo && d.conn.status == "connected") {
            setupOffered = true; carSetup = CarSetupRequest()
        }
    }

    LaunchedEffect(Unit) { vm.start() }
    LaunchedEffect(message) {
        message?.let { snack.showSnackbar(it); vm.messageShown() }
    }
    BackHandler(enabled = tripOpen != null) { tripOpen = null }
    BackHandler(enabled = tripOpen == null && tab != Tab.Live) { tab = Tab.Live }

    CompositionLocalProvider(LocalExplain provides { explain = it }, LocalCarSetup provides { carSetup = it }) {
        Scaffold(
            topBar = {
                if (tripOpen != null) {
                    TopAppBar(
                        title = { Text("Trip details") },
                        navigationIcon = { IconButton(onClick = { tripOpen = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                    )
                } else {
                    DashTopBar(dash, onBluetoothSettings, onStop, onBackToStart)
                }
            },
            bottomBar = {
                NavigationBar {
                    val faults = dash?.let { d -> d.dtcs.total + d.modules.list.filter { it.present }.sumOf { it.activeDtcs.size } } ?: 0
                    Tab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = tab == t,
                            onClick = { tab = t; tripOpen = null },
                            icon = {
                                if (t == Tab.Health && faults > 0) BadgedBox(badge = { Badge { Text("$faults") } }) { Icon(if (tab == t) t.on else t.off, null) }
                                else Icon(if (tab == t) t.on else t.off, null)
                            },
                            label = { Text(t.label) },
                        )
                    }
                }
            },
            snackbarHost = { SnackbarHost(snack) },
        ) { inner ->
            Box(Modifier.padding(inner).fillMaxSize()) {
                val d = dash
                if (d == null) {
                    Starting(if (reachable) "Loading…" else startupNote())
                } else {
                    Column(Modifier.fillMaxSize()) {
                        ConnBanner(d.conn, reachable, vm)
                        if (d.vehicle.otherCar && !d.conn.replay) OtherCarBanner { carSetup = CarSetupRequest() }
                        Box(Modifier.weight(1f)) {
                            val open = tripOpen
                            when {
                                open != null -> TripDetailScreen(vm, open)
                                tab == Tab.Live -> LiveScreen(vm, d)
                                tab == Tab.Health -> HealthScreen(vm, d)
                                tab == Tab.Trip -> TripScreen(vm, d, onOpenTrip = { tripOpen = it })
                                tab == Tab.Car -> CarScreen(vm, d)
                                else -> MoreScreen(vm, d)
                            }
                        }
                    }
                }
            }
        }
        explain?.let { ExplainSheet(it) { explain = null } }
        val d = dash
        carSetup?.let { r -> if (d != null) CarSetupDialog(vm, d, r) { carSetup = null } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DashTopBar(dash: Dash?, onBluetoothSettings: () -> Unit, onStop: () -> Unit, onBackToStart: () -> Unit) {
    val p = dash?.vehicle?.profile
    var menu by remember { mutableStateOf(false) }
    TopAppBar(
        title = {
            Column {
                Text(p?.name ?: "OBD Dash", maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sub = listOfNotNull(p?.variant, p?.year?.toString()).joinToString(" · ")
                if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        },
        actions = {
            dash?.let { d ->
                val (label, level) = connLabel(d.conn)
                val st = LocalStatus.current
                val color = when (level) { 0 -> st.good; 1 -> st.warn; else -> st.bad }
                Surface(shape = MaterialTheme.shapes.small, color = color.copy(alpha = .15f), contentColor = color) {
                    Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        StatusDot(color)
                        Spacer(Modifier.width(6.dp))
                        Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    }
                }
                val volts = d["ELM_VOLTAGE"]?.value ?: d["CONTROL_MODULE_VOLTAGE"]?.value ?: d.conn.voltage
                if (volts != null) {
                    Spacer(Modifier.width(8.dp))
                    Text("%.1f V".format(volts), style = MaterialTheme.typography.labelLarge)
                }
            }
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Menu") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text(if (dash?.conn?.replay == true) "Connect to my car" else "Back to start screen") },
                    leadingIcon = { Icon(Icons.Outlined.DirectionsCar, null) },
                    onClick = { menu = false; onBackToStart() },
                )
                DropdownMenuItem(text = { Text("Bluetooth settings") }, leadingIcon = { Icon(Icons.Outlined.Bluetooth, null) },
                    onClick = { menu = false; onBluetoothSettings() })
                DropdownMenuItem(text = { Text("Stop and exit") }, leadingIcon = { Icon(Icons.Outlined.PowerSettingsNew, null) },
                    onClick = { menu = false; onStop() })
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
    )
}

/** Explains what's happening when the car isn't sending live data. */
@Composable
private fun ConnBanner(c: Conn, reachable: Boolean, vm: DashViewModel) {
    val scope = rememberCoroutineScope()
    val text: String? = when {
        !reachable -> "Lost contact with the dashboard program. Retrying…"
        c.replay || c.demo || c.status == "connected" -> null
        c.status == "parked" -> if (c.parkedNote?.contains("not reachable") == true)
            "The adapter isn't reachable (unplugged, or its socket has no power). Waiting for it to come back."
        else "Waiting for the engine to start. Only the battery voltage is checked every 15 seconds, so the car's computers can sleep."
        c.error?.contains("ignition", true) == true -> "Turn the key to ON or start the engine."
        else -> "Reconnecting to the car automatically. Make sure the adapter is plugged in and the ignition is on." +
            (c.error?.let { "\n$it" } ?: "")
    }
    if (text == null) return
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
                color = MaterialTheme.colorScheme.onSecondaryContainer)
            if (c.status == "parked") TextButton(onClick = { vm.act("Wake") { Api.wake() } }) { Text("Wake now") }
        }
    }
}

@Composable
private fun Starting(note: String) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator()
        Spacer(Modifier.height(20.dp))
        Text(note, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun OtherCarBanner(onSetUp: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.tertiaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("This looks like a different car from your saved ones.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = onSetUp) { Text("Set it up") }
        }
    }
}
