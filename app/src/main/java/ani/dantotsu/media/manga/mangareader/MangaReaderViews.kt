package ani.dantotsu.media.manga.mangareader

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import ani.dantotsu.R
import ani.dantotsu.ui.components.ViewHighlightRipple
import ani.dantotsu.media.novel.novelreader.MarginHandle
import ani.dantotsu.ui.components.HandleIconButton
import ani.dantotsu.ui.components.HandleSlider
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
import ani.dantotsu.ui.reader.ReaderChapterButton
import ani.dantotsu.ui.reader.ReaderChapterLabel
import ani.dantotsu.ui.reader.ReaderGradient
import ani.dantotsu.ui.reader.margins
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import com.alexvasilkov.gestures.views.GestureFrameLayout

/** The page slider's panel: along the bottom, or a 48dp-wide bar down the side when [vertical]. */
@Stable
class SliderPanelHandle : ViewHandle() {
    var vertical by mutableStateOf(false)
}

/**
 * The manga reader: its pages stay Android views ([mangaReaderSwipy] and what it holds), the
 * controls over them are drawn in Compose. Member names match the old view binding so the activity
 * drives them the same way as before.
 */
class MangaReaderViews(private val context: Context) {
    private val match = ViewGroup.LayoutParams.MATCH_PARENT

    val mangaReaderPager = ViewPager2(context).apply {
        orientation = ViewPager2.ORIENTATION_VERTICAL
        layoutParams = FrameLayout.LayoutParams(match, match)
    }
    val mangaReaderRecycler = RecyclerView(context).apply {
        clipToPadding = false
        layoutParams = FrameLayout.LayoutParams(match, match)
    }
    val mangaReaderRecyclerContainer = GestureFrameLayout(context).apply {
        controller.settings.apply {
            doubleTapZoom = 1.5f
            maxZoom = 6f
            isRestrictRotation = true
            isRotationEnabled = true
        }
        layoutParams = FrameLayout.LayoutParams(match, match)
        addView(mangaReaderRecycler)
    }
    val mangaReaderWebGpuContainer = FrameLayout(context).apply {
        visibility = View.GONE
        layoutParams = FrameLayout.LayoutParams(match, match)
    }
    val mangaReaderSwipy = Swipy(context).apply {
        layoutParams = FrameLayout.LayoutParams(match, match)
        addView(mangaReaderPager)
        addView(mangaReaderRecyclerContainer)
        addView(mangaReaderWebGpuContainer)
    }

    val BottomSwipeText = TextHandle(context.getString(R.string.app_name))
    val BottomSwipeContainer = ViewHandle().apply { alpha = 0f }
    val TopSwipeText = TextHandle(context.getString(R.string.app_name))
    val TopSwipeContainer = ViewHandle().apply { alpha = 0f }
    val RightSwipeText = TextHandle(context.getString(R.string.app_name))
    val RightSwipeContainer = ViewHandle().apply { alpha = 0f }
    val LeftSwipeText = TextHandle(context.getString(R.string.app_name))
    val LeftSwipeContainer = ViewHandle().apply { alpha = 0f }

    val mangaReaderBack = IconHandle(R.drawable.ic_round_arrow_back_ios_new_24)
    val mangaReaderChapterSelect = SpinnerHandle()
    val mangaReaderTitle = TextHandle()
    val mangaReaderDownload = IconHandle(R.drawable.ic_download_24, visible = false)
    val mangaReaderTranslate = IconHandle(R.drawable.ic_round_translate_24)
    val mangaReaderMusic = IconHandle(R.drawable.ic_round_music_note_24, visible = false)
    val mangaReaderSettings = IconHandle(R.drawable.ic_round_settings_24)
    val mangaReaderSource = TextHandle()
    val mangaReaderTopLayout = MarginHandle()

    val mangaReaderSlider = SliderHandle(1f, 100f).apply {
        stepSize = 1f
        // the default value is below valueFrom; start on the first page
        value = 1f
    }
    val mangaReaderSliderContainer = SliderPanelHandle()

    val mangaReaderPreviousChapter = IconHandle(R.drawable.ic_round_skip_previous_24)
    val mangaReaderPrevChap = TextHandle()
    val mangaReaderNextChap = TextHandle()
    val mangaReaderNextChapter = IconHandle(R.drawable.ic_round_skip_next_24)
    val mangaReaderBottomLayout = ViewHandle()

    val mangaReaderCont = ViewHandle(visible = false)
    val mangaReaderPageNumber = TextHandle()

    val autoScrollSpeedUp = IconHandle(R.drawable.ic_add)
    val autoScrollPlayPause = IconHandle(R.drawable.ic_round_play_arrow_24)
    val autoScrollSpeedDown = IconHandle(R.drawable.ic_minus)
    val mangaReaderAutoScrollPlayBar = ViewHandle(visible = false)

    val mangaReaderEInkOverlay = ViewHandle(visible = false).apply { alpha = 0f }

    init {
        mangaReaderTranslate.contentDescription = context.getString(R.string.manga_translator)
        mangaReaderMusic.contentDescription = context.getString(R.string.reader_play_music)
        mangaReaderSlider.contentDescription = context.getString(R.string.current_page)
        mangaReaderPreviousChapter.contentDescription = context.getString(R.string.previous)
        mangaReaderNextChapter.contentDescription = context.getString(R.string.next)
        autoScrollSpeedUp.contentDescription = "Speed Up"
        autoScrollPlayPause.contentDescription = "Play/Pause"
        autoScrollSpeedDown.contentDescription = "Speed Down"
    }

    private val overlayView = ComposeView(context).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent { DantotsuTheme { MangaReaderOverlay(this@MangaReaderViews) } }
    }

    val root = FrameLayout(context).apply {
        layoutParams = ViewGroup.LayoutParams(match, match)
        addView(mangaReaderSwipy)
        addView(overlayView, FrameLayout.LayoutParams(match, match))
    }
}

@Composable
private fun MangaReaderOverlay(v: MangaReaderViews) = ViewHighlightRipple {
    Box(Modifier.fillMaxSize()) {
        SwipeHint(v.BottomSwipeContainer, v.BottomSwipeText, SwipeEdge.Bottom)
        SwipeHint(v.TopSwipeContainer, v.TopSwipeText, SwipeEdge.Top)
        SwipeHint(v.RightSwipeContainer, v.RightSwipeText, SwipeEdge.Right)
        SwipeHint(v.LeftSwipeContainer, v.LeftSwipeText, SwipeEdge.Left)
        if (v.mangaReaderCont.shown) {
            Column(Modifier.fillMaxSize().handleLayer(v.mangaReaderCont).focusGroup()) {
                MangaTopBar(v)
                Box(Modifier.fillMaxWidth().weight(1f).margins(top = (-24).dp, bottom = (-24).dp)) {
                    MangaSliderPanel(v)
                }
                MangaBottomBar(v)
            }
        }
        OutlinedPageNumber(v.mangaReaderPageNumber, Modifier.align(Alignment.BottomCenter))
        ReaderAutoScrollBar(
            v.mangaReaderAutoScrollPlayBar, v.autoScrollSpeedUp, v.autoScrollPlayPause, v.autoScrollSpeedDown,
            Modifier.align(Alignment.CenterEnd).padding(end = 16.dp),
        )
        if (v.mangaReaderEInkOverlay.shown) {
            Box(Modifier.fillMaxSize().handleLayer(v.mangaReaderEInkOverlay).background(Color.Black))
        }
    }
}

private enum class SwipeEdge { Top, Bottom, Left, Right }

/** The next/previous chapter card that slides in while the page is pulled past its edge. */
@Composable
private fun BoxScope.SwipeHint(container: ViewHandle, label: TextHandle, edge: SwipeEdge) {
    if (!container.shown) return
    val dark = Color(0x80000000)
    val (place, gradient, cardAlign) = when (edge) {
        SwipeEdge.Bottom -> Triple(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(192.dp),
            Brush.verticalGradient(listOf(Color.Transparent, dark)), Alignment.TopCenter,
        )
        SwipeEdge.Top -> Triple(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().height(192.dp),
            Brush.verticalGradient(listOf(dark, Color.Transparent)), Alignment.BottomCenter,
        )
        SwipeEdge.Right -> Triple(
            Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(192.dp),
            Brush.horizontalGradient(listOf(Color.Transparent, dark)), Alignment.Center,
        )
        SwipeEdge.Left -> Triple(
            Modifier.align(Alignment.CenterStart).fillMaxHeight().width(192.dp),
            Brush.horizontalGradient(listOf(dark, Color.Transparent)), Alignment.Center,
        )
    }
    Box(place.handleLayer(container)) {
        Box(Modifier.matchParentSize().background(gradient))
        Surface(
            modifier = Modifier.align(cardAlign),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(2.dp, MaterialTheme.colorScheme.secondary),
        ) {
            HandleText(
                label,
                TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurface),
                Modifier.padding(8.dp).padding(horizontal = 8.dp),
            )
        }
    }
}

@Composable
private fun MangaTopBar(v: MangaReaderViews) {
    val topMargin = with(LocalDensity.current) { v.mangaReaderTopLayout.topMargin.toDp() }
    Box(Modifier.fillMaxWidth()) {
        ReaderGradient(top = true, modifier = Modifier.matchParentSize())
        ReaderGradient(top = true, modifier = Modifier.matchParentSize())
        Column(
            Modifier
                .fillMaxWidth()
                .padding(top = topMargin, bottom = 32.dp)
                .handleLayer(v.mangaReaderTopLayout)
                .padding(8.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                HandleIconButton(v.mangaReaderBack, buttonBackground = true)
                Column(Modifier.weight(1f)) {
                    HandleSpinner(v.mangaReaderChapterSelect, Modifier.margins(bottom = (-10).dp))
                    HandleText(
                        v.mangaReaderTitle,
                        TextStyle(
                            fontFamily = PoppinsFamily, fontSize = 12.sp, color = colorResource(R.color.bg_white),
                            shadow = Shadow(Color.Black, Offset(1f, 1f), 1f),
                        ),
                        Modifier.fillMaxWidth().padding(end = 48.dp),
                        maxLines = 1,
                    )
                }
                Row {
                    HandleIconButton(v.mangaReaderDownload, width = 48.dp, tint = null, buttonBackground = true)
                    HandleIconButton(v.mangaReaderMusic, iconSize = 24.dp, buttonBackground = true)
                    HandleIconButton(v.mangaReaderTranslate, iconSize = 24.dp, buttonBackground = true)
                    HandleIconButton(v.mangaReaderSettings, iconSize = 24.dp, buttonBackground = true)
                }
            }
            HandleText(
                v.mangaReaderSource,
                TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color.White, textAlign = TextAlign.End),
                Modifier.fillMaxWidth().margins(top = (-8).dp).padding(end = 16.dp),
            )
        }
    }
}

/** The page slider on `rounded_top_nav`: across the bottom, or turned upright down the side. */
@Composable
private fun BoxScope.MangaSliderPanel(v: MangaReaderViews) {
    val panel = v.mangaReaderSliderContainer
    if (!panel.shown) return
    val size = if (panel.vertical) Modifier.fillMaxHeight().width(48.dp) else Modifier.fillMaxWidth()
    Box(
        Modifier
            .align(Alignment.BottomEnd)
            .padding(16.dp)
            .then(size)
            .handleLayer(panel),
    ) {
        Box(Modifier.matchParentSize().background(Color(0xA8000000), RoundedCornerShape(16.dp)))
        val direction = if (v.mangaReaderSlider.layoutDirection == View.LAYOUT_DIRECTION_RTL) LayoutDirection.Rtl else LayoutDirection.Ltr
        CompositionLocalProvider(LocalLayoutDirection provides direction) {
            if (panel.vertical) {
                // the slider is as long as the bar less 16dp, turned a quarter
                HandleSlider(v.mangaReaderSlider, Modifier.align(Alignment.Center).upright(16.dp))
            } else {
                HandleSlider(v.mangaReaderSlider, Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = 8.dp))
            }
        }
    }
}

/** Lays a horizontal control out along the height of its parent less [inset], turned 90°. */
private fun Modifier.upright(inset: androidx.compose.ui.unit.Dp): Modifier = this
    .layout { measurable, constraints ->
        val length = (constraints.maxHeight - inset.roundToPx()).coerceAtLeast(0)
        val placeable = measurable.measure(Constraints.fixedWidth(length))
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        layout(w, h) { placeable.place((w - placeable.width) / 2, (h - placeable.height) / 2) }
    }
    .graphicsLayer { rotationZ = 90f }

@Composable
private fun MangaBottomBar(v: MangaReaderViews) {
    // The XML bar had marginBottom -48dp, but LinearLayout leaves negative margins out of its
    // total, so that -48dp only cancelled the middle panel's -24dp/-24dp and the bar sat on the
    // screen's bottom edge. Compose's Column counts it, which pushed the bar 48dp off screen.
    Box(Modifier.fillMaxWidth()) {
        ReaderGradient(top = false, modifier = Modifier.matchParentSize())
        ReaderGradient(top = false, modifier = Modifier.matchParentSize())
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 24.dp, bottom = 8.dp)
                .handleLayer(v.mangaReaderBottomLayout)
                .padding(8.dp)
                .height(IntrinsicSize.Min),
        ) {
            ReaderChapterButton(v.mangaReaderPreviousChapter)
            ReaderChapterLabel(v.mangaReaderPrevChap, end = false, modifier = Modifier.weight(1f))
            ReaderChapterLabel(v.mangaReaderNextChap, end = true, modifier = Modifier.weight(1f))
            ReaderChapterButton(v.mangaReaderNextChapter)
        }
    }
}

/** `OutlineTextView`: white `poppins_bold` page text with a 1dp #A9000000 outline drawn over it. */
@Composable
private fun OutlinedPageNumber(h: TextHandle, modifier: Modifier) {
    if (!h.shown) return
    val text = h.text.toString()
    val base = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, textAlign = TextAlign.Center)
    val stroke = with(LocalDensity.current) { 1.dp.toPx() }
    Box(modifier.fillMaxWidth().handleLayer(h).padding(4.dp)) {
        Text(text, style = base.copy(color = Color.White), modifier = Modifier.fillMaxWidth())
        Text(text, style = base.copy(color = Color(0xA9000000), drawStyle = Stroke(stroke)), modifier = Modifier.fillMaxWidth())
    }
}
