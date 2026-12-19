package ani.dantotsu.media.novel.novelreader

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import ani.dantotsu.ui.theme.PoppinsFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The clock, battery and reading-progress lines over the novel reader, drawn in Compose. */
class NovelReaderOverlayManager(private val root: FrameLayout) {

    private var statusVisible by mutableStateOf(false)
    private var progressVisible by mutableStateOf(false)
    private var time by mutableStateOf("")
    private var battery by mutableStateOf("")
    private var progressText by mutableStateOf("")

    private val view = ComposeView(root.context).apply {
        elevation = 800f
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent { Overlay() }
    }

    var showStatusBar: Boolean = false
        set(value) {
            field = value
            statusVisible = value
            if (value) startClock() else stopClock()
        }

    var showReadingProgress: Boolean = false
        set(value) {
            field = value
            progressVisible = value
        }

    var progressFraction: Float = 0f
        set(value) {
            field = value
            progressText = "${(value * 100).toInt()}%"
        }

    private val clockHandler = Handler(Looper.getMainLooper())
    private var clockRunnable: Runnable? = null
    private val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())

    private fun startClock() {
        stopClock()
        val runnable = object : Runnable {
            override fun run() {
                time = timeFmt.format(Date())
                clockHandler.postDelayed(this, 30_000L)
            }
        }
        clockRunnable = runnable
        clockHandler.post(runnable)
    }

    private fun stopClock() {
        clockRunnable?.let { clockHandler.removeCallbacks(it) }
        clockRunnable = null
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (level >= 0 && scale > 0) {
                battery = "${level * 100 / scale}%"
            }
        }
    }

    fun attach() {
        root.addView(view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        root.context.registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        time = timeFmt.format(Date())
    }

    fun destroy() {
        stopClock()
        try { root.context.unregisterReceiver(batteryReceiver) } catch (_: Exception) {}
        root.removeView(view)
    }

    @Composable
    private fun Overlay() {
        // the old views used raw pixel paddings and margins; keep those pixel values
        val px = LocalDensity.current
        fun p(value: Int) = with(px) { value.toDp() }
        // the theme font of the old TextViews: Poppins, or the system font when the user picked that
        val style = TextStyle(
            fontFamily = PoppinsFamily, fontSize = 11.sp, color = Color.White,
            shadow = Shadow(Color.Black, Offset(0f, 1f), 3f),
        )
        Box(Modifier.fillMaxSize()) {
            if (statusVisible) {
                Row(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = p(160))
                        .fillMaxWidth()
                        .padding(horizontal = p(24), vertical = p(8)),
                ) {
                    Text(time, style = style, modifier = Modifier.weight(1f))
                    Text(battery, style = style)
                }
            }
            if (progressVisible) {
                Text(
                    progressText,
                    style = style,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(bottom = p(160), end = p(16))
                        .padding(horizontal = p(16), vertical = p(6)),
                )
            }
        }
    }
}
