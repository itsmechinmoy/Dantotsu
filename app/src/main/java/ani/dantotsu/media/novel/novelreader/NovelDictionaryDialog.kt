package ani.dantotsu.media.novel.novelreader

import androidx.compose.ui.platform.LocalDensity
import android.os.Bundle
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.ui.components.SheetSurface
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.theme.PoppinsFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.URL
import java.net.URLEncoder

/** Looks a word up on dictionaryapi.dev and lists up to three definitions per part of speech. */
class NovelDictionaryDialog : ComposeBottomSheetFragment() {

    override val opensOverImmersiveScreen = true

    private sealed interface Lookup {
        data object Loading : Lookup
        data class Error(val message: String) : Lookup
        data class Found(val phonetic: String, val meanings: List<ParsedMeaning>) : Lookup
    }

    @Composable
    override fun Content() {
        val rawWord = arguments?.getString(ARG_WORD).orEmpty().trim()
        val word = rawWord.filter { it.isLetterOrDigit() || it == '-' || it == '\'' }
        val errorText = stringResource(R.string.error)
        var state by remember { mutableStateOf<Lookup>(if (word.isBlank()) Lookup.Error(errorText) else Lookup.Loading) }

        LaunchedEffect(word) {
            if (word.isBlank()) return@LaunchedEffect
            state = withContext(Dispatchers.IO) {
                try {
                    val encoded = URLEncoder.encode(word.lowercase(), "UTF-8")
                    val response = URL("https://api.dictionaryapi.dev/api/v2/entries/en/$encoded").readText()
                    val json = JSONArray(response)
                    if (json.length() == 0) throw Exception("Empty result")
                    val firstEntry = json.getJSONObject(0)
                    val phonetic = firstEntry.optString("phonetic", "")
                    val meanings = parseMeanings(firstEntry.optJSONArray("meanings") ?: JSONArray())
                    if (meanings.isEmpty()) Lookup.Error("No definitions available")
                    else Lookup.Found(phonetic, meanings)
                } catch (e: Exception) {
                    Lookup.Error("No definition found for \"$word\"")
                }
            }
        }

        val grey = colorResource(R.color.grey_60)
        // The old meaning rows were TextViews built in code, so their paddings were raw pixels.
        val density = LocalDensity.current
        fun px(value: Int) = with(density) { value.toDp() }
        // the theme's surface, like the other reader sheets
        SheetSurface(handle = false) {
        Column(Modifier.fillMaxWidth().padding(start = 24.dp, top = 16.dp, end = 24.dp, bottom = 24.dp)) {
            Box(
                Modifier
                    .padding(bottom = 16.dp)
                    .align(Alignment.CenterHorizontally)
                    .size(width = 40.dp, height = 4.dp)
                    .background(Color(0x40FFFFFF), RoundedCornerShape(2.dp)),
            )
            Text(
                word,
                color = MaterialTheme.colorScheme.primary,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 22.sp),
            )
            when (val st = state) {
                Lookup.Loading -> CircularProgressIndicator(
                    Modifier.align(Alignment.CenterHorizontally).padding(vertical = 24.dp).size(48.dp)
                )
                is Lookup.Error -> Text(
                    st.message,
                    color = grey,
                    textAlign = TextAlign.Center,
                    style = TextStyle(fontFamily = PoppinsFamily, fontSize = 15.sp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                )
                is Lookup.Found -> {
                    if (st.phonetic.isNotBlank()) {
                        Text(
                            st.phonetic,
                            color = grey,
                            style = TextStyle(fontFamily = PoppinsFamily, fontSize = 14.sp),
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    Column(Modifier.padding(top = 12.dp).verticalScroll(rememberScrollState())) {
                        st.meanings.forEach { meaning ->
                            Text(
                                meaning.partOfSpeech.replaceFirstChar { it.uppercase() },
                                color = Color(0x80FFFFFF),
                                style = TextStyle(
                                    fontFamily = ani.dantotsu.ui.theme.PoppinsFamily,fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic, fontSize = 13.sp
                                ),
                                modifier = Modifier.padding(top = px(16), bottom = px(4)),
                            )
                            meaning.definitions.forEachIndexed { idx, (def, ex) ->
                                Text(
                                    "${idx + 1}. $def",
                                    color = Color.White,
                                    style = TextStyle(fontFamily = ani.dantotsu.ui.theme.PoppinsFamily, fontSize = 14.sp),
                                    modifier = Modifier.padding(top = px(4), bottom = px(2)),
                                )
                                if (ex != null) {
                                    Text(
                                        "   \"$ex\"",
                                        color = Color(0xA0FFFFFF),
                                        style = TextStyle(fontFamily = ani.dantotsu.ui.theme.PoppinsFamily, fontStyle = FontStyle.Italic, fontSize = 12.sp),
                                        modifier = Modifier.padding(bottom = px(6)),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }

    private data class ParsedMeaning(
        val partOfSpeech: String,
        val definitions: List<Pair<String, String?>>
    )

    companion object {
        const val TAG = "NovelDictionaryDialog"
        private const val ARG_WORD = "arg_word"

        fun newInstance(word: String) = NovelDictionaryDialog().apply {
            arguments = Bundle().apply {
                putString(ARG_WORD, word)
            }
        }
    }

    private fun parseMeanings(meanings: JSONArray): List<ParsedMeaning> {
        val parsedMeanings = mutableListOf<ParsedMeaning>()
        for (i in 0 until meanings.length()) {
            val m = meanings.getJSONObject(i)
            val pos = m.optString("partOfSpeech", "")
            val defs = m.optJSONArray("definitions") ?: JSONArray()
            val defPairs = mutableListOf<Pair<String, String?>>()
            for (j in 0 until defs.length().coerceAtMost(3)) {
                val d = defs.getJSONObject(j)
                val defText = d.optString("definition", "")
                val example = d.optString("example", "").takeIf { it.isNotBlank() }
                if (defText.isNotBlank()) {
                    defPairs.add(defText to example)
                }
            }
            if (defPairs.isNotEmpty()) {
                parsedMeanings.add(ParsedMeaning(pos, defPairs))
            }
        }
        return parsedMeanings
    }
}
