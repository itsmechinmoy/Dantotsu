package ani.dantotsu.home.status

import ani.dantotsu.ui.components.startWithSharedImage
import ani.dantotsu.ui.components.TransitionImage
import ani.dantotsu.ui.components.fadingEdges
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.font.FontWeight
import ani.dantotsu.ui.theme.padding
import android.content.Context
import android.content.Intent
import android.util.AttributeSet
import android.view.Gravity
import android.widget.ImageView
import android.widget.TextView
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.FragmentActivity
import ani.dantotsu.R
import ani.dantotsu.blurImage
import ani.dantotsu.buildMarkwon
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Activity
import ani.dantotsu.home.status.listener.StoriesCallback
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.profile.User
import ani.dantotsu.profile.UsersDialogFragment
import ani.dantotsu.profile.activity.ActivityItemBuilder
import ani.dantotsu.profile.activity.RepliesBottomDialog
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.util.AniMarkdown
import ani.dantotsu.util.AnilistLinkParser
import ani.dantotsu.util.Logger
import com.flaviofaria.kenburnsview.KenBurnsView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs

/** Full-screen, auto-advancing story viewer for the activity feed. */
@OptIn(ExperimentalFoundationApi::class)
class Stories @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : AbstractComposeView(context, attrs, defStyleAttr) {
    private var activityList by mutableStateOf<List<Activity>>(emptyList())
    private var storyIndex by mutableIntStateOf(1)
    private var percent by mutableIntStateOf(0)

    /** Bumped when a story's like state changes, since [Activity] fields are not observable. */
    private var interactionVersion by mutableIntStateOf(0)
    private val storiesListener: StoriesCallback? = context as? StoriesCallback
    private val storyDuration = 6
    private val timer = StoryTimer(storyDuration * 1000L)

    fun setStoriesList(activityList: List<Activity>, startIndex: Int = 1) {
        this.activityList = activityList
        this.storyIndex = startIndex
        showStory()
    }

    fun pause() = timer.pause()

    fun resume() = timer.resume()

    // ---- playback ------------------------------------------------------------------------------

    private fun showStory() {
        percent = 0
        timer.setOnTimerCompletedListener {
            Logger.log("onAnimationEnd: $storyIndex")
            if (storyIndex < activityList.size) {
                storyIndex += 1
                showStory()
            } else {
                onStoriesCompleted()
            }
        }
        timer.setOnPercentTickListener { percent = it }
        markWatched(activityList[storyIndex - 1])
        timer.start()
    }

    private fun markWatched(story: Activity) {
        val key = "activities"
        val set = PrefManager.getCustomVal<Set<String>>(key, emptySet())
            .mapNotNull { it.toIntOrNull() }.toSet().plus(story.id)
        PrefManager.setCustomVal(key, set.sorted().takeLast(200).map { it.toString() }.toSet())
    }

    private fun rightPanelTouch() {
        Logger.log("rightPanelTouch: $storyIndex")
        if (storyIndex == activityList.size) {
            onStoriesCompleted()
            return
        }
        timer.cancel()
        if (storyIndex <= activityList.size) storyIndex += 1
        showStory()
    }

    private fun leftPanelTouch() {
        Logger.log("leftPanelTouch: $storyIndex")
        if (storyIndex == 1) {
            onStoriesPrevious()
            return
        }
        timer.cancel()
        if (storyIndex > 1) storyIndex -= 1
        showStory()
    }

    private fun onStoriesCompleted() {
        Logger.log("onStoriesCompleted")
        storiesListener?.let {
            storyIndex = 1
            percent = 0
            it.onStoriesEnd()
        }
    }

    private fun onStoriesPrevious() {
        storiesListener?.let {
            storyIndex = 1
            percent = 0
            it.onStoriesStart()
        }
    }

    // ---- gestures ------------------------------------------------------------------------------

    /**
     * Watches (without consuming) the pointer: holding pauses the story, a quick tap goes to the
     * previous or next story depending on the side, and a horizontal swipe skips a whole user.
     */
    private fun Modifier.storyGestures(textMode: Boolean): Modifier = pointerInput(textMode) {
        val swipeThreshold = 100f
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            pause()
            val start = down.position
            var last = start
            var moved = false
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull() ?: break
                last = change.position
                if (abs(last.x - start.x) > swipeThreshold || abs(last.y - start.y) > swipeThreshold) moved = true
                if (!change.pressed) {
                    val quick = change.uptimeMillis - down.uptimeMillis < 200
                    if (quick && !moved) tap(last.x, size.width.toFloat(), textMode) else resume()
                    val dx = last.x - start.x
                    val dy = last.y - start.y
                    if (abs(dx) > swipeThreshold && abs(dy) <= 10) {
                        if (dx > 0) onStoriesPrevious() else onStoriesCompleted()
                    }
                    break
                }
            }
        }
    }

    private fun tap(x: Float, width: Float, textMode: Boolean) {
        if (textMode) {
            when {
                x < width * 0.15 -> leftPanelTouch()
                x > width * 0.85 -> rightPanelTouch()
                else -> resume()
            }
        } else if (x < width / 2) {
            leftPanelTouch()
        } else {
            rightPanelTouch()
        }
    }

    // ---- UI ------------------------------------------------------------------------------------

    @Composable
    override fun Content() {
        DantotsuTheme {
            interactionVersion // read here, so a like or a new reply count redraws the story
            val story = activityList.getOrNull(storyIndex - 1) ?: return@DantotsuTheme
            val isList = story.typename == "ListActivity"
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                if (isList) StoryBackdrop(story)
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(listOf(colorResource(R.color.nav_bg_inv), MaterialTheme.colorScheme.background))
                    )
                )
                Box(Modifier.fillMaxSize().storyGestures(false))
                if (isList) ListStoryBody(story) else TextStoryBody(story)
                Column(Modifier.fillMaxWidth()) {
                    ProgressBars()
                    StoryUser(story)
                }
                Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (isList) listCaption(story) else "",
                        color = colorResource(R.color.bg_opp), fontSize = 16.sp, maxLines = 3, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                    )
                    // the counts go in as values: [story] is the same object after a like, and an unused
                    // version argument is ignored by the Compose compiler, so the buttons kept the old state
                    StoryActions(story, story.replyCount, story.isLiked == true, story.likeCount ?: 0)
                }
            }
        }
    }

    @Composable
    private fun StoryBackdrop(story: Activity) {
        val animated = remember { PrefManager.getVal<Boolean>(PrefName.BannerAnimations) }
        val cover = story.media?.coverImage?.extraLarge ?: story.media?.coverImage?.large
        AndroidView(
            factory = { ctx -> (if (animated) KenBurnsView(ctx) else ImageView(ctx)).apply { scaleType = ImageView.ScaleType.CENTER_CROP } },
            update = { blurImage(it as ImageView, story.media?.bannerImage ?: cover) },
            modifier = Modifier.fillMaxSize().clipToBounds(),
        )
    }

    @Composable
    private fun ProgressBars() {
        val primary = MaterialTheme.colorScheme.primary
        val onPrimary = MaterialTheme.colorScheme.onPrimary
        Row(Modifier.fillMaxWidth().padding(top = 10.dp).height(24.dp).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            for (i in 1..activityList.size) {
                val fill = when {
                    i < storyIndex -> 1f
                    i == storyIndex -> percent / 100f
                    else -> 0f
                }
                Box(Modifier.weight(1f).padding(horizontal = 3.dp).height(4.dp).background(primary)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(fill).background(onPrimary))
                }
            }
        }
    }

    @Composable
    private fun StoryUser(story: Activity) {
        Row(
            Modifier.fillMaxWidth().clickable { openProfile(story) }.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NetworkImage(story.user?.avatar?.large ?: story.user?.avatar?.medium, Modifier.size(32.dp).clip(ani.dantotsu.ui.components.avatarShape()))
            Text(story.user?.name.orEmpty(), color = colorResource(R.color.bg_opp), fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.padding(start = 12.dp, end = 4.dp))
            Text("•", color = colorResource(R.color.bg_opp), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(end = 4.dp).alpha(0.6f))
            Text(
                ActivityItemBuilder.getDateTime(story.createdAt), color = colorResource(R.color.bg_opp),
                fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f).padding(end = 6.dp).alpha(0.6f),
            )
        }
    }

    private fun openProfile(story: Activity) {
        val uid = story.user?.id ?: story.userId
        val uname = story.user?.name
        if ((uid != null && uid > 0) || !uname.isNullOrBlank()) {
            context.startActivity(
                Intent(context, ProfileActivity::class.java).apply {
                    if (uid != null && uid > 0) putExtra("userId", uid)
                    if (!uname.isNullOrBlank()) putExtra("username", uname)
                }
            )
        }
    }

    @Composable
    private fun ListStoryBody(story: Activity) {
        val cover = story.media?.coverImage?.extraLarge ?: story.media?.coverImage?.large
        var view: android.widget.ImageView? = null
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Surface(shape = RoundedCornerShape(16.dp), shadowElevation = 4.dp, modifier = Modifier.padding(bottom = 32.dp)) {
                TransitionImage(
                    cover, "mediaCover",
                    Modifier.size(width = 172.dp, height = 256.dp).clickable {
                        startWithSharedImage(
                            context, Intent(context, MediaDetailsActivity::class.java).putExtra("mediaId", story.media?.id), view
                        )
                    },
                ) { view = it }
            }
        }
    }

    private fun listCaption(story: Activity): String {
        val status = story.status?.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
        val finished = story.status?.let { s ->
            listOf("completed", "plans", "repeating", "paused", "dropped").any { s.contains(it) }
        } == true
        val suffix = if (!finished) "of ${story.media?.title?.userPreferred}" else ""
        return "$status ${story.progress ?: story.media?.title?.userPreferred} $suffix"
    }

    @Composable
    private fun TextStoryBody(story: Activity) {
        val raw = (if (story.typename == "MessageActivity") story.message else story.text) ?: ""
        val links = remember(story.id) { AnilistLinkParser.extractAnilistLinks(raw) }
        var html by remember(story.id) {
            mutableStateOf(AnilistLinkParser.removeAnilistUrlsFromHtml(AniMarkdown.getBasicAniHTML(raw)))
        }
        var previews by remember(story.id) { mutableStateOf<List<ani.dantotsu.media.Media>>(emptyList()) }
        LaunchedEffect(story.id) {
            if (links.isEmpty()) return@LaunchedEffect
            val mediaList = withContext(Dispatchers.IO) { Anilist.query.getMediaList(links.map { it.id }.distinct()) }
            val map = mediaList?.associateBy { it.id } ?: emptyMap()
            if (map.isNotEmpty()) {
                html = AnilistLinkParser.replaceAnilistUrlsInHtml(
                    AniMarkdown.getBasicAniHTML(raw), map.mapValues { (_, media) -> media.userPreferredName }
                )
            }
            previews = links.mapNotNull { map[it.id] }
        }
        val markwon = remember { buildMarkwon(context, false) }
        val scroll = rememberScrollState()
        Column(
            Modifier.fillMaxSize().padding(top = 88.dp, bottom = 108.dp).storyGestures(true)
                .fadingEdges(scroll).verticalScroll(scroll).padding(horizontal = 16.dp),
        ) {
            AndroidView(
                factory = { ctx ->
                    TextView(ctx).apply {
                        setTextColor(ctx.getColor(R.color.bg_white))
                        typeface = androidx.core.content.res.ResourcesCompat.getFont(ctx, R.font.poppins_semi_bold)
                        textSize = 18f
                        gravity = Gravity.CENTER
                    }
                },
                update = { markwon.setMarkdown(it, html) },
                modifier = Modifier.fillMaxWidth(),
            )
            previews.forEach { media ->
                AndroidView({ ctx -> AnilistLinkPreviewView(ctx).also { it.setMediaData(media) } }, Modifier.fillMaxWidth())
            }
        }
    }

    @Composable
    private fun StoryActions(story: Activity, replyCount: Int, liked: Boolean, likeCount: Int) {
        val userList = remember(story.id) {
            arrayListOf<User>().also { list ->
                story.likes?.forEach { i ->
                    list.add(User(i.id, i.name.toString(), i.avatar?.medium, i.bannerImage, isFollowing = i.isFollowing, isFollower = i.isFollower))
                }
            }
        }
        val opp = colorResource(R.color.bg_opp)
        Column(
            Modifier.clickable { openReplies(story) }.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(painterResource(R.drawable.ic_round_comment_24), null, tint = opp)
            Text(replyCount.toString(), color = opp, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
        }
        Column(
            Modifier.combinedClickable(onClick = { like() }, onLongClick = { showLikes(story, userList) }).padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(painterResource(R.drawable.ic_round_favorite_24), null, tint = if (liked) colorResource(R.color.yt_red) else opp)
            Text(likeCount.toString(), color = opp, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
        }
    }

    private fun openReplies(story: Activity) {
        val host = context as? FragmentActivity ?: return
        pause()
        RepliesBottomDialog.newInstance(story.id).apply {
            onRepliesLoaded = { count ->
                if (story.replyCount != count) {
                    story.replyCount = count
                    interactionVersion++
                }
            }
            onDialogClosed = {
                host.window?.decorView?.post {
                    if (!host.isFinishing && !host.isDestroyed && host.hasWindowFocus()) resume()
                }
            }
        }.show(host.supportFragmentManager, "replies")
    }

    private fun showLikes(story: Activity, userList: ArrayList<User>) {
        val host = context as? FragmentActivity ?: return
        if (userList.isNotEmpty() || (story.likeCount ?: 0) <= 0) {
            UsersDialogFragment().apply {
                userList(userList)
                show(host.supportFragmentManager, "dialog")
            }
            return
        }
        pause()
        CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
            val feed = Anilist.query.getFeed(userId = null, page = 1, activityId = story.id)
            val fetchedLikes = (feed?.data?.activity ?: feed?.data?.page?.activities?.firstOrNull())?.likes
            withContext(Dispatchers.Main) {
                if (host.isFinishing || host.isDestroyed) return@withContext
                val fetched = arrayListOf<User>()
                fetchedLikes?.forEach { i ->
                    fetched.add(User(i.id, i.name.toString(), i.avatar?.medium, i.bannerImage, isFollowing = i.isFollowing, isFollower = i.isFollower))
                }
                if (fetched.isNotEmpty()) {
                    story.likes = fetchedLikes
                    userList.clear()
                    userList.addAll(fetched)
                }
                UsersDialogFragment().apply {
                    userList(if (fetched.isNotEmpty()) fetched else userList)
                    show(host.supportFragmentManager, "dialog")
                }
            }
        }
    }

    fun like() {
        val story = activityList.getOrNull(storyIndex - 1) ?: return
        CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
            val res = Anilist.mutation.toggleLike(story.id, "ACTIVITY")
            withContext(Dispatchers.Main) {
                if (res != null) {
                    story.likeCount = if (story.isLiked == true) story.likeCount?.minus(1) else story.likeCount?.plus(1)
                    story.isLiked = !story.isLiked!!
                    interactionVersion++
                } else {
                    snackString("Failed to like activity")
                }
            }
        }
    }
}
