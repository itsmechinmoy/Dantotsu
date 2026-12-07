package eu.kanade.tachiyomi.extension.manga.model

import eu.kanade.tachiyomi.extension.model.ExtensionLoadError

sealed class MangaLoadResult {
    class Success(val extension: MangaExtension.Installed) : MangaLoadResult()
    class Untrusted(val extension: MangaExtension.Untrusted) : MangaLoadResult()
    data class Error(val error: ExtensionLoadError) : MangaLoadResult()
}
