package ani.dantotsu.media.novel

import ani.dantotsu.ui.components.fadingEdges
import ani.dantotsu.ui.components.cardViewColor
import ani.dantotsu.ui.theme.padding
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.widget.ImageView
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Observer
import ani.dantotsu.parsers.Book
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.copyToClipboard
import ani.dantotsu.loadImage
import ani.dantotsu.media.MediaDetailsViewModel
import ani.dantotsu.others.getSerialized
import ani.dantotsu.parsers.ShowResponse
import ani.dantotsu.tryWith
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.theme.PoppinsFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** A novel's details with its download links (long press a link to copy it). */
class BookDialog : ComposeBottomSheetFragment() {

    private val viewModel by activityViewModels<MediaDetailsViewModel>()

    private lateinit var novelName: String
    private lateinit var novel: ShowResponse
    private var source: Int = 0

    interface Callback {
        fun onDownloadTriggered(link: String)
    }

    private var callback: Callback? = null
    fun setCallback(callback: Callback) {
        this.callback = callback
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        arguments?.let {
            novelName = it.getString("novelName")!!
            novel = it.getSerialized("novel")!!
            source = it.getInt("source")
        }
        super.onCreate(savedInstanceState)
        lifecycleScope.launch(Dispatchers.IO) {
            viewModel.loadBook(novel, source)
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    override fun Content() {
        var book by remember { mutableStateOf(viewModel.book.value) }
        DisposableEffect(Unit) {
            val observer = Observer<Book?> { book = it }
            viewModel.book.observe(viewLifecycleOwner, observer)
            onDispose { viewModel.book.removeObserver(observer) }
        }
        val view = LocalView.current
        val scroll = rememberScrollState()
        Column(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .fadingEdges(scroll)
                .verticalScroll(scroll),
        ) {
            Box(
                Modifier
                    .padding(top = 8.dp)
                    .align(Alignment.CenterHorizontally)
                    .size(width = 32.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colorResource(R.color.nav_tab)),
            )
            book?.let { b ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 24.dp, top = 12.dp, end = 24.dp, bottom = 4.dp)
                        .height(IntrinsicSize.Min),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .width(108.dp)
                            .heightIn(min = 144.dp)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.Black),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(Modifier.size(32.dp))
                        AndroidView(
                            factory = { ctx -> ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP } },
                            update = { it.loadImage(b.img) },
                            modifier = Modifier.fillMaxWidth().fillMaxHeight(),
                        )
                    }
                    SelectionContainer(Modifier.weight(1f)) {
                        Text(
                            b.name,
                            color = MaterialTheme.colorScheme.onSurface,
                            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp),
                            modifier = Modifier.padding(MaterialTheme.padding.small).heightIn(min = 144.dp),
                        )
                    }
                }
                Text(
                    b.description.orEmpty(),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = TextStyle(fontFamily = PoppinsFamily, fontSize = 14.sp, lineHeight = 16.sp),
                    modifier = Modifier.padding(start = 24.dp, top = 4.dp, end = 24.dp, bottom = 8.dp).alpha(0.58f),
                )
                Text(
                    stringResource(R.string.downloads),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cardViewColor(),
                    modifier = Modifier.fillMaxWidth().padding(MaterialTheme.padding.medium),
                ) {
                    Column {
                        b.links.forEachIndexed { i, url ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(top = if (i == 0) 0.dp else 1.dp)
                                    .combinedClickable(
                                        onClick = {},
                                        onLongClick = { copyToClipboard(url.url, true) },
                                    )
                                    .heightIn(min = 64.dp)
                                    .padding(horizontal = 20.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    url.headers.orEmpty()["X-Chapter-Name"] ?: url.url,
                                    color = MaterialTheme.colorScheme.secondary,
                                    maxLines = 4,
                                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    painterResource(R.drawable.ic_download_24),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier
                                        .padding(start = 16.dp)
                                        .size(48.dp)
                                        .combinedClickable {
                                            tryWith(true) {
                                                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                                callback?.onDownloadTriggered(b.links[i].url)
                                            }
                                        }
                                        .padding(12.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    companion object {
        fun newInstance(novelName: String, novel: ShowResponse, source: Int): BookDialog {
            val bundle = Bundle().apply {
                putString("novelName", novelName)
                putInt("source", source)
                putSerializable("novel", novel)
            }
            return BookDialog().apply {
                arguments = bundle
            }
        }
    }
}
