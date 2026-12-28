package eu.kanade.tachiyomi.network

import android.webkit.CookieManager
import ani.dantotsu.snackString
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

class AndroidCookieJar : CookieJar {

    val manager: CookieManager? = try {
        CookieManager.getInstance()
    } catch (e: Exception) {
        snackString("Webview is outdated, please update your webview")
        null
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val urlString = url.toString()

        cookies.forEach { manager?.setCookie(urlString, it.toString()) }
        manager?.flush()
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        return get(url)
    }

    fun get(url: HttpUrl): List<Cookie> {
        val cookies = manager?.getCookie(url.toString())

        return if (!cookies.isNullOrEmpty()) {
            cookies.split(";").mapNotNull { Cookie.parse(url, it) }
        } else {
            emptyList()
        }
    }

    fun remove(url: HttpUrl, cookieNames: List<String>? = null, maxAge: Int = -1): Int {
        val urlString = url.toString()
        val cookies = manager?.getCookie(urlString) ?: return 0

        fun List<String>.filterNames(): List<String> {
            return if (cookieNames != null) {
                this.filter { it in cookieNames }
            } else {
                this
            }
        }

        val count = cookies.split(";")
            .map { it.substringBefore("=").trim() }
            .filterNames()
            .onEach {
                manager.setCookie(urlString, "$it=;Max-Age=$maxAge")
                if (maxAge <= 0) expireOnSite(manager, url, it, maxAge)
            }
            .count()
        manager.flush()
        return count
    }

    /**
     * Sites set cookies like `cf_clearance` on their parent domain and root path, so expiring
     * only the request URL leaves those intact.
     */
    private fun expireOnSite(manager: CookieManager, url: HttpUrl, name: String, maxAge: Int) {
        val urlString = url.toString()
        val attributes = "Max-Age=$maxAge;Path=/" + if (url.isHttps) ";Secure" else ""
        fun expire(domain: String) {
            manager.setCookie(urlString, "$name=;$attributes$domain")
            // Cloudflare also partitions its clearance; partitioned cookies can only be replaced by partitioned ones.
            if (url.isHttps) {
                manager.setCookie(urlString, "$name=;$attributes$domain;SameSite=None;Partitioned")
            }
        }
        expire(domain = "")

        val siteDomain = url.topPrivateDomain() ?: return
        var domain = url.host
        while (true) {
            expire(domain = ";Domain=$domain")
            if (domain == siteDomain || '.' !in domain) break
            domain = domain.substringAfter('.')
        }
    }

    fun clearForUrl(urlString: String): Int {
        val url = urlString.toHttpUrlOrNull() ?: return 0
        return remove(url, cookieNames = null, maxAge = 0)
    }

    fun removeAll() {
        manager?.removeAllCookies {
            manager.flush()
        }
    }

    fun flush() {
        manager?.flush()
    }
}
