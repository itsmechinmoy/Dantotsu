package ani.dantotsu.profile.notification

import androidx.compose.ui.unit.dp
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import ani.dantotsu.ui.components.GroupieList
import ani.dantotsu.ui.theme.DantotsuTheme
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.api.Notification
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.profile.activity.FeedActivity
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationType
import com.xwray.groupie.GroupieAdapter
import eu.kanade.tachiyomi.util.system.getSerializableCompat


class NotificationFragment : Fragment() {
    private val viewModel: NotificationViewModel by viewModels()
    private val adapter = GroupieAdapter()
    private var countResetCallback: ((NotificationType, Boolean) -> Unit)? = null

    private val type: NotificationType
        get() = requireArguments().getSerializableCompat<NotificationType>("type") as NotificationType

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = ComposeView(requireContext()).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        viewModel.start(type, requireArguments().getInt("id")) { countResetCallback?.invoke(type, true) }
        setContent {
            DantotsuTheme {
                val state by viewModel.state.collectAsState()
                val items by viewModel.items.collectAsState()
                LaunchedEffect(items) { syncAdapter(items) }
                GroupieList(
                    adapter = adapter,
                    loading = state.loading,
                    refreshing = state.refreshing,
                    loadingMore = state.loadingMore,
                    emptyText = if (state.empty) getString(R.string.nothing_here) else null,
                    onRefresh = { viewModel.refresh { countResetCallback?.invoke(type, true) } },
                    onLoadMore = viewModel::loadMore,
                    // fragment_notifications gave its bottom spinner no margin, unlike the feed
                    moreBottom = 0.dp,
                )
            }
        }
    }

    /** Mirrors the view model's list into the Groupie adapter, appending when the list only grew. */
    private fun syncAdapter(items: List<Notification>) {
        val shown = adapter.itemCount
        if (items.size < shown || shown == 0) adapter.clear()
        val from = if (items.size < shown) 0 else adapter.itemCount
        adapter.addAll(items.drop(from).map { NotificationItem(it, type, adapter, ::onClick) })
    }

    fun onClick(id: Int, optional: Int?, type: NotificationClickType) {
        val intent = when (type) {
            NotificationClickType.USER -> Intent(
                requireContext(),
                ProfileActivity::class.java
            ).apply {
                putExtra("userId", id)
            }

            NotificationClickType.MEDIA -> Intent(
                requireContext(),
                MediaDetailsActivity::class.java
            ).apply {
                putExtra("mediaId", id)
            }

            NotificationClickType.ACTIVITY -> Intent(
                requireContext(),
                FeedActivity::class.java
            ).apply {
                putExtra("activityId", id)
            }

            NotificationClickType.COMMENT -> Intent(
                requireContext(),
                MediaDetailsActivity::class.java
            ).apply {
                putExtra("FRAGMENT_TO_LOAD", "COMMENTS")
                putExtra("mediaId", id)
                putExtra("commentId", optional ?: -1)
            }

            NotificationClickType.THREAD -> Intent(
                requireContext(),
                ani.dantotsu.forum.ThreadViewActivity::class.java
            ).apply {
                putExtra("threadId", id)
            }

            NotificationClickType.UNDEFINED -> null
        }

        intent?.let {
            ContextCompat.startActivity(requireContext(), it, null)
        }
    }
    fun onVisible() {
        if (viewModel.resetCountIfNeeded()) countResetCallback?.invoke(type, true)
    }
    companion object {
        enum class NotificationClickType { USER, MEDIA, ACTIVITY, COMMENT, THREAD, UNDEFINED }
        enum class NotificationType { MEDIA, USER, SUBSCRIPTION, COMMENT, ONE }

        fun newInstance(
            type: NotificationType, 
            id: Int = -1,
            countResetCallback: ((NotificationType, Boolean) -> Unit)? = null
        ): NotificationFragment {
            return NotificationFragment().apply {
                this.countResetCallback = countResetCallback
                arguments = Bundle().apply {
                    putSerializable("type", type)
                    putInt("id", id)
                }
            }
        }
    }

}
