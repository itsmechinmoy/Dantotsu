package eu.kanade.tachiyomi.extension.anime

import android.content.Context
import android.graphics.drawable.Drawable
import ani.dantotsu.media.MediaType
import ani.dantotsu.parsers.ExtensionRepoMetaHelper
import ani.dantotsu.snackString
import ani.dantotsu.util.Logger
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.extension.InstallStep
import eu.kanade.tachiyomi.extension.anime.model.AnimeExtension
import eu.kanade.tachiyomi.extension.anime.model.AnimeLoadResult
import eu.kanade.tachiyomi.extension.model.ExtensionLoadError
import eu.kanade.tachiyomi.extension.model.withFailure
import eu.kanade.tachiyomi.extension.model.withoutPackage
import eu.kanade.tachiyomi.extension.anime.model.AvailableAnimeSources
import eu.kanade.tachiyomi.extension.anime.api.AnimeExtensionApi
import eu.kanade.tachiyomi.extension.util.ExtensionInstallReceiver
import eu.kanade.tachiyomi.extension.util.ExtensionInstaller
import eu.kanade.tachiyomi.extension.util.ExtensionLoader
import eu.kanade.tachiyomi.extension.util.RepoFetch
import eu.kanade.tachiyomi.extension.util.findListing
import eu.kanade.tachiyomi.extension.util.isOlderThan
import eu.kanade.tachiyomi.extension.util.isOrphanedIn
import eu.kanade.tachiyomi.extension.util.mergeSharedKeys
import eu.kanade.tachiyomi.util.preference.plusAssign
import eu.kanade.tachiyomi.util.system.getApplicationIcon
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import rx.Observable
import tachiyomi.core.util.lang.launchNow
import tachiyomi.core.util.lang.withUIContext
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import tachiyomi.domain.source.anime.model.AnimeSourceData
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.util.Locale

/**
 * The manager of anime extensions installed as another apk which extend the available sources. It handles
 * the retrieval of remotely available anime extensions as well as installing, updating and removing them.
 * To avoid malicious distribution, every anime extension must be signed and it will only be loaded if its
 * signature is trusted, otherwise the user will be prompted with a warning to trust it before being
 * loaded.
 *
 * @param context The application context.
 * @param preferences The application preferences.
 */
@Inject
@SingleIn(AppScope::class)
class AnimeExtensionManager(
    private val context: Context,
    private val preferences: SourcePreferences,
) {

    var isInitialized = false
        private set

    private val _isInitializedFlow = MutableStateFlow(false)
    val isInitializedFlow = _isInitializedFlow.asStateFlow()

    suspend fun awaitInitialized() {
        if (isInitialized) return
        _isInitializedFlow.first { it }
    }

    private val scope = CoroutineScope(Dispatchers.IO)

    /**
     * API where all the available anime extensions can be found.
     */
    private val api = AnimeExtensionApi()

    /**
     * The installer which installs, updates and uninstalls the anime extensions.
     */
    private val installer by lazy { ExtensionInstaller(context) }

    private val iconMap = mutableMapOf<String, Drawable>()

    private val _installedAnimeExtensionsFlow =
        MutableStateFlow(emptyList<AnimeExtension.Installed>())
    val installedExtensionsFlow = _installedAnimeExtensionsFlow.asStateFlow()

    private var subLanguagesEnabledOnFirstRun = preferences.enabledLanguages().isSet()

    fun getAppIconForSource(sourceId: Long): Drawable? {
        val extension = _installedAnimeExtensionsFlow.value
            .find { ext -> ext.sources.any { it.id == sourceId } } ?: return null
        iconMap[extension.pkgName]?.let { return it }
        val icon = extension.icon
            ?: context.getApplicationIcon(extension.pkgName)
            ?: return null
        iconMap[extension.pkgName] = icon
        return icon
    }

    private val _availableAnimeExtensionsFlow =
        MutableStateFlow(emptyList<AnimeExtension.Available>())
    val availableExtensionsFlow = _availableAnimeExtensionsFlow.asStateFlow()

    // Every repo's listings: the flow above leaves out the ones another repo has too
    @Volatile
    private var repoFetch = RepoFetch<AnimeExtension.Available>()

    private var availableAnimeExtensionsSourcesData: Map<Long, AnimeSourceData> = emptyMap()

    private fun setupAvailableAnimeExtensionsSourcesDataMap(animeextensions: List<AnimeExtension.Available>) {
        availableAnimeExtensionsSourcesData = animeextensions
            .flatMap { ext -> ext.sources.map { it.toAnimeSourceData() } }
            .associateBy { it.id }
    }

    fun getSourceData(id: Long) = availableAnimeExtensionsSourcesData[id]

    private val _untrustedAnimeExtensionsFlow =
        MutableStateFlow(emptyList<AnimeExtension.Untrusted>())
    val untrustedExtensionsFlow = _untrustedAnimeExtensionsFlow.asStateFlow()

    private val _failedAnimeExtensionsFlow =
        MutableStateFlow(emptyList<ExtensionLoadError>())
    val failedExtensionsFlow = _failedAnimeExtensionsFlow.asStateFlow()

    init {
        scope.launch {
            initAnimeExtensions()
            ExtensionInstallReceiver().setAnimeListener(InstallationListener()).register(context)
        }
    }

    /**
     * Loads and registers the installed animeextensions.
     */
    private fun initAnimeExtensions() {
        val animeextensions = ExtensionLoader.loadAnimeExtensions(context)

        _installedAnimeExtensionsFlow.value = animeextensions
            .filterIsInstance<AnimeLoadResult.Success>()
            .map { it.extension }

        _untrustedAnimeExtensionsFlow.value = animeextensions
            .filterIsInstance<AnimeLoadResult.Untrusted>()
            .map { it.extension }

        _failedAnimeExtensionsFlow.value = animeextensions
            .filterIsInstance<AnimeLoadResult.Error>()
            .map { it.error }

        isInitialized = true
        _isInitializedFlow.value = true
    }

    /**
     * Finds the available anime extensions in the [api] and updates [availableExtensions].
     */
    suspend fun findAvailableExtensions() {
        val fetch: RepoFetch<AnimeExtension.Available> = try {
            api.findAnimeExtensions()
        } catch (e: Exception) {
            Logger.log(e)
            withUIContext { snackString("Failed to get extensions list") }
            RepoFetch()
        }
        val extensions = fetch.listings

        enableAdditionalSubLanguages(extensions)

        repoFetch = fetch
        _availableAnimeExtensionsFlow.value = extensions.mergeSharedKeys()
        updatedInstalledAnimeExtensionsStatuses()
        setupAvailableAnimeExtensionsSourcesDataMap(extensions)
    }

    /**
     * Enables the additional sub-languages in the app first run. This addresses
     * the issue where users still need to enable some specific languages even when
     * the device language is inside that major group. As an example, if a user
     * has a zh device language, the app will also enable zh-Hans and zh-Hant.
     *
     * If the user have already changed the enabledLanguages preference value once,
     * the new languages will not be added to respect the user enabled choices.
     */
    private fun enableAdditionalSubLanguages(animeextensions: List<AnimeExtension.Available>) {
        if (subLanguagesEnabledOnFirstRun || animeextensions.isEmpty()) {
            return
        }

        // Use the source lang as some aren't present on the animeextension level.
        val availableLanguages = animeextensions
            .flatMap(AnimeExtension.Available::sources)
            .distinctBy(AvailableAnimeSources::lang)
            .map(AvailableAnimeSources::lang)

        val deviceLanguage = Locale.getDefault().language
        val defaultLanguages = preferences.enabledLanguages().defaultValue()
        val languagesToEnable = availableLanguages.filter {
            it != deviceLanguage && it.startsWith(deviceLanguage)
        }

        preferences.enabledLanguages().set(defaultLanguages + languagesToEnable)
        subLanguagesEnabledOnFirstRun = true
    }

    /**
     * Sets what the repos say about each installed extension: its update, repo and whether it is orphaned.
     */
    private fun updatedInstalledAnimeExtensionsStatuses() {
        if (repoFetch.listings.isEmpty()) {
            preferences.animeExtensionUpdatesCount().set(0)
            return
        }
        _installedAnimeExtensionsFlow.update { installed -> installed.map { it.withRepoStatus() } }
        updatePendingUpdatesCount()
    }

    /**
     * Returns an observable of the installation process for the given anime extension. It will complete
     * once the anime extension is installed or throws an error. The process will be canceled if
     * unsubscribed before its completion.
     *
     * @param extension The anime extension to be installed.
     */
    fun installExtension(extension: AnimeExtension.Available): Observable<InstallStep> {
        ani.dantotsu.parsers.ExtensionRepoMetaHelper.saveInstalledExtensionRepo(
            extension.pkgName,
            extension.repository,
            extension.repoName
        )
        return installer.downloadAndInstall(
            api.getAnimeApkUrl(extension), extension.pkgName,
            extension.name, MediaType.ANIME
        )
    }

    /**
     * Returns an observable of the installation process for the given anime extension. It will complete
     * once the anime extension is updated or throws an error. The process will be canceled if
     * unsubscribed before its completion.
     *
     * @param extension The anime extension to be updated.
     */
    fun updateExtension(extension: AnimeExtension.Installed): Observable<InstallStep> {
        val availableExt = extension.findListing(repoFetch.listings)
            ?: return Observable.empty()
        return installExtension(availableExt)
    }

    fun cancelInstallUpdateExtension(extension: AnimeExtension) {
        installer.cancelInstall(extension.pkgName)
    }

    /**
     * Sets to "installing" status of an anime extension installation.
     *
     * @param downloadId The id of the download.
     */
    fun setInstalling(downloadId: Long) {
        installer.updateInstallStep(downloadId, InstallStep.Installing)
    }

    fun updateInstallStep(downloadId: Long, step: InstallStep) {
        installer.updateInstallStep(downloadId, step)
    }

    /**
     * Uninstalls the anime extension that matches the given package name.
     *
     * @param pkgName The package name of the application to uninstall.
     */
    fun uninstallExtension(pkgName: String) {
        installer.uninstallApk(pkgName)
    }

    /**
     * Registers the given anime extension in this and the source managers.
     *
     * @param extension The anime extension to be registered.
     */
    private fun registerNewExtension(extension: AnimeExtension.Installed) {
        _failedAnimeExtensionsFlow.value = _failedAnimeExtensionsFlow.value.withoutPackage(extension.pkgName)
        _installedAnimeExtensionsFlow.value += extension
    }

    /**
     * Registers the given updated anime extension in this and the source managers previously removing
     * the outdated ones.
     *
     * @param extension The anime extension to be registered.
     */
    private fun registerUpdatedExtension(extension: AnimeExtension.Installed) {
        _failedAnimeExtensionsFlow.value = _failedAnimeExtensionsFlow.value.withoutPackage(extension.pkgName)
        val mutInstalledAnimeExtensions = _installedAnimeExtensionsFlow.value.toMutableList()
        val index = mutInstalledAnimeExtensions.indexOfFirst { it.pkgName == extension.pkgName }
        if (index != -1) {
            mutInstalledAnimeExtensions[index] = extension
        } else {
            mutInstalledAnimeExtensions.add(extension)
        }
        _installedAnimeExtensionsFlow.value = mutInstalledAnimeExtensions
    }

    /**
     * Unregisters the animeextension in this and the source managers given its package name. Note this
     * method is called for every uninstalled application in the system.
     *
     * @param pkgName The package name of the uninstalled application.
     */
    private fun unregisterAnimeExtension(pkgName: String) {
        val installedAnimeExtension =
            _installedAnimeExtensionsFlow.value.find { it.pkgName == pkgName }
        if (installedAnimeExtension != null) {
            _installedAnimeExtensionsFlow.value -= installedAnimeExtension
        }
        val untrustedAnimeExtension =
            _untrustedAnimeExtensionsFlow.value.find { it.pkgName == pkgName }
        if (untrustedAnimeExtension != null) {
            _untrustedAnimeExtensionsFlow.value -= untrustedAnimeExtension
        }
        _failedAnimeExtensionsFlow.value = _failedAnimeExtensionsFlow.value.withoutPackage(pkgName)
    }

    /**
     * Listener which receives events of the anime extensions being installed, updated or removed.
     */
    private inner class InstallationListener : ExtensionInstallReceiver.AnimeListener {

        override fun onExtensionInstalled(extension: AnimeExtension.Installed) {
            registerNewExtension(extension.withRepoStatus())
            updatePendingUpdatesCount()
        }

        override fun onExtensionUpdated(extension: AnimeExtension.Installed) {
            registerUpdatedExtension(extension.withRepoStatus())
            updatePendingUpdatesCount()
        }

        override fun onExtensionUntrusted(extension: AnimeExtension.Untrusted) {
            _untrustedAnimeExtensionsFlow.value += extension
        }

        override fun onExtensionLoadFailed(error: ExtensionLoadError) {
            _failedAnimeExtensionsFlow.value = _failedAnimeExtensionsFlow.value.withFailure(error)
        }

        override fun onPackageUninstalled(pkgName: String) {
            unregisterAnimeExtension(pkgName)
            updatePendingUpdatesCount()
        }
    }

    private fun AnimeExtension.Installed.withRepoStatus(): AnimeExtension.Installed {
        val fetch = repoFetch
        if (fetch.listings.isEmpty()) return this
        val listing = findListing(fetch.listings)
            ?: return copy(hasUpdate = false, isObsolete = isOrphanedIn(fetch))

        val repo = listing.repository to listing.repoName
        if (ExtensionRepoMetaHelper.getInstalledExtensionRepo(pkgName) != repo) {
            ExtensionRepoMetaHelper.saveInstalledExtensionRepo(pkgName, repo.first, repo.second)
        }
        return copy(
            hasUpdate = isOlderThan(listing),
            isObsolete = false,
            isUnofficial = false,
            repository = repo.first,
            repoName = repo.second,
        )
    }

    private fun updatePendingUpdatesCount() {
        preferences.animeExtensionUpdatesCount()
            .set(_installedAnimeExtensionsFlow.value.count { it.hasUpdate })
    }
}
