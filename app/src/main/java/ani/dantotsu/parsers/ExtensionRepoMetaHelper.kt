package ani.dantotsu.parsers

import android.content.res.ColorStateList
import android.graphics.drawable.Drawable
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.isGone
import androidx.core.view.isVisible
import ani.dantotsu.R
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.Logger
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target
import com.google.android.material.color.MaterialColors
import eu.kanade.tachiyomi.extension.api.NetworkExtensionStore
import eu.kanade.tachiyomi.extension.api.NetworkExtensionStoreMetaOnly
import eu.kanade.tachiyomi.extension.api.NetworkLegacyExtensionRepo
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.util.system.openInBrowser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.protobuf.ProtoBuf
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.ByteArrayInputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.GZIPInputStream

@Serializable
data class ExtensionRepoMeta(
    val url: String = "",
    val name: String = "",
    val shortName: String? = null,
    val website: String = "",
    val discord: String? = null,
    val githubUrl: String? = null,
    val iconUrl: String? = null,
    val hasFetchedMeta: Boolean = false,
    val signingKey: String? = null,
)

object ExtensionRepoMetaHelper {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val metaCache = ConcurrentHashMap<String, ExtensionRepoMeta>()
    private val installedRepoMap = ConcurrentHashMap<String, Pair<String, String?>>() // pkgName -> (repoUrl, repoName)
    @Volatile
    private var isLoaded = false

    private fun getClient(): OkHttpClient {
        return runCatching { Injekt.get<NetworkHelper>().client }.getOrElse { OkHttpClient() }
    }

    private fun ensureLoaded() {
        if (isLoaded) return
        synchronized(this) {
            if (isLoaded) return
            try {
                val rawMeta = PrefManager.getVal<String>(PrefName.ExtensionRepoMeta)
                if (!rawMeta.isNullOrBlank() && rawMeta != "{}") {
                    val map = json.decodeFromString<Map<String, ExtensionRepoMeta>>(rawMeta)
                    metaCache.putAll(map)
                }
            } catch (e: Throwable) {
                Logger.log("ExtensionRepoMetaHelper: Failed to load meta cache: $e")
            }

            try {
                val rawInstalled = PrefManager.getVal<String>(PrefName.InstalledExtensionRepos)
                if (!rawInstalled.isNullOrBlank() && rawInstalled != "{}") {
                    val map = json.decodeFromString<Map<String, Pair<String, String?>>>(rawInstalled)
                    installedRepoMap.putAll(map)
                }
            } catch (e: Throwable) {
                Logger.log("ExtensionRepoMetaHelper: Failed to load installed repo map: $e")
            }
            isLoaded = true
        }
    }

    private fun persistMetaCache() {
        try {
            val serialized = json.encodeToString(metaCache.toMap())
            PrefManager.setVal(PrefName.ExtensionRepoMeta, serialized)
        } catch (e: Throwable) {
            Logger.log("ExtensionRepoMetaHelper: Failed to persist meta cache: $e")
        }
    }

    private fun persistInstalledRepos() {
        try {
            val serialized = json.encodeToString(installedRepoMap.toMap())
            PrefManager.setVal(PrefName.InstalledExtensionRepos, serialized)
        } catch (e: Throwable) {
            Logger.log("ExtensionRepoMetaHelper: Failed to persist installed repos: $e")
        }
    }

    fun cleanRepoKey(url: String): String {
        return url.trim()
            .removeSuffix("/")
            .removeSuffix("/repo.json")
            .removeSuffix("/index.min.json")
            .removeSuffix("/index.json")
            .removeSuffix("/index.pb")
            .removeSuffix("/")
    }

    fun cleanShownUrl(url: String): String {
        return url.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("raw.githubusercontent.com/")
            .removeSuffix("/")
            .removeSuffix("/repo.json")
            .removeSuffix("/index.min.json")
            .removeSuffix("/index.json")
            .removeSuffix("/index.pb")
            .removeSuffix("/")
    }

    fun extractGitRepoPage(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val clean = url.trim()

        // Match GitHub raw URLs (e.g. raw.githubusercontent.com/user/repo/...)
        val rawGithubRegex = Regex("""(?:https?://)?raw\.githubusercontent\.com/([^/]+)/([^/]+)""")
        val rawMatch = rawGithubRegex.find(clean)
        if (rawMatch != null) {
            val (owner, repo) = rawMatch.destructured
            return "https://github.com/$owner/$repo"
        }

        // Match GitHub repository URLs
        val githubRegex = Regex("""(?:https?://)?github\.com/([^/]+)/([^/]+)""")
        val ghMatch = githubRegex.find(clean)
        if (ghMatch != null) {
            val (owner, repo) = ghMatch.destructured
            val cleanRepo = repo.removeSuffix(".git").substringBefore("/")
            return "https://github.com/$owner/$cleanRepo"
        }

        // Match GitLab URLs
        val gitlabRegex = Regex("""(?:https?://)?gitlab\.com/([^/]+)/([^/]+)""")
        val glMatch = gitlabRegex.find(clean)
        if (glMatch != null) {
            val (owner, repo) = glMatch.destructured
            val cleanRepo = repo.removeSuffix(".git").substringBefore("/-").substringBefore("/")
            return "https://gitlab.com/$owner/$cleanRepo"
        }

        // Match Codeberg URLs
        val codebergRegex = Regex("""(?:https?://)?codeberg\.org/([^/]+)/([^/]+)""")
        val cbMatch = codebergRegex.find(clean)
        if (cbMatch != null) {
            val (owner, repo) = cbMatch.destructured
            val cleanRepo = repo.removeSuffix(".git").substringBefore("/raw").substringBefore("/")
            return "https://codeberg.org/$owner/$cleanRepo"
        }

        return null
    }

    private fun extractBadgeNameFromUrl(url: String): String {
        val clean = url.trim()
        val rawGithubRegex = Regex("""(?:https?://)?raw\.githubusercontent\.com/([^/]+)/([^/]+)""")
        val rawMatch = rawGithubRegex.find(clean)
        if (rawMatch != null) {
            val (owner, repo) = rawMatch.destructured
            val genericRepos = setOf(
                "extensions", "anime-extensions", "manga-extensions",
                "novel-extensions", "plugins", "tachiyomi-extensions", "aniyomi-extensions"
            )
            if (genericRepos.contains(repo.lowercase())) {
                return when (owner.lowercase()) {
                    "keiyoushi" -> "Keiyoushi"
                    "aniyomiorg" -> "Aniyomi"
                    else -> owner
                }
            }
            return repo
        }
        val cleanShown = cleanShownUrl(url)
        return cleanShown.substringAfterLast("/").ifBlank { cleanShown }
    }

    fun getRepoPageUrl(repoUrl: String, meta: ExtensionRepoMeta? = null): String? {
        val m = meta ?: getCachedMeta(repoUrl)
        val gitPage = m?.githubUrl ?: extractGitRepoPage(repoUrl)
        if (gitPage != null) return gitPage

        val web = m?.website?.trim()
        if (!web.isNullOrBlank() && !web.endsWith(".json", ignoreCase = true) && !web.endsWith(".pb", ignoreCase = true)) {
            return web
        }
        return null
    }

    fun getRepoBadgeName(repoUrl: String, meta: ExtensionRepoMeta? = null): String {
        val m = meta ?: getCachedMeta(repoUrl)
        val badge = m?.shortName?.takeIf { it.isNotBlank() }
            ?: m?.name?.takeIf { it.isNotBlank() }
            ?: extractBadgeNameFromUrl(repoUrl)
        return badge.trim()
    }

    fun getRepoIconUrl(repoUrl: String, meta: ExtensionRepoMeta? = null): String? {
        val m = meta ?: getCachedMeta(repoUrl)
        m?.iconUrl?.takeIf { it.isNotBlank() }?.let { return it }

        val ghPage = m?.githubUrl ?: extractGitRepoPage(repoUrl)
        val ghOwner = ghPage
            ?.takeIf { it.startsWith("https://github.com/", ignoreCase = true) }
            ?.removePrefix("https://github.com/")
            ?.substringBefore("/")
            ?.takeIf { it.isNotBlank() }
        if (ghOwner != null) {
            return "https://github.com/$ghOwner.png?size=96"
        }

        val siteUrl = m?.website?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
            ?: repoUrl.trim().takeIf { it.startsWith("http://") || it.startsWith("https://") }
        val host = siteUrl?.toHttpUrlOrNull()?.host
        if (!host.isNullOrBlank()) {
            return "https://www.google.com/s2/favicons?domain_url=${siteUrl}&sz=64"
        }
        return null
    }

    /**
     * Binds a repo/store icon into [imageView] using [ExtensionRepoMeta] or GitHub/site avatar,
     * falling back cleanly to the tinted store label icon.
     */
    fun bindRepoIcon(imageView: ImageView, repoUrl: String, meta: ExtensionRepoMeta? = null) {
        val fallbackColor = MaterialColors.getColor(
            imageView,
            com.google.android.material.R.attr.colorOnBackground,
            0xFF888888.toInt()
        )
        fun showFallback() {
            imageView.imageTintList = ColorStateList.valueOf(fallbackColor)
            imageView.setImageResource(R.drawable.ic_label_24)
        }

        val skipIcons = runCatching { PrefManager.getVal<Boolean>(PrefName.SkipExtensionIcons) }.getOrDefault(false)
        val iconUrl = if (skipIcons) null else getRepoIconUrl(repoUrl, meta)
        if (iconUrl.isNullOrBlank()) {
            Glide.with(imageView).clear(imageView)
            showFallback()
            return
        }

        imageView.imageTintList = null
        Glide.with(imageView)
            .load(iconUrl)
            .placeholder(R.drawable.ic_label_24)
            .error(R.drawable.ic_label_24)
            .listener(object : RequestListener<Drawable> {
                override fun onLoadFailed(
                    e: GlideException?,
                    model: Any?,
                    target: Target<Drawable>,
                    isFirstResource: Boolean
                ): Boolean {
                    imageView.imageTintList = ColorStateList.valueOf(fallbackColor)
                    return false
                }

                override fun onResourceReady(
                    resource: Drawable,
                    model: Any,
                    target: Target<Drawable>?,
                    dataSource: DataSource,
                    isFirstResource: Boolean
                ): Boolean {
                    imageView.imageTintList = null
                    return false
                }
            })
            .into(imageView)
    }

    /**
     * Binds shared repo display name, shortened URL, store icon, and action links
     * across both repo sheets and extension settings rows.
     */
    fun bindRepoMetadataViews(
        repoUrl: String,
        meta: ExtensionRepoMeta?,
        iconView: ImageView,
        nameView: TextView,
        urlView: TextView,
        discordView: ImageView,
        websiteView: ImageView,
        gitRepoView: ImageView,
        makeTextClickable: Boolean = true,
    ) {
        val context = nameView.context
        val cleanUrl = cleanShownUrl(repoUrl)
        val name = meta?.name?.takeIf { it.isNotBlank() }
            ?: meta?.shortName?.takeIf { it.isNotBlank() }
            ?: cleanUrl

        val repoPageUrl = getRepoPageUrl(repoUrl, meta)
        val displayUrl = repoPageUrl?.removePrefix("https://")?.removePrefix("http://") ?: cleanUrl

        nameView.text = name
        urlView.text = displayUrl
        bindRepoIcon(iconView, repoUrl, meta)

        if (makeTextClickable) {
            val target = repoPageUrl ?: meta?.website?.takeIf { it.isNotBlank() }
            if (target != null) {
                val clickListener = View.OnClickListener { context.openInBrowser(target) }
                nameView.setOnClickListener(clickListener)
                urlView.setOnClickListener(clickListener)
            } else {
                nameView.setOnClickListener(null)
                urlView.setOnClickListener(null)
            }
        }

        if (repoPageUrl != null) {
            gitRepoView.isVisible = true
            gitRepoView.setOnClickListener { context.openInBrowser(repoPageUrl) }
        } else {
            gitRepoView.isGone = true
        }

        val websiteUrl = meta?.website?.takeIf { it.isNotBlank() }
        if (websiteUrl != null && websiteUrl != repoPageUrl && websiteUrl != "$repoPageUrl/") {
            websiteView.isVisible = true
            websiteView.setOnClickListener { context.openInBrowser(websiteUrl) }
        } else {
            websiteView.isGone = true
        }

        val discordUrl = meta?.discord?.takeIf { it.isNotBlank() }
        if (discordUrl != null) {
            discordView.isVisible = true
            discordView.setOnClickListener { context.openInBrowser(discordUrl) }
        } else {
            discordView.isGone = true
        }
    }

    fun saveMeta(
        repoUrl: String,
        name: String = "",
        shortName: String? = null,
        website: String = "",
        discord: String? = null,
        iconUrl: String? = null,
        hasFetchedMeta: Boolean = true,
        signingKey: String? = null,
    ): ExtensionRepoMeta {
        ensureLoaded()
        val key = cleanRepoKey(repoUrl)
        val githubUrl = extractGitRepoPage(repoUrl) ?: extractGitRepoPage(website)
        val existing = metaCache[key]
        val meta = ExtensionRepoMeta(
            url = repoUrl,
            name = name.ifBlank { existing?.name.orEmpty() },
            shortName = shortName?.takeIf { it.isNotBlank() } ?: existing?.shortName,
            website = website.ifBlank { existing?.website.orEmpty() },
            discord = discord ?: existing?.discord,
            githubUrl = githubUrl ?: existing?.githubUrl,
            iconUrl = iconUrl?.takeIf { it.isNotBlank() } ?: existing?.iconUrl,
            hasFetchedMeta = hasFetchedMeta || existing?.hasFetchedMeta == true,
            signingKey = normalizeSigningKey(signingKey) ?: existing?.signingKey,
        )
        metaCache[key] = meta
        persistMetaCache()
        return meta
    }

    /** The SHA-256 digest in the form the signatures are read in, or null when it isn't one. */
    private fun normalizeSigningKey(key: String?): String? =
        key?.replace(":", "")?.trim()?.lowercase()?.takeIf { it.matches(Regex("[0-9a-f]{64}")) }

    fun getSigningKey(repoUrl: String): String? = getCachedMeta(repoUrl)?.signingKey

    fun saveInstalledExtensionRepo(pkgName: String, repoUrl: String, repoName: String? = null) {
        ensureLoaded()
        val name = repoName?.takeIf { it.isNotBlank() } ?: getRepoBadgeName(repoUrl)
        installedRepoMap[pkgName] = repoUrl to name
        persistInstalledRepos()
    }

    fun getCachedMeta(repoUrl: String): ExtensionRepoMeta? {
        ensureLoaded()
        val key = cleanRepoKey(repoUrl)
        return metaCache[key]
    }

    fun getInstalledExtensionRepo(pkgName: String): Pair<String, String?>? {
        ensureLoaded()
        return installedRepoMap[pkgName]
    }

    fun getInstalledRepo(pkgName: String): String? {
        ensureLoaded()
        return installedRepoMap[pkgName]?.first
    }

    fun getInstalledRepoName(pkgName: String): String? {
        ensureLoaded()
        return installedRepoMap[pkgName]?.second
    }

    suspend fun getMeta(repoUrl: String): ExtensionRepoMeta = withContext(Dispatchers.IO) {
        ensureLoaded()
        val key = cleanRepoKey(repoUrl)
        val cached = metaCache[key]
        if (cached != null && cached.hasFetchedMeta && (cached.name.isNotBlank() || cached.shortName != null)) {
            return@withContext cached
        }

        val client = getClient()
        val candidates = mutableListOf<String>()

        if (repoUrl.endsWith("/repo.json")) {
            candidates.add(repoUrl)
        } else {
            val base = repoUrl.substringBeforeLast("/")
            candidates.add("$base/repo.json")
            if (!candidates.contains(repoUrl)) {
                candidates.add(repoUrl)
            }
        }

        var fetchedMeta: ExtensionRepoMeta? = null

        for (targetUrl in candidates) {
            try {
                val response = client.newCall(GET(targetUrl)).awaitSuccess()
                val rawBytes = response.body.bytes()
                if (rawBytes.isEmpty()) continue
                val responseBytes = rawBytes.decompressIfGzipped()
                if (responseBytes.isEmpty()) continue
                val firstByte = responseBytes[0]

                val meta = parseRepoResponseBytes(repoUrl, responseBytes)
                if (meta != null) {
                    fetchedMeta = meta
                    break
                }
                        } catch (_: Throwable) {
                // Continue to next candidate
            }
        }

        if (fetchedMeta != null) {
            return@withContext fetchedMeta
        }

        // Fallback to URL-derived metadata without locking out future repo.json fetches
        val fallback = saveMeta(
            repoUrl = repoUrl,
            name = cached?.name?.takeIf { it.isNotBlank() } ?: cleanShownUrl(repoUrl),
            shortName = cached?.shortName ?: extractBadgeNameFromUrl(repoUrl),
            website = cached?.website.orEmpty(),
            discord = cached?.discord,
            iconUrl = cached?.iconUrl,
            hasFetchedMeta = false,
        )
        fallback
    }

    private fun ByteArray.decompressIfGzipped(): ByteArray {
        if (size < 2) return this
        val isGzip = this[0] == 0x1f.toByte() && this[1] == 0x8b.toByte()
        if (!isGzip) return this
        return try {
            GZIPInputStream(ByteArrayInputStream(this)).use { it.readBytes() }
        } catch (_: Exception) {
            this
        }
    }
    private fun parseRepoResponseBytes(repoUrl: String, responseBytes: ByteArray): ExtensionRepoMeta? {
        val firstByte = responseBytes.getOrNull(0) ?: return null
        if (firstByte == 0x7B.toByte()) {
            val bodyString = responseBytes.toString(Charsets.UTF_8)
            val store = runCatching { json.decodeFromString<NetworkExtensionStore>(bodyString) }.getOrNull()
            val legacyRepo = runCatching { json.decodeFromString<NetworkLegacyExtensionRepo>(bodyString) }.getOrNull()

            val rootObj = runCatching { json.parseToJsonElement(bodyString).jsonObject }.getOrNull()
            val metaObj = rootObj?.get("meta") as? JsonObject ?: rootObj
            val iconUrl = extractJsonString(metaObj, "icon", "iconUrl", "avatar")
                ?: extractJsonString(rootObj, "icon", "iconUrl", "avatar")

            val name = store?.name?.takeIf { it.isNotBlank() }
                ?: legacyRepo?.meta?.name?.takeIf { it.isNotBlank() } ?: ""
            val shortName = store?.badgeLabel?.takeIf { it.isNotBlank() }
                ?: legacyRepo?.meta?.shortName?.takeIf { it.isNotBlank() }
            val website = store?.contact?.website?.takeIf { it.isNotBlank() }
                ?: legacyRepo?.meta?.website?.takeIf { it.isNotBlank() } ?: ""
            val discord = store?.contact?.discord?.takeIf { it.isNotBlank() }

            if (name.isNotBlank() || !shortName.isNullOrBlank() || website.isNotBlank() || discord != null || iconUrl != null) {
                return saveMeta(
                    repoUrl = repoUrl,
                    name = name,
                    shortName = shortName,
                    website = website,
                    discord = discord,
                    iconUrl = iconUrl,
                    hasFetchedMeta = true,
                )
            }
        } else if (firstByte != 0x5B.toByte()) {
            val metaOnly = runCatching {
                ProtoBuf.decodeFromByteArray<NetworkExtensionStoreMetaOnly>(responseBytes)
            }.getOrNull()

            if (metaOnly != null && (metaOnly.name.isNotBlank() || metaOnly.badgeLabel.isNotBlank())) {
                return saveMeta(
                    repoUrl = repoUrl,
                    name = metaOnly.name,
                    shortName = metaOnly.badgeLabel,
                    website = metaOnly.contact.website,
                    discord = metaOnly.contact.discord
                )
            }
        }
        return null
    }

    private fun extractJsonString(obj: JsonObject?, vararg keys: String): String? {
        if (obj == null) return null
        for (key in keys) {
            val value = (obj[key] as? JsonPrimitive)?.contentOrNull?.trim()
            if (!value.isNullOrBlank()) return value
        }
        return null
    }

}
