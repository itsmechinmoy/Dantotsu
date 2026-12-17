package ani.dantotsu.others

import ani.dantotsu.ui.components.sheetCompose
import androidx.lifecycle.lifecycleScope
import android.widget.LinearLayout
import android.view.View
import android.view.MotionEvent
import android.view.LayoutInflater
import android.view.Gravity
import android.animation.ObjectAnimator
import androidx.core.widget.NestedScrollView
import android.widget.FrameLayout
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.size
import ani.dantotsu.ui.theme.padding
import android.content.Context
import android.content.DialogInterface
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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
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

    /** Runs when the sheet closes, however it was closed. */
    var onDismissed: (() -> Unit)? = null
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

    private var bitmap by mutableStateOf<Bitmap?>(null)
    private var failed by mutableStateOf(false)
    private var pageImage: SubsamplingScaleImageView? = null

    override val opensOverImmersiveScreen = true

    // bottom_sheet_image built from views, as it was: the page scrolls under the pinned buttons
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val context = requireContext()
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val match = FrameLayout.LayoutParams.MATCH_PARENT
        val wrap = FrameLayout.LayoutParams.WRAP_CONTENT

        val header = context.sheetCompose {
            Column(Modifier.fillMaxWidth()) {
                // this sheet kept its handle closer to the edge than the other sheets
                Box(
                    Modifier.padding(top = 8.dp).align(Alignment.CenterHorizontally).size(width = 32.dp, height = 4.dp)
                        .clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.primary),
                )
                Text(
                    _title.orEmpty(),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp),
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                )
            }
        }
        val image = SubsamplingScaleImageView(context).apply {
            id = R.id.bottomImageView
            isFocusable = false
            minimumHeight = dp(240)
        }
        pageImage = image
        val status = context.sheetCompose {
            Box(Modifier.fillMaxWidth().height(240.dp), contentAlignment = Alignment.Center) {
                if (failed) Icon(painterResource(R.drawable.ic_round_heart_broken_24), stringResource(R.string.no_internet), tint = MaterialTheme.colorScheme.onSurface)
                else if (bitmap == null) CircularProgressIndicator()
            }
        }
        val page = ZoomablePageFrame(context, image).apply {
            setPadding(dp(16), dp(16), dp(16), dp(16))
            addView(image, FrameLayout.LayoutParams(match, wrap))
            addView(status, FrameLayout.LayoutParams(match, wrap, Gravity.CENTER))
        }
        val scroller = NestedScrollView(context).apply {
            // the 72dp bottom margin keeps the end of the page clear of the buttons
            addView(page, FrameLayout.LayoutParams(match, wrap).apply { bottomMargin = dp(72) })
        }
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(header, LinearLayout.LayoutParams(match, wrap))
            addView(scroller, LinearLayout.LayoutParams(match, wrap))
        }
        return FrameLayout(context).apply {
            setBackgroundResource(R.drawable.bottom_sheet_background)
            addView(body, FrameLayout.LayoutParams(match, wrap).apply { bottomMargin = dp(16) })
            addView(context.sheetCompose { Buttons() }, FrameLayout.LayoutParams(match, wrap, Gravity.BOTTOM))
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val image = _image
        if (image == null || _title == null) {
            dismiss()
            snackString(getString(R.string.error_getting_image_data))
            return
        }
        val context = requireContext()
        viewLifecycleOwner.lifecycleScope.launch {
            val loaded = loadBitmaps(context, image, _image2)
            val page = pageImage ?: return@launch
            if (loaded != null) {
                bitmap = loaded
                page.setImage(ImageSource.cachedBitmap(loaded))
                ObjectAnimator.ofFloat(page, "alpha", 0f, 1f).setDuration(400L).start()
            } else {
                toast(context.getString(R.string.loading_image_failed))
                failed = true
            }
        }
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        onDismissed?.invoke()
    }

    override fun onDestroyView() {
        pageImage?.recycle()
        pageImage = null
        super.onDestroyView()
    }

    /**
     * The zoomable image keeps every drag that starts on it. Until it is zoomed in, hand vertical
     * drags back so the page scrolls and the sheet swipes down from there too.
     */
    private class ZoomablePageFrame(context: Context, private val image: SubsamplingScaleImageView) : FrameLayout(context) {
        private var pinching = false

        private val zoomed get() = image.isReady && image.scale > image.minScale * 1.01f

        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            pinching = event.pointerCount > 1
            if (pinching) parent?.requestDisallowInterceptTouchEvent(true)
            return super.dispatchTouchEvent(event)
        }

        override fun requestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
            if (pinching || zoomed) super.requestDisallowInterceptTouchEvent(disallowIntercept || pinching)
        }
    }

    @Composable
    private fun Buttons() {
        val title = _title ?: return
        val image = _image ?: return
        val image2 = _image2
        val context = LocalContext.current
        Row(
            Modifier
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
                bitmap?.let { if (downloadsPermission(requireActivity() as AppCompatActivity)) saveImageToDownloads(title, it, requireActivity()) }
            }
            DialogButton(stringResource(R.string.share), bitmap != null, Modifier.weight(1f)) {
                bitmap?.let { shareImage(title, it, requireContext()) }
            }
        }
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
