package ani.dantotsu.settings

import ani.dantotsu.zoomEntrance
import androidx.compose.foundation.lazy.rememberLazyListState
import ani.dantotsu.ui.components.fadingEdges
import android.os.Bundle
import android.widget.TextView
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.others.CustomBottomDialog
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import io.noties.markwon.Markwon
import io.noties.markwon.SoftBreakAddsNewLinePlugin
import ani.dantotsu.navBarHeight
import ani.dantotsu.statusBarHeight
import androidx.appcompat.app.AppCompatActivity
import ani.dantotsu.R
import ani.dantotsu.currContext
import ani.dantotsu.initActivity
import ani.dantotsu.themes.ThemeManager

class FAQActivity : AppCompatActivity() {
    private val faqs by lazy {
        listOf(

            Triple(
                R.drawable.ic_round_help_24,
                currContext()?.getString(R.string.question_1) ?: "",
                currContext()?.getString(R.string.answer_1) ?: ""
            ),
            Triple(
                R.drawable.ic_round_auto_awesome_24,
                currContext()?.getString(R.string.question_2) ?: "",
                currContext()?.getString(R.string.answer_2) ?: ""
            ),
            Triple(
                R.drawable.ic_round_auto_awesome_24,
                currContext()?.getString(R.string.question_17) ?: "",
                currContext()?.getString(R.string.answer_17) ?: ""
            ),
            Triple(
                R.drawable.ic_download_24,
                currContext()?.getString(R.string.question_3) ?: "",
                currContext()?.getString(R.string.answer_3) ?: ""
            ),
            Triple(
                R.drawable.ic_round_help_24,
                currContext()?.getString(R.string.question_16) ?: "",
                currContext()?.getString(R.string.answer_16) ?: ""
            ),
            Triple(
                R.drawable.ic_round_dns_24,
                currContext()?.getString(R.string.question_4) ?: "",
                currContext()?.getString(R.string.answer_4) ?: ""
            ),
            Triple(
                R.drawable.ic_baseline_screen_lock_portrait_24,
                currContext()?.getString(R.string.question_5) ?: "",
                currContext()?.getString(R.string.answer_5) ?: ""
            ),
            Triple(
                R.drawable.ic_anilist,
                currContext()?.getString(R.string.question_18) ?: "",
                currContext()?.getString(R.string.answer_18) ?: ""
            ),
            Triple(
                R.drawable.ic_anilist,
                currContext()?.getString(R.string.question_6) ?: "",
                currContext()?.getString(R.string.answer_6) ?: ""
            ),
            Triple(
                R.drawable.ic_round_movie_filter_24,
                currContext()?.getString(R.string.question_7) ?: "",
                currContext()?.getString(R.string.answer_7) ?: ""
            ),
            Triple(
                R.drawable.ic_round_magnet_24,
                currContext()?.getString(R.string.question_19) ?: "",
                currContext()?.getString(R.string.answer_19) ?: ""
            ),
            Triple(
                R.drawable.ic_round_lock_open_24,
                currContext()?.getString(R.string.question_9) ?: "",
                currContext()?.getString(R.string.answer_9) ?: ""
            ),
            Triple(
                R.drawable.ic_round_smart_button_24,
                currContext()?.getString(R.string.question_10) ?: "",
                currContext()?.getString(R.string.answer_10) ?: ""
            ),
            Triple(
                R.drawable.ic_round_smart_button_24,
                currContext()?.getString(R.string.question_11) ?: "",
                currContext()?.getString(R.string.answer_11) ?: ""
            ),
            Triple(
                R.drawable.ic_round_info_24,
                currContext()?.getString(R.string.question_12) ?: "",
                currContext()?.getString(R.string.answer_12) ?: ""
            ),
            Triple(
                R.drawable.ic_round_help_24,
                currContext()?.getString(R.string.question_13) ?: "",
                currContext()?.getString(R.string.answer_13) ?: ""
            ),
            Triple(
                R.drawable.ic_round_art_track_24,
                currContext()?.getString(R.string.question_14) ?: "",
                currContext()?.getString(R.string.answer_14) ?: ""
            ),
            Triple(
                R.drawable.ic_round_video_settings_24,
                currContext()?.getString(R.string.question_15) ?: "",
                currContext()?.getString(R.string.answer_15) ?: ""
            )
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        ThemeManager(this).applyTheme()
        initActivity(this)

        val density = resources.displayMetrics.density
        setContent {
            DantotsuTheme {
                Column(Modifier.fillMaxSize().padding(top = (statusBarHeight / density).dp)) {
                    FaqTitle { onBackPressedDispatcher.onBackPressed() }
                    val state = rememberLazyListState()
                    LazyColumn(
                        modifier = Modifier.fadingEdges(state),
                        state = state,
                        contentPadding = PaddingValues(
                            start = 8.dp, top = 8.dp, end = 8.dp,
                            bottom = 64.dp + (navBarHeight / density).dp,
                        ),
                    ) {
                        itemsIndexed(faqs) { _, faq -> FaqRow(faq.first, faq.second) { showAnswer(faq.second, faq.third) } }
                    }
                }
            }
        }
    }

    private fun showAnswer(question: String, answer: String) {
        CustomBottomDialog.newInstance().apply {
            setTitleText(question)
            addView(
                TextView(this@FAQActivity).apply {
                    Markwon.builder(this@FAQActivity)
                        .usePlugin(SoftBreakAddsNewLinePlugin.create()).build()
                        .setMarkdown(this, answer)
                }
            )
        }.show(supportFragmentManager, "dialog")
    }

    @Composable
    private fun FaqTitle(onBack: () -> Unit) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 16.dp)
                .height(64.dp)
                .clickable(onClick = onBack)
                .padding(start = 32.dp, end = 64.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painterResource(R.drawable.ic_round_arrow_back_ios_new_24),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(24.dp),
            )
            Text(
                stringResource(R.string.faq),
                color = MaterialTheme.colorScheme.onBackground,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
        }
    }

    @Composable
    private fun FaqRow(icon: Int, question: String, onClick: () -> Unit) {
        Row(
            Modifier
                .zoomEntrance()
                .fillMaxWidth()
                .height(64.dp)
                .clickable(onClick = onClick)
                .padding(start = 32.dp, end = 32.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painterResource(icon),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
            Text(
                question,
                color = MaterialTheme.colorScheme.onBackground,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                maxLines = 2,
                modifier = Modifier.weight(1f).padding(start = 16.dp, end = 16.dp),
            )
            Icon(
                painterResource(R.drawable.ic_round_arrow_back_ios_new_24),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(24.dp).rotate(180f),
            )
        }
    }
}
