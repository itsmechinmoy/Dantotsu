package ani.dantotsu.connections.extensions

import ani.dantotsu.R
import ani.dantotsu.connections.MediaServiceType
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.comick.Comick
import ani.dantotsu.connections.comick.ComickQueries
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.connections.mangabaka.MangaBaka
import ani.dantotsu.connections.mangabaka.MangaBakaQueries
import ani.dantotsu.media.Media
import ani.dantotsu.media.anime.Anime
import ani.dantotsu.media.manga.Manga
import ani.dantotsu.settings.saving.PrefManager
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class ExtensionTrackingService(
    val id: String,
    val labelRes: Int,
    val iconRes: Int,
    val supportsAnime: Boolean,
) {
    ANILIST("anilist", R.string.anilist, R.drawable.ic_anilist, supportsAnime = true),
    MAL("mal", R.string.myanimelist, R.drawable.ic_myanimelist, supportsAnime = true),
    MANGABAKA("mangabaka", R.string.mangabaka, R.drawable.ic_mangabaka, supportsAnime = false),
    COMICK("comick", R.string.comick, R.drawable.ic_comick, supportsAnime = true),
    ;

    companion object {
        fun servicesFor(isAnime: Boolean): List<ExtensionTrackingService> =
            entries.filter { !isAnime || it.supportsAnime }

        fun fromId(id: String): ExtensionTrackingService? =
            entries.firstOrNull { it.id == id }
    }
}

/**
 * Bridges Extension Library entries to Dantotsu's tracking backends (AniList, MAL, MangaBaka for
 * manga/novel only, and ComicK) for manual linking, status/progress/score editing, and auto-sync.
 */
object ExtensionTrackerBridge {

    fun isLoggedIn(service: ExtensionTrackingService): Boolean = when (service) {
        ExtensionTrackingService.ANILIST -> Anilist.userid != null
        ExtensionTrackingService.MAL -> MAL.token != null
        ExtensionTrackingService.MANGABAKA -> MangaBaka.token != null
        ExtensionTrackingService.COMICK -> Comick.token != null
    }

    suspend fun search(
        service: ExtensionTrackingService,
        query: String,
        isAnime: Boolean,
    ): List<BoundTracker> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext emptyList()
        when (service) {
            ExtensionTrackingService.ANILIST -> searchAnilist(clean, isAnime)
            ExtensionTrackingService.MAL -> searchMal(clean, isAnime)
            ExtensionTrackingService.MANGABAKA -> if (isAnime) emptyList() else searchMangaBaka(clean)
            ExtensionTrackingService.COMICK -> searchComick(clean, isAnime)
        }
    }

    data class HydrationResult(
        val tracker: BoundTracker,
        val fetchedRemote: Boolean,
    )

    suspend fun resolvePrelinkedWithStatus(
        entry: LibraryEntry,
        service: ExtensionTrackingService,
    ): HydrationResult? = withContext(Dispatchers.IO) {
        val remoteId = prelinkedIdFor(entry, service) ?: return@withContext null
        resolveWithStatus(entry, service, remoteId)
    }

    suspend fun resolvePrelinked(
        entry: LibraryEntry,
        service: ExtensionTrackingService,
    ): BoundTracker? = resolvePrelinkedWithStatus(entry, service)?.tracker

    private suspend fun resolveWithStatus(
        entry: LibraryEntry,
        service: ExtensionTrackingService,
        remoteId: String,
    ): HydrationResult = when (service) {
        ExtensionTrackingService.ANILIST -> resolveAnilistPrelinked(entry, remoteId)
        ExtensionTrackingService.MAL -> resolveMalPrelinked(entry, remoteId)
        ExtensionTrackingService.MANGABAKA -> resolveMangaBakaPrelinked(entry, remoteId)
        ExtensionTrackingService.COMICK -> resolveComickPrelinked(entry, remoteId)
    }

    private fun prelinkedIdFor(entry: LibraryEntry, service: ExtensionTrackingService): String? {
        val raw = when (service) {
            ExtensionTrackingService.ANILIST -> entry.trackers[SManga.Tracker.AniList.name]
            ExtensionTrackingService.MAL -> entry.trackers[SManga.Tracker.MyAnimeList.name]
            ExtensionTrackingService.MANGABAKA -> if (entry.isAnime) null else entry.trackers[SManga.Tracker.MangaBaka.name]
            ExtensionTrackingService.COMICK -> entry.trackers[SManga.Tracker.Comick.name]
        }?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val isValid = when (service) {
            ExtensionTrackingService.ANILIST, ExtensionTrackingService.MAL -> raw.toIntOrNull() != null
            ExtensionTrackingService.MANGABAKA -> raw.toLongOrNull() != null
            ExtensionTrackingService.COMICK -> true
        }
        return raw.takeIf { isValid }
    }

    private suspend fun resolveAnilistPrelinked(entry: LibraryEntry, remoteId: String): HydrationResult {
        val id = remoteId.toIntOrNull()
            ?: return HydrationResult(BoundTracker(ExtensionTrackingService.ANILIST.id, remoteId, entry.title, entry.coverUrl), false)
        val type = if (entry.isAnime) "ANIME" else "MANGA"
        val m = runCatching { Anilist.query.getMedia(id, false, type, allowOfflineFallback = false) }.getOrNull()
            ?: return HydrationResult(BoundTracker(ExtensionTrackingService.ANILIST.id, remoteId, entry.title, entry.coverUrl), false)
        return HydrationResult(toBoundTracker(ExtensionTrackingService.ANILIST, remoteId, m), true)
    }

    private suspend fun resolveMalPrelinked(entry: LibraryEntry, remoteId: String): HydrationResult {
        val id = remoteId.toIntOrNull()
            ?: return HydrationResult(BoundTracker(ExtensionTrackingService.MAL.id, remoteId, entry.title, entry.coverUrl), false)
        val node = runCatching {
            if (entry.isAnime) MAL.query.getAnimeDetails(id) else MAL.query.getMangaDetails(id)
        }.getOrNull() ?: return HydrationResult(BoundTracker(ExtensionTrackingService.MAL.id, remoteId, entry.title, entry.coverUrl), false)
        return HydrationResult(toBoundTracker(ExtensionTrackingService.MAL, remoteId, Media(node, entry.isAnime)), true)
    }

    private suspend fun resolveMangaBakaPrelinked(entry: LibraryEntry, remoteId: String): HydrationResult {
        val mbId = remoteId.toLongOrNull()
            ?: return HydrationResult(BoundTracker(ExtensionTrackingService.MANGABAKA.id, remoteId, entry.title, entry.coverUrl), false)
        val stub = syntheticMedia(ExtensionTrackingService.MANGABAKA, remoteId, entry.isAnime)
        val detailed = runCatching { MangaBaka.query.mediaDetails(stub) }.getOrNull()
            ?: return HydrationResult(BoundTracker(ExtensionTrackingService.MANGABAKA.id, mbId.toString(), entry.title, entry.coverUrl), false)
        return HydrationResult(toBoundTracker(ExtensionTrackingService.MANGABAKA, mbId.toString(), detailed), true)
    }

    private suspend fun resolveComickPrelinked(entry: LibraryEntry, remoteId: String): HydrationResult {
        val mediaId = ComickQueries.mediaIdFor(remoteId)
        PrefManager.setCustomVal(ComickQueries.hidKey(mediaId), remoteId)
        val stub = syntheticMedia(ExtensionTrackingService.COMICK, remoteId, entry.isAnime)
        val detailed = runCatching { Comick.query.mediaDetails(stub) }.getOrNull()
            ?: return HydrationResult(BoundTracker(ExtensionTrackingService.COMICK.id, remoteId, entry.title, entry.coverUrl), false)
        return HydrationResult(toBoundTracker(ExtensionTrackingService.COMICK, remoteId, detailed), true)
    }

    /**
     * Fetches the user's current list entry and media totals for a tracker picked from search so
     * linking via ComicK/MangaBaka/MAL/AniList search does not reset remote progress to 0.
     */
    suspend fun hydrateTracker(
        tracker: BoundTracker,
        isAnime: Boolean,
    ): HydrationResult = withContext(Dispatchers.IO) {
        val service = ExtensionTrackingService.fromId(tracker.serviceId)
            ?: return@withContext HydrationResult(tracker, false)
        val stub = LibraryEntry(
            id = "",
            mediaId = 0,
            isAnime = isAnime,
            sourceId = 0L,
            sourceName = "",
            url = "",
            title = tracker.title,
            coverUrl = tracker.coverUrl.orEmpty(),
        )
        val res = if (isAnime && service == ExtensionTrackingService.MANGABAKA) {
            HydrationResult(tracker, false)
        } else {
            resolveWithStatus(stub, service, tracker.remoteId)
        }
        if (res.fetchedRemote) res else HydrationResult(tracker, false)
    }

    suspend fun pushUpdate(
        entry: LibraryEntry,
        tracker: BoundTracker,
    ): Boolean = withContext(Dispatchers.IO) {
        val service = ExtensionTrackingService.fromId(tracker.serviceId) ?: return@withContext false
        if (!isLoggedIn(service)) return@withContext false
        val ok = when (service) {
            ExtensionTrackingService.ANILIST -> {
                val alId = tracker.remoteId.toIntOrNull() ?: return@withContext false
                runCatching {
                    Anilist.mutation.editListChecked(alId, progress = tracker.progress, score = tracker.score, status = tracker.status)
                }.getOrDefault(false)
            }
            ExtensionTrackingService.MAL -> {
                val malId = tracker.remoteId.toIntOrNull() ?: return@withContext false
                runCatching {
                    MAL.query.editListChecked(malId, entry.isAnime, tracker.progress, tracker.score, tracker.status)
                }.getOrDefault(false)
            }
            ExtensionTrackingService.MANGABAKA -> {
                if (entry.isAnime) false
                else runCatching {
                    MangaBaka.query.editList(syntheticMedia(service, tracker.remoteId, false), tracker.status, tracker.progress, tracker.score)
                }.getOrDefault(false)
            }
            ExtensionTrackingService.COMICK -> {
                runCatching {
                    Comick.query.editList(syntheticMedia(service, tracker.remoteId, entry.isAnime), tracker.status, tracker.progress, tracker.score)
                }.getOrDefault(false)
            }
        }
        if (ok) {
            ExtensionLibraryStore.setBoundTracker(entry.id, tracker)
        }
        ok
    }

    /** Unlinks [tracker] locally from [entry] without deleting the remote user list entry. */
    suspend fun unlinkLocal(entry: LibraryEntry, tracker: BoundTracker) {
        ExtensionLibraryStore.removeBoundTracker(entry.id, tracker.serviceId)
    }

    /** Deletes the remote tracker entry and clears the local binding only if deletion succeeds. */
    suspend fun deleteFromService(entry: LibraryEntry, tracker: BoundTracker): Boolean = withContext(Dispatchers.IO) {
        val service = ExtensionTrackingService.fromId(tracker.serviceId) ?: return@withContext false
        if (!isLoggedIn(service)) return@withContext false
        val ok = when (service) {
            ExtensionTrackingService.ANILIST -> {
                val alId = tracker.remoteId.toIntOrNull() ?: return@withContext false
                val details = runCatching {
                    Anilist.query.getMedia(alId, false, if (entry.isAnime) "ANIME" else "MANGA", allowOfflineFallback = false)
                }.getOrNull()
                val listId = details?.userListId ?: return@withContext false
                runCatching { Anilist.mutation.deleteListChecked(listId) }.getOrDefault(false)
            }
            ExtensionTrackingService.MAL -> {
                val malId = tracker.remoteId.toIntOrNull() ?: return@withContext false
                runCatching { MAL.query.deleteListChecked(entry.isAnime, malId) }.getOrDefault(false)
            }
            ExtensionTrackingService.MANGABAKA -> {
                if (entry.isAnime) false
                else runCatching { MangaBaka.query.deleteList(syntheticMedia(service, tracker.remoteId, false)) }.getOrDefault(false)
            }
            ExtensionTrackingService.COMICK -> {
                runCatching { Comick.query.deleteList(syntheticMedia(service, tracker.remoteId, entry.isAnime)) }.getOrDefault(false)
            }
        }
        if (ok) {
            ExtensionLibraryStore.removeBoundTracker(entry.id, service.id)
        }
        ok
    }

    suspend fun syncProgressToBoundTrackers(entry: LibraryEntry, progressInt: Int) {
        if (entry.boundTrackers.isEmpty() || progressInt < 0) return
        entry.boundTrackers.forEach { bound ->
            val service = ExtensionTrackingService.fromId(bound.serviceId) ?: return@forEach
            if (!isLoggedIn(service)) return@forEach
            val remote = hydrateTracker(bound, entry.isAnime)
            if (!remote.fetchedRemote) return@forEach
            val base = remote.tracker
            if (progressInt <= maxOf(bound.progress, base.progress)) {
                if (base.progress > bound.progress) {
                    ExtensionLibraryStore.setBoundTracker(entry.id, base)
                }
                return@forEach
            }
            val nextStatus = when {
                base.total != null && base.total > 0 && progressInt >= base.total -> "COMPLETED"
                base.status == "COMPLETED" || base.status == "REPEATING" -> base.status
                else -> "CURRENT"
            }
            pushUpdate(entry, base.copy(progress = progressInt, status = nextStatus))
        }
    }

    private suspend fun searchAnilist(query: String, isAnime: Boolean): List<BoundTracker> {
        val type = if (isAnime) "ANIME" else "MANGA"
        val res = runCatching { Anilist.query.searchAniManga(type = type, page = 1, search = query) }.getOrNull()
        return res?.results.orEmpty().map { m -> toBoundTracker(ExtensionTrackingService.ANILIST, m.id.toString(), m) }
    }

    private suspend fun searchMal(query: String, isAnime: Boolean): List<BoundTracker> {
        val resp = runCatching { if (isAnime) MAL.query.searchAnime(query) else MAL.query.searchManga(query) }.getOrNull()
        return resp?.data.orEmpty().map { row ->
            val m = Media(row.node, isAnime)
            toBoundTracker(ExtensionTrackingService.MAL, row.node.id.toString(), m)
        }
    }

    private suspend fun searchMangaBaka(query: String): List<BoundTracker> {
        val res = runCatching { MangaBaka.query.searchSeries(query = query) }.getOrNull()
        return res?.results.orEmpty().mapNotNull { m ->
            val mbId = (-m.id).takeIf { it > 0 } ?: return@mapNotNull null
            toBoundTracker(ExtensionTrackingService.MANGABAKA, mbId.toString(), m)
        }
    }

    private suspend fun searchComick(query: String, isAnime: Boolean): List<BoundTracker> {
        val res = runCatching {
            if (isAnime) Comick.query.searchAnime(query = query) else Comick.query.searchManga(query = query)
        }.getOrNull()
        return res?.results.orEmpty().mapNotNull { m ->
            val hid = PrefManager.getCustomVal<String?>(ComickQueries.hidKey(m.id), null) ?: return@mapNotNull null
            toBoundTracker(ExtensionTrackingService.COMICK, hid, m)
        }
    }

    private fun toBoundTracker(service: ExtensionTrackingService, remoteId: String, media: Media): BoundTracker {
        val total = if (media.anime != null) media.anime?.totalEpisodes else media.manga?.totalChapters
        return BoundTracker(
            serviceId = service.id,
            remoteId = remoteId,
            title = media.userPreferredName,
            coverUrl = media.cover,
            status = media.userStatus ?: "CURRENT",
            progress = media.userProgress ?: 0,
            total = total,
            score = media.userScore,
        )
    }

    private fun syntheticMedia(service: ExtensionTrackingService, remoteId: String, isAnime: Boolean): Media {
        val id = when (service) {
            ExtensionTrackingService.ANILIST, ExtensionTrackingService.MAL -> remoteId.toIntOrNull() ?: 0
            ExtensionTrackingService.MANGABAKA -> remoteId.toLongOrNull()?.let { MangaBakaQueries.mediaIdFor(it) } ?: 0
            ExtensionTrackingService.COMICK -> ComickQueries.mediaIdFor(remoteId).also {
                PrefManager.setCustomVal(ComickQueries.hidKey(it), remoteId)
            }
        }
        val origin = when (service) {
            ExtensionTrackingService.ANILIST -> null
            ExtensionTrackingService.MAL -> MediaServiceType.MAL.id
            ExtensionTrackingService.MANGABAKA -> MediaServiceType.MANGABAKA.id
            ExtensionTrackingService.COMICK -> MediaServiceType.COMICK.id
        }
        return Media(
            id = id,
            idMAL = if (service == ExtensionTrackingService.MAL) id else null,
            origin = origin,
            name = "",
            nameRomaji = "",
            userPreferredName = "",
            isAdult = false,
            anime = if (isAnime) Anime() else null,
            manga = if (!isAnime) Manga() else null,
        )
    }
}
