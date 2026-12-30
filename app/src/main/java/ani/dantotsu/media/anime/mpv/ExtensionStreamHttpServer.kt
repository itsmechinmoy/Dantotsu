package ani.dantotsu.media.anime.mpv

import ani.dantotsu.util.Logger
import eu.kanade.tachiyomi.animesource.model.MPVStreamable
import fi.iki.elonen.NanoHTTPD
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Loopback HTTP range server bridging extensions-lib 18 [MPVStreamable] factories to libmpv and
 * FFmpeg downloaders for both standard anime sources and the Extension service.
 */
object ExtensionStreamHttpServer {

    private data class StreamEntry(
        val rawUri: String,
        val factory: (String) -> MPVStreamable,
        val mimeType: String,
    )

    private val lock = Any()
    private val entries = LinkedHashMap<String, StreamEntry>(16, 0.75f, true)
    private val activeStreams = ConcurrentHashMap<String, AtomicInteger>()
    private val okhttpFactoriesByUrl = ConcurrentHashMap<String, (String) -> MPVStreamable>()
    private val trackArgsByUrl = ConcurrentHashMap<String, List<Pair<String, String>>>()
    private val videoArgsByUrl = ConcurrentHashMap<String, List<Pair<String, String>>>()

    @Volatile
    private var server: ServerImpl? = null

    @Volatile
    private var okhttpStreamFactory: ((String) -> MPVStreamable)? = null

    fun registerOkhttpFactory(factory: (String) -> MPVStreamable, videoUrl: String? = null) {
        okhttpStreamFactory = factory
        if (!videoUrl.isNullOrBlank()) {
            okhttpFactoriesByUrl[videoUrl] = factory
        }
        runCatching { `is`.xyz.mpv.MPVStream.registerStream("okhttp", factory) }
    }

    fun applyToMpv() {
        okhttpStreamFactory?.let { factory ->
            runCatching { `is`.xyz.mpv.MPVStream.registerStream("okhttp", factory) }
        }
    }

    /** Routes an `okhttp://` URL through its extension's [MPVStreamable] factory when available. */
    fun resolveOkhttpForDownload(url: String): String {
        if (!url.startsWith("okhttp://", ignoreCase = true)) return url
        val factory = okhttpFactoriesByUrl[url]
        return if (factory != null) {
            register(url, factory)
        } else {
            url.replaceFirst("okhttp://", "https://", ignoreCase = true)
        }
    }

    fun recordTrackArgs(url: String, args: List<Pair<String, String>>) {
        if (args.isEmpty()) return
        trackArgsByUrl[url] = args
        trackArgsByUrl[url.replace("okhttp://", "https://")] = args
    }

    fun getTrackArgs(url: String): List<Pair<String, String>> =
        trackArgsByUrl[url] ?: trackArgsByUrl[url.replace("okhttp://", "https://")].orEmpty()

    fun recordVideoArgs(url: String, args: List<Pair<String, String>>) {
        if (args.isEmpty()) return
        videoArgsByUrl[url] = args
        videoArgsByUrl[url.replace("okhttp://", "https://")] = args
    }

    fun getVideoArgs(url: String): List<Pair<String, String>> =
        videoArgsByUrl[url] ?: videoArgsByUrl[url.replace("okhttp://", "https://")].orEmpty()

    fun register(rawUri: String, factory: (String) -> MPVStreamable): String {
        val srv = ensureStarted()
        val token = UUID.randomUUID().toString()
        val mime = guessMime(rawUri)
        synchronized(lock) {
            if (entries.size >= 128) {
                val it = entries.entries.iterator()
                while (it.hasNext() && entries.size > 96) {
                    val key = it.next().key
                    if ((activeStreams[key]?.get() ?: 0) <= 0) {
                        it.remove()
                    }
                }
            }
            entries[token] = StreamEntry(rawUri, factory, mime)
        }
        return "http://127.0.0.1:${srv.listeningPort}/stream?token=$token"
    }

    fun isLocalStreamUrl(url: String): Boolean {
        val port = server?.listeningPort ?: return false
        return url.startsWith("http://127.0.0.1:$port/stream")
    }

    private fun ensureStarted(): ServerImpl {
        server?.let { return it }
        synchronized(lock) {
            server?.let { return it }
            return ServerImpl().also {
                it.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
                server = it
            }
        }
    }

    private fun guessMime(uri: String): String {
        val lower = uri.lowercase()
        return when {
            ".m3u8" in lower -> "application/vnd.apple.mpegurl"
            ".mpd" in lower -> "application/dash+xml"
            ".mkv" in lower -> "video/x-matroska"
            ".webm" in lower -> "video/webm"
            else -> "video/mp4"
        }
    }

    private class ServerImpl : NanoHTTPD("127.0.0.1", 0) {
        override fun serve(session: IHTTPSession): Response {
            val token = session.parameters["token"]?.firstOrNull()
                ?: return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Missing token")
            val entry = synchronized(lock) { entries[token] }
                ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Stream not found")

            val ref = activeStreams.computeIfAbsent(token) { AtomicInteger(0) }
            ref.incrementAndGet()
            val stream = runCatching { entry.factory(entry.rawUri) }.getOrElse { err ->
                if (ref.decrementAndGet() <= 0) activeStreams.remove(token, ref)
                Logger.log("ExtensionStreamHttpServer factory error: ${err.message}")
                return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, err.message ?: "Stream error")
            }

            val onStreamClosed = {
                if (ref.decrementAndGet() <= 0) activeStreams.remove(token, ref)
                Unit
            }

            val totalSize = runCatching { stream.size() }.getOrDefault(-1L)
            val rangeHeader = session.headers["range"] ?: session.headers["Range"]
            val parsedRange = parseRange(rangeHeader, totalSize)

            if (parsedRange != null && totalSize > 0L) {
                val (start, end) = parsedRange
                if (start > end || start >= totalSize) {
                    runCatching { stream.close() }
                    onStreamClosed()
                    val rangeStatus = object : Response.IStatus {
                        override fun getDescription(): String = "416 Range Not Satisfiable"
                        override fun getRequestStatus(): Int = 416
                    }
                    return newFixedLengthResponse(rangeStatus, MIME_PLAINTEXT, "").apply {
                        addHeader("Content-Range", "bytes */$totalSize")
                    }
                }
                val seekPos = runCatching { stream.seek(start) }.getOrDefault(-1L)
                if (seekPos < 0L) {
                    runCatching { stream.close() }
                    onStreamClosed()
                    return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Seek failed")
                }
                val len = (end - start + 1L).coerceAtLeast(0L)
                val body = StreamableInputStream(stream, len, onStreamClosed)
                return newFixedLengthResponse(Response.Status.PARTIAL_CONTENT, entry.mimeType, body, len).apply {
                    addHeader("Accept-Ranges", "bytes")
                    addHeader("Content-Range", "bytes $start-$end/$totalSize")
                }
            }

            return if (totalSize > 0L) {
                val body = StreamableInputStream(stream, totalSize, onStreamClosed)
                newFixedLengthResponse(Response.Status.OK, entry.mimeType, body, totalSize).apply {
                    addHeader("Accept-Ranges", "bytes")
                }
            } else {
                val body = StreamableInputStream(stream, -1L, onStreamClosed)
                newChunkedResponse(Response.Status.OK, entry.mimeType, body).apply {
                    addHeader("Accept-Ranges", "none")
                }
            }
        }

        private fun parseRange(header: String?, totalSize: Long): Pair<Long, Long>? {
            if (header.isNullOrBlank() || !header.startsWith("bytes=", ignoreCase = true) || totalSize <= 0L) {
                return null
            }
            val spec = header.substringAfter('=').substringBefore(',').trim()
            val dash = spec.indexOf('-')
            if (dash < 0) return null
            val startPart = spec.substring(0, dash).trim()
            val endPart = spec.substring(dash + 1).trim()
            return if (startPart.isEmpty()) {
                val suffix = endPart.toLongOrNull()?.coerceAtLeast(1L) ?: return null
                val start = (totalSize - suffix).coerceAtLeast(0L)
                start to totalSize - 1L
            } else {
                val start = startPart.toLongOrNull() ?: return null
                val end = (endPart.toLongOrNull() ?: (totalSize - 1L)).coerceAtMost(totalSize - 1L)
                start to end
            }
        }
    }

    private class StreamableInputStream(
        private val stream: MPVStreamable,
        private val remainingLimit: Long,
        private val onClose: () -> Unit,
    ) : InputStream() {
        private var bytesRead = 0L
        private val closed = AtomicBoolean(false)
        private val singleByte = ByteArray(1)

        override fun read(): Int {
            val n = read(singleByte, 0, 1)
            return if (n == 1) singleByte[0].toInt() and 0xFF else -1
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (closed.get() || len <= 0) return if (len == 0) 0 else -1
            val maxToRead = if (remainingLimit >= 0L) {
                val left = remainingLimit - bytesRead
                if (left <= 0L) return -1
                minOf(len.toLong(), left).toInt()
            } else {
                len
            }
            val buf = ByteBuffer.wrap(b, off, maxToRead)
            val n = runCatching { stream.read(buf) }.getOrDefault(-1)
            if (n > 0) {
                bytesRead += n
            }
            return if (n <= 0) -1 else n
        }

        override fun close() {
            if (closed.compareAndSet(false, true)) {
                runCatching { stream.cancel() }
                runCatching { stream.close() }
                onClose()
            }
        }
    }
}
