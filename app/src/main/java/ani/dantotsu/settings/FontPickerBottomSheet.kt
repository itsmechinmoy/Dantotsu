package ani.dantotsu.settings

import ani.dantotsu.ui.theme.padding
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.themes.CustomFontManager
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.theme.PoppinsFamily
import kotlinx.coroutines.launch
import java.io.File

/** Choose the app font: Poppins, the system font, a saved or imported file, or a Google font. */
class FontPickerBottomSheet(
    private val onFontApplied: (() -> Unit)? = null
) : ComposeBottomSheetFragment() {

    private val openFontDocument = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val ctx = context ?: return@launch
            val imported = CustomFontManager.importFontFromUri(ctx, uri)
            if (imported != null && CustomFontManager.activateCustomFont(imported)) {
                snackString(getString(R.string.font_applied, imported.nameWithoutExtension))
                onFontApplied?.invoke()
                dismiss()
            } else {
                snackString(getString(R.string.custom_font_error))
            }
        }
    }

    @Composable
    override fun Content() {
        val context = LocalContext.current
        val saved = remember { mutableStateListOf<File>().apply { addAll(CustomFontManager.listSavedFonts(context)) } }
        val activePath = PrefManager.getVal<String>(PrefName.CustomFontPath)
        val primary = MaterialTheme.colorScheme.primary

        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
        ) {
            Text(
                stringResource(R.string.custom_font),
                color = MaterialTheme.colorScheme.onSurface,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp),
            )
            Text(
                stringResource(R.string.custom_font_desc),
                color = MaterialTheme.colorScheme.onSurface,
                style = TextStyle(fontFamily = PoppinsFamily, fontSize = 12.sp),
                modifier = Modifier.padding(top = 2.dp).alpha(0.75f),
            )
            OutlinedButton(
                onClick = {
                    CustomFontManager.clearCustomFont()
                    PrefManager.setVal(PrefName.UseSystemFont, false)
                    onFontApplied?.invoke()
                    dismiss()
                },
                modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
            ) { Text(stringResource(R.string.default_font_poppins)) }
            OutlinedButton(
                onClick = {
                    CustomFontManager.clearCustomFont()
                    PrefManager.setVal(PrefName.UseSystemFont, true)
                    onFontApplied?.invoke()
                    dismiss()
                },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) { Text(stringResource(R.string.use_system_font)) }

            if (saved.isNotEmpty()) {
                Text(
                    stringResource(R.string.your_downloaded_fonts),
                    color = primary,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp),
                    modifier = Modifier.padding(top = 14.dp, bottom = 6.dp),
                )
            }
            saved.toList().forEach { file ->
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = {
                            if (CustomFontManager.activateCustomFont(file)) {
                                snackString(getString(R.string.font_applied, file.nameWithoutExtension))
                                onFontApplied?.invoke()
                                dismiss()
                            } else {
                                snackString(getString(R.string.custom_font_error))
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        val label = if (file.absolutePath == activePath) "${file.nameWithoutExtension} ✓" else file.nameWithoutExtension
                        Text(label, modifier = Modifier.weight(1f))
                    }
                    Icon(
                        painterResource(R.drawable.ic_round_delete_24),
                        contentDescription = stringResource(R.string.delete),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .padding(start = 0.dp)
                            .clickable {
                                val wasActive = PrefManager.getVal<String>(PrefName.CustomFontPath) == file.absolutePath
                                CustomFontManager.deleteSavedFont(file)
                                saved.remove(file)
                                if (wasActive) onFontApplied?.invoke()
                            }
                            .padding(MaterialTheme.padding.small),
                    )
                }
            }

            Button(
                onClick = {
                    GoogleFontsBottomSheet {
                        onFontApplied?.invoke()
                        dismiss()
                    }.show(parentFragmentManager, "GoogleFontsBottomSheet")
                },
                modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
            ) {
                Icon(painterResource(R.drawable.ic_round_font_size_24), contentDescription = null, modifier = Modifier.size(18.dp).padding(end = 0.dp))
                Text(
                    stringResource(R.string.download_google_font),
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            FilledTonalButton(
                onClick = { openFontDocument.launch(arrayOf("*/*")) },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) {
                Text(
                    stringResource(R.string.import_font_file),
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
                )
            }
        }
    }
}
