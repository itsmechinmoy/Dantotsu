package ani.dantotsu.media.novel.novelreader

import android.content.Context
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentContainerView
import ani.dantotsu.R
import ani.dantotsu.ui.components.ViewHighlightRipple
import ani.dantotsu.ui.components.DropdownRowText
import ani.dantotsu.ui.components.HandleIconButton
import ani.dantotsu.ui.components.HandleSpinner
import ani.dantotsu.ui.components.HandleText
import ani.dantotsu.ui.components.IconHandle
import ani.dantotsu.ui.components.SliderHandle
import ani.dantotsu.ui.components.SpinnerHandle
import ani.dantotsu.ui.components.TextHandle
import ani.dantotsu.ui.components.ViewHandle
import ani.dantotsu.ui.components.handleLayer
import ani.dantotsu.ui.components.shown
import ani.dantotsu.ui.reader.ReaderAutoScrollBar
import ani.dantotsu.ui.reader.ReaderGradient
import ani.dantotsu.ui.reader.ReaderChapterButton
import ani.dantotsu.ui.reader.ReaderChapterLabel
import ani.dantotsu.ui.reader.ReaderSliderPanel
import ani.dantotsu.ui.reader.margins
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily

/** A box whose top margin the activity moves below a notch. */
@Stable
class MarginHandle : ViewHandle() {
    var topMargin by mutableIntStateOf(0)
}

/**
 * The novel reader's overlay controls, drawn in Compose. The reader pages stay in
 * [novelReaderFragmentContainer]; the member names match the old view binding so the activity
 * drives the controls the same way as before.
 */
class NovelReaderViews(private val context: Context) {
    val novelReaderFragmentContainer = FragmentContainerView(context).apply {
        id = R.id.novelReaderFragmentContainer
    }

    val novelReaderBack = IconHandle(R.drawable.ic_round_arrow_back_ios_new_24)
    val novelReaderChapterSelect = SpinnerHandle()
    val novelReaderTitle = TextHandle()
    val novelReaderDownload = IconHandle(R.drawable.ic_download_24, visible = false)
    val novelReaderTts = IconHandle(R.drawable.ic_round_volume_up_24)
    val novelReaderAutoScroll = IconHandle(R.drawable.ic_round_swipe_vertical_24)
    val novelReaderSettings = IconHandle(R.drawable.ic_round_settings_24)
    val novelReaderSource = TextHandle()
    val novelReaderTopLayout = MarginHandle()

    val novelReaderTtsPrev = IconHandle(R.drawable.ic_round_skip_previous_24)
    val novelReaderTtsPlayPause = IconHandle(R.drawable.ic_round_play_arrow_24)
    val novelReaderTtsNext = IconHandle(R.drawable.ic_round_skip_next_24)
    val novelReaderTtsSpeed = TextHandle("1.0x")
    val novelReaderTtsStop = IconHandle(R.drawable.ic_round_close_24)
    val novelReaderTtsCard = ViewHandle(visible = false)

    val novelReaderPageNumber = TextHandle()
    val novelReaderSlider = SliderHandle(0f, 1f)

    val novelReaderPreviousChapter = IconHandle(R.drawable.ic_round_skip_previous_24)
    val novelReaderPrevChap = TextHandle()
    val novelReaderNextChap = TextHandle()
    val novelReaderNextChapter = IconHandle(R.drawable.ic_round_skip_next_24)
    val novelReaderBottomCont = ViewHandle()

    val novelReaderCont = ViewHandle(visible = false)
    val progress = ViewHandle()

    val autoScrollSpeedUp = IconHandle(R.drawable.ic_add)
    val autoScrollPlayPause = IconHandle(R.drawable.ic_round_play_arrow_24)
    val autoScrollSpeedDown = IconHandle(R.drawable.ic_minus)

    val novelReaderAutoScrollPlayBar = ViewHandle(visible = false)

    init {
        novelReaderSlider.contentDescription = context.getString(R.string.current_page)
        novelReaderPreviousChapter.contentDescription = context.getString(R.string.previous)
        novelReaderNextChapter.contentDescription = context.getString(R.string.next)
        autoScrollSpeedUp.contentDescription = "Speed Up"
        autoScrollPlayPause.contentDescription = "Play/Pause"
        autoScrollSpeedDown.contentDescription = "Speed Down"
    }

    private val overlayView = ComposeView(context).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent { DantotsuTheme { NovelReaderOverlay(this@NovelReaderViews) } }
    }

    val root = FrameLayout(context).apply {
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        addView(novelReaderFragmentContainer, FrameLayout.LayoutParams(-1, -1))
        addView(overlayView, FrameLayout.LayoutParams(-1, -1))
    }
}

@Composable
private fun NovelReaderOverlay(v: NovelReaderViews) = ViewHighlightRipple {
    Box(Modifier.fillMaxSize()) {
        if (v.novelReaderCont.shown) {
            Column(Modifier.fillMaxSize().handleLayer(v.novelReaderCont).focusGroup()) {
                NovelTopBar(v)
                Box(Modifier.fillMaxWidth().weight(1f).margins(top = (-24).dp, bottom = (-24).dp)) {
                    NovelTtsCard(v, Modifier.align(Alignment.BottomCenter).padding(bottom = 90.dp))
                    ReaderSliderPanel(
                        v.novelReaderPageNumber, v.novelReaderSlider,
                        Modifier.align(Alignment.BottomEnd).padding(16.dp),
                    )
                }
                NovelBottomBar(v)
            }
        }
        if (v.progress.shown) {
            CircularProgressIndicator(Modifier.align(Alignment.Center).size(48.dp).handleLayer(v.progress))
        }
        ReaderAutoScrollBar(
            v.novelReaderAutoScrollPlayBar, v.autoScrollSpeedUp, v.autoScrollPlayPause, v.autoScrollSpeedDown,
            Modifier.align(Alignment.CenterEnd).padding(end = 16.dp),
        )
    }
}

@Composable
private fun NovelTopBar(v: NovelReaderViews) {
    val topMargin = with(LocalDensity.current) { v.novelReaderTopLayout.topMargin.toDp() }
    Box(Modifier.fillMaxWidth()) {
        ReaderGradient(top = true, modifier = Modifier.matchParentSize())
        ReaderGradient(top = true, modifier = Modifier.matchParentSize())
        Column(
            Modifier
                .fillMaxWidth()
                .padding(top = topMargin, bottom = 32.dp)
                .handleLayer(v.novelReaderTopLayout)
                .padding(8.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                HandleIconButton(v.novelReaderBack, buttonBackground = true)
                Column(Modifier.weight(1f)) {
                    HandleSpinner(
                        v.novelReaderChapterSelect,
                        Modifier.margins(bottom = (-10).dp),
                        item = { position, text, _ -> NovelChapterRow(v, position, text) },
                    )
                    HandleText(
                        v.novelReaderTitle,
                        TextStyle(fontFamily = PoppinsFamily, fontSize = 12.sp, color = colorResource(R.color.bg_white)),
                        Modifier.fillMaxWidth().padding(end = 48.dp),
                        maxLines = 1,
                    )
                }
                Row {
                    // wrap_content ImageButton: the icon plus the button background's 12dp side padding
                    HandleIconButton(v.novelReaderDownload, width = 48.dp, tint = null, buttonBackground = true)
                    HandleIconButton(v.novelReaderTts, iconSize = 24.dp, buttonBackground = true)
                    HandleIconButton(v.novelReaderAutoScroll, iconSize = 24.dp, buttonBackground = true)
                    HandleIconButton(v.novelReaderSettings, iconSize = 24.dp, buttonBackground = true)
                }
            }
            HandleText(
                v.novelReaderSource,
                TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color.White, textAlign = TextAlign.End),
                Modifier.fillMaxWidth().margins(top = (-8).dp).padding(end = 16.dp),
            )
        }
    }
}

/** A chapter row of the drop-down: the open chapter ticked, bold and tinted with the theme colour. */
@Composable
private fun NovelChapterRow(v: NovelReaderViews, position: Int, text: String) {
    val adapter = v.novelReaderChapterSelect.adapter as? NovelReaderActivity.ChapterSelectAdapter
    val picked = position == (adapter?.selectedIndex ?: v.novelReaderChapterSelect.selectedItemPosition)
    val primary = MaterialTheme.colorScheme.primary
    if (picked) {
        Box(Modifier.fillMaxSize().background(primary.copy(alpha = 40 / 255f)), contentAlignment = Alignment.CenterStart) {
            DropdownRowText("✓  $text", primary)
        }
    } else {
        DropdownRowText(text, MaterialTheme.colorScheme.onSurface, bold = false)
    }
}

@Composable
private fun NovelTtsCard(v: NovelReaderViews, modifier: Modifier) {
    if (!v.novelReaderTtsCard.shown) return
    Surface(
        modifier = modifier.handleLayer(v.novelReaderTtsCard),
        shape = RoundedCornerShape(24.dp),
        color = Color(0xE618181B),
        shadowElevation = 8.dp,
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            // default ImageButtons: 12dp side and 10dp top padding from their background, icon fitted inside
            HandleIconButton(v.novelReaderTtsPrev, size = 36.dp, iconSize = 12.dp, buttonBackground = true)
            HandleIconButton(v.novelReaderTtsPlayPause, size = 44.dp, iconSize = 20.dp, buttonBackground = true)
            HandleIconButton(v.novelReaderTtsNext, size = 36.dp, iconSize = 12.dp, buttonBackground = true)
            HandleText(
                v.novelReaderTtsSpeed,
                TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color.White),
                Modifier.padding(horizontal = 8.dp),
            )
            HandleIconButton(v.novelReaderTtsStop, size = 36.dp, iconSize = 12.dp, tint = Color(0xFFFF5252), buttonBackground = true)
        }
    }
}

@Composable
private fun NovelBottomBar(v: NovelReaderViews) {
    if (!v.novelReaderBottomCont.shown) return
    // The XML bar had marginBottom -48dp, but LinearLayout leaves negative margins out of its
    // total, so that -48dp only cancelled the middle panel's -24dp/-24dp and the bar sat on the
    // screen's bottom edge. Compose's Column counts it, which pushed the bar 48dp off screen.
    Box(Modifier.fillMaxWidth().handleLayer(v.novelReaderBottomCont)) {
        ReaderGradient(top = false, modifier = Modifier.matchParentSize())
        ReaderGradient(top = false, modifier = Modifier.matchParentSize())
        Row(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 8.dp).padding(8.dp).height(IntrinsicSize.Min)) {
            ReaderChapterButton(v.novelReaderPreviousChapter)
            ReaderChapterLabel(v.novelReaderPrevChap, end = false, modifier = Modifier.weight(1f))
            ReaderChapterLabel(v.novelReaderNextChap, end = true, modifier = Modifier.weight(1f))
            ReaderChapterButton(v.novelReaderNextChapter)
        }
    }
}
