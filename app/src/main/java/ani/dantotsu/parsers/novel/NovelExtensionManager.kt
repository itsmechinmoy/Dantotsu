package ani.dantotsu.parsers.novel

import android.content.Context
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.Logger
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.extension.model.ExtensionLoadError
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine

/**
 * Novel sources are LNReader-style JS plugins (LNReader, NovelSourcery and compatible repos),
 * handled by [LnReaderExtensionManager].
 */
@Inject
@SingleIn(AppScope::class)
class NovelExtensionManager(private val context: Context) {

    val lnReaderManager = LnReaderExtensionManager(context)
    val tsundokuManager = TsundokuExtensionManager(context)

    val isInitialized: Boolean
        get() = true

    private val _failedExtensionsFlow = MutableStateFlow(emptyList<ExtensionLoadError>())
    val failedExtensionsFlow: StateFlow<List<ExtensionLoadError>> = _failedExtensionsFlow.asStateFlow()

    val allInstalledExtensionsFlow: Flow<List<NovelExtension>> =
        combine(lnReaderManager.installedPluginsFlow, tsundokuManager.installedFlow) { plugins, apks ->
            plugins.map<LnReaderInstalledPlugin, NovelExtension> { NovelExtension.JsPlugin(it) } +
                apks.map { NovelExtension.Tsundoku(it) }
        }

    suspend fun findAvailableExtensions() {
        try {
            val novelRepos = PrefManager.getVal<Set<String>>(PrefName.NovelExtensionRepos).toList()
            lnReaderManager.findAvailablePlugins(novelRepos)
            tsundokuManager.findAvailable(novelRepos)
        } catch (e: Exception) {
            Logger.log("NovelExtensionManager: Error finding LnReader plugins: ${e.message}")
        }
    }

    suspend fun findAvailableLnReaderPlugins(extraRepos: List<String> = emptyList()) =
        lnReaderManager.findAvailablePlugins(extraRepos)

    suspend fun installLnReaderPlugin(item: LnReaderPluginItem): Boolean =
        lnReaderManager.installPlugin(item)

    fun uninstallLnReaderPlugin(pluginId: String) =
        lnReaderManager.uninstallPlugin(pluginId)

    suspend fun updateLnReaderPlugin(pluginId: String): Boolean =
        lnReaderManager.updatePlugin(pluginId)
}
