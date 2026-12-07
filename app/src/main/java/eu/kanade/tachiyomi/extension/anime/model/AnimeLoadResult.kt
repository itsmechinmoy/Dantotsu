package eu.kanade.tachiyomi.extension.anime.model

import eu.kanade.tachiyomi.extension.model.ExtensionLoadError

sealed class AnimeLoadResult {
    class Success(val extension: AnimeExtension.Installed) : AnimeLoadResult()
    class Untrusted(val extension: AnimeExtension.Untrusted) : AnimeLoadResult()
    data class Error(val error: ExtensionLoadError) : AnimeLoadResult()
}
