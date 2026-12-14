package ani.dantotsu.media

import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.snackString
import ani.dantotsu.tryWithSuspend
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.components.SearchSheet
import ani.dantotsu.ui.components.uniqueKeys
import ani.dantotsu.ui.theme.PoppinsFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LocalMappingSearchDialog : ComposeBottomSheetFragment() {

    var folderName: String? = null
    var searchType: String = "ANIME" // ANIME or MANGA
    var searchFormat: String? = null // NOVEL for local novels
    var onMappingSelected: ((Int) -> Unit)? = null

    @Composable
    override fun Content() {
        var query by remember { mutableStateOf(folderName ?: "") }
        var loading by rememberSaveable { mutableStateOf(true) }
        var results by remember { mutableStateOf<List<Media>>(emptyList()) }
        val scope = rememberCoroutineScope()

        fun search() {
            loading = true
            scope.launch {
                val found = withContext(Dispatchers.IO) {
                    tryWithSuspend {
                        Anilist.query.searchAniManga(type = searchType, search = query, format = searchFormat)
                    }
                }
                if (found != null && found.results.isNotEmpty()) {
                    results = found.results
                } else {
                    snackString("No results found")
                }
                loading = false
            }
        }
        androidx.compose.runtime.LaunchedEffect(Unit) { search() }

        SearchSheet("Map to AniList", query, { query = it }, { search() }, loading) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(124.dp),
                modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp).padding(horizontal = 16.dp),
            ) {
                val keys = results.uniqueKeys { it.id }
                itemsIndexed(results, key = { i, _ -> keys[i] }) { _, media ->
                    Column(
                        Modifier.padding(6.dp).clickable {
                            val mapKey = folderName ?: return@clickable
                            PrefManager.setCustomVal("local_mapping_$mapKey", media.id)
                            snackString("Mapped to: ${media.userPreferredName}")
                            onMappingSelected?.invoke(media.id)
                            dismiss()
                        },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.size(width = 102.dp, height = 154.dp).clip(RoundedCornerShape(16.dp))) {
                            NetworkImage(media.cover, Modifier.size(width = 102.dp, height = 154.dp))
                        }
                        Text(
                            media.userPreferredName, color = MaterialTheme.colorScheme.onSurface, maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        media.meanScore?.let {
                            Text("$it%", color = MaterialTheme.colorScheme.primary, style = TextStyle(fontFamily = PoppinsFamily, fontSize = 12.sp))
                        }
                    }
                }
            }
        }
    }

    companion object {
        fun newInstance(
            folderName: String,
            isAnime: Boolean,
            isNovel: Boolean = false,
            onMappingSelected: (Int) -> Unit
        ): LocalMappingSearchDialog {
            return LocalMappingSearchDialog().apply {
                this.folderName = folderName
                this.searchType = if (isAnime) "ANIME" else "MANGA"
                this.searchFormat = if (isNovel) "NOVEL" else null
                this.onMappingSelected = onMappingSelected
            }
        }
    }
}
