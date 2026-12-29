package ani.dantotsu.media

import ani.dantotsu.ui.components.fadeEdges
import ani.dantotsu.ui.components.SheetSurface
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import ani.dantotsu.ui.components.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.core.math.MathUtils.clamp
import ani.dantotsu.media.anime.AnimeSourceAdapter
import ani.dantotsu.media.manga.MangaSourceAdapter
import ani.dantotsu.parsers.AnimeSources
import ani.dantotsu.parsers.HAnimeSources
import ani.dantotsu.parsers.HMangaSources
import ani.dantotsu.parsers.MangaSources
import ani.dantotsu.px
import ani.dantotsu.tryWithSuspend
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.components.SearchSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SourceSearchDialogFragment : ComposeBottomSheetFragment() {

    val model: MediaDetailsViewModel by activityViewModels()
    private var searched = false
    var anime = true
    var i: Int? = null
    var id: Int? = null
    var media: Media? = null
    var isNovel = false
    var onSourceSelected: ((ani.dantotsu.parsers.ShowResponse) -> Unit)? = null

    @Composable
    override fun Content() {
        SheetSurface(handle = false) { Body() }
    }

    @Composable
    private fun Body() {
        val loaded by model.getMedia().observeAsState()
        val responses by model.responses.observeAsState()
        val m = loaded
        var query by remember(m?.id) { mutableStateOf(m?.mangaName() ?: "") }
        val source = m?.let { resolveSource(it) }
        media = m

        fun search() {
            val scope = requireActivity().lifecycleScope
            scope.launch {
                model.responses.postValue(
                    withContext(Dispatchers.IO) { tryWithSuspend { source?.search(query) } }
                )
            }
        }
        LaunchedEffect(m?.id) {
            if (m != null && !searched) {
                searched = true
                search()
            }
        }

        SearchSheet(
            title = source?.name ?: "Search",
            query = query,
            onQueryChange = { query = it },
            onSearch = { search() },
            loading = m == null || responses == null,
        ) {
            val j = responses
            if (j != null && m != null) {
                val scope = requireActivity().lifecycleScope
                AndroidView(
                    factory = { ctx ->
                        RecyclerView(ctx).apply {
                            fadeEdges()
                            clipToPadding = false
                            setPadding(16f.px, 16f.px, 16f.px, 16f.px)
                            layoutManager = GridLayoutManager(
                                requireActivity(),
                                clamp(requireActivity().resources.displayMetrics.widthPixels / 124f.px, 1, 4)
                            )
                        }
                    },
                    update = { rv ->
                        rv.adapter =
                            if (isNovel) ani.dantotsu.media.novel.NovelSearchResultAdapter(j) { selected ->
                                onSourceSelected?.invoke(selected)
                                dismiss()
                            }
                            else if (anime) AnimeSourceAdapter(j, model, i!!, m.id, this@SourceSearchDialogFragment, scope)
                            else MangaSourceAdapter(j, model, i!!, m.id, this@SourceSearchDialogFragment, scope)
                    },
                    // Compose does not clip embedded views: without this the scrolled covers and the
                    // fading edge paint over the search bar and title above the grid
                    modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp).clipToBounds(),
                )
            }
        }
    }

    override fun dismiss() {
        model.responses.value = null
        super.dismiss()
    }

    private fun resolveSource(media: Media): ani.dantotsu.parsers.BaseParser? {
        return if (isNovel) {
            val novelSourceIndex = media.selected!!.sourceIndex.let {
                if (it !in model.novelSources.names.indices) 0 else it
            }
            i = novelSourceIndex
            model.novelSources[novelSourceIndex]
        } else if (media.anime != null) {
            if (i == null || (i ?: -1) < 0) i = media.selected?.sourceIndex?.takeIf { it >= 0 } ?: 0
            (if (media.isAdult) HAnimeSources else AnimeSources)[i!!]
        } else {
            anime = false
            if (i == null || (i ?: -1) < 0) i = media.selected?.sourceIndex?.takeIf { it >= 0 } ?: 0
            (if (media.isAdult) HMangaSources else MangaSources)[i!!]
        }
    }
}
