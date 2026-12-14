package ani.dantotsu.forum

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.ForumThread
import ani.dantotsu.connections.anilist.api.ThreadComment
import ani.dantotsu.initActivity
import ani.dantotsu.openLinkInCustomTab
import ani.dantotsu.profile.activity.ActivityItemBuilder
import ani.dantotsu.snackString
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.components.uniqueKeys
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import ani.dantotsu.util.ActivityMarkdownCreator
import ani.dantotsu.util.AniMarkdown
import ani.dantotsu.util.customAlertDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ThreadViewActivity : AppCompatActivity() {

    private val comments = mutableStateListOf<ThreadComment>()
    private var threadId: Int = -1
    private var thread by mutableStateOf<ForumThread?>(null)
    private var barTitle by mutableStateOf("")
    private var unavailable by mutableStateOf(false)
    private var commentsLoading by mutableStateOf(false)
    private var isSubscribed by mutableStateOf(false)
    private var liked by mutableStateOf(false)
    private var likeCount by mutableStateOf(0)
    private var currentPage = 1
    private var html: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)

        threadId = intent.getIntExtra("threadId", -1)
        if (threadId <= 0) {
            snackString("Error loading thread")
            openLinkInCustomTab("https://anilist.co/forum")
            finish()
            return
        }

        setContent {
            DantotsuTheme {
                val onBackground = MaterialTheme.colorScheme.onBackground
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
                        Row(
                            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).statusBarsPadding()
                                .height(56.dp).padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_round_arrow_back_ios_new_24), null, tint = onBackground,
                                modifier = Modifier.size(24.dp).clickable { onBackPressedDispatcher.onBackPressed() },
                            )
                            Text(
                                barTitle, color = onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp),
                                modifier = Modifier.weight(1f).padding(start = 16.dp).clickable(enabled = unavailable) {
                                    openLinkInCustomTab("https://anilist.co/forum/thread/$threadId")
                                },
                            )
                            Icon(
                                painterResource(R.drawable.ic_round_notifications_active_24), null, tint = onBackground,
                                modifier = Modifier.padding(end = 12.dp).size(28.dp).alpha(if (isSubscribed) 1f else 0.5f)
                                    .clickable { toggleSubscribe() }.padding(2.dp),
                            )
                            if (thread?.userId == Anilist.userid && thread != null) {
                                Icon(
                                    painterResource(R.drawable.ic_round_delete_24), null, tint = onBackground,
                                    modifier = Modifier.size(28.dp).clickable { confirmDelete(thread!!) }.padding(2.dp),
                                )
                            }
                        }
                        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 80.dp)) {
                            item {
                                thread?.let { t ->
                                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                                        Text(
                                            t.title ?: "", color = onBackground,
                                            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp),
                                        )
                                        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                            NetworkImage(t.user?.avatar?.medium, Modifier.size(40.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp)))
                                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                                Text(
                                                    t.user?.name ?: "Unknown", color = onBackground,
                                                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                                                )
                                                Text(
                                                    t.createdAt?.let { ActivityItemBuilder.getDateTime(it) } ?: "", color = onBackground,
                                                    style = TextStyle(fontFamily = PoppinsFamily, fontSize = 12.sp),
                                                    modifier = Modifier.alpha(0.6f),
                                                )
                                            }
                                            Row(Modifier.clickable { toggleLike(t) }.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    painterResource(R.drawable.ic_round_favorite_24), null,
                                                    tint = if (liked) colorResource(R.color.yt_red) else colorResource(R.color.bg_opp),
                                                    modifier = Modifier.size(20.dp),
                                                )
                                                Text(
                                                    likeCount.toString(), color = onBackground,
                                                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
                                                    modifier = Modifier.padding(start = 4.dp),
                                                )
                                            }
                                        }
                                        html?.let { page ->
                                            AndroidView(
                                                factory = { ctx -> createBodyWebView(ctx, page) },
                                                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                                            )
                                        }
                                    }
                                }
                                HorizontalDivider(color = onBackground.copy(alpha = 0.1f))
                                Text(
                                    getString(R.string.replies), color = onBackground,
                                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp),
                                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
                                )
                                if (commentsLoading) {
                                    Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator()
                                    }
                                }
                            }
                            val keys = comments.uniqueKeys { it.id }
                            itemsIndexed(comments, key = { i, _ -> keys[i] }) { _, comment ->
                                ThreadCommentCard(comment, threadId, this@ThreadViewActivity) { comments.remove(comment) }
                            }
                        }
                    }
                    if (Anilist.token != null) {
                        ExtendedFloatingActionButton(
                            onClick = {
                                startActivity(
                                    Intent(this@ThreadViewActivity, ActivityMarkdownCreator::class.java).apply {
                                        putExtra("type", "threadComment")
                                        putExtra("threadId", threadId)
                                    }
                                )
                            },
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            icon = { Icon(painterResource(R.drawable.ic_round_reply_24), null) },
                            text = {
                                Text(getString(R.string.reply), style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold))
                            },
                            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp),
                        )
                    }
                }
            }
        }

        loadThreadDetails()
        loadComments(true)
    }

    override fun onResume() {
        super.onResume()
        if (thread != null) loadComments(true)
    }

    private fun toggleSubscribe() {
        val newSub = !isSubscribed
        lifecycleScope.launch {
            val success = withContext(Dispatchers.IO) { Anilist.mutation.toggleThreadSubscription(threadId, newSub) }
            if (success) {
                isSubscribed = newSub
                snackString(if (isSubscribed) "Subscribed to thread" else "Unsubscribed from thread")
            } else {
                snackString("Failed to update thread subscription")
            }
        }
    }

    private fun toggleLike(t: ForumThread) {
        lifecycleScope.launch {
            val success = withContext(Dispatchers.IO) { Anilist.mutation.toggleLike(t.id, "THREAD") != null }
            if (success) {
                liked = !liked
                likeCount = if (liked) likeCount + 1 else (likeCount - 1).coerceAtLeast(0)
                t.isLiked = liked
                t.likeCount = likeCount
            }
        }
    }

    private fun confirmDelete(t: ForumThread) {
        customAlertDialog().apply {
            setTitle(R.string.delete)
            setMessage(R.string.delete_thread_confirm)
            setPosButton(R.string.delete) {
                lifecycleScope.launch {
                    val success = withContext(Dispatchers.IO) { Anilist.mutation.deleteThread(t.id) }
                    if (success) {
                        snackString("Thread deleted")
                        finish()
                    } else {
                        snackString("Failed to delete thread")
                    }
                }
            }
            setNegButton(R.string.cancel)
            show()
        }
    }

    private fun loadThreadDetails() {
        lifecycleScope.launch {
            val t = withContext(Dispatchers.IO) { Anilist.query.getThreadDetails(threadId)?.data?.thread }
            if (t != null) {
                thread = t
                barTitle = t.title ?: ""
                isSubscribed = t.isSubscribed ?: false
                liked = t.isLiked == true
                likeCount = t.likeCount ?: 0
                html = AniMarkdown.getFullAniHTML(t.body ?: "", ContextCompat.getColor(this@ThreadViewActivity, R.color.bg_opp))
            } else {
                unavailable = true
                snackString("Unable to load thread in app. Tap to view on AniList.")
            }
        }
    }

    private fun createBodyWebView(ctx: android.content.Context, page: String): WebView = WebView(ctx).apply {
        settings.apply {
            loadWithOverviewMode = true
            useWideViewPort = true
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        }
        webChromeClient = WebChromeClient()
        setInitialScale(1)
        setBackgroundColor(android.graphics.Color.TRANSPARENT)
        setLayerType(View.LAYER_TYPE_HARDWARE, null)
        webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false
                if (url.startsWith("https://www.youtube.com/embed") ||
                    url.startsWith("https://www.youtube-nocookie.com/embed") ||
                    url.startsWith("about:blank")
                ) return false
                openLinkInCustomTab(url)
                return true
            }
        }
        loadDataWithBaseURL("https://www.youtube-nocookie.com", page, "text/html", "UTF-8", null)
    }

    private fun loadComments(refresh: Boolean) {
        if (refresh) {
            currentPage = 1
            commentsLoading = true
        }
        lifecycleScope.launch {
            val res = withContext(Dispatchers.IO) { Anilist.query.getThreadComments(threadId, currentPage) }
            commentsLoading = false
            val page = res?.data?.page?.threadComments ?: emptyList()
            if (refresh) comments.clear()
            if (page.isNotEmpty()) {
                comments.addAll(page)
                currentPage++
            }
        }
    }
}
