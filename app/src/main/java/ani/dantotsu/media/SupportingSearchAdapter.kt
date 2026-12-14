package ani.dantotsu.media

import ani.dantotsu.connections.anilist.AnilistSearch.SearchType
import ani.dantotsu.connections.anilist.AnilistSearch.SearchType.Companion.toAnilistString
import ani.dantotsu.connections.anilist.SearchResults
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

class SupportingSearchAdapter(private val activity: SearchActivity, private val type: SearchType) :
    HeaderInterface() {

    override fun onBindViewHolder(holder: SearchHeaderViewHolder, position: Int) {
        ui = holder.ui
        bindHistoryList(type)

        if (activity.searchType == SearchType.MANGA || activity.searchType == SearchType.ANIME) {
            throw IllegalArgumentException("Invalid search type (wrong adapter)")
        }

        ui.showImageSearch = false
        ui.showStyleButtons = false
        ui.showFilter = false
        ui.showAdult = false
        ui.showListOnly = false

        ui.hint = activity.searchType.toAnilistString()
        if (PrefManager.getVal(PrefName.Incognito)) ui.incognito = true

        ui.setQuery(
            when (type) {
                SearchType.CHARACTER -> activity.characterResult.search
                SearchType.STUDIO -> activity.studioResult.search
                SearchType.STAFF -> activity.staffResult.search
                SearchType.USER -> activity.userResult.search
                else -> throw IllegalArgumentException("Invalid search type")
            } ?: ""
        )
        updateClearHistoryVisibility()

        fun searchTitle() {
            val result: SearchResults<*> = when (type) {
                SearchType.CHARACTER -> activity.characterResult
                SearchType.STUDIO -> activity.studioResult
                SearchType.STAFF -> activity.staffResult
                SearchType.USER -> activity.userResult
                else -> throw IllegalArgumentException("Invalid search type")
            }
            result.search = ui.queryText.takeIf { it.isNotEmpty() }
            activity.search()
        }

        bindQueryChanges(activity) { searchTitle() }
    }
}
