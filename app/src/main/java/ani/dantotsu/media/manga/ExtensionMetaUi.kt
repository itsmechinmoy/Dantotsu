package ani.dantotsu.media.manga

import android.content.Context
import android.text.format.DateUtils
import ani.dantotsu.R
import ani.dantotsu.settings.CurrentReaderSettings
import eu.kanade.tachiyomi.animesource.model.AnimeRelation
import eu.kanade.tachiyomi.animesource.model.FetchType
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** Snapshot of tachiyomix 1.7 manga metadata & related titles returned by a source. */
data class MangaMetaSnapshot(
    val sourceKey: String,
    val sourceId: Long,
    val sourceName: String,
    val mangaUrl: String,
    val sManga: SManga,
    val related: List<SManga> = emptyList(),
)

/** Snapshot of extensions-lib 17 anime metadata, seasons, and related groups returned by a source. */
data class AnimeMetaSnapshot(
    val sourceKey: String,
    val sourceId: Long,
    val sourceName: String,
    val animeUrl: String,
    val sAnime: SAnime,
    val relatedGroups: List<AnimeRelation> = emptyList(),
    val seasons: List<SAnime> = emptyList(),
)

/** In-memory lookup for the latest [SManga] & [SAnime] metadata & related titles per source/media. */
object ExtensionMetaCache {
    private val bySourceUrl = ConcurrentHashMap<String, MangaMetaSnapshot>()
    private val byMediaId = ConcurrentHashMap<Int, String>()
    private val animeBySourceUrl = ConcurrentHashMap<String, AnimeMetaSnapshot>()
    private val animeByMediaId = ConcurrentHashMap<Int, String>()

    private fun key(sourceKey: String, url: String) = "$sourceKey::$url"

    fun put(
        sourceKey: String,
        url: String,
        sManga: SManga,
        related: List<SManga> = emptyList(),
        sourceId: Long = 0L,
        sourceName: String = sourceKey,
    ) {
        if (url.isBlank()) return
        val k = key(sourceKey, url)
        val existing = bySourceUrl[k]
        val snapshot = MangaMetaSnapshot(
            sourceKey = sourceKey,
            sourceId = sourceId.takeIf { it != 0L } ?: existing?.sourceId ?: 0L,
            sourceName = sourceName.ifBlank { existing?.sourceName ?: sourceKey },
            mangaUrl = url,
            sManga = sManga,
            related = related.ifEmpty { existing?.related.orEmpty() },
        )
        bySourceUrl[k] = snapshot
    }

    fun putAnime(
        sourceKey: String,
        url: String,
        sAnime: SAnime,
        relatedGroups: List<AnimeRelation> = emptyList(),
        seasons: List<SAnime> = emptyList(),
        sourceId: Long = 0L,
        sourceName: String = sourceKey,
    ) {
        if (url.isBlank()) return
        val k = key(sourceKey, url)
        val existing = animeBySourceUrl[k]
        animeBySourceUrl[k] = AnimeMetaSnapshot(
            sourceKey = sourceKey,
            sourceId = sourceId.takeIf { it != 0L } ?: existing?.sourceId ?: 0L,
            sourceName = sourceName.ifBlank { existing?.sourceName ?: sourceKey },
            animeUrl = url,
            sAnime = sAnime,
            relatedGroups = relatedGroups.ifEmpty { existing?.relatedGroups.orEmpty() },
            seasons = seasons.ifEmpty { existing?.seasons.orEmpty() },
        )
    }

    fun bindMedia(mediaId: Int, sourceKey: String, url: String) {
        if (mediaId != 0 && url.isNotBlank()) {
            byMediaId[mediaId] = key(sourceKey, url)
        }
    }

    fun bindAnimeMedia(mediaId: Int, sourceKey: String, url: String) {
        if (mediaId != 0 && url.isNotBlank()) {
            animeByMediaId[mediaId] = key(sourceKey, url)
        }
    }

    fun getForMedia(mediaId: Int): MangaMetaSnapshot? =
        byMediaId[mediaId]?.let { bySourceUrl[it] }

    fun getAnimeForMedia(mediaId: Int): AnimeMetaSnapshot? =
        animeByMediaId[mediaId]?.let { animeBySourceUrl[it] }

    fun get(sourceKey: String, url: String): MangaMetaSnapshot? =
        bySourceUrl[key(sourceKey, url)]
}

data class ChapterBadges(
    val volume: String? = null,
    val language: String? = null,
    val isLocked: Boolean = false,
    val isUnlocked: Boolean = false,
    val scheduledText: String? = null,
    val hasMusic: Boolean = false,
    val viewsText: String? = null,
    val likesText: String? = null,
    val hasNote: Boolean = false,
)

fun SChapter.isLockedAt(nowMillis: Long = System.currentTimeMillis()): Boolean {
    return when (val access = contentAccess) {
        is SChapter.ContentAccess.Locked -> true
        is SChapter.ContentAccess.Scheduled -> access.unlockAt.toEpochMilliseconds() > nowMillis
        is SChapter.ContentAccess.Unlocked -> false
        is SChapter.ContentAccess.Open -> locked
    }
}

fun SChapter.accessSummary(context: Context, nowMillis: Long = System.currentTimeMillis()): String? {
    return when (val access = contentAccess) {
        is SChapter.ContentAccess.Locked -> context.getString(R.string.chapter_access_locked)
        is SChapter.ContentAccess.Scheduled -> {
            val unlockMs = access.unlockAt.toEpochMilliseconds()
            if (unlockMs > nowMillis) {
                val rel = DateUtils.getRelativeTimeSpanString(
                    unlockMs,
                    nowMillis,
                    DateUtils.MINUTE_IN_MILLIS,
                    DateUtils.FORMAT_ABBREV_RELATIVE,
                )
                context.getString(R.string.chapter_access_scheduled, rel)
            } else {
                null
            }
        }
        is SChapter.ContentAccess.Unlocked -> context.getString(R.string.chapter_access_unlocked)
        is SChapter.ContentAccess.Open -> if (locked) context.getString(R.string.chapter_access_locked) else null
    }
}

fun SChapter.chapterBadges(context: Context, nowMillis: Long = System.currentTimeMillis()): ChapterBadges {
    val lockedNow = isLockedAt(nowMillis)
    val access = contentAccess
    val scheduled = (access as? SChapter.ContentAccess.Scheduled)
        ?.takeIf { it.unlockAt.toEpochMilliseconds() > nowMillis }
        ?.let { accessSummary(context, nowMillis) }
    return ChapterBadges(
        volume = volume?.takeIf { it.isNotBlank() }?.let { "Vol. $it" },
        language = language?.takeIf { it.isNotBlank() }?.uppercase(Locale.ROOT),
        isLocked = lockedNow,
        isUnlocked = access is SChapter.ContentAccess.Unlocked,
        scheduledText = scheduled,
        hasMusic = hasMusic,
        viewsText = stats.views?.let(::formatCompactCount),
        likesText = stats.likes?.let(::formatCompactCount),
        hasNote = !note.isNullOrBlank(),
    )
}

fun formatCompactCount(count: Long): String {
    return when {
        count >= 1_000_000_000 -> String.format(Locale.US, "%.1fB", count / 1_000_000_000.0).removeSuffix(".0B").let { if (it.endsWith("B")) it else "${it}B" }
        count >= 1_000_000 -> String.format(Locale.US, "%.1fM", count / 1_000_000.0).replace(".0M", "M")
        count >= 1_000 -> String.format(Locale.US, "%.1fK", count / 1_000.0).replace(".0K", "K")
        else -> count.toString()
    }
}

fun languageDisplayName(code: String): String {
    val cleaned = code.trim()
    if (cleaned.isEmpty()) return code
    val locale = Locale.forLanguageTag(cleaned)
    val display = locale.getDisplayName(Locale.getDefault())
    return display.takeIf { it.isNotBlank() && !it.equals(cleaned, ignoreCase = true) }
        ?.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
        ?: cleaned.uppercase(Locale.ROOT)
}

fun formatMangaStatus(context: Context, status: Int): String = when (status) {
    SManga.ONGOING -> context.getString(R.string.status_ongoing)
    SManga.COMPLETED -> context.getString(R.string.status_completed)
    SManga.LICENSED -> context.getString(R.string.status_licensed)
    SManga.PUBLISHING_FINISHED -> context.getString(R.string.status_publishing_finished)
    SManga.CANCELLED -> context.getString(R.string.status_cancelled)
    SManga.ON_HIATUS -> context.getString(R.string.status_on_hiatus)
    SManga.DROPPED -> context.getString(R.string.status_dropped)
    SManga.UPCOMING -> context.getString(R.string.status_upcoming)
    else -> context.getString(R.string.status_unknown)
}

@Suppress("DEPRECATION")
fun formatContentRating(context: Context, rating: SManga.ContentRating?): String? = when (rating) {
    SManga.ContentRating.Everyone, SManga.ContentRating.SAFE -> context.getString(R.string.content_rating_everyone)
    SManga.ContentRating.Teen, SManga.ContentRating.SUGGESTIVE -> context.getString(R.string.content_rating_teen)
    SManga.ContentRating.Mature -> context.getString(R.string.content_rating_mature)
    SManga.ContentRating.Adults, SManga.ContentRating.ADULT -> context.getString(R.string.content_rating_adults)
    null -> null
}

@Suppress("DEPRECATION")
fun applyReadingMode(settings: CurrentReaderSettings, mode: SManga.ReadingMode?): Boolean {
    when (mode) {
        SManga.ReadingMode.RightToLeft, SManga.ReadingMode.RIGHT_TO_LEFT -> {
            settings.layout = CurrentReaderSettings.Layouts.PAGED
            settings.direction = CurrentReaderSettings.Directions.RIGHT_TO_LEFT
        }
        SManga.ReadingMode.LeftToRight, SManga.ReadingMode.LEFT_TO_RIGHT -> {
            settings.layout = CurrentReaderSettings.Layouts.PAGED
            settings.direction = CurrentReaderSettings.Directions.LEFT_TO_RIGHT
        }
        SManga.ReadingMode.LongStrip, SManga.ReadingMode.LONG_STRIP -> {
            settings.layout = CurrentReaderSettings.Layouts.CONTINUOUS
            settings.direction = CurrentReaderSettings.Directions.TOP_TO_BOTTOM
        }
        null -> return false
    }
    return true
}

fun formatUploadDateTime(timestamp: Long): String {
    if (timestamp <= 0L) return ""
    return DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault()).format(Date(timestamp))
}

@Suppress("DEPRECATION")
fun contentRatingRank(rating: SManga.ContentRating?): Int = when (rating) {
    SManga.ContentRating.Everyone, SManga.ContentRating.SAFE -> 0
    SManga.ContentRating.Teen, SManga.ContentRating.SUGGESTIVE -> 1
    SManga.ContentRating.Mature -> 2
    SManga.ContentRating.Adults, SManga.ContentRating.ADULT -> 3
    null -> 0
}

@Suppress("DEPRECATION")
fun contentRatingShortBadge(rating: SManga.ContentRating?): String? = when (rating) {
    SManga.ContentRating.Everyone, SManga.ContentRating.SAFE -> "E"
    SManga.ContentRating.Teen, SManga.ContentRating.SUGGESTIVE -> "13+"
    SManga.ContentRating.Mature -> "16+"
    SManga.ContentRating.Adults, SManga.ContentRating.ADULT -> "18+"
    null -> null
}

fun trackerExternalUrl(trackerName: String, remoteId: String): String? {
    val cleanId = remoteId.trim()
    if (cleanId.isEmpty()) return null
    return when (trackerName) {
        SManga.Tracker.AniList.name -> "https://anilist.co/manga/$cleanId"
        SManga.Tracker.MyAnimeList.name -> "https://myanimelist.net/manga/$cleanId"
        SManga.Tracker.Kitsu.name -> "https://kitsu.app/manga/$cleanId"
        SManga.Tracker.MangaBaka.name -> "https://mangabaka.dev/$cleanId"
        SManga.Tracker.Comick.name -> "https://comick.io/comic/$cleanId"
        SManga.Tracker.MangaUpdates.name -> "https://www.mangaupdates.com/series/$cleanId"
        SManga.Tracker.Bangumi.name -> "https://bgm.tv/subject/$cleanId"
        SManga.Tracker.Shikimori.name -> "https://shikimori.one/mangas/$cleanId"
        SManga.Tracker.AnimePlanet.name -> "https://www.anime-planet.com/manga/$cleanId"
        SManga.Tracker.NovelUpdates.name -> "https://www.novelupdates.com/?p=$cleanId"
        else -> null
    }
}

fun formatAnimeStatus(context: Context, status: Int): String = when (status) {
    SAnime.ONGOING -> context.getString(R.string.status_ongoing)
    SAnime.COMPLETED -> context.getString(R.string.status_completed)
    SAnime.LICENSED -> context.getString(R.string.status_licensed)
    SAnime.PUBLISHING_FINISHED -> context.getString(R.string.status_publishing_finished)
    SAnime.CANCELLED -> context.getString(R.string.status_cancelled)
    SAnime.ON_HIATUS -> context.getString(R.string.status_on_hiatus)
    SAnime.UPCOMING -> context.getString(R.string.status_upcoming)
    else -> context.getString(R.string.status_unknown)
}

fun formatFetchType(context: Context, fetchType: FetchType): String = when (fetchType) {
    FetchType.Seasons -> context.getString(R.string.ext_fetch_type_seasons)
    FetchType.Episodes -> context.getString(R.string.ext_fetch_type_episodes)
}
