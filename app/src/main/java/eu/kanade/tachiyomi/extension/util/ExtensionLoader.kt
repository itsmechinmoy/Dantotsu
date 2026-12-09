package eu.kanade.tachiyomi.extension.util

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import ani.dantotsu.connections.crashlytics.CrashlyticsInterface
import ani.dantotsu.media.MediaType
import ani.dantotsu.parsers.NovelInterface
import ani.dantotsu.parsers.novel.NovelExtension
import ani.dantotsu.parsers.novel.NovelLoadResult
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.Logger
import dalvik.system.PathClassLoader
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.AnimeSource
import eu.kanade.tachiyomi.animesource.AnimeSourceFactory
import eu.kanade.tachiyomi.extension.anime.model.AnimeExtension
import eu.kanade.tachiyomi.extension.anime.model.AnimeLoadResult
import eu.kanade.tachiyomi.extension.manga.model.MangaExtension
import eu.kanade.tachiyomi.extension.manga.model.MangaLoadResult
import eu.kanade.tachiyomi.extension.model.ExtensionContentWarning
import eu.kanade.tachiyomi.extension.model.ExtensionLoadError
import eu.kanade.tachiyomi.extension.model.ExtensionLoadFailureReason
import eu.kanade.tachiyomi.extension.model.rootSummary
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.MangaSource
import eu.kanade.tachiyomi.source.SourceFactory
import eu.kanade.tachiyomi.util.lang.Hash
import android.content.pm.ApplicationInfo
import android.graphics.drawable.Drawable
import eu.kanade.tachiyomi.util.system.getApplicationIcon
import eu.kanade.tachiyomi.util.system.ChildFirstPathClassLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import ani.dantotsu.core.metro.GraphProvider
import ani.dantotsu.di.AppGraph
import java.util.Locale
import java.io.File

/**
 * Class that handles the loading of the extensions. Supports two kinds of extensions:
 *
 * 1. Shared extension: This extension is installed to the system with package
 * installer, so other variants of Tachiyomi and its forks can also use this extension.
 *
 * 2. Private extension: This extension is put inside private data directory of the
 * running app, so this extension can only be used by the running app and not shared
 * with other apps.
 *
 * When both kinds of extensions are installed with a same package name, shared
 * extension will be used unless the version codes are different. In that case the
 * one with higher version code will be used.
 */
internal object ExtensionLoader {

    private fun isNsfwAllowed(context: Context): Boolean {
        val prefAllowed = PrefManager.getVal(PrefName.NSFWExtension, true)
        if (!prefAllowed) return false
        return try {
            val app = context.applicationContext
            if (app is GraphProvider<*>) {
                (app.graph as? AppGraph)?.let {
                    return it.sourcePreferences.showNsfwSource().get()
                }
            }
            Injekt.get<SourcePreferences>().showNsfwSource().get()
        } catch (_: Throwable) {
            true
        }
    }

    private const val ANIME_PACKAGE = "tachiyomi.animeextension"
    private const val MANGA_PACKAGE = "tachiyomi.extension"

    private const val XX_METADATA_SOURCE_CLASS = ".class"
    private const val XX_METADATA_SOURCE_FACTORY = ".factory"
    private const val XX_METADATA_NSFW = "n.nsfw"
    private const val XX_METADATA_HAS_README = ".hasReadme"
    private const val XX_METADATA_HAS_CHANGELOG = ".hasChangelog"
    const val ANIME_LIB_VERSION_MIN = 14
    const val ANIME_LIB_VERSION_MAX = 17

    const val MANGA_LIB_VERSION_MIN = 1.2
    const val MANGA_LIB_VERSION_MAX = 2.0

    val PACKAGE_FLAGS = run {
        var flags = PackageManager.GET_CONFIGURATIONS or
                PackageManager.GET_META_DATA or
                @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            flags = flags or PackageManager.GET_SIGNING_CERTIFICATES
        }
        flags
    }

    fun getPackageArchiveInfoSafe(pkgManager: PackageManager, apkPath: String): PackageInfo? {
        return try {
            pkgManager.getPackageArchiveInfo(apkPath, PACKAGE_FLAGS)
        } catch (e: Exception) {
            null
        } ?: try {
            pkgManager.getPackageArchiveInfo(
                apkPath,
                PackageManager.GET_META_DATA or PackageManager.GET_CONFIGURATIONS or PackageManager.GET_RECEIVERS or PackageManager.GET_ACTIVITIES
            )
        } catch (e: Exception) {
            null
        }
    }

    private const val PRIVATE_EXTENSION_EXTENSION = "ext"

    private fun getPrivateExtensionDir(context: Context) = File(context.filesDir, "exts")

    private fun File.copyAndSetReadOnlyTo(target: File): File {
        if (!this.exists()) {
            throw NoSuchFileException(file = this, reason = "The source file doesn't exist.")
        }
        if (target.exists()) {
            if (!target.delete()) {
                throw FileAlreadyExistsException(
                    file = this,
                    other = target,
                    reason = "Tried to overwrite the destination, but failed to delete it.",
                )
            }
        }
        target.parentFile?.mkdirs()
        this.inputStream().use { input ->
            target.outputStream().use { output ->
                target.setReadOnly()
                input.copyTo(output)
            }
        }
        return target
    }

    fun installPrivateExtensionFile(context: Context, file: File, type: MediaType): Boolean {
        val extension = getPackageArchiveInfoSafe(context.packageManager, file.absolutePath)
            ?.takeIf { isPackageAnExtension(type, it) } ?: return false
        val currentExtension = getExtensionPackageInfoFromPkgName(context, extension.packageName, type)

        if (currentExtension != null) {
            if (PackageInfoCompat.getLongVersionCode(extension) <
                PackageInfoCompat.getLongVersionCode(currentExtension)
            ) {
                Logger.log("Installed extension version is higher. Downgrading is not allowed.")
                return false
            }

            val extensionSignatures = getSignatures(extension)
            if (extensionSignatures.isNullOrEmpty()) {
                Logger.log("Extension to be installed is not signed.")
                return false
            }

            val currentSignatures = getSignatures(currentExtension)
            if (currentSignatures.isNullOrEmpty() || !extensionSignatures.containsAll(currentSignatures)) {
                Logger.log("Installed extension signature does not match.")
                return false
            }
        }

        val target = File(getPrivateExtensionDir(context), "${extension.packageName}.$PRIVATE_EXTENSION_EXTENSION")
        return try {
            target.delete()
            file.copyAndSetReadOnlyTo(target)
            if (currentExtension != null) {
                ExtensionInstallReceiver.notifyReplaced(context, extension.packageName)
            } else {
                ExtensionInstallReceiver.notifyAdded(context, extension.packageName)
            }
            true
        } catch (e: Exception) {
            Logger.log("Failed to install private extension: $e")
            false
        }
    }

    fun uninstallPrivateExtension(context: Context, pkgName: String) {
        val file = File(getPrivateExtensionDir(context), "$pkgName.$PRIVATE_EXTENSION_EXTENSION")
        if (file.exists()) {
            file.delete()
        }
    }

    private fun selectExtensionPackage(shared: ExtensionInfo?, private: ExtensionInfo?): ExtensionInfo? {
        if (shared == null) return private
        if (private == null) return shared

        return if (PackageInfoCompat.getLongVersionCode(shared.packageInfo) >=
            PackageInfoCompat.getLongVersionCode(private.packageInfo)
        ) {
            shared
        } else {
            private
        }
    }

    private fun getSignatures(pkgInfo: PackageInfo): List<String>? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = pkgInfo.signingInfo ?: return null
            if (signingInfo.hasMultipleSigners()) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo.signingCertificateHistory
            }
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.signatures
        }
            ?.map { Hash.sha256(it.toByteArray()) }
            ?.toList()
    }

    private fun ApplicationInfo.fixBasePaths(apkPath: String) {
        if (sourceDir == null) {
            sourceDir = apkPath
        }
        if (publicSourceDir == null) {
            publicSourceDir = apkPath
        }
    }

    private fun getExtensionInfoFromPkgName(context: Context, pkgName: String, type: MediaType): ExtensionInfo? {
        val privateExtensionFile = File(getPrivateExtensionDir(context), "$pkgName.$PRIVATE_EXTENSION_EXTENSION")
        val privatePkg = if (privateExtensionFile.isFile) {
            getPackageArchiveInfoSafe(context.packageManager, privateExtensionFile.absolutePath)
                ?.takeIf { isPackageAnExtension(type, it) }
                ?.let {
                    it.applicationInfo?.fixBasePaths(privateExtensionFile.absolutePath)
                    ExtensionInfo(
                        packageInfo = it,
                        isShared = false,
                    )
                }
        } else {
            null
        }

        val sharedPkg = try {
            context.packageManager.getPackageInfo(pkgName, PACKAGE_FLAGS)
                .takeIf { isPackageAnExtension(type, it) }
                ?.let {
                    ExtensionInfo(
                        packageInfo = it,
                        isShared = true,
                    )
                }
        } catch (error: PackageManager.NameNotFoundException) {
            null
        }

        return selectExtensionPackage(sharedPkg, privatePkg)
    }

    fun getExtensionPackageInfoFromPkgName(context: Context, pkgName: String, type: MediaType): PackageInfo? {
        return getExtensionInfoFromPkgName(context, pkgName, type)?.packageInfo
    }

    /**
     * Return a list of all the installed extensions initialized concurrently.
     *
     * @param context The application context.
     */
    fun loadAnimeExtensions(context: Context): List<AnimeLoadResult> {
        val pkgManager = context.packageManager

        val installedPkgs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pkgManager.getInstalledPackages(PackageManager.PackageInfoFlags.of(PACKAGE_FLAGS.toLong()))
        } else {
            pkgManager.getInstalledPackages(PACKAGE_FLAGS)
        }

        val sharedExtPkgs = installedPkgs
            .asSequence()
            .filter { isPackageAnExtension(MediaType.ANIME, it) }
            .map { ExtensionInfo(packageInfo = it, isShared = true) }

        val privateExtPkgs = getPrivateExtensionDir(context)
            .listFiles()
            ?.asSequence()
            ?.filter { it.isFile && it.extension == PRIVATE_EXTENSION_EXTENSION }
            ?.mapNotNull {
                if (it.canWrite()) {
                    it.setReadOnly()
                }
                val path = it.absolutePath
                getPackageArchiveInfoSafe(pkgManager, path)
                    ?.apply { applicationInfo?.fixBasePaths(path) }
            }
            ?.filter { isPackageAnExtension(MediaType.ANIME, it) }
            ?.map { ExtensionInfo(packageInfo = it, isShared = false) }
            ?: emptySequence()

        @Suppress("UnnecessaryParentheses") // Required for operator precedence before .distinctBy
        val extPkgs = (sharedExtPkgs + privateExtPkgs)
            .distinctBy { it.packageInfo.packageName }
            .mapNotNull { sharedPkg ->
                val privatePkg = privateExtPkgs
                    .singleOrNull { it.packageInfo.packageName == sharedPkg.packageInfo.packageName }
                selectExtensionPackage(sharedPkg, privatePkg)
            }
            .toList()

        if (extPkgs.isEmpty()) return emptyList()

        // Load each extension concurrently and wait for completion
        return runBlocking(Dispatchers.IO) {
            val deferred = extPkgs.map {
                async { loadAnimeExtension(context, it) }
            }
            deferred.map { it.await() }
        }
    }

    fun loadMangaExtensions(context: Context): List<MangaLoadResult> {
        val pkgManager = context.packageManager

        val installedPkgs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pkgManager.getInstalledPackages(PackageManager.PackageInfoFlags.of(PACKAGE_FLAGS.toLong()))
        } else {
            pkgManager.getInstalledPackages(PACKAGE_FLAGS)
        }

        val sharedExtPkgs = installedPkgs
            .asSequence()
            .filter { isPackageAnExtension(MediaType.MANGA, it) }
            .map { ExtensionInfo(packageInfo = it, isShared = true) }

        val privateExtPkgs = getPrivateExtensionDir(context)
            .listFiles()
            ?.asSequence()
            ?.filter { it.isFile && it.extension == PRIVATE_EXTENSION_EXTENSION }
            ?.mapNotNull {
                if (it.canWrite()) {
                    it.setReadOnly()
                }
                val path = it.absolutePath
                getPackageArchiveInfoSafe(pkgManager, path)
                    ?.apply { applicationInfo?.fixBasePaths(path) }
            }
            ?.filter { isPackageAnExtension(MediaType.MANGA, it) }
            ?.map { ExtensionInfo(packageInfo = it, isShared = false) }
            ?: emptySequence()

        @Suppress("UnnecessaryParentheses") // Required for operator precedence before .distinctBy
        val extPkgs = (sharedExtPkgs + privateExtPkgs)
            .distinctBy { it.packageInfo.packageName }
            .mapNotNull { sharedPkg ->
                val privatePkg = privateExtPkgs
                    .singleOrNull { it.packageInfo.packageName == sharedPkg.packageInfo.packageName }
                selectExtensionPackage(sharedPkg, privatePkg)
            }
            .toList()

        if (extPkgs.isEmpty()) return emptyList()

        // Load each extension concurrently and wait for completion
        return runBlocking(Dispatchers.IO) {
            val deferred = extPkgs.map {
                async { loadMangaExtension(context, it) }
            }
            deferred.map { it.await() }
        }
    }

    fun loadNovelExtensions(context: Context): List<NovelLoadResult> {
        val pkgManager = context.packageManager

        val installedPkgs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pkgManager.getInstalledPackages(PackageManager.PackageInfoFlags.of(PACKAGE_FLAGS.toLong()))
        } else {
            pkgManager.getInstalledPackages(PACKAGE_FLAGS)
        }

        val sharedExtPkgs = installedPkgs
            .asSequence()
            .filter { isPackageAnExtension(MediaType.NOVEL, it) }
            .map { ExtensionInfo(packageInfo = it, isShared = true) }

        val privateExtPkgs = getPrivateExtensionDir(context)
            .listFiles()
            ?.asSequence()
            ?.filter { it.isFile && it.extension == PRIVATE_EXTENSION_EXTENSION }
            ?.mapNotNull {
                if (it.canWrite()) {
                    it.setReadOnly()
                }
                val path = it.absolutePath
                getPackageArchiveInfoSafe(pkgManager, path)
                    ?.apply { applicationInfo?.fixBasePaths(path) }
            }
            ?.filter { isPackageAnExtension(MediaType.NOVEL, it) }
            ?.map { ExtensionInfo(packageInfo = it, isShared = false) }
            ?: emptySequence()

        @Suppress("UnnecessaryParentheses") // Required for operator precedence before .distinctBy
        val extPkgs = (sharedExtPkgs + privateExtPkgs)
            .distinctBy { it.packageInfo.packageName }
            .mapNotNull { sharedPkg ->
                val privatePkg = privateExtPkgs
                    .singleOrNull { it.packageInfo.packageName == sharedPkg.packageInfo.packageName }
                selectExtensionPackage(sharedPkg, privatePkg)
            }
            .toList()

        if (extPkgs.isEmpty()) return emptyList()

        // Load each extension concurrently and wait for completion
        return runBlocking(Dispatchers.IO) {
            val deferred = extPkgs.map {
                async { loadNovelExtension(context, it) }
            }
            deferred.map { it.await() }
        }
    }

    /**
     * Attempts to load an extension from the given package name. It checks if the extension
     * contains the required feature flag before trying to load it.
     */
    fun loadAnimeExtensionFromPkgName(context: Context, pkgName: String): AnimeLoadResult {
        val extensionInfo = getExtensionInfoFromPkgName(context, pkgName, MediaType.ANIME)
            ?: return AnimeLoadResult.Error(
                recordLoadFailure(
                    name = pkgName,
                    pkgName = pkgName,
                    versionName = "",
                    mediaTypeLabel = "Anime",
                    reason = ExtensionLoadFailureReason.MALFORMED,
                    message = "Package $pkgName does not expose anime extension metadata",
                )
            )
        return loadAnimeExtension(context, extensionInfo)
    }

    fun loadMangaExtensionFromPkgName(context: Context, pkgName: String): MangaLoadResult {
        val extensionInfo = getExtensionInfoFromPkgName(context, pkgName, MediaType.MANGA)
            ?: return MangaLoadResult.Error(
                recordLoadFailure(
                    name = pkgName,
                    pkgName = pkgName,
                    versionName = "",
                    mediaTypeLabel = "Manga",
                    reason = ExtensionLoadFailureReason.MALFORMED,
                    message = "Package $pkgName does not expose manga extension metadata",
                )
            )
        return loadMangaExtension(context, extensionInfo)
    }

    fun loadNovelExtensionFromPkgName(context: Context, pkgName: String): NovelLoadResult {
        val extensionInfo = getExtensionInfoFromPkgName(context, pkgName, MediaType.NOVEL)
            ?: return NovelLoadResult.Error(
                Exception("Extension info not found for $pkgName"),
                recordLoadFailure(
                    name = pkgName,
                    pkgName = pkgName,
                    versionName = "",
                    mediaTypeLabel = "Novel",
                    reason = ExtensionLoadFailureReason.MALFORMED,
                    message = "Package $pkgName does not expose novel extension metadata",
                )
            )
        return loadNovelExtension(context, extensionInfo)
    }

    private fun recordLoadFailure(
        name: String,
        pkgName: String,
        versionName: String,
        mediaTypeLabel: String,
        reason: ExtensionLoadFailureReason,
        message: String,
        libVersion: Double? = null,
        throwable: Throwable? = null,
    ): ExtensionLoadError {
        val stack = throwable?.stackTraceToString()
        val detail = "$mediaTypeLabel extension failed [$name / $pkgName v$versionName]: ${reason.label} - $message"
        if (throwable != null) {
            Logger.log("$detail\n$stack")
            try { Injekt.get<CrashlyticsInterface>().logException(throwable) } catch (_: Throwable) {}
        } else {
            Logger.log(detail)
        }
        return ExtensionLoadError(
            name = name,
            pkgName = pkgName,
            versionName = versionName,
            libVersion = libVersion,
            reason = reason,
            message = message,
            stackTrace = stack,
            mediaTypeLabel = mediaTypeLabel,
        )
    }

    /**
     * Returns the icon of an extension. A shared extension loads its icon from the system.
     * A private extension is not installed, so its icon is read from the APK file.
     */
    private fun loadExtensionIcon(context: Context, appInfo: ApplicationInfo): Drawable? {
        context.getApplicationIcon(appInfo.packageName)?.let { return it }
        return try {
            context.packageManager.getApplicationIcon(appInfo)
        } catch (e: Throwable) {
            Logger.log("Failed to load icon of ${appInfo.packageName}: $e")
            null
        }
    }

    /**
     * Loads an extension given its package name.
     *
     * @param context The application context.
     */
    private fun loadAnimeExtension(
        context: Context,
        extensionInfo: ExtensionInfo
    ): AnimeLoadResult {
        val pkgInfo = extensionInfo.packageInfo
        val pkgName = pkgInfo.packageName
        val pkgManager = context.packageManager

        val appInfo = try {
            pkgManager.getApplicationInfo(pkgName, PackageManager.GET_META_DATA)
        } catch (_: Exception) {
            pkgInfo.applicationInfo
        } ?: return AnimeLoadResult.Error(
            recordLoadFailure(
                name = pkgName,
                pkgName = pkgName,
                versionName = pkgInfo.versionName.orEmpty(),
                mediaTypeLabel = "Anime",
                reason = ExtensionLoadFailureReason.MALFORMED,
                message = "Missing ApplicationInfo for package $pkgName",
            )
        )

        if (!extensionInfo.isShared) {
            val privateFile = File(getPrivateExtensionDir(context), "$pkgName.$PRIVATE_EXTENSION_EXTENSION")
            appInfo.fixBasePaths(privateFile.absolutePath)
        }

        val extName = resolveAnimeExtensionName(appInfo, pkgManager)
        val versionName = pkgInfo.versionName
        val versionCode = PackageInfoCompat.getLongVersionCode(pkgInfo)

        fun fail(
            reason: ExtensionLoadFailureReason,
            message: String,
            libVersion: Double? = null,
            throwable: Throwable? = null,
        ) = AnimeLoadResult.Error(
            recordLoadFailure(extName, pkgName, versionName.orEmpty(), "Anime", reason, message, libVersion, throwable)
        )

        if (versionName.isNullOrEmpty()) {
            return fail(ExtensionLoadFailureReason.MALFORMED, "Missing versionName for extension $extName")
        }

        val libVersion = validateAnimeLibVersion(appInfo, versionName) ?: return fail(
            ExtensionLoadFailureReason.UNSUPPORTED_LIB_VERSION,
            "Supported anime lib versions are $ANIME_LIB_VERSION_MIN..$ANIME_LIB_VERSION_MAX",
        )

        val contentWarning = resolveExtensionContentWarning(
            appInfo = appInfo,
            warningKeys = listOf("aniyomix.contentWarning", "tachiyomix.contentWarning"),
            legacyNsfwKey = "$ANIME_PACKAGE$XX_METADATA_NSFW"
        )
        val isNsfw = contentWarning.isRestricted
        if (!isNsfwAllowed(context) && isNsfw) {
            return fail(
                ExtensionLoadFailureReason.NSFW_RESTRICTED,
                "Extension is marked ${contentWarning.name} and NSFW extensions are disabled",
                libVersion,
            )
        }

        val hasReadme = appInfo.metaData?.getInt("$ANIME_PACKAGE$XX_METADATA_HAS_README", 0) == 1
        val hasChangelog =
            appInfo.metaData?.getInt("$ANIME_PACKAGE$XX_METADATA_HAS_CHANGELOG", 0) == 1

        val classLoader = try {
            ChildFirstPathClassLoader(appInfo.sourceDir, null, context.classLoader)
        } catch (e: Throwable) {
            return fail(ExtensionLoadFailureReason.FAILED, "ClassLoader error: ${e.rootSummary()}", libVersion, e)
        }

        val sourcesString = getAnimeSourcesString(appInfo) ?: return fail(
            ExtensionLoadFailureReason.MALFORMED,
            "Missing source class metadata in AndroidManifest",
            libVersion,
        )
        val sources = try {
            loadAnimeSources(context, appInfo, classLoader, pkgName, sourcesString)
        } catch (e: Throwable) {
            return fail(ExtensionLoadFailureReason.FAILED, e.rootSummary(), libVersion, e)
        }

        val lang = resolveAnimeLanguage(sources)

        val savedRepo = ani.dantotsu.parsers.ExtensionRepoMetaHelper.getInstalledExtensionRepo(pkgName)
        val extension = AnimeExtension.Installed(
            name = extName,
            pkgName = pkgName,
            versionName = versionName,
            versionCode = versionCode,
            libVersion = libVersion,
            lang = lang,
            isNsfw = isNsfw,
            contentWarning = contentWarning,
            hasReadme = hasReadme,
            hasChangelog = hasChangelog,
            sources = sources,
            pkgFactory = appInfo.metaData?.getString("$ANIME_PACKAGE$XX_METADATA_SOURCE_FACTORY"),
            isUnofficial = true,
            icon = loadExtensionIcon(context, appInfo),
            repository = savedRepo?.first,
            repoName = savedRepo?.second,
        )
        return AnimeLoadResult.Success(extension)
    }

    private fun resolveAnimeExtensionName(appInfo: ApplicationInfo, pkgManager: PackageManager): String {
        return appInfo.metaData?.getString("aniyomix.name")
            ?: pkgManager.getApplicationLabel(appInfo).toString().substringAfter("Aniyomi: ")
    }

    private fun resolveExtensionContentWarning(
        appInfo: ApplicationInfo,
        warningKeys: List<String>,
        legacyNsfwKey: String
    ): ExtensionContentWarning {
        val meta = appInfo.metaData ?: return ExtensionContentWarning.SAFE
        val warningKey = warningKeys.firstOrNull { meta.containsKey(it) }
        if (warningKey != null) {
            return when (meta.getInt(warningKey, 0)) {
                1 -> ExtensionContentWarning.MIXED
                2 -> ExtensionContentWarning.NSFW
                else -> ExtensionContentWarning.SAFE
            }
        }
        return if (meta.getInt(legacyNsfwKey, 0) == 1) {
            ExtensionContentWarning.NSFW
        } else {
            ExtensionContentWarning.SAFE
        }
    }

    private fun validateAnimeLibVersion(appInfo: ApplicationInfo, versionName: String): Double? {
        val rawLib = appInfo.metaData?.get("aniyomix.extensionLib")
            ?: appInfo.metaData?.get("tachiyomix.extensionLib")
            ?: appInfo.metaData?.get("tachiyomi.animeextensionLib")
            ?: appInfo.metaData?.get("aniyomi.animeextensionLib")
        val libVersion = when (rawLib) {
            is Number -> rawLib.toDouble().takeUnless { it == 0.0 }
            is String -> rawLib.toDoubleOrNull()
            else -> null
        } ?: parseAnimeVersionFallback(versionName)
        val majorLibVersion = libVersion?.toInt()
        if (libVersion == null || majorLibVersion == null || majorLibVersion < ANIME_LIB_VERSION_MIN || majorLibVersion > ANIME_LIB_VERSION_MAX) {
            Logger.log(
                "Lib version is $libVersion, while only versions " +
                        "$ANIME_LIB_VERSION_MIN to $ANIME_LIB_VERSION_MAX are allowed"
            )
            return null
        }
        return libVersion
    }

    private fun parseAnimeVersionFallback(versionName: String): Double? {
        val parts = versionName.split('.')
        val major = parts[0].toDoubleOrNull()
        return if (major != null && major >= 10.0) {
            major
        } else if (parts.size >= 2) {
            "${parts[0]}.${parts[1]}".toDoubleOrNull()
        } else {
            versionName.toDoubleOrNull()
        }
    }

    private fun getAnimeSourcesString(appInfo: ApplicationInfo): String? {
        return appInfo.metaData?.getString("$ANIME_PACKAGE$XX_METADATA_SOURCE_CLASS")
            ?: appInfo.metaData?.getString("tachiyomi.animeextension$XX_METADATA_SOURCE_CLASS")
            ?: appInfo.metaData?.getString("tachiyomix.animeextension$XX_METADATA_SOURCE_CLASS")
            ?: appInfo.metaData?.getString("aniyomi.animeextension$XX_METADATA_SOURCE_CLASS")
            ?: appInfo.metaData?.getString("aniyomix.animeextension$XX_METADATA_SOURCE_CLASS")
            ?: appInfo.metaData?.getString("tachiyomi.animeextension.class")
            ?: appInfo.metaData?.getString("tachiyomix.animeextension.class")
            ?: appInfo.metaData?.getString("aniyomi.animeextension.class")
            ?: appInfo.metaData?.get("$ANIME_PACKAGE$XX_METADATA_SOURCE_CLASS")?.toString()
            ?: appInfo.metaData?.get("tachiyomi.animeextension.class")?.toString()
            ?: appInfo.metaData?.get("tachiyomix.animeextension.class")?.toString()
            ?: appInfo.metaData?.get("aniyomi.animeextension.class")?.toString()
    }

    private fun loadAnimeSources(
        context: Context,
        appInfo: ApplicationInfo,
        classLoader: ClassLoader,
        pkgName: String,
        sourcesString: String
    ): List<AnimeSource> {
        val sources = mutableListOf<AnimeSource>()
        val classNames = sourcesString.split(";").map {
            val sourceClass = it.trim()
            if (sourceClass.startsWith(".")) pkgName + sourceClass else sourceClass
        }
        for (className in classNames) {
            sources.addAll(tryInstantiateAnimeSource(context, appInfo, classLoader, className))
        }
        return sources
    }

    private fun tryInstantiateAnimeSource(
        context: Context,
        appInfo: ApplicationInfo,
        classLoader: ClassLoader,
        className: String
    ): List<AnimeSource> {
        return try {
            instantiateAnimeSourceFromClassLoader(className, classLoader)
        } catch (_: LinkageError) {
            val fallbackClassLoader = dalvik.system.PathClassLoader(appInfo.sourceDir, null, context.classLoader)
            instantiateAnimeSourceFromClassLoader(className, fallbackClassLoader)
        }
    }

    private fun instantiateAnimeSourceFromClassLoader(className: String, classLoader: ClassLoader): List<AnimeSource> {
        return when (val obj = Class.forName(className, false, classLoader).getDeclaredConstructor().newInstance()) {
            is AnimeSource -> listOf(obj)
            is AnimeSourceFactory -> obj.createSources()
            else -> throw Exception("Unknown source class type! ${obj.javaClass}")
        }
    }

    private fun resolveAnimeLanguage(sources: List<AnimeSource>): String {
        val langs = sources.filterIsInstance<AnimeCatalogueSource>()
            .map { it.lang }
            .toSet()
        return when (langs.size) {
            0 -> ""
            1 -> langs.first()
            else -> "all"
        }
    }

    private fun loadMangaExtension(
        context: Context,
        extensionInfo: ExtensionInfo
    ): MangaLoadResult {
        val pkgInfo = extensionInfo.packageInfo
        val pkgName = pkgInfo.packageName
        val pkgManager = context.packageManager

        val appInfo = pkgInfo.applicationInfo ?: return MangaLoadResult.Error(
            recordLoadFailure(
                name = pkgName,
                pkgName = pkgName,
                versionName = pkgInfo.versionName.orEmpty(),
                mediaTypeLabel = "Manga",
                reason = ExtensionLoadFailureReason.MALFORMED,
                message = "Missing ApplicationInfo for package $pkgName",
            )
        )

        if (!extensionInfo.isShared) {
            val privateFile = File(getPrivateExtensionDir(context), "$pkgName.$PRIVATE_EXTENSION_EXTENSION")
            appInfo.fixBasePaths(privateFile.absolutePath)
        }

        val extName =
            pkgManager.getApplicationLabel(appInfo).toString().substringAfter("Tachiyomi: ")
        val versionName = pkgInfo.versionName
        val versionCode = PackageInfoCompat.getLongVersionCode(pkgInfo)

        fun fail(
            reason: ExtensionLoadFailureReason,
            message: String,
            libVersion: Double? = null,
            throwable: Throwable? = null,
        ) = MangaLoadResult.Error(
            recordLoadFailure(extName, pkgName, versionName.orEmpty(), "Manga", reason, message, libVersion, throwable)
        )

        if (versionName.isNullOrEmpty()) {
            return fail(ExtensionLoadFailureReason.MALFORMED, "Missing versionName for extension $extName")
        }

        val libVersion = validateMangaLibVersion(appInfo, versionName) ?: return fail(
            ExtensionLoadFailureReason.UNSUPPORTED_LIB_VERSION,
            "Supported manga lib versions are $MANGA_LIB_VERSION_MIN..$MANGA_LIB_VERSION_MAX",
        )

        val loadNsfwSource = isNsfwAllowed(context)
        val contentWarning = resolveExtensionContentWarning(
            appInfo = appInfo,
            warningKeys = listOf("tachiyomix.contentWarning", "mihon.contentWarning"),
            legacyNsfwKey = "$MANGA_PACKAGE$XX_METADATA_NSFW"
        )
        val isNsfw = contentWarning.isRestricted
        if (!loadNsfwSource && isNsfw) {
            return fail(
                ExtensionLoadFailureReason.NSFW_RESTRICTED,
                "Extension is marked ${contentWarning.name} and NSFW extensions are disabled",
                libVersion,
            )
        }

        val hasReadme = appInfo.metaData?.getInt("$MANGA_PACKAGE$XX_METADATA_HAS_README", 0) == 1
        val hasChangelog =
            appInfo.metaData?.getInt("$MANGA_PACKAGE$XX_METADATA_HAS_CHANGELOG", 0) == 1

        val classLoader = try {
            ChildFirstPathClassLoader(appInfo.sourceDir, null, context.classLoader)
        } catch (e: Throwable) {
            return fail(ExtensionLoadFailureReason.FAILED, "ClassLoader error: ${e.rootSummary()}", libVersion, e)
        }

        val sourcesClassString = getMangaSourcesString(appInfo) ?: return fail(
            ExtensionLoadFailureReason.MALFORMED,
            "Missing source class metadata in AndroidManifest",
            libVersion,
        )
        val sources = try {
            loadMangaSources(context, appInfo, classLoader, pkgName, sourcesClassString)
        } catch (e: Throwable) {
            return fail(ExtensionLoadFailureReason.FAILED, e.rootSummary(), libVersion, e)
        }

        val lang = resolveMangaLanguage(sources)

        val savedRepo = ani.dantotsu.parsers.ExtensionRepoMetaHelper.getInstalledExtensionRepo(pkgName)
        val extension = MangaExtension.Installed(
            name = extName,
            pkgName = pkgName,
            versionName = versionName,
            versionCode = versionCode,
            libVersion = libVersion,
            lang = lang,
            isNsfw = isNsfw,
            contentWarning = contentWarning,
            hasReadme = hasReadme,
            hasChangelog = hasChangelog,
            sources = sources,
            pkgFactory = appInfo.metaData?.getString("$MANGA_PACKAGE$XX_METADATA_SOURCE_FACTORY"),
            isUnofficial = true,
            icon = loadExtensionIcon(context, appInfo),
            repository = savedRepo?.first,
            repoName = savedRepo?.second,
        )
        return MangaLoadResult.Success(extension)
    }

    private fun validateMangaLibVersion(appInfo: ApplicationInfo, versionName: String): Double? {
        val rawLib = appInfo.metaData?.get("tachiyomix.extensionLib")
            ?: appInfo.metaData?.get("tachiyomi.extensionLib")
            ?: appInfo.metaData?.get("mihon.extensionLib")
        val libVersion = when (rawLib) {
            is Number -> rawLib.toDouble().takeUnless { it == 0.0 }
            is String -> rawLib.toDoubleOrNull()
            else -> null
        } ?: run {
            val parts = versionName.split('.')
            if (parts.size >= 2) "${parts[0]}.${parts[1]}".toDoubleOrNull() else versionName.toDoubleOrNull()
        }
        if (libVersion == null || libVersion < MANGA_LIB_VERSION_MIN || libVersion > MANGA_LIB_VERSION_MAX + 0.09) {
            Logger.log(
                "Lib version is $libVersion, while only versions " +
                        "$MANGA_LIB_VERSION_MIN to $MANGA_LIB_VERSION_MAX are allowed"
            )
            return null
        }
        return libVersion
    }

    private fun getMangaSourcesString(appInfo: ApplicationInfo): String? {
        return appInfo.metaData?.getString("$MANGA_PACKAGE$XX_METADATA_SOURCE_CLASS")
            ?: appInfo.metaData?.getString("tachiyomi.extension.class")
            ?: appInfo.metaData?.getString("tachiyomix.extension.class")
            ?: appInfo.metaData?.get("$MANGA_PACKAGE$XX_METADATA_SOURCE_CLASS")?.toString()
    }

    private fun loadMangaSources(
        context: Context,
        appInfo: ApplicationInfo,
        classLoader: ClassLoader,
        pkgName: String,
        sourcesClassString: String
    ): List<MangaSource> {
        val sources = mutableListOf<MangaSource>()
        val classNames = sourcesClassString
            .split(";")
            .map {
                val sourceClass = it.trim()
                if (sourceClass.startsWith(".")) {
                    pkgName + sourceClass
                } else {
                    sourceClass
                }
            }
        for (className in classNames) {
            sources.addAll(tryInstantiateMangaSource(context, appInfo, classLoader, className))
        }
        return sources
    }

    private fun tryInstantiateMangaSource(
        context: Context,
        appInfo: ApplicationInfo,
        classLoader: ClassLoader,
        className: String
    ): List<MangaSource> {
        return try {
            instantiateMangaSourceFromClassLoader(className, classLoader)
        } catch (_: LinkageError) {
            val fallbackClassLoader = dalvik.system.PathClassLoader(appInfo.sourceDir, null, context.classLoader)
            instantiateMangaSourceFromClassLoader(className, fallbackClassLoader)
        }
    }

    private fun instantiateMangaSourceFromClassLoader(className: String, classLoader: ClassLoader): List<MangaSource> {
        return when (val obj = Class.forName(className, false, classLoader)
            .getDeclaredConstructor().newInstance()) {
            is MangaSource -> listOf(obj)
            is SourceFactory -> obj.createSources()
            else -> throw Exception("Unknown source class type! ${obj.javaClass}")
        }
    }

    private fun resolveMangaLanguage(sources: List<MangaSource>): String {
        val langs = sources.filterIsInstance<CatalogueSource>()
            .map { it.lang }
            .toSet()
        return when (langs.size) {
            0 -> ""
            1 -> langs.first()
            else -> "all"
        }
    }

    private fun loadNovelExtension(
        context: Context,
        extensionInfo: ExtensionInfo
    ): NovelLoadResult {
        val pkgInfo = extensionInfo.packageInfo
        val pkgName = pkgInfo.packageName
        val pkgManager = context.packageManager

        val appInfo = pkgInfo.applicationInfo ?: run {
            val ex = Exception("ApplicationInfo is null")
            return NovelLoadResult.Error(
                ex,
                recordLoadFailure(pkgName, pkgName, pkgInfo.versionName.orEmpty(), "Novel", ExtensionLoadFailureReason.MALFORMED, ex.message.orEmpty()),
            )
        }

        if (!extensionInfo.isShared) {
            val privateFile = File(getPrivateExtensionDir(context), "$pkgName.$PRIVATE_EXTENSION_EXTENSION")
            appInfo.fixBasePaths(privateFile.absolutePath)
        }

        val extName =
            pkgManager.getApplicationLabel(appInfo).toString().substringAfter("Tachiyomi: ")
        val versionName = pkgInfo.versionName
        val versionCode = PackageInfoCompat.getLongVersionCode(pkgInfo)

        if (versionName.isNullOrEmpty()) {
            val ex = Exception("Missing versionName for extension $extName")
            return NovelLoadResult.Error(
                ex,
                recordLoadFailure(extName, pkgName, "", "Novel", ExtensionLoadFailureReason.MALFORMED, ex.message.orEmpty()),
            )
        }

        val classLoader = try {
            dalvik.system.PathClassLoader(appInfo.sourceDir, null, context.classLoader)
        } catch (_: Throwable) {
            ChildFirstPathClassLoader(appInfo.sourceDir, null, context.classLoader)
        }

        val novelInterfaceInstance = try {
            val loadedClass = findNovelExtensionClass(context, appInfo, classLoader, pkgName)
            if (loadedClass == null) {
                val ex = ClassNotFoundException("No entry class found for $extName in $pkgName")
                return NovelLoadResult.Error(
                    ex,
                    recordLoadFailure(extName, pkgName, versionName, "Novel", ExtensionLoadFailureReason.MALFORMED, ex.message.orEmpty()),
                )
            }

            val parsedInterface = instantiateNovelExtension(loadedClass)
            if (parsedInterface == null) {
                val ex = ClassCastException("${loadedClass.name} does not implement NovelInterface")
                return NovelLoadResult.Error(
                    ex,
                    recordLoadFailure(extName, pkgName, versionName, "Novel", ExtensionLoadFailureReason.FAILED, ex.message.orEmpty()),
                )
            }
            parsedInterface
        } catch (e: Throwable) {
            val ex = if (e is Exception) e else Exception(e)
            val err = recordLoadFailure(
                name = extName,
                pkgName = pkgName,
                versionName = versionName,
                mediaTypeLabel = "Novel",
                reason = ExtensionLoadFailureReason.FAILED,
                message = e.rootSummary(),
                throwable = e,
            )
            return NovelLoadResult.Error(ex, err)
        }

        val savedRepo = ani.dantotsu.parsers.ExtensionRepoMetaHelper.getInstalledExtensionRepo(pkgName)
        val extension = NovelExtension.Installed(
            name = extName,
            pkgName = pkgName,
            versionName = versionName,
            versionCode = versionCode,
            sources = listOfNotNull(novelInterfaceInstance),
            isUnofficial = true,
            icon = context.getApplicationIcon(pkgName),
            repository = savedRepo?.first,
            repoName = savedRepo?.second,
        )
        return NovelLoadResult.Success(extension)
    }

    private fun findNovelExtensionClass(
        context: Context,
        appInfo: ApplicationInfo,
        classLoader: ClassLoader,
        pkgName: String
    ): Class<*>? {
        val rawLabel = appInfo.loadLabel(context.packageManager).toString()
        val cleanLabel = rawLabel.replace(" ", "").replace("-", "").replace("'", "")
        val pkgSuffix = pkgName.substringAfterLast('.')
        val metaDataClass = appInfo.metaData?.getString("dantotsu.novelextension.class")
            ?: appInfo.metaData?.getString("tachiyomi.novelextension.class")

        val candidateNames = mutableListOf<String>()
        metaDataClass?.let { candidateNames.add(it) }
        candidateNames.add("$pkgName.$cleanLabel")
        candidateNames.add("$pkgName.${cleanLabel.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }}")
        candidateNames.add("$pkgName.$pkgSuffix")
        candidateNames.add("$pkgName.${pkgSuffix.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }}")
        candidateNames.add("ani.dantotsu.extension.novel.$pkgSuffix.$cleanLabel")
        candidateNames.add("ani.dantotsu.extension.novel.$pkgSuffix.${pkgSuffix.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }}")
        if (pkgName.contains('.')) {
            candidateNames.add("${pkgName.substringBeforeLast('.')}.$pkgSuffix.$cleanLabel")
        }

        for (cand in candidateNames.distinct()) {
            try {
                val loadedClass = classLoader.loadClass(cand)
                if (loadedClass != null) return loadedClass
            } catch (_: ClassNotFoundException) {}
        }
        return null
    }

    private fun instantiateNovelExtension(loadedClass: Class<*>): NovelInterface? {
        val instance = loadedClass.getDeclaredConstructor().newInstance()
        return if (instance is NovelInterface) {
            instance
        } else {
            createNovelInterfaceProxy(instance)
        }
    }

        private fun createNovelInterfaceProxy(instance: Any): NovelInterface? {
        if (instance is NovelInterface) return instance
        return try {
            val instanceClass = instance.javaClass
            val hasSearch = instanceClass.methods.any { it.name == "search" }
            val hasLoadBook = instanceClass.methods.any { it.name == "loadBook" }
            if (!hasSearch || !hasLoadBook) return null

            object : NovelInterface {
                @Suppress("UNCHECKED_CAST")
                override suspend fun search(query: String, client: com.lagradost.nicehttp.Requests): List<ani.dantotsu.parsers.ShowResponse> {
                    val searchMethod = instanceClass.methods.first { it.name == "search" }
                    val result = kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn<Any?> { cont ->
                        searchMethod.invoke(instance, query, client, cont)
                    }
                    return (result as? List<*>)?.filterIsInstance<ani.dantotsu.parsers.ShowResponse>() ?: emptyList()
                }

                @Suppress("UNCHECKED_CAST")
                override suspend fun loadBook(link: String, extra: Map<String, String>?, client: com.lagradost.nicehttp.Requests): ani.dantotsu.parsers.Book {
                    val loadMethod = instanceClass.methods.first { it.name == "loadBook" }
                    val result = kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn<Any?> { cont ->
                        loadMethod.invoke(instance, link, extra, client, cont)
                    }
                    return result as? ani.dantotsu.parsers.Book ?: ani.dantotsu.parsers.Book("", "", "", emptyList())
                }
            }
        } catch (e: Throwable) {
            Logger.log("Proxy creation error: ${e.message}")
            null
        }
    }


    /**
     * Returns true if the given package is an extension.
     *
     * @param pkgInfo The package info of the application.
     */
    private fun isPackageAnExtension(type: MediaType, pkgInfo: PackageInfo): Boolean {
        return when (type) {
            MediaType.NOVEL -> isNovelPackageAnExtension(pkgInfo)
            MediaType.ANIME -> isAnimePackageAnExtension(pkgInfo)
            MediaType.MANGA -> isMangaPackageAnExtension(pkgInfo)
        }
    }

    private fun isNovelPackageAnExtension(pkgInfo: PackageInfo): Boolean {
        val meta = pkgInfo.applicationInfo?.metaData
        val hasFeature = pkgInfo.reqFeatures.orEmpty().any {
            it.name == "dantotsu.novelextension" || it.name == "ani.dantotsu.novelextension"
        }
        if (hasFeature) return true
        return pkgInfo.packageName.startsWith("ani.dantotsu.extension.novel") ||
                pkgInfo.packageName.contains(".extension.novel") ||
                meta?.containsKey("dantotsu.novelextension.class") == true
    }

    private fun isAnimePackageAnExtension(pkgInfo: PackageInfo): Boolean {
        val meta = pkgInfo.applicationInfo?.metaData
        val hasFeature = pkgInfo.reqFeatures.orEmpty().any {
            it.name == ANIME_PACKAGE || it.name == "aniyomi.animeextension" || it.name == "tachiyomi.animeextension" || it.name == "tachiyomix.animeextension" || it.name == "aniyomix.animeextension"
        }
        if (hasFeature) return true
        return pkgInfo.packageName.startsWith("eu.kanade.tachiyomi.animeextension") ||
                pkgInfo.packageName.startsWith("aniyomi.animeextension") ||
                meta?.containsKey("tachiyomi.animeextension.class") == true ||
                meta?.containsKey("tachiyomix.animeextension.class") == true ||
                meta?.containsKey("aniyomi.animeextension.class") == true ||
                meta?.containsKey("aniyomix.name") == true ||
                meta?.containsKey("aniyomix.extensionLib") == true
    }

    private fun isMangaPackageAnExtension(pkgInfo: PackageInfo): Boolean {
        val meta = pkgInfo.applicationInfo?.metaData
        val hasFeature = pkgInfo.reqFeatures.orEmpty().any {
            it.name == MANGA_PACKAGE || it.name == "tachiyomi.extension" || it.name == "tachiyomix.extension" || it.name == "mihon.extension" || it.name == "aniyomi.extension"
        }
        if (hasFeature) return true
        return pkgInfo.packageName.startsWith("eu.kanade.tachiyomi.extension") ||
                pkgInfo.packageName.startsWith("mihon.extension") ||
                meta?.containsKey("tachiyomi.extension.class") == true ||
                meta?.containsKey("tachiyomix.extension.class") == true ||
                meta?.containsKey("tachiyomi.extension") == true
    }

        private data class ExtensionInfo(
        val packageInfo: PackageInfo,
        val isShared: Boolean,
    )
}