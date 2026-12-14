package ani.dantotsu.media

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.initActivity
import ani.dantotsu.ui.components.uniqueKeys
import ani.dantotsu.util.ActivityMarkdownCreator
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.components.ScreenTopBar
import ani.dantotsu.ui.theme.DantotsuTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ReviewActivity : AppCompatActivity() {
    private val reviews = mutableStateListOf<Query.Review>()
    private var loading by mutableStateOf(true)
    private var loadingMore by mutableStateOf(false)
    private var mediaId = 0
    private var currentPage = 1
    private var hasNextPage = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        mediaId = intent.getIntExtra("mediaId", -1)
        if (mediaId == -1) {
            finish()
            return
        }
        setContent {
            DantotsuTheme {
                val listState = rememberLazyListState()
                LaunchedEffect(listState) {
                    snapshotFlow { !listState.canScrollForward && listState.layoutInfo.totalItemsCount > 0 }
                        .distinctUntilChanged()
                        .collect { atEnd -> if (atEnd) loadMore() }
                }
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).navigationBarsPadding()) {
                    ScreenTopBar(getString(R.string.reviews), onBack = { onBackPressedDispatcher.onBackPressed() }) {
                        if (Anilist.token != null) {
                            Icon(
                                painterResource(R.drawable.ic_add), getString(R.string.menu),
                                tint = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.size(32.dp).clickable {
                                    startActivity(
                                        Intent(this@ReviewActivity, ActivityMarkdownCreator::class.java)
                                            .putExtra("type", "review")
                                            .putExtra("mediaId", mediaId)
                                    )
                                },
                            )
                        }
                    }
                    Box(Modifier.fillMaxSize()) {
                        LazyColumn(state = listState, modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                            val keys = reviews.uniqueKeys { it.id }
                            itemsIndexed(reviews, key = { i, _ -> keys[i] }) { _, review -> ReviewCard(review) }
                        }
                        if (loading || loadingMore) {
                            CircularProgressIndicator(
                                Modifier.align(if (loading) Alignment.Center else Alignment.BottomCenter).padding(bottom = if (loading) 0.dp else 32.dp)
                            )
                        }
                    }
                }
            }
        }
        lifecycleScope.launch {
            val response = withContext(Dispatchers.IO) { Anilist.query.getReviews(mediaId)?.data?.page }
            currentPage = response?.pageInfo?.currentPage ?: 1
            hasNextPage = response?.pageInfo?.hasNextPage ?: false
            response?.reviews?.let { reviews.addAll(it) }
            loading = false
        }
    }

    private fun loadMore() {
        if (loading || loadingMore || !hasNextPage) return
        loadingMore = true
        lifecycleScope.launch {
            val response = withContext(Dispatchers.IO) { Anilist.query.getReviews(mediaId, currentPage + 1) }
            currentPage = response?.data?.page?.pageInfo?.currentPage ?: currentPage
            hasNextPage = response?.data?.page?.pageInfo?.hasNextPage ?: false
            response?.data?.page?.reviews?.let { reviews.addAll(it) }
            loadingMore = false
        }
    }
}
