package ani.dantotsu.media.anime.mpv

import androidx.compose.runtime.getValue
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.border
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import ani.dantotsu.ui.components.ProgressSpinner
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.R
import ani.dantotsu.media.anime.CustomCastButton
import ani.dantotsu.ui.components.HandleIcon
import ani.dantotsu.ui.components.ViewHighlightRipple
import ani.dantotsu.ui.components.rippleOf
import ani.dantotsu.ui.components.HandleIconButton
import ani.dantotsu.ui.components.HandleSlider
import ani.dantotsu.ui.components.HandleSpinner
import ani.dantotsu.ui.components.HandleText
import ani.dantotsu.ui.components.IconHandle
import ani.dantotsu.ui.components.SliderHandle
import ani.dantotsu.ui.components.TextHandle
import ani.dantotsu.ui.components.ViewHandle
import ani.dantotsu.ui.components.handleLayer
import ani.dantotsu.ui.components.shown
import ani.dantotsu.ui.reader.ReaderGradient
import ani.dantotsu.ui.reader.margins
import ani.dantotsu.ui.theme.PoppinsFamily

private fun poppins(size: Int, color: Color, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = PoppinsFamily, fontWeight = weight, fontSize = size.sp, color = color)

/**
 * Everything the player draws over the video, in the order the old view tree stacked it: the
 * double tap feedback, the controller, then the speed label, skip button, brightness and volume
 * cards, the buffering spinner and the seek preview.
 */
@Composable
fun PlayerControlsOverlay(c: PlayerControls, castButton: CustomCastButton) = ViewHighlightRipple {
    Box(Modifier.fillMaxSize()) {
        DoubleTapFeedback(c)
        if (c.controller.shown) PlayerController(c, castButton)
        FastForwardSpeed(c.fastForwardText, Modifier.align(Alignment.TopCenter))
        SkipTimestampCard(c, Modifier.align(Alignment.BottomEnd))
        VerticalSliderCard(c.brightnessCont, c.brightness, R.drawable.ic_round_brightness_medium_24, end = true)
        VerticalSliderCard(c.volumeCont, c.volume, R.drawable.ic_round_volume_up_24, end = false)
        Buffering(c.buffering, Modifier.align(Alignment.Center))
        SeekFrame(c.seekFrame)
    }
}

// ---------------------------------------------------------------- double tap feedback

private val revealEasing = Easing { AccelerateDecelerateInterpolator().getInterpolation(it) }

/** The two 1000dp circles either side of a 128dp middle strip, and the "-10" / "10+" labels. */
@Composable
private fun DoubleTapFeedback(c: PlayerControls) {
    RevealCircle(c.fastRewind, rewind = true)
    RevealCircle(c.fastForward, rewind = false)
    Row(Modifier.fillMaxSize()) {
        SeekLabel(c.fastRewindAnim)
        Spacer(Modifier.width(128.dp))
        SeekLabel(c.fastForwardAnim)
    }
}

@Composable
private fun RevealCircle(h: RevealHandle, rewind: Boolean) {
    val radius = remember { Animatable(Float.MAX_VALUE) }
    LaunchedEffect(h.revealRun) {
        if (h.revealRun == 0) return@LaunchedEffect
        radius.snapTo(0f)
        radius.animateTo(h.width.coerceAtLeast(h.height).toFloat(), tween(h.revealDuration.toInt(), easing = revealEasing))
    }
    Canvas(
        Modifier
            .fillMaxSize()
            .layout { measurable, constraints ->
                val side = 1000.dp.roundToPx()
                val middle = 64.dp.roundToPx()
                val placeable = measurable.measure(Constraints.fixed(side, side))
                val x = if (rewind) constraints.maxWidth / 2 - middle - side else constraints.maxWidth / 2 + middle
                val y = (constraints.maxHeight - side) / 2
                h.x = x.toFloat()
                h.y = y.toFloat()
                layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(x, y) }
            }
            .handleLayer(h),
    ) {
        val reveal = Path().apply {
            addOval(androidx.compose.ui.geometry.Rect(h.revealCenter, radius.value.coerceAtMost(size.maxDimension * 4)))
        }
        clipPath(reveal) { drawCircle(Color(0x80000000)) }
    }
}

/** A `TextView` with its animated drawable on top, centred in half the player and 16dp low. */
@Composable
private fun RowScope.SeekLabel(h: IconTextHandle) {
    Column(
        Modifier
            .weight(1f)
            .align(Alignment.CenterVertically)
            .offset(y = 16.dp)
            .handleLayer(h),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HandleIcon(h.icon, tint = null)
        Text(
            h.label.text.toString(),
            style = poppins(16, Color.White, FontWeight.Bold).copy(textAlign = TextAlign.Center),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

// ---------------------------------------------------------------- controller

@Composable
private fun PlayerController(c: PlayerControls, castButton: CustomCastButton) {
    val density = LocalDensity.current
    Box(Modifier.fillMaxSize().handleLayer(c.controller)) {
        if (c.blackScreen.shown) {
            Box(Modifier.fillMaxSize().handleLayer(c.blackScreen).background(Color(0xA8000000)))
        }
        ReaderGradient(top = false, modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(64.dp))
        val margin = c.controllerMargin
        Box(
            Modifier
                .fillMaxSize()
                .padding(
                    start = with(density) { margin.marginStart.toDp() },
                    end = with(density) { margin.marginEnd.toDp() },
                    top = with(density) { margin.topMargin.toDp() },
                ),
        ) {
            if (c.controllerCont.shown) {
                Box(Modifier.fillMaxSize().handleLayer(c.controllerCont)) {
                    BottomBar(c, castButton, Modifier.align(Alignment.BottomCenter))
                    CenterTransport(c, Modifier.align(Alignment.Center))
                    TopBar(c, Modifier.align(Alignment.TopCenter))
                }
            }
            Timeline(c, Modifier.align(Alignment.BottomCenter))
            UnlockCard(c.unlock, Modifier.align(Alignment.TopEnd))
        }
    }
}

/** Back, the episode drop-down over the show's name, and together / speed / lock over the video info. */
@Composable
private fun TopBar(c: PlayerControls, modifier: Modifier) {
    if (!c.topCont.shown) return
    val bgWhite = colorResource(R.color.bg_white)
    Row(modifier.fillMaxWidth().handleLayer(c.topCont).padding(8.dp)) {
        HandleIconButton(c.back, buttonBackground = true)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            HandleSpinner(c.episodeSelect, Modifier.margins(bottom = (-10).dp), icon = R.drawable.ic_round_video_library_24)
            HandleText(c.animeTitle, poppins(12, bgWhite), Modifier.fillMaxWidth().padding(end = 48.dp))
        }
        Column(verticalArrangement = Arrangement.Center) {
            Row(Modifier.margins(bottom = (-6).dp), verticalAlignment = Alignment.CenterVertically) {
                HandleIconButton(c.together, buttonBackground = true)
                HandleIconButton(c.playbackSpeed, buttonBackground = true)
                HandleIconButton(c.lock, tint = bgWhite, buttonBackground = true)
            }
            HandleText(
                c.videoInfo,
                poppins(12, bgWhite).copy(textAlign = TextAlign.End),
                Modifier.align(Alignment.End).padding(end = 16.dp),
            )
        }
    }
}

/** Previous, rewind, play/pause, forward and next, each on a clear 16dp card. */
@Composable
private fun CenterTransport(c: PlayerControls, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        MediaButton(c.prevEp)
        if (c.fastRewindButtonCont.shown) {
            MediaButton(c.fastRewindButton, Modifier.margins(end = (-32).dp).handleLayer(c.fastRewindButtonCont))
        }
        if (c.play.shown) {
            if (ani.dantotsu.ui.theme.LocalExpressive.current) ExpressivePlayButton(c.play)
            else HandleIconButton(c.play, Modifier.padding(32.dp).clip(RoundedCornerShape(16.dp)), size = 72.dp, iconSize = 48.dp)
        }
        if (c.fastForwardButtonCont.shown) {
            MediaButton(c.fastForwardButton, Modifier.margins(start = (-32).dp).handleLayer(c.fastForwardButtonCont))
        }
        MediaButton(c.nextEp)
    }
}

/**
 * M3 Expressive play/pause: a filled tonal button that is round while paused and a rounded square
 * while playing, morphing between them on the spring, and squeezing tighter while pressed.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
@Composable
private fun ExpressivePlayButton(h: ani.dantotsu.ui.components.IconHandle) {
    val playing = h.icon == ani.dantotsu.R.drawable.anim_play_to_pause
    val interaction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner by androidx.compose.animation.core.animateFloatAsState(
        when {
            pressed -> 22f
            playing -> 30f
            else -> 50f
        },
        MaterialTheme.motionScheme.fastSpatialSpec(), label = "play",
    )
    val shape = RoundedCornerShape(percent = corner.toInt())
    Box(
        Modifier.padding(32.dp).size(80.dp)
            .handleLayer(h)
            .clip(shape)
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .combinedClickable(
                interactionSource = interaction, indication = androidx.compose.material3.ripple(),
                enabled = h.isEnabled && h.isClickable,
                onLongClick = h.onLongClick?.let { longClick -> { longClick().let { } } },
                onClick = { h.onClick?.invoke() },
            ),
        contentAlignment = Alignment.Center,
    ) {
        ani.dantotsu.ui.components.HandleIcon(h, Modifier.size(44.dp), MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

/**
 * An `ExoMediaButton`: 72dp, its icon at its own size, all drawn at 1.5x, inside a clear 16dp card
 * that clips its press highlight to a rounded square.
 */
@Composable
private fun MediaButton(h: IconHandle, modifier: Modifier = Modifier) {
    HandleIconButton(h, modifier.clip(RoundedCornerShape(16.dp)).graphicsLayer { scaleX = 1.5f; scaleY = 1.5f }, size = 72.dp)
}

/** The "+85" skip card above the tool row, then the tool row. */
@Composable
private fun BottomBar(c: PlayerControls, castButton: CustomCastButton, modifier: Modifier) {
    if (!c.bottomCont.shown) return
    Column(modifier.fillMaxWidth().handleLayer(c.bottomCont)) {
        // the card's 16dp margins hold their space even while it is hidden
        Box(Modifier.align(Alignment.End).padding(16.dp)) { SkipCard(c, Modifier) }
        ToolRow(c, castButton)
    }
}

@Composable
private fun SkipCard(c: PlayerControls, modifier: Modifier) {
    if (!c.skip.shown) return
    val secondary = MaterialTheme.colorScheme.secondary
    val style = poppins(14, secondary, FontWeight.Bold)
    CardButton(c.skip, colorResource(R.color.nav_bg_inv), RoundedCornerShape(16.dp), Color(0x54FFFFFF), modifier.height(48.dp), outlined = true) {
        Text("+", style = style, modifier = Modifier.padding(top = 1.dp).margins(end = (-2).dp))
        HandleText(c.skipTime, style, Modifier.padding(top = 1.dp).margins(end = (-6).dp).padding(4.dp))
        Icon(painterResource(R.drawable.ic_round_fast_forward_24), null, Modifier.padding(4.dp).size(24.dp), tint = secondary)
    }
}

@Composable
private fun ToolRow(c: PlayerControls, castButton: CustomCastButton) {
    val toolbar = ani.dantotsu.ui.theme.LocalExpressive.current
    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = if (toolbar) 8.dp else 0.dp), verticalAlignment = Alignment.Bottom) {
        FloatingToolbarGroup(toolbar) {
            HandleIconButton(c.settings, buttonBackground = true)
            HandleIconButton(c.source, buttonBackground = true)
            HandleIconButton(c.sub, buttonBackground = true)
            HandleIconButton(c.audio, buttonBackground = true)
        }
        ChapterPill(c, Modifier.padding(start = 4.dp, bottom = 7.dp))
        Spacer(Modifier.weight(1f))
        FloatingToolbarGroup(toolbar) {
            HandleIconButton(c.rotate, buttonBackground = true)
            CastButtonSlot(c.cast, castButton)
            HandleIconButton(c.screenshot, buttonBackground = true)
            HandleIconButton(c.pip, buttonBackground = true)
            HandleIconButton(c.skipOpEd, buttonBackground = true)
            HandleIconButton(c.screen, buttonBackground = true)
        }
    }
}

/**
 * With M3 Expressive on, a group of player tools sits on a floating toolbar: a solid pill in the
 * surface container colour. Off, the buttons sit on the video as before.
 */
@Composable
private fun FloatingToolbarGroup(enabled: Boolean, content: @Composable () -> Unit) {
    if (!enabled) {
        content()
        return
    }
    Row(
        Modifier.padding(bottom = 4.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

/** The current chapter: a bookmark, its start time and, when it has one, its name. */
@Composable
private fun ChapterPill(c: PlayerControls, modifier: Modifier) {
    if (!c.chapters.shown) return
    CardButton(c.chapters, Color(0x8C000000), RoundedCornerShape(10.dp), Color(0x33FFFFFF), modifier.height(34.dp), padding = 0.dp) {
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painterResource(R.drawable.ic_chapters_bookmarks_24), null,
                Modifier.padding(end = 5.dp).size(15.dp), tint = Color.White,
            )
            HandleText(c.chapterTime, poppins(12, Color(0xFFD8BBDF), FontWeight.Bold), maxLines = 1)
            HandleText(c.chapterBullet, poppins(12, Color(0xCCFFFFFF), FontWeight.Bold), maxLines = 1)
            HandleText(
                c.chapterName, poppins(12, Color.White, FontWeight.SemiBold),
                Modifier.widthIn(max = 95.dp), maxLines = 1,
            )
        }
    }
}

/** The Cast `MediaRouteButton`, which has to stay an Android view. */
@Composable
private fun CastButtonSlot(slot: CastSlot, castButton: CustomCastButton) {
    if (slot.visibility != View.VISIBLE) return
    AndroidView(
        factory = {
            (castButton.parent as? ViewGroup)?.removeView(castButton)
            castButton
        },
        modifier = Modifier.height(48.dp),
    )
}

/** Position / duration • chapter over the seek bar. */
@Composable
private fun Timeline(c: PlayerControls, modifier: Modifier) {
    if (!c.timelineCont.shown) return
    val bright = Color(0xFFF1F1F1)
    val dim = Color(0x80FFFFFF)
    Column(
        modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 8.dp, bottom = if (c.isCompact) 42.dp else 36.dp)
            .handleLayer(c.timelineCont),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp).margins(bottom = (-8).dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HandleText(c.position, poppins(14, bright))
            Text(" / ", style = poppins(14, dim))
            HandleText(c.duration, poppins(14, dim).copy(textAlign = TextAlign.End))
            Text(" • ", style = poppins(14, dim))
            HandleText(c.timeStampText, poppins(14, bright))
        }
        PlayerTimeBar(c.progress)
    }
}

/** While locked: the one button left, on a dark 16dp card at the top end. */
@Composable
private fun UnlockCard(unlock: IconHandle, modifier: Modifier) {
    if (!unlock.shown) return
    Box(
        modifier
            .padding(top = 8.dp, end = 8.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xA8000000)),
    ) {
        HandleIconButton(unlock, tint = null, buttonBackground = true)
    }
}

// ---------------------------------------------------------------- over the controller

/** The long press speed, "2.00x" with a fast forward icon, at the top. */
@Composable
private fun FastForwardSpeed(h: TextHandle, modifier: Modifier) {
    if (!h.shown) return
    val bgWhite = colorResource(R.color.bg_white)
    Row(
        modifier
            .padding(top = 15.dp)
            .handleLayer(h)
            .background(Color(0xA8000000), RoundedCornerShape(16.dp))
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(h.text.toString(), style = poppins(18, bgWhite, FontWeight.SemiBold))
        Icon(painterResource(R.drawable.ic_round_fast_forward_24), null, tint = bgWhite)
    }
}

/** "Skip Opening" and the like, at the bottom end while a timestamp is on screen. */
@Composable
private fun SkipTimestampCard(c: PlayerControls, modifier: Modifier) {
    if (!c.skipTimestamp.shown) return
    val secondary = MaterialTheme.colorScheme.secondary
    val style = poppins(14, secondary, FontWeight.Bold)
    CardButton(
        c.skipTimestamp, Color(0x54000000), RoundedCornerShape(16.dp), Color(0x54FFFFFF),
        modifier.padding(end = 16.dp, bottom = 64.dp).height(48.dp),
        outlined = true,
    ) {
        Text(stringResource(R.string.skip), style = style, modifier = Modifier.padding(start = 4.dp, top = 1.dp, end = 4.dp))
        HandleText(c.skipTimestampText, style, Modifier.padding(top = 1.dp), maxLines = 1)
        Icon(painterResource(R.drawable.ic_round_fast_forward_24), null, Modifier.padding(4.dp).size(24.dp), tint = secondary)
    }
}

/**
 * A clickable card: [color] in [shape], a ripple of [rippleColor], its content in a centred row.
 * [outlined] draws the Material 3 card's default 1dp border, which a `MaterialCardView` without its
 * own stroke has: `colorOutlineVariant`, `colorOnSurface` while focused.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun CardButton(
    h: ViewHandle,
    color: Color,
    shape: Shape,
    rippleColor: Color,
    modifier: Modifier,
    padding: Dp = 8.dp,
    outlined: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val outline = if (h.hasFocusState) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant
    CompositionLocalProvider(LocalRippleConfiguration provides rippleOf(rippleColor)) {
    Row(
        modifier
            .handleLayer(h)
            .clip(shape)
            .background(color)
            .then(if (outlined) Modifier.border(1.dp, outline, shape) else Modifier)
            .combinedClickable(
                interactionSource = null,
                indication = ripple(),
                enabled = h.isEnabled,
                // only with a listener, like a view that is not long-clickable: no haptic otherwise
                onLongClick = h.onLongClick?.let { { h.performLongClick() } },
                onClick = { h.performClick() },
            )
            .padding(padding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        content = content,
    )
    }
}

/**
 * The brightness or volume card: a slider turned upright in a 32x236dp column with its icon below,
 * on a dark 24dp card at the [end] or the start, 16dp in.
 */
@Composable
private fun BoxScope.VerticalSliderCard(card: MarginsHandle, slider: SliderHandle, icon: Int, end: Boolean) {
    if (!card.shown) return
    val density = LocalDensity.current
    val side = with(density) { (if (end) card.marginEnd else card.marginStart).toDp() }
    Box(
        Modifier
            .align(if (end) Alignment.CenterEnd else Alignment.CenterStart)
            .padding(start = if (end) 0.dp else side, end = if (end) side else 0.dp)
            .padding(16.dp)
            .handleLayer(card)
            // a CardView's default 2dp elevation
            .shadow(2.dp, RoundedCornerShape(24.dp))
            .clip(RoundedCornerShape(24.dp))
            .background(Color(0xA9000000))
            .padding(4.dp)
            .size(32.dp, 236.dp)
            .clipToBounds(),
    ) {
        HandleSlider(
            slider,
            Modifier.layout { measurable, _ ->
                val placeable = measurable.measure(Constraints.fixed(200.dp.roundToPx(), 48.dp.roundToPx()))
                layout(32.dp.roundToPx(), 236.dp.roundToPx()) {
                    placeable.placeWithLayer(16.dp.roundToPx() - placeable.width / 2, 76.dp.roundToPx()) {
                        rotationZ = 270f
                    }
                }
            },
            activeColor = MaterialTheme.colorScheme.primary,
            inactiveColor = MaterialTheme.colorScheme.onPrimary,
            trackHeight = 24.dp,
            thumbRadius = 12.dp,
            showLabel = false,
        )
        Icon(
            painterResource(icon), null,
            Modifier.align(Alignment.TopCenter).padding(top = 204.dp).size(24.dp),
            tint = Color.White,
        )
    }
}

@Composable
private fun Buffering(h: ViewHandle, modifier: Modifier) {
    if (!h.shown) return
    Box(modifier.size(72.dp).handleLayer(h), contentAlignment = Alignment.Center) {
        ProgressSpinner(
            modifier = Modifier.size(56.dp),
            color = MaterialTheme.colorScheme.secondary,
            strokeWidth = 4.dp,
            strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
    }
}

/** The seek thumbnail, placed by the player above the bar's thumb with 8dp corners. */
@Composable
private fun SeekFrame(h: SeekFrameHandle) {
    val bitmap = h.bitmap
    if (!h.shown || bitmap == null) return
    val density = LocalDensity.current
    Image(
        bitmap.asImageBitmap(), null,
        contentScale = ContentScale.FillBounds,
        modifier = Modifier
            .offset { IntOffset(h.translationX.toInt(), h.translationY.toInt()) }
            .size(with(density) { h.frameWidth.toDp() }, with(density) { h.frameHeight.toDp() })
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black),
    )
}
