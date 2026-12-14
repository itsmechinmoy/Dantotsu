package ani.dantotsu.parsers

import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.res.colorResource
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import android.graphics.drawable.Drawable
import ani.dantotsu.parsers.novel.NovelExtensionManager
import ani.dantotsu.ui.components.uniqueKeys
import eu.kanade.tachiyomi.extension.anime.AnimeExtensionManager
import eu.kanade.tachiyomi.extension.manga.MangaExtensionManager
import uy.kohesive.injekt.Injekt
import android.widget.ImageView
import ani.dantotsu.R
import uy.kohesive.injekt.api.get
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.loadImage
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.theme.PoppinsFamily

/** Pick the extension type, the kind of test and which installed extensions to test. */
class ExtensionTestSettingsBottomDialog : ComposeBottomSheetFragment() {
    private val animeExtension: AnimeExtensionManager = Injekt.get()
    private val mangaExtensions: MangaExtensionManager = Injekt.get()
    private val novelExtensions: NovelExtensionManager = Injekt.get()

    data class ExtData(val name: String, val icon: Drawable?, val iconUrl: String?)

    private fun extensionsOfType(type: String): List<ExtData> = when (type) {
        "anime" -> animeExtension.installedExtensionsFlow.value.map { ExtData(it.name, it.icon, null) }
        "manga" -> mangaExtensions.installedExtensionsFlow.value.map { ExtData(it.name, it.icon, null) }
        "novel" -> novelExtensions.lnReaderManager.installedPluginsFlow.value.map { ExtData(it.name, null, it.iconUrl) }
        else -> emptyList()
    }

    @Composable
    override fun Content() {
        var type by remember { mutableStateOf(extensionType) }
        var test by remember { mutableStateOf(testType) }
        var query by remember { mutableStateOf(searchQuery) }
        val selected = remember { mutableStateListOf<String>().apply { addAll(extensionsToTest) } }
        val data = remember(type) { extensionsOfType(type) }

        Column(Modifier.fillMaxWidth().padding(vertical = 16.dp)) {
            Heading(stringResource(R.string.extension_type), 0)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                listOf("anime" to R.string.anime, "manga" to R.string.manga, "novel" to R.string.novels).forEach { (key, label) ->
                    Choice(stringResource(label), type == key) {
                        if (type != key) {
                            type = key
                            extensionType = key
                            extensionsToTest.clear()
                            selected.clear()
                        }
                    }
                }
            }
            Heading(stringResource(R.string.test_type), 16)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                listOf("ping" to R.string.ping, "basic" to R.string.basic, "full" to R.string.full).forEach { (key, label) ->
                    Choice(stringResource(label), test == key) {
                        test = key
                        testType = key
                    }
                }
            }
            Heading(stringResource(R.string.test_search), 16)
            OutlinedTextField(
                value = query,
                onValueChange = { query = it; searchQuery = it },
                singleLine = true,
                placeholder = { Text(stringResource(R.string.search), fontWeight = FontWeight.Bold, fontSize = 14.sp) },
                textStyle = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = colorResource(R.color.bg),
                    unfocusedContainerColor = colorResource(R.color.bg),
                ),
                trailingIcon = { Icon(painterResource(R.drawable.ic_round_search_24), null) },
                shape = RoundedCornerShape(28.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            LazyColumn(
                Modifier.heightIn(max = 420.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            ) {
                val keys = data.uniqueKeys { it.name }
                itemsIndexed(data, key = { i, _ -> keys[i] }) { _, ext ->
                    val on = ext.name in selected
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (on) { selected.remove(ext.name); extensionsToTest.remove(ext.name) }
                                else { selected.add(ext.name); extensionsToTest.add(ext.name) }
                            }
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AndroidView(
                            factory = { ctx -> ImageView(ctx) },
                            update = { view ->
                                view.setImageDrawable(null)
                                if (ext.icon != null) view.setImageDrawable(ext.icon)
                                else if (ext.iconUrl != null) view.loadImage(ext.iconUrl)
                            },
                            modifier = Modifier.padding(start = 10.dp, end = 3.dp).size(40.dp),
                        )
                        Text(
                            ext.name,
                            color = MaterialTheme.colorScheme.onSurface,
                            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
                            modifier = Modifier.weight(1f).padding(start = 10.dp),
                        )
                        Checkbox(checked = on, onCheckedChange = null, modifier = Modifier.padding(horizontal = 10.dp))
                    }
                }
            }
        }
    }

    @Composable
    private fun Heading(text: String, top: Int) {
        Text(
            text,
            color = MaterialTheme.colorScheme.onSurface,
            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = top.dp),
        )
    }

    @Composable
    private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
        Row(Modifier.clickable(onClick = onClick).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(start = 6.dp))
            Text(label, color = MaterialTheme.colorScheme.onSurface, style = TextStyle(fontFamily = PoppinsFamily, fontSize = 16.sp), modifier = Modifier.padding(start = 8.dp))
        }
    }

    companion object {
        fun newInstance(): ExtensionTestSettingsBottomDialog {
            return ExtensionTestSettingsBottomDialog()
        }

        var extensionType = "anime"
        var testType = "basic"
        var searchQuery = ""
        var extensionsToTest: MutableList<String> = mutableListOf()
    }
}
