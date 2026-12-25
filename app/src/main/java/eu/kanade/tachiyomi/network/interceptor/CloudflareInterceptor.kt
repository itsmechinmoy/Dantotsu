package eu.kanade.tachiyomi.network.interceptor

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.WebView
import androidx.core.content.ContextCompat
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import eu.kanade.tachiyomi.network.AndroidCookieJar
import eu.kanade.tachiyomi.network.WebViewProxy
import eu.kanade.tachiyomi.util.system.WebViewClientCompat
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.CountDownLatch

class CloudflareInterceptor(
    private val context: Context,
    private val cookieManager: AndroidCookieJar,
    defaultUserAgentProvider: () -> String,
) : WebViewInterceptor(context, defaultUserAgentProvider) {

    private val executor = ContextCompat.getMainExecutor(context)

    override fun shouldIntercept(response: Response): Boolean {
        if (response.request.url.host.contains("anilist.co")) return false
        if (response.code !in ERROR_CODES) return false

        val isCloudflareServer = response.header("Server") in SERVER_CHECK ||
                response.header("cf-ray") != null ||
                response.header("cf-mitigated") != null

        if (!isCloudflareServer) return false

        val bodyString = runCatching { response.peekBody(Long.MAX_VALUE).string() }.getOrNull().orEmpty()
        val isCloudflareContent = bodyString.contains("challenge-error-title") ||
                bodyString.contains("challenge-error-text") ||
                bodyString.contains("challenge-running") ||
                bodyString.contains("turnstile-wrapper") ||
                bodyString.contains("window._cf_chl_opt") ||
                bodyString.contains("Just a moment...") ||
                bodyString.contains("Attention Required! | Cloudflare") ||
                bodyString.contains("cf-turnstile") ||
                bodyString.contains("cf-browser-verification")

        return isCloudflareContent
    }



    override fun intercept(
        chain: Interceptor.Chain,
        request: Request,
        response: Response
    ): Response {
        try {
            response.close()
            tryExistingClearance(chain, request, response)?.let { return it }
            cookieManager.remove(request.url, COOKIE_NAMES, 0)
            val oldCookie = cookieManager.get(request.url)
                .firstOrNull { it.name == "cf_clearance" }
            if (PrefManager.getVal<Boolean>(PrefName.WebViewProxyEnabled)) {
                WebViewProxy.acquireBlocking().use {
                    resolveWithWebView(request, oldCookie)
                }
            } else {
                resolveWithWebView(request, oldCookie)
            }

            return chain.proceed(request)
        }
        // Because OkHttp's enqueue only handles IOExceptions, wrap the exception so that
        // we don't crash the entire app
        catch (e: CloudflareBypassException) {
            throw IOException("Failed to bypass Cloudflare")
        } catch (e: Exception) {
            throw IOException(e)
        }
    }

    private fun tryExistingClearance(
        chain: Interceptor.Chain,
        request: Request,
        response: Response,
    ): Response? {
        val sentRequest = response.networkResponse?.request ?: return null
        val sentClearance = sentRequest.header("Cookie").orEmpty()
            .split(";")
            .map { it.trim() }
            .firstOrNull { it.startsWith("cf_clearance=") }
            ?.substringAfter("=")
        val currentClearance = cookieManager.get(request.url)
            .firstOrNull { it.name == "cf_clearance" }
            ?.value
            ?: return null
        if (currentClearance == sentClearance) return null
        val retried = chain.proceed(request)
        if (!shouldIntercept(retried)) return retried
        retried.close()
        return null
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun resolveWithWebView(originalRequest: Request, oldCookie: Cookie?) {
        // We need to lock this thread until the WebView finds the challenge solution url, because
        // OkHttp doesn't support asynchronous interceptors.
        val latch = CountDownLatch(1)

        var webview: WebView? = null

        var challengeFound = false
        var cloudflareBypassed = false

        val origRequestUrl = originalRequest.url.toString()
        val headers = parseHeaders(originalRequest.headers)

        executor.execute {
            webview = createWebView(originalRequest)

            webview.webViewClient = object : WebViewClientCompat() {
                override fun onPageFinished(view: WebView, url: String) {
                    fun isCloudFlareBypassed(): Boolean {
                        return cookieManager.get(origRequestUrl.toHttpUrl())
                            .firstOrNull { it.name == "cf_clearance" }
                            .let { it != null && it != oldCookie }
                    }

                    if (isCloudFlareBypassed()) {
                        cookieManager.flush()
                        cloudflareBypassed = true
                        latch.countDown()
                    }

                    if (url == origRequestUrl && !challengeFound) {
                        // The first request didn't return the challenge, abort.
                        latch.countDown()
                    }
                }

                override fun onReceivedErrorCompat(
                    view: WebView,
                    errorCode: Int,
                    description: String?,
                    failingUrl: String,
                    isMainFrame: Boolean,
                ) {
                    if (isMainFrame) {
                        if (errorCode in ERROR_CODES) {
                            // Found the Cloudflare challenge page.
                            challengeFound = true
                        } else {
                            // Unlock thread, the challenge wasn't found.
                            latch.countDown()
                        }
                    }
                }
            }

            webview.loadUrl(origRequestUrl, headers)
        }

        latch.awaitFor30Seconds()

        executor.execute {
            webview?.run {
                stopLoading()
                destroy()
            }
        }

        // Throw exception if we failed to bypass Cloudflare
        if (!cloudflareBypassed) {
            throw CloudflareBypassException()
        }
    }
}

private val ERROR_CODES = listOf(403, 503)
private val SERVER_CHECK = arrayOf("cloudflare-nginx", "cloudflare")
private val COOKIE_NAMES = listOf("cf_clearance")

class CloudflareBypassException : Exception()
