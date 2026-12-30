package ani.dantotsu.connections.extensions

import kotlinx.serialization.Serializable

@Serializable
data class LibraryCategory(
    val id: Int,
    val name: String,
    val order: Int = 0,
)

@Serializable
data class LibraryChapterRecord(
    val url: String,
    val name: String,
    val number: String = "",
    val scanlator: String? = null,
    val dateUpload: Long = 0L,
    val read: Boolean = false,
    val bookmark: Boolean = false,
    val locked: Boolean = false,
    val hasMusic: Boolean = false,
    val language: String? = null,
    val fetchedAt: Long = 0L,
)

@Serializable
data class LibraryExternalLink(
    val label: String,
    val url: String,
    val language: String? = null,
)

@Serializable
data class LibraryExtraInfo(
    val label: String,
    val value: String,
)

@Serializable
data class BoundTracker(
    val serviceId: String,
    val remoteId: String,
    val title: String,
    val coverUrl: String? = null,
    val status: String = "CURRENT",
    val progress: Int = 0,
    val total: Int? = null,
    val score: Int = 0,
)

@Serializable
data class LibraryEntry(
    val id: String,
    val mediaId: Int,
    val isAnime: Boolean,
    val isNovel: Boolean = false,
    val novelPluginId: String? = null,
    val sourceId: Long,
    val sourceName: String,
    val sourceLang: String = "",
    val url: String,
    val title: String,
    val coverUrl: String = "",
    val bannerUrl: String? = null,
    val author: String? = null,
    val artist: String? = null,
    val description: String? = null,
    val genres: List<String> = emptyList(),
    val status: Int = 0,
    val altTitles: List<String> = emptyList(),
    val originalLanguage: String? = null,
    val contentRating: String? = null,
    val readingMode: String? = null,
    val ratingScore: Int? = null,
    val ratingVotes: Int? = null,
    val statsViews: Long? = null,
    val statsLikes: Long? = null,
    val statsFollowers: Long? = null,
    val externalLinks: List<LibraryExternalLink> = emptyList(),
    val extraInfo: List<LibraryExtraInfo> = emptyList(),
    val trackers: Map<String, String> = emptyMap(),
    val boundTrackers: List<BoundTracker> = emptyList(),
    val fetchType: String? = null,
    val seasonNumber: Double? = null,
    val categoryIds: List<Int> = emptyList(),
    val favorite: Boolean = true,
    val addedAt: Long = 0L,
    val lastUpdatedAt: Long = 0L,
    val lastReadAt: Long = 0L,
    val lastChapterUrl: String? = null,
    val lastChapterName: String? = null,
    val chapters: List<LibraryChapterRecord> = emptyList(),
) {
    val unreadCount: Int
        get() = chapters.count { !it.read && !it.locked }
}

@Serializable
data class LibraryUpdateEvent(
    val id: String,
    val entryId: String,
    val mediaId: Int,
    val entryTitle: String,
    val coverUrl: String,
    val sourceName: String,
    val isAnime: Boolean,
    val chapterUrl: String,
    val chapterName: String,
    val scanlator: String? = null,
    val detectedAt: Long,
)

@Serializable
data class LibraryHistoryEvent(
    val id: String,
    val entryId: String,
    val mediaId: Int,
    val entryTitle: String,
    val coverUrl: String,
    val sourceName: String,
    val isAnime: Boolean,
    val chapterUrl: String,
    val chapterName: String,
    val readAt: Long,
)

@Serializable
enum class LibraryDisplayMode {
    CompactGrid,
    ComfortableGrid,
    CoverOnlyGrid,
    List,
}

@Serializable
enum class LibrarySortMode {
    Alphabetical,
    LastRead,
    LastUpdated,
    UnreadCount,
    TotalChapters,
    DateAdded,
}

@Serializable
data class ExtensionLibrarySnapshot(
    val entries: List<LibraryEntry> = emptyList(),
    val categories: List<LibraryCategory> = listOf(LibraryCategory(0, "Default", 0)),
    val updates: List<LibraryUpdateEvent> = emptyList(),
    val history: List<LibraryHistoryEvent> = emptyList(),
    val pinnedSourceIds: Set<Long> = emptySet(),
    val displayMode: LibraryDisplayMode = LibraryDisplayMode.CompactGrid,
    val sortMode: LibrarySortMode = LibrarySortMode.Alphabetical,
    val sortAscending: Boolean = true,
)
