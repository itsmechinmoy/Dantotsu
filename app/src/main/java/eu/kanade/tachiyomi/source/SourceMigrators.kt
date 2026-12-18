package eu.kanade.tachiyomi.source

/**
 * Lists an extension's [SourceMigrator]s.
 *
 * @since tachiyomix 1.7
 */
@Suppress("Unused")
interface SourceMigrators {
    operator fun invoke(): List<SourceMigrator>
}
