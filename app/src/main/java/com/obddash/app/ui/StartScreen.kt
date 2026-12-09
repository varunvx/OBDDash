package com.obddash.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

data class Adapter(val name: String, val address: String)

/** First screen: pick the paired adapter, then connect, or try a recorded drive without a car. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StartScreen(
    adapters: List<Adapter>,
    selected: Int,
    onSelect: (Int) -> Unit,
    status: String?,
    onConnect: () -> Unit,
    onReplay: () -> Unit,
    onBluetoothSettings: () -> Unit,
) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(Modifier.height(24.dp))
            Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.primaryContainer) {
                Icon(Icons.Filled.DirectionsCar, null, Modifier.padding(16.dp).size(40.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Text("OBD Dash", style = MaterialTheme.typography.displaySmall)
            Text("Live data, health check and trips from your car's OBD port.", style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant)

            Spacer(Modifier.height(12.dp))
            var open by remember { mutableStateOf(false) }
            val label = adapters.getOrNull(selected)?.let { "${it.name}  ·  ${it.address}" }
                ?: "No paired adapter yet"
            ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it && adapters.isNotEmpty() }) {
                OutlinedTextField(
                    value = label,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("OBD adapter") },
                    leadingIcon = { Icon(Icons.Filled.Bluetooth, null) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) },
                    supportingText = { Text("Pair \"OBDII\" in Bluetooth settings first (PIN 1234 or 0000).") },
                    modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
                )
                ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    adapters.forEachIndexed { i, a ->
                        DropdownMenuItem(
                            text = { Column { Text(a.name); Text(a.address, style = MaterialTheme.typography.bodySmall) } },
                            onClick = { onSelect(i); open = false },
                        )
                    }
                }
            }

            Button(onClick = onConnect, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Icon(Icons.Filled.DirectionsCar, null)
                Spacer(Modifier.width(8.dp))
                Text("Connect to car")
            }
            FilledTonalButton(onClick = onReplay, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Icon(Icons.Filled.PlayCircle, null)
                Spacer(Modifier.width(8.dp))
                Text("Try with a recorded drive")
            }
            TextButton(onClick = onBluetoothSettings, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.Settings, null)
                Spacer(Modifier.width(8.dp))
                Text("Open Bluetooth settings")
            }

            if (!status.isNullOrBlank()) {
                Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = MaterialTheme.shapes.medium) {
                    Text(status, Modifier.padding(14.dp), color = MaterialTheme.colorScheme.onTertiaryContainer)
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.Top) {
                Icon(Icons.Outlined.Lock, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                Text(
                    "Read only: never clears codes or changes anything in the car. Ignition ON or engine running. " +
                        "Don't look at the phone while driving.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
