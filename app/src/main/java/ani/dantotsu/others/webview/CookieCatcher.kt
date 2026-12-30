package ani.dantotsu.others.webview

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Message
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.BuildConfig
import ani.dantotsu.R
import ani.dantotsu.initActivity
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.util.system.getSerializableExtraCompat
import eu.kanade.tachiyomi.util.system.setDefaultSettings
import eu.kanade.tachiyomi.util.system.setUserAgent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class CookieCatcher : AppCompatActivity() {

    private var webViewRef: WebView? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)

        val initialUrl = intent.getStringExtra("url") ?: getString(R.string.cursed_yt)
        val headers = intent
            .getSerializableExtraCompat<HashMap<String, String>>("headers")
            ?: hashMapOf()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val process = Application.getProcessName()
            if (packageName != process) WebView.setDataDirectorySuffix(process)
        }

        val networkHelper = Injekt.get<NetworkHelper>()
        val cookies: CookieManager? = networkHelper.cookieJar.manager
        val ua = headers["User-Agent"] ?: NetworkHelper.defaultUserAgentProvider()
        if (BuildConfig.DEBUG) {
            WebView.setWebContentsDebuggingEnabled(true)
        }

        setContent {
            DantotsuTheme {
                CookieCatcherContent(
                    initialUrl = initialUrl,
                    headers = headers,
                    userAgent = ua,
                    networkHelper = networkHelper,
                    cookies = cookies,
                )
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Composable
    private fun CookieCatcherContent(
        initialUrl: String,
        headers: Map<String, String>,
        userAgent: String,
        networkHelper: NetworkHelper,
        cookies: CookieManager?,
    ) {
        val scope = rememberCoroutineScope()
        var currentUrl by remember { mutableStateOf(initialUrl) }
        var pageTitle by remember { mutableStateOf<String?>(null) }
        var progress by remember { mutableIntStateOf(0) }
        var canGoBack by remember { mutableStateOf(false) }
        var showInfoBanner by remember { mutableStateOf(false) }
        var infoDismissed by remember { mutableStateOf(false) }
        var proxyEnabled by remember { mutableStateOf(PrefManager.getVal<Boolean>(PrefName.WebViewProxyEnabled)) }
        var webViewInitialized by remember { mutableStateOf(false) }
        var isActive by remember { mutableStateOf(true) }
        var popupWebView by remember { mutableStateOf<WebView?>(null) }
        var popupUrl by remember { mutableStateOf<String?>(null) }

        androidx.compose.runtime.DisposableEffect(Unit) {
            onDispose {
                isActive = false
                disposeWebView(popupWebView)
                popupWebView = null
                popupUrl = null
            }
        }

        val isProxyReady = rememberWebViewProxyReady(proxyEnabled) { webViewRef?.reload() }
        if (isProxyReady) webViewInitialized = true

        BackHandler(popupWebView != null || canGoBack) {
            val activePopup = popupWebView
            if (activePopup == null) {
                webViewRef?.goBack()
            } else if (!handlePopupBack(activePopup, cookies)) {
                popupWebView = null
                popupUrl = null
            }
        }

        Column(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .navigationBarsPadding()
                .imePadding(),
        ) {
            WebViewHeaderBar(
                title = resolveWebViewTitle(pageTitle, popupUrl, currentUrl),
                subtitle = popupUrl ?: currentUrl,
                progress = progress,
                showInfoActive = showInfoBanner || proxyEnabled,
                onClose = { flushAndFinish(cookies, networkHelper) },
                onRefresh = { webViewRef?.reload() },
                onToggleInfo = {
                    showInfoBanner = !showInfoBanner
                    if (!showInfoBanner) infoDismissed = true
                },
            )
            WebViewProxyInfoBanner(
                visible = showInfoBanner,
                proxyEnabled = proxyEnabled,
                onToggleProxy = { enabled ->
                    proxyEnabled = enabled
                    PrefManager.setVal(PrefName.WebViewProxyEnabled, enabled)
                },
                onClearCookies = { clearSiteCookies(scope, currentUrl, networkHelper) },
                onDismiss = {
                    showInfoBanner = false
                    infoDismissed = true
                },
            )
            WebViewStage(
                webViewInitialized = webViewInitialized,
                popupWebView = popupWebView,
                initialUrl = initialUrl,
                headers = headers,
                userAgent = userAgent,
                cookies = cookies,
                isActive = { isActive },
                onProgress = { progress = it },
                onTitle = { pageTitle = it },
                onPageFinished = { view, finishedUrl ->
                    finishedUrl?.let { currentUrl = it }
                    canGoBack = view?.canGoBack() == true
                    cookies?.flush()
                    maybeShowCloudflareBanner(view, infoDismissed, showInfoBanner) { showInfoBanner = true }
                },
                getPopup = { popupWebView },
                onOpenPopup = { popupWebView = it },
                setPopupUrl = { popupUrl = it },
                onClosePopup = { window ->
                    if (window == null || popupWebView === window) {
                        popupWebView = null
                        popupUrl = null
                    }
                },
            )
        }
    }

    private fun disposeWebView(view: WebView?) {
        view?.apply {
            stopLoading()
            removeAllViews()
            destroy()
        }
    }

    private fun handlePopupBack(popup: WebView, cookies: CookieManager?): Boolean {
        if (popup.canGoBack()) {
            popup.goBack()
            return true
        }
        popup.stopLoading()
        popup.destroy()
        cookies?.flush()
        return false
    }

    private fun resolveWebViewTitle(pageTitle: String?, popupUrl: String?, currentUrl: String): String =
        pageTitle?.takeIf { it.isNotBlank() } ?: (popupUrl ?: currentUrl)

    private fun flushAndFinish(cookies: CookieManager?, networkHelper: NetworkHelper) {
        cookies?.flush()
        networkHelper.cookieJar.flush()
        finish()
    }

    private fun clearSiteCookies(
        scope: kotlinx.coroutines.CoroutineScope,
        targetUrl: String,
        networkHelper: NetworkHelper,
    ) {
        scope.launch(Dispatchers.IO) {
            networkHelper.cookieJar.clearForUrl(targetUrl)
            withContext(Dispatchers.Main) {
                snackString(getString(R.string.webview_cookies_cleared))
                webViewRef?.reload()
            }
        }
    }

    private fun maybeShowCloudflareBanner(
        view: WebView?,
        infoDismissed: Boolean,
        showInfoBanner: Boolean,
        onDetected: () -> Unit,
    ) {
        if (infoDismissed || showInfoBanner || view == null) return
        detectCloudflareBanner(view) { detected ->
            if (detected && !infoDismissed) onDetected()
        }
    }

    @Composable
    private fun androidx.compose.foundation.layout.ColumnScope.WebViewStage(
        webViewInitialized: Boolean,
        popupWebView: WebView?,
        initialUrl: String,
        headers: Map<String, String>,
        userAgent: String,
        cookies: CookieManager?,
        isActive: () -> Boolean,
        onProgress: (Int) -> Unit,
        onTitle: (String?) -> Unit,
        onPageFinished: (WebView?, String?) -> Unit,
        getPopup: () -> WebView?,
        onOpenPopup: (WebView) -> Unit,
        setPopupUrl: (String?) -> Unit,
        onClosePopup: (WebView?) -> Unit,
    ) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (webViewInitialized) {
                AndroidView(
                    factory = { ctx ->
                        createMainWebView(
                            ctx = ctx,
                            initialUrl = initialUrl,
                            headers = headers,
                            userAgent = userAgent,
                            cookies = cookies,
                            onProgress = onProgress,
                            onTitle = onTitle,
                            onPageFinished = onPageFinished,
                            onRenderGone = { if (isActive()) { finish(); true } else true },
                            onOpenPopup = onOpenPopup,
                            getPopup = getPopup,
                            setPopupUrl = setPopupUrl,
                            onClosePopup = onClosePopup,
                        )
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            popupWebView?.let { child ->
                PopupWebViewOverlay(
                    child = child,
                    onClose = {
                        child.stopLoading()
                        child.destroy()
                        onClosePopup(child)
                        cookies?.flush()
                    },
                )
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createMainWebView(
        ctx: android.content.Context,
        initialUrl: String,
        headers: Map<String, String>,
        userAgent: String,
        cookies: CookieManager?,
        onProgress: (Int) -> Unit,
        onTitle: (String?) -> Unit,
        onPageFinished: (WebView?, String?) -> Unit,
        onRenderGone: () -> Boolean,
        onOpenPopup: (WebView) -> Unit,
        getPopup: () -> WebView?,
        setPopupUrl: (String?) -> Unit,
        onClosePopup: (WebView?) -> Unit,
    ): WebView = WebView(ctx).apply {
        cookies?.setAcceptThirdPartyCookies(this, true)
        setDefaultSettings()
        setUserAgent(userAgent)
        settings.setSupportMultipleWindows(true)
        settings.javaScriptCanOpenWindowsAutomatically = true
        webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) = onProgress(newProgress)
            override fun onReceivedTitle(view: WebView?, title: String?) = onTitle(title)
            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?,
            ): Boolean {
                if (!isUserGesture) return false
                val parentCtx = view?.context ?: return false
                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                getPopup()?.apply {
                    stopLoading()
                    destroy()
                }
                val child = createPopupWebView(parentCtx, userAgent, cookies, getPopup, setPopupUrl, onClosePopup)
                onOpenPopup(child)
                transport.webView = child
                resultMsg.sendToTarget()
                return true
            }
        }
        webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                super.onPageFinished(view, finishedUrl)
                onPageFinished(view, finishedUrl)
            }

            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean = onRenderGone()
        }
        loadUrl(initialUrl, headers)
        webViewRef = this
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createPopupWebView(
        ctx: android.content.Context,
        userAgent: String,
        cookies: CookieManager?,
        getPopup: () -> WebView?,
        setPopupUrl: (String?) -> Unit,
        onClosePopup: (WebView?) -> Unit,
    ): WebView = WebView(ctx).apply {
        cookies?.setAcceptThirdPartyCookies(this, true)
        setDefaultSettings()
        setUserAgent(userAgent)
        webChromeClient = object : WebChromeClient() {
            override fun onCloseWindow(window: WebView?) {
                window?.destroy()
                onClosePopup(window)
                cookies?.flush()
            }
        }
        webViewClient = object : WebViewClient() {
            override fun onPageFinished(v: WebView?, url: String?) {
                if (getPopup() === v) setPopupUrl(url)
                cookies?.flush()
            }
        }
    }

    @Composable
    private fun PopupWebViewOverlay(child: WebView, onClose: () -> Unit) {
        androidx.compose.runtime.key(child) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                AndroidView(factory = { child }, modifier = Modifier.fillMaxSize())
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f), androidx.compose.foundation.shape.CircleShape),
                ) {
                    Icon(
                        painterResource(R.drawable.ic_round_close_24),
                        contentDescription = stringResource(R.string.close),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }

    @Composable
    private fun WebViewHeaderBar(
        title: String,
        subtitle: String,
        progress: Int,
        showInfoActive: Boolean,
        onClose: () -> Unit,
        onRefresh: () -> Unit,
        onToggleInfo: () -> Unit,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .statusBarsPadding(),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(
                        painterResource(R.drawable.ic_round_close_24),
                        contentDescription = stringResource(R.string.close),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    Text(
                        title,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
                    )
                    if (subtitle != title) {
                        Text(
                            subtitle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(fontFamily = PoppinsFamily, fontSize = 11.sp),
                        )
                    }
                }
                IconButton(onClick = onRefresh) {
                    Icon(
                        painterResource(R.drawable.ic_round_refresh_24),
                        contentDescription = stringResource(R.string.webview_reload),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                IconButton(onClick = onToggleInfo) {
                    Icon(
                        painterResource(R.drawable.ic_round_info_24),
                        contentDescription = stringResource(R.string.webview_info),
                        tint = if (showInfoActive) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                }
            }
            if (progress in 1..99) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    private fun detectCloudflareBanner(view: WebView, onResult: (Boolean) -> Unit) {
        val script = "(function(){var h=document.documentElement?document.documentElement.innerHTML:'';" +
            "return h.indexOf('_cf_chl_opt')!==-1||h.indexOf('Ray ID')!==-1||h.indexOf('cf-turnstile')!==-1;})()"
        view.evaluateJavascript(script) { result ->
            onResult(result == "true")
        }
    }

    override fun onPause() {
        super.onPause()
        Injekt.get<NetworkHelper>().cookieJar.flush()
    }

    override fun onDestroy() {
        Injekt.get<NetworkHelper>().cookieJar.flush()
        webViewRef?.apply {
            stopLoading()
            loadUrl("about:blank")
            clearHistory()
            removeAllViews()
            destroy()
        }
        webViewRef = null
        super.onDestroy()
    }

    companion object {
        /**
         * Resolves a source-level WebView URL using Keiyoushi's [getHomeUrl] when implemented
         * (either directly on [HttpSource]/[AnimeHttpSource] or reflectively on custom sources),
         * falling back to `baseUrl` only when `getHomeUrl()` is absent or blank.
         */
        fun resolveSourceHomeUrl(source: Any?): String? {
            if (source == null) return null
            val fromHttp = when (source) {
                is eu.kanade.tachiyomi.source.online.HttpSource ->
                    runCatching { source.getHomeUrl() }.getOrNull()?.takeIf { it.isNotBlank() } ?: source.baseUrl
                is eu.kanade.tachiyomi.animesource.online.AnimeHttpSource ->
                    runCatching { source.getHomeUrl() }.getOrNull()?.takeIf { it.isNotBlank() } ?: source.baseUrl
                else -> {
                    val home = runCatching { source.javaClass.getMethod("getHomeUrl").invoke(source) as? String }
                        .getOrNull()?.takeIf { it.isNotBlank() }
                    home ?: runCatching { source.javaClass.getMethod("getBaseUrl").invoke(source) as? String }
                        .getOrNull()?.takeIf { it.isNotBlank() }
                }
            }
            return fromHttp?.takeIf { it.isNotBlank() }
        }

        fun sourceHeadersMap(source: Any?): HashMap<String, String> {
            val hdrs = when (source) {
                is eu.kanade.tachiyomi.source.online.HttpSource -> runCatching { source.headers }.getOrNull()
                is eu.kanade.tachiyomi.animesource.online.AnimeHttpSource -> runCatching { source.headers }.getOrNull()
                else -> null
            } ?: return hashMapOf()
            return runCatching {
                HashMap(hdrs.toMultimap().mapValues { it.value.firstOrNull().orEmpty() })
            }.getOrDefault(hashMapOf())
        }

        fun openSourceWebView(context: Context, source: Any?): Boolean {
            if (!eu.kanade.tachiyomi.util.system.WebViewUtil.supportsWebView(context)) {
                ani.dantotsu.toast(R.string.webview_not_installed)
                return false
            }
            val url = resolveSourceHomeUrl(source) ?: return false
            val intent = Intent(context, CookieCatcher::class.java)
                .putExtra("url", url)
                .putExtra("headers", sourceHeadersMap(source))
            context.startActivity(intent)
            return true
        }
    }
}
