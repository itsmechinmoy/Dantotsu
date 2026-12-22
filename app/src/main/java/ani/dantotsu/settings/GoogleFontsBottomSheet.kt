package ani.dantotsu.settings

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.snackString
import ani.dantotsu.themes.CustomFontManager
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.theme.PoppinsFamily
import kotlinx.coroutines.launch

/** Search the popular Google fonts (or type any family name) and download one as the app font. */
class GoogleFontsBottomSheet(
    private val onFontDownloaded: (() -> Unit)? = null
) : ComposeBottomSheetFragment() {

    @Composable
    override fun Content() {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var query by rememberSaveable { mutableStateOf("") }
        var busy by rememberSaveable { mutableStateOf(false) }

        fun downloadAndApply(family: String) {
            if (busy) return
            busy = true
            scope.launch {
                val file = CustomFontManager.downloadGoogleFont(context, family)
                busy = false
                if (file != null && CustomFontManager.activateCustomFont(file)) {
                    snackString(getString(R.string.font_applied, family))
                    onFontDownloaded?.invoke()
                    if (isAdded) dismiss()
                } else {
                    snackString(getString(R.string.google_font_error))
                }
            }
        }

        val q = query.trim()
        val matches = if (q.isEmpty()) {
            CustomFontManager.popularGoogleFonts
        } else {
            CustomFontManager.popularGoogleFonts.filter { it.contains(q, ignoreCase = true) }
        }
        val activeName = CustomFontManager.displayNameForActiveFont()

        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Text(
                stringResource(R.string.download_google_font),
                color = MaterialTheme.colorScheme.onSurface,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp),
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                label = { Text(stringResource(R.string.search_google_fonts)) },
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            )
            if (busy) {
                ani.dantotsu.ui.components.AppLinearProgress(Modifier.fillMaxWidth().padding(top = 6.dp))
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .height(340.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                if (q.isNotBlank() && matches.none { it.equals(q, ignoreCase = true) }) {
                    FontOption(stringResource(R.string.download_named_font, q)) { downloadAndApply(q) }
                }
                matches.forEach { family ->
                    FontOption(if (family == activeName) "$family ✓" else family) { downloadAndApply(family) }
                }
            }
        }
    }

    @Composable
    private fun FontOption(label: String, onClick: () -> Unit) {
        OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
            Text(label, modifier = Modifier.fillMaxWidth())
        }
    }
}
