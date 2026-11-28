package ani.dantotsu.connections.discord

import android.annotation.SuppressLint
import android.app.Application.getProcessName
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.connections.discord.Discord.saveToken
import ani.dantotsu.startMainActivity
import ani.dantotsu.themes.ThemeManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

class Login : AppCompatActivity() {

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        ThemeManager(this).applyTheme()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val process = getProcessName()
            if (packageName != process) WebView.setDataDirectorySuffix(process)
        }
        setContentView(R.layout.activity_discord)

        val webView = findViewById<WebView>(R.id.discordWebview)

        webView.apply {
            settings.javaScriptEnabled = true
            settings.databaseEnabled = true
            settings.domStorageEnabled = true
        }
        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                view?.evaluateJavascript(
                    """window.LOCAL_STORAGE = localStorage""".trimIndent()
                ) {}
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val currentUrl = request?.url.toString()
                if (currentUrl != "https://discord.com/login") {
                    view?.postDelayed({
                        view.evaluateJavascript(
                            """
                            (function() {
                                return window.LOCAL_STORAGE ? window.LOCAL_STORAGE.getItem('token') : localStorage.getItem('token');
                            })();
                            """.trimIndent()
                        ) { result ->
                            val token = runCatching {
                                result?.let { JSONObject("{\"token\":$it}").optString("token", "") } ?: ""
                            }.getOrDefault("")
                            login(token.trim('"'))
                        }
                    }, 1500)
                }
                return super.shouldOverrideUrlLoading(view, request)
            }
        }

        webView.loadUrl("https://discord.com/login")
    }

    private fun login(token: String) {
        if (token.isEmpty() || token == "null") {
            Toast.makeText(this, "Failed to retrieve token", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        saveToken(token)
        lifecycleScope.launch(Dispatchers.IO) {
            Discord.getUserData()
            withContext(Dispatchers.Main) {
                Toast.makeText(this@Login, "Logged in successfully", Toast.LENGTH_SHORT).show()
                finish()
                startMainActivity(this@Login)
            }
        }
    }
}
