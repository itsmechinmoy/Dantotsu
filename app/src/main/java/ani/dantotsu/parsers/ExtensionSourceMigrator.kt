package ani.dantotsu.parsers

import ani.dantotsu.FileUrl
import ani.dantotsu.util.Logger
import eu.kanade.tachiyomi.extension.manga.MangaExtensionManager
import eu.kanade.tachiyomi.extension.manga.model.MangaExtension
import eu.kanade.tachiyomi.source.SourceMigrator
import eu.kanade.tachiyomi.source.model.SManga
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/**
 * Runs tachiyomix 1.7 [SourceMigrator]s exposed by installed manga extensions against saved
 * [ShowResponse] mappings and Extension Library entries.
 */
object ExtensionSourceMigrator {

    data class MigratedManga(
        val targetSourceId: Long,
        val targetSourceName: String?,
        val manga: SManga,
    )

    fun allMigrators(
        extensions: List<MangaExtension.Installed> = runCatching {
            Injekt.get<MangaExtensionManager>().installedExtensionsFlow.value
        }.getOrDefault(emptyList()),
    ): List<SourceMigrator> = extensions.flatMap { it.migrators }.sortedBy { it.version }

    suspend fun migrateManga(
        sourceId: Long,
        manga: SManga,
        extensions: List<MangaExtension.Installed> = runCatching {
            Injekt.get<MangaExtensionManager>().installedExtensionsFlow.value
        }.getOrDefault(emptyList()),
    ): MigratedManga? {
        val migrators = allMigrators(extensions)
        if (migrators.isEmpty()) return null

        var currentSourceId = sourceId
        var currentManga = manga
        var changed = false

        for (migrator in migrators) {
            if (currentSourceId != migrator.sourceId && currentSourceId !in migrator.fromSourceIds) continue
            val result = runCatching {
                migrator.migrate(listOf(SourceMigrator.Entry(currentSourceId, currentManga))).firstOrNull()
            }.onFailure { Logger.log("SourceMigrator v${migrator.version} failed: ${it.message}") }.getOrNull()
            if (result != null) {
                currentManga = result
                currentSourceId = migrator.sourceId
                changed = true
            }
        }
        if (!changed) return null
        val targetSourceName = extensions.asSequence()
            .flatMap { it.sources.asSequence() }
            .firstOrNull { it.id == currentSourceId }
            ?.name
        return MigratedManga(currentSourceId, targetSourceName, currentManga)
    }

    suspend fun migrateSavedResponseIfNeeded(
        mediaId: Int,
        parser: DynamicMangaParser,
        sourceId: Long,
        response: ShowResponse,
    ): ShowResponse {
        val inputManga = response.sManga ?: SManga.create().apply {
            url = response.link
            title = response.name
            thumbnail_url = response.coverUrl.url
        }
        val migrated = migrateManga(sourceId, inputManga) ?: return response
        val updated = response.copy(
            name = migrated.manga.title.ifBlank { response.name },
            link = migrated.manga.url.ifBlank { response.link },
            coverUrl = migrated.manga.thumbnail_url?.takeIf { it.isNotBlank() }?.let(::FileUrl) ?: response.coverUrl,
            sManga = migrated.manga,
        )
        parser.saveShowResponse(mediaId, updated, true)
        return updated
    }
}
