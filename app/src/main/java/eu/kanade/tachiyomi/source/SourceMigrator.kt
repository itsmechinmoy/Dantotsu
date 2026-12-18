package eu.kanade.tachiyomi.source

import eu.kanade.tachiyomi.source.model.SManga

/**
 * Moves saved manga to a new [version] of a source: a changed url format, a merged source, or a
 * new id. The app runs it on the entries it has saved for [sourceId] and [fromSourceIds].
 *
 * Dantotsu keeps no manga library of its own, so it loads these only to keep extensions that
 * declare them working.
 *
 * @since tachiyomix 1.7
 */
interface SourceMigrator {
    /** Version this migrator moves entries to; higher runs later. */
    val version: Int

    /** The source entries end up in. */
    val sourceId: Long

    /** Other sources whose entries move into [sourceId]. */
    val fromSourceIds: Set<Long> get() = emptySet()

    /** The migrated manga, in the same order as [entries], or null for one to leave unchanged. */
    suspend fun migrate(entries: List<Entry>): List<SManga?>

    class Entry(val sourceId: Long, val manga: SManga)
}
