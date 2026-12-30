package ani.dantotsu.media

import ani.dantotsu.bounceZoom
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import ani.dantotsu.ui.components.DropdownLabel
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.ExposedDropdownMenuDefaults
import ani.dantotsu.ui.components.ListDivider
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.runtime.saveable.rememberSaveable
import ani.dantotsu.ui.theme.padding
import android.os.Bundle
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import ani.dantotsu.ui.components.AppSwitch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.connections.MediaServiceType
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.components.SheetSurface
import ani.dantotsu.ui.theme.PoppinsFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar

/** Search filters: sort, origin country, dropdown filters and genre/tag chips (long-press excludes). */
class SearchFilterBottomDialog : ComposeBottomSheetFragment() {

    private lateinit var activity: SearchActivity

    private var selectedGenres = mutableListOf<String>()
    private var exGenres = mutableListOf<String>()
    private var selectedTags = mutableListOf<String>()
    private var exTags = mutableListOf<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        activity = requireActivity() as SearchActivity
        selectedGenres = activity.aniMangaResult.genres ?: mutableListOf()
        exGenres = activity.aniMangaResult.excludedGenres ?: mutableListOf()
        selectedTags = activity.aniMangaResult.tags ?: mutableListOf()
        exTags = activity.aniMangaResult.excludedTags ?: mutableListOf()
    }

    private fun sortIcon(sort: String?): Int = when (sort) {
        Anilist.sortBy[0] -> R.drawable.ic_round_area_chart_24
        Anilist.sortBy[1] -> R.drawable.ic_round_filter_peak_24
        Anilist.sortBy[2] -> R.drawable.ic_round_star_graph_24
        Anilist.sortBy[3] -> R.drawable.ic_round_new_releases_24
        Anilist.sortBy[4] -> R.drawable.ic_round_filter_list_24
        Anilist.sortBy[5] -> R.drawable.ic_round_filter_list_24_reverse
        Anilist.sortBy[6] -> R.drawable.ic_round_assist_walker_24
        Anilist.sortBy.getOrNull(7) -> R.drawable.ic_round_favorite_24
        Anilist.sortBy.getOrNull(8) -> R.drawable.ic_round_history_24
        else -> R.drawable.ic_round_filter_alt_24
    }

    private fun countryIcon(code: String?): Int = when (code) {
        "CN" -> R.drawable.ic_round_globe_china_googlefonts
        "KR" -> R.drawable.ic_round_globe_south_korea_googlefonts
        "JP" -> R.drawable.ic_round_globe_japan_googlefonts
        "TW" -> R.drawable.ic_round_globe_taiwan_googlefonts
        else -> R.drawable.ic_round_globe_search_googlefonts
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    override fun Content() {
        val result = activity.aniMangaResult
        val isAnime = result.type == "ANIME"
        val anilist = remember { MediaServiceType.current() == MediaServiceType.ANILIST }
        val onAll = stringResource(R.string.filter_on_list_all)
        val onIn = stringResource(R.string.filter_on_list_in)
        val onNot = stringResource(R.string.filter_on_list_not_in)
        var sort by remember { mutableStateOf(result.sort) }
        var country by remember { mutableStateOf(result.countryOfOrigin) }
        var source by remember { mutableStateOf(result.source?.replace("_", " ") ?: "") }
        var format by remember { mutableStateOf(result.format ?: "") }
        var status by remember { mutableStateOf(result.status?.replace("_", " ") ?: "") }
        var season by remember { mutableStateOf(result.season ?: "") }
        var year by remember { mutableStateOf((if (isAnime) result.seasonYear else result.startYear)?.toString() ?: "") }
        var onListText by remember { mutableStateOf(when (result.onList) { true -> onIn; false -> onNot; null -> onAll }) }
        var genreGrid by rememberSaveable { mutableStateOf(false) }
        var tagGrid by rememberSaveable { mutableStateOf(false) }
        var tick by rememberSaveable { mutableIntStateOf(0) }
        // the old reset button sat rotated by half a turn
        val spin = remember { Animatable(180f) }
        var fullResets by remember { mutableIntStateOf(0) }
        val scope = rememberCoroutineScope()

        fun reset() {
            result.sort = null; sort = null
            result.countryOfOrigin = null; country = null
            result.onList = null; onListText = onAll
            selectedGenres.clear(); exGenres.clear(); selectedTags.clear(); exTags.clear()
            source = ""; format = ""; status = ""; season = ""; year = ""
            tick++
        }

        fun commit(full: Boolean) {
            val rescue = ani.dantotsu.connections.anilist.malData()
            result.apply {
                this.status = status.replace(" ", "_").ifBlank { null }
                this.format = format.ifBlank { null }
                if (isAnime) seasonYear = year.toIntOrNull() else startYear = year.toIntOrNull()
                this.sort = sort
                genres = selectedGenres
                excludedGenres = exGenres
                if (full && !rescue) {
                    this.source = source.replace(" ", "_").ifBlank { null }
                    this.season = season.ifBlank { null }
                    countryOfOrigin = country
                    tags = selectedTags
                    excludedTags = exTags
                    this.onList = when (onListText) { onIn -> true; onNot -> false; else -> null }
                } else {
                    this.source = null
                    this.season = null
                    countryOfOrigin = null
                    tags = mutableListOf()
                    excludedTags = mutableListOf()
                    this.onList = null
                }
            }
            activity.updateChips.invoke()
            activity.search()
            dismiss()
        }

        SheetSurface(handle = false) {
            Column(Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
                    FilterHeader(
                        anilist, country, sort,
                        onReset = {
                            scope.launch { spin.snapTo(180f); spin.animateTo(540f, tween(500)) }
                            reset()
                        },
                        onFullReset = {
                            fullResets++
                            scope.launch { spin.snapTo(180f); spin.animateTo(540f, tween(500)) }
                            scope.launch {
                                reset()
                                delay(500)
                                result.onList = null
                                commit(true)
                            }
                        },
                        spin = spin,
                        fullResets = fullResets,
                        onCountry = { country = it; result.countryOfOrigin = it },
                        onSort = { sort = it; result.sort = it },
                    )
                    FilterFields(
                        anilist, isAnime,
                        FilterValues(source, format, status, season, year, onListText, onAll, onIn, onNot),
                        FilterSetters({ source = it }, { format = it }, { status = it }, { season = it }, { year = it }, { onListText = it }),
                    )
                    ChipSection(stringResource(R.string.genres), Anilist.genres ?: listOf(), selectedGenres, exGenres, genreGrid, { genreGrid = it }, tick) { tick++ }
                    if (anilist) {
                        ChipSection(stringResource(R.string.tags), Anilist.tags?.get(result.isAdult) ?: listOf(), selectedTags, exTags, tagGrid, { tagGrid = it }, tick) { tick++ }
                    }
                }
                ListDivider()
                // both were outlined buttons with a primaryContainer stroke
                Row(Modifier.fillMaxWidth()) {
                    listOf<Pair<Int, () -> Unit>>(R.string.cancel to { dismiss() }, R.string.apply to { commit(true) }).forEach { (label, action) ->
                        OutlinedButton(
                            onClick = action,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primaryContainer),
                            modifier = Modifier.weight(1f).padding(8.dp).height(56.dp),
                        ) {
                            Text(stringResource(label), style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp))
                        }
                    }
                }
            }
        }
    }

    private class FilterValues(
        val source: String, val format: String, val status: String, val season: String, val year: String,
        val onList: String, val onAll: String, val onIn: String, val onNot: String,
    )

    private class FilterSetters(
        val source: (String) -> Unit, val format: (String) -> Unit, val status: (String) -> Unit,
        val season: (String) -> Unit, val year: (String) -> Unit, val onList: (String) -> Unit,
    )

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun FilterHeader(
        anilist: Boolean, country: String?, sort: String?,
        onReset: () -> Unit, onFullReset: () -> Unit, spin: Animatable<Float, *>, fullResets: Int,
        onCountry: (String?) -> Unit, onSort: (String?) -> Unit,
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 17.dp, top = 17.dp, end = 17.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            ClickIcon(R.drawable.ic_round_reset_star_24, Modifier.graphicsLayer { rotationZ = spin.value }.bounceZoom(fullResets), onLongClick = onFullReset, onClick = onReset)
            Text(
                stringResource(R.string.filter),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 23.sp),
                // the old title started 45dp after the reset button, to sit mid-sheet
                modifier = Modifier.weight(1f).padding(start = 45.dp),
            )
            if (anilist) {
                SelectorIcon(countryIcon(country), listOf("Global" to null, "China" to "CN", "South Korea" to "KR", "Japan" to "JP", "Taiwan" to "TW"), 30, onCountry)
                Box(Modifier.width(10.dp))
            }
            SelectorIcon(
                sortIcon(sort),
                listOf("Score", "Popular", "Trending", "New Releases", "A-Z", "Z-A", "Pure pain", "Favourites", "Recently Updated")
                    .mapIndexed { i, name -> name to Anilist.sortBy.getOrNull(i) },
                35,
                onSort,
            )
        }
    }

    @Composable
    private fun FilterFields(anilist: Boolean, isAnime: Boolean, v: FilterValues, set: FilterSetters) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
            if (anilist) FilterDrop(stringResource(R.string.source), Anilist.source.toList(), v.source, Modifier.weight(1f), onPick = set.source)
            FilterDrop(stringResource(R.string.format), if (isAnime) Anilist.animeFormats else Anilist.mangaFormats, v.format, Modifier.weight(1f), onPick = set.format)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
            FilterDrop(stringResource(R.string.status_title), if (isAnime) Anilist.animeStatus.toList() else Anilist.mangaStatus.toList(), v.status, Modifier.weight(1.1f), onPick = set.status)
            if (anilist && isAnime) FilterDrop(stringResource(R.string.season), Anilist.seasons, v.season, Modifier.weight(1.05f), onPick = set.season)
            FilterDrop(stringResource(R.string.year), (1970 until Calendar.getInstance().get(Calendar.YEAR) + 2).map { it.toString() }.reversed(), v.year, Modifier.weight(0.85f), onPick = set.year)
        }
        if (anilist) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                FilterDrop(stringResource(R.string.filter_on_list), listOf(v.onAll, v.onIn, v.onNot), v.onList, Modifier.weight(1f), clearable = false, onPick = set.onList)
            }
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun FilterChip(name: String, selected: MutableList<String>, excluded: MutableList<String>, tick: Int, changed: () -> Unit) {
        tick.let {}
        val isSel = name in selected
        val isEx = name in excluded
        // item_chip: surface with a primary-container outline, @color/chip when picked, a close icon when excluded
        // M3 Expressive: a toggle button, its corners rounding to a pill when picked.
        val shape = if (ani.dantotsu.ui.theme.LocalExpressive.current) ani.dantotsu.ui.components.chipShape(isSel) else RoundedCornerShape(8.dp)
        Surface(
            shape = shape,
            color = if (isSel) androidx.compose.ui.res.colorResource(R.color.chip) else MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .padding(horizontal = 4.dp, vertical = 4.dp)
                .height(32.dp)
                .border(1.dp, MaterialTheme.colorScheme.primaryContainer, shape)
                .combinedClickable(
                    onClick = {
                        if (isSel) {
                            selected.remove(name)
                        } else {
                            excluded.remove(name)
                            selected.add(name)
                        }
                        changed()
                    },
                    onLongClick = {
                        selected.remove(name)
                        if (name !in excluded) excluded.add(name)
                        changed()
                    },
                ),
        ) {
            Row(
                Modifier.padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(
                    name,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                )
                if (isEx) Icon(
                    painterResource(R.drawable.ic_round_close_24), null, tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(start = 4.dp).size(18.dp),
                )
            }
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun ClickIcon(icon: Int, modifier: Modifier = Modifier, onLongClick: () -> Unit, onClick: () -> Unit) {
        Box(
            modifier.size(30.dp).combinedClickable(onClick = onClick, onLongClick = onLongClick),
            contentAlignment = Alignment.Center,
        ) { Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary) }
    }

    @Composable
    private fun SelectorIcon(icon: Int, options: List<Pair<String, String?>>, size: Int, onPick: (String?) -> Unit) {
        var open by rememberSaveable { mutableStateOf(false) }
        Box {
            Box(Modifier.size(size.dp).clickable { open = true }, contentAlignment = Alignment.Center) {
                Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.fillMaxSize().bounceZoom(icon))
            }
            ani.dantotsu.ui.components.AppDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { (name, value) ->
                    DropdownMenuItem(text = { Text(name) }, onClick = { open = false; onPick(value) })
                }
            }
        }
    }

    @Composable
    private fun FilterDrop(label: String, options: List<String>, value: String, modifier: Modifier, clearable: Boolean = true, onPick: (String) -> Unit) {
        var open by rememberSaveable { mutableStateOf(false) }
        Box(modifier.padding(horizontal = 4.dp)) {
            OutlinedTextField(
                value = value.uppercase(), onValueChange = {}, readOnly = true, singleLine = true,
                label = { Text(label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                textStyle = TextStyle(
                    fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = open) },
                colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = MaterialTheme.colorScheme.primaryContainer),
            )
            Box(Modifier.matchParentSize().clickable { open = true })
            ani.dantotsu.ui.components.AppDropdownMenu(
                expanded = open,
                onDismissRequest = { open = false },
                modifier = Modifier.heightIn(max = 264.dp),
            ) {
                if (clearable) DropdownMenuItem(text = { DropdownLabel("—") }, onClick = { open = false; onPick("") })
                options.forEach { o -> DropdownMenuItem(text = { DropdownLabel(o) }, onClick = { open = false; onPick(o) }) }
            }
        }
    }

    @OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
    @Composable
    private fun ChipSection(
        title: String, all: List<String>, selected: MutableList<String>, excluded: MutableList<String>,
        grid: Boolean, onGrid: (Boolean) -> Unit, tick: Int, changed: () -> Unit,
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 32.dp, top = 8.dp, end = 32.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = MaterialTheme.colorScheme.onSurface, style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp), modifier = Modifier.weight(1f))
            Text(stringResource(R.string.grid), color = MaterialTheme.colorScheme.onSurface, style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp), modifier = Modifier.padding(end = 10.dp))
            AppSwitch(checked = grid, onCheckedChange = onGrid)
        }
        if (grid) {
            // the grid switch swapped the old list for a two-column grid
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                all.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth()) {
                        pair.forEach { Box(Modifier.weight(1f)) { FilterChip(it, selected, excluded, tick, changed) } }
                        if (pair.size == 1) Box(Modifier.weight(1f))
                    }
                }
            }
        } else {
            LazyRow(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 28.dp)) {
                items(all) { FilterChip(it, selected, excluded, tick, changed) }
            }
        }
    }

    companion object {
        fun newInstance() = SearchFilterBottomDialog()
    }
}
