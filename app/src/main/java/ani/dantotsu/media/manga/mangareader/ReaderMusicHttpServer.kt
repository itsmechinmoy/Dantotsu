package ani.dantotsu.media.manga.mangareader

import android.content.Context
import android.net.Uri
import ani.dantotsu.util.Logger
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.online.HttpSource
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileInputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Local loopback HTTP server bridging [HttpSource.getMusicRequest] (with extension headers),
 * local file URIs, and SAF content URIs into `libmpv` without adding ExoPlayer.
 */
class ReaderMusicHttpServer(
    private val context: Context,
    private val scope: CoroutineScope,
) : NanoHTTPD("127.0.0.1", 0) {

    class TrackEntry(
        val key: String,
        val source: HttpSource?,
        val page: Page,
        val musicKey: String,
    )

    private val nextId = AtomicLong(1L)
    private val entries = ConcurrentHashMap<String, TrackEntry>()
    private val keyToToken = ConcurrentHashMap<String, String>()
    private val resolved = ConcurrentHashMap<String, Deferred<Request>>()

    fun ensureStarted(): Int {
        if (!isAlive) {
            start(SOCKET_READ_TIMEOUT, true)
        }
        return listeningPort
    }

    /** Registers [entry] and returns a loopback URL `mpv` can open directly. */
    fun register(trackKey: String, source: HttpSource?, page: Page, musicKey: String): String {
        val port = ensureStarted()
        val existingToken = keyToToken[trackKey]
        if (existingToken != null && entries.containsKey(existingToken)) {
            return "http://127.0.0.1:$port/track?id=$existingToken"
        }
        val token = nextId.getAndIncrement().toString()
        entries[token] = TrackEntry(trackKey, source, page, musicKey)
        keyToToken[trackKey] = token
        return "http://127.0.0.1:$port/track?id=$token"
    }

    /** Pre-resolves [HttpSource.getMusicRequest] ahead of page turn so audio starts immediately. */
    fun prefetch(trackKey: String, source: HttpSource, page: Page): Deferred<Request> {
        val existing = resolved[trackKey]
        if (existing != null && !existing.isCancelled) {
            return existing
        }
        lateinit var deferred: Deferred<Request>
        deferred = scope.async(Dispatchers.IO) {
            try {
                source.getMusicRequest(page)
            } catch (t: Throwable) {
                resolved.remove(trackKey, deferred)
                throw t
            }
        }
        resolved[trackKey] = deferred
        return deferred
    }

    fun clearAll() {
        resolved.values.forEach { it.cancel() }
        resolved.clear()
        entries.clear()
        keyToToken.clear()
    }

    override fun serve(session: IHTTPSession): Response {
        val token = session.parameters["id"]?.firstOrNull() ?: return notFound()
        val entry = entries[token] ?: return notFound()
        return runCatching {
            when {
                entry.musicKey.startsWith("content://", ignoreCase = true) -> serveContentUri(entry.musicKey)
                entry.musicKey.startsWith("file://", ignoreCase = true) -> serveFileUri(entry.musicKey)
                entry.source != null -> serveRemoteTrack(session, entry)
                else -> notFound()
            }
        }.getOrElse { e ->
            if (e !is CancellationException) Logger.log("ReaderMusicHttpServer serve error: ${e.message}")
            newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Failed to load track")
        }
    }

    private fun serveContentUri(uriString: String): Response {
        val uri = Uri.parse(uriString)
        val mime = context.contentResolver.getType(uri) ?: "audio/mpeg"
        val length = runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
        }.getOrNull() ?: -1L
        val stream = context.contentResolver.openInputStream(uri) ?: return notFound()
        return if (length >= 0L) {
            newFixedLengthResponse(Response.Status.OK, mime, stream, length)
        } else {
            newChunkedResponse(Response.Status.OK, mime, stream)
        }
    }

    private fun serveFileUri(uriString: String): Response {
        val path = Uri.parse(uriString).path ?: return notFound()
        val file = File(path)
        if (!file.isFile) return notFound()
        return newFixedLengthResponse(Response.Status.OK, "audio/*", FileInputStream(file), file.length())
    }

    private fun serveRemoteTrack(session: IHTTPSession, entry: TrackEntry): Response {
        val source = entry.source ?: return notFound()
        val baseRequest = runBlocking {
            prefetch(entry.key, source, entry.page).await()
        }
        val range = session.headers["range"]
        val request = if (!range.isNullOrBlank()) {
            baseRequest.newBuilder().header("Range", range).build()
        } else {
            baseRequest
        }
        val okResponse: okhttp3.Response = source.client.newCall(request).execute()
        if (!okResponse.isSuccessful && okResponse.code != 206) {
            val code = okResponse.code
            okResponse.close()
            return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Upstream HTTP $code")
        }
        val body = okResponse.body
        val mime = body.contentType()?.let { "${it.type}/${it.subtype}" } ?: "audio/mpeg"
        val len = body.contentLength()
        val status = if (okResponse.code == 206) Response.Status.PARTIAL_CONTENT else Response.Status.OK
        val wrapped = object : FilterInputStream(body.byteStream()) {
            override fun close() {
                try { super.close() } catch (_: Throwable) {}
                try { okResponse.close() } catch (_: Throwable) {}
            }
        }
        val resp = if (len >= 0L) {
            newFixedLengthResponse(status, mime, wrapped, len)
        } else {
            newChunkedResponse(status, mime, wrapped)
        }
        okResponse.header("Content-Range")?.let { resp.addHeader("Content-Range", it) }
        okResponse.header("Accept-Ranges")?.let { resp.addHeader("Accept-Ranges", it) }
        return resp
    }

    private fun notFound(): Response =
        newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found")
}
