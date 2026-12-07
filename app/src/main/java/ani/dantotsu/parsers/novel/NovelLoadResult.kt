package ani.dantotsu.parsers.novel

import eu.kanade.tachiyomi.extension.model.ExtensionLoadError

sealed class NovelLoadResult {
    data class Success(val extension: NovelExtension.Installed) : NovelLoadResult()
    data class Error(
        val error: Exception,
        val loadError: ExtensionLoadError? = null,
    ) : NovelLoadResult()
}