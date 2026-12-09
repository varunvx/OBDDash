package com.obddash.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

// ---------------------------------------------------------------------- explanations

/** What the "i" sheet shows for a value or a section. */
data class Explain(val title: String, val text: String?, val normal: String? = null, val code: String? = null)

/** Screens call this to open the explanation sheet. Provided by DashApp. */
val LocalExplain = compositionLocalOf<(Explain) -> Unit> { {} }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExplainSheet(e: Explain, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp).navigationBarsPadding()) {
            Text(e.title, style = MaterialTheme.typography.headlineSmall)
            if (!e.text.isNullOrBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(e.text, style = MaterialTheme.typography.bodyLarge)
            }
            if (!e.normal.isNullOrBlank()) {
                Spacer(Modifier.height(16.dp))
                Text("What's normal", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(4.dp))
                Text(e.normal, style = MaterialTheme.typography.bodyMedium)
            }
            if (!e.code.isNullOrBlank()) {
                Spacer(Modifier.height(16.dp))
                Text(e.code, style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun InfoButton(e: Explain?) {
    if (e == null) return
    val open = LocalExplain.current
    IconButton(onClick = { open(e) }, modifier = Modifier.size(32.dp)) {
        Icon(Icons.Outlined.Info, contentDescription = "What is ${e.title}?", modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---------------------------------------------------------------------- layout

@Composable
fun SectionTitle(text: String, explain: Explain? = null, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f, fill = false))
        InfoButton(explain)
    }
}

@Composable
fun PanelCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(20.dp),
    ) { Column(Modifier.padding(16.dp), content = content) }
}

/** Two equal columns, filled row by row. */
@Composable
fun <T> TwoColumns(items: List<T>, gap: Int = 12, cell: @Composable RowScope.(T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(gap.dp)) {
        items.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(gap.dp)) {
                row.forEach { cell(it) }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun StatTile(
    label: String,
    value: String,
    unit: String = "",
    modifier: Modifier = Modifier,
    note: String? = null,
    alert: Boolean = false,
    spark: List<Float>? = null,
    explain: Explain? = null,
) {
    val open = LocalExplain.current
    val container = if (alert) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainer
    val onContainer = if (alert) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface
    Card(
        modifier = modifier.let { if (explain != null) it.clip(RoundedCornerShape(20.dp)).clickable { open(explain) } else it },
        colors = CardDefaults.cardColors(containerColor = container, contentColor = onContainer),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = onContainer.copy(alpha = .75f),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                if (unit.isNotEmpty()) {
                    Spacer(Modifier.width(4.dp))
                    Text(unit, style = MaterialTheme.typography.bodyMedium, color = onContainer.copy(alpha = .7f),
                        modifier = Modifier.padding(bottom = 4.dp), maxLines = 1)
                }
            }
            if (!note.isNullOrEmpty()) Text(note, style = MaterialTheme.typography.bodySmall, color = onContainer.copy(alpha = .75f), maxLines = 2)
            if (spark != null && spark.size > 1) {
                Spacer(Modifier.height(6.dp))
                Sparkline(spark, Modifier.fillMaxWidth().height(28.dp), MaterialTheme.colorScheme.primary)
            }
        }
    }
}

/** A small rounded label: "Passed", "Waiting for a drive", "3 faults"... */
@Composable
fun Pill(text: String, strong: Boolean = false, color: Color? = null) {
    val bg = when {
        color != null -> color.copy(alpha = .18f)
        strong -> MaterialTheme.colorScheme.errorContainer
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    val fg = when {
        color != null -> color
        strong -> MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(color = bg, contentColor = fg, shape = RoundedCornerShape(50)) {
        Text(text, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp), maxLines = 1)
    }
}

@Composable
fun StatusDot(color: Color, size: Int = 8) {
    Box(Modifier.size(size.dp).clip(CircleShape).let { m -> m }) {
        Canvas(Modifier.size(size.dp)) { drawCircle(color) }
    }
}

/** One line in a card: name (and an optional sub-line) on the left, something on the right. */
@Composable
fun ListRow(
    title: String,
    sub: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().let { if (onClick != null) it.clickable(onClick = onClick) else it }.padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (!sub.isNullOrBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
    }
}

@Composable
fun KeyValue(key: String, value: String, mono: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
        Text(key, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(.45f))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontFamily = if (mono) FontFamily.Monospace else null,
            textAlign = TextAlign.End, modifier = Modifier.weight(.55f))
    }
}

@Composable
fun Divider() = HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))

@Composable
fun EmptyNote(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 8.dp))
}

// ---------------------------------------------------------------------- drawing

@Composable
fun Sparkline(values: List<Float>, modifier: Modifier, color: Color) {
    Canvas(modifier) {
        if (values.size < 2) return@Canvas
        var lo = values.min()
        var hi = values.max()
        if (hi - lo < 1e-6f) { hi += 1f; lo -= 1f }
        val stepX = size.width / (values.size - 1)
        val p = Path()
        values.forEachIndexed { i, v ->
            val x = i * stepX
            val y = size.height - (v - lo) / (hi - lo) * size.height
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        drawPath(p, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
        val fill = Path().apply {
            addPath(p)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(fill, color.copy(alpha = .12f))
    }
}

/**
 * Round gauge: 240° arc, filled up to the value, optional red zone at the top end.
 * Value and unit are drawn in the middle.
 */
@Composable
fun Gauge(
    label: String,
    value: Double?,
    max: Double,
    unit: String,
    modifier: Modifier = Modifier,
    redFrom: Double? = null,
    majorEvery: Double,
    tickLabel: (Double) -> String,
    explain: Explain? = null,
) {
    val open = LocalExplain.current
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val fillColor = MaterialTheme.colorScheme.primary
    val red = LocalStatus.current.bad
    val tickColor = MaterialTheme.colorScheme.onSurfaceVariant
    val textMeasurer = androidx.compose.ui.text.rememberTextMeasurer()
    val tickStyle = MaterialTheme.typography.labelSmall.copy(color = tickColor)
    Card(
        modifier = modifier.let { if (explain != null) it.clip(RoundedCornerShape(24.dp)).clickable { open(explain) } else it },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(24.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).padding(10.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.matchParentSize()) {
                val stroke = 12.dp.toPx()
                val r = size.minDimension / 2 - stroke
                val c = Offset(size.width / 2, size.height / 2)
                val tl = Offset(c.x - r, c.y - r)
                val sz = Size(r * 2, r * 2)
                val start = 150f
                val sweep = 240f
                drawArc(track, start, sweep, false, tl, sz, style = Stroke(stroke, cap = StrokeCap.Round))
                if (redFrom != null) {
                    val a = (redFrom / max).toFloat() * sweep
                    drawArc(red.copy(alpha = .45f), start + a, sweep - a, false, tl, sz, style = Stroke(stroke, cap = StrokeCap.Butt))
                }
                val f = ((value ?: 0.0) / max).coerceIn(0.0, 1.0).toFloat()
                if (f > 0.002f) {
                    val over = redFrom != null && (value ?: 0.0) >= redFrom
                    drawArc(if (over) red else fillColor, start, sweep * f, false, tl, sz, style = Stroke(stroke, cap = StrokeCap.Round))
                }
                // major ticks and their labels
                var t = 0.0
                while (t <= max + 1e-9) {
                    val ang = Math.toRadians((start + sweep * (t / max)).toDouble())
                    val inner = r - stroke * 1.1f
                    val outer = r - stroke * 0.6f
                    drawLine(tickColor, Offset(c.x + inner * cos(ang).toFloat(), c.y + inner * sin(ang).toFloat()),
                        Offset(c.x + outer * cos(ang).toFloat(), c.y + outer * sin(ang).toFloat()), strokeWidth = 1.5.dp.toPx())
                    val lr = r - stroke * 1.95f
                    val txt = textMeasurer.measure(tickLabel(t), tickStyle)
                    drawText(txt, topLeft = Offset(c.x + lr * cos(ang).toFloat() - txt.size.width / 2f,
                        c.y + lr * sin(ang).toFloat() - txt.size.height / 2f))
                    t += majorEvery
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 36.dp)) {
                Text(if (value == null) "—" else "%,d".format(Math.round(value)), fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
                Text(unit, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp))
        }
    }
}

/** Piston-in-cylinder drawing; filled when it has misfires. */
@Composable
fun CylinderIcon(bad: Boolean, modifier: Modifier = Modifier) {
    val ink = if (bad) LocalStatus.current.bad else MaterialTheme.colorScheme.onSurface
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val sw = 2.dp.toPx()
        drawRoundRect(ink, Offset(w * .16f, h * .12f), Size(w * .68f, h * .76f),
            androidx.compose.ui.geometry.CornerRadius(w * .12f), style = Stroke(sw))
        drawRoundRect(ink, Offset(w * .22f, h * .48f), Size(w * .56f, h * .2f),
            androidx.compose.ui.geometry.CornerRadius(w * .05f), style = if (bad) androidx.compose.ui.graphics.drawscope.Fill else Stroke(sw))
        drawLine(ink, Offset(w / 2, h * .68f), Offset(w / 2, h * .86f), strokeWidth = sw)
        drawLine(ink, Offset(w / 2, 0f), Offset(w / 2, h * .12f), strokeWidth = sw)
    }
}
