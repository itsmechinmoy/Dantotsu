package ani.dantotsu.media.manga.mangareader.ocr

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.res.colorResource
import androidx.compose.foundation.border
import androidx.compose.material3.TextButton
import ani.dantotsu.ui.theme.padding
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.components.SheetSurface
import ani.dantotsu.ui.theme.PoppinsFamily

class OcrTranslationBottomSheet : ComposeBottomSheetFragment() {

    override val opensOverImmersiveScreen = true

    private var statusText by mutableStateOf("Processing...")
    private var loading by mutableStateOf(true)
    private var detected by mutableStateOf("")
    private var translated by mutableStateOf("")
    private var copyText by mutableStateOf("")
    private var copyLabel = "Manga Translation"

    @Composable
    override fun Content() {
        SheetSurface(handle = false) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Box(
                    Modifier.padding(bottom = 16.dp).align(Alignment.CenterHorizontally)
                        .size(width = 32.dp, height = 4.dp).background(colorResource(R.color.grey_60)),
                )
                Text(
                    "Manga Translator (OCR)",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp),
                    modifier = Modifier.padding(bottom = 16.dp),
                )
                if (loading) {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(Modifier.padding(top = 24.dp, bottom = 8.dp).size(48.dp))
                        Text(
                            statusText, color = MaterialTheme.colorScheme.secondary,
                            style = TextStyle(fontFamily = PoppinsFamily, fontSize = 13.sp),
                            modifier = Modifier.padding(bottom = 24.dp),
                        )
                    }
                } else {
                    Column(Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                        ResultBlock("Detected Text:", detected)
                        ResultBlock("Translated Text:", translated)
                    }
                    val buttonStyle = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(
                            onClick = {
                                val ctx = context ?: return@TextButton
                                if (copyText.isBlank()) return@TextButton
                                val clipboard = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                clipboard?.setPrimaryClip(ClipData.newPlainText(copyLabel, copyText))
                                if (isAdded) Toast.makeText(ctx, getString(R.string.copied_to_clipboard), Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.padding(end = 8.dp),
                        ) { Text("Copy Translation", style = buttonStyle) }
                        Button(onClick = { dismiss() }) { Text("Close", style = buttonStyle) }
                    }
                }
            }
        }
    }

    @Composable
    private fun ResultBlock(label: String, text: String) {
        Text(
            label, color = MaterialTheme.colorScheme.secondary,
            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
            modifier = Modifier.padding(bottom = 4.dp),
        )
        SelectionContainer {
            val shape = RoundedCornerShape(8.dp)
            Text(
                text, color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = TextStyle(fontFamily = PoppinsFamily, fontSize = 14.sp),
                modifier = Modifier.padding(bottom = 16.dp).fillMaxWidth().clip(shape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.dp, MaterialTheme.colorScheme.outline, shape).padding(12.dp),
            )
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val bitmap = validateBitmap() ?: return

        lifecycleScope.launch {
            var detectedText = ""
            try {
                detectedText = recognizeText(bitmap)
                if (!isAdded) return@launch
                if (detectedText.isBlank()) {
                    showEmptyOcrResult()
                    return@launch
                }
                val translatedText = resolveTranslation(detectedText)
                if (!isAdded) return@launch
                showOcrSuccess(detectedText, translatedText)
            } catch (e: Exception) {
                e.printStackTrace()
                if (isAdded) {
                    showOcrError(detectedText, e)
                }
            }
        }
    }

    private fun validateBitmap(): Bitmap? {
        val bitmap = currentBitmap
        if (bitmap == null || bitmap.isRecycled) {
            if (isAdded) Toast.makeText(context, "No page image available for translation", Toast.LENGTH_SHORT).show()
            dismiss()
            return null
        }
        return bitmap
    }

    private fun showEmptyOcrResult() {
        loading = false
        detected = getString(R.string.no_text_detected)
        translated = getString(R.string.no_text_detected)
    }

    private fun showOcrSuccess(detectedText: String, translatedText: String) {
        loading = false
        detected = detectedText
        translated = translatedText
        copyText = translatedText
        copyLabel = "Manga Translation"
    }

    private fun showOcrError(detectedText: String, error: Throwable) {
        loading = false
        detected = detectedText.ifBlank { getString(R.string.no_text_detected) }
        translated = "Translation failed: ${error.localizedMessage ?: "Network error"}"
        copyText = detectedText
        copyLabel = "Manga OCR"
    }

    private suspend fun resolveTranslation(detectedText: String): String {
        val isLikelyLatin = detectedText.all { it.code <= 127 }
        return if (isLikelyLatin) {
            detectedText
        } else {
            statusText = "Translating text..."
            translateText(detectedText)
        }
    }

    private suspend fun processWithRecognizer(
        recognizer: TextRecognizer,
        image: InputImage
    ): String = suspendCancellableCoroutine { continuation ->
        recognizer.process(image)
            .addOnSuccessListener { visionText ->
                continuation.resume(visionText.text)
            }
            .addOnFailureListener { e ->
                continuation.resumeWithException(e)
            }
    }

    private suspend fun recognizeText(bitmap: Bitmap): String = withContext(Dispatchers.Default) {
        val safeBitmap = if (bitmap.config == Bitmap.Config.HARDWARE) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            bitmap
        }
        val isCopy = safeBitmap !== bitmap
        try {
            val image = InputImage.fromBitmap(safeBitmap, 0)
            val ctx = context?.applicationContext

            var text = attemptJapaneseRecognition(ctx, image)
            if (text.isBlank()) {
                withContext(Dispatchers.Main) {
                    if (isAdded) statusText = "Recognizing text (Latin fallback)..."
                }
                text = attemptLatinRecognition(image)
            }
            text
        } finally {
            if (isCopy) {
                safeBitmap.recycle()
            }
        }
    }

    private suspend fun attemptJapaneseRecognition(ctx: Context?, image: InputImage): String {
        return try {
            val jpRecognizer = TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build())
            if (ctx != null) {
                ensureJpModelInstalled(ctx, jpRecognizer)
            }
            withContext(Dispatchers.Main) {
                if (isAdded) statusText = "Recognizing text..."
            }
            processWithRecognizer(jpRecognizer, image)
        } catch (e: Exception) {
            e.printStackTrace()
            ""
        }
    }

    private suspend fun ensureJpModelInstalled(ctx: Context, jpRecognizer: com.google.mlkit.vision.text.TextRecognizer) {
        try {
            val moduleInstallClient = ModuleInstall.getClient(ctx)
            val isAvailable = suspendCancellableCoroutine<Boolean> { cont ->
                moduleInstallClient.areModulesAvailable(jpRecognizer)
                    .addOnSuccessListener { response -> cont.resume(response.areModulesAvailable()) }
                    .addOnFailureListener { cont.resume(false) }
            }

            if (!isAvailable) {
                withContext(Dispatchers.Main) {
                    if (isAdded) statusText = "Downloading Japanese OCR model..."
                }
                suspendCancellableCoroutine<Boolean> { cont ->
                    val listener = InstallStatusListener { statusUpdate ->
                        when (statusUpdate.installState) {
                            ModuleInstallStatusUpdate.InstallState.STATE_DOWNLOADING -> {
                                val info = statusUpdate.progressInfo
                                if (info != null && info.totalBytesToDownload > 0) {
                                    val percent = (info.bytesDownloaded * 100 / info.totalBytesToDownload).toInt()
                                    lifecycleScope.launch(Dispatchers.Main) {
                                        if (isAdded) statusText = "Downloading Japanese OCR model ($percent%)..."
                                    }
                                }
                            }
                            ModuleInstallStatusUpdate.InstallState.STATE_COMPLETED -> {
                                lifecycleScope.launch(Dispatchers.Main) {
                                    if (isAdded) statusText = "Initializing recognizer..."
                                }
                            }
                        }
                    }
                    val request = ModuleInstallRequest.newBuilder()
                        .addApi(jpRecognizer)
                        .setListener(listener)
                        .build()

                    moduleInstallClient.installModules(request)
                        .addOnSuccessListener { cont.resume(true) }
                        .addOnFailureListener { cont.resume(false) }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private suspend fun attemptLatinRecognition(image: InputImage): String {
        return try {
            val latinRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            processWithRecognizer(latinRecognizer, image)
        } catch (e: Exception) {
            e.printStackTrace()
            ""
        }
    }

    private suspend fun translateText(text: String): String = withContext(Dispatchers.IO) {
        translateWithGoogle(text)
            ?: translateWithMyMemory(text)
            ?: "Translation unavailable — all engines failed or are rate-limited. Please try again later."
    }

    private fun detectLanguage(text: String): String {
        return when {
            text.any { it in '\uAC00'..'\uD7AF' || it in '\u1100'..'\u11FF' } -> "ko"
            text.any { it in '\u3040'..'\u309F' || it in '\u30A0'..'\u30FF' } -> "ja"
            text.any { it in '\u4E00'..'\u9FFF' } -> "zh"
            else -> "ja"
        }
    }

    /** Returns null on rate-limit or any error, so the caller can fall through. */
    private fun translateWithGoogle(text: String): String? = try {
        val encoded = URLEncoder.encode(text, "UTF-8")
        val response = httpGet(
            "https://translate.googleapis.com/translate_a/single?client=dict-chrome-ex&sl=auto&tl=en&dt=t&q=$encoded"
        )
        // Google returns a /sorry page when rate-limited instead of JSON
        if (response.contains("google.com/sorry") || !response.trimStart().startsWith("[")) return null
        val firstArray = JSONArray(response).getJSONArray(0)
        val result = StringBuilder()
        for (i in 0 until firstArray.length()) result.append(firstArray.getJSONArray(i).getString(0))
        result.toString().takeIf { it.isNotBlank() }
    } catch (_: Exception) { null }

    /** MyMemory free tier — 5 000 chars/day, no API key required. */
    private fun translateWithMyMemory(text: String): String? = try {
        val encoded = URLEncoder.encode(text, "UTF-8")
        val sourceLang = detectLanguage(text)
        val response = httpGet(
            "https://api.mymemory.translated.net/get?q=$encoded&langpair=$sourceLang|en"
        )
        val json = JSONObject(response)
        val status = json.optInt("responseStatus", 0)
        if (status != 200) return null
        json.getJSONObject("responseData")
            .getString("translatedText")
            .takeIf { it.isNotBlank() && !it.equals(text, ignoreCase = true) }
    } catch (_: Exception) { null }

    /** Shared GET helper — throws on non-2xx or network error. */
    private fun httpGet(urlString: String): String {
        val connection = URL(urlString).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 10000
        connection.readTimeout = 10000
        connection.setRequestProperty(
            "User-Agent",
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
        )
        return connection.inputStream.bufferedReader().use { it.readText() }
    }


    override fun onDestroy() {
        super.onDestroy()
        currentBitmap = null
    }

    companion object {
        private var currentBitmap: Bitmap? = null

        fun newInstance(bitmap: Bitmap): OcrTranslationBottomSheet {
            currentBitmap = bitmap
            return OcrTranslationBottomSheet()
        }
    }
}
