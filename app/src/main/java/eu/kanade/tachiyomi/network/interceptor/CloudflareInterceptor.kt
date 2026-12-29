package eu.kanade.tachiyomi.network.interceptor

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebView
import androidx.core.content.ContextCompat
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.Logger
import eu.kanade.tachiyomi.network.AndroidCookieJar
import eu.kanade.tachiyomi.network.WebViewProxy
import eu.kanade.tachiyomi.util.system.WebViewClientCompat
import okhttp3.Cookie
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch

class CloudflareInterceptor(
    private val context: Context,
    private val cookieManager: AndroidCookieJar,
    defaultUserAgentProvider: () -> String,
    private val androidUserAgentProvider: () -> String = defaultUserAgentProvider,
) : WebViewInterceptor(context, defaultUserAgentProvider) {

    private val executor = ContextCompat.getMainExecutor(context)
    private val refusedSourceUaHosts = ConcurrentHashMap.newKeySet<String>()
    private val hostLocks = ConcurrentHashMap<String, java.util.concurrent.locks.ReentrantLock>()
    private val recentFailedHosts = ConcurrentHashMap<String, Long>()

    override fun shouldIntercept(response: Response): Boolean {
        if (response.request.url.host.contains("anilist.co")) return false
        if (response.code !in ERROR_CODES) return false

        val isCloudflareServer = response.header("Server") in SERVER_CHECK ||
            response.header("cf-ray") != null ||
            response.header("cf-mitigated") != null

        if (!isCloudflareServer) return false

        val bodyString = runCatching { response.peekBody(Long.MAX_VALUE).string() }.getOrNull().orEmpty()
        return bodyString.contains("challenge-error-title") ||
            bodyString.contains("challenge-error-text") ||
            bodyString.contains("challenge-running") ||
            bodyString.contains("turnstile-wrapper") ||
            bodyString.contains("window._cf_chl_opt") ||
            bodyString.contains("Just a moment...") ||
            bodyString.contains("Attention Required! | Cloudflare") ||
            bodyString.contains("cf-turnstile") ||
            bodyString.contains("cf-browser-verification")
    }

    override fun intercept(
        chain: Interceptor.Chain,
        request: Request,
        response: Response,
    ): Response {
        try {
            response.close()
            if (chain.call().isCanceled()) throw IOException("Canceled")

            // The site may have redirected before challenging; solve on that final URL/origin.
            val challenged = response.request
            val host = challenged.url.host
            ensureNotInFailureCooldown(host)

            // Retry with existing clearance / Android UA outside the lock first so parallel
            // requests don't serialize when cookies already satisfy the challenge.
            tryExistingClearance(chain, request, challenged, response)?.let {
                recentFailedHosts.remove(host)
                return it
            }

            return solveWithHostLock(chain, request, response, challenged, host)
        } catch (e: CloudflareBypassException) {
            throw IOException("Failed to bypass Cloudflare", e)
        } catch (e: Exception) {
            if (e is InterruptedException) Thread.currentThread().interrupt()
            throw if (e is IOException) e else IOException(e)
        }
    }

    private fun solveWithHostLock(
        chain: Interceptor.Chain,
        request: Request,
        response: Response,
        challenged: Request,
        host: String,
    ): Response {
        val lock = hostLocks.computeIfAbsent(host) { java.util.concurrent.locks.ReentrantLock() }
        acquireHostLock(lock, chain.call())
        try {
            ensureNotInFailureCooldown(host)
            tryExistingClearance(chain, request, challenged, response)?.let {
                recentFailedHosts.remove(host)
                return it
            }
            return attemptAllUserAgents(chain, request, challenged, host).also {
                recentFailedHosts.remove(host)
            }
        } finally {
            lock.unlock()
        }
    }

    private fun attemptAllUserAgents(
        chain: Interceptor.Chain,
        request: Request,
        challenged: Request,
        host: String,
    ): Response {
        val sourceUa = request.header("User-Agent")
        val androidUa = androidUserAgentProvider()
        val candidateUas = buildChallengeUserAgents(sourceUa, androidUa, host)

        var lastError: CloudflareBypassException? = null
        for (ua in candidateUas) {
            if (chain.call().isCanceled()) throw IOException("Canceled")
            try {
                attemptWithUserAgent(chain, request, challenged, ua, sourceUa, androidUa)?.let { return it }
            } catch (e: CloudflareBypassException) {
                lastError = e
            }
        }
        recentFailedHosts[host] = System.currentTimeMillis()
        throw lastError ?: CloudflareBypassException(isRejected = false)
    }

    private fun ensureNotInFailureCooldown(host: String) {
        val failedAt = recentFailedHosts[host] ?: return
        if (System.currentTimeMillis() - failedAt < 30_000L) {
            throw CloudflareBypassException(isRejected = false)
        }
        recentFailedHosts.remove(host, failedAt)
    }

    private fun acquireHostLock(lock: java.util.concurrent.locks.ReentrantLock, call: okhttp3.Call) {
        if (call.isCanceled()) throw IOException("Canceled")
        while (!lock.tryLock(200, java.util.concurrent.TimeUnit.MILLISECONDS)) {
            if (call.isCanceled()) throw IOException("Canceled")
        }
    }

    private fun attemptWithUserAgent(
        chain: Interceptor.Chain,
        request: Request,
        challenged: Request,
        ua: String?,
        sourceUa: String?,
        androidUa: String?,
    ): Response? {
        val targetRequest = challenged.withUserAgent(ua)
        val currentClearance = clearanceFor(targetRequest.url)
        // A prior solve with Android UA leaves a valid cookie, while a new request starting
        // with source UA gets 403; try the fallback UA directly before re-solving or deleting.
        if (ua != sourceUa && currentClearance != null) {
            val uaRetry = chain.proceed(request.withUserAgent(ua))
            if (!shouldIntercept(uaRetry)) {
                markHostRefusesSourceUa(challenged.url.host, ua, sourceUa, androidUa)
                return uaRetry
            }
            uaRetry.close()
        }
        solveChallenge(targetRequest, currentClearance, ua)
        val retried = chain.proceed(request.withUserAgent(ua))
        if (!shouldIntercept(retried)) {
            markHostRefusesSourceUa(challenged.url.host, ua, sourceUa, androidUa)
            return retried
        }
        retried.close()
        return null
    }

    private fun markHostRefusesSourceUa(host: String, usedUa: String?, sourceUa: String?, androidUa: String?) {
        if (usedUa == androidUa && !isAndroidChrome(sourceUa)) {
            refusedSourceUaHosts += host
        }
    }

    private fun tryExistingClearance(
        chain: Interceptor.Chain,
        originalRequest: Request,
        challenged: Request,
        response: Response,
    ): Response? {
        val sentRequest = response.networkResponse?.request ?: return null
        val sentClearance = sentRequest.header("Cookie").orEmpty()
            .split(";")
            .map { it.trim() }
            .firstOrNull { it.startsWith("cf_clearance=") }
            ?.substringAfter("=")
        val currentClearance = clearanceFor(challenged.url)?.value ?: return null
        val retryReq = if (challenged.url.host in refusedSourceUaHosts) {
            originalRequest.withUserAgent(androidUserAgentProvider())
        } else {
            originalRequest
        }
        val sentUa = sentRequest.header("User-Agent")
        val retryUa = retryReq.header("User-Agent")
        if (currentClearance == sentClearance && sentUa == retryUa) return null
        val retried = chain.proceed(retryReq)
        if (!shouldIntercept(retried)) return retried
        retried.close()
        return null
    }

    private fun solveChallenge(targetRequest: Request, priorClearance: Cookie?, userAgent: String?) {
        if (PrefManager.getVal<Boolean>(PrefName.WebViewProxyEnabled)) {
            WebViewProxy.acquireBlocking().use {
                resolveWithWebView(targetRequest, priorClearance, userAgent)
            }
        } else {
            resolveWithWebView(targetRequest, priorClearance, userAgent)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun resolveWithWebView(
        originalRequest: Request,
        oldCookie: Cookie?,
        userAgentOverride: String?,
    ) {
        val latch = CountDownLatch(1)
        var webview: WebView? = null
        var challengeFound = false
        var challengeFailed = false
        var cloudflareBypassed = false
        var interruption: InterruptedException? = null

        val origRequestUrl = originalRequest.url.toString()
        val origHttpUrl = originalRequest.url
        val headers = parseHeaders(originalRequest.headers)

        fun executeCatching(block: () -> Unit) = executor.execute {
            try {
                block()
            } catch (e: Throwable) {
                Logger.log("Cloudflare WebView error (${origHttpUrl.host}): ${e.message}")
                challengeFailed = true
                latch.countDown()
            }
        }

        executeCatching {
            val wv = createWebView(originalRequest, userAgentOverride)
            webview = wv
            wv.webViewClient = object : WebViewClientCompat() {
                override fun onPageFinished(view: WebView, url: String) {
                    val nowCleared = clearanceFor(origHttpUrl)?.let { it != oldCookie } == true
                    if (nowCleared) {
                        cookieManager.flush()
                        cloudflareBypassed = true
                        latch.countDown()
                    } else if (url == origRequestUrl && !challengeFound) {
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
                            challengeFound = true
                        } else {
                            challengeFailed = true
                            latch.countDown()
                        }
                    }
                }

                override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                    challengeFailed = true
                    latch.countDown()
                    return true
                }
            }
            wv.loadUrl(origRequestUrl, headers)
        }

        try {
            latch.awaitFor30Seconds()
        } catch (e: InterruptedException) {
            interruption = e
        } finally {
            executeCatching { webview?.stopLoading() }
            executeCatching { webview?.destroy() }
        }

        if (interruption != null) {
            Thread.currentThread().interrupt()
            throw interruption
        }

        if (!cloudflareBypassed) {
            // Keep a clearance earned manually in the WebView screen while background solve timed out.
            if (!challengeFailed && clearanceFor(origHttpUrl)?.let { it != oldCookie } == true) {
                return
            }
            cookieManager.remove(origHttpUrl, COOKIE_NAMES, 0)
            throw CloudflareBypassException(isRejected = challengeFailed)
        }
    }

    private fun clearanceFor(url: HttpUrl): Cookie? =
        cookieManager.get(url).firstOrNull { it.name == "cf_clearance" }

    private fun buildChallengeUserAgents(sourceUa: String?, androidUa: String, host: String): List<String?> =
        when {
            isAndroidChrome(sourceUa) -> listOf(sourceUa)
            host in refusedSourceUaHosts -> listOf(androidUa)
            else -> listOf(sourceUa, androidUa)
        }
}

private fun isAndroidChrome(userAgent: String?): Boolean =
    userAgent != null && "Android" in userAgent && "Chrome/" in userAgent

private fun Request.withUserAgent(userAgent: String?): Request {
    if (userAgent == null || userAgent == header("User-Agent")) return this
    val builder = newBuilder().header("User-Agent", userAgent)
    headers.names()
        .filter { it.startsWith("Sec-CH-UA", ignoreCase = true) }
        .forEach(builder::removeHeader)
    return builder.build()
}

private val ERROR_CODES = listOf(403, 503)
private val SERVER_CHECK = arrayOf("cloudflare-nginx", "cloudflare")
private val COOKIE_NAMES = listOf("cf_clearance")

class CloudflareBypassException(val isRejected: Boolean = false) : Exception()
