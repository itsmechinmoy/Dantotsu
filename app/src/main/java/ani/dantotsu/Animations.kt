package ani.dantotsu

import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.Animatable
import ani.dantotsu.ui.theme.padding
import android.animation.ObjectAnimator
import android.content.Context
import android.os.CountDownTimer
import android.view.LayoutInflater
import android.view.View
import android.view.ViewAnimationUtils
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.AlphaAnimation
import android.view.animation.Animation
import android.view.animation.AnimationSet
import android.view.animation.OvershootInterpolator
import android.view.animation.ScaleAnimation
import android.view.animation.TranslateAnimation
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import ani.dantotsu.media.Media
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import kotlinx.coroutines.delay
import uy.kohesive.injekt.api.get
import kotlin.math.max
import kotlin.time.Duration.Companion.milliseconds

fun setAnimation(
    context: Context,
    viewToAnimate: View,
    duration: Long = 150,
    list: FloatArray = floatArrayOf(0.0f, 1.0f, 0.0f, 1.0f),
    pivot: Pair<Float, Float> = 0.5f to 0.5f
) {
    if (PrefManager.getVal(PrefName.LayoutAnimations)) {
        val anim = ScaleAnimation(
            list[0],
            list[1],
            list[2],
            list[3],
            Animation.RELATIVE_TO_SELF,
            pivot.first,
            Animation.RELATIVE_TO_SELF,
            pivot.second
        )
        anim.duration = (duration * PrefManager.getVal(PrefName.AnimationSpeed) as Float).toLong()
        anim.setInterpolator(context, R.anim.over_shoot)
        viewToAnimate.startAnimation(anim)
    }
}

fun View.circularReveal(ex: Int, ey: Int, subX: Boolean, time: Long) {
    ViewAnimationUtils.createCircularReveal(
        this,
        if (subX) ex - x.toInt() else ex,
        ey - y.toInt(),
        0f,
        max(height, width).toFloat()
    ).setDuration(time).start()
}

fun countDown(media: Media, view: ViewGroup) {
    if (media.anime?.nextAiringEpisode != null && media.anime.nextAiringEpisodeTime != null
        && media.anime.nextAiringEpisodeTime!! - System.currentTimeMillis() / 1000 <= 86400 * 28.toLong()
    ) {
        for (i in view.childCount - 1 downTo 0) {
            if (view.getChildAt(i).tag == "countdown_view") view.removeViewAt(i)
        }
        val airingAt = media.anime.nextAiringEpisodeTime!! * 1000
        val nextEpisode = media.anime.nextAiringEpisode!! + 1
        val composeView = ComposeView(view.context).apply {
            tag = "countdown_view"
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent { DantotsuTheme { CountdownBadge(nextEpisode, airingAt) } }
        }
        view.addView(composeView, 0)
    }
}

@Composable
fun CountdownBadge(episode: Int, airingAt: Long) {
    val context = LocalContext.current
    var remaining by remember { mutableLongStateOf((airingAt - System.currentTimeMillis()) / 1000) }
    LaunchedEffect(airingAt) {
        while (remaining > 0) {
            delay(1000)
            remaining = (airingAt - System.currentTimeMillis()) / 1000
        }
        snackString(context.getString(R.string.congrats_vro))
    }
    if (remaining <= 0) return
    val a = remaining
    Column(Modifier.padding(MaterialTheme.padding.small), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            context.getString(R.string.episode_release_countdown, episode).uppercase(),
            color = colorResource(R.color.fg), textAlign = TextAlign.Center,
            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
            modifier = Modifier.alpha(0.58f),
        )
        Text(
            context.getString(R.string.time_format, a / 86400, a % 86400 / 3600, a % 86400 % 3600 / 60, a % 86400 % 3600 % 60)
                .uppercase(),
            color = MaterialTheme.colorScheme.onBackground,
            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
        )
    }
}

fun displayTimer(media: Media, view: ViewGroup) {
    when {
        media.anime != null -> countDown(media, view)
        else -> {}
    }
}

/**
 * The Compose form of [setSlideUp] (and [setSlideIn] with [fromSide]): fade in while sliding in by
 * the view's own size, once. [order] staggers siblings like a 0.25 LayoutAnimationController.
 */
@Composable
fun Modifier.slideEntrance(fromSide: Boolean = false, order: Int = 0): Modifier {
    if (!remember { PrefManager.getVal<Boolean>(PrefName.LayoutAnimations) }) return this
    val speed = remember { PrefManager.getVal<Float>(PrefName.AnimationSpeed) }
    var done by rememberSaveable { mutableStateOf(false) }
    val alpha = remember { Animatable(if (done) 1f else 0f) }
    val shift = remember { Animatable(if (done) 0f else 1f) }
    LaunchedEffect(Unit) {
        // finally: an animation cut short (the tabs rebuilt after a service change) still ends in place
        try {
            if (!done) {
                val wait = (order * 0.25f * 750 * speed).toLong()
                // timed on the clock as well: a stalled animation must not leave a row faded or off to the side
                withTimeoutOrNull(wait + (750 * speed).toLong() + 100) {
                    delay(wait)
                    launch { alpha.animateTo(1f, tween((500 * speed).toInt())) }
                    val overshoot = OvershootInterpolator(1.1f)
                    shift.animateTo(0f, tween((750 * speed).toInt(), easing = Easing { overshoot.getInterpolation(it) }))
                }
            }
        } finally {
            done = true
        }
    }
    // Once done the layer is dropped in composition, not in the draw block: a ComposeView in a list stops
    // watching draw-block reads while it is detached (as when the tabs are rebuilt after a service change),
    // so a layer could keep the faded, shifted values it last drew.
    if (done) return this
    return graphicsLayer {
        this.alpha = alpha.value
        if (fromSide) translationX = shift.value * size.width else translationY = shift.value * size.height
    }
}

fun setSlideIn() = AnimationSet(false).apply {
    if (PrefManager.getVal(PrefName.LayoutAnimations)) {
        var animation: Animation = AlphaAnimation(0.0f, 1.0f)
        val animationSpeed: Float = PrefManager.getVal(PrefName.AnimationSpeed)
        animation.duration = (500 * animationSpeed).toLong()
        animation.interpolator = AccelerateDecelerateInterpolator()
        addAnimation(animation)

        animation = TranslateAnimation(
            Animation.RELATIVE_TO_SELF, 1.0f,
            Animation.RELATIVE_TO_SELF, 0f,
            Animation.RELATIVE_TO_SELF, 0.0f,
            Animation.RELATIVE_TO_SELF, 0f
        )

        animation.duration = (750 * animationSpeed).toLong()
        animation.interpolator = OvershootInterpolator(1.1f)
        addAnimation(animation)
    }
}

fun setSlideUp() = AnimationSet(false).apply {
    if (PrefManager.getVal(PrefName.LayoutAnimations)) {
        var animation: Animation = AlphaAnimation(0.0f, 1.0f)
        val animationSpeed: Float = PrefManager.getVal(PrefName.AnimationSpeed)
        animation.duration = (500 * animationSpeed).toLong()
        animation.interpolator = AccelerateDecelerateInterpolator()
        addAnimation(animation)

        animation = TranslateAnimation(
            Animation.RELATIVE_TO_SELF, 0.0f,
            Animation.RELATIVE_TO_SELF, 0f,
            Animation.RELATIVE_TO_SELF, 1.0f,
            Animation.RELATIVE_TO_SELF, 0f
        )

        animation.duration = (750 * animationSpeed).toLong()
        animation.interpolator = OvershootInterpolator(1.1f)
        addAnimation(animation)
    }
}

suspend fun View.pop() {
    currActivity()?.runOnUiThread {
        ObjectAnimator.ofFloat(this@pop, "scaleX", 1f, 1.25f).setDuration(120).start()
        ObjectAnimator.ofFloat(this@pop, "scaleY", 1f, 1.25f).setDuration(120).start()
    }
    delay(120.milliseconds)
    currActivity()?.runOnUiThread {
        ObjectAnimator.ofFloat(this@pop, "scaleX", 1.25f, 1f).setDuration(100).start()
        ObjectAnimator.ofFloat(this@pop, "scaleY", 1.25f, 1f).setDuration(100).start()
    }
    delay(100.milliseconds)
}

/** The Compose form of [setAnimation]: a list row grows into place as it appears. */
@Composable
fun Modifier.zoomEntrance(): Modifier {
    if (!remember { PrefManager.getVal<Boolean>(PrefName.LayoutAnimations) }) return this
    val speed = remember { PrefManager.getVal<Float>(PrefName.AnimationSpeed) }
    val scale = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        val overshoot = OvershootInterpolator(1.4f)
        scale.animateTo(1f, tween((150 * speed).toInt(), easing = Easing { overshoot.getInterpolation(it) }))
    }
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

/** anim/bounce_zoom: replayed each time [trigger] changes. */
@Composable
fun Modifier.bounceZoom(trigger: Any?): Modifier {
    val scale = remember { Animatable(1f) }
    var previous by remember { mutableStateOf(trigger) }
    LaunchedEffect(trigger) {
        if (previous == trigger) return@LaunchedEffect
        previous = trigger
        val overshoot = OvershootInterpolator()
        scale.snapTo(0.3f)
        scale.animateTo(1f, tween(1000, easing = Easing { overshoot.getInterpolation(it) }))
    }
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}
