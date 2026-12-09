package com.obddash.app.ui

import android.annotation.SuppressLint
import android.graphics.Color
import android.view.MotionEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline

/** Mileage bands used to colour the route. */
private data class Band(val label: String, val color: Int, val test: (Double?) -> Boolean)

private val BANDS = listOf(
    Band("Stopped / idle", Color.rgb(150, 150, 150)) { it == null },
    Band("Under 8 km/L", Color.rgb(211, 47, 47)) { it != null && it < 8 },
    Band("8–12", Color.rgb(245, 124, 0)) { it != null && it >= 8 && it < 12 },
    Band("12–16", Color.rgb(192, 202, 51)) { it != null && it >= 12 && it < 16 },
    Band("16–20", Color.rgb(67, 160, 71)) { it != null && it >= 16 && it < 20 },
    Band("20+", Color.rgb(0, 121, 107)) { it != null && it >= 20 },
)

private fun bandOf(k: Double?) = BANDS.indexOfFirst { it.test(k) }

/** Instant km/L at each second: speed / fuel flow, only when moving. */
fun instantKmpl(series: Map<String, List<Double?>>): List<Double?> {
    val spd = series["SPEED"].orEmpty()
    val lph = series["LPH"].orEmpty()
    return spd.indices.map { i ->
        val s = spd[i]; val l = lph.getOrNull(i)
        if (s != null && l != null && s > 3 && l > 0.05) (s / l).coerceAtMost(40.0) else null
    }
}

fun hasRoute(series: Map<String, List<Double?>>) = series["LAT"].orEmpty().count { it != null } >= 2

/**
 * The trip's route on OpenStreetMap, coloured by instant mileage. [hover] (the second picked on the charts)
 * is shown as a marker, so the map and charts can be read together.
 */
@SuppressLint("ClickableViewAccessibility")
@Composable
fun RouteMap(series: Map<String, List<Double?>>, hover: Int?) {
    val lat = series["LAT"].orEmpty()
    val lon = series["LON"].orEmpty()
    val kmpl = remember(series) { instantKmpl(series) }
    val pts = remember(series) { lat.indices.mapNotNull { i -> lat[i]?.let { a -> lon.getOrNull(i)?.let { b -> i to GeoPoint(a, b) } } } }

    Box(Modifier.fillMaxWidth().height(300.dp).clip(RoundedCornerShape(16.dp))) {
        AndroidView(
            modifier = Modifier.fillMaxWidth().height(300.dp),
            factory = { ctx ->
                Configuration.getInstance().apply {
                    load(ctx, ctx.getSharedPreferences("osmdroid", 0))
                    userAgentValue = ctx.packageName           // OpenStreetMap asks apps to identify themselves
                }
                MapView(ctx).apply {
                    setTileSource(TileSourceFactory.MAPNIK)
                    setMultiTouchControls(true)
                    zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
                    // let the map pan without the list scrolling underneath
                    setOnTouchListener { v, e ->
                        v.parent?.requestDisallowInterceptTouchEvent(e.action != MotionEvent.ACTION_UP && e.action != MotionEvent.ACTION_CANCEL)
                        false
                    }
                    // one polyline per run of points in the same mileage band
                    var i = 0
                    while (i < pts.size - 1) {
                        val b = bandOf(kmpl.getOrNull(pts[i].first))
                        val line = Polyline(this).apply {
                            outlinePaint.color = BANDS[b].color
                            outlinePaint.strokeWidth = 12f
                            outlinePaint.strokeCap = android.graphics.Paint.Cap.ROUND
                        }
                        val run = mutableListOf(pts[i].second)
                        var j = i + 1
                        while (j < pts.size) {
                            run += pts[j].second
                            if (bandOf(kmpl.getOrNull(pts[j].first)) != b) break
                            j++
                        }
                        line.setPoints(run)
                        overlays.add(line)
                        i = j.coerceAtMost(pts.size - 1).let { if (it == i) i + 1 else it }
                    }
                    pts.firstOrNull()?.let { overlays.add(dot(this, it.second, "Start")) }
                    pts.lastOrNull()?.let { overlays.add(dot(this, it.second, "End")) }
                    val box = BoundingBox.fromGeoPointsSafe(pts.map { it.second })
                    addOnFirstLayoutListener { _, _, _, _, _ -> zoomToBoundingBox(box.increaseByScale(1.3f), false) }
                }
            },
            update = { map ->
                map.overlays.removeAll { it is Marker && it.title == "here" }
                hover?.let { h ->
                    pts.minByOrNull { kotlin.math.abs(it.first - h) }?.let { (_, p) ->
                        map.overlays.add(Marker(map).apply {
                            position = p; title = "here"
                            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                        })
                    }
                }
                map.invalidate()
            },
            onRelease = { it.onDetach() },
        )
        Text("© OpenStreetMap contributors", style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.align(Alignment.BottomEnd).background(androidx.compose.ui.graphics.Color.White.copy(alpha = .7f)).padding(horizontal = 4.dp))
    }
    // legend
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        BANDS.drop(1).forEach { b ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Color(b.color)))
                Spacer(Modifier.width(3.dp))
                Text(b.label, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
    Text("Colour = mileage at that moment (km/L). Grey = stopped or idling.", style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
}

private fun dot(map: MapView, p: GeoPoint, label: String) = Marker(map).apply {
    position = p; title = label
    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
}
