package eu.kanade.tachiyomi.network

import android.content.Context
import android.os.Build
import ani.dantotsu.Mapper
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.Logger
import com.lagradost.nicehttp.Requests
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.network.interceptor.AnilistInterceptor
import eu.kanade.tachiyomi.network.interceptor.CloudflareInterceptor
import eu.kanade.tachiyomi.network.interceptor.UncaughtExceptionInterceptor
import eu.kanade.tachiyomi.network.interceptor.UserAgentInterceptor
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import java.io.File
import java.util.concurrent.TimeUnit
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Authenticator
import java.net.PasswordAuthentication
import java.util.prefs.Preferences
import okhttp3.Credentials
import okhttp3.Response
import okhttp3.Route

@Inject
@SingleIn(AppScope::class)
class NetworkHelper(
    context: Context
) {

   init {
     setupSocks5Proxy()
   }

private fun setupSocks5Proxy() {
        val proxyEnabled = PrefManager.getVal<Boolean>(PrefName.EnableSocks5Proxy)
        if (proxyEnabled) {
            val proxyHost = PrefManager.getVal<String>(PrefName.Socks5ProxyHost)
            val proxyPort = PrefManager.getVal<String>(PrefName.Socks5ProxyPort)

            System.setProperty("socksProxyHost", proxyHost)
            System.setProperty("socksProxyPort", proxyPort)

            if (PrefManager.getVal<Boolean>(PrefName.ProxyAuthEnabled)) {
                val proxyUsername = PrefManager.getVal<String>(PrefName.Socks5ProxyUsername)
                val proxyPassword = PrefManager.getVal<String>(PrefName.Socks5ProxyPassword)

                Authenticator.setDefault(object : Authenticator() {
                    override fun getPasswordAuthentication(): PasswordAuthentication {
                        return PasswordAuthentication(proxyUsername, proxyPassword.toCharArray())
                    }
                 }
              )
            }
        } else {
            System.clearProperty("socksProxyHost")
            System.clearProperty("socksProxyPort")
            Authenticator.setDefault(null)
        }
    }

    val cookieJar = AndroidCookieJar()

    val client: OkHttpClient = run {
        val builder = OkHttpClient.Builder()
            .cookieJar(cookieJar)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(2, TimeUnit.MINUTES)
            .cache(
                Cache(
                    directory = File(context.cacheDir, "network_cache"),
                    maxSize = 5L * 1024 * 1024, // 5 MiB
                ),
            )
            .addInterceptor { chain ->
                val request = chain.request()
                val path = request.url.encodedPath.lowercase()
                val isMediaSegment = path.endsWith(".ts") ||
                    path.endsWith(".m4s") ||
                    path.endsWith(".m3u8") ||
                    path.endsWith(".mp4") ||
                    path.endsWith(".mkv") ||
                    path.contains("/segment") ||
                    request.header("Range") != null
                val isNoStore = isMediaSegment ||
                    path.endsWith(".jpg") ||
                    path.endsWith(".jpeg") ||
                    path.endsWith(".png") ||
                    path.endsWith(".webp") ||
                    path.endsWith(".avif") ||
                    path.endsWith(".gif")
                if (isNoStore) {
                    chain.proceed(
                        request.newBuilder()
                            .cacheControl(okhttp3.CacheControl.Builder().noStore().build())
                            .build()
                    )
                } else {
                    chain.proceed(request)
                }
            }
            .addInterceptor(UncaughtExceptionInterceptor())
            .addInterceptor(UserAgentInterceptor(::defaultUserAgentProvider))
            .addInterceptor(AnilistInterceptor())
            .addNetworkInterceptor(WebViewProxy.okHttpAddressRecorder)

        class ConsoleLogger : HttpLoggingInterceptor.Logger {
            override fun log(message: String) {
                Logger.log("OkHttp: $message")
            }
        }

        if (PrefManager.getVal<Boolean>(PrefName.VerboseLogging)) {
            val httpLoggingInterceptor = HttpLoggingInterceptor(ConsoleLogger()).apply {
                level = HttpLoggingInterceptor.Level.BASIC
            }
            builder.addNetworkInterceptor(httpLoggingInterceptor)
        }

        builder.addInterceptor(
            CloudflareInterceptor(context, cookieJar, ::defaultUserAgentProvider, ::androidUserAgentProvider),
        )

        when (PrefManager.getVal<Int>(PrefName.DohProvider)) {
            PREF_DOH_CLOUDFLARE -> builder.dohCloudflare()
            PREF_DOH_GOOGLE -> builder.dohGoogle()
            PREF_DOH_ADGUARD -> builder.dohAdGuard()
            PREF_DOH_QUAD9 -> builder.dohQuad9()
            PREF_DOH_ALIDNS -> builder.dohAliDNS()
            PREF_DOH_DNSPOD -> builder.dohDNSPod()
            PREF_DOH_360 -> builder.doh360()
            PREF_DOH_QUAD101 -> builder.dohQuad101()
            PREF_DOH_MULLVAD -> builder.dohMullvad()
            PREF_DOH_CONTROLD -> builder.dohControlD()
            PREF_DOH_NJALLA -> builder.dohNajalla()
            PREF_DOH_SHECAN -> builder.dohShecan()
            PREF_DOH_LIBREDNS -> builder.dohLibreDNS()
        }
      builder.build()
     }

    // Tuned for HLS segment fan-out (~16 workers/host) without oversized pools/radio tail.
    val downloadClient = client.newBuilder()
        .cache(null)
        .dispatcher(
            okhttp3.Dispatcher().apply {
                maxRequests = 96
                maxRequestsPerHost = 20
            },
        )
        .connectionPool(okhttp3.ConnectionPool(40, 45, TimeUnit.SECONDS))
        .retryOnConnectionFailure(true)
        .callTimeout(20, TimeUnit.MINUTES)
        .build()

    /**
     * @deprecated Since extension-lib 1.5
     */
    @Deprecated("The regular client handles Cloudflare by default")
    @Suppress("UNUSED")
    val cloudflareClient: OkHttpClient = client

    val requestClient = Requests(
        client,
        mapOf(
            "User-Agent" to
                    defaultUserAgentProvider()
                        .format(Build.VERSION.RELEASE, Build.MODEL)
        ),
        defaultCacheTime = 6,
        defaultCacheTimeUnit = TimeUnit.HOURS,
        responseParser = Mapper
    )

    companion object {
        fun defaultUserAgentProvider(): String {
            val saved = PrefManager.getVal<String>(PrefName.DefaultUserAgent).trim()
            return if (saved.isBlank() || saved == eu.kanade.tachiyomi.util.system.WebViewUtil.LEGACY_DEFAULT_USER_AGENT) {
                eu.kanade.tachiyomi.util.system.WebViewUtil.defaultUserAgent
            } else {
                saved
            }
        }

        fun androidUserAgentProvider(): String =
            defaultUserAgentProvider().takeIf { "Android" in it && "Chrome/" in it }
                ?: eu.kanade.tachiyomi.util.system.WebViewUtil.defaultUserAgent
    }
}
