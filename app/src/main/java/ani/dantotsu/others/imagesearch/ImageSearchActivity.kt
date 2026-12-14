package ani.dantotsu.others.imagesearch

import ani.dantotsu.loadImage
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.viewinterop.AndroidView
import android.widget.ImageView
import ani.dantotsu.ui.theme.padding
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.App.Companion.context
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.initActivity
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.navBarHeight
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.toast
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Search for an anime by uploading a screenshot (trace.moe). */
class ImageSearchActivity : AppCompatActivity() {
    private val viewModel: ImageSearchViewModel by viewModels()

    private var loading by mutableStateOf(false)
    private var results by mutableStateOf<List<ImageSearchViewModel.ImageResult>>(emptyList())

    private val imageSelectionLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            uri?.let { imageUri ->
                val contentResolver = applicationContext.contentResolver
                lifecycleScope.launch(Dispatchers.IO) {
                    loading = true
                    val inputStream = contentResolver.openInputStream(imageUri)

                    if (inputStream != null) viewModel.analyzeImage(inputStream)
                    else toast(getString(R.string.error_loading_image))

                    loading = false
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        initActivity(this)
        ThemeManager(this).applyTheme()

        viewModel.searchResultLiveData.observe(this) { result ->
            result?.let { results = it.result.orEmpty() }
        }

        val density = resources.displayMetrics.density
        setContent {
            DantotsuTheme {
                Box(Modifier.fillMaxSize().padding(top = 32.dp)) {
                    Column(Modifier.fillMaxSize()) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                                .height(48.dp)
                                .clickable { onBackPressedDispatcher.onBackPressed() }
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_round_arrow_back_ios_new_24),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onBackground,
                            )
                            Text(
                                stringResource(R.string.search_by_image),
                                color = MaterialTheme.colorScheme.onBackground,
                                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                                modifier = Modifier.padding(start = 16.dp),
                            )
                        }
                        LazyColumn(
                            contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 92.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            items(results) { ResultCard(it) { openResult(it) } }
                        }
                    }
                    Button(
                        onClick = {
                            viewModel.clearResults()
                            results = emptyList()
                            imageSelectionLauncher.launch("image/*")
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(MaterialTheme.padding.medium)
                            .padding(bottom = (navBarHeight / density).dp)
                            .height(64.dp)
                            .padding(vertical = 6.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_round_image_search_24), contentDescription = null)
                        Text(
                            stringResource(R.string.upload_image),
                            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                    if (loading) CircularProgressIndicator(Modifier.align(Alignment.Center))
                }
            }
        }
    }

    private fun openResult(searchResult: ImageSearchViewModel.ImageResult) {
        lifecycleScope.launch(Dispatchers.IO) {
            val id = searchResult.anilist?.id?.toInt()
            if (id == null) {
                toast(getString(R.string.no_anilist_id_found))
                return@launch
            }
            val media = Anilist.query.getMedia(id, false)

            withContext(Dispatchers.Main) {
                media?.let {
                    startActivity(
                        Intent(this@ImageSearchActivity, MediaDetailsActivity::class.java)
                            .putExtra("media", it)
                    )
                }
            }
        }
    }
}

@Composable
private fun ResultCard(result: ImageSearchViewModel.ImageResult, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().padding(MaterialTheme.padding.small).clickable(onClick = onClick),
    ) {
        Column {
            // the preview keeps its own aspect ratio, as the old adjustViewBounds image did
            AndroidView(
                factory = { ctx -> ImageView(ctx).apply { adjustViewBounds = true } },
                update = { it.loadImage(result.image) },
                modifier = Modifier.fillMaxWidth().wrapContentHeight().background(colorResource(R.color.bg_black)),
            )
            Column(Modifier.padding(MaterialTheme.padding.medium)) {
                Text(
                    result.anilist?.title?.romaji.orEmpty(),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                )
                val dim = Modifier.alpha(0.66f)
                Text(
                    stringResource(R.string.episode_num, result.episode.toString()),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = TextStyle(fontFamily = PoppinsFamily, fontSize = 14.sp),
                    modifier = dim,
                )
                Row {
                    Text(
                        stringResource(R.string.similarity_text, String.format("%.1f", result.similarity?.times(100))),
                        color = MaterialTheme.colorScheme.onSurface,
                        style = TextStyle(fontFamily = PoppinsFamily, fontSize = 14.sp),
                        modifier = dim.weight(1f),
                    )
                    Text(
                        stringResource(R.string.time_range, toTimestamp(result.from), toTimestamp(result.to)),
                        color = MaterialTheme.colorScheme.onSurface,
                        style = TextStyle(fontFamily = PoppinsFamily, fontSize = 14.sp),
                        modifier = dim.weight(1f).padding(start = 8.dp, end = 8.dp, bottom = 4.dp),
                    )
                }
            }
        }
    }
}

private fun toTimestamp(seconds: Double?): String {
    val minutes = seconds?.div(60)?.toInt()
    val remainingSeconds = seconds?.mod(60.0)?.toInt()
    return "${minutes.toString().padStart(2, '0')}:${remainingSeconds.toString().padStart(2, '0')}"
}
