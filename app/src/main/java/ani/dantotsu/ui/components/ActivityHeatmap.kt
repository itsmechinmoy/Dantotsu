package ani.dantotsu.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.ui.theme.PoppinsFamily
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/*
 * The outlined, rounded card, the month and weekday labels, the day summary and the Less/More
 * legend follow AniSequel's ActivityCalendarCard.
 * AniSequel, https://github.com/orintarotsumugi/AniSequel
 * Copyright (c) 2026 Rintarotsumugi, MIT License:
 * Permission is hereby granted, free of charge, to any person obtaining a copy of this software
 * and associated documentation files (the "Software"), to deal in the Software without
 * restriction, including without limitation the rights to use, copy, modify, merge, publish,
 * distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the
 * Software is furnished to do so, subject to the following conditions: The above copyright
 * notice and this permission notice shall be included in all copies or substantial portions of
 * the Software. THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A
 * PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE
 * LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR
 * OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER
 * DEALINGS IN THE SOFTWARE.
 */

private const val WEEKS = 26
private val CELL = 12.dp
private val GAP = 3.dp
private val CELL_SHAPE = RoundedCornerShape(3.dp)

/**
 * Daily activity over the last 26 weeks, one column per week (Monday first), like a GitHub
 * contribution grid, in an outlined rounded card. The heading opens the activity feed when
 * [onOpen] is given; tapping a day shows its count under the grid.
 */
@Composable
fun ActivityHeatmap(days: Map<LocalDate, Int>, onOpen: (() -> Unit)?, modifier: Modifier = Modifier) {
    Surface(
        modifier.fillMaxWidth().padding(start = 16.dp, top = 16.dp, end = 16.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(vertical = 12.dp)) {
            HeatmapHeading(days.values.sum(), onOpen)
            if (days.isNotEmpty()) HeatmapBody(days)
        }
    }
}

@Composable
private fun HeatmapHeading(total: Int, onOpen: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().then(if (onOpen != null) Modifier.clickable(onClick = onOpen) else Modifier)
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.activity), color = MaterialTheme.colorScheme.onSurface,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
            )
            if (total > 0) Text(
                LocalContext.current.resources.getQuantityString(R.plurals.activity_total, total, total),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = TextStyle(fontFamily = PoppinsFamily, fontSize = 12.sp),
            )
        }
        if (onOpen != null) Icon(
            painterResource(eltos.simpledialogfragment.R.drawable.ic_arrow_forward), null,
            tint = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun HeatmapBody(days: Map<LocalDate, Int>) {
    val today = remember { LocalDate.now() }
    val start = remember(today) { today.minusWeeks((WEEKS - 1).toLong()).with(DayOfWeek.MONDAY) }
    val max = (days.values.maxOrNull() ?: 1).coerceAtLeast(1)
    var picked by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    Row(Modifier.padding(top = 8.dp, start = 16.dp)) {
        WeekdayGutter()
        Column(Modifier.horizontalScroll(rememberScrollState(Int.MAX_VALUE)).padding(end = 16.dp)) {
            MonthLabels(start)
            Row(horizontalArrangement = Arrangement.spacedBy(GAP)) {
                for (w in 0 until WEEKS) {
                    Column(verticalArrangement = Arrangement.spacedBy(GAP)) {
                        for (d in 0 until 7) {
                            val date = start.plusDays((w * 7 + d).toLong())
                            DayCell(date, days[date] ?: 0, max, date.isAfter(today), date == picked) {
                                picked = date.takeUnless { it == picked }
                            }
                        }
                    }
                }
            }
        }
    }
    picked?.let { DaySummary(it, days[it] ?: 0) }
    Legend()
}

/** Every other weekday letter (Mon, Wed, Fri) beside its row, below the month row. */
@Composable
private fun WeekdayGutter() {
    Column(Modifier.padding(end = 6.dp), verticalArrangement = Arrangement.spacedBy(GAP)) {
        Spacer(Modifier.height(LABEL_HEIGHT))
        for (d in 0 until 7) {
            Box(Modifier.height(CELL), contentAlignment = Alignment.CenterStart) {
                if (d % 2 == 0) Text(
                    DayOfWeek.MONDAY.plus(d.toLong()).getDisplayName(java.time.format.TextStyle.NARROW, Locale.getDefault()),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = TextStyle(fontFamily = PoppinsFamily, fontSize = 9.sp, lineHeight = 9.sp),
                )
            }
        }
    }
}

private val LABEL_HEIGHT: Dp = 14.dp

/** The month's short name above the first week that starts in it. */
@Composable
private fun MonthLabels(start: LocalDate) {
    Row(Modifier.height(LABEL_HEIGHT), horizontalArrangement = Arrangement.spacedBy(GAP)) {
        for (w in 0 until WEEKS) {
            val first = start.plusWeeks(w.toLong())
            val newMonth = w > 0 && first.month != first.minusWeeks(1).month
            Box(Modifier.width(CELL)) {
                if (newMonth) Text(
                    first.month.getDisplayName(java.time.format.TextStyle.SHORT, Locale.getDefault()),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, softWrap = false, maxLines = 1,
                    style = TextStyle(fontFamily = PoppinsFamily, fontSize = 9.sp, lineHeight = 9.sp),
                    modifier = Modifier.wrapContentWidth(Alignment.Start, unbounded = true),
                )
            }
        }
    }
}

@Composable
private fun DayCell(date: LocalDate, count: Int, max: Int, future: Boolean, picked: Boolean, onClick: () -> Unit) {
    val colour = when {
        future -> Color.Transparent
        count == 0 -> MaterialTheme.colorScheme.surfaceContainerHighest
        else -> heatColour(count.toFloat() / max)
    }
    Box(
        Modifier.size(CELL).clip(CELL_SHAPE).background(colour)
            .then(if (picked) Modifier.border(1.5.dp, MaterialTheme.colorScheme.onSurface, CELL_SHAPE) else Modifier)
            .then(if (future) Modifier else Modifier.clickable(onClick = onClick)),
    )
}

@Composable
private fun heatColour(fraction: Float): Color =
    MaterialTheme.colorScheme.primary.copy(alpha = 0.25f + 0.75f * fraction.coerceIn(0f, 1f))

/** The count the service gives for the tapped day. */
@Composable
private fun DaySummary(date: LocalDate, count: Int) {
    Box(
        Modifier.fillMaxWidth().padding(start = 16.dp, top = 10.dp, end = 16.dp)
            .clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            LocalContext.current.resources.getQuantityString(R.plurals.updates_on_day, count, count) + " · " +
                date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)),
            color = MaterialTheme.colorScheme.onSurface,
            style = TextStyle(fontFamily = PoppinsFamily, fontSize = 13.sp),
        )
    }
}

@Composable
private fun Legend() {
    val label = TextStyle(fontFamily = PoppinsFamily, fontSize = 10.sp)
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, top = 10.dp, end = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(GAP, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.less), color = MaterialTheme.colorScheme.onSurfaceVariant, style = label)
        Box(Modifier.padding(start = 3.dp).size(10.dp).clip(CELL_SHAPE).background(MaterialTheme.colorScheme.surfaceContainerHighest))
        for (step in 1..4) Box(Modifier.size(10.dp).clip(CELL_SHAPE).background(heatColour(step / 4f)))
        Text(stringResource(R.string.more), color = MaterialTheme.colorScheme.onSurfaceVariant, style = label, modifier = Modifier.padding(start = 3.dp))
    }
}
