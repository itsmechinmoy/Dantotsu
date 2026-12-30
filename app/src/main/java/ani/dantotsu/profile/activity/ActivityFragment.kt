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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import androidx.fragment.app.viewModels
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.util.ActivityMarkdownCreator
import com.xwray.groupie.GroupieAdapter
import eu.kanade.tachiyomi.util.system.getSerializableCompat

class ActivityFragment : Fragment() {
    private val viewModel: ActivityViewModel by viewModels()
    private lateinit var type: ActivityType
    private var userId: Int? = null
    private var activityId: Int? = null
    private val adapter: GroupieAdapter = GroupieAdapter()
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
        viewModel.start(type, userId, activityId)
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                DantotsuTheme {
                    val state by viewModel.state.collectAsState()
                    LaunchedEffect(state.activities) {
                        adapter.clear()
                        adapter.addAll(state.activities.map { ActivityItem(it, adapter, ::onActivityClick) })
                    }
                    GroupieList(
                        adapter = adapter,
                        loading = state.loading,
                        refreshing = state.refreshing,
                        loadingMore = state.loadingMore,
                        emptyText = state.emptyMessage?.let { getString(it) },
                        onRefresh = { refreshFeed() },
                        onLoadMore = viewModel::loadMore,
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
                modifier = Modifier.padding(end = 4.dp).size(36.dp).clickable { showFilterBottomSheet() }.padding(6.dp),
            )
            if (showAdd) {
                Icon(
                    painterResource(R.drawable.ic_add), getString(R.string.reply),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(36.dp).clickable { handleTitleImageClick() }.padding(6.dp),
                )
            }
        }
    }

    private fun showFilterBottomSheet() {
        ActivityFilterBottomSheet.newInstance(viewModel.state.value.filter) { filterType ->
            viewModel.setFilter(filterType)
        }.show(childFragmentManager, "ActivityFilterBottomSheet")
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
        viewModel.refresh()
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
