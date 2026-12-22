package ani.dantotsu.media

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.initActivity
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.profile.activity.ActivityItemBuilder
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.toast
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import ani.dantotsu.util.AniMarkdown
import ani.dantotsu.util.customAlertDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ReviewViewActivity : AppCompatActivity() {
    private lateinit var review: Query.Review
    private var userRating by mutableStateOf("NO_VOTE")
    private var rating by mutableStateOf(0)
    private var ratingAmount by mutableStateOf(0)
    private var voting by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        review = intent.getSerializableExtra("review") as Query.Review
        val backdropUrl = intent.getStringExtra("backdropUrl")
            ?: review.user?.bannerImage
            ?: review.user?.avatar?.large
            ?: review.user?.avatar?.medium
        userRating = review.userRating
        rating = review.rating
        ratingAmount = review.ratingAmount
        val isOwnReview = review.user?.id == Anilist.userid
        val html = AniMarkdown.getFullAniHTML(review.body, ContextCompat.getColor(this, R.color.bg_opp))
        val openProfile = {
            startActivity(Intent(this, ProfileActivity::class.java).putExtra("userId", review.user?.id))
        }

        setContent {
            DantotsuTheme {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    NetworkImage(backdropUrl, Modifier.fillMaxSize().alpha(0.40f))
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(listOf(colorResource(R.color.nav_bg_inv), colorResource(R.color.nav_bg)))
                        )
                    )
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding()) {
                        Row(Modifier.fillMaxWidth().clickable { openProfile() }, verticalAlignment = Alignment.CenterVertically) {
                            NetworkImage(
                                review.user?.avatar?.medium,
                                Modifier.padding(12.dp).size(64.dp).clip(ani.dantotsu.ui.components.avatarShape()).clickable { openProfile() },
                            )
                            Text(
                                review.user?.name ?: "",
                                color = colorResource(R.color.bg_opp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp),
                                modifier = Modifier.padding(end = 4.dp),
                            )
                            Text(
                                "•", color = MaterialTheme.colorScheme.onBackground,
                                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 18.sp),
                                modifier = Modifier.padding(end = 4.dp).alpha(0.6f),
                            )
                            Text(
                                ActivityItemBuilder.getDateTime(review.createdAt),
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                                modifier = Modifier.weight(1f).padding(end = 6.dp).alpha(0.6f),
                            )
                            if (isOwnReview) {
                                Icon(
                                    painterResource(R.drawable.ic_round_edit_note_24), null,
                                    tint = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.padding(end = 6.dp).size(36.dp).clickable { editReview() }.padding(6.dp),
                                )
                                Icon(
                                    painterResource(R.drawable.ic_round_delete_24), null,
                                    tint = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.padding(end = 12.dp).size(36.dp).clickable { confirmDelete() }.padding(6.dp),
                                )
                            }
                        }
                        AndroidView(
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    settings.loadWithOverviewMode = true
                                    settings.useWideViewPort = true
                                    setInitialScale(1)
                                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                                    setLayerType(View.LAYER_TYPE_HARDWARE, null)
                                    webViewClient = object : WebViewClient() {
                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            super.onPageFinished(view, url)
                                            setBackgroundColor(android.graphics.Color.TRANSPARENT)
                                        }

                                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?) = true
                                    }
                                    loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
                                }
                            },
                            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 16.dp, end = 16.dp).padding(16.dp),
                        )
                        Column(
                            Modifier.align(Alignment.CenterHorizontally).padding(vertical = 32.dp)
                                .clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(top = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Thumb(rotated = true, selected = userRating == "DOWN_VOTE", modifier = Modifier.padding(end = 8.dp)) {
                                    rate(if (userRating == "DOWN_VOTE") "NO_VOTE" else "DOWN_VOTE")
                                }
                                Text(
                                    rating.toString(),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 18.sp),
                                    modifier = Modifier.padding(end = 4.dp),
                                )
                                Thumb(rotated = false, selected = userRating == "UP_VOTE", modifier = Modifier.padding(start = 8.dp)) {
                                    rate(if (userRating == "UP_VOTE") "NO_VOTE" else "UP_VOTE")
                                }
                            }
                            Text(
                                getString(R.string.vote_out_of_total, rating.toString(), ratingAmount.toString()),
                                color = MaterialTheme.colorScheme.onSurface,
                                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                                modifier = Modifier.padding(8.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun Thumb(rotated: Boolean, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
        Icon(
            painterResource(R.drawable.ic_thumbs), null,
            tint = if (selected) MaterialTheme.colorScheme.primary else LocalContentColorOrNormal(),
            modifier = modifier.size(36.dp).rotate(if (rotated) 180f else 0f).clickable(enabled = !voting, onClick = onClick),
        )
    }

    @androidx.compose.runtime.Composable
    private fun LocalContentColorOrNormal(): Color = MaterialTheme.colorScheme.onSurfaceVariant

    private fun editReview() {
        startActivity(
            Intent(this, ani.dantotsu.util.ActivityMarkdownCreator::class.java).apply {
                putExtra("type", "review")
                putExtra("edit", review.id)
                putExtra("mediaId", review.mediaId)
                putExtra("summary", review.summary)
                putExtra("score", review.score)
                putExtra("private", review.private)
                putExtra("other", review.body)
            }
        )
        finish()
    }

    private fun confirmDelete() {
        customAlertDialog().apply {
            setTitle(R.string.delete)
            setMessage(getString(R.string.delete_review_confirm))
            setPosButton(R.string.delete) {
                lifecycleScope.launch(Dispatchers.IO) {
                    val success = Anilist.mutation.deleteReview(review.id)
                    withContext(Dispatchers.Main) {
                        if (success) {
                            toast("Review deleted")
                            finish()
                        } else {
                            toast("Failed to delete review")
                        }
                    }
                }
            }
            setNegButton(R.string.cancel)
            show()
        }
    }

    private fun rate(value: String) {
        if (voting) return
        voting = true
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { Anilist.mutation.rateReview(review.id, value) }
            if (result != null) {
                val res = result.data.rateReview
                review.rating = res.rating
                review.ratingAmount = res.ratingAmount
                review.userRating = res.userRating
                userRating = res.userRating
                rating = res.rating
                ratingAmount = res.ratingAmount
            } else {
                toast(getString(R.string.error_message, "response is null"))
            }
            voting = false
        }
    }
}
