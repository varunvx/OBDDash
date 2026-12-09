package com.obddash.app.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.ToggleOn
import androidx.compose.material.icons.filled.Web
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.obddash.app.DashViewModel
import com.obddash.app.data.Api
import com.obddash.app.data.Dash

/** Tools that only the full web dashboard has so far. Each opens it on the right tab, inside the app. */
private data class Tool(val title: String, val sub: String, val icon: ImageVector, val hash: String)

private val TOOLS = listOf(
    Tool("Hidden Hyundai data", "Maker's private engine values, the byte map and discoveries", Icons.Filled.Science, "tab=decode&scroll=tabs"),
    Tool("Switch finder", "Find which hidden bit belongs to the brake, clutch, A/C… (on the Hidden data page)", Icons.Filled.ToggleOn, "tab=decode&scroll=tabs"),
    Tool("Under the hood", "Every reading in a table, Mode 06 numbers, raw adapter log and CAN monitor", Icons.AutoMirrored.Filled.ListAlt, "tab=hood&scroll=tabs"),
    Tool("Full web dashboard", "The original dashboard, all tabs", Icons.Filled.Web, "tab=live"),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreScreen(vm: DashViewModel, d: Dash) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val page = open
    if (page != null) {
        BackHandler { open = null }
        Column(Modifier.fillMaxSize()) {
            TopAppBar(
                title = { Text(page) },
                navigationIcon = { IconButton(onClick = { open = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                windowInsets = WindowInsets(0, 0, 0, 0),      // the app's own top bar already sits under the status bar
            )
            WebDashboard(TOOLS.firstOrNull { it.title == page }?.hash ?: "tab=live")
        }
        return
    }
    val live = d.conn.status == "connected" && !d.conn.replay
    LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
        item { SectionTitle("Automatic trips", modifier = Modifier.padding(horizontal = 16.dp)) }
        item { Column(Modifier.padding(horizontal = 16.dp)) { AutoTripsCard() } }
        item { SectionTitle("Advanced tools", modifier = Modifier.padding(horizontal = 16.dp)) }
        TOOLS.forEach { t ->
            item {
                ListItem(
                    headlineContent = { Text(t.title) },
                    supportingContent = { Text(t.sub) },
                    leadingContent = { Icon(t.icon, null) },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.clickableRow { open = t.title },
                )
            }
        }
        item { SectionTitle("Reading", modifier = Modifier.padding(horizontal = 16.dp)) }
        item {
            ListItem(
                headlineContent = { Text(if (d.conn.focusUntil != null) "Decoding hidden data now" else "Decode hidden data for 10 minutes") },
                supportingContent = { Text("Reads the maker's private blocks more often. Turns on by itself during a trip.") },
                leadingContent = { Icon(Icons.Filled.Timer, null) },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.clickableRow(enabled = live) {
                    vm.act("Decode") { Api.focus(if (d.conn.focusUntil != null) 0 else 10) }
                },
            )
        }
        item {
            Spacer(Modifier.height(16.dp))
            Text(
                "OBD Dash only reads from the car. It never clears fault codes or changes any setting.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }
}

private fun Modifier.clickableRow(enabled: Boolean = true, onClick: () -> Unit) =
    this.clickable(enabled = enabled, onClick = onClick)

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebDashboard(hash: String) {
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.cacheMode = WebSettings.LOAD_NO_CACHE
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(v: WebView, req: WebResourceRequest): Boolean {
                        if (req.url.host == "127.0.0.1") return false
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, req.url)) }
                        return true
                    }
                }
                loadUrl("${Api.BASE}/#$hash")
            }
        },
        onRelease = { it.destroy() },
    )
}
