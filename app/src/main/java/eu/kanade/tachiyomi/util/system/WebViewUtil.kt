package eu.kanade.tachiyomi.util.system

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import ani.dantotsu.util.Logger

object WebViewUtil {
    const val SPOOF_PACKAGE_NAME = "org.chromium.chrome"

    const val MINIMUM_WEBVIEW_VERSION = 118

    private const val MINIMUM_USER_AGENT_CHROME_VERSION = 149
    const val LEGACY_DEFAULT_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/149.0.0.0 Mobile Safari/537.36"

    private const val WEBVIEW_BRAND = "Android WebView"
    private const val CHROMIUM_BRAND = "Chromium"

    private val GREASEY_CHARS = listOf(" ", "(", ":", "-", ".", "/", ")", ";", "=", "?", "_")
    private val GREASED_VERSIONS = listOf("8", "99", "24")
    private val BRAND_ORDERS = listOf(
        intArrayOf(0, 1, 2),
        intArrayOf(0, 2, 1),
        intArrayOf(1, 0, 2),
        intArrayOf(1, 2, 0),
        intArrayOf(2, 0, 1),
        intArrayOf(2, 1, 0),
    )

    val defaultUserAgent: String by lazy { computeDefaultUserAgent() }

    fun computeDefaultUserAgent(): String {
        val webViewVersion = try {
            WebView.getCurrentWebViewPackage()?.versionName?.substringBefore('.')?.toIntOrNull()
        } catch (e: Throwable) {
            Logger.log(e)
            null
        }
        val chromeVersion = maxOf(webViewVersion ?: 0, MINIMUM_USER_AGENT_CHROME_VERSION)
        return "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/$chromeVersion.0.0.0 Mobile Safari/537.36"
    }

    fun supportsWebView(context: Context): Boolean {
        try {
            CookieManager.getInstance()
        } catch (e: Throwable) {
            Logger.log(e)
            return false
        }

        return context.packageManager.hasSystemFeature(PackageManager.FEATURE_WEBVIEW)
    }

    /**
     * Chrome's brand list/order matching Chromium's `GenerateBrandVersionList` so `Sec-CH-UA`
     * reflects the actual installed Chrome major version rather than WebView's own brands.
     */
    internal fun chromeBrandVersions(major: Int, fullVersion: String): List<Triple<String, String, String>> {
        val greaseVersion = GREASED_VERSIONS[major % GREASED_VERSIONS.size]
        val first = GREASEY_CHARS[major % GREASEY_CHARS.size]
        val second = GREASEY_CHARS[(major + 1) % GREASEY_CHARS.size]
        val grease = "Not${first}A${second}Brand"
        val order = BRAND_ORDERS[major % BRAND_ORDERS.size]
        val brands = arrayOfNulls<Triple<String, String, String>>(3)
        brands[order[0]] = Triple(grease, greaseVersion, "$greaseVersion.0.0.0")
        brands[order[1]] = Triple("Chromium", "$major", fullVersion)
        brands[order[2]] = Triple("Google Chrome", "$major", fullVersion)
        return brands.requireNoNulls().toList()
    }

    internal fun setNonChromeClientHints(settings: WebSettings, userAgent: String) {
        try {
            val metadata = WebSettingsCompat.getUserAgentMetadata(settings)
            val greaseBrands = metadata.brandVersionList.filter { it.brand != WEBVIEW_BRAND && it.brand != CHROMIUM_BRAND }
            val builder = UserAgentMetadata.Builder(metadata)
                .setDevice(userAgent)
                .setPlatformVersion("")
                .setModel("")
                .setArchitecture("")
                .setBitness(UserAgentMetadata.BITNESS_DEFAULT)
            greaseBrands.firstOrNull()?.let {
                builder.setBrandVersionList(greaseBrands).setFullVersion(it.fullVersion)
            }
            WebSettingsCompat.setUserAgentMetadata(settings, builder.build())
        } catch (e: Exception) {
            Logger.log(e)
        }
    }
}

private val CHROME_VERSION_REGEX = Regex("""Chrome/(\d+)(\.[\d.]+)?""")

fun WebView.setUserAgent(userAgent: String) {
    settings.userAgentString = userAgent

    if (!WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) return

    val versionMatch = CHROME_VERSION_REGEX.find(userAgent)
        ?: return WebViewUtil.setNonChromeClientHints(settings, userAgent)
    val majorVersion = versionMatch.groupValues[1]
    val fullVersion = majorVersion + versionMatch.groupValues[2].ifEmpty { ".0.0.0" }

    try {
        val metadata = WebSettingsCompat.getUserAgentMetadata(settings)
        val hintFullVersion = metadata.fullVersion?.takeIf { it.substringBefore('.') == majorVersion } ?: fullVersion
        val brandVersionList = WebViewUtil.chromeBrandVersions(majorVersion.toInt(), hintFullVersion)
            .map { (brand, major, full) ->
                UserAgentMetadata.BrandVersion.Builder()
                    .setBrand(brand)
                    .setMajorVersion(major)
                    .setFullVersion(full)
                    .build()
            }

        WebSettingsCompat.setUserAgentMetadata(
            settings,
            UserAgentMetadata.Builder(metadata)
                .setBrandVersionList(brandVersionList)
                .setFullVersion(hintFullVersion)
                .setDevice(userAgent)
                .build(),
        )
    } catch (e: Exception) {
        Logger.log(e)
    }
}

private fun UserAgentMetadata.Builder.setDevice(userAgent: String): UserAgentMetadata.Builder {
    val device = ClientHintDevice.of(userAgent) ?: return this
    setMobile(device.isMobile)
    if (WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA_FORM_FACTORS)) {
        val formFactor = when {
            device.isMobile -> UserAgentMetadata.FORM_FACTOR_MOBILE
            device.isDesktop -> UserAgentMetadata.FORM_FACTOR_DESKTOP
            else -> UserAgentMetadata.FORM_FACTOR_TABLET
        }
        setFormFactors(listOf(formFactor))
    }
    if (device.platform == ClientHintDevice.ANDROID) return this

    return setPlatform(device.platform)
        .setPlatformVersion(device.platformVersion)
        .setModel("")
        .setArchitecture(if (device.isDesktop) "x86" else "")
        .setBitness(if (device.isDesktop) 64 else UserAgentMetadata.BITNESS_DEFAULT)
}

internal data class ClientHintDevice(
    val platform: String,
    val platformVersion: String,
    val isMobile: Boolean,
) {
    val isDesktop get() = platform != ANDROID && platform != IOS

    companion object {
        const val ANDROID = "Android"
        const val IOS = "iOS"
        private val IOS_REGEX = "iPhone|iPad|iPod".toRegex()

        fun of(userAgent: String): ClientHintDevice? {
            val (platform, version) = when {
                "Android" in userAgent -> ANDROID to ""
                IOS_REGEX.containsMatchIn(userAgent) -> IOS to ""
                "Windows" in userAgent -> "Windows" to "10.0.0"
                "Macintosh" in userAgent -> "macOS" to "10.15.7"
                "CrOS" in userAgent -> "Chrome OS" to "14541.0.0"
                "Linux" in userAgent -> "Linux" to ""
                else -> return null
            }
            return ClientHintDevice(platform, version, isMobile = "Mobile" in userAgent)
        }
    }
}

fun WebView.isOutdated(): Boolean {
    return getWebViewMajorVersion() < WebViewUtil.MINIMUM_WEBVIEW_VERSION
}

@SuppressLint("SetJavaScriptEnabled")
fun WebView.setDefaultSettings() {
    with(settings) {
        javaScriptEnabled = true
        domStorageEnabled = true
        databaseEnabled = true
        useWideViewPort = true
        loadWithOverviewMode = true
        cacheMode = WebSettings.LOAD_DEFAULT

        // Allow zooming
        setSupportZoom(true)
        builtInZoomControls = true
        displayZoomControls = false
    }
    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
}

private fun WebView.getWebViewMajorVersion(): Int {
    val uaRegexMatch = """.*Chrome/(\d+)\..*""".toRegex().matchEntire(getDefaultUserAgentString())
    return if (uaRegexMatch != null && uaRegexMatch.groupValues.size > 1) {
        uaRegexMatch.groupValues[1].toInt()
    } else {
        0
    }
}

// Based on https://stackoverflow.com/a/29218966
private fun WebView.getDefaultUserAgentString(): String {
    val originalUA: String = settings.userAgentString

    // Next call to getUserAgentString() will get us the default
    settings.userAgentString = null
    val defaultUserAgentString = settings.userAgentString

    // Revert to original UA string
    settings.userAgentString = originalUA

    return defaultUserAgentString
}
