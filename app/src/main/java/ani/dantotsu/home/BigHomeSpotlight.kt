package ani.dantotsu.home

import android.content.Context
import android.content.Intent
import android.widget.ImageView
import android.view.View
import android.webkit.WebView
import android.widget.ImageButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.media.TrailerBannerHelper
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import ani.dantotsu.R
import ani.dantotsu.media.CarouselLogoResolver
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.ui.adaptive.LocalScreenLayout
import ani.dantotsu.ui.adaptive.ScreenLayout
import ani.dantotsu.ui.components.NetworkImage
import java.io.Serializable

/** A show picked for the spotlight, and the line above its title saying why. */
class SpotlightPick(val media: Media, val reason: String)

/** Opens a show's page, as tapping its card does. [fromContinue] lets the page pick up where the user left off. */
fun openMedia(context: Context, media: Media, fromContinue: Boolean = false) {
    media.cameFromContinue = fromContinue
    ContextCompat.startActivity(
        context,
        Intent(context, MediaDetailsActivity::class.java).putExtra("media", media as Serializable),
        null,
    )
}

/**
 * The art behind the big-screen Home: the spotlight show's, or the focused card's. It fades into
 * the background on the start side and at the bottom so the text stays readable, and darkens
 * further by [dim] once the user is browsing the rows.
 */
@Composable
fun HomeBackdrop(art: String?, dim: Float, trailer: String? = null) {
    val background = MaterialTheme.colorScheme.background
    val extra by animateFloatAsState(dim, tween(BACKDROP_MILLIS), label = "dim")
    var trailerShowing by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(background)) {
        Crossfade(art, animationSpec = tween(BACKDROP_MILLIS), label = "art") { url ->
            if (url != null && !trailerShowing) NetworkImage(url, Modifier.fillMaxSize(), ImageView.ScaleType.CENTER_CROP)
        }
        SpotlightTrailer(trailer) { trailerShowing = it }
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    0f to background.copy(alpha = 0.88f),
                    0.34f to background.copy(alpha = 0.7f),
                    0.55f to background.copy(alpha = 0.42f),
                    0.8f to background.copy(alpha = 0f),
                ),
            ),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to background.copy(alpha = 0.6f),
                    0.18f to background.copy(alpha = 0f),
                    0.5f to background.copy(alpha = 0f),
                    0.77f to background.copy(alpha = 0.85f),
                    1f to background,
                ),
            ),
        )
        Box(Modifier.fillMaxSize().background(background.copy(alpha = extra * DIM_ALPHA)))
    }
}

/**
 * The spotlight show's trailer behind the art, muted, when the Trailer banner setting is on, as the
 * details page plays it. The art stays until the video is ready and comes back if it fails.
 */
@Composable
private fun SpotlightTrailer(trailer: String?, onShowing: (Boolean) -> Unit) {
    val context = LocalContext.current
    val enabled = remember {
        PrefManager.getVal<Boolean>(PrefName.TrailerBanner) && !PrefManager.getVal<Boolean>(PrefName.OfflineMode)
    }
    if (!enabled || trailer.isNullOrBlank() || !ani.dantotsu.isOnline(context)) {
        LaunchedEffect(Unit) { onShowing(false) }
        return
    }
    val views = remember { TrailerViews(context) }
    val helper = remember {
        TrailerBannerHelper(
            webView = views.web, controlsContainer = views.controls,
            playPauseButton = views.playPause, muteButton = views.mute,
            onFallbackToImageBanner = { onShowing(false) },
            onTrailerReadyUi = { onShowing(true) },
        )
    }
    LaunchedEffect(trailer) { helper.loadTrailer(trailer) }
    DisposableEffect(Unit) {
        onDispose {
            onShowing(false)
            helper.release()
        }
    }
    // the WebView can't take remote focus: the spotlight's buttons keep it
    AndroidView({ views.web }, Modifier.fillMaxSize())
}

/** The views the trailer helper drives; the controls stay hidden, the trailer is muted scenery. */
private class TrailerViews(context: Context) {
    val web = WebView(context).apply {
        isFocusable = false
        isFocusableInTouchMode = false
    }
    val controls = View(context).apply { visibility = View.GONE }
    val playPause = ImageButton(context)
    val mute = ImageButton(context)
}

/**
 * The featured show: why it's here, its logo or title, a line of facts, two lines of story and the
 * buttons. [picks] can hold several shows; the dots under the buttons move between them.
 */
@Composable
fun Spotlight(
    picks: List<SpotlightPick>,
    shown: Int,
    onShow: (Int) -> Unit,
    playFocus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val pick = picks.getOrNull(shown) ?: return
    val context = LocalContext.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom)) {
        Text(
            pick.reason.uppercase(),
            color = MaterialTheme.colorScheme.primary,
            fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp,
        )
        SpotlightTitle(pick.media)
        Text(metaLine(context, pick.media), color = MaterialTheme.colorScheme.onBackground, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        pick.media.description?.takeIf { it.isNotBlank() && it != "null" }?.let { html ->
            Text(
                AnnotatedString.fromHtml(html).text.replace('\n', ' '),
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.78f),
                fontSize = 13.5.sp, lineHeight = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = SynopsisWidth),
            )
        }
        if (pick.media.genres.isNotEmpty()) {
            Text(
                pick.media.genres.take(GENRES_SHOWN).joinToString("  |  "),
                color = MaterialTheme.colorScheme.onBackground, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
            )
        }
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PillButton(
                playLabel(pick.media),
                if (pick.media.anime != null) R.drawable.ic_round_play_arrow_24 else R.drawable.ic_round_import_contacts_24,
                primary = true,
                modifier = Modifier.focusRequester(playFocus)) { openMedia(context, pick.media, fromContinue = true) }
            PillButton(stringResource(R.string.details), R.drawable.ic_round_info_24, primary = false) {
                openMedia(context, pick.media)
            }
        }
        // centred under the spotlight, like a pager's dots
        if (picks.size > 1) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { SpotlightDots(picks.size, shown, onShow) }
        }
    }
}

/** The show's logo when the user wants logos and one is found, else its title in words. */
@Composable
private fun SpotlightTitle(media: Media) {
    var logo by remember(media.id) { mutableStateOf(media.clearLogo) }
    val wantsLogo = remember { PrefManager.getVal<Boolean>(PrefName.CarouselClearLogo) }
    LaunchedEffect(media.id) {
        if (wantsLogo && logo == null) logo = runCatching { CarouselLogoResolver.resolve(media) }.getOrNull()
    }
    val url = logo
    if (wantsLogo && url != null) {
        // a tablet has the room for a bigger logo; a TV's spotlight is shorter in dp
        val tv = LocalScreenLayout.current == ScreenLayout.TV
        NetworkImage(
            url,
            Modifier.height(if (tv) LogoHeight else BigLogoHeight).widthIn(max = if (tv) LogoWidth else BigLogoWidth),
            ImageView.ScaleType.FIT_START,
        )
    } else {
        Text(
            media.userPreferredName,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A rounded button. The primary one is filled, the others tonal; focus adds the app's outline. */
@Composable
fun PillButton(label: String, icon: Int, primary: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(ButtonHeight / 2)
    val container = if (primary) colors.primary else colors.onBackground.copy(alpha = 0.18f)
    val content = if (primary) colors.onPrimary else colors.onBackground
    Row(
        modifier.height(ButtonHeight).clip(shape).background(container, shape).clickable(onClick = onClick)
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(painterResource(icon), null, tint = content, modifier = Modifier.size(18.dp))
        Text(label, color = content, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** One dot per show; the current one is long. Each dot can take focus and shows its show. */
@Composable
private fun SpotlightDots(count: Int, shown: Int, onShow: (Int) -> Unit) {
    Row(
        Modifier.padding(top = 6.dp).heightIn(min = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { index ->
            val current = index == shown
            Box(
                Modifier.clip(CircleShape).background(androidx.compose.ui.graphics.Color.Transparent, CircleShape)
                    .clickable { onShow(index) }.padding(horizontal = 3.dp, vertical = 9.dp),
            ) {
                Box(
                    Modifier.width(if (current) 18.dp else 6.dp).height(6.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onBackground.copy(alpha = if (current) 1f else 0.45f)),
                )
            }
        }
    }
}

@Composable
private fun playLabel(media: Media): String {
    val progress = media.userProgress ?: 0
    // manga and novels are read, so they get chapters and "Read" rather than episodes and "Play"
    val anime = media.anime != null
    return when {
        progress > 0 && anime -> stringResource(R.string.spotlight_resume, progress + 1)
        progress > 0 -> stringResource(R.string.spotlight_resume_chapter, progress + 1)
        anime -> stringResource(R.string.play)
        else -> stringResource(R.string.read)
    }
}

/** "★ 8.0 · TV · 2011 · 25 eps", leaving out whatever isn't known. */
fun metaLine(context: Context, media: Media): String = listOfNotNull(
    media.meanScore?.let { "★ %.1f".format(it / 10f) },
    media.format?.replace('_', ' '),
    media.startDate?.year?.toString(),
    media.anime?.totalEpisodes?.let { context.getString(R.string.meta_episodes, it) },
).joinToString(" · ")

private val SynopsisWidth = 380.dp
private val LogoHeight = 80.dp
private val LogoWidth = 360.dp
private val BigLogoHeight = 96.dp
private val BigLogoWidth = 440.dp
private const val GENRES_SHOWN = 3
private val ButtonHeight = 44.dp
private const val BACKDROP_MILLIS = 400
private const val DIM_ALPHA = 0.55f
