package ani.dantotsu.connections.discord

import android.annotation.SuppressLint
import android.app.Application.getProcessName
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.startMainActivity
import ani.dantotsu.themes.ThemeManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

class Login : AppCompatActivity() {

    private var webView: WebView? = null
    private val handled = AtomicBoolean(false)

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        ThemeManager(this).applyTheme()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val process = getProcessName()
            if (packageName != process) WebView.setDataDirectorySuffix(process)
        }

        val wv = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.databaseEnabled = true
            settings.domStorageEnabled = true
            attachTokenBridge(this)
        }
        webView = wv
        setContentView(wv)

        wv.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (isDiscordUrl(url)) {
                    view?.evaluateJavascript(TOKEN_CAPTURE_SCRIPT, null)
                }
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?,
            ): Boolean {
                val targetUrl = request?.url?.toString()
                if (isDiscordUrl(targetUrl)) {
                    view?.postDelayed({
                        if (isDiscordUrl(view.url)) view.evaluateJavascript(TOKEN_CAPTURE_SCRIPT, null)
                    }, 600)
                }
                return false
            }

            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                if (!isFinishing && !isDestroyed) finish()
                return true
            }
        }

        wv.loadUrl("https://discord.com/login")
    }

    override fun onDestroy() {
        webView?.apply {
            detachTokenBridge(this)
            stopLoading()
            destroy()
        }
        webView = null
        super.onDestroy()
    }

    private fun attachTokenBridge(view: WebView) {
        if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.WEB_MESSAGE_LISTENER)) {
            androidx.webkit.WebViewCompat.addWebMessageListener(
                view,
                DISCORD_BRIDGE_NAME,
                setOf("https://discord.com", "https://*.discord.com"),
            ) { _, message, sourceOrigin, isMainFrame, _ ->
                if (!isMainFrame || !isDiscordUrl(sourceOrigin.toString())) {
                    return@addWebMessageListener
                }
                handleCapturedToken(message.data)
            }
        } else {
            view.addJavascriptInterface(TokenBridge(), DISCORD_BRIDGE_NAME)
        }
    }

    private fun detachTokenBridge(view: WebView) {
        if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.WEB_MESSAGE_LISTENER)) {
            androidx.webkit.WebViewCompat.removeWebMessageListener(view, DISCORD_BRIDGE_NAME)
        } else {
            view.removeJavascriptInterface(DISCORD_BRIDGE_NAME)
        }
    }

    private fun handleCapturedToken(raw: String?) {
        val token = unwrapToken(raw) ?: return
        runOnUiThread {
            if (!isDiscordUrl(webView?.url)) return@runOnUiThread
            if (!handled.compareAndSet(false, true)) return@runOnUiThread
            login(token)
        }
    }

    private inner class TokenBridge {
        @JavascriptInterface
        fun onToken(raw: String?) {
            handleCapturedToken(raw)
        }
    }

    private fun isDiscordUrl(url: String?): Boolean {
        val host = url?.let { runCatching { Uri.parse(it).host?.lowercase() }.getOrNull() } ?: return false
        return host == "discord.com" || host.endsWith(".discord.com")
    }

    private fun unwrapToken(raw: String?): String? {
        val cleaned = raw?.trim()?.trim('"')?.trim() ?: return null
        if (cleaned.isEmpty() || cleaned == "null" || cleaned == "undefined" || cleaned.length < 24) {
            return null
        }
        return cleaned
    }

    private fun login(token: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            val result = Discord.verifyToken(token)
            withContext(Dispatchers.Main) {
                if (result !is Discord.VerifyResult.Success) {
                    Toast.makeText(this@Login, R.string.discord_login_failed, Toast.LENGTH_SHORT).show()
                    finish()
                    return@withContext
                }
                Toast.makeText(this@Login, R.string.logged_in, Toast.LENGTH_SHORT).show()
                finish()
                startMainActivity(this@Login)
            }
        }
    }

    companion object {
        private val TOKEN_CAPTURE_SCRIPT = """
            (function() {
              function isDiscordHost() {
                var h = (window.location && window.location.hostname || '').toLowerCase();
                return h === 'discord.com' || h.slice(-12) === '.discord.com';
              }
              function isSameDiscordUrl(u) {
                if (!u) return false;
                if (u.charAt(0) === '/' && u.charAt(1) !== '/') return true;
                try {
                  var p = new URL(u, window.location.href);
                  var h = p.hostname.toLowerCase();
                  return h === 'discord.com' || h.slice(-12) === '.discord.com';
                } catch (_) { return false; }
              }
              if (!isDiscordHost()) return;
              if (window.__dantotsuDiscordInstalled) return;
              window.__dantotsuDiscordInstalled = true;
              function unwrap(v) {
                if (typeof v !== 'string') return null;
                var s = v.replace(/^"|"${'$'}/g, '').trim();
                if (!s || s === 'null' || s === 'undefined' || s.length < 24 || s.indexOf('Bearer ') === 0) return null;
                return s;
              }
              function readIframeToken() {
                try {
                  if (window.localStorage) {
                    var direct = unwrap(window.localStorage.getItem('token'));
                    if (direct) return direct;
                  }
                } catch (_) {}
                var frame = null;
                try {
                  frame = document.createElement('iframe');
                  frame.style.display = 'none';
                  (document.body || document.documentElement).appendChild(frame);
                  var st = frame.contentWindow && frame.contentWindow.localStorage;
                  return st ? unwrap(st.getItem('token')) : null;
                } catch (_) {
                  return null;
                } finally {
                  if (frame && frame.parentNode) frame.parentNode.removeChild(frame);
                }
              }
              function notify(explicit) {
                if (!isDiscordHost() || window.__dantotsuDiscordSent) return;
                var path = (window.location && window.location.pathname) || '';
                if (!explicit && (path === '/login' || path.indexOf('/login/') === 0)) return;
                var tok = unwrap(explicit) || readIframeToken();
                var bridge = window.DantotsuDiscordBridge;
                if (tok && bridge) {
                  window.__dantotsuDiscordSent = true;
                  if (typeof bridge.postMessage === 'function') {
                    bridge.postMessage(tok);
                  } else if (typeof bridge.onToken === 'function') {
                    bridge.onToken(tok);
                  }
                }
              }
              if (window.fetch) {
                var origFetch = window.fetch;
                window.fetch = function(input, init) {
                  var reqUrl = (typeof input === 'string') ? input : (input && input.url) || '';
                  var auth = null;
                  try {
                    if (isSameDiscordUrl(reqUrl) && init && init.headers) {
                      if (init.headers.get) auth = init.headers.get('Authorization') || init.headers.get('authorization');
                      else auth = init.headers.Authorization || init.headers.authorization;
                    }
                  } catch (_) {}
                  return origFetch.apply(this, arguments).then(function(res) {
                    try {
                      if (res && res.ok && isSameDiscordUrl(reqUrl)) {
                        var tok = unwrap(auth);
                        if (tok) notify(tok);
                        if (reqUrl.indexOf('/auth/') !== -1 && res.clone) {
                          res.clone().json().then(function(j) {
                            if (j && typeof j.token === 'string') notify(j.token);
                          }).catch(function(){});
                        }
                      }
                    } catch (_) {}
                    return res;
                  });
                };
              }
              var origSend = XMLHttpRequest.prototype.send;
              var origOpen = XMLHttpRequest.prototype.open;
              var origSet = XMLHttpRequest.prototype.setRequestHeader;
              XMLHttpRequest.prototype.open = function(m, u) { this.__dUrl = String(u || ''); this.__dAuth = null; return origOpen.apply(this, arguments); };
              XMLHttpRequest.prototype.setRequestHeader = function(n, v) { if (String(n).toLowerCase() === 'authorization' && isSameDiscordUrl(this.__dUrl)) this.__dAuth = unwrap(String(v)); return origSet.apply(this, arguments); };
              XMLHttpRequest.prototype.send = function() {
                this.addEventListener('load', function() {
                  try {
                    if (this.status >= 200 && this.status < 300 && isSameDiscordUrl(this.__dUrl)) {
                      if (this.__dAuth) notify(this.__dAuth);
                      if (this.__dUrl && this.__dUrl.indexOf('/auth/') !== -1 && this.responseText) {
                        var j = JSON.parse(this.responseText);
                        if (j && typeof j.token === 'string') notify(j.token);
                      }
                    }
                  } catch (_) {}
                });
                return origSend.apply(this, arguments);
              };
              var timer = setInterval(function() {
                if (window.__dantotsuDiscordSent) { clearInterval(timer); return; }
                notify(null);
              }, 250);
              notify(null);
            })();
        """.trimIndent()

        private const val DISCORD_BRIDGE_NAME = "DantotsuDiscordBridge"
    }
}
