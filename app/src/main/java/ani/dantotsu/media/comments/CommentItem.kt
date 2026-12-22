package ani.dantotsu.media.comments

import com.xwray.groupie.GroupieViewHolder
import ani.dantotsu.setAnimation
import ani.dantotsu.ui.theme.PoppinsFamily
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.runtime.saveable.rememberSaveable
import ani.dantotsu.ui.theme.padding
import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.connections.comments.Comment
import ani.dantotsu.connections.comments.CommentsAPI
import ani.dantotsu.copyToClipboard
import ani.dantotsu.getAppString
import ani.dantotsu.getThemeColor
import ani.dantotsu.loadImage
import ani.dantotsu.openImage
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.snackString
import ani.dantotsu.ui.components.ComposeGroupieItem
import ani.dantotsu.util.ColorEditor.Companion.adjustColorForContrast
import ani.dantotsu.util.ColorEditor.Companion.getContrastRatio
import ani.dantotsu.util.customAlertDialog
import com.xwray.groupie.GroupieAdapter
import com.xwray.groupie.Section
import io.noties.markwon.Markwon
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.sqrt

class CommentItem(
    val comment: Comment,
    private val markwon: Markwon,
    val parentSection: Section,
    private val commentsFragment: CommentsFragment,
    private val backgroundColor: Int,
    val commentDepth: Int
) : ComposeGroupieItem() {
    val adapter = GroupieAdapter()
    private var subCommentIds: MutableList<Int> = mutableListOf()
    val repliesSection = Section()
    private var isEditing by mutableStateOf(false)
    var isReplying by mutableStateOf(false)
    var repliesVisible by mutableStateOf(false)

    /** Bumped after a vote, since the [Comment] counters are not observable. */
    private var voteVersion by mutableIntStateOf(0)
    private var votePending = false
    var MAX_DEPTH = 3

    init {
        adapter.add(repliesSection)
    }

    fun updateRepliesVisibility(visible: Boolean) {
        repliesVisible = visible
    }

    fun showReplies() {
        if (!repliesVisible) {
            repliesVisible = true
            repliesSection.clear()
            commentsFragment.viewReplyCallback(this)
        }
    }

    fun containsGif(): Boolean = comment.content.contains(".gif")

    fun replying(isReplying: Boolean) {
        this.isReplying = isReplying
    }

    fun editing(isEditing: Boolean) {
        this.isEditing = isEditing
    }

    fun registerSubComment(id: Int) {
        subCommentIds.add(id)
    }

    private fun removeSubCommentIds() {
        subCommentIds.forEach { id ->
            @Suppress("UNCHECKED_CAST")
            val parentComments = parentSection.groups as? List<CommentItem> ?: emptyList()
            val commentToRemove = parentComments.find { it.comment.commentId == id }
            commentToRemove?.let {
                it.removeSubCommentIds()
                parentSection.remove(it)
            }
        }
        subCommentIds.clear()
    }

    private fun toggleReplies() {
        if (repliesVisible) {
            repliesSection.clear()
            removeSubCommentIds()
            repliesVisible = false
        } else {
            repliesSection.clear()
            commentsFragment.viewReplyCallback(this)
            repliesVisible = true
        }
    }

    private fun openProfile() {
        ContextCompat.startActivity(
            commentsFragment.activity,
            Intent(commentsFragment.activity, ProfileActivity::class.java).putExtra("userId", comment.userId.toInt()),
            null
        )
    }

    private fun vote(target: Int) {
        if (votePending) return
        val previousVoteType = comment.userVoteType ?: 0
        val voteType = if (previousVoteType == target) 0 else target
        // Show the vote at once and put it back if the server turns it down.
        applyVote(previousVoteType, voteType)
        votePending = true
        CoroutineScope(Dispatchers.Main + SupervisorJob()).launch {
            val sent = CommentsAPI.vote(comment.commentId, voteType)
            votePending = false
            if (!sent) applyVote(voteType, previousVoteType)
        }
    }

    private fun applyVote(from: Int, to: Int) {
        if (from == 1) comment.upvotes -= 1
        if (from == -1) comment.downvotes -= 1
        if (to == 1) comment.upvotes += 1
        if (to == -1) comment.downvotes += 1
        comment.userVoteType = to
        voteVersion++
    }

    // ---- UI ------------------------------------------------------------------------------------

    override fun bind(viewHolder: GroupieViewHolder, position: Int) {
        super.bind(viewHolder, position)
        setAnimation(viewHolder.itemView.context, viewHolder.itemView)
    }

    @Composable
    override fun Content() {
        @Suppress("UNUSED_VARIABLE") val version = voteVersion
        val isUserComment = CommentsAPI.userId == comment.userId
        val levelColor = remember { getAvatarColor(comment.totalVotes, backgroundColor) }
        // old item_comments: avatar + tag column on the left, details and text on the right,
        // the action row below, then the replies list
        Column(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 4.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(end = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    CommentAvatar()
                    comment.tag?.let { CommentTag(it.toString()) }
                }
                Column(Modifier.weight(1f)) {
                    CommentHeader(levelColor)
                    CommentBody()
                }
            }
            CommentActions(isUserComment)
            AndroidView(
                factory = { ctx ->
                    RecyclerView(ctx).apply {
                        isNestedScrollingEnabled = false
                        setPadding((16 * resources.displayMetrics.density).toInt(), 0, 0, 0)
                        clipToPadding = false
                        layoutManager = LinearLayoutManager(ctx)
                        this.adapter = this@CommentItem.adapter
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    private fun bold(size: Int) = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = size.sp)
    private fun semi(size: Int) = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = size.sp)

    @Composable
    private fun CommentAvatar() {
        AndroidView(
            factory = { ctx -> ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP } },
            update = { view ->
                comment.profilePictureUrl?.let { view.loadImage(it) }
                view.openImage(commentsFragment.activity.getString(R.string.avatar, comment.username), comment.profilePictureUrl ?: "")
            },
            modifier = Modifier.padding(top = 12.dp).size(42.dp).clip(ani.dantotsu.ui.components.avatarShape()),
        )
    }

    @Composable
    private fun CommentTag(tag: String) {
        val primary = MaterialTheme.colorScheme.primary
        Row(Modifier.clickable { commentsFragment.onTagClicked(tag) }, verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_label_24), null, tint = primary, modifier = Modifier.size(16.dp).alpha(0.9f))
            Text(tag, color = primary, style = bold(12), maxLines = 1, modifier = Modifier.padding(top = 2.dp).alpha(0.9f))
        }
    }

    @Composable
    private fun CommentHeader(levelColor: Pair<Int, Int>) {
        val onBackground = MaterialTheme.colorScheme.onBackground
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                comment.username, color = MaterialTheme.colorScheme.primary, style = bold(15), maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.clickable { openProfile() }.padding(top = 1.dp, end = 4.dp),
            )
            Text(
                "[${levelColor.second}]", color = androidx.compose.ui.graphics.Color(levelColor.first), style = bold(12),
                modifier = Modifier.padding(end = 6.dp).alpha(0.8f),
            )
            Text("\u2022", color = onBackground, style = semi(16), modifier = Modifier.padding(end = 4.dp).alpha(0.6f))
            Text(formatTimestamp(comment.timestamp), color = onBackground, style = semi(12), modifier = Modifier.padding(end = 6.dp).alpha(0.6f))
            if (comment.isAdmin == true) Icon(
                painterResource(R.drawable.ic_crown), null, tint = androidx.compose.ui.graphics.Color.Unspecified,
                modifier = Modifier.padding(end = 6.dp).scale(0.9f),
            )
            if (comment.isMod == true) Icon(
                painterResource(R.drawable.ic_shield), null, tint = androidx.compose.ui.graphics.Color.Unspecified,
                modifier = Modifier.padding(end = 6.dp).scale(0.8f),
            )
        }
    }

    @Composable
    private fun CommentBody() {
        val color = MaterialTheme.colorScheme.onBackground.toArgb()
        AndroidView(
            factory = { ctx ->
                TextView(ctx).apply {
                    textSize = 12f
                    maxLines = 8
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    androidx.core.content.res.ResourcesCompat.getFont(ctx, R.font.poppins_semi_bold)?.let { typeface = it }
                    setOnLongClickListener {
                        copyToClipboard(comment.content)
                        true
                    }
                }
            },
            update = {
                it.setTextColor(color)
                markwon.setMarkdown(it, comment.content)
                applyTimestampHighlighting(it)
            },
            // room for a capped image and the text after it (maxLines still limits long text)
            modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp),
        )
    }

    @Composable
    private fun CommentActions(isUserComment: Boolean) {
        val onBackground = MaterialTheme.colorScheme.onBackground
        val hasReplies = (comment.replyCount ?: 0) > 0 || repliesVisible
        Row(Modifier.fillMaxWidth().padding(start = 52.dp), verticalAlignment = Alignment.CenterVertically) {
            if (hasReplies) {
                Box(Modifier.padding(start = 4.dp).size(width = 24.dp, height = 3.dp).background(colorResource(R.color.nav_tab)))
                Text(
                    repliesLabel(), color = onBackground, style = semi(12),
                    modifier = Modifier.clickable { toggleReplies() }.padding(start = 4.dp).alpha(0.6f),
                )
            }
            Box(Modifier.weight(1f))
            CommentMenu(isUserComment)
            Text(
                if (isReplying) stringResource(R.string.cancel) else stringResource(R.string.reply), color = onBackground, style = semi(12),
                modifier = Modifier.clickable {
                    replying(!isReplying)
                    commentsFragment.replyTo(this@CommentItem, comment.username)
                    commentsFragment.replyCallback(this@CommentItem)
                }.alpha(0.6f),
            )
            if (isUserComment) {
                Text(
                    if (isEditing) stringResource(R.string.cancel) else stringResource(R.string.edit), color = onBackground, style = semi(12),
                    modifier = Modifier.clickable {
                        editing(!isEditing)
                        commentsFragment.editCallback(this@CommentItem)
                    }.padding(start = 12.dp).alpha(0.6f),
                )
            }
            VoteButtons()
        }
    }

    @Composable
    private fun repliesLabel(): String {
        if (repliesVisible) return stringResource(R.string.hide_replies)
        val replyCount = comment.replyCount ?: 1
        return if (replyCount == 1) stringResource(R.string.view_reply) else stringResource(R.string.view_replies_count, replyCount)
    }

    @Composable
    private fun VoteButtons() {
        // Read here too: this function is skipped when Content() recomposes, so it must observe the vote itself.
        @Suppress("UNUSED_VARIABLE") val version = voteVersion
        val onBackground = MaterialTheme.colorScheme.onBackground
        val up = comment.userVoteType == 1
        val down = comment.userVoteType == -1
        Icon(
            painterResource(if (up) R.drawable.ic_round_upvote_active_24 else R.drawable.ic_round_upvote_inactive_24), null,
            tint = onBackground,
            modifier = Modifier.padding(start = 12.dp).size(24.dp).clickable { vote(1) }.padding(2.dp).alpha(if (up) 1f else 0.6f),
        )
        Text((comment.upvotes - comment.downvotes).toString(), color = onBackground, style = semi(12), modifier = Modifier.padding(start = 4.dp).alpha(0.6f))
        Icon(
            painterResource(if (down) R.drawable.ic_round_upvote_active_24 else R.drawable.ic_round_upvote_inactive_24), null,
            tint = onBackground,
            modifier = Modifier.padding(start = 4.dp).size(24.dp).clickable { vote(-1) }.padding(2.dp).rotate(180f).alpha(if (down) 1f else 0.6f),
        )
    }

    @Composable
    private fun CommentMenu(isUserComment: Boolean) {
        var open by rememberSaveable { mutableStateOf(false) }
        val privileged = CommentsAPI.isAdmin || CommentsAPI.isMod
        Box(Modifier.padding(end = 16.dp)) {
            Icon(
                painterResource(R.drawable.ic_round_dots_vertical_24), null, tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(24.dp).clickable { open = true }.alpha(0.6f),
            )
            ani.dantotsu.ui.components.AppDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                if (isUserComment || privileged) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.delete)) }, onClick = { open = false; confirmDelete() })
                }
                if (privileged && !isUserComment) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.ban)) }, onClick = { open = false; confirmBan() })
                }
                if (!isUserComment) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.report)) }, onClick = { open = false; confirmReport() })
                }
            }
        }
    }

    private fun confirmReport() {
        dialogBuilder(getAppString(R.string.report_comment), getAppString(R.string.report_comment_confirm)) {
            CoroutineScope(Dispatchers.Main + SupervisorJob()).launch {
                val success = CommentsAPI.reportComment(comment.commentId, comment.username, commentsFragment.mediaName, comment.userId)
                if (success) snackString(R.string.comment_reported)
            }
        }
    }

    /** Offers Edit next to Delete on the user's own comment, since an edit often makes deleting unnecessary. */
    private fun confirmDelete() {
        commentsFragment.activity.customAlertDialog().apply {
            setTitle(getAppString(R.string.delete_comment))
            setMessage(getAppString(R.string.delete_comment_confirm))
            setPosButton(getAppString(R.string.delete)) { deleteComment() }
            if (CommentsAPI.userId == comment.userId) {
                setNeutralButton(getAppString(R.string.edit)) { startEditing() }
            }
            setNegButton(R.string.cancel) {}
        }.show()
    }

    private fun deleteComment() {
        CoroutineScope(Dispatchers.Main + SupervisorJob()).launch {
            if (CommentsAPI.deleteComment(comment.commentId)) {
                snackString(R.string.comment_deleted)
                parentSection.remove(this@CommentItem)
            }
        }
    }

    private fun startEditing() {
        if (isEditing) return
        editing(true)
        commentsFragment.editCallback(this)
    }

    private fun confirmBan() {
        dialogBuilder(getAppString(R.string.ban_user), getAppString(R.string.ban_user_confirm)) {
            CoroutineScope(Dispatchers.Main + SupervisorJob()).launch {
                if (CommentsAPI.banUser(comment.userId)) snackString(R.string.user_banned)
            }
        }
    }

    @SuppressLint("SimpleDateFormat")
    private fun formatTimestamp(timestamp: String): String {
        return try {
            val dateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT)
            dateFormat.timeZone = TimeZone.getTimeZone("UTC")
            val parsedDate = dateFormat.parse(timestamp)
            val currentDate = Date()

            val diff = currentDate.time - (parsedDate?.time ?: 0)

            val days = diff / (24 * 60 * 60 * 1000)
            val hours = diff / (60 * 60 * 1000) % 24
            val minutes = diff / (60 * 1000) % 60

            return when {
                days > 0 -> "${days}d"
                hours > 0 -> "${hours}h"
                minutes > 0 -> "${minutes}m"
                else -> "now"
            }
        } catch (e: Exception) {
            "now"
        }
    }

    companion object {
        @SuppressLint("SimpleDateFormat")
        fun timestampToMillis(timestamp: String): Long {
            val dateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT)
            dateFormat.timeZone = TimeZone.getTimeZone("UTC")
            val parsedDate = dateFormat.parse(timestamp)
            return parsedDate?.time ?: 0
        }
    }

    private fun getAvatarColor(voteCount: Int, backgroundColor: Int): Pair<Int, Int> {
        val level = if (voteCount < 0) 0 else sqrt(abs(voteCount.toDouble()) / 0.8).toInt()
        val colorString =
            if (level > usernameColors.size - 1) usernameColors[usernameColors.size - 1] else usernameColors[level]
        var color = Color.parseColor(colorString)
        val ratio = getContrastRatio(color, backgroundColor)
        if (ratio < 4.5) {
            color = adjustColorForContrast(color, backgroundColor)
        }

        return Pair(color, level)
    }

    private fun extractEpisodeTag(text: String): String? {
        val regex = Regex("""(?:\bep(?:isode)?|\be)\.?\s*(\d+)""", RegexOption.IGNORE_CASE)
        return regex.find(text)?.groupValues?.getOrNull(1)
    }

    private fun applyTimestampHighlighting(textView: android.widget.TextView) {
        val currentText = textView.text ?: return
        val spannable = if (currentText is Spannable) currentText else SpannableStringBuilder(currentText)
        val textStr = spannable.toString()

        val timestampRegex = Regex("""\b(?:(?:([0-1]?[0-9]|2[0-3]):)?([0-5]?[0-9]):([0-5][0-9]))\b""")
        val matches = timestampRegex.findAll(textStr).toList()
        if (matches.isEmpty()) return

        val primaryColor = textView.context.getThemeColor(androidx.appcompat.R.attr.colorPrimary)

        for (match in matches) {
            val start = match.range.first
            val end = match.range.last + 1

            val existingUrlSpans = spannable.getSpans(start, end, android.text.style.URLSpan::class.java)
            if (existingUrlSpans.isNotEmpty()) continue

            val hours = match.groups[1]?.value?.toLongOrNull() ?: 0L
            val minutes = match.groups[2]?.value?.toLongOrNull() ?: 0L
            val seconds = match.groups[3]?.value?.toLongOrNull() ?: 0L
            val timestampMs = (hours * 3600 + minutes * 60 + seconds) * 1000L

            val clickableSpan = object : ClickableSpan() {
                override fun onClick(widget: View) {
                    val spoiler = spannable.getSpans(start, end, ani.dantotsu.others.SpoilerPlugin.RedditSpoilerSpan::class.java).firstOrNull()
                    if (spoiler != null && !spoiler.revealed) {
                        spoiler.setRevealed(true)
                        widget.postInvalidateOnAnimation()
                    } else {
                        val fallbackTag = extractEpisodeTag(comment.content)
                        commentsFragment.onTimestampClicked(comment.tag?.toString() ?: fallbackTag, timestampMs)
                    }
                }

                override fun updateDrawState(ds: TextPaint) {
                    super.updateDrawState(ds)
                    val spoiler = spannable.getSpans(start, end, ani.dantotsu.others.SpoilerPlugin.RedditSpoilerSpan::class.java).firstOrNull()
                    if (spoiler != null && !spoiler.revealed) {
                        ds.bgColor = Color.DKGRAY
                        ds.color = Color.DKGRAY
                        ds.isUnderlineText = false
                    } else {
                        ds.color = primaryColor
                        ds.typeface = Typeface.create(ds.typeface, Typeface.BOLD)
                        ds.isUnderlineText = true
                    }
                }
            }

            spannable.setSpan(clickableSpan, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }

        textView.text = spannable
        textView.movementMethod = LinkMovementMethod.getInstance()
    }

    /**
     * Builds the dialog for yes/no confirmation
     * no doesn't do anything, yes calls the callback
     * @param title the title of the dialog
     * @param message the message of the dialog
     * @param callback the callback to call when the user clicks yes
     */
    private fun dialogBuilder(title: String, message: String, callback: () -> Unit) {
        commentsFragment.activity.customAlertDialog().apply {
            setTitle(title)
            setMessage(message)
            setPosButton("Yes") {
                callback()
            }
            setNegButton("No") {}
        }.show()
    }

    private val usernameColors: Array<String> = arrayOf(
        "#9932cc",
        "#a020f0",
        "#8b008b",
        "#7b68ee",
        "#da70d6",
        "#dda0dd",
        "#ffe4b5",
        "#f0e68c",
        "#ffb6c1",
        "#fa8072",
        "#b03060",
        "#ff1493",
        "#ff00ff",
        "#ff69b4",
        "#dc143c",
        "#8b0000",
        "#ff0000",
        "#a0522d",
        "#f4a460",
        "#b8860b",
        "#ffa500",
        "#d2691e",
        "#ff6347",
        "#808000",
        "#ffd700",
        "#ffff54",
        "#8fbc8f",
        "#3cb371",
        "#008000",
        "#00fa9a",
        "#98fb98",
        "#00ff00",
        "#adff2f",
        "#32cd32",
        "#556b2f",
        "#9acd32",
        "#7fffd4",
        "#2f4f4f",
        "#5f9ea0",
        "#87ceeb",
        "#00bfff",
        "#00ffff",
        "#1e90ff",
        "#4682b4",
        "#0000ff",
        "#0000cd",
        "#00008b",
        "#191970",
        "#ffffff",
    )
}
