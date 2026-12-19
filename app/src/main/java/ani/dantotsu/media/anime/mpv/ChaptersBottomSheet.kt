package ani.dantotsu.media.anime.mpv

import ani.dantotsu.ui.components.nestedScrollToViews

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Column
import ani.dantotsu.R
import ani.dantotsu.ui.components.SheetSurface
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.theme.PoppinsFamily
import java.util.Locale

/**
 * Bottom sheet displaying merged MPV / extension / AniSkip chapters and seeking on selection.
 */
class ChaptersBottomSheet : ComposeBottomSheetFragment() {

    override val opensOverImmersiveScreen = true

    private var chapters: List<PlayerChapter> = emptyList()
    private var activeIndex: Int = -1
    private var onChapterSelected: ((PlayerChapter) -> Unit)? = null
    private var onDismissed: (() -> Unit)? = null

    @Composable
    override fun Content() {
        val listState = rememberLazyListState()
        LaunchedEffect(Unit) { if (activeIndex in chapters.indices) listState.scrollToItem(activeIndex) }
        // the theme's surface with rounded top corners, like the other player sheets
        SheetSurface(handle = false) {
        Column(Modifier.padding(vertical = 16.dp)) {
            Text(
                stringResource(R.string.player_chapters_title),
                color = MaterialTheme.colorScheme.onBackground,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp),
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
            )
            // android:maxHeight does nothing on a RecyclerView: the list ran to the sheet's full height,
            // scrolling with the sheet
            LazyColumn(state = listState, modifier = Modifier.nestedScrollToViews()) {
                itemsIndexed(chapters) { position, item ->
                    val selected = position == activeIndex
                    val label = if (item.name.isBlank()) "#${position + 1}:" else "#${position + 1}: ${item.name}"
                    val style = TextStyle(
                        fontFamily = PoppinsFamily,
                        fontSize = 14.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        fontStyle = if (selected) FontStyle.Italic else FontStyle.Normal,
                    )
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                onChapterSelected?.invoke(item)
                                dismiss()
                            }
                            .padding(horizontal = 20.dp, vertical = 12.dp)
                            .alpha(if (selected) 1f else 0.88f),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            label,
                            color = MaterialTheme.colorScheme.onBackground,
                            style = style,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = 12.dp),
                        )
                        Text(formatChapterTime(item.startTimeSec), color = MaterialTheme.colorScheme.onBackground, style = style)
                    }
                }
            }
        }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        onDismissed?.invoke()
    }

    companion object {
        fun formatChapterTime(secondsDouble: Double): String {
            val totalSeconds = secondsDouble.toLong().coerceAtLeast(0L)
            val hours = totalSeconds / 3600L
            val minutes = totalSeconds % 3600L / 60L
            val seconds = totalSeconds % 60L
            return if (hours > 0L) {
                String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
            } else {
                String.format(Locale.US, "%02d:%02d", minutes, seconds)
            }
        }

        fun newInstance(
            chapters: List<PlayerChapter>,
            activeIndex: Int,
            onSelected: (PlayerChapter) -> Unit,
            onDismissed: () -> Unit = {},
        ): ChaptersBottomSheet {
            return ChaptersBottomSheet().apply {
                this.chapters = chapters
                this.activeIndex = activeIndex
                this.onChapterSelected = onSelected
                this.onDismissed = onDismissed
            }
        }
    }
}
