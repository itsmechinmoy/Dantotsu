package ani.dantotsu.connections.extensions

import android.content.Context
import ani.dantotsu.FileUrl
import ani.dantotsu.currContext
import ani.dantotsu.media.Media
import ani.dantotsu.media.Selected
import ani.dantotsu.media.anime.Anime
import ani.dantotsu.media.manga.ExtensionMetaCache
import ani.dantotsu.media.manga.Manga
import ani.dantotsu.media.manga.isLockedAt
import ani.dantotsu.parsers.AnimeSources
import ani.dantotsu.parsers.DynamicAnimeParser
import ani.dantotsu.parsers.DynamicMangaParser
import ani.dantotsu.parsers.ExtensionSourceMigrator
import ani.dantotsu.parsers.MangaSources
import ani.dantotsu.parsers.NovelSources
import ani.dantotsu.parsers.ShowResponse
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.util.Logger
import eu.kanade.tachiyomi.animesource.AnimeSource
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.copyFrom
import eu.kanade.tachiyomi.extension.anime.AnimeExtensionManager
import eu.kanade.tachiyomi.extension.manga.MangaExtensionManager
import eu.kanade.tachiyomi.source.MangaSource
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.copyFrom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.math.abs

/**
 * Local library, categories, updates, and reading/watch history for the Mihon/Animiru-style
 * Extensions service (`MediaServiceType.EXTENSIONS`).
 */
object ExtensionLibraryStore {
    private const val FILE_NAME = "extension_library.json"
    private const val BACKUP_FILE_NAME = "extension_library.json.bak"
    private const val CORRUPT_FILE_NAME = "extension_library.json.corrupt"
    private const val MAX_UPDATES = 400
    private const val MAX_HISTORY = 400

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val mutex = Mutex()

    private val _state = MutableStateFlow(ExtensionLibrarySnapshot())
    val state: StateFlow<ExtensionLibrarySnapshot> = _state.asStateFlow()

    private val _corruptRecovered = MutableStateFlow(false)
    val corruptRecovered: StateFlow<Boolean> = _corruptRecovered.asStateFlow()

    @Volatile
    private var loaded = false

    @Volatile
    private var loadCorrupt = false

    fun dismissCorruptNotice() {
        _corruptRecovered.value = false
    }

    fun entryId(
        isAnime: Boolean,
        sourceId: Long,
        url: String,
        isNovel: Boolean = false,
        novelPluginId: String? = null,
    ): String = when {
        isAnime -> "anime::$sourceId::$url"
        isNovel && !novelPluginId.isNullOrBlank() -> "lnreader::$novelPluginId::$url"
        isNovel -> "novel::$sourceId::$url"
        else -> "manga::$sourceId::$url"
    }

    fun stableMediaId(entryId: String): Int {
        val positive = abs(entryId.hashCode()).let { if (it < 100_000) it + 100_000 else it }
        return -positive
    }

    fun ensureLoaded(context: Context? = currContext()) {
        if (loaded || context == null) return
        synchronized(this) {
            if (loaded) return
            val file = File(context.filesDir, FILE_NAME)
            val bakFile = File(context.filesDir, BACKUP_FILE_NAME)
            if (file.isFile) {
                val mainOk = tryDecodeFile(file)
                if (!mainOk) {
                    val archivedMain = archiveCorruptFile(context, file, CORRUPT_FILE_NAME)
                    val bakOk = bakFile.isFile && tryDecodeFile(bakFile)
                    val archivedBak = if (!bakOk && bakFile.isFile) {
                        archiveCorruptFile(context, bakFile, "$CORRUPT_FILE_NAME.bak")
                    } else true
                    loadCorrupt = !bakOk && !(archivedMain && archivedBak)
                    if (!bakOk) _corruptRecovered.value = true
                }
            } else if (bakFile.isFile && !tryDecodeFile(bakFile)) {
                val archived = archiveCorruptFile(context, bakFile, "$CORRUPT_FILE_NAME.bak")
                loadCorrupt = !archived
                _corruptRecovered.value = true
            }
            loaded = true
        }
    }

    private fun archiveCorruptFile(context: Context, source: File, destName: String): Boolean = runCatching {
        val primary = File(context.filesDir, destName)
        val dest = if (!primary.exists()) {
            primary
        } else {
            File(context.filesDir, "$destName.${System.currentTimeMillis()}")
        }
        source.copyTo(dest, overwrite = false)
        true
    }.getOrDefault(File(context.filesDir, destName).exists())

    private fun tryDecodeFile(target: File): Boolean = runCatching {
        val decoded = json.decodeFromString<ExtensionLibrarySnapshot>(target.readText())
        _state.value = if (decoded.categories.none { it.id == 0 }) {
            decoded.copy(categories = listOf(LibraryCategory(0, "Default", 0)) + decoded.categories)
        } else {
            decoded
        }
        true
    }.onFailure {
        Logger.log("ExtensionLibraryStore load failed (${target.name}): ${it.message}")
    }.getOrDefault(false)

    private fun saveLocked(context: Context? = currContext()) {
        context ?: return
        if (loadCorrupt) {
            Logger.log("ExtensionLibraryStore: skipping overwrite while corrupt library backup is preserved")
            return
        }
        runCatching {
            val file = File(context.filesDir, FILE_NAME)
            val bak = File(context.filesDir, BACKUP_FILE_NAME)
            val tmp = File(context.filesDir, "$FILE_NAME.tmp")
            val encoded = json.encodeToString(_state.value)
            tmp.writeText(encoded)
            if (file.isFile && file.length() > 0L) {
                runCatching { file.copyTo(bak, overwrite = true) }
            }
            runCatching {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            }.getOrElse {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        }.onFailure { Logger.log("ExtensionLibraryStore save failed: ${it.message}") }
    }

    fun findByUrl(
        isAnime: Boolean,
        sourceId: Long,
        url: String,
        isNovel: Boolean = false,
        novelPluginId: String? = null,
    ): LibraryEntry? {
        if (!loaded) ensureLoaded()
        val id = entryId(isAnime, sourceId, url, isNovel, novelPluginId)
        return _state.value.entries.firstOrNull { it.id == id && it.favorite }
    }

    fun findByUrl(entry: LibraryEntry): LibraryEntry? {
        if (!loaded) ensureLoaded()
        return _state.value.entries.firstOrNull { it.id == entry.id && it.favorite }
    }

    fun findByMediaId(mediaId: Int): LibraryEntry? {
        if (!loaded) ensureLoaded()
        return _state.value.entries.firstOrNull { it.mediaId == mediaId }
    }

    fun isInLibrary(
        isAnime: Boolean,
        sourceId: Long,
        url: String,
        isNovel: Boolean = false,
        novelPluginId: String? = null,
    ): Boolean = findByUrl(isAnime, sourceId, url, isNovel, novelPluginId) != null

    fun isInLibrary(entry: LibraryEntry): Boolean = findByUrl(entry) != null

    /**
     * Resolves an entry for a [LibraryHistoryEvent], reconstructing a transient non-favorite entry
     * from `event.entryId` if the title was removed from the library.
     */
    fun entryFromHistoryEvent(event: LibraryHistoryEvent): LibraryEntry? {
        if (!loaded) ensureLoaded()
        _state.value.entries.firstOrNull { it.id == event.entryId }?.let { return it }
        _state.value.entries.firstOrNull { it.mediaId == event.mediaId }?.let { return it }
        val parts = event.entryId.split("::", limit = 3)
        if (parts.size != 3) return null
        val kind = parts[0]
        val rawSourceOrPlugin = parts[1]
        val url = parts[2]
        if (url.isBlank()) return null
        val isAnime = kind == "anime" || event.isAnime
        val isNovel = kind == "novel" || kind == "lnreader"
        val pluginId = rawSourceOrPlugin.takeIf { kind == "lnreader" && it.isNotBlank() }
        val sourceId = rawSourceOrPlugin.toLongOrNull() ?: ((rawSourceOrPlugin.hashCode().toLong() and 0x7FFFFFFFL) or (1L shl 60))
        return LibraryEntry(
            id = event.entryId,
            mediaId = event.mediaId,
            isAnime = isAnime,
            isNovel = isNovel,
            novelPluginId = pluginId,
            sourceId = sourceId,
            sourceName = event.sourceName,
            url = url,
            title = event.entryTitle,
            coverUrl = event.coverUrl,
            favorite = false,
            lastReadAt = event.readAt,
            lastChapterUrl = event.chapterUrl,
            lastChapterName = event.chapterName,
        )
    }

    suspend fun togglePinSource(sourceId: Long) = withContext(Dispatchers.IO) {
        mutex.withLock {
            ensureLoaded()
            val cur = _state.value
            val next = if (sourceId in cur.pinnedSourceIds) cur.pinnedSourceIds - sourceId else cur.pinnedSourceIds + sourceId
            _state.value = cur.copy(pinnedSourceIds = next)
            saveLocked()
        }
    }

    suspend fun updateViewPrefs(
        displayMode: LibraryDisplayMode? = null,
        sortMode: LibrarySortMode? = null,
        sortAscending: Boolean? = null,
    ) = withContext(Dispatchers.IO) {
        mutex.withLock {
            ensureLoaded()
            val cur = _state.value
            _state.value = cur.copy(
                displayMode = displayMode ?: cur.displayMode,
                sortMode = sortMode ?: cur.sortMode,
                sortAscending = sortAscending ?: cur.sortAscending,
            )
            saveLocked()
        }
    }

    suspend fun addOrUpdateEntry(
        entry: LibraryEntry,
        markFavorite: Boolean = true,
    ): LibraryEntry = withContext(Dispatchers.IO) {
        mutex.withLock {
            ensureLoaded()
            val cur = _state.value
            val existing = cur.entries.firstOrNull { it.id == entry.id }
            val now = System.currentTimeMillis()
            val merged = if (existing != null) {
                entry.copy(
                    favorite = markFavorite || existing.favorite,
                    categoryIds = entry.categoryIds.ifEmpty { existing.categoryIds },
                    addedAt = existing.addedAt.takeIf { it > 0L } ?: now,
                    lastReadAt = maxOf(existing.lastReadAt, entry.lastReadAt),
                    lastChapterUrl = entry.lastChapterUrl ?: existing.lastChapterUrl,
                    lastChapterName = entry.lastChapterName ?: existing.lastChapterName,
                    chapters = entry.chapters.ifEmpty { existing.chapters },
                    boundTrackers = entry.boundTrackers.ifEmpty { existing.boundTrackers },
                )
            } else {
                entry.copy(
                    favorite = markFavorite,
                    addedAt = entry.addedAt.takeIf { it > 0L } ?: now,
                )
            }
            _state.value = cur.copy(entries = cur.entries.filterNot { it.id == entry.id } + merged)
            saveLocked()
            merged
        }
    }

    suspend fun removeFromLibrary(entryIds: Set<String>) = withContext(Dispatchers.IO) {
        mutex.withLock {
            ensureLoaded()
            val cur = _state.value
            _state.value = cur.copy(entries = cur.entries.filterNot { it.id in entryIds })
            saveLocked()
        }
    }

    suspend fun setEntryCategories(entryIds: Set<String>, categoryIds: List<Int>) = withContext(Dispatchers.IO) {
        mutex.withLock {
            ensureLoaded()
            val cur = _state.value
            _state.value = cur.copy(
                entries = cur.entries.map { if (it.id in entryIds) it.copy(categoryIds = categoryIds) else it }
            )
            saveLocked()
        }
    }

    suspend fun addCategory(name: String): LibraryCategory? {
        val clean = name.trim()
        if (clean.isEmpty()) return null
        return withContext(Dispatchers.IO) {
            mutex.withLock {
                ensureLoaded()
                val cur = _state.value
                val nextId = ((cur.categories.maxOfOrNull { it.id } ?: 0) + 1).coerceAtLeast(1)
                val created = LibraryCategory(nextId, clean, cur.categories.size)
                _state.value = cur.copy(categories = cur.categories + created)
                saveLocked()
                created
            }
        }
    }

    suspend fun renameCategory(id: Int, newName: String) {
        if (id == 0) return
        val clean = newName.trim()
        if (clean.isEmpty()) return
        withContext(Dispatchers.IO) {
            mutex.withLock {
                ensureLoaded()
                val cur = _state.value
                _state.value = cur.copy(
                    categories = cur.categories.map { if (it.id == id) it.copy(name = clean) else it }
                )
                saveLocked()
            }
        }
    }

    suspend fun deleteCategory(id: Int) {
        if (id == 0) return
        withContext(Dispatchers.IO) {
            mutex.withLock {
                ensureLoaded()
                val cur = _state.value
                _state.value = cur.copy(
                    categories = cur.categories.filterNot { it.id == id },
                    entries = cur.entries.map { it.copy(categoryIds = it.categoryIds.filterNot { cid -> cid == id }) },
                )
                saveLocked()
            }
        }
    }

    suspend fun recordHistoryByMedia(
        media: Media,
        chapterUrl: String,
        chapterName: String,
    ) = withContext(Dispatchers.IO) {
        mutex.withLock {
            ensureLoaded()
            val cur = _state.value
            val entry = cur.entries.firstOrNull { it.mediaId == media.id } ?: return@withLock
            val now = System.currentTimeMillis()
            val updatedChapters = entry.chapters.map { ch ->
                if (ch.url == chapterUrl || ch.name == chapterName) ch.copy(read = true) else ch
            }
            val updatedEntry = entry.copy(
                lastReadAt = now,
                lastChapterUrl = chapterUrl,
                lastChapterName = chapterName,
                chapters = updatedChapters,
            )
            val hist = LibraryHistoryEvent(
                id = "${entry.id}::$chapterUrl",
                entryId = entry.id,
                mediaId = entry.mediaId,
                entryTitle = entry.title,
                coverUrl = entry.coverUrl,
                sourceName = entry.sourceName,
                isAnime = entry.isAnime,
                chapterUrl = chapterUrl,
                chapterName = chapterName,
                readAt = now,
            )
            val nextHistory = (listOf(hist) + cur.history.filterNot { it.entryId == entry.id }).take(MAX_HISTORY)
            _state.value = cur.copy(
                entries = cur.entries.map { if (it.id == entry.id) updatedEntry else it },
                history = nextHistory,
            )
            saveLocked()
        }
    }

    suspend fun removeHistoryEvent(eventId: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            ensureLoaded()
            val cur = _state.value
            _state.value = cur.copy(history = cur.history.filterNot { it.id == eventId })
            saveLocked()
        }
    }

    suspend fun clearHistory() = withContext(Dispatchers.IO) {
        mutex.withLock {
            ensureLoaded()
            _state.value = _state.value.copy(history = emptyList())
            saveLocked()
        }
    }

    suspend fun syncChaptersForEntry(
        entryId: String,
        freshChapters: List<LibraryChapterRecord>,
        recordUpdates: Boolean = true,
    ) = withContext(Dispatchers.IO) {
        mutex.withLock {
            ensureLoaded()
            val cur = _state.value
            val entry = cur.entries.firstOrNull { it.id == entryId } ?: return@withLock
            val oldByUrl = entry.chapters.associateBy { it.url }
            val now = System.currentTimeMillis()
            val mergedChapters = freshChapters.map { ch ->
                val old = oldByUrl[ch.url]
                ch.copy(
                    read = old?.read ?: ch.read,
                    bookmark = old?.bookmark ?: ch.bookmark,
                    fetchedAt = old?.fetchedAt?.takeIf { it > 0L } ?: now,
                )
            }
            val newUpdates = if (recordUpdates && oldByUrl.isNotEmpty()) {
                freshChapters
                    .filter { it.url !in oldByUrl && !it.locked }
                    .map { ch ->
                        LibraryUpdateEvent(
                            id = "${entry.id}::${ch.url}",
                            entryId = entry.id,
                            mediaId = entry.mediaId,
                            entryTitle = entry.title,
                            coverUrl = entry.coverUrl,
                            sourceName = entry.sourceName,
                            isAnime = entry.isAnime,
                            chapterUrl = ch.url,
                            chapterName = ch.name,
                            scanlator = ch.scanlator,
                            detectedAt = ch.dateUpload.takeIf { it > 0L } ?: now,
                        )
                    }
            } else {
                emptyList()
            }
            val updatedEntry = entry.copy(
                lastUpdatedAt = now,
                chapters = mergedChapters,
            )
            _state.value = cur.copy(
                entries = cur.entries.map { if (it.id == entryId) updatedEntry else it },
                updates = (newUpdates + cur.updates.filterNot { it.id in newUpdates.mapTo(HashSet()) { u -> u.id } })
                    .sortedByDescending { it.detectedAt }
                    .take(MAX_UPDATES),
            )
            saveLocked()
        }
    }

    suspend fun markEntriesRead(entryIds: Set<String>, read: Boolean) = withContext(Dispatchers.IO) {
        mutex.withLock {
            ensureLoaded()
            val cur = _state.value
            _state.value = cur.copy(
                entries = cur.entries.map { entry ->
                    if (entry.id in entryIds) {
                        entry.copy(chapters = entry.chapters.map { it.copy(read = read) })
                    } else {
                        entry
                    }
                }
            )
            saveLocked()
        }
    }

    /** Runs tachiyomix 1.7 [ExtensionSourceMigrator] across saved manga library entries. */
    suspend fun runAutoMigrators(): Int = withContext(Dispatchers.IO) {
        ensureLoaded()
        val extensions = runCatching { Injekt.get<MangaExtensionManager>().installedExtensionsFlow.value }.getOrDefault(emptyList())
        if (extensions.isEmpty()) return@withContext 0
        val current = _state.value.entries
        val migratedByOldId = HashMap<String, LibraryEntry>()
        for (entry in current) {
            if (entry.isAnime || entry.isNovel) continue
            val sManga = toSManga(entry)
            val migrated = ExtensionSourceMigrator.migrateManga(entry.sourceId, sManga, extensions)
                ?: continue
            val nextUrl = migrated.manga.url.ifBlank { entry.url }
            val nextId = entryId(false, migrated.targetSourceId, nextUrl)
            migratedByOldId[entry.id] = entry.copy(
                id = nextId,
                mediaId = stableMediaId(nextId),
                sourceId = migrated.targetSourceId,
                sourceName = migrated.targetSourceName ?: entry.sourceName,
                url = nextUrl,
                title = migrated.manga.title.ifBlank { entry.title },
                coverUrl = migrated.manga.thumbnail_url ?: entry.coverUrl,
                bannerUrl = migrated.manga.banner ?: entry.bannerUrl,
                author = migrated.manga.author ?: entry.author,
                artist = migrated.manga.artist ?: entry.artist,
                description = migrated.manga.description ?: entry.description,
                genres = migrated.manga.genres.ifEmpty { entry.genres },
                status = migrated.manga.status,
            )
        }
        if (migratedByOldId.isNotEmpty()) {
            mutex.withLock {
                val latest = _state.value
                val resolvedByOldId = HashMap<String, LibraryEntry>()
                val mergedEntries = latest.entries.map { curEntry ->
                    val mig = migratedByOldId[curEntry.id] ?: return@map curEntry
                    val merged = mig.copy(
                        categoryIds = curEntry.categoryIds,
                        favorite = curEntry.favorite,
                        lastReadAt = maxOf(curEntry.lastReadAt, mig.lastReadAt),
                        lastChapterUrl = curEntry.lastChapterUrl ?: mig.lastChapterUrl,
                        lastChapterName = curEntry.lastChapterName ?: mig.lastChapterName,
                        chapters = curEntry.chapters.ifEmpty { mig.chapters },
                        boundTrackers = curEntry.boundTrackers.ifEmpty { mig.boundTrackers },
                    )
                    resolvedByOldId[curEntry.id] = merged
                    merged
                }.distinctBy { it.id }
                _state.value = remapHistoryAndUpdates(latest.copy(entries = mergedEntries), resolvedByOldId)
                saveLocked()
            }
        }
        migratedByOldId.size
    }

    private fun remapHistoryAndUpdates(
        snapshot: ExtensionLibrarySnapshot,
        remapped: Map<String, LibraryEntry>,
    ): ExtensionLibrarySnapshot {
        if (remapped.isEmpty()) return snapshot
        val nextHistory = snapshot.history.map { ev ->
            val next = remapped[ev.entryId] ?: return@map ev
            ev.copy(
                id = "${next.id}::",
                entryId = next.id,
                mediaId = next.mediaId,
                entryTitle = next.title,
                coverUrl = next.coverUrl,
                sourceName = next.sourceName,
                chapterUrl = "",
            )
        }
        val nextUpdates = snapshot.updates.filterNot { it.entryId in remapped }
        return snapshot.copy(history = nextHistory, updates = nextUpdates)
    }

    private suspend fun remapMigratedReferences(oldEntryId: String, saved: LibraryEntry) {
        mutex.withLock {
            _state.value = remapHistoryAndUpdates(_state.value, mapOf(oldEntryId to saved))
            saveLocked()
        }
    }

    /** Refreshes chapters/episodes for every library entry (or filtered by category). */
    suspend fun refreshLibrary(categoryId: Int? = null): Int = withContext(Dispatchers.IO) {
        ensureLoaded()
        runAutoMigrators()
        val entries = _state.value.entries.filter {
            it.favorite && (categoryId == null || categoryId == 0 || categoryId in it.categoryIds)
        }
        if (entries.isEmpty()) return@withContext 0
        val mangaExts = runCatching { Injekt.get<MangaExtensionManager>().installedExtensionsFlow.value }.getOrDefault(emptyList())
        val animeExts = runCatching { Injekt.get<AnimeExtensionManager>().installedExtensionsFlow.value }.getOrDefault(emptyList())
        val sem = Semaphore(4)
        var synced = 0
        for (entry in entries) {
            sem.withPermit {
                runCatching {
                    if (!entry.isAnime) {
                        val source = mangaExts.asSequence().flatMap { it.sources.asSequence() }.firstOrNull { it.id == entry.sourceId }
                            ?: return@runCatching
                        val sManga = toSManga(entry)
                        val chapters = runCatching {
                            source.getMangaUpdate(sManga, emptyList(), fetchDetails = false, fetchChapters = true)?.chapters()
                        }.getOrNull() ?: runCatching {
                            @Suppress("DEPRECATION")
                            source.getChapterList(sManga)
                        }.getOrNull().orEmpty()
                        if (chapters.isNotEmpty()) {
                            val records = chapters.reversed().map { ch ->
                                LibraryChapterRecord(
                                    url = ch.url,
                                    name = ch.name,
                                    number = ch.number ?: ch.chapter_number.toString(),
                                    scanlator = ch.scanlator,
                                    dateUpload = ch.date_upload,
                                    locked = ch.isLockedAt(),
                                    hasMusic = ch.hasMusic,
                                    language = ch.language,
                                )
                            }
                            syncChaptersForEntry(entry.id, records, recordUpdates = true)
                            synced++
                        }
                    } else {
                        val source = animeExts.asSequence().flatMap { it.sources.asSequence() }.firstOrNull { it.id == entry.sourceId }
                            ?: return@runCatching
                        val sAnime = toSAnime(entry)
                        val eps = runCatching { source.getEpisodeList(sAnime) }.getOrNull().orEmpty()
                        if (eps.isNotEmpty()) {
                            val records = eps.reversed().map { ep ->
                                LibraryChapterRecord(
                                    url = ep.url,
                                    name = ep.name,
                                    number = ep.episode_number.toString(),
                                    scanlator = ep.scanlator,
                                    dateUpload = ep.date_upload,
                                )
                            }
                            syncChaptersForEntry(entry.id, records, recordUpdates = true)
                            synced++
                        }
                    }
                }
            }
        }
        synced
    }

    suspend fun migrateEntry(oldEntryId: String, targetSourceId: Long, targetSourceName: String, targetManga: SManga): LibraryEntry? {
        ensureLoaded()
        val old = _state.value.entries.firstOrNull { it.id == oldEntryId } ?: return null
        val newEntry = fromSManga(
            sourceId = targetSourceId,
            sourceName = targetSourceName,
            sourceLang = "",
            sManga = targetManga,
        ).copy(
            categoryIds = old.categoryIds,
            lastReadAt = old.lastReadAt,
            lastChapterUrl = null,
            lastChapterName = old.lastChapterName,
            boundTrackers = old.boundTrackers,
        )
        removeFromLibrary(setOf(oldEntryId))
        val saved = addOrUpdateEntry(newEntry, markFavorite = true)
        remapMigratedReferences(oldEntryId, saved)
        if (old.chapters.any { it.read || it.bookmark }) {
            val readNumbers = old.chapters.filter { it.read }.mapNotNull { ch ->
                ch.number.ifBlank { ch.name }.trim().takeIf { it.isNotEmpty() }
            }.toSet()
            val bookmarkedNumbers = old.chapters.filter { it.bookmark }.mapNotNull { ch ->
                ch.number.ifBlank { ch.name }.trim().takeIf { it.isNotEmpty() }
            }.toSet()
            val mangaExts = runCatching { Injekt.get<MangaExtensionManager>().installedExtensionsFlow.value }.getOrDefault(emptyList())
            val source = mangaExts.asSequence().flatMap { it.sources.asSequence() }.firstOrNull { it.id == targetSourceId }
            if (source != null) {
                val fresh = runCatching {
                    source.getMangaUpdate(targetManga, emptyList(), fetchDetails = false, fetchChapters = true)?.chapters()
                }.getOrNull() ?: runCatching {
                    @Suppress("DEPRECATION")
                    source.getChapterList(targetManga)
                }.getOrNull().orEmpty()
                if (fresh.isNotEmpty()) {
                    val records = fresh.reversed().map { ch ->
                        val keyNum = (ch.number ?: ch.chapter_number.toString()).trim()
                        val byName = ch.name.trim()
                        LibraryChapterRecord(
                            url = ch.url,
                            name = ch.name,
                            number = ch.number ?: ch.chapter_number.toString(),
                            scanlator = ch.scanlator,
                            dateUpload = ch.date_upload,
                            read = keyNum in readNumbers || byName in readNumbers,
                            bookmark = keyNum in bookmarkedNumbers || byName in bookmarkedNumbers,
                            locked = ch.isLockedAt(),
                            hasMusic = ch.hasMusic,
                            language = ch.language,
                        )
                    }
                    syncChaptersForEntry(saved.id, records, recordUpdates = false)
                }
            }
        }
        return saved
    }

    suspend fun migrateAnimeEntry(oldEntryId: String, targetSourceId: Long, targetSourceName: String, targetAnime: SAnime): LibraryEntry? {
        ensureLoaded()
        val old = _state.value.entries.firstOrNull { it.id == oldEntryId } ?: return null
        val newEntry = fromSAnime(
            sourceId = targetSourceId,
            sourceName = targetSourceName,
            sourceLang = "",
            sAnime = targetAnime,
        ).copy(
            categoryIds = old.categoryIds,
            lastReadAt = old.lastReadAt,
            lastChapterUrl = null,
            lastChapterName = old.lastChapterName,
            boundTrackers = old.boundTrackers,
        )
        removeFromLibrary(setOf(oldEntryId))
        val saved = addOrUpdateEntry(newEntry, markFavorite = true)
        remapMigratedReferences(oldEntryId, saved)
        if (old.chapters.any { it.read || it.bookmark }) {
            val readNumbers = old.chapters.filter { it.read }.mapNotNull { ch ->
                ch.number.ifBlank { ch.name }.trim().takeIf { it.isNotEmpty() }
            }.toSet()
            val animeExts = runCatching { Injekt.get<AnimeExtensionManager>().installedExtensionsFlow.value }.getOrDefault(emptyList())
            val source = animeExts.asSequence().flatMap { it.sources.asSequence() }.firstOrNull { it.id == targetSourceId }
            if (source != null) {
                val eps = runCatching { source.getEpisodeList(targetAnime) }.getOrDefault(emptyList())
                if (eps.isNotEmpty()) {
                    val records = eps.reversed().map { ep ->
                        val keyNum = ep.episode_number.toString().trim()
                        val byName = ep.name.trim()
                        LibraryChapterRecord(
                            url = ep.url,
                            name = ep.name,
                            number = ep.episode_number.toString(),
                            scanlator = ep.scanlator,
                            dateUpload = ep.date_upload,
                            read = keyNum in readNumbers || byName in readNumbers,
                        )
                    }
                    syncChaptersForEntry(saved.id, records, recordUpdates = false)
                }
            }
        }
        return saved
    }

    suspend fun setChapterRead(entryId: String, chapterUrl: String, read: Boolean) = withContext(Dispatchers.IO) {
        mutex.withLock {
            ensureLoaded()
            val cur = _state.value
            _state.value = cur.copy(
                entries = cur.entries.map { e ->
                    if (e.id != entryId) e
                    else e.copy(chapters = e.chapters.map { if (it.url == chapterUrl) it.copy(read = read) else it })
                }
            )
            saveLocked()
        }
    }

    suspend fun setBoundTracker(entryId: String, tracker: BoundTracker) = withContext(Dispatchers.IO) {
        mutex.withLock {
            ensureLoaded()
            val cur = _state.value
            _state.value = cur.copy(
                entries = cur.entries.map { entry ->
                    if (entry.id != entryId) entry
                    else {
                        val rest = entry.boundTrackers.filterNot { it.serviceId == tracker.serviceId }
                        entry.copy(boundTrackers = rest + tracker)
                    }
                }
            )
            saveLocked()
        }
    }

    suspend fun removeBoundTracker(entryId: String, serviceId: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            ensureLoaded()
            val cur = _state.value
            _state.value = cur.copy(
                entries = cur.entries.map { entry ->
                    if (entry.id != entryId) entry
                    else entry.copy(boundTrackers = entry.boundTrackers.filterNot { it.serviceId == serviceId })
                }
            )
            saveLocked()
        }
    }

    suspend fun ensureCategoriesByName(orderedNames: List<Pair<Long, String>>): Pair<Map<Long, Int>, Int> = withContext(Dispatchers.IO) {
        mutex.withLock {
            ensureLoaded()
            val cur = _state.value
            val nextCategories = cur.categories.toMutableList()
            var nextId = ((nextCategories.maxOfOrNull { it.id } ?: 0) + 1).coerceAtLeast(1)
            var createdCount = 0
            val orderToId = HashMap<Long, Int>()
            orderedNames.forEach { (order, rawName) ->
                val clean = rawName.trim()
                if (clean.isEmpty()) return@forEach
                val existing = nextCategories.firstOrNull { it.name.equals(clean, ignoreCase = true) }
                val id = if (existing != null) {
                    existing.id
                } else {
                    val created = LibraryCategory(nextId++, clean, nextCategories.size)
                    nextCategories += created
                    createdCount++
                    created.id
                }
                orderToId[order] = id
            }
            if (createdCount > 0) {
                _state.value = cur.copy(categories = nextCategories)
                saveLocked()
            }
            orderToId to createdCount
        }
    }

    suspend fun importEntries(
        imported: List<LibraryEntry>,
        onProgress: ((processed: Int, total: Int) -> Unit)? = null,
    ) = withContext(Dispatchers.IO) {
        if (imported.isEmpty()) return@withContext
        mutex.withLock {
            ensureLoaded()
            val cur = _state.value
            val byId = cur.entries.associateBy { it.id }.toMutableMap()
            val total = imported.size
            imported.forEachIndexed { idx, incoming ->
                byId[incoming.id] = mergeImportedEntry(byId[incoming.id], incoming)
                if (onProgress != null && (idx % 10 == 0 || idx == total - 1)) {
                    onProgress(idx + 1, total)
                }
            }
            _state.value = cur.copy(entries = byId.values.toList())
            saveLocked()
        }
    }

    private fun mergeImportedEntry(existing: LibraryEntry?, incoming: LibraryEntry): LibraryEntry {
        if (existing == null) return incoming
        val mergedChapters = mergeImportedChapters(existing.chapters, incoming.chapters)
        val mergedTrackers = (existing.boundTrackers + incoming.boundTrackers).distinctBy { it.serviceId }
        return incoming.copy(
            favorite = true,
            categoryIds = (existing.categoryIds + incoming.categoryIds).distinct(),
            addedAt = minOf(existing.addedAt.takeIf { it > 0L } ?: Long.MAX_VALUE, incoming.addedAt),
            lastReadAt = maxOf(existing.lastReadAt, incoming.lastReadAt),
            lastChapterUrl = existing.lastChapterUrl ?: incoming.lastChapterUrl,
            lastChapterName = existing.lastChapterName ?: incoming.lastChapterName,
            chapters = mergedChapters,
            boundTrackers = mergedTrackers,
        )
    }

    private fun mergeImportedChapters(
        existing: List<LibraryChapterRecord>,
        incoming: List<LibraryChapterRecord>,
    ): List<LibraryChapterRecord> {
        if (existing.isEmpty()) return incoming
        if (incoming.isEmpty()) return existing
        val incomingByUrl = incoming.associateBy { it.url }
        val updatedExisting = existing.map { old ->
            val inc = incomingByUrl[old.url] ?: return@map old
            old.copy(
                read = old.read || inc.read,
                bookmark = old.bookmark || inc.bookmark,
            )
        }
        val existingUrls = existing.mapTo(HashSet()) { it.url }
        return updatedExisting + incoming.filter { it.url !in existingUrls }
    }

    suspend fun ensureEntryForMedia(media: Media): LibraryEntry? {
        ensureLoaded()
        findByMediaId(media.id)?.let { return it }
        val built = if (media.manga != null) {
            val meta = ExtensionMetaCache.getForMedia(media.id) ?: return null
            fromSManga(meta.sourceId, meta.sourceName, "", meta.sManga).copy(favorite = false)
        } else {
            val meta = ExtensionMetaCache.getAnimeForMedia(media.id) ?: return null
            fromSAnime(meta.sourceId, meta.sourceName, "", meta.sAnime).copy(favorite = false)
        }
        return addOrUpdateEntry(built, markFavorite = false)
    }

    suspend fun syncLoadedChaptersByMedia(
        mediaId: Int,
        records: List<LibraryChapterRecord>,
    ) {
        if (records.isEmpty()) return
        ensureLoaded()
        val entry = findByMediaId(mediaId) ?: return
        val unchanged = entry.chapters.size == records.size &&
            entry.chapters.zip(records).all { (old, fresh) ->
                old.url == fresh.url && (old.read || !fresh.read)
            }
        if (unchanged) return
        syncChaptersForEntry(entry.id, records, recordUpdates = false)
    }

    private fun extractChapterOrEpisodeNumber(raw: String, isAnime: Boolean): Float? {
        val clean = raw.trim()
        if (clean.isEmpty()) return null
        return if (isAnime) {
            ani.dantotsu.media.MediaNameAdapter.findEpisodeNumber(clean) ?: clean.toFloatOrNull()
        } else {
            ani.dantotsu.media.MediaNameAdapter.findChapterNumber(clean) ?: clean.toFloatOrNull()
        }
    }

    suspend fun recordProgressByMedia(
        media: Media,
        rawNumber: String,
        progressInt: Int,
    ) {
        ensureLoaded()
        val updatedEntry = mutex.withLock {
            val cur = _state.value
            val entry = cur.entries.firstOrNull { it.mediaId == media.id } ?: return@withLock null
            val now = System.currentTimeMillis()
            val cleanNum = rawNumber.trim()
            val updatedChapters = entry.chapters.map { ch ->
                val raw = ch.number.ifBlank { ch.name }
                val chNum = extractChapterOrEpisodeNumber(raw, entry.isAnime)
                val reached = (chNum != null && chNum <= progressInt.toFloat()) ||
                    ch.number.trim() == cleanNum
                if (reached && !ch.read) ch.copy(read = true) else ch
            }
            val matched = updatedChapters.lastOrNull { ch ->
                val raw = ch.number.ifBlank { ch.name }
                val chNum = extractChapterOrEpisodeNumber(raw, entry.isAnime)
                (chNum != null && chNum.toInt() == progressInt) || ch.number.trim() == cleanNum
            }
            val updated = entry.copy(
                lastReadAt = now,
                lastChapterUrl = matched?.url ?: entry.lastChapterUrl,
                lastChapterName = matched?.name ?: entry.lastChapterName ?: "${if (entry.isAnime) "Episode" else "Chapter"} $cleanNum",
                chapters = updatedChapters,
            )
            val histEvent = matched?.let { ch ->
                LibraryHistoryEvent(
                    id = "${entry.id}::${ch.url}",
                    entryId = entry.id,
                    mediaId = entry.mediaId,
                    entryTitle = entry.title,
                    coverUrl = entry.coverUrl,
                    sourceName = entry.sourceName,
                    isAnime = entry.isAnime,
                    chapterUrl = ch.url,
                    chapterName = ch.name,
                    readAt = now,
                )
            }
            val nextHistory = if (histEvent != null) {
                (listOf(histEvent) + cur.history.filterNot { it.entryId == entry.id }).take(MAX_HISTORY)
            } else {
                cur.history
            }
            _state.value = cur.copy(
                entries = cur.entries.map { if (it.id == entry.id) updated else it },
                history = nextHistory,
            )
            saveLocked()
            updated
        } ?: return

        ExtensionTrackerBridge.syncProgressToBoundTrackers(updatedEntry, progressInt)
    }

    suspend fun setProgressCountByMedia(
        media: Media,
        progressInt: Int,
    ) {
        ensureLoaded()
        val result = mutex.withLock {
            val cur = _state.value
            val entry = cur.entries.firstOrNull { it.mediaId == media.id } ?: return@withLock null
            val now = System.currentTimeMillis()
            val targetCount = progressInt.coerceAtLeast(0)
            val updatedChapters = entry.chapters.mapIndexed { idx, ch ->
                val shouldRead = idx < targetCount
                if (ch.read != shouldRead) ch.copy(read = shouldRead) else ch
            }
            val lastMarked = updatedChapters.lastOrNull { it.read }
            val trackerProgress = lastMarked?.let { ch ->
                extractChapterOrEpisodeNumber(ch.number.ifBlank { ch.name }, entry.isAnime)?.toInt()
            } ?: targetCount
            val updated = entry.copy(
                lastReadAt = if (targetCount > 0) now else entry.lastReadAt,
                chapters = updatedChapters,
            )
            _state.value = cur.copy(
                entries = cur.entries.map { if (it.id == entry.id) updated else it },
            )
            saveLocked()
            updated to trackerProgress
        } ?: return

        ExtensionTrackerBridge.syncProgressToBoundTrackers(result.first, result.second)
    }

    fun fromSManga(
        sourceId: Long,
        sourceName: String,
        sourceLang: String,
        sManga: SManga,
    ): LibraryEntry {
        val id = entryId(false, sourceId, sManga.url)
        return LibraryEntry(
            id = id,
            mediaId = stableMediaId(id),
            isAnime = false,
            sourceId = sourceId,
            sourceName = sourceName,
            sourceLang = sourceLang,
            url = sManga.url,
            title = sManga.title,
            coverUrl = sManga.thumbnail_url.orEmpty(),
            bannerUrl = sManga.banner,
            author = sManga.author,
            artist = sManga.artist,
            description = sManga.description,
            genres = sManga.genres,
            status = sManga.status,
            altTitles = sManga.altTitles,
            originalLanguage = sManga.originalLanguage,
            contentRating = sManga.contentRating?.name,
            readingMode = sManga.readingMode?.name,
            ratingScore = sManga.rating?.score ?: sManga.score,
            ratingVotes = sManga.rating?.votes,
            statsViews = sManga.stats.views,
            statsLikes = sManga.stats.likes,
            statsFollowers = sManga.stats.followers,
            externalLinks = sManga.externalLinks.map { LibraryExternalLink(it.label, it.url, it.language) },
            extraInfo = sManga.extraInfo.map { LibraryExtraInfo(it.label, it.value) },
            trackers = sManga.trackers.mapKeys { it.key.name },
        )
    }

    fun fromSAnime(
        sourceId: Long,
        sourceName: String,
        sourceLang: String,
        sAnime: SAnime,
    ): LibraryEntry {
        val id = entryId(true, sourceId, sAnime.url)
        return LibraryEntry(
            id = id,
            mediaId = stableMediaId(id),
            isAnime = true,
            sourceId = sourceId,
            sourceName = sourceName,
            sourceLang = sourceLang,
            url = sAnime.url,
            title = sAnime.title,
            coverUrl = sAnime.thumbnail_url.orEmpty(),
            bannerUrl = sAnime.background_url,
            author = sAnime.author,
            artist = sAnime.artist,
            description = sAnime.description,
            genres = sAnime.getGenres().orEmpty(),
            status = sAnime.status,
            fetchType = sAnime.fetch_type.name,
            seasonNumber = sAnime.season_number.takeIf { it > 0.0 },
        )
    }

    fun fromNovel(
        sourceId: Long,
        sourceName: String,
        sourceLang: String,
        pluginId: String?,
        title: String,
        url: String,
        coverUrl: String,
        sManga: SManga? = null,
    ): LibraryEntry {
        val base = sManga?.let { fromSManga(sourceId, sourceName, sourceLang, it) }
        val key = entryId(isAnime = false, sourceId = sourceId, url = url, isNovel = true, novelPluginId = pluginId)
        return LibraryEntry(
            id = key,
            mediaId = stableMediaId(key),
            isAnime = false,
            isNovel = true,
            novelPluginId = pluginId,
            sourceId = sourceId,
            sourceName = sourceName,
            sourceLang = sourceLang,
            url = url,
            title = title,
            coverUrl = coverUrl,
            bannerUrl = base?.bannerUrl,
            author = base?.author,
            artist = base?.artist,
            description = base?.description,
            genres = base?.genres.orEmpty(),
            status = base?.status ?: 0,
            altTitles = base?.altTitles.orEmpty(),
            originalLanguage = base?.originalLanguage,
            contentRating = base?.contentRating,
            readingMode = base?.readingMode,
            ratingScore = base?.ratingScore,
            ratingVotes = base?.ratingVotes,
            statsViews = base?.statsViews,
            statsLikes = base?.statsLikes,
            statsFollowers = base?.statsFollowers,
            externalLinks = base?.externalLinks.orEmpty(),
            extraInfo = base?.extraInfo.orEmpty(),
            trackers = base?.trackers.orEmpty(),
        )
    }

    fun toSManga(entry: LibraryEntry): SManga = SManga.create().apply {
        url = entry.url
        title = entry.title
        thumbnail_url = entry.coverUrl.ifBlank { null }
        banner = entry.bannerUrl
        author = entry.author
        artist = entry.artist
        description = entry.description
        genres = entry.genres
        status = entry.status
        altTitles = entry.altTitles
        originalLanguage = entry.originalLanguage
        contentRating = entry.contentRating?.let { name -> SManga.ContentRating.entries.firstOrNull { it.name == name } }
        readingMode = entry.readingMode?.let { name -> SManga.ReadingMode.entries.firstOrNull { it.name == name } }
        rating = entry.ratingScore?.let { SManga.Rating(it, entry.ratingVotes) }
        score = entry.ratingScore
        stats = SManga.Stats(entry.statsViews, entry.statsLikes, entry.statsFollowers)
        externalLinks = entry.externalLinks.map { SManga.ExternalLink(it.label, it.url, it.language) }
        extraInfo = entry.extraInfo.map { SManga.ExtraInfo(it.label, it.value) }
        trackers = entry.trackers.mapNotNull { (k, v) ->
            SManga.Tracker.entries.firstOrNull { it.name == k }?.let { it to v }
        }.toMap()
    }

    fun toSAnime(entry: LibraryEntry): SAnime = SAnime.create().apply {
        url = entry.url
        title = entry.title
        thumbnail_url = entry.coverUrl.ifBlank { null }
        background_url = entry.bannerUrl
        author = entry.author
        artist = entry.artist
        description = entry.description
        genre = entry.genres.joinToString(", ").ifBlank { null }
        status = entry.status
        fetch_type = entry.fetchType?.let { name ->
            runCatching { eu.kanade.tachiyomi.animesource.model.FetchType.valueOf(name) }.getOrNull()
        } ?: eu.kanade.tachiyomi.animesource.model.FetchType.Episodes
        season_number = entry.seasonNumber ?: -1.0
    }

    /** Converts a [LibraryEntry] into a Dantotsu [Media] ready for `MediaDetailsActivity`. */
    fun toMedia(entry: LibraryEntry): Media {
        val sources = when {
            entry.isAnime -> AnimeSources
            entry.isNovel -> NovelSources
            else -> MangaSources
        }
        val matchingIndex = findMatchingSourceIndex(entry, sources)
        val saveParser = if (matchingIndex >= 0) runCatching { sources[matchingIndex] }.getOrNull() else null
        val langIdx = resolveParserLangIndex(entry, saveParser)

        val showResp = when {
            entry.isAnime -> ShowResponse(entry.title, entry.url, FileUrl(entry.coverUrl), sAnime = toSAnime(entry))
            entry.isNovel -> ShowResponse(entry.title, entry.url, FileUrl(entry.coverUrl))
            else -> ShowResponse(entry.title, entry.url, FileUrl(entry.coverUrl), sManga = toSManga(entry))
        }
        saveParser?.saveShowResponse(entry.mediaId, showResp, true)

        val selected = (PrefManager.getNullableCustomVal("Selected-${entry.mediaId}", null, Selected::class.java)
            ?: Selected()).apply {
            sourceIndex = matchingIndex
            langIndex = langIdx
        }
        PrefManager.setCustomVal("Selected-${entry.mediaId}", selected)
        cacheEntryMetaSnapshot(entry, saveParser)

        val isAdultEntry = entry.contentRating.equals(SManga.ContentRating.Adults.name, ignoreCase = true) ||
            entry.contentRating.equals("ADULT", ignoreCase = true) ||
            entry.contentRating.equals("EROTICA", ignoreCase = true) ||
            entry.contentRating.equals("PORNOGRAPHY", ignoreCase = true) ||
            entry.genres.any { g ->
                g.equals("Hentai", true) || g.equals("Adult", true) || g.equals("Smut", true) || g.equals("Erotica", true)
            }

        return Media(
            anime = if (entry.isAnime) Anime(totalEpisodes = entry.chapters.size.takeIf { it > 0 }) else null,
            manga = if (!entry.isAnime) Manga(totalChapters = entry.chapters.size.takeIf { it > 0 }) else null,
            id = entry.mediaId,
            origin = ani.dantotsu.connections.MediaServiceType.EXTENSIONS.id,
            name = entry.title,
            nameRomaji = entry.title,
            userPreferredName = entry.title,
            cover = entry.coverUrl.ifBlank { null },
            banner = entry.bannerUrl,
            isAdult = isAdultEntry,
            status = entryStatusLabel(entry.status),
            format = when {
                entry.isAnime -> "TV"
                entry.isNovel -> "NOVEL"
                else -> "MANGA"
            },
            countryOfOrigin = entry.originalLanguage?.uppercase(),
            meanScore = entry.ratingScore,
            genres = ArrayList(entry.genres),
            description = entry.description,
            synonyms = ArrayList(entry.altTitles),
            selected = selected,
        )
    }

    private fun findMatchingSourceIndex(entry: LibraryEntry, sources: ani.dantotsu.parsers.BaseSources): Int {
        if (entry.isNovel) {
            return sources.list.indexOfFirst { lazier ->
                val parser = runCatching { lazier.get.value }.getOrNull()
                when {
                    !entry.novelPluginId.isNullOrBlank() && parser?.saveName == "lnreader_${entry.novelPluginId}" -> true
                    parser?.saveName == "tsundoku_${entry.sourceId}" -> true
                    else -> lazier.name == entry.sourceName
                }
            }
        }
        val extName = if (entry.isAnime) {
            Injekt.get<AnimeExtensionManager>().installedExtensionsFlow.value
                .firstOrNull { e -> e.sources.any { it.id == entry.sourceId } }?.name
        } else {
            Injekt.get<MangaExtensionManager>().installedExtensionsFlow.value
                .firstOrNull { e -> e.sources.any { it.id == entry.sourceId } }?.name
        }
        return if (extName != null) sources.list.indexOfFirst { it.name == extName } else -1
    }

    private fun resolveParserLangIndex(entry: LibraryEntry, saveParser: ani.dantotsu.parsers.BaseParser?): Int {
        val sourcesList = when {
            !entry.isAnime && saveParser is DynamicMangaParser -> saveParser.extension.sources.map { it.id }
            entry.isAnime && saveParser is DynamicAnimeParser -> saveParser.extension.sources.map { it.id }
            else -> return 0
        }
        return sourcesList.indexOfFirst { it == entry.sourceId }.takeIf { it >= 0 } ?: 0
    }

    private fun cacheEntryMetaSnapshot(entry: LibraryEntry, saveParser: ani.dantotsu.parsers.BaseParser?) {
        val sourceKey = saveParser?.saveName?.ifBlank { saveParser.name } ?: entry.sourceName
        if (!entry.isAnime) {
            ExtensionMetaCache.put(sourceKey, entry.url, toSManga(entry), sourceId = entry.sourceId, sourceName = entry.sourceName)
            ExtensionMetaCache.bindMedia(entry.mediaId, sourceKey, entry.url)
        } else {
            ExtensionMetaCache.putAnime(sourceKey, entry.url, toSAnime(entry), sourceId = entry.sourceId, sourceName = entry.sourceName)
            ExtensionMetaCache.bindAnimeMedia(entry.mediaId, sourceKey, entry.url)
        }
    }

    private fun entryStatusLabel(status: Int): String? = when (status) {
        SManga.ONGOING -> "RELEASING"
        SManga.COMPLETED -> "FINISHED"
        SManga.ON_HIATUS -> "HIATUS"
        SManga.CANCELLED, SManga.DROPPED -> "CANCELLED"
        SManga.UPCOMING -> "NOT_YET_RELEASED"
        else -> null
    }

    /** Refreshes full [SManga] / [SAnime] details & chapter list for `MediaDetailsViewModel`. */
    suspend fun loadExtensionMediaDetails(m: Media): Media = withContext(Dispatchers.IO) {
        ensureLoaded()
        val entry = findOrBuildEntry(m) ?: return@withContext m
        if (entry.isNovel) return@withContext m
        if (entry.isAnime) loadAnimeEntryDetails(entry, m) else loadMangaEntryDetails(entry, m)
    }

    private fun findOrBuildEntry(m: Media): LibraryEntry? {
        findByMediaId(m.id)?.let { return it }
        val mangaMeta = ExtensionMetaCache.getForMedia(m.id)
        if (mangaMeta != null) {
            return fromSManga(mangaMeta.sourceId, mangaMeta.sourceName, "", mangaMeta.sManga).copy(favorite = false)
        }
        val animeMeta = ExtensionMetaCache.getAnimeForMedia(m.id) ?: return null
        return fromSAnime(animeMeta.sourceId, animeMeta.sourceName, "", animeMeta.sAnime).copy(favorite = false)
    }

    private suspend fun loadMangaEntryDetails(entry: LibraryEntry, fallback: Media): Media {
        val mangaExts = runCatching { Injekt.get<MangaExtensionManager>().installedExtensionsFlow.value }.getOrDefault(emptyList())
        val source = mangaExts.asSequence().flatMap { it.sources.asSequence() }.firstOrNull { it.id == entry.sourceId }
            ?: return fallback
        val sManga = toSManga(entry)
        val update = runCatching { source.getMangaUpdate(sManga, emptyList(), fetchDetails = true, fetchChapters = false) }.getOrNull()
        @Suppress("DEPRECATION")
        val details = runCatching { update?.manga() }.getOrNull()
            ?: runCatching { source.getMangaDetails(sManga) }.getOrNull()
            ?: return fallback
        val related = update?.related?.let { r -> runCatching { r() }.getOrNull() }.orEmpty()
        sManga.copyFrom(details)
        val refreshed = mergeUserState(fromSManga(entry.sourceId, entry.sourceName, entry.sourceLang, sManga), entry)
        if (entry.favorite) addOrUpdateEntry(refreshed, markFavorite = true)
        ExtensionMetaCache.put(entry.sourceName, entry.url, sManga, related, sourceId = entry.sourceId, sourceName = entry.sourceName)
        ExtensionMetaCache.bindMedia(refreshed.mediaId, entry.sourceName, entry.url)
        return toMedia(refreshed)
    }

    private suspend fun loadAnimeEntryDetails(entry: LibraryEntry, fallback: Media): Media {
        val animeExts = runCatching { Injekt.get<AnimeExtensionManager>().installedExtensionsFlow.value }.getOrDefault(emptyList())
        val source = animeExts.asSequence().flatMap { it.sources.asSequence() }.firstOrNull { it.id == entry.sourceId }
            ?: return fallback
        val sAnime = toSAnime(entry)
        val details = runCatching { source.getAnimeDetails(sAnime) }.getOrNull() ?: return fallback
        sAnime.copyFrom(details)
        val relatedGroups = if (source.supportsRelatedAnime) {
            runCatching { source.getRelatedAnimeList(sAnime) }.getOrDefault(emptyList())
        } else emptyList()
        val seasons = if (sAnime.fetch_type == eu.kanade.tachiyomi.animesource.model.FetchType.Seasons) {
            runCatching { source.getSeasonList(sAnime) }.getOrDefault(emptyList())
        } else emptyList()
        val refreshed = mergeUserState(fromSAnime(entry.sourceId, entry.sourceName, entry.sourceLang, sAnime), entry)
        if (entry.favorite) addOrUpdateEntry(refreshed, markFavorite = true)
        ExtensionMetaCache.putAnime(entry.sourceName, entry.url, sAnime, relatedGroups, seasons, sourceId = entry.sourceId, sourceName = entry.sourceName)
        ExtensionMetaCache.bindAnimeMedia(refreshed.mediaId, entry.sourceName, entry.url)
        return toMedia(refreshed)
    }

    private fun mergeUserState(refreshed: LibraryEntry, existing: LibraryEntry): LibraryEntry = refreshed.copy(
        categoryIds = existing.categoryIds,
        favorite = existing.favorite,
        addedAt = existing.addedAt,
        lastUpdatedAt = System.currentTimeMillis(),
        lastReadAt = existing.lastReadAt,
        lastChapterUrl = existing.lastChapterUrl,
        lastChapterName = existing.lastChapterName,
        chapters = existing.chapters,
        boundTrackers = existing.boundTrackers,
    )
}
