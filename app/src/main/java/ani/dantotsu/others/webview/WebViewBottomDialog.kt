package ani.dantotsu.others.webview

import ani.dantotsu.ui.theme.padding
import android.annotation.SuppressLint
import android.os.Bundle
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.FileUrl
import ani.dantotsu.R
import ani.dantotsu.defaultHeaders
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.components.SheetSurface
import ani.dantotsu.ui.theme.PoppinsFamily
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.util.system.setUserAgent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

abstract class WebViewBottomDialog : ComposeBottomSheetFragment() {

    abstract val location: FileUrl

    private var webView: WebView? = null

    abstract val title: String
    abstract val webViewClient: WebViewClient

    var callback: ((Map<String, String>) -> Unit)? = null

    protected var privateCallback: ((Map<String, String>) -> Unit) = {
        callback?.invoke(it)
        webView?.stopLoading()
        dismiss()
    }

    val cookies: CookieManager? = Injekt.get<NetworkHelper>().cookieJar.manager
    //CookieManager.getInstance()

    @SuppressLint("SetJavaScriptEnabled")
    @Composable
    override fun Content() {
        val networkHelper = remember { Injekt.get<NetworkHelper>() }
        val scope = rememberCoroutineScope()
        var showInfoBanner by remember { mutableStateOf(false) }
        var proxyEnabled by remember { mutableStateOf(PrefManager.getVal<Boolean>(PrefName.WebViewProxyEnabled)) }
        var webViewInitialized by remember { mutableStateOf(false) }
        val isProxyReady = rememberWebViewProxyReady(proxyEnabled) {
            webView?.reload()
        }
        if (isProxyReady) webViewInitialized = true

        SheetSurface(handle = false) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        title,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Start,
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 20.sp),
                        modifier = Modifier.weight(1f).padding(MaterialTheme.padding.small),
                    )
                    IconButton(onClick = { showInfoBanner = !showInfoBanner }) {
                        Icon(
                            painterResource(R.drawable.ic_round_info_24),
                            contentDescription = stringResource(R.string.webview_info),
                            tint = if (showInfoBanner || proxyEnabled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    }
                }
                WebViewProxyInfoBanner(
                    visible = showInfoBanner,
                    proxyEnabled = proxyEnabled,
                    onToggleProxy = { enabled ->
                        proxyEnabled = enabled
                        PrefManager.setVal(PrefName.WebViewProxyEnabled, enabled)
                    },
                    onClearCookies = {
                        scope.launch(Dispatchers.IO) {
                            networkHelper.cookieJar.clearForUrl(location.url)
                            withContext(Dispatchers.Main) {
                                snackString(getString(R.string.webview_cookies_cleared))
                                webView?.reload()
                            }
                        }
                    },
                    onDismiss = { showInfoBanner = false },
                )
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (webViewInitialized) {
                        AndroidView(
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    settings.javaScriptEnabled = true
                                    setUserAgent(defaultHeaders["User-Agent"] ?: NetworkHelper.defaultUserAgentProvider())
                                    cookies?.setAcceptThirdPartyCookies(this, true)
                                    webViewClient = this@WebViewBottomDialog.webViewClient
                                    loadUrl(location.url, location.headers)
                                    webView = this
                                }
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        this.dismiss()
    }

    override fun onDestroyView() {
        webView?.apply {
            stopLoading()
            loadUrl("about:blank")
            clearHistory()
            removeAllViews()
            destroy()
        }
        webView = null
        super.onDestroyView()
    }
}
