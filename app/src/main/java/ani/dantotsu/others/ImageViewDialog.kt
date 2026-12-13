package ani.dantotsu.others

import androidx.core.widget.NestedScrollView
import android.widget.FrameLayout
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.saveable.rememberSaveable
import ani.dantotsu.ui.theme.padding
import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.FragmentActivity
import ani.dantotsu.FileUrl
import ani.dantotsu.R
import ani.dantotsu.media.manga.MangaCache
import ani.dantotsu.media.manga.mangareader.BaseImageAdapter.Companion.loadBitmap
import ani.dantotsu.media.manga.mangareader.BaseImageAdapter.Companion.loadBitmapOld
import ani.dantotsu.media.manga.mangareader.BaseImageAdapter.Companion.mergeBitmap
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.saveImageToDownloads
import ani.dantotsu.shareImage
import ani.dantotsu.snackString
import ani.dantotsu.util.StoragePermissions.Companion.downloadsPermission
import com.bumptech.glide.load.resource.bitmap.BitmapTransformation
import com.davemorrissey.labs.subscaleview.ImageSource
import kotlinx.coroutines.launch
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import android.view.ViewGroup
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.components.SheetSurface
import ani.dantotsu.ui.theme.PoppinsFamily
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView
import ani.dantotsu.toast

/** A full image in a sheet (zoomable) with reload, save and share. */
class ImageViewDialog : ComposeBottomSheetFragment() {

    private var reload = false
    private var _title: String? = null
    private var _image: FileUrl? = null
    private var _image2: FileUrl? = null

    var onReloadPressed: ((ImageViewDialog) -> Unit)? = null
    var trans1: List<BitmapTransformation>? = null
    var trans2: List<BitmapTransformation>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        arguments?.let {
            _title = it.getString("title")?.replace(Regex("[\\\\/:*?\"<>|]"), "")
            reload = it.getBoolean("reload")
            _image = it.getSerialized("image")!!
            _image2 = it.getSerialized("image2")
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    override fun Content() {
        val (title, image, image2) = Triple(_title, _image, _image2)
        val context = LocalContext.current
        if (image == null || title == null) {
            LaunchedEffect(Unit) {
                dismiss()
                snackString(getString(R.string.error_getting_image_data))
            }
            return
        }
        var bitmap by remember { mutableStateOf<Bitmap?>(null) }
        var failed by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            val loaded = loadBitmaps(context, image, image2)
            if (loaded != null) bitmap = loaded
            else {
                toast(context.getString(R.string.loading_image_failed))
                failed = true
            }
        }
        val fade by animateFloatAsState(if (bitmap != null) 1f else 0f, tween(400), label = "imageFade")

        // bottom_sheet_image: the page scrolls under the buttons, which stay pinned to the bottom
        SheetSurface(handle = false) {
            Box(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                Column(Modifier.fillMaxWidth()) {
                    // this sheet kept its handle closer to the edge than the other sheets
                    Box(
                        Modifier.padding(top = 8.dp).align(Alignment.CenterHorizontally).size(width = 32.dp, height = 4.dp)
                            .clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.primary),
                    )
                    Text(
                        title,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp),
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                    )
                    // A real NestedScrollView: the image view claims touches, so a Compose scroller never
                    // saw drags that started on the page, and the sheet could not be swiped down.
                    AndroidView(
                        factory = { ctx -> createPageScroller(ctx) },
                        update = { scroller ->
                            val view = scroller.findViewById<SubsamplingScaleImageView>(R.id.bottomImageView)
                            val loaded = bitmap
                            if (loaded != null && !view.hasImage()) view.setImage(ImageSource.cachedBitmap(loaded))
                        },
                        onRelease = { it.findViewById<SubsamplingScaleImageView>(R.id.bottomImageView).recycle() },
                        modifier = Modifier.weight(1f, fill = false).fillMaxWidth().alpha(if (bitmap == null) 1f else fade),
                    )
                }
                if (failed) Icon(painterResource(R.drawable.ic_round_heart_broken_24), stringResource(R.string.no_internet), Modifier.align(Alignment.Center), tint = MaterialTheme.colorScheme.onSurface)
                else if (bitmap == null) CircularProgressIndicator(Modifier.align(Alignment.Center))
                Row(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(colorResource(R.color.nav_bg_inv), MaterialTheme.colorScheme.background)
                            )
                        )
                        .padding(MaterialTheme.padding.small),
                ) {
                    if (reload) {
                        DialogButton(
                            stringResource(R.string.reload), true, Modifier.weight(1f),
                            onLongClick = {
                                openLinkInBrowser(image.url)
                                if (image2 != null) openLinkInBrowser(image2.url)
                            },
                        ) { onReloadPressed?.invoke(this@ImageViewDialog) }
                    }
                    DialogButton(stringResource(R.string.save), bitmap != null, Modifier.weight(1f)) {
                        bitmap?.let { if (downloadsPermission(context as AppCompatActivity)) saveImageToDownloads(title, it, requireActivity()) }
                    }
                    DialogButton(stringResource(R.string.share), bitmap != null, Modifier.weight(1f)) {
                        bitmap?.let { shareImage(title, it, requireContext()) }
                    }
                }
            }
        }
    }

    override val opensOverImmersiveScreen = true

    private fun createPageScroller(ctx: Context): NestedScrollView = NestedScrollView(ctx).apply {
        val density = ctx.resources.displayMetrics.density
        val pad = (16 * density).toInt()
        val page = FrameLayout(ctx).apply { setPadding(pad, pad, pad, pad) }
        val image = SubsamplingScaleImageView(ctx).apply {
            id = R.id.bottomImageView
            isFocusable = false
            minimumHeight = (240 * density).toInt()
        }
        page.addView(image, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        // the 72dp bottom margin keeps the end of the page clear of the buttons
        addView(page, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = (72 * density).toInt() })
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun DialogButton(text: String, enabled: Boolean, modifier: Modifier, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
        androidx.compose.material3.Surface(
            shape = RoundedCornerShape(16.dp),
            color = androidx.compose.ui.graphics.Color.Transparent,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primaryContainer),
            modifier = modifier
                .padding(MaterialTheme.padding.small)
                .height(56.dp)
                .alpha(if (enabled) 1f else 0.38f)
                .combinedClickable(enabled = enabled, onClick = onClick, onLongClick = onLongClick),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text,
                    color = MaterialTheme.colorScheme.primary,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
                )
            }
        }
    }

    companion object {
        var preloadedBitmap: android.graphics.Bitmap? = null

        fun newInstance(
            title: String,
            image: FileUrl,
            showReload: Boolean = false,
            image2: FileUrl?,
            bitmap: android.graphics.Bitmap? = null
        ) = ImageViewDialog().apply {
            preloadedBitmap = bitmap
            arguments = Bundle().apply {
                putString("title", title)
                putBoolean("reload", showReload)
                putSerializable("image", image)
                putSerializable("image2", image2)
            }
        }

        fun newInstance(activity: FragmentActivity, title: String?, image: String?): Boolean {
            ImageViewDialog().apply {
                arguments = Bundle().apply {
                    putString("title", title ?: return false)
                    putSerializable("image", FileUrl(image ?: return false))
                }
                show(activity.supportFragmentManager, "image")
            }
            return true
        }
    }
    private suspend fun loadBitmaps(
        context: Context,
        image: FileUrl,
        image2: FileUrl?
    ): Bitmap? {
            val preloaded = preloadedBitmap
            preloadedBitmap = null
            val mangaCache = try { Injekt.get<MangaCache>() } catch (_: Exception) { null }

            var bitmap = if (preloaded != null && !preloaded.isRecycled) {
                preloaded
            } else {
                mangaCache?.getBitmap(image.url)
            }

            var bitmap2 = if (image2 != null) mangaCache?.getBitmap(image2.url) else null

            if (bitmap == null) {
                bitmap = context.loadBitmap(image, trans1 ?: listOf())
                if (bitmap == null) {
                    bitmap = context.loadBitmapOld(image, trans1 ?: listOf())
                }
            }
            if (image2 != null && bitmap2 == null) {
                bitmap2 = context.loadBitmap(image2, trans2 ?: listOf())
                if (bitmap2 == null) {
                    bitmap2 = context.loadBitmapOld(image2, trans2 ?: listOf())
                }
            }

            bitmap =
                if (bitmap2 != null && bitmap != null) mergeBitmap(bitmap, bitmap2) else bitmap

        return bitmap
    }
}
