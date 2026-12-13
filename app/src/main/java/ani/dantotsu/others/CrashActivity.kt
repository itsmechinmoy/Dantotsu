package ani.dantotsu.others

import androidx.compose.runtime.saveable.rememberSaveable
import ani.dantotsu.ui.theme.padding
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import ani.dantotsu.R
import ani.dantotsu.initActivity
import ani.dantotsu.navBarHeight
import ani.dantotsu.statusBarHeight
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import eu.kanade.tachiyomi.util.system.copyToClipboard
import java.io.File

class CrashActivity : AppCompatActivity() {

    private lateinit var stackTrace: String
    private lateinit var logcat: String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )

        stackTrace = intent.getStringExtra("stackTrace") ?: "No stack trace available"
        logcat = intent.getStringExtra("logcat") ?: "No logcat available"

        val density = resources.displayMetrics.density
        setContent {
            DantotsuTheme {
                CrashScreen(
                    stackTrace = stackTrace,
                    logcat = logcat,
                    topInset = (statusBarHeight / density).dp,
                    bottomInset = (navBarHeight / density).dp,
                    onCopy = { showingLogcat, content ->
                        copyToClipboard(if (showingLogcat) "Logcat" else "Crash log", content)
                    },
                    onShare = { showingLogcat, content ->
                        shareAsTextFile(content, if (showingLogcat) "logcat.txt" else "crash_log.txt")
                    },
                )
            }
        }
    }

    private fun shareAsTextFile(content: String, fileName: String) {
        val file = File(cacheDir, fileName)
        file.writeText(content)
        val uri = FileProvider.getUriForFile(this, "${packageName}.provider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, getString(R.string.share)))
    }
}

@Composable
private fun CrashScreen(
    stackTrace: String,
    logcat: String,
    topInset: androidx.compose.ui.unit.Dp,
    bottomInset: androidx.compose.ui.unit.Dp,
    onCopy: (showingLogcat: Boolean, content: String) -> Unit,
    onShare: (showingLogcat: Boolean, content: String) -> Unit,
) {
    // false = stack trace, true = logcat
    var showingLogcat by rememberSaveable { mutableStateOf(false) }
    val content = if (showingLogcat) logcat else stackTrace
    val scroll = rememberScrollState()
    // Logcat has the most recent lines last, so it opens at the bottom; a stack trace at the top.
    LaunchedEffect(showingLogcat) {
        if (showingLogcat) scroll.scrollTo(scroll.maxValue) else scroll.scrollTo(0)
    }
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxSize()
            .padding(top = topInset, bottom = bottomInset),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier.weight(1f).padding(top = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                stringResource(R.string.sad),
                color = colors.primary,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Thin, fontSize = 64.sp),
            )
            Text(
                stringResource(R.string.app_died),
                color = colors.primary,
                textAlign = TextAlign.Center,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 24.sp),
            )
            Text(
                stringResource(R.string.an_unexpected_error_occurred),
                color = colors.onBackground,
                textAlign = TextAlign.Center,
                style = TextStyle(fontFamily = PoppinsFamily, fontSize = 14.sp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp),
            )
            SelectionContainer(Modifier.weight(1f).padding(MaterialTheme.padding.medium)) {
                Text(
                    content,
                    color = colors.onBackground,
                    style = TextStyle(fontFamily = PoppinsFamily, fontSize = 12.sp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(scroll)
                        .padding(MaterialTheme.padding.medium),
                )
            }
        }
        Column(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            OutlinedButton(
                onClick = { showingLogcat = !showingLogcat },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.height(56.dp).padding(vertical = 6.dp),
            ) {
                Text(
                    stringResource(if (showingLogcat) R.string.show_crash_report else R.string.show_logcat),
                    maxLines = 1,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.Center,
            ) {
                Button(
                    onClick = { onCopy(showingLogcat, content) },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.padding(end = 8.dp).height(64.dp).padding(vertical = 6.dp),
                ) {
                    Text(
                        stringResource(R.string.copy_report),
                        maxLines = 1,
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
                    )
                }
                Button(
                    onClick = { onShare(showingLogcat, content) },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.padding(start = 8.dp).height(64.dp).padding(vertical = 6.dp),
                ) {
                    Text(
                        stringResource(R.string.share_as_file),
                        maxLines = 1,
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
                    )
                }
            }
        }
    }
}
