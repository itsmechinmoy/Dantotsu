package ani.dantotsu.media.user

import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import ani.dantotsu.ui.components.fadingEdges
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaCompactCard
import ani.dantotsu.media.MediaLargeCard
import ani.dantotsu.media.OtherDetailsViewModel
import ani.dantotsu.media.openMediaDetails
import ani.dantotsu.ui.theme.DantotsuTheme

class ListFragment : Fragment() {
    private var pos: Int? = null
    private var calendar = false
    private var dubOnly = false
    private var grid by mutableStateOf<Boolean?>(null)
    private var list by mutableStateOf<List<Media>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        arguments?.let {
            pos = it.getInt("list")
            calendar = it.getBoolean("calendar")
            dubOnly = it.getBoolean("dubOnly")
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val screenWidth = resources.displayMetrics.run { widthPixels / density }
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                DantotsuTheme {
                    val items = list
                    val asGrid = grid
                    if (items != null && asGrid != null) {
                        val columns = if (asGrid) (screenWidth / 120f).toInt().coerceAtLeast(1) else 1
                        val grid = rememberLazyGridState()
                        LazyVerticalGrid(
                            state = grid,
                            columns = GridCells.Fixed(columns),
                            contentPadding = PaddingValues(8.dp),
                            modifier = Modifier.fillMaxSize().fadingEdges(grid),
                        ) {
                            itemsIndexed(items) { _, media ->
                                if (asGrid) MediaCompactCard(media, requireActivity(), showCalendarStreams = calendar && dubOnly, modifier = Modifier.padding(horizontal = 0.dp))
                                else MediaLargeCard(media, requireActivity())
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (calendar) {
            val model: OtherDetailsViewModel by activityViewModels()
            model.getCalendar().observe(viewLifecycleOwner) {
                if (it != null) list = it.values.toList().getOrNull(pos!!)
            }
            grid = true
        } else {
            val model: ListViewModel by activityViewModels()
            model.getLists().observe(viewLifecycleOwner) {
                if (it != null) list = it.values.toList().getOrNull(pos!!)
            }
            model.grid.observe(viewLifecycleOwner) { grid = it }
        }
    }

    fun randomOptionClick() {
        val media = list?.takeIf { it.isNotEmpty() }?.random() ?: return
        openMediaDetails(requireActivity(), media, null)
    }

    companion object {
        fun newInstance(pos: Int, calendar: Boolean = false, dubOnly: Boolean = false): ListFragment =
            ListFragment().apply {
                arguments = Bundle().apply {
                    putInt("list", pos)
                    putBoolean("calendar", calendar)
                    putBoolean("dubOnly", dubOnly)
                }
            }
    }
}
