package ani.dantotsu.parsers

import ani.dantotsu.ui.theme.PoppinsFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import ani.dantotsu.ui.theme.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import android.widget.ImageView
import ani.dantotsu.ui.components.ComposeGroupieItem
import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import androidx.core.view.isVisible
import ani.dantotsu.R
import ani.dantotsu.getThemeColor
import com.bumptech.glide.Glide
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ExtensionTestItem(
    private var extensionType: String,
    private var testType: String,
    private var extension: BaseParser,
    private var searchString: String
) : ComposeGroupieItem() {
    private var job: Job? = null
    private var pingResult: Triple<Int, Int?, String>? = null
    private var searchResultData: TestResult = TestResult()
    private var episodeResultData: TestResult = TestResult()
    private var serverResultData: TestResult = TestResult()

    class Line(val text: String, val ok: Boolean)

    private var running by mutableStateOf(false)
    private var pingLine by mutableStateOf<Line?>(null)
    private var searchLine by mutableStateOf<Line?>(null)
    private var episodeLine by mutableStateOf<Line?>(null)
    private var serverLine by mutableStateOf<Line?>(null)

    @Composable
    override fun Content() {
        val context = LocalContext.current
        // item_extension_test: a flat surface row, the results underneath and the spinner last
        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AndroidView(
                    factory = { ctx -> ImageView(ctx) },
                    update = { img ->
                        Glide.with(img).clear(img)
                        img.setImageDrawable(null)
                        if (extension.icon != null) img.setImageDrawable(extension.icon)
                        else if (extension.iconUrl != null) Glide.with(img).load(extension.iconUrl).into(img)
                    },
                    modifier = Modifier.padding(start = 10.dp, end = 3.dp).size(40.dp),
                )
                Text(
                    extension.name, color = MaterialTheme.colorScheme.onSurface,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
                    modifier = Modifier.weight(1f).padding(start = 10.dp),
                )
            }
            Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                listOf(pingLine, searchLine, episodeLine, serverLine).forEach { line ->
                    if (line != null) {
                        val color = if (line.ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                        Row(Modifier.padding(start = 10.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                painterResource(if (line.ok) R.drawable.ic_circle_check else R.drawable.ic_circle_cancel), null,
                                tint = androidx.compose.ui.graphics.Color.Unspecified,
                            )
                            Text(
                                line.text, color = color, modifier = Modifier.padding(start = 10.dp),
                                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
                            )
                        }
                    }
                }
            }
            if (running) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(vertical = 10.dp))
        }
    }

    fun cancelJob() {
        job?.cancel()
        job = null
        running = false
    }

    fun startTest() {
        pingResult = null
        searchResultData = TestResult()
        episodeResultData = TestResult()
        serverResultData = TestResult()
        running = true
        pingLine = null
        searchLine = null
        episodeLine = null
        serverLine = null
        job?.cancel()
        job = Job()
        CoroutineScope(Dispatchers.IO + job!!).launch {
            when (extensionType) {
                "anime" -> {
                    val extension = extension as AnimeParser
                    runAnimeTest(extension)
                }

                "manga" -> {
                    val extension = extension as MangaParser
                    runMangaTest(extension)
                }

                "novel" -> {
                    val extension = extension as NovelParser
                    runNovelTest(extension)
                }
            }
        }
    }

    private suspend fun runAnimeTest(extension: AnimeParser) {
        if (testType == "ping") {
            pingResult = extension.ping()
            withContext(Dispatchers.Main) {
                pingResult()
            }
            done()
            return
        }
        val searchStart = System.currentTimeMillis()
        val searchResult = extension.search(searchString)
        searchResultData.time = (System.currentTimeMillis() - searchStart).toInt()
        searchResultData.size = searchResult.size
        withContext(Dispatchers.Main) {
            searchResult()
        }
        if (searchResultData.size == 0 || testType == "basic") {
            done()
            return
        }
        val episodeResultTime = System.currentTimeMillis()
        val episodeResult = extension.loadEpisodes("", null, searchResult.first().sAnime!!)
        episodeResultData.time = (System.currentTimeMillis() - episodeResultTime).toInt()
        episodeResultData.size = episodeResult.size
        withContext(Dispatchers.Main) {
            episodeResult()
        }
        if (episodeResultData.size == 0) {
            done()
            return
        }
        val serverResultTime = System.currentTimeMillis()
        val serverResult = extension.loadVideoServers("", null, episodeResult.first().sEpisode!!)
        serverResultData.time = (System.currentTimeMillis() - serverResultTime).toInt()
        serverResultData.size = serverResult.size
        withContext(Dispatchers.Main) {
            serverResult()
        }

        done()
    }

    private suspend fun runMangaTest(extension: MangaParser) {
        if (testType == "ping") {
            pingResult = extension.ping()
            withContext(Dispatchers.Main) {
                pingResult()
            }
            done()
            return
        }
        val searchStart = System.currentTimeMillis()
        val searchResult = extension.search(searchString)
        searchResultData.time = (System.currentTimeMillis() - searchStart).toInt()
        searchResultData.size = searchResult.size
        withContext(Dispatchers.Main) {
            searchResult()
        }
        if (searchResultData.size == 0 || testType == "basic") {
            done()
            return
        }
        val episodeResultStart = System.currentTimeMillis()
        val chapterResult = extension.loadChapters("", null, searchResult.first().sManga!!)
        episodeResultData.time = (System.currentTimeMillis() - episodeResultStart).toInt()
        episodeResultData.size = chapterResult.size
        withContext(Dispatchers.Main) {
            episodeResult()
        }
        if (episodeResultData.size == 0) {
            done()
            return
        }
        val serverResultStart = System.currentTimeMillis()
        val serverResult = extension.loadImages("", chapterResult.first().sChapter)
        serverResultData.time = (System.currentTimeMillis() - serverResultStart).toInt()
        serverResultData.size = serverResult.size
        withContext(Dispatchers.Main) {
            serverResult()
        }

        done()
    }

    private suspend fun runNovelTest(extension: NovelParser) {
        if (testType == "ping") {
            pingResult = extension.ping()
            withContext(Dispatchers.Main) {
                pingResult()
            }
            done()
            return
        }
        val searchStart = System.currentTimeMillis()
        val searchResult = extension.search(searchString)
        searchResultData.time = (System.currentTimeMillis() - searchStart).toInt()
        searchResultData.size = searchResult.size
        withContext(Dispatchers.Main) {
            searchResult()
        }
        if (searchResultData.size == 0 || testType == "basic") {
            done()
            return
        }
        val chapterResultTime = System.currentTimeMillis()
        val chapterResult = extension.loadBook(searchResult.first().link, null)
        episodeResultData.time = (System.currentTimeMillis() - chapterResultTime).toInt()
        episodeResultData.size = chapterResult.links.size
        withContext(Dispatchers.Main) {
            episodeResult()
            serverResult()
        }

        done()
    }

    private suspend fun done() {
        withContext(Dispatchers.Main) { running = false }
    }

    private fun pingResult() {
        val (code, time, message) = pingResult ?: run { pingLine = null; return }
        pingLine = if (code == 200) Line(app.getString(R.string.ping_success, time.toString()), true)
        else Line(app.getString(R.string.ping_error, code.toString(), message), false)
    }

    private val app get() = ani.dantotsu.currContext()!!

    private fun searchResult() {
        if (searchResultData.time == 0) { searchLine = null; return }
        searchLine = if (searchResultData.size == 0) {
            Line(app.getString(R.string.title_search_test, app.getString(R.string.no_results_found)), false)
        } else {
            Line(app.getString(R.string.title_search_test, app.getString(R.string.results_found, searchResultData.size.toString())) + "\n${searchResultData.time}ms", true)
        }
    }

    private fun resultText(res: Int, count: Int) =
        app.getString(res, if (count == 0) app.getString(R.string.no_results_found) else app.getString(R.string.results_found, count.toString()))

    private fun episodeResult() {
        if (episodeResultData.time == 0) { episodeLine = null; return }
        val res = when (extensionType) {
            "anime" -> R.string.episode_search_test
            "manga" -> R.string.chapter_search_test
            else -> R.string.book_search_test
        }
        val ok = episodeResultData.size != 0
        episodeLine = Line(resultText(res, episodeResultData.size) + if (ok) "\n${episodeResultData.time}ms" else "", ok)
    }

    private fun serverResult() {
        if (extensionType == "novel" || serverResultData.time == 0) { serverLine = null; return }
        val res = when (extensionType) {
            "anime" -> R.string.video_search_test
            "manga" -> R.string.image_search_test
            else -> R.string.book_search_test
        }
        val ok = serverResultData.size != 0
        serverLine = Line(resultText(res, serverResultData.size) + "\n${serverResultData.time}ms", ok)
    }

    data class TestResult(
        var size: Int = 0,
        var time: Int = 0,
    )
}
