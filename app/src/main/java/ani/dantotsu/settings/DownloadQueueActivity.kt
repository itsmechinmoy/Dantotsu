package ani.dantotsu.settings

import ani.dantotsu.ui.components.AppTabIndicator
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import ani.dantotsu.ui.components.fadingEdges
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.height
import ani.dantotsu.ui.components.uniqueKeys
import ani.dantotsu.ui.theme.padding
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import ani.dantotsu.ui.components.AppSwitch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.download.DownloadsManager
import ani.dantotsu.download.anime.AnimeDownloaderService
import ani.dantotsu.download.anime.AnimeServiceDataSingleton
import ani.dantotsu.download.manga.MangaDownloaderService
import ani.dantotsu.download.manga.MangaServiceDataSingleton
import ani.dantotsu.download.novel.NovelDownloaderService
import ani.dantotsu.download.novel.NovelServiceDataSingleton
import ani.dantotsu.initActivity
import ani.dantotsu.media.MediaType
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import ani.dantotsu.util.SizeFormatter
import ani.dantotsu.util.customAlertDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class DownloadQueueActivity : AppCompatActivity() {

    private val viewModel: DownloadQueueViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        setContent {
            DantotsuTheme {
                Column(
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).navigationBarsPadding()
                ) {
                    // old header: two 64dp buttons, then the large title and status below them
                    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 16.dp, top = 32.dp)) {
                        Icon(
                            painterResource(R.drawable.ic_round_arrow_back_ios_new_24), null,
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(64.dp).clip(RoundedCornerShape(16.dp))
                                .clickable { onBackPressedDispatcher.onBackPressed() }.padding(20.dp),
                        )
                        Box(Modifier.weight(1f))
                        Icon(
                            painterResource(R.drawable.ic_round_delete_24), null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)).clickable {
                                customAlertDialog().apply {
                                    setTitle(R.string.clear_queue)
                                    setMessage(R.string.clear_queue_confirm)
                                    setPosButton(R.string.yes) { viewModel.clearAllQueues() }
                                    setNegButton(R.string.no)
                                    show()
                                }
                            }.padding(20.dp),
                        )
                    }
                    Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 16.dp)) {
                        Text(
                            stringResource(R.string.download_queue), color = MaterialTheme.colorScheme.onBackground,
                            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 28.sp),
                        )
                        Text(
                            viewModel.statusText, color = MaterialTheme.colorScheme.onBackground,
                            style = TextStyle(fontFamily = PoppinsFamily, fontSize = 14.sp), modifier = Modifier.alpha(0.58f),
                        )
                    }
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    ) {
                        Row(Modifier.padding(MaterialTheme.padding.medium), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    stringResource(R.string.auto_delete_downloads), color = MaterialTheme.colorScheme.onSurface,
                                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                                )
                                Text(
                                    stringResource(R.string.auto_delete_downloads_desc), color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = TextStyle(fontFamily = PoppinsFamily, fontSize = 12.sp),
                                    modifier = Modifier.padding(top = 2.dp).alpha(0.7f),
                                )
                            }
                            AppSwitch(viewModel.autoDelete, onCheckedChange = viewModel::updateAutoDelete)
                        }
                    }
                    PrimaryTabRow(
                        selectedTabIndex = viewModel.selectedTabPosition, containerColor = MaterialTheme.colorScheme.background, indicator = { AppTabIndicator(viewModel.selectedTabPosition) },
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                    ) {
                        listOf("Anime", "Manga", "Novel").forEachIndexed { i, name ->
                            Tab(
                                selected = viewModel.selectedTabPosition == i,
                                selectedContentColor = MaterialTheme.colorScheme.primary,
                                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                onClick = { viewModel.selectTab(i) },
                                text = {
                                    Text(
                                        if (viewModel.tabCounts[i] > 0) "$name (${viewModel.tabCounts[i]})" else name,
                                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
                                    )
                                },
                            )
                        }
                    }
                    if (viewModel.items.isEmpty()) {
                        Column(
                            Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_download_24), null, tint = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.size(96.dp).alpha(0.5f),
                            )
                            Text(
                                stringResource(R.string.download_not_found), color = MaterialTheme.colorScheme.onBackground,
                                textAlign = TextAlign.Center,
                                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
                                modifier = Modifier.padding(top = 16.dp).alpha(0.7f),
                            )
                        }
                    } else {
                        val state = rememberLazyListState()
                        LazyColumn(Modifier.fillMaxSize().fadingEdges(state), state, androidx.compose.foundation.layout.PaddingValues(bottom = 64.dp)) {
                            val keys = viewModel.items.uniqueKeys { it.key() }
                            itemsIndexed(viewModel.items, key = { i, _ -> keys[i] }) { _, item -> DownloadRow(item) }
                        }
                    }
                }
            }
        }
    }

    private fun DownloadsListItem.key(): String = when (this) {
        is DownloadsListItem.Header -> "h:$title"
        is DownloadsListItem.QueueItemWrapper -> "q:${queueItem.type}:${queueItem.uniqueId}"
        is DownloadsListItem.DownloadedMediaItem -> "m:$type:$title"
    }

    @Composable
    private fun DownloadRow(item: DownloadsListItem) {
        if (item is DownloadsListItem.Header) {
            Text(
                item.title, color = MaterialTheme.colorScheme.primary,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp),
            )
            return
        }
        val title: String
        val subtitle: String
        val progress: Int?
        val showProgress: Boolean
        val actionIcon: Int
        val onAction: () -> Unit
        when (item) {
            is DownloadsListItem.QueueItemWrapper -> {
                title = item.queueItem.title
                subtitle = "${item.queueItem.subTitle} • ${item.queueItem.type}"
                progress = item.progress
                showProgress = item.queueItem.isActive
                actionIcon = R.drawable.ic_circle_cancel
                onAction = { viewModel.cancelTask(item.queueItem) }
            }
            is DownloadsListItem.DownloadedMediaItem -> {
                title = item.title
                val unit = when (item.type) {
                    MediaType.ANIME -> if (item.count == 1) "episode" else "episodes"
                    else -> if (item.count == 1) "chapter" else "chapters"
                }
                subtitle = "${item.count} $unit • ${SizeFormatter.formatBytes(item.sizeBytes)}"
                progress = null
                showProgress = false
                actionIcon = R.drawable.ic_round_delete_24
                onAction = { showDeleteMediaDialog(item.title, item.type) }
            }
            else -> return
        }
        val cover = viewModel.coverPathCache[title]
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (cover != null) {
                    NetworkImage(cover, Modifier.size(width = 60.dp, height = 84.dp).clip(RoundedCornerShape(8.dp)))
                    Box(Modifier.size(12.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        title, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                    )
                    Text(
                        subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = PoppinsFamily, fontSize = 12.sp), modifier = Modifier.padding(top = 2.dp).alpha(0.7f),
                    )
                    if (showProgress) {
                        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (progress != null) {
                                ani.dantotsu.ui.components.AppLinearProgress(progress = { progress / 100f }, modifier = Modifier.weight(1f).height(6.dp), trackColor = MaterialTheme.colorScheme.surface, strokeCap = androidx.compose.ui.graphics.StrokeCap.Round)
                            } else {
                                ani.dantotsu.ui.components.AppLinearProgress(Modifier.weight(1f).height(6.dp), trackColor = MaterialTheme.colorScheme.surface, strokeCap = androidx.compose.ui.graphics.StrokeCap.Round)
                            }
                            Text(
                                "${progress ?: 0}%", color = MaterialTheme.colorScheme.primary,
                                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp),
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                    }
                }
                Icon(
                    painterResource(actionIcon), null, tint = if (actionIcon == R.drawable.ic_circle_cancel) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(40.dp).clickable(onClick = onAction).padding(MaterialTheme.padding.small),
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onScreenVisible()
    }

    override fun onPause() {
        super.onPause()
        viewModel.stopUpdating()
    }

    private fun showDeleteMediaDialog(title: String, type: MediaType) {
        customAlertDialog().apply {
            setTitle("Delete Downloads")
            setMessage(getString(R.string.clear_media_confirm, title))
            setPosButton(R.string.yes) {
                viewModel.deleteMedia(title, type)
            }
            setNegButton(R.string.no)
            show()
        }
    }
}

sealed class QueueItem {
    abstract val title: String
    abstract val subTitle: String
    abstract val type: String
    abstract val uniqueId: String
    abstract val isActive: Boolean
    abstract val mediaType: MediaType

    data class Anime(val task: AnimeDownloaderService.AnimeDownloadTask, override val isActive: Boolean) : QueueItem() {
        override val title: String get() = task.title
        override val subTitle: String get() = task.episode
        override val type: String get() = "Anime"
        override val uniqueId: String get() = task.getTaskName()
        override val mediaType: MediaType get() = MediaType.ANIME
    }

    data class Manga(val task: MangaDownloaderService.DownloadTask, override val isActive: Boolean) : QueueItem() {
        override val title: String get() = task.title
        override val subTitle: String get() = task.chapter
        override val type: String get() = "Manga"
        override val uniqueId: String get() = task.chapter
        override val mediaType: MediaType get() = MediaType.MANGA
    }

    data class Novel(val task: NovelDownloaderService.DownloadTask, override val isActive: Boolean) : QueueItem() {
        override val title: String get() = task.title
        override val subTitle: String get() = task.chapter
        override val type: String get() = "Novel"
        override val uniqueId: String get() = task.chapter
        override val mediaType: MediaType get() = MediaType.NOVEL
    }
}

sealed class DownloadsListItem {
    data class Header(val title: String) : DownloadsListItem()
    data class QueueItemWrapper(val queueItem: QueueItem, val progress: Int?) : DownloadsListItem()
    data class DownloadedMediaItem(
        val title: String,
        val type: MediaType,
        val count: Int,
        val sizeBytes: Long
    ) : DownloadsListItem()
}
