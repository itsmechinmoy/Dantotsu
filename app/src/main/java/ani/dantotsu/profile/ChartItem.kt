package ani.dantotsu.profile

import ani.dantotsu.ui.theme.PoppinsFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.CardDefaults
import ani.dantotsu.ui.theme.padding
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.ui.components.ComposeItemHolder
import com.github.aachartmodel.aainfographics.aachartcreator.AAChartView
import com.github.aachartmodel.aainfographics.aachartcreator.AAOptions
import com.github.aachartmodel.aainfographics.aachartcreator.AAMoveOverEventMessageModel

class ChartItem(
    val title: String,
    val aaOptions: AAOptions,
    val activity: ProfileActivity
) {
    /** True once the chart's page has loaded and been sized; survives the card leaving composition. */
    var loaded by mutableStateOf(false)

    /**
     * The chart's WebView, kept so scrolling a card away and back reuses the rendered chart instead of
     * building and reloading a new one (which flashed blank).
     */
    var chartView: AAChartView? = null
}

/** The statistics chart list: one titled chart card per [ChartItem]. */
class ChartListAdapter : RecyclerView.Adapter<ComposeItemHolder>() {
    private val items = mutableListOf<ChartItem>()

    fun add(item: ChartItem) {
        items.add(item)
        notifyItemInserted(items.size - 1)
    }

    @android.annotation.SuppressLint("NotifyDataSetChanged")
    fun clear() {
        items.clear()
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ComposeItemHolder =
        ComposeItemHolder.create(parent).also { it.setIsRecyclable(false) }

    override fun onBindViewHolder(holder: ComposeItemHolder, position: Int) {
        val item = items[position]
        holder.show { ChartCard(item) }
    }

    override fun getItemCount(): Int = items.size
}

@Composable
private fun ChartCard(item: ChartItem) {
    Column(Modifier.fillMaxWidth().alpha(if (item.loaded) 1f else 0f)) {
        Box(Modifier.fillMaxWidth()) {
            Text(
                item.title, color = MaterialTheme.colorScheme.primary,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
                modifier = Modifier.align(Alignment.Center),
            )
            Icon(
                painterResource(R.drawable.ic_open_24), null, tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.CenterEnd).size(32.dp).clickable {
                    SingleStatActivity.chartOptions = item.aaOptions
                    item.activity.startActivity(Intent(item.activity, SingleStatActivity::class.java))
                }.padding(MaterialTheme.padding.extraSmall),
            )
        }
        OutlinedCard(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp),
            shape = RoundedCornerShape(64.dp),
            colors = CardDefaults.outlinedCardColors(containerColor = Color.Transparent),
        ) {
            AndroidView(
                factory = { ctx ->
                    item.chartView?.also { (it.parent as? android.view.ViewGroup)?.removeView(it) }
                        ?: AAChartView(ctx).apply {
                            clipToPadding = true
                            setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                            callBack = object : AAChartView.AAChartViewCallBack {
                                override fun chartViewDidFinishLoad(aaChartView: AAChartView) {
                                    aaChartView.fillChartContainer()
                                    item.loaded = true
                                }

                                override fun chartViewMoveOverEventMessage(
                                    aaChartView: AAChartView,
                                    messageModel: AAMoveOverEventMessageModel
                                ) {
                                }
                            }
                            reload()
                            aa_drawChartWithChartOptions(item.aaOptions)
                            item.chartView = this
                        }
                },
                modifier = Modifier.fillMaxWidth().height(350.dp),
            )
        }
    }
}

/**
 * The library sizes `#container` with `height: 100%`, which collapses to 0 in the current WebView so the
 * chart is built but clipped away. Pin the container to the viewport size in pixels (vh/% also resolve to 0 here) and reflow the chart.
 */
fun AAChartView.fillChartContainer() {
    val js = """
        (function() {
            var c = document.getElementById('container');
            if (!c) return;
            c.style.width = window.innerWidth + 'px';
            c.style.height = window.innerHeight + 'px';
            if (typeof aaGlobalChart !== 'undefined' && aaGlobalChart) aaGlobalChart.reflow();
        })();
    """.trimIndent()
    evaluateJavascript(js, null)
    postDelayed({ evaluateJavascript(js, null) }, 400)
}
