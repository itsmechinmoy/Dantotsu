package ani.dantotsu.profile.activity

import android.content.DialogInterface
import android.content.Intent
import android.os.Bundle
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.ActivityReply
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.snackString
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.components.ListSheetFrame
import ani.dantotsu.util.ActivityMarkdownCreator
import com.xwray.groupie.GroupieAdapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class RepliesBottomDialog : ComposeBottomSheetFragment() {
    private val adapter: GroupieAdapter = GroupieAdapter()
    private val replies: MutableList<ActivityReply> = mutableListOf()
    private var activityId: Int = -1
    private var didNotifyClose = false
    private var loading by mutableStateOf(true)
    private var subscribed by mutableStateOf(false)
    var onDialogClosed: (() -> Unit)? = null

    /** Called with the reply count each time the replies load, so the opener can show it. */
    var onRepliesLoaded: ((Int) -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        activityId = requireArguments().getInt("activityId")
    }

    @Composable
    override fun Content() {
        val context = androidx.compose.ui.platform.LocalContext.current
        ListSheetFrame(
            title = getString(ani.dantotsu.R.string.replies),
            loading = loading,
            showSubscribe = Anilist.token != null,
            subscribed = subscribed,
            onSubscribe = {
                val newSub = !subscribed
                lifecycleScope.launch {
                    val success = withContext(Dispatchers.IO) { Anilist.mutation.toggleActivitySubscription(activityId, newSub) }
                    if (success) {
                        subscribed = newSub
                        snackString(if (subscribed) "Subscribed to activity" else "Unsubscribed from activity")
                    } else {
                        snackString("Failed to update subscription")
                    }
                }
            },
            showReply = true,
            onReply = {
                ContextCompat.startActivity(
                    context,
                    Intent(context, ActivityMarkdownCreator::class.java)
                        .putExtra("type", "replyActivity")
                        .putExtra("parentId", activityId),
                    null
                )
            },
        ) {
            AndroidView(
                factory = { ctx ->
                    RecyclerView(ctx).apply {
                        layoutManager = LinearLayoutManager(ctx, LinearLayoutManager.VERTICAL, false)
                        setPadding(0, 16f.px, 0, 16f.px)
                        clipToPadding = false
                        adapter = this@RepliesBottomDialog.adapter
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(0.dp),
            )
        }
    }

    private val Float.px: Int get() = (this * resources.displayMetrics.density).toInt()

    private suspend fun loadData() {
        val response = Anilist.query.getReplies(activityId)
        withContext(Dispatchers.Main) {
            loading = false
            if (response != null) {
                replies.clear()
                replies.addAll(response.data.page.activityReplies)
                onRepliesLoaded?.invoke(replies.size)
                adapter.update(
                    replies.map {
                        ActivityReplyItem(it, activityId, requireActivity(), adapter) { i, _ -> onClick(i) }
                    }
                )
            } else {
                snackString("Failed to load replies")
            }
        }
    }

    private fun onClick(int: Int) {
        ContextCompat.startActivity(
            requireContext(),
            Intent(requireContext(), ProfileActivity::class.java).putExtra("userId", int),
            null
        )
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        notifyDialogClosed()
    }

    private fun notifyDialogClosed() {
        if (didNotifyClose) return
        didNotifyClose = true
        onDialogClosed?.invoke()
        onDialogClosed = null
    }

    override fun onResume() {
        super.onResume()
        loading = true
        lifecycleScope.launch(Dispatchers.IO) { loadData() }
    }

    companion object {
        fun newInstance(activityId: Int): RepliesBottomDialog {
            return RepliesBottomDialog().apply {
                arguments = Bundle().apply { putInt("activityId", activityId) }
            }
        }
    }
}
