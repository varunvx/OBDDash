package com.obddash.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.obddash.app.DashViewModel
import com.obddash.app.data.Api

/** A "Petrol price" row; tapping it lets the user change the price per litre used for trip costs. */
@Composable
fun FuelPriceRow(vm: DashViewModel, price: Double?, currency: String, fuel: String = "Petrol", unit: String = "L") {
    var editing by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable { editing = true }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("$fuel price", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(.45f))
        Text(price?.let { "$currency${perLitre(it)} per ${unitWord(unit)}" } ?: "Not set", style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(6.dp))
        Icon(Icons.Outlined.Edit, "Change $fuel price", tint = MaterialTheme.colorScheme.primary)
    }
    if (editing) FuelPriceDialog(vm, price, currency, fuel, unit) { editing = false }
}

@Composable
fun FuelPriceDialog(vm: DashViewModel, price: Double?, currency: String, fuel: String = "Petrol", unit: String = "L", onDone: () -> Unit) {
    val start = price?.let { perLitre(it) } ?: ""
    // Old price selected, so typing replaces it.
    var field by remember { mutableStateOf(TextFieldValue(start, TextRange(0, start.length))) }
    val text = field.text
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val value = text.trim().toDoubleOrNull()
    val ok = value != null && value in 1.0..10000.0
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("$fuel price") },
        text = {
            Column {
                Text("Price per ${unitWord(unit)} at the pump. Used for the trip cost from now on; saved trips keep their old cost.",
                    style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = field,
                    onValueChange = { v -> field = v.copy(text = v.text.filter { c -> c.isDigit() || c == '.' }.take(8)) },
                    prefix = { Text(currency) }, suffix = { Text("/ $unit") }, singleLine = true, isError = text.isNotEmpty() && !ok,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.padding(top = 16.dp).fillMaxWidth().focusRequester(focus),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = ok, onClick = {
                vm.act("Saving the price") { Api.setFuelPrice(value!!); vm.say("$fuel price set to $currency${perLitre(value)} per ${unitWord(unit)}") }
                onDone()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } },
    )
}

/** 112.5 -> "112.50", 103.0 -> "103": prices keep their paise. */
fun perLitre(p: Double): String = if (p % 1.0 == 0.0) "%.0f".format(p) else "%.2f".format(p)

fun unitWord(unit: String) = if (unit == "kg") "kg" else "litre"
