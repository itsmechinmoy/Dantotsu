package ani.dantotsu.profile.activity

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.ui.components.GroupieList
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Activity
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.util.ActivityMarkdownCreator
import com.xwray.groupie.GroupieAdapter
import eu.kanade.tachiyomi.util.system.getSerializableCompat
import kotlinx.coroutines.launch

class ActivityFragment : Fragment() {
    private lateinit var type: ActivityType
    private var userId: Int? = null
    private var activityId: Int? = null
    private var loading by mutableStateOf(true)
    private var refreshing by mutableStateOf(false)
    private var loadingMore by mutableStateOf(false)
    private var emptyMessage by mutableStateOf<String?>(null)
    private var adapter: GroupieAdapter = GroupieAdapter()
    private var page: Int = 1
    private var allActivities: MutableList<Activity> = mutableListOf()
    private var currentFilter: ActivityFilterType = ActivityFilterType.ALL
    private var hasMoreActivities: Boolean = true
    private var shouldRefreshOnResume: Boolean = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        arguments?.let {
            type = it.getSerializableCompat<ActivityType>("type") as ActivityType
            userId = if (it.containsKey("userId")) it.getInt("userId").takeIf { id -> id != 0 } else null
            activityId = if (it.containsKey("activityId")) it.getInt("activityId").takeIf { id -> id != 0 } else null
        }
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                DantotsuTheme {
                    GroupieList(
                        adapter = adapter,
                        loading = loading,
                        refreshing = refreshing,
                        loadingMore = loadingMore,
                        emptyText = emptyMessage,
                        onRefresh = { refreshFeed() },
                        onLoadMore = {
                            if (hasMoreActivities && !loadingMore && !loading) {
                                viewLifecycleOwner.lifecycleScope.launch {
                                    loadingMore = true
                                    getList()
                                    loadingMore = false
                                }
                            }
                        },
                        header = if (type != ActivityType.ONE) { { HeaderBar() } } else null,
                    )
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun HeaderBar() {
        val title = when (type) {
            ActivityType.OTHER_USER -> if (userId == null || userId == Anilist.userid) getString(R.string.create_new_activity) else getString(R.string.write_a_message)
            else -> getString(R.string.create_new_activity)
        }
        val showAdd = when (type) {
            ActivityType.OTHER_USER -> true
            ActivityType.USER, ActivityType.GLOBAL -> Anilist.token != null
            else -> false
        }
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                title, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f),
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
            )
            Icon(
                painterResource(R.drawable.ic_round_filter_alt_24), getString(R.string.filter),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(end = 4.dp).size(36.dp).clickable { showFilterBottomSheet() }.padding(8.dp),
            )
            if (showAdd) {
                Icon(
                    painterResource(R.drawable.ic_add), getString(R.string.reply),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(36.dp).clickable { handleTitleImageClick() },
                )
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewLifecycleOwner.lifecycleScope.launch {
            getList()
            loading = false
        }
    }

    private fun showFilterBottomSheet() {
        ActivityFilterBottomSheet.newInstance(currentFilter) { filterType ->
            currentFilter = filterType
            viewLifecycleOwner.lifecycleScope.launch {
                loading = true
                adapter.clear()
                allActivities.clear()
                page = 1
                hasMoreActivities = true
                getList()
                loading = false
            }
        }.show(childFragmentManager, "ActivityFilterBottomSheet")
    }

    private fun applyFilter() {
        val filteredActivities = getFilteredActivities()
        
        adapter.clear()
        adapter.addAll(filteredActivities.map { ActivityItem(it, adapter, ::onActivityClick) })
        
        emptyMessage = if (filteredActivities.isEmpty()) when (currentFilter) {
            ActivityFilterType.ALL -> getString(R.string.nothing_here)
            ActivityFilterType.TEXT -> getString(R.string.no_text_activities)
            ActivityFilterType.ANIME_PROGRESS -> getString(R.string.no_anime_progress)
            ActivityFilterType.MANGA_PROGRESS -> getString(R.string.no_manga_progress)
            ActivityFilterType.ALL_PROGRESS -> getString(R.string.no_all_progress)
            ActivityFilterType.MESSAGES -> getString(R.string.no_messages)
            ActivityFilterType.PINNED -> getString(R.string.no_pinned_activities)
            ActivityFilterType.SUBSCRIBED -> getString(R.string.no_subscribed_activities)
        } else null
    }

    private fun handleTitleImageClick() {
        shouldRefreshOnResume = true
        val isUserActivity = type == ActivityType.USER || type == ActivityType.GLOBAL || userId == null || userId == Anilist.userid
        val targetUserId = if (isUserActivity) Anilist.userid else userId
        val intent = Intent(context, ActivityMarkdownCreator::class.java).apply {
            putExtra("type", if (isUserActivity) "activity" else "message")
            if (targetUserId != null) {
                putExtra("userId", targetUserId)
            }
        }
        ContextCompat.startActivity(requireContext(), intent, null)
    }

    private fun refreshFeed() {
        if (!isAdded) return
        viewLifecycleOwner.lifecycleScope.launch {
            refreshing = true
            adapter.clear()
            allActivities.clear()
            page = 1
            hasMoreActivities = true
            getList()
            refreshing = false
        }
    }

    private suspend fun getList() {
        val maxPagesPerRequest = 10
        var pagesFetched = 0
        val initialFilteredCount = getFilteredActivities().size
        var currentFilteredCount = initialFilteredCount
        do {
            pagesFetched++
            val list = when (type) {
                ActivityType.GLOBAL -> getActivities(global = true)
                ActivityType.USER -> getActivities(filter = true)
                ActivityType.OTHER_USER -> getActivities(userId = userId)
                ActivityType.ONE -> getActivities(activityId = activityId)
            }
            allActivities.addAll(list)
            currentFilteredCount = getFilteredActivities().size
        } while (
            currentFilter != ActivityFilterType.ALL &&
            hasMoreActivities &&
            pagesFetched < maxPagesPerRequest &&
            currentFilteredCount == initialFilteredCount
        )
        applyFilter()
    }

    private fun getFilteredActivities(): List<Activity> {
        return when (currentFilter) {
            ActivityFilterType.ALL -> allActivities
            ActivityFilterType.TEXT -> allActivities.filter {
                it.typename == "TextActivity" || it.type == "TEXT"
            }
            ActivityFilterType.ANIME_PROGRESS -> allActivities.filter {
                it.type == "ANIME_LIST"
            }
            ActivityFilterType.MANGA_PROGRESS -> allActivities.filter {
                it.type == "MANGA_LIST"
            }
            ActivityFilterType.ALL_PROGRESS -> allActivities.filter {
                it.type == "ANIME_LIST" || it.type == "MANGA_LIST" || it.typename == "ListActivity"
            }
            ActivityFilterType.MESSAGES -> allActivities.filter {
                it.typename == "MessageActivity" || it.type == "MESSAGE"
            }
            ActivityFilterType.PINNED -> allActivities.filter {
                it.isPinned == true
            }
            ActivityFilterType.SUBSCRIBED -> allActivities.filter {
                it.isSubscribed == true
            }
        }
    }

    private suspend fun getActivities(
        global: Boolean = false,
        userId: Int? = null,
        activityId: Int? = null,
        filter: Boolean = false
    ): List<Activity> {
        val pageData = Anilist.query.getFeed(userId, global, page, activityId)?.data?.page
        val res = pageData?.activities
        hasMoreActivities = pageData?.pageInfo?.hasNextPage ?: false
        if (hasMoreActivities) {
            page += 1
        }
        return res
            ?.filter { if (Anilist.adult) true else it.media?.isAdult != true }
            ?.filterNot { it.recipient?.id != null && it.recipient.id != Anilist.userid && filter }
            ?: emptyList()
    }

    private fun onActivityClick(id: Int, type: String) {
        val intent = when (type) {
            "USER" -> Intent(requireContext(), ProfileActivity::class.java).putExtra("userId", id)
            "MEDIA" -> Intent(
                requireContext(),
                MediaDetailsActivity::class.java
            ).putExtra("mediaId", id)

            else -> return
        }
        ContextCompat.startActivity(requireContext(), intent, null)
    }

    override fun onResume() {
        super.onResume()
        if (isAdded && shouldRefreshOnResume) {
            shouldRefreshOnResume = false
            refreshFeed()
        }
    }

    companion object {
        enum class ActivityType { GLOBAL, USER, OTHER_USER, ONE }

        fun newInstance(
            type: ActivityType,
            userId: Int? = null,
            activityId: Int? = null
        ): ActivityFragment {
            return ActivityFragment().apply {
                arguments = Bundle().apply {
                    putSerializable("type", type)
                    userId?.let { putInt("userId", it) }
                    activityId?.let { putInt("activityId", it) }
                }
            }
        }
    }
}
