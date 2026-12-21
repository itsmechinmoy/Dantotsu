package ani.dantotsu.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.ui.theme.PoppinsFamily

/**
 * The look of the profile stats, the statistics page and the media Info tab, from the UI settings:
 * [classic] brings back the old rows and charts, [containers] off drops the small cards of the new one.
 */
class InfoLayout(val classic: Boolean, val containers: Boolean)

@Composable
fun rememberInfoLayout(): InfoLayout = remember {
    InfoLayout(PrefManager.getVal(PrefName.ClassicLayout), PrefManager.getVal(PrefName.LayoutContainers))
}

/** One figure in a [StatTileGrid]: the value over a short label. [content] replaces the value text. */
class StatTile(
    val label: String,
    val value: String = "",
    val accent: Boolean = false,
    val onClick: (() -> Unit)? = null,
    val onLongClick: (() -> Unit)? = null,
    val content: (@Composable () -> Unit)? = null,
)

private val TileValue = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 18.sp)
private val TileLabel = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 10.sp, lineHeight = 12.sp)

/** Figures in rows of [columns], as small tiles or, without containers, straight on the background. */
@Composable
fun StatTileGrid(
    tiles: List<StatTile>,
    containers: Boolean,
    modifier: Modifier = Modifier,
    columns: Int = 3,
    gap: Dp = 6.dp,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (containers) gap else 8.dp)) {
        tiles.chunked(columns).forEach { row ->
            // every tile of a row as tall as the tallest one
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
                row.forEach { StatTileCell(it, containers, Modifier.weight(1f).fillMaxHeight()) }
                repeat(columns - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StatTileCell(tile: StatTile, containers: Boolean, modifier: Modifier) {
    val click = if (tile.onClick != null || tile.onLongClick != null) {
        Modifier.combinedClickable(onClick = { tile.onClick?.invoke() }, onLongClick = tile.onLongClick)
    } else Modifier
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier.clip(shape)
            .then(if (containers) Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh) else Modifier)
            .then(click)
            .padding(horizontal = if (containers) 9.dp else 2.dp, vertical = if (containers) 5.dp else 2.dp),
    ) {
        // one line, shrinking long values (dates, studio names) instead of wrapping the tile taller
        tile.content?.invoke() ?: androidx.compose.foundation.text.BasicText(
            tile.value, maxLines = if (tile.value.contains('\n')) 3 else 1, overflow = TextOverflow.Ellipsis,
            style = TileValue.copy(color = if (tile.accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface),
            autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 14.sp, stepSize = 0.5.sp),
        )
        androidx.compose.foundation.text.BasicText(
            tile.label, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = TileLabel.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
            autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 10.sp, stepSize = 0.5.sp),
        )
    }
}

/**
 * A small card (12dp corners, 10dp padding) with an optional title. Without containers the same
 * content sits on the background with the title as a plain heading.
 */
@Composable
fun SmallCard(
    containers: Boolean,
    modifier: Modifier = Modifier,
    title: String? = null,
    titleEnd: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val heading: @Composable () -> Unit = {
        if (title != null) Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
            Text(
                title, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f),
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = if (containers) 14.sp else 16.sp),
            )
            titleEnd?.invoke()
        }
    }
    if (containers) {
        Surface(
            modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(Modifier.padding(10.dp)) {
                heading()
                content()
            }
        }
    } else {
        Column(modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp)) {
            heading()
            content()
        }
    }
}
