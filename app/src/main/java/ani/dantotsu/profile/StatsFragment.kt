package ani.dantotsu.profile

import ani.dantotsu.ui.components.nestedScrollToViews
import androidx.compose.foundation.layout.height
import android.os.Bundle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.SegmentedButton
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.Fragment
import androidx.compose.ui.draw.clipToBounds
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.profile.ChartBuilder.Companion.ChartPacket
import ani.dantotsu.profile.ChartBuilder.Companion.ChartType
import ani.dantotsu.profile.ChartBuilder.Companion.MediaType
import ani.dantotsu.profile.ChartBuilder.Companion.StatType
import ani.dantotsu.setBaseline
import ani.dantotsu.statusBarHeight
import com.github.aachartmodel.aainfographics.aachartcreator.AAChartType
import ani.dantotsu.profile.ChartListAdapter
import eu.kanade.tachiyomi.util.system.getSerializableCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class StatsFragment :
    Fragment() {
    private lateinit var recycler: androidx.recyclerview.widget.RecyclerView
    private var loading by androidx.compose.runtime.mutableStateOf(true)
    private var showFilters by androidx.compose.runtime.mutableStateOf(false)
    private var compareChecked by androidx.compose.runtime.mutableStateOf(false)
    private var typeLabel by androidx.compose.runtime.mutableStateOf(MediaType.ANIME.name)
    private var statTypeLabel by androidx.compose.runtime.mutableStateOf(StatType.COUNT.name)
    private var adapter: ChartListAdapter = ChartListAdapter()
    private val viewModel: StatsViewModel by viewModels()
    private val stats: MutableList<Query.StatisticsUser?> get() = viewModel.stats
    private var type: MediaType = MediaType.ANIME
    private var statType: StatType = StatType.COUNT
    private lateinit var user: Query.UserProfile
    private val activity: ProfileActivity get() = requireActivity() as ProfileActivity

    /** UI settings: the old dropdowns and full-size charts, or the compact page (with or without cards). */
    private val classic = ani.dantotsu.settings.saving.PrefManager.getVal<Boolean>(ani.dantotsu.settings.saving.PrefName.ClassicLayout)
    private val containers = ani.dantotsu.settings.saving.PrefManager.getVal<Boolean>(ani.dantotsu.settings.saving.PrefName.LayoutContainers)
    private val charts = androidx.compose.runtime.mutableStateListOf<StatChart>()
    private var section by androidx.compose.runtime.mutableStateOf(StatSection.OVERVIEW)

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        user = arguments?.getSerializableCompat<Query.UserProfile>("user") as Query.UserProfile
        viewLifecycleOwnerLiveData.observe(this) { owner ->
            owner?.lifecycleScope?.launch {
                viewModel.version.collect { v ->
                    if (v == 0) return@collect
                    showFilters = true
                    loadStats(type == MediaType.ANIME)
                    loading = false
                    if (::recycler.isInitialized) recycler.visibility = View.VISIBLE
                }
            }
        }
        recycler = androidx.recyclerview.widget.RecyclerView(requireContext()).apply {
            clipChildren = true
            clipToPadding = true
            adapter = this@StatsFragment.adapter
            recycledViewPool.setMaxRecycledViews(0, 0)
            isNestedScrollingEnabled = true
            layoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.VERTICAL, false)
        }
        return androidx.compose.ui.platform.ComposeView(requireContext()).apply {
            setViewCompositionStrategy(androidx.compose.ui.platform.ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { ani.dantotsu.ui.theme.DantotsuTheme { if (classic) StatsContent() else CompactStatsContent() } }
        }
    }

    @androidx.compose.runtime.Composable
    private fun TypeDropdown(label: String, value: String, options: List<String>, modifier: androidx.compose.ui.Modifier, onPick: (Int) -> Unit) {
        var open by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
        androidx.compose.foundation.layout.Box(modifier) {
            androidx.compose.material3.OutlinedTextField(
                value = value.uppercase(Locale.ROOT).replace("_", " "), onValueChange = {}, readOnly = true, singleLine = true,
                label = { androidx.compose.material3.Text(label) },
                shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                    unfocusedBorderColor = androidx.compose.material3.MaterialTheme.colorScheme.primaryContainer,
                ),
                textStyle = androidx.compose.ui.text.TextStyle(
                    fontFamily = ani.dantotsu.ui.theme.PoppinsFamily, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    fontSize = 14.sp, color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                trailingIcon = { androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_round_arrow_drop_down_24), null) },
                modifier = androidx.compose.ui.Modifier.fillMaxWidth(),
            )
            androidx.compose.foundation.layout.Box(
                androidx.compose.ui.Modifier.matchParentSize().clickable { open = true }
            )
            androidx.compose.material3.DropdownMenu(open, { open = false }) {
                options.forEachIndexed { i, name ->
                    androidx.compose.material3.DropdownMenuItem(text = { ani.dantotsu.ui.components.DropdownLabel(name) }, onClick = { open = false; onPick(i) })
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun StatsContent() {
        androidx.compose.foundation.layout.Column(
            androidx.compose.ui.Modifier.fillMaxSize()
                .nestedScrollToViews()
        ) {
            if (showFilters) {
                // old filterContainer: topMargin = statusBarHeight, so it stays clear of the bar once the header collapses
                androidx.compose.foundation.layout.Spacer(
                    androidx.compose.ui.Modifier.height(with(androidx.compose.ui.platform.LocalDensity.current) { ani.dantotsu.statusBarHeight.toDp() })
                )
                androidx.compose.foundation.layout.Row(
                    androidx.compose.ui.Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = if (user.id != Anilist.userid) 0.dp else 16.dp),
                ) {
                    TypeDropdown("Type", typeLabel, MediaType.entries.map { it.name.uppercase(Locale.ROOT).replace("_", " ") }, androidx.compose.ui.Modifier.weight(1f).padding(end = 8.dp)) {
                        type = MediaType.entries[it]
                        typeLabel = type.name
                        loadStats(type == MediaType.ANIME)
                    }
                    TypeDropdown("View", statTypeLabel, StatType.entries.map { it.name.uppercase(Locale.ROOT).replace("_", " ") }, androidx.compose.ui.Modifier.weight(1f).padding(end = 8.dp)) {
                        statType = StatType.entries[it]
                        statTypeLabel = statType.name
                        loadStats(type == MediaType.ANIME)
                    }
                }
                if (user.id != Anilist.userid) {
                    androidx.compose.foundation.layout.Row(
                        androidx.compose.ui.Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.Checkbox(compareChecked, { compareChecked = it; onCompare(it) })
                        androidx.compose.material3.Text(
                            androidx.compose.ui.res.stringResource(R.string.compare),
                            color = androidx.compose.material3.MaterialTheme.colorScheme.primary, fontSize = 12.sp,
                            fontFamily = ani.dantotsu.ui.theme.PoppinsFamily, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                        )
                    }
                }
            }
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                androidx.compose.ui.viewinterop.AndroidView({ recycler }, androidx.compose.ui.Modifier.fillMaxSize())
                if (loading) androidx.compose.material3.CircularProgressIndicator(androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.Center))
            }
        }
    }

    /** Adds a chart: a full-size card on the classic page, a compact chart (opening [full]) on the new one. */
    private fun emit(title: String, section: StatSection, kind: StatKind, packets: List<ChartPacket>, full: com.github.aachartmodel.aainfographics.aachartcreator.AAOptions) {
        if (classic) adapter.add(ChartItem(title, full, activity))
        else charts.add(StatChart(title, section, kind, packets, full))
    }

    private fun openFull(chart: StatChart) {
        SingleStatActivity.chartOptions = chart.full
        startActivity(android.content.Intent(activity, SingleStatActivity::class.java))
    }

    // ---- compact page ---------------------------------------------------------------------------

    @androidx.compose.runtime.Composable
    private fun CompactStatsContent() {
        val text = androidx.compose.material3.MaterialTheme.colorScheme
        androidx.compose.foundation.lazy.LazyColumn(
            androidx.compose.ui.Modifier.fillMaxSize().nestedScrollToViews(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp),
        ) {
            item {
                androidx.compose.foundation.layout.Spacer(
                    androidx.compose.ui.Modifier.height(with(androidx.compose.ui.platform.LocalDensity.current) { statusBarHeight.toDp() + 8.dp })
                )
            }
            if (loading && charts.isEmpty()) {
                item {
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxWidth().padding(64.dp), contentAlignment = androidx.compose.ui.Alignment.Center) {
                        androidx.compose.material3.CircularProgressIndicator()
                    }
                }
            }
            if (!showFilters) return@LazyColumn
            item { Filters() }
            item { Summary() }
            val sections = StatSection.entries.filter { s -> charts.any { it.section == s } }
            if (sections.size > 1) item { SectionChips(sections) }
            val shown = if (section in sections) section else sections.firstOrNull()
            // status first, then the shares, then the distributions and ranked lists
            val order = listOf(StatKind.STATUS, StatKind.DONUT, StatKind.RADAR, StatKind.COLUMNS, StatKind.LINE, StatKind.BARS)
            charts.filter { it.section == shown }.sortedBy { order.indexOf(it.kind) }.forEach { chart ->
                item(key = "${chart.section}:${chart.title}") {
                    StatChartCard(chart, containers, { openFull(chart) })
                }
            }
        }
    }

    @OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
    @androidx.compose.runtime.Composable
    private fun Filters() {
        androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            androidx.compose.material3.SingleChoiceSegmentedButtonRow(androidx.compose.ui.Modifier.fillMaxWidth()) {
                MediaType.entries.forEachIndexed { i, t ->
                    SegmentedButton(
                        selected = typeLabel == t.name,
                        onClick = {
                            if (type != t) {
                                type = t
                                typeLabel = t.name
                                loadStats(type == MediaType.ANIME)
                            }
                        },
                        shape = androidx.compose.material3.SegmentedButtonDefaults.itemShape(i, MediaType.entries.size),
                        label = { androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(if (t == MediaType.ANIME) R.string.anime else R.string.manga), maxLines = 1) },
                    )
                }
            }
            androidx.compose.foundation.layout.Row(
                androidx.compose.ui.Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                StatType.entries.forEach { st ->
                    val label = when (st) {
                        StatType.COUNT -> "Count"
                        StatType.TIME -> if (type == MediaType.ANIME) "Hours" else "Chapters"
                        StatType.AVG_SCORE -> "Mean Score"
                    }
                    androidx.compose.material3.FilterChip(
                        selected = statTypeLabel == st.name,
                        onClick = {
                            if (statType != st) {
                                statType = st
                                statTypeLabel = st.name
                                loadStats(type == MediaType.ANIME)
                            }
                        },
                        label = { androidx.compose.material3.Text(label, fontFamily = ani.dantotsu.ui.theme.PoppinsFamily, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, fontSize = 12.sp) },
                    )
                }
                if (user.id != Anilist.userid) {
                    androidx.compose.foundation.layout.Spacer(androidx.compose.ui.Modifier.weight(1f))
                    androidx.compose.material3.Checkbox(compareChecked, { compareChecked = it; onCompare(it) })
                    androidx.compose.material3.Text(
                        androidx.compose.ui.res.stringResource(R.string.compare),
                        color = androidx.compose.material3.MaterialTheme.colorScheme.primary, fontSize = 12.sp,
                        fontFamily = ani.dantotsu.ui.theme.PoppinsFamily, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    )
                }
            }
        }
    }

    /** The viewed user's totals for the chosen type. */
    @androidx.compose.runtime.Composable
    private fun Summary() {
        val s = stats.firstOrNull()?.statistics ?: return
        val tiles = if (type == MediaType.ANIME) listOf(
            ani.dantotsu.ui.components.StatTile(getString(R.string.stats_entries), s.anime.count.toString()),
            ani.dantotsu.ui.components.StatTile(getString(R.string.episodes_watched), s.anime.episodesWatched.toString()),
            ani.dantotsu.ui.components.StatTile(getString(R.string.days_watched), String.format(Locale.getDefault(), "%.1f", s.anime.minutesWatched / 1440.0)),
        ) else listOf(
            ani.dantotsu.ui.components.StatTile(getString(R.string.stats_entries), s.manga.count.toString()),
            ani.dantotsu.ui.components.StatTile(getString(R.string.chapters_read), s.manga.chaptersRead.toString()),
            ani.dantotsu.ui.components.StatTile(getString(R.string.volume_read), s.manga.volumesRead.toString()),
        )
        ani.dantotsu.ui.components.StatTileGrid(
            tiles, containers,
            androidx.compose.ui.Modifier.padding(horizontal = if (containers) 16.dp else 24.dp, vertical = 8.dp),
        )
    }

    @androidx.compose.runtime.Composable
    private fun SectionChips(sections: List<StatSection>) {
        androidx.compose.foundation.layout.Row(
            androidx.compose.ui.Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 4.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
        ) {
            val current = if (section in sections) section else sections.first()
            sections.forEach { s ->
                androidx.compose.material3.FilterChip(
                    selected = s == current, onClick = { section = s },
                    label = { androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(s.title), fontFamily = ani.dantotsu.ui.theme.PoppinsFamily, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, fontSize = 12.sp) },
                )
            }
        }
    }

    private fun onCompare(isChecked: Boolean) {
        if (isChecked && Anilist.userid != null) {
            loading = true
            recycler.visibility = View.GONE
        }
        viewModel.setCompare(isChecked)
    }

    override fun onPause() {
        super.onPause()
        if (::recycler.isInitialized) recycler.visibility = View.GONE
    }

    override fun onResume() {
        super.onResume()
        if (!::recycler.isInitialized) return
        recycler.visibility = View.VISIBLE
        if (viewModel.loaded) {
            loadStats(type == MediaType.ANIME)
        } else {
            viewModel.load(user.id)
        }
    }

    private fun standardizeChartPackets(
        packets: MutableList<ChartPacket>
    ): MutableList<ChartPacket> {
        if (packets.size <= 1) return packets
        val allNames = linkedSetOf<String>()
        packets.forEach { p -> p.names.forEach { allNames.add(it.toString()) } }
        val referenceNames = allNames.toList()
        val standardized = packets.map { packet ->
            val valuesMap = packet.names.map { it.toString() }.zip(packet.statData).toMap()
            val standardizedValues = referenceNames.map { name -> valuesMap[name] ?: 0 }
            ChartPacket(packet.username, referenceNames, standardizedValues)
        }.toMutableList()
        packets.clear()
        packets.addAll(standardized)
        return packets
    }

    private fun loadStats(anime: Boolean) {
        loading = true
        recycler.visibility = View.GONE
        adapter.clear()
        charts.clear()
        loadFormatChart(anime)
        loadScoreChart(anime)
        loadStatusChart(anime)
        loadReleaseYearChart(anime)
        loadStartYearChart(anime)
        loadLengthChart(anime)
        loadGenreChart(anime)
        loadTagChart(anime)
        loadCountryChart(anime)
        loadVoiceActorsChart(anime)
        loadStudioChart(anime)
        loadStaffChart(anime)
        loading = false
        recycler.visibility = View.VISIBLE
    }

    private fun loadFormatChart(anime: Boolean) {
        val chartPackets = mutableListOf<ChartPacket>()
        stats.forEach { stat ->
            val names: List<String> = if (anime) {
                stat?.statistics?.anime?.formats?.map { it.format } ?: emptyList()
            } else {
                stat?.statistics?.manga?.formats?.map { it.format } ?: emptyList()
            }
            val values: List<Number> = if (anime) {
                when (statType) {
                    StatType.COUNT -> stat?.statistics?.anime?.formats?.map { it.count }
                    StatType.TIME -> stat?.statistics?.anime?.formats?.map { it.minutesWatched / 60 }
                    StatType.AVG_SCORE -> stat?.statistics?.anime?.formats?.map { it.meanScore }
                } ?: emptyList()
            } else {
                when (statType) {
                    StatType.COUNT -> stat?.statistics?.manga?.formats?.map { it.count }
                    StatType.TIME -> stat?.statistics?.manga?.formats?.map { it.chaptersRead }
                    StatType.AVG_SCORE -> stat?.statistics?.manga?.formats?.map { it.meanScore }
                } ?: emptyList()
            }
            if (names.isNotEmpty() && values.isNotEmpty()) {
                chartPackets.add(ChartPacket(stat?.name ?: "Unknown", names, values))
            }
        }
        if (chartPackets.isNotEmpty()) {
            standardizeChartPackets(chartPackets)
            val formatChart = ChartBuilder.buildChart(
                activity,
                ChartType.OneDimensional,
                AAChartType.Pie,
                statType,
                type,
                chartPackets.map { it.copy() },
                xAxisName = "Format",
            )
            emit("Format", StatSection.OVERVIEW, StatKind.DONUT, chartPackets, formatChart)
        }
    }

    private fun loadStatusChart(anime: Boolean) {
        val chartPackets = mutableListOf<ChartPacket>()
        stats.forEach { stat ->
            val names: List<String> = if (anime) {
                stat?.statistics?.anime?.statuses?.map { it.status } ?: emptyList()
            } else {
                stat?.statistics?.manga?.statuses?.map { it.status } ?: emptyList()
            }
            val values: List<Number> = if (anime) {
                when (statType) {
                    StatType.COUNT -> stat?.statistics?.anime?.statuses?.map { it.count }
                    StatType.TIME -> stat?.statistics?.anime?.statuses?.map { it.minutesWatched / 60 }
                    StatType.AVG_SCORE -> stat?.statistics?.anime?.statuses?.map { it.meanScore }
                } ?: emptyList()
            } else {
                when (statType) {
                    StatType.COUNT -> stat?.statistics?.manga?.statuses?.map { it.count }
                    StatType.TIME -> stat?.statistics?.manga?.statuses?.map { it.chaptersRead }
                    StatType.AVG_SCORE -> stat?.statistics?.manga?.statuses?.map { it.meanScore }
                } ?: emptyList()
            }
            if (names.isNotEmpty() && values.isNotEmpty()) {
                chartPackets.add(ChartPacket(stat?.name ?: "Unknown", names, values))
            }
        }
        if (chartPackets.isNotEmpty()) {
            standardizeChartPackets(chartPackets)
            val statusChart = ChartBuilder.buildChart(
                activity,
                ChartType.OneDimensional,
                AAChartType.Funnel,
                statType,
                type,
                chartPackets.map { it.copy() },
                xAxisName = "Status",
            )
            emit("Status", StatSection.OVERVIEW, StatKind.STATUS, chartPackets, statusChart)
        }
    }

    private fun loadScoreChart(anime: Boolean) {
        val chartPackets = mutableListOf<ChartPacket>()
        stats.forEach { stat ->
            val names: List<Int> = if (anime) {
                stat?.statistics?.anime?.scores?.map {
                    convertScore(
                        it.score,
                        stat.mediaListOptions.scoreFormat.toString()
                    )
                } ?: emptyList()
            } else {
                stat?.statistics?.manga?.scores?.map {
                    convertScore(
                        it.score,
                        stat.mediaListOptions.scoreFormat.toString()
                    )
                } ?: emptyList()
            }
            val values: List<Number> = if (anime) {
                when (statType) {
                    StatType.COUNT -> stat?.statistics?.anime?.scores?.map { it.count }
                    StatType.TIME -> stat?.statistics?.anime?.scores?.map { it.minutesWatched / 60 }
                    StatType.AVG_SCORE -> stat?.statistics?.anime?.scores?.map { it.meanScore }
                } ?: emptyList()
            } else {
                when (statType) {
                    StatType.COUNT -> stat?.statistics?.manga?.scores?.map { it.count }
                    StatType.TIME -> stat?.statistics?.manga?.scores?.map { it.chaptersRead }
                    StatType.AVG_SCORE -> stat?.statistics?.manga?.scores?.map { it.meanScore }
                } ?: emptyList()
            }
            if (names.isNotEmpty() || values.isNotEmpty()) {
                chartPackets.add(ChartPacket(stat?.name ?: "Unknown", names, values))
            }
        }
        if (chartPackets.isNotEmpty()) {
            standardizeChartPackets(chartPackets)
            val scoreChart = ChartBuilder.buildChart(
                activity,
                ChartType.TwoDimensional,
                AAChartType.Column,
                statType,
                type,
                chartPackets.map { it.copy() },
                xAxisName = "Score",
            )
            emit("Score", StatSection.OVERVIEW, StatKind.COLUMNS, chartPackets, scoreChart)
        }
    }

    private fun loadLengthChart(anime: Boolean) {
        val chartPackets = mutableListOf<ChartPacket>()
        stats.forEach { stat ->
            val names: List<String> = if (anime) {
                stat?.statistics?.anime?.lengths?.map { it.length ?: "unknown" }
                    ?: emptyList()
            } else {
                stat?.statistics?.manga?.lengths?.map { it.length ?: "unknown" }
                    ?: emptyList()
            }
            val values: List<Number> = if (anime) {
                when (statType) {
                    StatType.COUNT -> stat?.statistics?.anime?.lengths?.map { it.count }
                    StatType.TIME -> stat?.statistics?.anime?.lengths?.map { it.minutesWatched / 60 }
                    StatType.AVG_SCORE -> stat?.statistics?.anime?.lengths?.map { it.meanScore }
                } ?: emptyList()
            } else {
                when (statType) {
                    StatType.COUNT -> stat?.statistics?.manga?.lengths?.map { it.count }
                    StatType.TIME -> stat?.statistics?.manga?.lengths?.map { it.chaptersRead }
                    StatType.AVG_SCORE -> stat?.statistics?.manga?.lengths?.map { it.meanScore }
                } ?: emptyList()
            }
            if (names.isNotEmpty() || values.isNotEmpty()) {
                chartPackets.add(ChartPacket(stat?.name ?: "Unknown", names, values))
            }
        }
        if (chartPackets.isNotEmpty()) {
            standardizeChartPackets(chartPackets)
            val lengthChart = ChartBuilder.buildChart(
                activity,
                ChartType.OneDimensional,
                AAChartType.Pyramid,
                statType,
                type,
                chartPackets.map { it.copy() },
                xAxisName = "Length",
            )
            emit("Length", StatSection.OVERVIEW, StatKind.COLUMNS, chartPackets, lengthChart)
        }
    }

    private fun loadReleaseYearChart(anime: Boolean) {
        val chartPackets = mutableListOf<ChartPacket>()
        stats.forEach { stat ->
            val names: List<Number> = if (anime) {
                stat?.statistics?.anime?.releaseYears?.map { it.releaseYear }
                    ?: emptyList()
            } else {
                stat?.statistics?.manga?.releaseYears?.map { it.releaseYear }
                    ?: emptyList()
            }
            val values: List<Number> = if (anime) {
                when (statType) {
                    StatType.COUNT -> stat?.statistics?.anime?.releaseYears?.map { it.count }
                    StatType.TIME -> stat?.statistics?.anime?.releaseYears?.map { it.minutesWatched / 60 }
                    StatType.AVG_SCORE -> stat?.statistics?.anime?.releaseYears?.map { it.meanScore }
                } ?: emptyList()
            } else {
                when (statType) {
                    StatType.COUNT -> stat?.statistics?.manga?.releaseYears?.map { it.count }
                    StatType.TIME -> stat?.statistics?.manga?.releaseYears?.map { it.chaptersRead }
                    StatType.AVG_SCORE -> stat?.statistics?.manga?.releaseYears?.map { it.meanScore }
                } ?: emptyList()
            }
            if (names.isNotEmpty() || values.isNotEmpty()) {
                chartPackets.add(ChartPacket(stat?.name ?: "Unknown", names, values))
            }
        }
        if (chartPackets.isNotEmpty()) {
            standardizeChartPackets(chartPackets)
            val releaseYearChart = ChartBuilder.buildChart(
                activity,
                ChartType.TwoDimensional,
                AAChartType.Bubble,
                statType,
                type,
                chartPackets.map { it.copy() },
                xAxisName = "Year",
                scrollPos = 0.0f
            )
            emit("Release Year", StatSection.YEARS, StatKind.LINE, chartPackets, releaseYearChart)
        }
    }

    private fun loadStartYearChart(anime: Boolean) {
        val chartPackets = mutableListOf<ChartPacket>()
        stats.forEach { stat ->
            val names: List<Number> = if (anime) {
                stat?.statistics?.anime?.startYears?.map { it.startYear } ?: emptyList()
            } else {
                stat?.statistics?.manga?.startYears?.map { it.startYear } ?: emptyList()
            }
            val values: List<Number> = if (anime) {
                when (statType) {
                    StatType.COUNT -> stat?.statistics?.anime?.startYears?.map { it.count }
                    StatType.TIME -> stat?.statistics?.anime?.startYears?.map { it.minutesWatched / 60 }
                    StatType.AVG_SCORE -> stat?.statistics?.anime?.startYears?.map { it.meanScore }
                } ?: emptyList()
            } else {
                when (statType) {
                    StatType.COUNT -> stat?.statistics?.manga?.startYears?.map { it.count }
                    StatType.TIME -> stat?.statistics?.manga?.startYears?.map { it.chaptersRead }
                    StatType.AVG_SCORE -> stat?.statistics?.manga?.startYears?.map { it.meanScore }
                } ?: emptyList()
            }
            if (names.isNotEmpty() || values.isNotEmpty()) {
                chartPackets.add(ChartPacket(stat?.name ?: "Unknown", names, values))
            }
        }
        if (chartPackets.isNotEmpty()) {
            standardizeChartPackets(chartPackets)
            val startYearChart = ChartBuilder.buildChart(
                activity,
                ChartType.TwoDimensional,
                AAChartType.Bar,
                statType,
                type,
                chartPackets.map { it.copy() },
                xAxisName = "Year",
            )
            emit("Start Year", StatSection.YEARS, StatKind.LINE, chartPackets, startYearChart)
        }
    }

    private fun loadGenreChart(anime: Boolean) {
        val chartPackets = mutableListOf<ChartPacket>()
        stats.forEach { stat ->
            val names: List<String> = if (anime) {
                stat?.statistics?.anime?.genres?.map { it.genre } ?: emptyList()
            } else {
                stat?.statistics?.manga?.genres?.map { it.genre } ?: emptyList()
            }
            val values: List<Number> = if (anime) {
                when (statType) {
                    StatType.COUNT -> stat?.statistics?.anime?.genres?.map { it.count }
                    StatType.TIME -> stat?.statistics?.anime?.genres?.map { it.minutesWatched / 60 }
                    StatType.AVG_SCORE -> stat?.statistics?.anime?.genres?.map { it.meanScore }
                } ?: emptyList()
            } else {
                when (statType) {
                    StatType.COUNT -> stat?.statistics?.manga?.genres?.map { it.count }
                    StatType.TIME -> stat?.statistics?.manga?.genres?.map { it.chaptersRead }
                    StatType.AVG_SCORE -> stat?.statistics?.manga?.genres?.map { it.meanScore }
                } ?: emptyList()
            }
            if (names.isNotEmpty() || values.isNotEmpty()) {
                chartPackets.add(ChartPacket(stat?.name ?: "Unknown", names, values))
            }
        }
        if (chartPackets.isNotEmpty()) {
            val referenceNames = chartPackets.first().names.map { it.toString() }
            val standardizedPackets = chartPackets.map { packet ->
                val valuesMap = packet.names.map { it.toString() }.zip(packet.statData).toMap()
                val standardizedValues = referenceNames.map { name ->
                    valuesMap[name] ?: 0
                }

                // Create a new ChartPacket with standardized names and values.
                ChartPacket(packet.username, referenceNames, standardizedValues)
            }.toMutableList()
            chartPackets.clear()
            chartPackets.addAll(standardizedPackets)
            @Suppress("UNCHECKED_CAST")
            val genreChart = ChartBuilder.buildChart(
                activity,
                ChartType.TwoDimensional,
                AAChartType.Areaspline,
                statType,
                type,
                chartPackets.map { it.copy() },
                xAxisName = "Genre",
                polar = true,
                passedCategories = chartPackets[0].names as List<String>,
                normalize = true
            )
            emit("Genre", StatSection.GENRES, StatKind.RADAR, chartPackets, genreChart)
        }
    }

    private fun loadTagChart(anime: Boolean) {
        val chartPackets = mutableListOf<ChartPacket>()
        stats.forEach { stat ->
            val names: List<String> = if (anime) {
                stat?.statistics?.anime?.tags?.map { it.tag.name } ?: emptyList()
            } else {
                stat?.statistics?.manga?.tags?.map { it.tag.name } ?: emptyList()
            }
            val values: List<Number> = if (anime) {
                when (statType) {
                    StatType.COUNT -> stat?.statistics?.anime?.tags?.map { it.count }
                    StatType.TIME -> stat?.statistics?.anime?.tags?.map { it.minutesWatched / 60 }
                    StatType.AVG_SCORE -> stat?.statistics?.anime?.tags?.map { it.meanScore }
                } ?: emptyList()
            } else {
                when (statType) {
                    StatType.COUNT -> stat?.statistics?.manga?.tags?.map { it.count }
                    StatType.TIME -> stat?.statistics?.manga?.tags?.map { it.chaptersRead }
                    StatType.AVG_SCORE -> stat?.statistics?.manga?.tags?.map { it.meanScore }
                } ?: emptyList()
            }
            if (names.isNotEmpty() || values.isNotEmpty()) {
                chartPackets.add(ChartPacket(stat?.name ?: "Unknown", names, values))
            }
        }
        if (chartPackets.isNotEmpty()) {
            val referenceNames = chartPackets.first().names.map { it.toString() }
            val standardizedPackets = chartPackets.map { packet ->
                val valuesMap = packet.names.map { it.toString() }.zip(packet.statData).toMap()
                val standardizedValues = referenceNames.map { name ->
                    valuesMap[name] ?: 0
                }

                // Create a new ChartPacket with standardized names and values.
                ChartPacket(packet.username, referenceNames, standardizedValues)
            }.toMutableList()
            chartPackets.clear()
            chartPackets.addAll(standardizedPackets)
            @Suppress("UNCHECKED_CAST")
            val tagChart = ChartBuilder.buildChart(
                activity,
                ChartType.TwoDimensional,
                AAChartType.Areaspline,
                statType,
                type,
                chartPackets.map { it.copy() },
                xAxisName = "Tag",
                polar = false,
                passedCategories = chartPackets[0].names as List<String>,
                scrollPos = 0.0f
            )
            emit("Tag", StatSection.GENRES, StatKind.BARS, chartPackets, tagChart)
        }
    }

    private fun loadCountryChart(anime: Boolean) {
        val chartPackets = mutableListOf<ChartPacket>()
        stats.forEach { stat ->
            val names: List<String> = if (anime) {
                stat?.statistics?.anime?.countries?.map { it.country } ?: emptyList()
            } else {
                stat?.statistics?.manga?.countries?.map { it.country } ?: emptyList()
            }
            val values: List<Number> = if (anime) {
                when (statType) {
                    StatType.COUNT -> stat?.statistics?.anime?.countries?.map { it.count }
                    StatType.TIME -> stat?.statistics?.anime?.countries?.map { it.minutesWatched / 60 }
                    StatType.AVG_SCORE -> stat?.statistics?.anime?.countries?.map { it.meanScore }
                } ?: emptyList()
            } else {
                when (statType) {
                    StatType.COUNT -> stat?.statistics?.manga?.countries?.map { it.count }
                    StatType.TIME -> stat?.statistics?.manga?.countries?.map { it.chaptersRead }
                    StatType.AVG_SCORE -> stat?.statistics?.manga?.countries?.map { it.meanScore }
                } ?: emptyList()
            }
            if (names.isNotEmpty() || values.isNotEmpty()) {
                chartPackets.add(ChartPacket(stat?.name ?: "Unknown", names, values))
            }
        }
        if (chartPackets.isNotEmpty()) {
            val referenceNames = chartPackets.first().names.map { it.toString() }
            val standardizedPackets = chartPackets.map { packet ->
                val valuesMap = packet.names.map { it.toString() }.zip(packet.statData).toMap()
                val standardizedValues = referenceNames.map { name ->
                    valuesMap[name] ?: 0
                }

                // Create a new ChartPacket with standardized names and values.
                ChartPacket(packet.username, referenceNames, standardizedValues)
            }.toMutableList()
            chartPackets.clear()
            chartPackets.addAll(standardizedPackets)
            @Suppress("UNCHECKED_CAST")
            val countryChart = ChartBuilder.buildChart(
                activity,
                ChartType.OneDimensional,
                AAChartType.Pie,
                statType,
                type,
                chartPackets.map { it.copy() },
                xAxisName = "Country",
                polar = false,
                passedCategories = chartPackets[0].names as List<String>,
                scrollPos = null
            )
            emit("Country", StatSection.OVERVIEW, StatKind.DONUT, chartPackets, countryChart)
        }
    }

    private fun loadVoiceActorsChart(anime: Boolean) {
        val chartPackets = mutableListOf<ChartPacket>()
        stats.forEach { stat ->
            val names: List<String> = if (anime) {
                stat?.statistics?.anime?.voiceActors?.map { it.voiceActor.name.full ?: "unknown" }
                    ?: emptyList()
            } else {
                stat?.statistics?.manga?.voiceActors?.map { it.voiceActor.name.full ?: "unknown" }
                    ?: emptyList()
            }
            val values: List<Number> = if (anime) {
                when (statType) {
                    StatType.COUNT -> stat?.statistics?.anime?.voiceActors?.map { it.count }
                    StatType.TIME -> stat?.statistics?.anime?.voiceActors?.map { it.minutesWatched / 60 }
                    StatType.AVG_SCORE -> stat?.statistics?.anime?.voiceActors?.map { it.meanScore }
                } ?: emptyList()
            } else {
                when (statType) {
                    StatType.COUNT -> stat?.statistics?.manga?.voiceActors?.map { it.count }
                    StatType.TIME -> stat?.statistics?.manga?.voiceActors?.map { it.chaptersRead }
                    StatType.AVG_SCORE -> stat?.statistics?.manga?.voiceActors?.map { it.meanScore }
                } ?: emptyList()
            }
            if (names.isNotEmpty() || values.isNotEmpty()) {
                chartPackets.add(ChartPacket(stat?.name ?: "Unknown", names, values))
            }
        }
        if (chartPackets.isNotEmpty()) {
            val referenceNames = chartPackets.first().names.map { it.toString() }
            val standardizedPackets = chartPackets.map { packet ->
                val valuesMap = packet.names.map { it.toString() }.zip(packet.statData).toMap()
                val standardizedValues = referenceNames.map { name ->
                    valuesMap[name] ?: 0
                }

                // Create a new ChartPacket with standardized names and values.
                ChartPacket(packet.username, referenceNames, standardizedValues)
            }.toMutableList()
            chartPackets.clear()
            chartPackets.addAll(standardizedPackets)
            @Suppress("UNCHECKED_CAST")
            val voiceActorsChart = ChartBuilder.buildChart(
                activity,
                ChartType.TwoDimensional,
                AAChartType.Column,
                statType,
                type,
                chartPackets.map { it.copy() },
                xAxisName = "Voice Actor",
                polar = false,
                passedCategories = chartPackets[0].names as List<String>,
                scrollPos = 0.0f
            )
            emit("Voice Actor", StatSection.PEOPLE, StatKind.BARS, chartPackets, voiceActorsChart)
        }
    }

    private fun loadStudioChart(anime: Boolean) {
        val chartPackets = mutableListOf<ChartPacket>()
        stats.forEach { stat ->
            val names: List<String> = if (anime) {
                stat?.statistics?.anime?.studios?.map { it.studio.name } ?: emptyList()
            } else {
                stat?.statistics?.manga?.studios?.map { it.studio.name } ?: emptyList()
            }
            val values: List<Number> = if (anime) {
                when (statType) {
                    StatType.COUNT -> stat?.statistics?.anime?.studios?.map { it.count }
                    StatType.TIME -> stat?.statistics?.anime?.studios?.map { it.minutesWatched / 60 }
                    StatType.AVG_SCORE -> stat?.statistics?.anime?.studios?.map { it.meanScore }
                } ?: emptyList()
            } else {
                when (statType) {
                    StatType.COUNT -> stat?.statistics?.manga?.studios?.map { it.count }
                    StatType.TIME -> stat?.statistics?.manga?.studios?.map { it.chaptersRead }
                    StatType.AVG_SCORE -> stat?.statistics?.manga?.studios?.map { it.meanScore }
                } ?: emptyList()
            }
            if (names.isNotEmpty() || values.isNotEmpty()) {
                chartPackets.add(ChartPacket(stat?.name ?: "Unknown", names, values))
            }
        }
        if (chartPackets.isNotEmpty()) {
            val referenceNames = chartPackets.first().names.map { it.toString() }
            val standardizedPackets = chartPackets.map { packet ->
                val valuesMap = packet.names.map { it.toString() }.zip(packet.statData).toMap()
                val standardizedValues = referenceNames.map { name ->
                    valuesMap[name] ?: 0
                }

                // Create a new ChartPacket with standardized names and values.
                ChartPacket(packet.username, referenceNames, standardizedValues)
            }.toMutableList()
            chartPackets.clear()
            chartPackets.addAll(standardizedPackets)
            @Suppress("UNCHECKED_CAST")
            val studioChart = ChartBuilder.buildChart(
                activity,
                ChartType.TwoDimensional,
                AAChartType.Spline,
                statType,
                type,
                chartPackets.map { it.copy() },
                xAxisName = "Studio",
                polar = true,
                passedCategories = chartPackets[0].names as List<String>,
                scrollPos = null,
                normalize = true
            )
            emit("Studio", StatSection.PEOPLE, StatKind.BARS, chartPackets, studioChart)
        }
    }

    private fun loadStaffChart(anime: Boolean) {
        val chartPackets = mutableListOf<ChartPacket>()
        stats.forEach { stat ->
            val names: List<String> = if (anime) {
                stat?.statistics?.anime?.staff?.map { it.staff.name.full ?: "unknown" }
                    ?: emptyList()
            } else {
                stat?.statistics?.manga?.staff?.map { it.staff.name.full ?: "unknown" }
                    ?: emptyList()
            }
            val values: List<Number> = if (anime) {
                when (statType) {
                    StatType.COUNT -> stat?.statistics?.anime?.staff?.map { it.count }
                    StatType.TIME -> stat?.statistics?.anime?.staff?.map { it.minutesWatched / 60 }
                    StatType.AVG_SCORE -> stat?.statistics?.anime?.staff?.map { it.meanScore }
                } ?: emptyList()
            } else {
                when (statType) {
                    StatType.COUNT -> stat?.statistics?.manga?.staff?.map { it.count }
                    StatType.TIME -> stat?.statistics?.manga?.staff?.map { it.chaptersRead }
                    StatType.AVG_SCORE -> stat?.statistics?.manga?.staff?.map { it.meanScore }
                } ?: emptyList()
            }
            if (names.isNotEmpty() || values.isNotEmpty()) {
                chartPackets.add(ChartPacket(stat?.name ?: "Unknown", names, values))
            }
        }
        if (chartPackets.isNotEmpty()) {
            val referenceNames = chartPackets.first().names.map { it.toString() }
            val standardizedPackets = chartPackets.map { packet ->
                val valuesMap = packet.names.map { it.toString() }.zip(packet.statData).toMap()
                val standardizedValues = referenceNames.map { name ->
                    valuesMap[name] ?: 0
                }

                // Create a new ChartPacket with standardized names and values.
                ChartPacket(packet.username, referenceNames, standardizedValues)
            }.toMutableList()
            chartPackets.clear()
            chartPackets.addAll(standardizedPackets)
            @Suppress("UNCHECKED_CAST")
            val staffChart = ChartBuilder.buildChart(
                activity,
                ChartType.TwoDimensional,
                AAChartType.Line,
                statType,
                type,
                chartPackets.map { it.copy() },
                xAxisName = "Staff",
                polar = false,
                passedCategories = chartPackets[0].names as List<String>,
                scrollPos = 0.0f
            )
            emit("Staff", StatSection.PEOPLE, StatKind.BARS, chartPackets, staffChart)
        }
    }

    private fun convertScore(score: Int, type: String?): Int {
        return when (type) {
            "POINT_100" -> score
            "POINT_10_DECIMAL" -> score
            "POINT_10" -> score * 10
            "POINT_5" -> score * 20
            "POINT_3" -> score * 33
            else -> score
        }
    }

    companion object {
        fun newInstance(user: Query.UserProfile): StatsFragment {
            val args = Bundle().apply {
                putSerializable("user", user)
            }
            return StatsFragment().apply {
                arguments = args
            }
        }
    }
}
