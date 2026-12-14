package ani.dantotsu.media.comments

import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.saveable.rememberSaveable
import ani.dantotsu.ui.theme.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.client
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.theme.PoppinsFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** KLIPY GIF search; trending GIFs show until a query is typed (searches are debounced). */
class GifPickerBottomDialog : ComposeBottomSheetFragment() {

    private var onGifSelected: ((String) -> Unit)? = null

    private val apiKey = "29Hflu9yLfJoQy9uVbrSg5pPkaGgIr7CDDpx0bCtVxQFBTnNWXb4moqYsR70Yzzv"
    private val baseUrl = "https://api.klipy.com"

    fun setOnGifSelectedListener(listener: (String) -> Unit) {
        onGifSelected = listener
    }

    @Composable
    override fun Content() {
        var query by rememberSaveable { mutableStateOf("") }
        var loading by rememberSaveable { mutableStateOf(true) }
        var gifs by remember { mutableStateOf(emptyList<String>()) }

        LaunchedEffect(query) {
            val q = query.trim()
            if (q.isNotEmpty()) delay(800)
            loading = true
            gifs = withContext(Dispatchers.IO) { if (q.isEmpty()) loadTrending() else searchGifs(q) }
            loading = false
        }

        Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
            Box(
                Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .align(Alignment.CenterHorizontally)
                    .size(width = 36.dp, height = 4.dp)
                    .alpha(0.4f)
                    // the colour of the rounded_top_nav drawable
                    .background(Color(0xA8000000), RoundedCornerShape(2.dp)),
            )
            Text(
                "GIFs",
                color = MaterialTheme.colorScheme.onSurface,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 10.dp),
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                label = { Text("Search GIFs") },
                shape = RoundedCornerShape(12.dp),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
            )
            if (loading) {
                CircularProgressIndicator(
                    Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp).size(24.dp),
                    strokeWidth = 2.dp,
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 8.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                ) {
                    items(gifs) { url ->
                        NetworkImage(
                            url,
                            Modifier
                                .padding(MaterialTheme.padding.extraSmall)
                                .fillMaxWidth()
                                .height(120.dp)
                                .background(colorResource(R.color.bg_black_50))
                                .clickable {
                                    onGifSelected?.invoke(url)
                                    dismiss()
                                },
                        )
                    }
                }
            }
            Text(
                "Powered by KLIPY",
                color = MaterialTheme.colorScheme.onSurface,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 10.sp),
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp).alpha(0.5f),
            )
        }
    }

    private suspend fun loadTrending(): List<String> = try {
        val response = client.get(
            "$baseUrl/v2/featured?key=$apiKey&media_filter=tinygif&limit=20&contentfilter=high",
            headers = mapOf("Content-Type" to "application/json")
        )
        parseGifs(response.text)
    } catch (_: Exception) {
        emptyList()
    }

    private suspend fun searchGifs(query: String): List<String> = try {
        val encodedQuery = java.net.URLEncoder.encode(query, "UTF-8")
        val response = client.get(
            "$baseUrl/v2/search?key=$apiKey&q=$encodedQuery&media_filter=tinygif&limit=20&contentfilter=high",
            headers = mapOf("Content-Type" to "application/json")
        )
        parseGifs(response.text)
    } catch (_: Exception) {
        emptyList()
    }

    private fun parseGifs(json: String): List<String> {
        return try {
            val root = Json.parseToJsonElement(json) as? JsonObject ?: return emptyList()
            val results = root["results"] as? JsonArray ?: return emptyList()
            val urls = mutableListOf<String>()

            for (element in results) {
                val item = element as? JsonObject ?: continue
                val formats = item["media_formats"] as? JsonObject
                val tinygif = formats?.get("tinygif") as? JsonObject
                val url = (tinygif?.get("url") as? JsonPrimitive)?.contentOrNull
                    ?: (item["url"] as? JsonPrimitive)?.contentOrNull

                if (!url.isNullOrEmpty()) urls.add(url)
            }

            urls
        } catch (_: Throwable) {
            emptyList()
        }
    }

    companion object {
        fun newInstance(): GifPickerBottomDialog = GifPickerBottomDialog()
    }
}
