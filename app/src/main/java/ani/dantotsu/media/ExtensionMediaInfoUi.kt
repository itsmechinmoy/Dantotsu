package ani.dantotsu.media

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.connections.extensions.ExtensionLibraryStore
import ani.dantotsu.connections.extensions.LibraryEntry
import ani.dantotsu.copyToClipboard
import ani.dantotsu.extensions.ui.openExtensionMediaDetails
import ani.dantotsu.media.manga.ExtensionMetaCache
import ani.dantotsu.media.manga.formatAnimeStatus
import ani.dantotsu.media.manga.formatCompactCount
import ani.dantotsu.media.manga.formatContentRating
import ani.dantotsu.media.manga.formatFetchType
import ani.dantotsu.media.manga.formatMangaStatus
import ani.dantotsu.media.manga.languageDisplayName
import ani.dantotsu.media.manga.trackerExternalUrl
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.components.uniqueKeys
import ani.dantotsu.ui.theme.PoppinsFamily
import eu.kanade.tachiyomi.animesource.model.FetchType
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.source.model.SManga

/**
 * Full inline info screen section for [ani.dantotsu.connections.MediaServiceType.EXTENSIONS]
 * titles, rendering tachiyomix 1.7 [SManga] and extensions-lib 17 [SAnime] metadata directly
 * in the Info tab instead of AniList score/popularity placeholders.
 */
@Composable
fun ExtensionMainInfo(m: Media) {
    val context = LocalContext.current
    val snap by ExtensionLibraryStore.state.collectAsState()
    val entry = snap.entries.firstOrNull { it.mediaId == m.id }
    val mangaMeta = ExtensionMetaCache.getForMedia(m.id)
    val animeMeta = ExtensionMetaCache.getAnimeForMedia(m.id)

    val bannerUrl = mangaMeta?.sManga?.banner
        ?: animeMeta?.sAnime?.background_url
        ?: entry?.bannerUrl
    val descriptionRaw = mangaMeta?.sManga?.description
        ?: animeMeta?.sAnime?.description
        ?: entry?.description
        ?: m.description

    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!bannerUrl.isNullOrBlank() && bannerUrl != m.cover) {
            NetworkImage(
                url = bannerUrl,
                modifier = Modifier.fillMaxWidth().height(132.dp).clip(RoundedCornerShape(14.dp)),
            )
        }

        ExtensionFactsCard(m, entry, mangaMeta?.sManga, animeMeta?.sAnime, mangaMeta?.sourceName ?: animeMeta?.sourceName ?: entry?.sourceName)
        ExtensionStatsPills(entry, mangaMeta?.sManga)

        val altTitles = mangaMeta?.sManga?.altTitles.orEmpty().ifEmpty { entry?.altTitles.orEmpty() }.ifEmpty { m.synonyms }
        if (altTitles.isNotEmpty()) {
            ExtensionChipsBlock(
                title = stringResource(R.string.alt_titles),
                labels = altTitles,
                onClick = { copyToClipboard(it) },
            )
        }

        val trackers = mangaMeta?.sManga?.trackers?.mapKeys { it.key.name }.orEmpty()
            .ifEmpty { entry?.trackers.orEmpty() }
        if (trackers.isNotEmpty()) {
            ExtensionTrackersRow(trackers)
        }

        val extraInfo = mangaMeta?.sManga?.extraInfo?.map { it.label to it.value }.orEmpty()
            .ifEmpty { entry?.extraInfo?.map { it.label to it.value }.orEmpty() }
        if (extraInfo.isNotEmpty()) {
            ExtensionExtraInfoCard(extraInfo)
        }

        val externalLinks = mangaMeta?.sManga?.externalLinks?.map {
            Triple(it.label, it.url, it.language)
        }.orEmpty().ifEmpty {
            entry?.externalLinks?.map { Triple(it.label, it.url, it.language) }.orEmpty()
        }
        if (externalLinks.isNotEmpty()) {
            ExtensionExternalLinksRow(externalLinks)
        }

        val html = (descriptionRaw ?: "").replace("\\n", "<br>").replace("\\\"", "\"")
        if (html.isNotBlank()) {
            var expanded by remember(m.id) { mutableStateOf(false) }
            Text(
                text = stringResource(R.string.description),
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = AnnotatedString.fromHtml(html),
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 14.sp,
                maxLines = if (expanded) 100 else 6,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.animateContentSize().clickable { expanded = !expanded },
            )
        }
    }

    val relatedManga = mangaMeta?.related.orEmpty()
    if (relatedManga.isNotEmpty() && mangaMeta != null) {
        ExtensionRelatedRow(
            title = stringResource(R.string.related_titles),
            items = relatedManga.map { rel ->
                ExtensionLibraryStore.fromSManga(mangaMeta.sourceId, mangaMeta.sourceName, entry?.sourceLang.orEmpty(), rel)
            },
            onClick = { target -> openExtensionMediaDetails(context, target) },
        )
    }

    if (animeMeta != null && animeMeta.seasons.isNotEmpty()) {
        ExtensionRelatedRow(
            title = stringResource(R.string.ext_seasons),
            items = animeMeta.seasons.map { season ->
                ExtensionLibraryStore.fromSAnime(animeMeta.sourceId, animeMeta.sourceName, entry?.sourceLang.orEmpty(), season)
            },
            onClick = { target -> openExtensionMediaDetails(context, target) },
        )
    }

    animeMeta?.relatedGroups?.forEach { group ->
        if (group.animes.isNotEmpty()) {
            ExtensionRelatedRow(
                title = group.name,
                items = group.animes.map { rel ->
                    ExtensionLibraryStore.fromSAnime(animeMeta.sourceId, animeMeta.sourceName, entry?.sourceLang.orEmpty(), rel)
                },
                onClick = { target -> openExtensionMediaDetails(context, target) },
            )
        }
    }
}

@Composable
private fun ExtensionFactsCard(
    m: Media,
    entry: LibraryEntry?,
    sManga: SManga?,
    sAnime: SAnime?,
    sourceName: String?,
) {
    val context = LocalContext.current
    val isAnime = entry?.isAnime == true || m.anime != null
    val statusText = when {
        sManga != null -> formatMangaStatus(context, sManga.status)
        sAnime != null -> formatAnimeStatus(context, sAnime.status)
        entry != null && !entry.isAnime -> formatMangaStatus(context, entry.status)
        entry != null && entry.isAnime -> formatAnimeStatus(context, entry.status)
        else -> m.status
    }
    val ratingText = sManga?.contentRating?.let { formatContentRating(context, it) }
        ?: entry?.contentRating?.let { name ->
            SManga.ContentRating.entries.firstOrNull { it.name == name }?.let { formatContentRating(context, it) }
        }
    val origLang = (sManga?.originalLanguage ?: entry?.originalLanguage)?.takeIf { it.isNotBlank() }?.let(::languageDisplayName)
    @Suppress("DEPRECATION")
    val readingModeLabel = (sManga?.readingMode?.name ?: entry?.readingMode)?.let { mode ->
        when (mode) {
            SManga.ReadingMode.RightToLeft.name, SManga.ReadingMode.RIGHT_TO_LEFT.name -> stringResource(R.string.right_to_left)
            SManga.ReadingMode.LeftToRight.name, SManga.ReadingMode.LEFT_TO_RIGHT.name -> stringResource(R.string.left_to_right)
            SManga.ReadingMode.LongStrip.name, SManga.ReadingMode.LONG_STRIP.name -> stringResource(R.string.long_strip)
            else -> null
        }
    }
    val fetchTypeText = if (isAnime) {
        val ft = sAnime?.fetch_type
            ?: entry?.fetchType?.let { runCatching { FetchType.valueOf(it) }.getOrNull() }
        ft?.let { formatFetchType(context, it) }
    } else null
    val seasonNum = if (isAnime) (sAnime?.season_number?.takeIf { it > 0.0 } ?: entry?.seasonNumber) else null
    val authorText = listOfNotNull(
        (sManga?.author ?: sAnime?.author ?: entry?.author)?.takeIf { it.isNotBlank() },
        (sManga?.artist ?: sAnime?.artist ?: entry?.artist)?.takeIf { it.isNotBlank() },
    ).distinct().joinToString(" · ").takeIf { it.isNotBlank() }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            sourceName?.takeIf { it.isNotBlank() }?.let { FactLine(stringResource(R.string.source), it) }
            statusText?.takeIf { it.isNotBlank() }?.let { FactLine(stringResource(R.string.status_title), it) }
            authorText?.let { FactLine(stringResource(R.string.author), it) }
            ratingText?.let { FactLine(stringResource(R.string.ext_content_rating), it) }
            origLang?.let { FactLine(stringResource(R.string.ext_original_language), it) }
            readingModeLabel?.let { FactLine(stringResource(R.string.ext_reading_mode), it) }
            fetchTypeText?.let { FactLine(stringResource(R.string.ext_fetch_type), it) }
            seasonNum?.let { num ->
                val clean = if (num % 1.0 == 0.0) num.toInt().toString() else num.toString()
                FactLine(stringResource(R.string.season), clean)
            }
        }
    }
}

@Composable
private fun FactLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExtensionStatsPills(entry: LibraryEntry?, sManga: SManga?) {
    val score = sManga?.rating?.score ?: sManga?.score ?: entry?.ratingScore
    val votes = sManga?.rating?.votes ?: entry?.ratingVotes
    val views = sManga?.stats?.views ?: entry?.statsViews
    val likes = sManga?.stats?.likes ?: entry?.statsLikes
    val followers = sManga?.stats?.followers ?: entry?.statsFollowers
    if (score == null && views == null && likes == null && followers == null) return

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (score != null) {
            val pct = String.format(java.util.Locale.US, "%.1f%%", score / 100.0)
            val txt = if (votes != null) "$pct (${formatCompactCount(votes.toLong())})" else pct
            AssistChip(onClick = {}, label = { Text(txt, fontFamily = PoppinsFamily) })
        }
        if (views != null) {
            AssistChip(
                onClick = {},
                label = { Text("${formatCompactCount(views)} ${stringResource(R.string.meta_views)}", fontFamily = PoppinsFamily) },
            )
        }
        if (likes != null) {
            AssistChip(
                onClick = {},
                label = { Text("${formatCompactCount(likes)} ${stringResource(R.string.meta_likes)}", fontFamily = PoppinsFamily) },
            )
        }
        if (followers != null) {
            AssistChip(
                onClick = {},
                label = { Text("${formatCompactCount(followers)} ${stringResource(R.string.meta_followers)}", fontFamily = PoppinsFamily) },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun ExtensionChipsBlock(title: String, labels: List<String>, onClick: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp),
            color = MaterialTheme.colorScheme.onSurface,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            labels.forEach { text ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.combinedClickable(onClick = { onClick(text) }, onLongClick = { onClick(text) }).focusable(),
                ) {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = PoppinsFamily),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExtensionTrackersRow(trackers: Map<String, String>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.ext_trackers_heading),
            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp),
            color = MaterialTheme.colorScheme.onSurface,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            trackers.entries.forEach { (name, id) ->
                val url = trackerExternalUrl(name, id)
                AssistChip(
                    onClick = { url?.let(::openLinkInBrowser) ?: copyToClipboard("$name: $id") },
                    label = { Text("$name · $id", fontFamily = PoppinsFamily) },
                )
            }
        }
    }
}

@Composable
private fun ExtensionExtraInfoCard(pairs: List<Pair<String, String>>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.extra_info),
            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                pairs.forEach { (k, v) -> FactLine(k, v) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExtensionExternalLinksRow(links: List<Triple<String, String, String?>>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.external_links),
            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp),
            color = MaterialTheme.colorScheme.onSurface,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            links.forEach { (label, url, lang) ->
                val text = if (!lang.isNullOrBlank()) "$label (${lang.uppercase()})" else label
                AssistChip(
                    onClick = { openLinkInBrowser(url) },
                    leadingIcon = {
                        Icon(painterResource(R.drawable.format_link_24), contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text(text, fontFamily = PoppinsFamily) },
                )
            }
        }
    }
}

@Composable
private fun ExtensionRelatedRow(
    title: String,
    items: List<LibraryEntry>,
    onClick: (LibraryEntry) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text(
            text = title,
            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
        )
        val rowKeys = remember(items) { items.uniqueKeys { it.id } }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            itemsIndexed(items, key = { i, _ -> rowKeys[i] }) { _, item ->
                Column(
                    modifier = Modifier
                        .width(108.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onClick(item) }
                        .focusable(),
                ) {
                    NetworkImage(
                        url = item.coverUrl,
                        modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)),
                    )
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}
