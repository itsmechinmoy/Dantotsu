package ani.dantotsu.media.novel.novelreader

import androidx.compose.runtime.saveable.rememberSaveable
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.components.DropdownLine
import ani.dantotsu.ui.components.SheetSurface
import ani.dantotsu.ui.theme.PoppinsFamily

/** Translate the selected novel text, with a target-language picker and copy. */
class NovelTranslateDialog : ComposeBottomSheetFragment() {

    private var originalText: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        originalText = arguments?.getString(ARG_TEXT).orEmpty().trim()
    }

    @Composable
    override fun Content() {
        val langCodes = remember { NovelTextTranslator.languages.keys.filter { it != "none" }.toList() }
        val saved = remember { PrefManager.getCustomVal(ExtraNovelReaderPrefs.PREF_TRANSLATE_LANG, "en") }
        var lang by remember { mutableStateOf(if (saved in langCodes) saved else langCodes.first()) }
        var loading by remember { mutableStateOf(originalText.isNotBlank()) }
        var result by rememberSaveable { mutableStateOf("") }

        LaunchedEffect(lang) {
            if (originalText.isBlank()) { loading = false; result = ""; return@LaunchedEffect }
            loading = true
            result = try {
                NovelTextTranslator.translate(originalText, lang)
            } catch (e: Exception) {
                "Translation failed: ${e.localizedMessage ?: "Unknown error"}"
            }
            loading = false
        }

        SheetSurface {
            Column(Modifier.fillMaxWidth().padding(start = 20.dp, top = 12.dp, end = 20.dp, bottom = 20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Translate",
                        color = MaterialTheme.colorScheme.primary,
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp),
                        modifier = Modifier.weight(1f),
                    )
                }
                DropdownLine(
                    "",
                    langCodes.map { NovelTextTranslator.languages[it] ?: it },
                    NovelTextTranslator.languages[lang] ?: lang,
                ) { name ->
                    val code = langCodes.firstOrNull { (NovelTextTranslator.languages[it] ?: it) == name } ?: "en"
                    PrefManager.setCustomVal(ExtraNovelReaderPrefs.PREF_TRANSLATE_LANG, code)
                    lang = code
                }
                Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).padding(top = 8.dp).verticalScroll(rememberScrollState())) {
                    Label("ORIGINAL", MaterialTheme.colorScheme.onSurfaceVariant)
                    TextCard(originalText, MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.colorScheme.onSurfaceVariant, 14)
                    Label("TRANSLATION", MaterialTheme.colorScheme.primary)
                    if (loading) {
                        Box(Modifier.fillMaxWidth().padding(14.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(28.dp))
                        }
                    } else {
                        TextCard(result, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, 16)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.End) {
                    OutlinedButton(onClick = { dismiss() }, modifier = Modifier.padding(end = 8.dp)) { Text("Close") }
                    Button(
                        enabled = !loading && result.isNotBlank(),
                        onClick = {
                            val ctx = context ?: return@Button
                            val clipboard = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            clipboard?.setPrimaryClip(ClipData.newPlainText("Translated Text", result))
                            if (isAdded) Toast.makeText(ctx, getString(R.string.copied_to_clipboard), Toast.LENGTH_SHORT).show()
                        },
                    ) { Text("Copy translation") }
                }
            }
        }
    }

    @Composable
    private fun Label(text: String, color: androidx.compose.ui.graphics.Color) {
        Text(
            text, color = color,
            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 11.sp),
            modifier = Modifier.padding(top = 8.dp, bottom = 6.dp),
        )
    }

    @Composable
    private fun TextCard(text: String, bg: androidx.compose.ui.graphics.Color, fg: androidx.compose.ui.graphics.Color, size: Int) {
        SelectionContainer {
            Text(
                text, color = fg,
                style = TextStyle(fontFamily = PoppinsFamily, fontSize = size.sp),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(bg).padding(14.dp),
            )
        }
    }

    companion object {
        private const val ARG_TEXT = "arg_text"
        const val TAG = "NovelTranslateDialog"

        fun newInstance(text: String): NovelTranslateDialog {
            val fragment = NovelTranslateDialog()
            fragment.arguments = Bundle().apply {
                putString(ARG_TEXT, text)
            }
            return fragment
        }
    }
}
