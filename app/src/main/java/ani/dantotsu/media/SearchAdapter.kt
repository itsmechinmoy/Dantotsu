package ani.dantotsu.media

import android.content.Intent
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.AnilistSearch.SearchType
import ani.dantotsu.connections.anilist.AniMangaSearchResults.SearchChip
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.others.imagesearch.ImageSearchActivity
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

class SearchAdapter(private val activity: SearchActivity, private val type: SearchType) :
    HeaderInterface() {
    private var chipList: List<SearchChip> = emptyList()

    private fun updateFilterTextViewDrawable() {
        ui.filterIcon = when (activity.aniMangaResult.sort) {
            Anilist.sortBy[0] -> R.drawable.ic_round_area_chart_24
            Anilist.sortBy[1] -> R.drawable.ic_round_filter_peak_24
            Anilist.sortBy[2] -> R.drawable.ic_round_star_graph_24
            Anilist.sortBy[3] -> R.drawable.ic_round_new_releases_24
            Anilist.sortBy[4] -> R.drawable.ic_round_filter_list_24
            Anilist.sortBy[5] -> R.drawable.ic_round_filter_list_24_reverse
            Anilist.sortBy[6] -> R.drawable.ic_round_assist_walker_24
            Anilist.sortBy[7] -> R.drawable.ic_round_favorite_24
            Anilist.sortBy[8] -> R.drawable.ic_round_history_24
            else -> R.drawable.ic_round_filter_alt_24
        }
    }

    /** Filters the header edits; old listeners keep their own copy, as before the split. */
    private class SearchToggles(var adult: Boolean, var listOnly: Boolean?)

    override fun onBindViewHolder(holder: SearchHeaderViewHolder, position: Int) {
        ui = holder.ui
        bindHistoryList(type)

        if (activity.searchType != SearchType.MANGA && activity.searchType != SearchType.ANIME) {
            throw IllegalArgumentException("Invalid search type (wrong adapter)")
        }

        ui.style = activity.style
        ui.hint = activity.aniMangaResult.type ?: ""
        if (PrefManager.getVal(PrefName.Incognito)) ui.incognito = true

        val toggles = SearchToggles(activity.aniMangaResult.isAdult, activity.aniMangaResult.onList)
        ui.setQuery(activity.aniMangaResult.search ?: "")
        ui.adultChecked = toggles.adult
        ui.listOnly = toggles.listOnly

        activity.updateChips = { updateChips() }
        updateChips()

        bindHeaderButtons()
        bindQueryChanges(activity) { searchTitle(toggles) }
        bindStyleButtons()
        bindAdultCheck(toggles)
        bindListCheck(toggles)
    }

    private fun updateChips() {
        chipList = activity.aniMangaResult.toChipList()
        ui.chips.clear()
        ui.chips.addAll(chipList.map { it.text.replace("_", " ") })
        updateFilterTextViewDrawable()
    }

    private fun bindHeaderButtons() {
        ui.onFilter = {
            SearchFilterBottomDialog.newInstance().show(activity.supportFragmentManager, "dialog")
        }
        ui.onSort = { index ->
            activity.aniMangaResult.sort = Anilist.sortBy[index]
            activity.updateChips.invoke()
            activity.search()
            updateFilterTextViewDrawable()
        }
        ui.onChip = { index ->
            chipList.getOrNull(index)?.let {
                activity.aniMangaResult.removeChip(it)
                updateChips()
                activity.search()
            }
        }
        ui.showImageSearch = activity.aniMangaResult.type == "ANIME"
        ui.onImageSearch = { activity.startActivity(Intent(activity, ImageSearchActivity::class.java)) }
        updateClearHistoryVisibility()
    }

    private fun searchTitle(toggles: SearchToggles) {
        val text = ui.queryText
        activity.aniMangaResult.apply {
            search = text.ifEmpty { null }
            onList = toggles.listOnly
            isAdult = toggles.adult
        }
        if (text.equals("hentai", true)) {
            openLinkInBrowser("https://www.youtube.com/watch?v=GgJrEOo0QoA")
        }
        if (text.equals("ciapciap", true)) {
            openLinkInBrowser("https://www.tiktok.com/@hejsiematuedi")
        }
        activity.search()
    }

    private fun bindStyleButtons() {
        ui.onStyle = { style ->
            ui.style = style
            activity.style = style
            PrefManager.setVal(PrefName.SearchStyle, style)
            activity.recycler()
        }
    }

    private fun bindAdultCheck(toggles: SearchToggles) {
        ui.showAdult = Anilist.adult
        ui.onAdult = { checked ->
            toggles.adult = checked
            ui.adultChecked = checked
            searchTitle(toggles)
        }
    }

    private fun bindListCheck(toggles: SearchToggles) {
        ui.showListOnly = Anilist.userid != null
        ui.onListOnly = { state ->
            toggles.listOnly = state
            ui.listOnly = state
            searchTitle(toggles)
        }
    }
}
