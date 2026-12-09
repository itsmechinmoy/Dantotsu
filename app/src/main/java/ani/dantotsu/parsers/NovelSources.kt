package ani.dantotsu.parsers

import ani.dantotsu.Lazier
import ani.dantotsu.parsers.novel.LnReaderNovelParser
import ani.dantotsu.parsers.novel.TsundokuNovelParser
import ani.dantotsu.parsers.novel.NovelExtension
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.Logger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

object NovelSources : NovelReadSources() {
    override var list: List<Lazier<BaseParser>> = emptyList()
    var pinnedNovelSources: List<String> = emptyList()
    suspend fun init(
        fromExtensions: Flow<List<NovelExtension>>,
        tsundokuSources: Flow<List<eu.kanade.tachiyomi.source.Source>> = kotlinx.coroutines.flow.flowOf(emptyList())
    ) {
        pinnedNovelSources =
            PrefManager.getNullableVal<List<String>>(PrefName.NovelSourcesOrder, null)
                ?: emptyList()

        val initialExtensions = fromExtensions.first()
        list = createParsersFromExtensions(initialExtensions) + createTsundokuParsers(tsundokuSources.first()) + Lazier<BaseParser>(
            { LocalNovelParser() },
            "Local"
        ) + Lazier<BaseParser>(
            { OfflineNovelParser() },
            "Downloaded"
        )

        kotlinx.coroutines.flow.combine(fromExtensions, tsundokuSources) { a, b -> a to b }.collect { (extensions, tsundoku) ->
            list = sortPinnedNovelSources(
                createParsersFromExtensions(extensions) + createTsundokuParsers(tsundoku),
                pinnedNovelSources
            ) + Lazier<BaseParser>(
                { LocalNovelParser() },
                "Local"
            ) + Lazier<BaseParser>(
                { OfflineNovelParser() },
                "Downloaded"
            )
        }
    }

    fun performReorderNovelSources() {
        //remove the downloaded source from the list to avoid duplicates
        list = list.filter { it.name != "Downloaded" && it.name != "Local" }
        list = sortPinnedNovelSources(list, pinnedNovelSources) + Lazier<BaseParser>(
            { LocalNovelParser() },
            "Local"
        ) + Lazier<BaseParser>(
            { OfflineNovelParser() },
            "Downloaded"
        )
    }

    private fun createTsundokuParsers(sources: List<eu.kanade.tachiyomi.source.Source>): List<Lazier<BaseParser>> =
        sources.map { src -> Lazier<BaseParser>({ TsundokuNovelParser(src) }, src.name) }

    private fun createParsersFromExtensions(
        extensions: List<NovelExtension>
    ): List<Lazier<BaseParser>> {
        Logger.log("NovelSources.createParsersFromExtensions: ${extensions.size} extensions")
        return extensions.mapNotNull { ext ->
            when (ext) {
                is NovelExtension.JsPlugin -> {
                    val plugin = ext.plugin
                    Lazier({ LnReaderNovelParser(plugin) }, plugin.name)
                }
                is NovelExtension.Available, is NovelExtension.Tsundoku -> null
            }
        }
    }

    private fun sortPinnedNovelSources(
        parsers: List<Lazier<BaseParser>>,
        pinnedSources: List<String>
    ): List<Lazier<BaseParser>> {
        val pinnedMap = parsers.filter { pinnedSources.contains(it.name) }
            .associateBy { it.name }
        val ordered  = pinnedSources.mapNotNull { pinnedMap[it] }
        val unpinned = parsers.filterNot { pinnedSources.contains(it.name) }
        return ordered + unpinned
    }
}
