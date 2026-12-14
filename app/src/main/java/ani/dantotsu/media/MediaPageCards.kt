package ani.dantotsu.media

import ani.dantotsu.loadImage
import ani.dantotsu.FileUrl
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.layout.layout
import ani.dantotsu.ui.theme.padding
import android.widget.ImageView
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.blurImage
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.ui.theme.PoppinsFamily
import com.flaviofaria.kenburnsview.KenBurnsView
import com.flaviofaria.kenburnsview.RandomTransitionGenerator
import android.view.animation.AccelerateDecelerateInterpolator

/** The blurred banner behind a carousel page, with the optional Ken Burns pan. */
@Composable
private fun PageBanner(media: Media) {
    val animated = remember { PrefManager.getVal<Boolean>(PrefName.BannerAnimations) }
    AndroidView<ImageView>(
        factory = { ctx ->
            (if (animated) KenBurnsView(ctx).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                val speed = PrefManager.getVal<Float>(PrefName.AnimationSpeed)
                setTransitionGenerator(RandomTransitionGenerator((10000 + 15000 * speed).toLong(), AccelerateDecelerateInterpolator()))
            } else ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }).also { it.id = ani.dantotsu.R.id.itemCompactBanner }
        },
        update = { blurImage(it, media.banner ?: media.cover) },
        modifier = Modifier.fillMaxSize().clipToBounds(),
    )
}

/** The clear logo for a carousel entry, resolved lazily; null while the plain title should show. */
@Composable
private fun rememberLogo(media: Media): String? {
    if (!PrefManager.getVal<Boolean>(PrefName.CarouselClearLogo)) return null
    // Keyed on the media: a carousel page is reused for other entries, and produceState kept the
    // previous entry's logo (so logos ended up under the wrong titles).
    var logo by remember(media.id) { mutableStateOf(media.clearLogo?.takeIf { it.isNotBlank() }) }
    LaunchedEffect(media.id) {
        if (logo == null) {
            val resolved = CarouselLogoResolver.resolve(media)
            if (!resolved.isNullOrBlank()) {
                media.clearLogo = resolved
                logo = resolved
            }
        }
    }
    return logo
}

private fun sanitizeSynopsis(desc: String) = desc
    .replace(Regex("<[^>]*>"), " ")
    .replace("&amp;", "&").replace("&quot;", "\"").replace("&#039;", "'").replace("&apos;", "'")
    .replace("&lt;", "<").replace("&gt;", ">")
    .replace(Regex("\\s+"), " ").trim()

/**
 * The clear logo as the XML ImageView showed it: scaled up to screen size first, so a small file still
 * fills its bounds, then wrapped to its own shape within them so what follows sits right under it.
 */
@Composable
private fun LogoImage(url: String, modifier: Modifier, maxWidth: Int, maxHeight: Int, scaleType: ImageView.ScaleType) {
    AndroidView(
        factory = { context ->
            ImageView(context).apply {
                val density = resources.displayMetrics.density
                adjustViewBounds = true
                if (maxWidth > 0) this.maxWidth = (maxWidth * density).toInt()
                this.maxHeight = (maxHeight * density).toInt()
                this.scaleType = scaleType
            }
        },
        update = { view ->
            if (view.tag != url) {
                view.tag = url
                val metrics = view.resources.displayMetrics
                view.loadImage(FileUrl(url), metrics.widthPixels, metrics.heightPixels)
            }
        },
        modifier = modifier,
    )
}

private val PageTitle = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold)

/** A full-bleed carousel page: big centred cover with the title (or logo) and totals underneath. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaPageCard(
    media: Media,
    totalLabel: String,
    totalCount: String,
    onClick: (ImageView?) -> Unit,
    onLongClick: () -> Unit,
) {
    var cover by remember { mutableStateOf<ImageView?>(null) }
    val logo = rememberLogo(media)
    Box(Modifier.fillMaxSize()) {
        PageBanner(media)
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            Box(Modifier.align(Alignment.CenterHorizontally).padding(20.dp)) {
                Box(
                    Modifier.shadow(8.dp, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp))
                        .combinedClickable(onClick = { onClick(cover) }, onLongClick = onLongClick),
                ) {
                    CoverImage(media, 172, 256) { cover = it }
                    ScoreBadge(media, Modifier.align(Alignment.BottomEnd))
                }
                if (media.status == stringResourceOf(ani.dantotsu.R.string.status_releasing)) {
                    OngoingDot(Modifier.align(Alignment.BottomStart).alpha(0.8f))
                }
            }
            Box(
                // marginTop -48: the title block overlaps the cover and the column is that much shorter
                Modifier.fillMaxWidth().layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    val overlap = 48.dp.roundToPx()
                    layout(placeable.width, placeable.height - overlap) { placeable.place(0, -overlap) }
                }.height(118.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.background))),
            ) {
                Column(Modifier.padding(bottom = 8.dp).fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.height(48.dp))
                    Box(Modifier.padding(horizontal = 24.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        if (logo != null) {
                            LogoImage(logo, Modifier, maxWidth = 320, maxHeight = 68, ImageView.ScaleType.FIT_CENTER)
                        } else {
                            Text(
                                media.userPreferredName, color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center,
                                maxLines = 1, overflow = TextOverflow.Ellipsis, style = PageTitle.copy(fontSize = 18.sp),
                            )
                        }
                    }
                    Row(Modifier.padding(top = 4.dp)) {
                        Text(totalCount, color = MaterialTheme.colorScheme.onBackground, fontSize = 14.sp)
                        Text(totalLabel, color = MaterialTheme.colorScheme.onBackground, fontSize = 14.sp, modifier = Modifier.alpha(0.66f))
                    }
                }
            }
        }
    }
}

@Composable
private fun stringResourceOf(id: Int): String = androidx.compose.ui.res.stringResource(id)

/** The compact carousel page: small cover beside title/synopsis, totals and genres underneath. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaPageSmallCard(
    media: Media,
    totalLabel: String,
    totalCount: String,
    onClick: (ImageView?) -> Unit,
    onLongClick: () -> Unit,
) {
    var cover by remember { mutableStateOf<ImageView?>(null) }
    val logo = rememberLogo(media)
    val synopsis = if (logo != null) media.description?.let(::sanitizeSynopsis)?.takeIf { it.isNotBlank() } else null
    val genres = when {
        media.genres.isNotEmpty() -> media.genres.joinToString(" • ")
        media.tags.isNotEmpty() -> media.tags.take(3).joinToString(" • ")
        else -> ""
    }
    Box(Modifier.fillMaxSize()) {
        PageBanner(media)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.background))))
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 110.dp).padding(MaterialTheme.padding.large)) {
            Row(Modifier.fillMaxWidth()) {
                Box(Modifier.padding(MaterialTheme.padding.small)) {
                    Box(
                        Modifier.clip(RoundedCornerShape(16.dp))
                            .combinedClickable(onClick = { onClick(cover) }, onLongClick = onLongClick),
                    ) {
                        CoverImage(media, 108, 160) { cover = it }
                        ScoreBadge(media, Modifier.align(Alignment.BottomEnd))
                    }
                    if (media.status == stringResourceOf(ani.dantotsu.R.string.status_releasing)) {
                        OngoingDot(Modifier.align(Alignment.BottomStart).alpha(0.8f))
                    }
                }
                Column(
                    Modifier.weight(1f).height(176.dp).padding(start = 8.dp, top = 8.dp)
                        .combinedClickable(onClick = { onClick(cover) }, onLongClick = onLongClick),
                ) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomStart) {
                        if (logo != null) {
                            Column {
                                LogoImage(logo, Modifier.fillMaxWidth(), maxWidth = 0, maxHeight = 105, ImageView.ScaleType.FIT_START)
                                if (synopsis != null) Text(
                                    synopsis, color = MaterialTheme.colorScheme.onBackground, fontSize = 10.5.sp,
                                    maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp).alpha(0.72f),
                                )
                            }
                        } else {
                            Text(
                                media.userPreferredName, color = MaterialTheme.colorScheme.onBackground, maxLines = 3, overflow = TextOverflow.Ellipsis,
                                style = PageTitle.copy(fontSize = 16.sp), modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    Text(
                        media.status ?: "", color = MaterialTheme.colorScheme.primary, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, style = PageTitle.copy(fontSize = 14.sp),
                        modifier = Modifier.padding(top = 2.dp).alpha(0.66f),
                    )
                }
            }
            Row(Modifier.fillMaxWidth().padding(MaterialTheme.padding.small)) {
                Row(Modifier.width(108.dp), horizontalArrangement = Arrangement.Center) {
                    Text(totalCount, color = MaterialTheme.colorScheme.onBackground, fontSize = 14.sp)
                    Text(totalLabel, color = MaterialTheme.colorScheme.onBackground, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.alpha(0.66f))
                }
                Text(
                    genres, color = MaterialTheme.colorScheme.onBackground, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End, modifier = Modifier.weight(1f).padding(start = 16.dp).alpha(0.66f),
                )
            }
        }
    }
}
