package ani.dantotsu.media.novel.novelreader

import ani.dantotsu.ui.components.DropdownLabel
import androidx.compose.ui.unit.em
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.graphics.Color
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
import ani.dantotsu.ui.components.ProgressSpinner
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

    override val opensOverImmersiveScreen = true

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

        SheetSurface(handle = false) {
            Column(Modifier.fillMaxWidth().padding(start = 20.dp, top = 12.dp, end = 20.dp, bottom = 20.dp)) {
                Box(
                    Modifier.padding(bottom = 16.dp).align(Alignment.CenterHorizontally)
                        .size(width = 40.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x40FFFFFF)),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painterResource(R.drawable.ic_round_translate_24), null,
                        tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 10.dp).size(24.dp),
                    )
                    Text(
                        "Translate",
                        color = MaterialTheme.colorScheme.primary,
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp),
                        modifier = Modifier.weight(1f),
                    )
                    LanguagePill(langCodes.map { it to (NovelTextTranslator.languages[it] ?: it) }, lang) { code ->
                        PrefManager.setCustomVal(ExtraNovelReaderPrefs.PREF_TRANSLATE_LANG, code)
                        lang = code
                    }
                }
                Column(Modifier.fillMaxWidth().padding(top = 16.dp).heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    Label("ORIGINAL", colorResource(R.color.grey_60))
                    TextCard(originalText, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant, 14, Modifier.padding(top = 6.dp, bottom = 16.dp))
                    Label("TRANSLATION", MaterialTheme.colorScheme.primary)
                    Box(
                        Modifier.padding(top = 6.dp).fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (loading) {
                            ProgressSpinner(Modifier.size(28.dp))
                        } else {
                            TextCard(result, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, 16, Modifier)
                        }
                    }
                }
                val buttonStyle = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    OutlinedButton(onClick = { dismiss() }, modifier = Modifier.weight(1f)) { Text("Close", style = buttonStyle) }
                    Button(
                        enabled = !loading && result.isNotBlank(),
                        modifier = Modifier.weight(1.4f),
                        onClick = {
                            val ctx = context ?: return@Button
                            val clipboard = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            clipboard?.setPrimaryClip(ClipData.newPlainText("Translated Text", result))
                            if (isAdded) Toast.makeText(ctx, getString(R.string.copied_to_clipboard), Toast.LENGTH_SHORT).show()
                        },
                    ) { Text("Copy translation", style = buttonStyle) }
                }
            }
        }
    }

    /** The rounded language spinner beside the title. */
    @Composable
    private fun LanguagePill(languages: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
        var open by remember { mutableStateOf(false) }
        val shape = RoundedCornerShape(20.dp)
        Box {
            Row(
                Modifier.height(40.dp).widthIn(min = 120.dp).clip(shape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.dp, MaterialTheme.colorScheme.outline, shape)
                    .clickable { open = true }.padding(start = 16.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    languages.firstOrNull { it.first == selected }?.second ?: selected,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = TextStyle(fontFamily = PoppinsFamily, fontSize = 14.sp),
                    modifier = Modifier.padding(end = 8.dp),
                )
                Icon(painterResource(R.drawable.ic_round_arrow_drop_down_24), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ani.dantotsu.ui.components.AppDropdownMenu(open, { open = false }) {
                languages.forEach { (code, name) ->
                    DropdownMenuItem(text = { DropdownLabel(name) }, onClick = { open = false; onSelect(code) })
                }
            }
        }
    }

    @Composable
    private fun Label(text: String, color: Color) {
        Text(
            text, color = color,
            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 0.08.em),
        )
    }

    @Composable
    private fun TextCard(text: String, bg: Color, fg: Color, size: Int, modifier: Modifier) {
        SelectionContainer(modifier) {
            Text(
                text, color = fg,
                style = TextStyle(fontFamily = PoppinsFamily, fontSize = size.sp, lineHeight = (size * 1.72f).sp),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(bg).padding(14.dp),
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
