package ani.dantotsu.parsers.novel

import uy.kohesive.injekt.injectLazy
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.extension.util.ExtensionRepoFetchHelper
import eu.kanade.tachiyomi.extension.api.NetworkExtensionStore
import ani.dantotsu.settings.saving.PrefName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.core.content.pm.PackageInfoCompat
import ani.dantotsu.util.Logger
import eu.kanade.tachiyomi.extension.util.ExtensionLoader
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.SourceFactory
import eu.kanade.tachiyomi.util.system.ChildFirstPathClassLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

@Serializable
data class TsundokuInstalledExt(
    val pkgName: String,
    val name: String,
    val versionName: String,
    val versionCode: Long,
    val lang: String,
    val iconUrl: String,
    val repo: String,
    val hasUpdate: Boolean = false,
)

data class TsundokuAvailableExt(
    val pkgName: String,
    val name: String,
    val apk: String,
    val versionName: String,
    val versionCode: Long,
    val lang: String,
    val iconUrl: String,
    val repoBase: String,
)

/**
 * Novel extensions in the Tsundoku/Mihon APK format (e.g. the NovelSourcery repo). They are kept in
 * a private novel-only store and never touch the anime/manga extension lists. Repos are the same
 * novel repo URLs as for LNReader plugins; an index with `pkg`/`apk` entries is picked up here.
 */
class TsundokuExtensionManager(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }
    private val network: NetworkHelper by injectLazy()
    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    private val dir get() = File(context.filesDir, "novel_apks").also { it.mkdirs() }
    private val metaFile get() = File(dir, "installed.json")

    private val _installedFlow = MutableStateFlow(emptyList<TsundokuInstalledExt>())
    val installedFlow: StateFlow<List<TsundokuInstalledExt>> = _installedFlow.asStateFlow()

    private val _availableFlow = MutableStateFlow(emptyList<TsundokuAvailableExt>())
    val availableFlow: StateFlow<List<TsundokuAvailableExt>> = _availableFlow.asStateFlow()

    private val _sourcesFlow = MutableStateFlow(emptyList<Source>())
    val sourcesFlow: StateFlow<List<Source>> = _sourcesFlow.asStateFlow()

    private val sourcesByPkg = mutableMapOf<String, List<Source>>()

    private fun apkFile(pkg: String) = File(dir, pkg.replace(Regex("[^a-zA-Z0-9._-]"), "_") + ".apk")

    suspend fun loadInstalled() = withContext(Dispatchers.IO) {
        val metas = runCatching {
            json.decodeFromString<List<TsundokuInstalledExt>>(metaFile.takeIf { it.exists() }?.readText() ?: "[]")
        }.getOrDefault(emptyList())
        val ok = mutableListOf<TsundokuInstalledExt>()
        for (meta in metas) {
            val sources = loadSources(meta.pkgName)
            if (sources != null) {
                sourcesByPkg[meta.pkgName] = sources
                ok.add(meta)
            }
        }
        _installedFlow.value = ok
        publishSources()
    }

    private fun publishSources() {
        _sourcesFlow.value = _installedFlow.value.flatMap { sourcesByPkg[it.pkgName].orEmpty() }
    }

    private fun saveMeta() {
        metaFile.writeText(json.encodeToString(_installedFlow.value))
    }

    private fun loadSources(pkg: String): List<Source>? {
        val file = apkFile(pkg)
        if (!file.exists()) return null
        return try {
            val pkgInfo = ExtensionLoader.getPackageArchiveInfoSafe(context.packageManager, file.absolutePath)
                ?: return null
            val appInfo = pkgInfo.applicationInfo ?: return null
            appInfo.fixPaths(file.absolutePath)
            val meta = appInfo.metaData
            val classString = meta?.getString("tachiyomi.extension.class")
                ?: meta?.getString("tachiyomix.extension.class")
                ?: meta?.getString("tachiyomi.novelextension.class")
                ?: return null
            val loader = ChildFirstPathClassLoader(file.absolutePath, null, context.classLoader)
            classString.split(";").map { it.trim() }.filter { it.isNotEmpty() }.flatMap { raw ->
                val className = if (raw.startsWith(".")) pkgInfo.packageName + raw else raw
                when (val obj = Class.forName(className, false, loader).getDeclaredConstructor().newInstance()) {
                    is Source -> listOf(obj)
                    is SourceFactory -> obj.createSources()
                    else -> emptyList()
                }
            }
        } catch (e: Throwable) {
            Logger.log("TsundokuExtensionManager: failed to load $pkg: ${e.message}")
            null
        }
    }

    private fun ApplicationInfo.fixPaths(path: String) {
        if (sourceDir == null) sourceDir = path
        if (publicSourceDir == null) publicSourceDir = path
    }

    /** Turns a user-entered repo URL into the folder that holds `index.min.json`, `apk/` and `icon/`. */
    private fun repoBase(url: String): String {
        val u = url.trim().substringBefore('#').substringBefore('?').trimEnd('/')
        val last = u.substringAfterLast('/')
        return if (last.endsWith(".json") || last.endsWith(".pb") || last.endsWith(".gz")) u.substringBeforeLast('/') else u
    }

    suspend fun findAvailable(repoUrls: List<String>) = withContext(Dispatchers.IO) {
        val found = linkedMapOf<String, TsundokuAvailableExt>()
        for (repoUrl in repoUrls.distinct()) {
            // Ask for the folder, not the file the user pasted: index.pb is tried first, and the
            // index.min.json of a repo on the new format only holds "update your app" entries.
            val base = repoBase(repoUrl)
            ExtensionRepoFetchHelper.fetchExtensionsForRepo(
                networkService = network,
                json = json,
                repoUrl = base,
                repoPref = PrefName.NovelExtensionRepos,
                originalUrl = repoUrl,
                parseLegacyJsonArray = { bytes, _, _ -> parseLegacyIndex(bytes, base) },
                parseStorePayload = { bytes, cleanBase, _, _ -> parseStoreIndex(bytes, cleanBase) },
            )?.forEach { found.putIfAbsent(it.pkgName, it) }
        }
        val avail = found.values.toList()
        _availableFlow.value = avail
        val installedMap = avail.associateBy { it.pkgName }
        _installedFlow.value = _installedFlow.value.map { inst ->
            val a = installedMap[inst.pkgName]
            inst.copy(hasUpdate = a != null && a.versionCode > inst.versionCode)
        }
    }

    /** The older flat `index.min.json` array. */
    private fun parseLegacyIndex(bytes: ByteArray, base: String): List<TsundokuAvailableExt>? {
        val arr = runCatching { json.parseToJsonElement(bytes.toString(Charsets.UTF_8)) as? JsonArray }
            .getOrNull() ?: return null
        return arr.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val pkg = o["pkg"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val apk = o["apk"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            if (isPlaceholder(pkg)) return@mapNotNull null
            val sources = o["sources"] as? JsonArray
            TsundokuAvailableExt(
                pkgName = pkg,
                name = cleanName(o["name"]?.jsonPrimitive?.contentOrNull ?: pkg),
                apk = apk,
                versionName = o["version"]?.jsonPrimitive?.contentOrNull ?: "",
                versionCode = o["code"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L,
                lang = o["lang"]?.jsonPrimitive?.contentOrNull
                    ?: sources?.firstOrNull()?.jsonObject?.get("lang")?.jsonPrimitive?.contentOrNull ?: "all",
                iconUrl = "$base/icon/$pkg.png",
                repoBase = base,
            )
        }
    }

    /** The extension store format (`index.pb` / `index.json`) that manga repos also use. */
    private suspend fun parseStoreIndex(bytes: ByteArray, base: String): List<TsundokuAvailableExt>? {
        val store = ExtensionRepoFetchHelper.decodeJsonOrProto(bytes, json, NetworkExtensionStore.serializer())
            ?: return null
        val listUrl = store.extensionListUrl
        val list = if (listUrl == null) store.extensionList else ExtensionRepoFetchHelper.fetchExtensionListByUrl(
            network, json, listUrl, base, NetworkExtensionStore.ExtensionList.serializer()
        )
        return list?.extensions?.filterNot { isPlaceholder(it.packageName) }?.map { ext ->
            TsundokuAvailableExt(
                pkgName = ext.packageName,
                name = cleanName(ext.name),
                apk = ext.resources.apkUrl,
                versionName = ext.versionName,
                versionCode = ext.versionCode,
                lang = ext.sources.map { it.language }.distinct().singleOrNull() ?: "all",
                iconUrl = ext.resources.iconUrl.ifBlank { "$base/icon/${ext.packageName}.png" },
                repoBase = base,
            )
        }
    }

    // "Outdated App" / "Update to ..." placeholder entries carry no usable source
    private fun isPlaceholder(pkg: String) = pkg.endsWith(".keiyoushi") || pkg.endsWith(".mihon")

    private fun cleanName(name: String) = name.removePrefix("Tachiyomi: ").removePrefix("Tsundoku: ")

    suspend fun install(ext: TsundokuAvailableExt): Boolean = withContext(Dispatchers.IO) {
        try {
            val url = ExtensionRepoFetchHelper.resolveApkUrl(ext.apk, ext.repoBase)
            val tmp = File(dir, "${ext.pkgName}.tmp")
            http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (!r.isSuccessful) {
                    Logger.log("TsundokuExtensionManager: HTTP ${r.code} for $url")
                    return@withContext false
                }
                tmp.outputStream().use { out -> r.body.byteStream().copyTo(out) }
            }
            val target = apkFile(ext.pkgName)
            if (target.exists()) { target.setWritable(true); target.delete() }
            if (!tmp.renameTo(target)) { tmp.copyTo(target, overwrite = true); tmp.delete() }
            target.setReadOnly() // required for dex loading on Android 14+
            val sources = loadSources(ext.pkgName)
            if (sources == null) {
                target.setWritable(true); target.delete()
                return@withContext false
            }
            val meta = TsundokuInstalledExt(
                pkgName = ext.pkgName, name = ext.name, versionName = ext.versionName,
                versionCode = ext.versionCode, lang = ext.lang, iconUrl = ext.iconUrl, repo = ext.repoBase,
            )
            sourcesByPkg[ext.pkgName] = sources
            _installedFlow.value = _installedFlow.value.filter { it.pkgName != ext.pkgName } + meta
            publishSources()
            saveMeta()
            true
        } catch (e: Exception) {
            Logger.log("TsundokuExtensionManager: install failed for ${ext.pkgName}: ${e.message}")
            false
        }
    }

    fun uninstall(pkg: String) {
        val f = apkFile(pkg)
        f.setWritable(true); f.delete()
        sourcesByPkg.remove(pkg)
        _installedFlow.value = _installedFlow.value.filter { it.pkgName != pkg }
        publishSources()
        saveMeta()
    }

    suspend fun update(pkg: String): Boolean {
        val a = _availableFlow.value.find { it.pkgName == pkg } ?: return false
        return install(a)
    }
}
