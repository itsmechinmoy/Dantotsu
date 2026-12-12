package ani.dantotsu.profile

import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.getThemeColor
import ani.dantotsu.initActivity
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.toast
import ani.dantotsu.ui.theme.DantotsuTheme
import com.github.aachartmodel.aainfographics.aachartcreator.AAChartView
import com.github.aachartmodel.aainfographics.aachartcreator.AAOptions

class SingleStatActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        val chartOptions = chartOptions
        if (chartOptions == null) {
            toast("No chart data")
            finish()
            return
        }
        chartOptions.chart?.backgroundColor = getThemeColor(android.R.attr.windowBackground)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        setContent {
            DantotsuTheme {
                AndroidView(
                    factory = { ctx ->
                        AAChartView(ctx).apply {
                            setBackgroundColor(ctx.getThemeColor(android.R.attr.windowBackground))
                            callBack = object : AAChartView.AAChartViewCallBack {
                                override fun chartViewDidFinishLoad(aaChartView: AAChartView) {
                                    aaChartView.fillChartContainer()
                                }

                                override fun chartViewMoveOverEventMessage(
                                    aaChartView: AAChartView,
                                    messageModel: com.github.aachartmodel.aainfographics.aachartcreator.AAMoveOverEventMessageModel
                                ) {
                                }
                            }
                            aa_drawChartWithChartOptions(chartOptions)
                        }
                    },
                    modifier = Modifier.fillMaxSize().padding(5.dp),
                )
            }
        }
    }

    companion object {
        var chartOptions: AAOptions? = null  // I cba to pass this through an intent
    }
}
