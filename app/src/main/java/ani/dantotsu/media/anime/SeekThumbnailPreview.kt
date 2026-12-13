package ani.dantotsu.media.anime

import android.graphics.Bitmap
import android.util.LruCache
import ani.dantotsu.parsers.VideoServer
import ani.dantotsu.util.Logger
import eu.kanade.tachiyomi.animesource.model.ThumbnailInfo
import eu.kanade.tachiyomi.animesource.model.TileInfo
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withContext

/**
 * Seek bar thumbnails supplied by an extension (extensions-lib 17 `getVideoThumbnails`): a list of
 * sprite sheets plus where each moment's tile sits on them. Same behaviour as Animiru.
 *
 * Use from the main thread.
 */
class SeekThumbnailPreview private constructor(
    private val source: AnimeHttpSource,
    info: ThumbnailInfo,
) {
    private val tiles = info.tileInfo.sortedBy { it.timeMs }
    private val urls = info.imageTileUrls
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val loading = mutableMapOf<Int, Deferred<Bitmap?>>()
    private val sheets = object : LruCache<Int, Bitmap>(CACHE_BYTES) {
        override fun sizeOf(key: Int, value: Bitmap) = value.allocationByteCount
    }

    fun tileAt(positionMs: Long): TileInfo? = tiles.lastOrNull { it.timeMs <= positionMs }

    /** The picture for [tile] if its sheet is already here. */
    fun cached(tile: TileInfo): Bitmap? = sheets.get(tile.imageIndex)?.let { crop(it, tile) }

    /** Downloads the sheet if needed. Cancelling the caller leaves the download running. */
    suspend fun load(tile: TileInfo): Bitmap? = sheet(tile.imageIndex)?.let { crop(it, tile) }

    fun release() {
        scope.cancel()
        sheets.evictAll()
    }

    private suspend fun sheet(index: Int): Bitmap? {
        sheets.get(index)?.let { return it }
        val url = urls.getOrNull(index) ?: return null
        val download = loading.getOrPut(index) {
            scope.async {
                val bitmap = withContext(Dispatchers.IO) { attempt { source.getImageTile(url) } }
                loading.remove(index)
                bitmap?.also { sheets.put(index, it) }
            }
        }
        return download.await()
    }

    private fun crop(sheet: Bitmap, tile: TileInfo): Bitmap? = runCatching {
        Bitmap.createBitmap(sheet, tile.x, tile.y, tile.width, tile.height)
    }.getOrNull()

    companion object {
        private const val CACHE_BYTES = 24 * 1024 * 1024

        /** Asks the extension behind [server] for thumbnails; null when it has none. */
        suspend fun fetch(server: VideoServer): SeekThumbnailPreview? {
            val source = server.source ?: return null
            val video = server.video ?: return null
            val info = withContext(Dispatchers.IO) { attempt { source.getVideoThumbnails(video) } }
                ?: return null
            if (info.tileInfo.isEmpty() || info.imageTileUrls.isEmpty()) return null
            return SeekThumbnailPreview(source, info)
        }

        /** Extension code can fail with linkage errors as well as exceptions. */
        private suspend fun <T> attempt(block: suspend () -> T): T? = try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Logger.log(e)
            null
        }
    }
}
