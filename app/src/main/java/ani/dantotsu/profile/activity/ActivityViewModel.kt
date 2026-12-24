package ani.dantotsu.profile.activity

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Activity
import ani.dantotsu.profile.activity.ActivityFragment.Companion.ActivityType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ActivityFeedState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val loadingMore: Boolean = false,
    val filter: ActivityFilterType = ActivityFilterType.ALL,
    /** The activities that pass [filter], in feed order. */
    val activities: List<Activity> = emptyList(),
    /** Message shown when nothing passes the filter, null while there is something to show. */
    val emptyMessage: Int? = null,
)

/** Pages the AniList feed, applies the type filter and keeps the loaded pages across rotation. */
class ActivityViewModel : ViewModel() {
    private var type = ActivityType.GLOBAL
    private var userId: Int? = null
    private var activityId: Int? = null
    private var started = false
    private var page = 1
    private var hasMore = true
    private val all = mutableListOf<Activity>()

    private val _state = MutableStateFlow(ActivityFeedState())
    val state: StateFlow<ActivityFeedState> = _state.asStateFlow()

    fun start(type: ActivityType, userId: Int?, activityId: Int?) {
        if (started) return
        started = true
        this.type = type
        this.userId = userId
        this.activityId = activityId
        viewModelScope.launch {
            fetch()
            _state.update { it.copy(loading = false) }
        }
    }

    fun setFilter(filter: ActivityFilterType) {
        _state.update { it.copy(filter = filter, loading = true) }
        viewModelScope.launch {
            reset()
            fetch()
            _state.update { it.copy(loading = false) }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            _state.update { it.copy(refreshing = true) }
            reset()
            fetch()
            _state.update { it.copy(refreshing = false) }
        }
    }

    fun loadMore() {
        val s = _state.value
        if (!hasMore || s.loadingMore || s.loading) return
        viewModelScope.launch {
            _state.update { it.copy(loadingMore = true) }
            fetch()
            _state.update { it.copy(loadingMore = false) }
        }
    }

    private fun reset() {
        all.clear()
        page = 1
        hasMore = true
        publish()
    }

    private suspend fun fetch() {
        val maxPagesPerRequest = 10
        var pagesFetched = 0
        val initialCount = filtered().size
        do {
            pagesFetched++
            all.addAll(
                when (type) {
                    ActivityType.GLOBAL -> load(global = true)
                    ActivityType.USER -> load(filter = true)
                    ActivityType.OTHER_USER -> load(userId = userId)
                    ActivityType.ONE -> load(activityId = activityId)
                }
            )
        } while (
            _state.value.filter != ActivityFilterType.ALL &&
            hasMore &&
            pagesFetched < maxPagesPerRequest &&
            filtered().size == initialCount
        )
        publish()
    }

    private fun publish() {
        val list = filtered()
        _state.update {
            it.copy(
                activities = list,
                emptyMessage = if (list.isEmpty()) emptyMessageFor(it.filter) else null,
            )
        }
    }

    private fun emptyMessageFor(filter: ActivityFilterType) = when (filter) {
        ActivityFilterType.ALL -> R.string.nothing_here
        ActivityFilterType.TEXT -> R.string.no_text_activities
        ActivityFilterType.ANIME_PROGRESS -> R.string.no_anime_progress
        ActivityFilterType.MANGA_PROGRESS -> R.string.no_manga_progress
        ActivityFilterType.ALL_PROGRESS -> R.string.no_all_progress
        ActivityFilterType.MESSAGES -> R.string.no_messages
        ActivityFilterType.PINNED -> R.string.no_pinned_activities
        ActivityFilterType.SUBSCRIBED -> R.string.no_subscribed_activities
    }

    private fun filtered(): List<Activity> = when (_state.value.filter) {
        ActivityFilterType.ALL -> all.toList()
        ActivityFilterType.TEXT -> all.filter { it.typename == "TextActivity" || it.type == "TEXT" }
        ActivityFilterType.ANIME_PROGRESS -> all.filter { it.type == "ANIME_LIST" }
        ActivityFilterType.MANGA_PROGRESS -> all.filter { it.type == "MANGA_LIST" }
        ActivityFilterType.ALL_PROGRESS -> all.filter {
            it.type == "ANIME_LIST" || it.type == "MANGA_LIST" || it.typename == "ListActivity"
        }
        ActivityFilterType.MESSAGES -> all.filter { it.typename == "MessageActivity" || it.type == "MESSAGE" }
        ActivityFilterType.PINNED -> all.filter { it.isPinned == true }
        ActivityFilterType.SUBSCRIBED -> all.filter { it.isSubscribed == true }
    }

    private suspend fun load(
        global: Boolean = false,
        userId: Int? = null,
        activityId: Int? = null,
        filter: Boolean = false,
    ): List<Activity> {
        val data = Anilist.query.getFeed(userId, global, page, activityId)?.data
        val pageData = data?.page
        hasMore = if (activityId != null) false else pageData?.pageInfo?.hasNextPage ?: false
        if (hasMore) page += 1
        val activities = data?.activity?.let(::listOf) ?: pageData?.activities
        return activities
            ?.filter { if (Anilist.adult) true else it.media?.isAdult != true }
            ?.filterNot { it.recipient?.id != null && it.recipient.id != Anilist.userid && filter }
            ?: emptyList()
    }
}
