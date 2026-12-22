package ani.dantotsu.ui.components

import androidx.core.widget.NestedScrollView
import android.content.Context
import androidx.compose.foundation.layout.wrapContentHeight
import ani.dantotsu.media.roundCorners
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.basicMarquee
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.saveable.rememberSaveable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.foundation.clickable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.alpha
import ani.dantotsu.R
import ani.dantotsu.ui.tv.rememberTvEditState
import ani.dantotsu.ui.tv.tvClickToEdit
import ani.dantotsu.ui.theme.PoppinsFamily
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.ViewCompat
import androidx.core.view.doOnLayout
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.loadImage
import ani.dantotsu.ui.theme.DantotsuTheme

/** A bottom sheet fragment whose content is Compose. Subclasses only write [Content]. */
abstract class ComposeBottomSheetFragment : BottomSheetDialogFragment() {

    /**
     * Over the immersive readers the status bar hiding made Material slide the sheet in from the top of
     * the screen. Sheets without a text field can turn that keyboard/insets animation off.
     */
    protected open val opensOverImmersiveScreen: Boolean get() = false

    override fun onStart() {
        super.onStart()
        if (!opensOverImmersiveScreen) return
        dialog?.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            // the behaviour installs the callback during the first layout, so remove it after that
            ?.doOnLayout { ViewCompat.setWindowInsetsAnimationCallback(it, null) }
    }

    /** The sheet in Compose. Sheets built from views override [onCreateView] instead. */
    @Composable
    open fun Content() {}

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { DantotsuTheme { this@ComposeBottomSheetFragment.Content() } }
        }
}

/** Compose content to place inside a sheet that is otherwise built from views. */
fun Context.sheetCompose(content: @Composable () -> Unit) = ComposeView(this).apply {
    setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
    setContent { DantotsuTheme { content() } }
}

/**
 * A scrolling sheet body built the way the XML sheets were. A bottom sheet only shares drags with a
 * view scroller: with a Compose `verticalScroll` inside it, scrolling back drags the whole sheet.
 */
fun Context.sheetScroller(content: @Composable () -> Unit) = NestedScrollView(this).apply {
    isFillViewport = true
    overScrollMode = View.OVER_SCROLL_NEVER
    addView(sheetCompose(content))
}

/** The sheet surface (rounded top, theme surface) with the accent drag handle on top. */
@Composable
fun SheetSurface(handle: Boolean = true, content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            // M3 Expressive sheets round their top corners out to 28dp.
            .clip(RoundedCornerShape(topStart = sheetCorner(), topEnd = sheetCorner()))
            .background(MaterialTheme.colorScheme.surface),
    ) {
        if (handle) {
            Box(
                Modifier
                    .padding(top = 14.dp)
                    .align(Alignment.CenterHorizontally)
                    .size(width = 32.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
        content()
    }
}

/** The background androidx CardView gave itself; the old cards that set no colour used it. */
@Composable
fun cardViewColor(): Color = if (MaterialTheme.colorScheme.background.luminance() > 0.5f) Color.White else Color(0xFF424242)

/** A remote or local image loaded with the app's Glide setup (headers, proxy URL, caching). */
@Composable
fun NetworkImage(
    url: String?, modifier: Modifier = Modifier, scaleType: ImageView.ScaleType = ImageView.ScaleType.CENTER_CROP,
    size: Int = 0,
) {
    AndroidView(
        factory = { ctx -> ImageView(ctx).apply { this.scaleType = scaleType } },
        update = { it.loadImage(url, size) },
        // Compose does not clip embedded views, so a centre-cropped image would paint past its box
        modifier = modifier.clipToBounds(),
    )
}

/**
 * The app's outlined input: 16dp corners, a leading icon, the label as hint, Poppins bold text; the
 * outline is the primary container colour and turns primary when focused. [password] adds the reveal toggle.
 */
@Composable
fun LabeledField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    icon: Int? = null,
    enabled: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    password: Boolean = false,
    error: String? = null,
    imeAction: androidx.compose.ui.text.input.ImeAction = androidx.compose.ui.text.input.ImeAction.Default,
    onImeAction: (() -> Unit)? = null,
) {
    var revealed by rememberSaveable { mutableStateOf(false) }
    // on TV the field stays read-only while focus passes it, so the keyboard opens only on OK or a click
    val tvEdit = rememberTvEditState()
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        readOnly = tvEdit.readOnly,
        singleLine = true,
        label = { Text(label, style = TextStyle(fontFamily = PoppinsFamily)) },
        leadingIcon = icon?.let { { Icon(painterResource(it), contentDescription = null) } },
        trailingIcon = if (password) {
            {
                Icon(
                    painterResource(R.drawable.ic_round_remove_red_eye_24),
                    contentDescription = null,
                    modifier = Modifier.clickable(enabled = enabled) { revealed = !revealed },
                )
            }
        } else null,
        visualTransformation = if (password && !revealed) PasswordVisualTransformation() else VisualTransformation.None,
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(
            keyboardType = if (password) KeyboardType.Password else keyboardType,
            imeAction = imeAction,
        ),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onAny = {
            // a TV keyboard covers the screen: close it so the buttons under the field can be reached
            if (tvEdit.isTv) {
                tvEdit.deactivate()
                keyboard?.hide()
            }
            onImeAction?.invoke()
        }),
        textStyle = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.primaryContainer,
            disabledBorderColor = MaterialTheme.colorScheme.primaryContainer,
        ),
        modifier = modifier.heightIn(min = 56.dp).alpha(if (enabled) 1f else 0.5f).tvClickToEdit(tvEdit),
    )
}

/** The outlined 56dp action button with 16dp corners used at the bottom of the app's input sheets. */
@Composable
fun OutlinedActionButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primaryContainer),
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp),
    ) {
        Text(text, style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp))
    }
}

/** One dropdown entry as `item_dropdown` styled it: Poppins bold, secondary text colour, one marquee line. */
@Composable
fun DropdownLabel(text: String) {
    androidx.compose.material3.Text(
        text, maxLines = 1, softWrap = false,
        color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
        fontFamily = ani.dantotsu.ui.theme.PoppinsFamily,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        // item_dropdown rows were 56dp tall
        modifier = Modifier.heightIn(min = 56.dp).wrapContentHeight().basicMarquee(iterations = Int.MAX_VALUE),
    )
}

/**
 * A [NetworkImage] that can be carried into the next screen by a shared-element transition: the view
 * has a [transitionName], rounds itself (see [roundCorners]) and reports itself through [onView].
 */
@Composable
fun TransitionImage(url: String?, transitionName: String, modifier: Modifier = Modifier, onView: (ImageView) -> Unit = {}) {
    AndroidView(
        factory = { ctx ->
            ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                this.transitionName = transitionName
                roundCorners(16f)
                onView(this)
            }
        },
        update = { view ->
            // the transition hides its source view; a reused one must not stay blank
            view.visibility = android.view.View.VISIBLE
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) view.transitionAlpha = 1f
            view.loadImage(url)
        },
        modifier = modifier.clipToBounds(),
    )
}

/** Starts [intent], sharing [image] with the next screen when there is one. */
fun startWithSharedImage(context: android.content.Context, intent: android.content.Intent, image: ImageView?) {
    val activity = context as? android.app.Activity
    val options = if (activity != null && image != null) {
        androidx.core.app.ActivityOptionsCompat
            .makeSceneTransitionAnimation(activity, image, image.transitionName).toBundle()
    } else null
    context.startActivity(intent, options)
}

/** The 1dp line the XML layouts drew with `?android:attr/listDivider`, much fainter than a Material divider. */
@Composable
fun ListDivider(modifier: Modifier = Modifier) {
    AndroidView(
        factory = { ctx ->
            android.view.View(ctx).apply {
                val attrs = ctx.obtainStyledAttributes(intArrayOf(android.R.attr.listDivider))
                background = attrs.getDrawable(0)
                attrs.recycle()
            }
        },
        modifier = modifier.fillMaxWidth().height(1.dp),
    )
}

/** A sheet's top corners: 16dp, or 28dp with M3 Expressive on. */
@Composable
fun sheetCorner(): androidx.compose.ui.unit.Dp = if (ani.dantotsu.ui.theme.LocalExpressive.current) 28.dp else 16.dp
