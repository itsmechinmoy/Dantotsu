package ani.dantotsu.media.manga

import android.content.ContentResolver
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.LruCache
import ani.dantotsu.snackString
import ani.dantotsu.util.Logger
import ani.dantotsu.util.createDataSaver
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.source.MangaSource
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.util.ImageDecoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Response
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream

data class ImageData(
    val page: Page,
    val source: MangaSource
) {
    suspend fun executePageImage(
        targetPage: Page = page,
        mangaSource: MangaSource = source,
    ): Response {
        if (mangaSource is HttpSource) return mangaSource.getImage(targetPage)
        val url = targetPage.imageUrl?.takeIf { it.isNotBlank() } ?: targetPage.url
        return Injekt.get<NetworkHelper>().client.newCall(GET(url)).awaitSuccess()
    }

    private fun decodeResponseBitmap(bytes: ByteArray, options: BitmapFactory.Options): Bitmap? {
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            ?: runCatching { ImageDecoder.decode(bytes.inputStream()) }.getOrNull()
    }

    suspend fun fetchAndProcessImage(
        page: Page,
        mangaSource: MangaSource
    ): Bitmap? {
        return withContext(Dispatchers.IO) {
            try {
                val originalUrl = page.imageUrl.orEmpty()
                val compressedUrl = createDataSaver().compress(originalUrl)
                val decodeOptions = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }

                if (compressedUrl != originalUrl) {
                    val tempPage = Page(page.index, page.url, compressedUrl, page.musicKey)
                    val compressedBitmap = runCatching {
                        executePageImage(tempPage, mangaSource).use { resp ->
                            Logger.log("DataSaver Response: ${resp.code} - ${resp.message}")
                            if (resp.isSuccessful) decodeResponseBitmap(resp.body.bytes(), decodeOptions) else null
                        }
                    }.onFailure { e ->
                        if (e is CancellationException) throw e
                        Logger.log("DataSaver failed, falling back to original: ${e.message}")
                    }.getOrNull()
                    if (compressedBitmap != null) return@withContext compressedBitmap
                    Logger.log("DataSaver unavailable; falling back to original URL: $originalUrl")
                }

                executePageImage(page, mangaSource).use { response ->
                    Logger.log("Response: ${response.code} - ${response.message}")
                    if (!response.isSuccessful) return@withContext null
                    decodeResponseBitmap(response.body.bytes(), decodeOptions)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Logger.log("MangaCache image fetch error: ${e.message}")
                null
            }
        }
    }
}

fun saveImage(
    bitmap: Bitmap,
    contentResolver: ContentResolver,
    filename: String,
    format: Bitmap.CompressFormat,
    quality: Int
) {
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val contentValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, filename)
                put(MediaStore.MediaColumns.MIME_TYPE, "image/${format.name.lowercase()}")
                put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    "${Environment.DIRECTORY_DOWNLOADS}/Dantotsu/Manga"
                )
            }

            val uri: Uri? =
                contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)

            uri?.let {
                contentResolver.openOutputStream(it)?.use { os ->
                    bitmap.compress(format, quality, os)
                } ?: throw FileNotFoundException("Failed to open output stream for URI: $uri")
            }
        } else {
            val directory =
                File("${Environment.getExternalStorageDirectory()}${File.separator}Dantotsu${File.separator}Manga")
            if (!directory.exists()) {
                directory.mkdirs()
            }

            val file = File(directory, filename)

            // Check if the file already exists
            if (file.exists()) {
                println("File already exists: ${file.absolutePath}")
                return
            }

            FileOutputStream(file).use { outputStream ->
                bitmap.compress(format, quality, outputStream)
            }
        }
    } catch (e: FileNotFoundException) {
        println("File not found: ${e.message}")
    } catch (e: Exception) {
        println("Exception while saving image: ${e.message}")
    }
}

class MangaCache {
    private val maxEntries = 2000
    private val cache = LruCache<String, ImageData>(maxEntries)
    private val cacheSizeKb = (Runtime.getRuntime().maxMemory() / 1024 / 8).toInt().coerceIn(32 * 1024, 96 * 1024)
    private class CachedBitmap(val bitmap: Bitmap, val sizeKb: Int)

    private val bitmapCache = object : LruCache<String, CachedBitmap>(cacheSizeKb) {
        override fun sizeOf(key: String, value: CachedBitmap): Int {
            return value.sizeKb
        }
    }

    @Synchronized
    fun put(key: String, imageDate: ImageData) {
        cache.put(key, imageDate)
    }

    @Synchronized
    fun get(key: String): ImageData? = cache.get(key)

    @Synchronized
    fun remove(key: String) {
        cache.remove(key)
        bitmapCache.remove(key)
    }

    @Synchronized
    fun clear() {
        cache.evictAll()
        bitmapCache.evictAll()
    }

    @Synchronized
    fun putBitmap(key: String, bitmap: Bitmap) {
        if (bitmap.isRecycled) return
        val sizeKb = (bitmap.allocationByteCount / 1024).coerceAtLeast(1)
        bitmapCache.put(key, CachedBitmap(bitmap, sizeKb))
    }

    @Synchronized
    fun getBitmap(key: String): Bitmap? {
        val entry = bitmapCache.get(key) ?: return null
        return if (!entry.bitmap.isRecycled) {
            entry.bitmap
        } else {
            bitmapCache.remove(key)
            null
        }
    }

    @Synchronized
    fun clearBitmaps() {
        bitmapCache.evictAll()
    }

    fun size(): Int = cache.size()


}
