package ani.dantotsu.profile

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.profile.ChartBuilder.Companion.ChartPacket
import ani.dantotsu.ui.components.SmallCard
import ani.dantotsu.ui.theme.PoppinsFamily
import ani.dantotsu.util.ColorEditor
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Which part of the statistics page a chart belongs to. */
enum class StatSection(val title: Int) {
    OVERVIEW(R.string.stats_overview),
    GENRES(R.string.stats_genres_tags),
    YEARS(R.string.stats_years),
    PEOPLE(R.string.stats_people),
}

/** How a chart is drawn on the statistics page (the ⤢ button still opens the full AAChart). */
enum class StatKind { DONUT, STATUS, COLUMNS, LINE, RADAR, BARS }

/**
 * One chart of the statistics page: [packets] holds one series per user (two when comparing),
 * [full] the detailed chart opened in [SingleStatActivity].
 */
class StatChart(
    val title: String,
    val section: StatSection,
    val kind: StatKind,
    val packets: List<ChartPacket>,
    val full: com.github.aachartmodel.aainfographics.aachartcreator.AAOptions,
)

private val Label = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 11.sp, lineHeight = 14.sp)
private val Small = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 9.sp, lineHeight = 11.sp)

private fun Number.fmt(): String {
    val d = toDouble()
    return if (d == kotlin.math.floor(d)) String.format(java.util.Locale.getDefault(), "%,d", d.toLong())
    else String.format(java.util.Locale.getDefault(), "%.1f", d)
}

/** One row of chart data: a name and a value per series. */
private class Point(val name: String, val values: List<Double>)

private fun points(packets: List<ChartPacket>): List<Point> {
    val first = packets.firstOrNull() ?: return emptyList()
    return first.names.indices.map { i ->
        Point(first.names[i].toString(), packets.map { p -> p.statData.getOrNull(i)?.toDouble() ?: 0.0 })
    }
}

/** The colours of the two compared users, as the old charts used. */
@Composable
private fun seriesColors(): List<Color> {
    val primary = MaterialTheme.colorScheme.primary
    return remember(primary) { listOf(primary, Color(ColorEditor.oppositeColor(primary.toArgb()))) }
}

/** Slice colours from the theme: primary through tertiary, every other one deeper, so any theme reads the same way. */
@Composable
private fun slicePalette(size: Int): List<Color> {
    val scheme = MaterialTheme.colorScheme
    return remember(scheme.primary, scheme.tertiary, scheme.surface, size) {
        List(size) { i ->
            val t = if (size <= 1) 0f else i / (size - 1f)
            val c = androidx.compose.ui.graphics.lerp(scheme.primary, scheme.tertiary, t)
            if (i % 2 == 1) androidx.compose.ui.graphics.lerp(c, scheme.surface, 0.35f) else c
        }
    }
}

/** A small titled card with the ⤢ button that opens the detailed chart. */
@Composable
fun StatChartCard(chart: StatChart, containers: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    SmallCard(
        containers, modifier, title = chart.title,
        titleEnd = {
            Icon(
                painterResource(R.drawable.ic_open_24), null, tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp).clip(CircleShape).clickable(onClick = onOpen),
            )
        },
    ) {
        if (chart.packets.size > 1) SeriesLegend(chart.packets)
        when (chart.kind) {
            StatKind.DONUT -> if (chart.packets.size == 1) DonutChart(chart.packets) else BarList(chart.packets, 10)
            StatKind.STATUS -> if (chart.packets.size == 1) StatusStrip(chart.packets) else BarList(chart.packets, 10)
            StatKind.COLUMNS -> ColumnChart(chart.packets)
            StatKind.LINE -> LineChart(chart.packets)
            StatKind.RADAR -> {
                RadarChart(chart.packets)
                BarList(chart.packets, 10)
            }
            StatKind.BARS -> BarList(chart.packets, 10)
        }
    }
}

@Composable
private fun SeriesLegend(packets: List<ChartPacket>) {
    val colors = seriesColors()
    Row(Modifier.padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        packets.forEachIndexed { i, p ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(colors[i % 2]))
                Text(p.username, color = MaterialTheme.colorScheme.onSurfaceVariant, style = Label, modifier = Modifier.padding(start = 4.dp))
            }
        }
    }
}

/** Share of a whole (format, country): a donut with the total inside and a legend beside it. */
@Composable
private fun DonutChart(packets: List<ChartPacket>) {
    val data = points(packets).filter { it.values[0] > 0 }.sortedByDescending { it.values[0] }
    if (data.isEmpty()) return
    val total = data.sumOf { it.values[0] }
    val colors = slicePalette(data.size)
    var expanded by rememberSaveable { mutableStateOf(false) }
    val shown = if (expanded) data else data.take(6)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(104.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(104.dp)) {
                val stroke = 16.dp.toPx()
                var start = -90f
                data.forEachIndexed { i, p ->
                    val sweep = (p.values[0] / total * 360f).toFloat()
                    drawArc(
                        colors[i], start, (sweep - 1f).coerceAtLeast(0.5f), false,
                        topLeft = Offset(stroke / 2, stroke / 2),
                        size = Size(size.width - stroke, size.height - stroke),
                        style = Stroke(stroke),
                    )
                    start += sweep
                }
            }
            Text(total.fmt(), color = MaterialTheme.colorScheme.onSurface, style = Label.copy(fontSize = 14.sp))
        }
        Column(Modifier.weight(1f).padding(start = 14.dp).animateContentSize()) {
            shown.forEachIndexed { i, p ->
                LegendRow(colors[i], p.name, p.values[0], total)
            }
            if (data.size > 6) MoreToggle(expanded) { expanded = !expanded }
        }
    }
}

@Composable
private fun LegendRow(color: Color, name: String, value: Double, total: Double) {
    Row(Modifier.padding(vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(
            prettyName(name), color = MaterialTheme.colorScheme.onSurface, style = Label, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = 6.dp),
        )
        Text(value.fmt(), color = MaterialTheme.colorScheme.onSurface, style = Label)
        Text(
            " ${(value / total * 100).fmt()}%", color = MaterialTheme.colorScheme.onSurfaceVariant, style = Small,
            modifier = Modifier.width(40.dp), textAlign = TextAlign.End,
        )
    }
}

/** API names such as TV_SHORT or PLANNING read as "TV Short", "Planning". */
private fun prettyName(name: String): String =
    if (name.any { it.isLowerCase() }) name
    else name.split('_').joinToString(" ") { w -> if (w.length <= 3) w else w.lowercase().replaceFirstChar(Char::titlecase) }

/** How the list splits by status: one stacked strip and a legend. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatusStrip(packets: List<ChartPacket>) {
    val data = points(packets).filter { it.values[0] > 0 }.sortedByDescending { it.values[0] }
    if (data.isEmpty()) return
    val total = data.sumOf { it.values[0] }
    val colors = slicePalette(data.size)
    Row(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp))) {
        data.forEachIndexed { i, p ->
            Box(Modifier.weight(max(p.values[0] / total, 0.01).toFloat()).fillMaxHeight().background(colors[i]))
        }
    }
    FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        data.forEachIndexed { i, p ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(colors[i]))
                Text("${prettyName(p.name)} ", color = MaterialTheme.colorScheme.onSurfaceVariant, style = Label, modifier = Modifier.padding(start = 4.dp))
                Text(p.values[0].fmt(), color = MaterialTheme.colorScheme.onSurface, style = Label)
            }
        }
    }
}

private fun leadingNumber(s: String): Double = Regex("""\d+(\.\d+)?""").find(s)?.value?.toDoubleOrNull() ?: Double.MAX_VALUE

/** Scores and lengths: columns in their natural order, scrolling sideways when there are many. */
@Composable
private fun ColumnChart(packets: List<ChartPacket>) {
    val data = points(packets).sortedBy { leadingNumber(it.name) }
    if (data.isEmpty()) return
    val colors = seriesColors()
    val maxValue = data.maxOf { it.values.max() }.takeIf { it > 0 } ?: 1.0
    val group = if (packets.size > 1) 30.dp else 24.dp
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // squeeze the columns to fit the card first; scroll only when they would get too thin to read
        val wide = 18.dp * data.size * packets.size.coerceAtMost(2) > maxWidth
        Row(
            Modifier.then(if (wide) Modifier.horizontalScroll(rememberScrollState()) else Modifier.fillMaxWidth()),
            verticalAlignment = Alignment.Bottom,
        ) {
            data.forEach { p ->
                Column(
                    Modifier.then(if (wide) Modifier.width(group) else Modifier.weight(1f)),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    FitText(p.values[0].fmt(), MaterialTheme.colorScheme.onSurfaceVariant, Small)
                    Row(Modifier.height(110.dp).padding(horizontal = 3.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        p.values.forEachIndexed { s, v ->
                            Box(
                                Modifier.weight(1f).fillMaxHeight((v / maxValue).toFloat().coerceIn(0.02f, 1f))
                                    .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)).background(colors[s % 2])
                            )
                        }
                    }
                    FitText(prettyName(p.name), MaterialTheme.colorScheme.onSurface, Small, Modifier.padding(top = 2.dp))
                }
            }
        }
    }
}

/** Release and start years: a filled line from the oldest year to the newest. */
@Composable
private fun LineChart(packets: List<ChartPacket>) {
    val data = points(packets).sortedBy { leadingNumber(it.name) }
    if (data.size < 2) {
        BarList(packets, 10)
        return
    }
    val colors = seriesColors()
    val maxValue = data.maxOf { it.values.max() }.takeIf { it > 0 } ?: 1.0
    val grid = MaterialTheme.colorScheme.outlineVariant
    Row {
        Column(Modifier.height(120.dp).padding(end = 6.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Text(maxValue.fmt(), color = MaterialTheme.colorScheme.onSurfaceVariant, style = Small)
            Text("0", color = MaterialTheme.colorScheme.onSurfaceVariant, style = Small)
        }
        Canvas(Modifier.weight(1f).height(120.dp)) {
            val step = size.width / (data.size - 1)
            listOf(0f, 0.5f, 1f).forEach { f ->
                drawLine(grid, Offset(0f, size.height * f), Offset(size.width, size.height * f), 1f)
            }
            for (s in packets.indices.reversed()) {
                val line = Path()
                data.forEachIndexed { i, p ->
                    val x = i * step
                    val y = size.height - (p.values[s] / maxValue * size.height).toFloat()
                    if (i == 0) line.moveTo(x, y) else line.lineTo(x, y)
                }
                val fill = Path().apply {
                    addPath(line)
                    lineTo(size.width, size.height)
                    lineTo(0f, size.height)
                    close()
                }
                drawPath(fill, Brush.verticalGradient(listOf(colors[s % 2].copy(alpha = 0.35f), Color.Transparent)))
                drawPath(line, colors[s % 2], style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(start = 24.dp, top = 2.dp)) {
        val labels = listOf(data.first(), data[data.size / 2], data.last())
        labels.forEachIndexed { i, p ->
            Text(
                p.name, color = MaterialTheme.colorScheme.onSurface, style = Small, modifier = Modifier.weight(1f),
                textAlign = when (i) { 0 -> TextAlign.Start; 1 -> TextAlign.Center; else -> TextAlign.End },
            )
        }
    }
    val peak = data.maxBy { it.values[0] }
    Text(
        "${peak.name}: ${peak.values[0].fmt()}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = Small,
        modifier = Modifier.padding(top = 2.dp),
    )
}

/** Genres: a radar of the top eight, each user scaled to their own largest value. */
@Composable
private fun RadarChart(packets: List<ChartPacket>) {
    val data = points(packets).sortedByDescending { it.values[0] }.take(8)
    if (data.size < 3) return
    val colors = seriesColors()
    val web = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurface
    val maxes = packets.indices.map { s -> data.maxOf { it.values[s] }.takeIf { it > 0 } ?: 1.0 }
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    Canvas(Modifier.fillMaxWidth().height(210.dp).padding(vertical = 6.dp)) {
        val r = min(size.width, size.height) / 2 - 30.dp.toPx()
        val c = Offset(size.width / 2, size.height / 2)
        val n = data.size
        fun at(i: Int, f: Float): Offset {
            val a = -PI / 2 + 2 * PI * i / n
            return Offset(c.x + (r * f * cos(a)).toFloat(), c.y + (r * f * sin(a)).toFloat())
        }
        listOf(0.33f, 0.66f, 1f).forEach { f ->
            val ring = Path()
            for (i in 0 until n) {
                val o = at(i, f)
                if (i == 0) ring.moveTo(o.x, o.y) else ring.lineTo(o.x, o.y)
            }
            ring.close()
            drawPath(ring, web, style = Stroke(1f))
        }
        for (i in 0 until n) drawLine(web, c, at(i, 1f), 1f)
        for (s in packets.indices.reversed()) {
            val shape = Path()
            data.forEachIndexed { i, p ->
                val o = at(i, (p.values[s] / maxes[s]).toFloat().coerceIn(0.04f, 1f))
                if (i == 0) shape.moveTo(o.x, o.y) else shape.lineTo(o.x, o.y)
            }
            shape.close()
            drawPath(shape, colors[s % 2].copy(alpha = 0.3f))
            drawPath(shape, colors[s % 2], style = Stroke(2.dp.toPx()))
        }
        data.forEachIndexed { i, p ->
            val layout = measurer.measure(p.name, Small.copy(color = labelColor))
            val o = at(i, 1.18f)
            drawText(layout, topLeft = Offset(o.x - layout.size.width / 2f, o.y - layout.size.height / 2f))
        }
    }
}

/** Ranked lists (tags, voice actors, studios, staff, genres): the top [initial], then "Show more". */
@Composable
private fun BarList(packets: List<ChartPacket>, initial: Int) {
    val data = points(packets).filter { p -> p.values.any { it > 0 } }.sortedByDescending { it.values[0] }
    if (data.isEmpty()) return
    val colors = seriesColors()
    val maxValue = data.maxOf { it.values.max() }.takeIf { it > 0 } ?: 1.0
    var expanded by rememberSaveable { mutableStateOf(false) }
    val shown = if (expanded) data else data.take(initial)
    Column(Modifier.padding(top = 4.dp).animateContentSize()) {
        shown.forEach { p ->
            Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    prettyName(p.name), color = MaterialTheme.colorScheme.onSurface, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.width(112.dp),
                    style = Label, autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = Label.fontSize, stepSize = 0.5.sp),
                )
                Column(Modifier.weight(1f).padding(horizontal = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    p.values.forEachIndexed { s, v ->
                        Box(
                            Modifier.fillMaxWidth((v / maxValue).toFloat().coerceIn(0.02f, 1f))
                                .height(if (p.values.size > 1) 5.dp else 8.dp)
                                .clip(RoundedCornerShape(4.dp)).background(colors[s % 2])
                        )
                    }
                }
                Text(
                    p.values.joinToString(" · ") { it.fmt() }, color = MaterialTheme.colorScheme.onSurfaceVariant, style = Label,
                    maxLines = 1, textAlign = TextAlign.End, modifier = Modifier.width(if (p.values.size > 1) 64.dp else 44.dp),
                )
            }
        }
        if (data.size > initial) MoreToggle(expanded) { expanded = !expanded }
    }
}

@Composable
private fun MoreToggle(expanded: Boolean, onClick: () -> Unit) {
    Text(
        stringResource(if (expanded) R.string.stats_show_less else R.string.stats_show_more),
        color = MaterialTheme.colorScheme.primary, style = Label,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 4.dp),
    )
}

/** One line that shrinks (down to 7sp) to fit its column instead of being cut. */
@Composable
private fun FitText(text: String, color: Color, style: TextStyle, modifier: Modifier = Modifier) {
    androidx.compose.foundation.text.BasicText(
        text, modifier, style = style.copy(color = color, textAlign = TextAlign.Center), maxLines = 1,
        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp),
    )
}
