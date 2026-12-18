package eu.kanade.tachiyomi.source.model

/**
 * What [eu.kanade.tachiyomi.source.Source.getMangaUpdate] returns: the manga's details, its
 * chapters and, when the source has them, related manga. Each is fetched only when the app calls
 * it, so the app asks only for what it needs.
 *
 * @since tachiyomix 1.7
 */
@Suppress("UNUSED")
class SMangaUpdate(
    val manga: suspend () -> SManga,
    val chapters: suspend () -> List<SChapter>,
    val related: (suspend () -> List<SManga>)? = null,
) {
    private var legacyManga: SManga? = null
    private var legacyChapters: List<SChapter>? = null

    constructor(
        manga: SManga,
        chapters: List<SChapter>,
        related: List<SManga>? = null,
    ) : this({ manga }, { chapters }, related?.let { list -> suspend { list } }) {
        legacyManga = manga
        legacyChapters = chapters
    }

    constructor(
        manga: SManga,
        chapters: suspend () -> List<SChapter>,
        related: (suspend () -> List<SManga>)? = null,
    ) : this({ manga }, chapters, related)

    /** The constructor extensions built before tachiyomix 1.7 call. */
    @Deprecated("Use the constructor with related instead", level = DeprecationLevel.HIDDEN)
    constructor(manga: SManga, chapters: List<SChapter>) : this(manga, chapters, null)

    /** The getter extensions built before tachiyomix 1.7 read [manga] through. */
    @Deprecated("Use the suspend API instead", level = DeprecationLevel.HIDDEN)
    @JvmName("getManga")
    fun getMangaLegacy(): SManga = legacyManga ?: error(LEGACY_ONLY)

    /** The getter extensions built before tachiyomix 1.7 read [chapters] through. */
    @Deprecated("Use the suspend API instead", level = DeprecationLevel.HIDDEN)
    @JvmName("getChapters")
    fun getChaptersLegacy(): List<SChapter> = legacyChapters ?: error(LEGACY_ONLY)

    private companion object {
        const val LEGACY_ONLY = "Only available for an SMangaUpdate made with values, as before tachiyomix 1.7"
    }
}
