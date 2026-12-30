@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package ani.dantotsu.connections.extensions

import android.content.Context
import android.net.Uri
import ani.dantotsu.util.Logger
import eu.kanade.tachiyomi.extension.anime.AnimeExtensionManager
import eu.kanade.tachiyomi.extension.manga.MangaExtensionManager
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.encodeToByteArray
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.math.abs

/**
 * Decoder and encoder for Mihon / Aniyomi / Animiru `.tachibk` (GZIP-compressed Protobuf) backups.
 */
object TachibkBackupManager {

    private val proto = ProtoBuf

    data class BackupProgress(
        val processed: Int = 0,
        val total: Int = 0,
        val stage: String = "",
    )

    data class ImportResult(
        val importedCount: Int,
        val createdCategories: Int,
    )

    suspend fun importFromUri(
        context: Context,
        uri: Uri,
        onProgress: ((BackupProgress) -> Unit)? = null,
    ): ImportResult = withContext(Dispatchers.IO) {
        onProgress?.invoke(BackupProgress(stage = "Reading backup file..."))
        val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Unable to open backup file")
        onProgress?.invoke(BackupProgress(stage = "Decoding backup..."))
        val protoBytes = ungzipIfNeeded(rawBytes)
        val backup = proto.decodeFromByteArray<TachibkBackup>(protoBytes)

        val mangaSourceNames = buildSourceNameMap<MangaExtensionManager>(backup.backupSources) {
            it.installedExtensionsFlow.value.flatMap { ext -> ext.sources }.associate { s -> s.id to s.name }
        }
        val allBackupAnimeSources = backup.backupAnimeSources + backup.legacyBackupAnimeSources
        val animeSourceNames = buildSourceNameMap<AnimeExtensionManager>(allBackupAnimeSources) {
            it.installedExtensionsFlow.value.flatMap { ext -> ext.sources }.associate { s -> s.id to s.name }
        }

        val mangaCats = backup.backupCategories.sortedBy { it.order }
        val animeCats = (backup.backupAnimeCategories + backup.legacyBackupAnimeCategories).sortedBy { it.order }

        onProgress?.invoke(BackupProgress(stage = "Preparing categories..."))
        ExtensionLibraryStore.ensureLoaded(context)
        val (mangaOrderToId, createdMangaCats) = ExtensionLibraryStore.ensureCategoriesByName(mangaCats.map { it.order to it.name })
        val (animeOrderToId, createdAnimeCats) = ExtensionLibraryStore.ensureCategoriesByName(animeCats.map { it.order to it.name })
        val createdCount = createdMangaCats + createdAnimeCats

        val rawManga = backup.backupManga.filter { it.favorite }
        val rawAnime = (backup.backupAnime + backup.legacyBackupAnime)
            .distinctBy { Triple(it.source, it.url, it.title) }
            .filter { it.favorite }
        val total = rawManga.size + rawAnime.size

        val mangaEntries = mapWithProgress(rawManga, 0, total, "Preparing entries...", onProgress) { bm ->
            toLibraryMangaEntry(bm, mangaSourceNames, mangaOrderToId)
        }
        val animeEntries = mapWithProgress(rawAnime, rawManga.size, total, "Preparing entries...", onProgress) { ba ->
            toLibraryAnimeEntry(ba, animeSourceNames, animeOrderToId)
        }
        val allEntries = mangaEntries + animeEntries
        onProgress?.invoke(BackupProgress(0, allEntries.size, "Saving library..."))
        ExtensionLibraryStore.importEntries(allEntries) { done, count ->
            onProgress?.invoke(BackupProgress(done, count, "Saving library..."))
        }
        ImportResult(importedCount = allEntries.size, createdCategories = createdCount)
    }

    private inline fun <reified T : Any> buildSourceNameMap(
        backupSources: List<BackupSourceModel>,
        installedLookup: (T) -> Map<Long, String>,
    ): Map<Long, String> {
        val installed = runCatching { installedLookup(Injekt.get()) }.getOrDefault(emptyMap())
        return installed + backupSources.associate { it.sourceId to it.name }
    }

    private inline fun <T, R> mapWithProgress(
        items: List<T>,
        baseOffset: Int,
        total: Int,
        stage: String,
        noinline onProgress: ((BackupProgress) -> Unit)?,
        transform: (T) -> R,
    ): List<R> = items.mapIndexed { idx, item ->
        val done = baseOffset + idx + 1
        if (onProgress != null && (idx % 10 == 0 || idx == items.lastIndex)) {
            onProgress(BackupProgress(done, total, stage))
        }
        transform(item)
    }

    suspend fun exportToUri(
        context: Context,
        uri: Uri,
        onProgress: ((BackupProgress) -> Unit)? = null,
    ): Int = withContext(Dispatchers.IO) {
        onProgress?.invoke(BackupProgress(stage = "Preparing backup..."))
        ExtensionLibraryStore.ensureLoaded(context)
        val snap = ExtensionLibraryStore.state.value
        val catOrderById = snap.categories.filter { it.id != 0 }.mapIndexed { idx, cat -> cat.id to idx.toLong() }.toMap()
        val backupCats = snap.categories.filter { it.id != 0 }.mapIndexed { idx, cat ->
            BackupCategoryModel(name = cat.name, order = idx.toLong())
        }

        val historyByEntry = snap.history.groupBy { it.entryId }
        val mangaEntries = snap.entries.filter { it.favorite && !it.isAnime }
        val animeEntries = snap.entries.filter { it.favorite && it.isAnime }
        val total = mangaEntries.size + animeEntries.size

        val backupManga = mapWithProgress(mangaEntries, 0, total, "Packing entries...", onProgress) {
            toBackupManga(it, catOrderById, historyByEntry[it.id].orEmpty())
        }
        val backupAnime = mapWithProgress(animeEntries, mangaEntries.size, total, "Packing entries...", onProgress) {
            toBackupAnime(it, catOrderById, historyByEntry[it.id].orEmpty())
        }
        val payload = TachibkBackup(
            backupManga = backupManga,
            backupCategories = backupCats,
            backupAnime = backupAnime,
            backupAnimeCategories = backupCats,
            backupSources = mangaEntries.distinctBy { it.sourceId }.map { BackupSourceModel(it.sourceName, it.sourceId) },
            backupAnimeSources = animeEntries.distinctBy { it.sourceId }.map { BackupSourceModel(it.sourceName, it.sourceId) },
        )
        onProgress?.invoke(BackupProgress(total, total, "Writing backup file..."))
        val bytes = proto.encodeToByteArray(payload)
        context.contentResolver.openOutputStream(uri)?.use { out ->
            GZIPOutputStream(out).use { gz -> gz.write(bytes) }
        } ?: throw IllegalStateException("Unable to write backup file")
        total
    }

    private fun ungzipIfNeeded(bytes: ByteArray): ByteArray {
        val isGzip = bytes.size >= 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()
        if (!isGzip) return bytes
        val out = ByteArrayOutputStream()
        GZIPInputStream(ByteArrayInputStream(bytes)).use { it.copyTo(out) }
        return out.toByteArray()
    }

    private fun toLibraryMangaEntry(
        bm: BackupMangaModel,
        sourceNames: Map<Long, String>,
        orderToCatId: Map<Long, Int>,
    ): LibraryEntry {
        val id = ExtensionLibraryStore.entryId(isAnime = false, bm.source, bm.url)
        val lastHist = bm.history.maxByOrNull { it.lastRead }
        val chapters = bm.chapters.map { ch ->
            LibraryChapterRecord(
                url = ch.url,
                name = ch.name,
                number = ch.number ?: ch.chapterNumber.takeIf { it >= 0f }?.toString().orEmpty(),
                scanlator = ch.scanlator ?: ch.scanlators.firstOrNull(),
                dateUpload = ch.dateUpload,
                read = ch.read,
                bookmark = ch.bookmark,
                locked = ch.contentAccess > 0,
                hasMusic = ch.hasMusic,
                language = ch.language,
            )
        }
        val lastCh = lastHist?.let { h -> chapters.firstOrNull { it.url == h.url } }
        return LibraryEntry(
            id = id,
            mediaId = ExtensionLibraryStore.stableMediaId(id),
            isAnime = false,
            sourceId = bm.source,
            sourceName = sourceNames[bm.source] ?: "Source ${bm.source}",
            url = bm.url,
            title = bm.title,
            coverUrl = bm.thumbnailUrl.orEmpty(),
            bannerUrl = bm.banner,
            author = bm.author,
            artist = bm.artist,
            description = bm.description,
            genres = bm.genre,
            status = bm.status,
            altTitles = bm.altTitles,
            originalLanguage = bm.originalLanguage?.lowercase(),
            contentRating = bm.contentRating?.let { code -> SManga.ContentRating.entries.getOrNull(code)?.name },
            readingMode = bm.readingMode?.let { code -> SManga.ReadingMode.entries.getOrNull(code)?.name },
            ratingScore = bm.score,
            ratingVotes = bm.votes,
            statsViews = bm.views,
            statsLikes = bm.likes,
            statsFollowers = bm.followers,
            externalLinks = bm.externalLinks.map { LibraryExternalLink(it.label, it.url, it.language?.lowercase()) },
            extraInfo = bm.extraInfo.map { LibraryExtraInfo(it.label, it.value) },
            trackers = bm.trackers,
            categoryIds = bm.categories.mapNotNull { orderToCatId[it] }.distinct(),
            favorite = true,
            addedAt = bm.dateAdded.takeIf { it > 0L } ?: System.currentTimeMillis(),
            lastReadAt = lastHist?.lastRead ?: 0L,
            lastChapterUrl = lastCh?.url ?: lastHist?.url,
            lastChapterName = lastCh?.name,
            chapters = chapters,
            boundTrackers = mapBackupTracking(bm.tracking),
        )
    }

    private fun toLibraryAnimeEntry(
        ba: BackupAnimeModel,
        sourceNames: Map<Long, String>,
        orderToCatId: Map<Long, Int>,
    ): LibraryEntry {
        val id = ExtensionLibraryStore.entryId(isAnime = true, ba.source, ba.url)
        val lastHist = ba.history.maxByOrNull { it.lastRead }
        val episodes = ba.episodes.map { ep ->
            LibraryChapterRecord(
                url = ep.url,
                name = ep.name,
                number = ep.episodeNumber.takeIf { it >= 0f }?.toString().orEmpty(),
                scanlator = ep.scanlator,
                dateUpload = ep.dateUpload,
                read = ep.seen,
                bookmark = ep.bookmark,
            )
        }
        val lastEp = lastHist?.let { h -> episodes.firstOrNull { it.url == h.url } }
        return LibraryEntry(
            id = id,
            mediaId = ExtensionLibraryStore.stableMediaId(id),
            isAnime = true,
            sourceId = ba.source,
            sourceName = sourceNames[ba.source] ?: "Source ${ba.source}",
            url = ba.url,
            title = ba.title,
            coverUrl = ba.thumbnailUrl.orEmpty(),
            bannerUrl = ba.backgroundUrl,
            author = ba.author,
            artist = ba.artist,
            description = ba.description,
            genres = ba.genre,
            status = ba.status,
            seasonNumber = ba.seasonNumber.takeIf { it > 0.0 },
            categoryIds = ba.categories.mapNotNull { orderToCatId[it] }.distinct(),
            favorite = true,
            addedAt = ba.dateAdded.takeIf { it > 0L } ?: System.currentTimeMillis(),
            lastReadAt = lastHist?.lastRead ?: 0L,
            lastChapterUrl = lastEp?.url ?: lastHist?.url,
            lastChapterName = lastEp?.name,
            chapters = episodes,
            boundTrackers = mapBackupTracking(ba.tracking),
        )
    }

    private fun mapBackupTracking(list: List<BackupTrackingModel>): List<BoundTracker> {
        return list.mapNotNull { tr ->
            val serviceId = when (tr.syncId) {
                1 -> ExtensionTrackingService.MAL.id
                2 -> ExtensionTrackingService.ANILIST.id
                else -> return@mapNotNull null
            }
            val remoteId = tr.mediaId.takeIf { it > 0L } ?: tr.mediaIdInt.takeIf { it > 0 }?.toLong() ?: return@mapNotNull null
            val statusStr = decodeTrackStatus(serviceId, tr.status)
            val rawScore = if (serviceId == ExtensionTrackingService.MAL.id) {
                if (tr.score in 0f..10f) Math.round(tr.score * 10f).coerceIn(0, 100)
                else tr.score.toInt().coerceIn(0, 100)
            } else {
                tr.score.toInt().coerceIn(0, 100)
            }
            BoundTracker(
                serviceId = serviceId,
                remoteId = remoteId.toString(),
                title = tr.title,
                status = statusStr,
                progress = tr.lastChapterRead.toInt().coerceAtLeast(0),
                total = tr.totalChapters.takeIf { it > 0 },
                score = rawScore,
            )
        }
    }

    private fun decodeTrackStatus(serviceId: String, statusCode: Int): String = when (serviceId) {
        ExtensionTrackingService.MAL.id -> when (statusCode) {
            2 -> "COMPLETED"
            3 -> "PAUSED"
            4 -> "DROPPED"
            6, 16 -> "PLANNING"
            7, 17 -> "REPEATING"
            else -> "CURRENT"
        }
        else -> when (statusCode) {
            2 -> "COMPLETED"
            3 -> "PAUSED"
            4 -> "DROPPED"
            5, 15 -> "PLANNING"
            6, 16 -> "REPEATING"
            else -> "CURRENT"
        }
    }

    private fun encodeTrackStatus(serviceId: String, isAnime: Boolean, status: String): Int = when (serviceId) {
        ExtensionTrackingService.MAL.id -> when (status) {
            "COMPLETED" -> 2
            "PAUSED" -> 3
            "DROPPED" -> 4
            "PLANNING" -> if (isAnime) 16 else 6
            "REPEATING" -> if (isAnime) 17 else 7
            else -> if (isAnime) 11 else 1
        }
        else -> when (status) {
            "COMPLETED" -> 2
            "PAUSED" -> 3
            "DROPPED" -> 4
            "PLANNING" -> if (isAnime) 15 else 5
            "REPEATING" -> if (isAnime) 16 else 6
            else -> if (isAnime) 11 else 1
        }
    }

    private fun toBackupTracking(list: List<BoundTracker>, isAnime: Boolean): List<BackupTrackingModel> {
        return list.mapNotNull { tr ->
            val syncId = when (tr.serviceId) {
                ExtensionTrackingService.MAL.id -> 1
                ExtensionTrackingService.ANILIST.id -> 2
                else -> return@mapNotNull null
            }
            val rid = tr.remoteId.toLongOrNull() ?: return@mapNotNull null
            val exportedScore = if (tr.serviceId == ExtensionTrackingService.MAL.id) {
                Math.round((tr.score ?: 0) / 10.0f).coerceIn(0, 10).toFloat()
            } else {
                (tr.score ?: 0).coerceIn(0, 100).toFloat()
            }
            BackupTrackingModel(
                syncId = syncId,
                mediaIdInt = rid.toInt(),
                mediaId = rid,
                title = tr.title,
                lastChapterRead = tr.progress.toFloat(),
                totalChapters = tr.total ?: 0,
                score = exportedScore,
                status = encodeTrackStatus(tr.serviceId, isAnime, tr.status),
            )
        }
    }

    private fun buildBackupHistory(entry: LibraryEntry, historyEvents: List<LibraryHistoryEvent>): List<BackupHistoryModel> {
        val fromEvents = historyEvents
            .filter { it.chapterUrl.isNotBlank() && it.readAt > 0L }
            .map { BackupHistoryModel(url = it.chapterUrl, lastRead = it.readAt) }
        val fallback = if (fromEvents.isEmpty() && entry.lastReadAt > 0L && !entry.lastChapterUrl.isNullOrBlank()) {
            listOf(BackupHistoryModel(url = entry.lastChapterUrl, lastRead = entry.lastReadAt))
        } else {
            emptyList()
        }
        return (fromEvents + fallback).distinctBy { it.url }
    }

    private fun toBackupManga(
        entry: LibraryEntry,
        catOrderById: Map<Int, Long>,
        historyEvents: List<LibraryHistoryEvent>,
    ) = BackupMangaModel(
        source = entry.sourceId,
        url = entry.url,
        title = entry.title,
        artist = entry.artist,
        author = entry.author,
        description = entry.description,
        genre = entry.genres,
        status = entry.status,
        thumbnailUrl = entry.coverUrl.ifBlank { null },
        dateAdded = entry.addedAt,
        chapters = entry.chapters.mapIndexed { idx, ch ->
            BackupChapterModel(
                url = ch.url,
                name = ch.name,
                scanlator = ch.scanlator,
                read = ch.read,
                bookmark = ch.bookmark,
                dateUpload = ch.dateUpload,
                chapterNumber = ch.number.toFloatOrNull() ?: idx.toFloat(),
                sourceOrder = idx.toLong(),
                number = ch.number.ifBlank { null },
                language = ch.language,
                hasMusic = ch.hasMusic,
            )
        },
        categories = entry.categoryIds.mapNotNull { catOrderById[it] },
        tracking = toBackupTracking(entry.boundTrackers, isAnime = false),
        favorite = true,
        history = buildBackupHistory(entry, historyEvents),
        altTitles = entry.altTitles,
        banner = entry.bannerUrl,
        contentRating = entry.contentRating?.let { n -> SManga.ContentRating.entries.indexOfFirst { it.name == n }.takeIf { it >= 0 } },
        score = entry.ratingScore,
        readingMode = entry.readingMode?.let { n -> SManga.ReadingMode.entries.indexOfFirst { it.name == n }.takeIf { it >= 0 } },
        votes = entry.ratingVotes,
        originalLanguage = entry.originalLanguage,
        externalLinks = entry.externalLinks.map { BackupExternalLinkModel(it.label, it.url, it.language) },
        trackers = entry.trackers,
        views = entry.statsViews,
        likes = entry.statsLikes,
        followers = entry.statsFollowers,
        extraInfo = entry.extraInfo.map { BackupExtraInfoModel(it.label, it.value) },
    )

    private fun toBackupAnime(
        entry: LibraryEntry,
        catOrderById: Map<Int, Long>,
        historyEvents: List<LibraryHistoryEvent>,
    ) = BackupAnimeModel(
        source = entry.sourceId,
        url = entry.url,
        title = entry.title,
        artist = entry.artist,
        author = entry.author,
        description = entry.description,
        genre = entry.genres,
        status = entry.status,
        thumbnailUrl = entry.coverUrl.ifBlank { null },
        dateAdded = entry.addedAt,
        episodes = entry.chapters.mapIndexed { idx, ep ->
            BackupEpisodeModel(
                url = ep.url,
                name = ep.name,
                scanlator = ep.scanlator,
                seen = ep.read,
                bookmark = ep.bookmark,
                dateUpload = ep.dateUpload,
                episodeNumber = ep.number.toFloatOrNull() ?: idx.toFloat(),
                sourceOrder = idx.toLong(),
            )
        },
        categories = entry.categoryIds.mapNotNull { catOrderById[it] },
        tracking = toBackupTracking(entry.boundTrackers, isAnime = true),
        favorite = true,
        history = buildBackupHistory(entry, historyEvents),
        backgroundUrl = entry.bannerUrl,
        seasonNumber = entry.seasonNumber ?: -1.0,
    )
}

@Serializable
private data class TachibkBackup(
    @ProtoNumber(1) val backupManga: List<BackupMangaModel> = emptyList(),
    @ProtoNumber(2) val backupCategories: List<BackupCategoryModel> = emptyList(),
    @ProtoNumber(3) val legacyBackupAnime: List<BackupAnimeModel> = emptyList(),
    @ProtoNumber(4) val legacyBackupAnimeCategories: List<BackupCategoryModel> = emptyList(),
    @ProtoNumber(101) val backupSources: List<BackupSourceModel> = emptyList(),
    @ProtoNumber(103) val legacyBackupAnimeSources: List<BackupSourceModel> = emptyList(),
    @ProtoNumber(501) val backupAnime: List<BackupAnimeModel> = emptyList(),
    @ProtoNumber(502) val backupAnimeCategories: List<BackupCategoryModel> = emptyList(),
    @ProtoNumber(503) val backupAnimeSources: List<BackupSourceModel> = emptyList(),
)

@Serializable
private data class BackupCategoryModel(
    @EncodeDefault @ProtoNumber(1) val name: String = "",
    @EncodeDefault @ProtoNumber(2) val order: Long = 0,
    @EncodeDefault @ProtoNumber(100) val flags: Long = 0,
)

@Serializable
private data class BackupSourceModel(
    @EncodeDefault @ProtoNumber(1) val name: String = "",
    @EncodeDefault @ProtoNumber(2) val sourceId: Long = 0,
)

@Serializable
private data class BackupExternalLinkModel(
    @EncodeDefault @ProtoNumber(1) val label: String = "",
    @EncodeDefault @ProtoNumber(2) val url: String = "",
    @ProtoNumber(3) val language: String? = null,
)

@Serializable
private data class BackupExtraInfoModel(
    @EncodeDefault @ProtoNumber(1) val label: String = "",
    @EncodeDefault @ProtoNumber(2) val value: String = "",
)

@Serializable
private data class BackupHistoryModel(
    @EncodeDefault @ProtoNumber(1) val url: String = "",
    @EncodeDefault @ProtoNumber(2) val lastRead: Long = 0,
    @EncodeDefault @ProtoNumber(3) val readDuration: Long = 0,
)

@Serializable
private data class BackupTrackingModel(
    @EncodeDefault @ProtoNumber(1) val syncId: Int = 0,
    @EncodeDefault @ProtoNumber(2) val libraryId: Long = 0,
    @EncodeDefault @ProtoNumber(3) val mediaIdInt: Int = 0,
    @EncodeDefault @ProtoNumber(4) val trackingUrl: String = "",
    @EncodeDefault @ProtoNumber(5) val title: String = "",
    @EncodeDefault @ProtoNumber(6) val lastChapterRead: Float = 0F,
    @EncodeDefault @ProtoNumber(7) val totalChapters: Int = 0,
    @EncodeDefault @ProtoNumber(8) val score: Float = 0F,
    @EncodeDefault @ProtoNumber(9) val status: Int = 0,
    @EncodeDefault @ProtoNumber(100) val mediaId: Long = 0,
)

@Serializable
private data class BackupChapterModel(
    @EncodeDefault @ProtoNumber(1) val url: String = "",
    @EncodeDefault @ProtoNumber(2) val name: String = "",
    @ProtoNumber(3) val scanlator: String? = null,
    @EncodeDefault @ProtoNumber(4) val read: Boolean = false,
    @EncodeDefault @ProtoNumber(5) val bookmark: Boolean = false,
    @EncodeDefault @ProtoNumber(6) val lastPageRead: Long = 0,
    @EncodeDefault @ProtoNumber(7) val dateFetch: Long = 0,
    @EncodeDefault @ProtoNumber(8) val dateUpload: Long = 0,
    @EncodeDefault @ProtoNumber(9) val chapterNumber: Float = 0F,
    @EncodeDefault @ProtoNumber(10) val sourceOrder: Long = 0,
    @ProtoNumber(14) val volume: String? = null,
    @ProtoNumber(15) val number: String? = null,
    @ProtoNumber(16) val scanlators: List<String> = emptyList(),
    @ProtoNumber(17) val language: String? = null,
    @EncodeDefault @ProtoNumber(18) val contentAccess: Int = 0,
    @EncodeDefault @ProtoNumber(25) val hasMusic: Boolean = false,
)

@Serializable
private data class BackupEpisodeModel(
    @EncodeDefault @ProtoNumber(1) val url: String = "",
    @EncodeDefault @ProtoNumber(2) val name: String = "",
    @ProtoNumber(3) val scanlator: String? = null,
    @EncodeDefault @ProtoNumber(4) val seen: Boolean = false,
    @EncodeDefault @ProtoNumber(5) val bookmark: Boolean = false,
    @EncodeDefault @ProtoNumber(6) val lastSecondSeen: Long = 0,
    @EncodeDefault @ProtoNumber(7) val dateFetch: Long = 0,
    @EncodeDefault @ProtoNumber(8) val dateUpload: Long = 0,
    @EncodeDefault @ProtoNumber(9) val episodeNumber: Float = 0F,
    @EncodeDefault @ProtoNumber(10) val sourceOrder: Long = 0,
    @EncodeDefault @ProtoNumber(16) val totalSeconds: Long = 0,
)

@Serializable
private data class BackupMangaModel(
    @EncodeDefault @ProtoNumber(1) val source: Long = 0,
    @EncodeDefault @ProtoNumber(2) val url: String = "",
    @EncodeDefault @ProtoNumber(3) val title: String = "",
    @ProtoNumber(4) val artist: String? = null,
    @ProtoNumber(5) val author: String? = null,
    @ProtoNumber(6) val description: String? = null,
    @ProtoNumber(7) val genre: List<String> = emptyList(),
    @EncodeDefault @ProtoNumber(8) val status: Int = 0,
    @ProtoNumber(9) val thumbnailUrl: String? = null,
    @EncodeDefault @ProtoNumber(13) val dateAdded: Long = 0,
    @ProtoNumber(16) val chapters: List<BackupChapterModel> = emptyList(),
    @ProtoNumber(17) val categories: List<Long> = emptyList(),
    @ProtoNumber(18) val tracking: List<BackupTrackingModel> = emptyList(),
    @EncodeDefault @ProtoNumber(100) val favorite: Boolean = true,
    @ProtoNumber(104) val history: List<BackupHistoryModel> = emptyList(),
    @ProtoNumber(114) val altTitles: List<String> = emptyList(),
    @ProtoNumber(115) val banner: String? = null,
    @ProtoNumber(117) val contentRating: Int? = null,
    @ProtoNumber(118) val score: Int? = null,
    @ProtoNumber(119) val readingMode: Int? = null,
    @ProtoNumber(120) val votes: Int? = null,
    @ProtoNumber(121) val originalLanguage: String? = null,
    @ProtoNumber(122) val externalLinks: List<BackupExternalLinkModel> = emptyList(),
    @ProtoNumber(123) val trackers: Map<String, String> = emptyMap(),
    @ProtoNumber(124) val views: Long? = null,
    @ProtoNumber(125) val likes: Long? = null,
    @ProtoNumber(126) val followers: Long? = null,
    @ProtoNumber(127) val extraInfo: List<BackupExtraInfoModel> = emptyList(),
)

@Serializable
private data class BackupAnimeModel(
    @EncodeDefault @ProtoNumber(1) val source: Long = 0,
    @EncodeDefault @ProtoNumber(2) val url: String = "",
    @EncodeDefault @ProtoNumber(3) val title: String = "",
    @ProtoNumber(4) val artist: String? = null,
    @ProtoNumber(5) val author: String? = null,
    @ProtoNumber(6) val description: String? = null,
    @ProtoNumber(7) val genre: List<String> = emptyList(),
    @EncodeDefault @ProtoNumber(8) val status: Int = 0,
    @ProtoNumber(9) val thumbnailUrl: String? = null,
    @EncodeDefault @ProtoNumber(13) val dateAdded: Long = 0,
    @ProtoNumber(16) val episodes: List<BackupEpisodeModel> = emptyList(),
    @ProtoNumber(17) val categories: List<Long> = emptyList(),
    @ProtoNumber(18) val tracking: List<BackupTrackingModel> = emptyList(),
    @EncodeDefault @ProtoNumber(100) val favorite: Boolean = true,
    @ProtoNumber(104) val history: List<BackupHistoryModel> = emptyList(),
    @ProtoNumber(500) val backgroundUrl: String? = null,
    @EncodeDefault @ProtoNumber(505) val seasonNumber: Double = -1.0,
)
