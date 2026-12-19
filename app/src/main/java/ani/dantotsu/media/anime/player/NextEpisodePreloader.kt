package ani.dantotsu.media.anime.player

import android.content.Context
import ani.dantotsu.defaultHeaders
import ani.dantotsu.media.anime.Episode
import ani.dantotsu.parsers.StreamTypeDetector
import ani.dantotsu.parsers.Video
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.Logger
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Loads the first minute of the next episode once the current one passes the user's watch
 * threshold, so the next episode starts without waiting on the network.
 *
 * The cached part is handed to mpv through a server on 127.0.0.1, and only for the exact stream
 * URL that was preloaded, once. HLS: only the cached segments point at the local server; the rest
 * of the playlist keeps the source's own URLs, so loading after the first minute is unchanged.
 * Single-file videos: the cached head is served first, then the rest is relayed from the source.
 * Any other stream, or a retry after an error, plays exactly as before.
 */
object NextEpisodePreloader {
    private const val PRELOAD_SECONDS = 60.0
    private const val MAX_BYTES = 150L * 1024 * 1024
    private const val FALLBACK_BYTES = 24L * 1024 * 1024

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private var job: Job? = null
    private var server: LocalServer? = null
    private var cacheRoot: File? = null

    /** The newest preload, and the one before it, which may still be playing (seeking back reads it). */
    @Volatile
    private var entry: Entry? = null
    @Volatile
    private var previous: Entry? = null

    private class Segment(val url: String, val file: File) {
        val done = CompletableDeferred<Boolean>()
        @Volatile var contentType = "video/mp2t"
    }

    private class Entry(val id: String, val url: String, val headers: Map<String, String>, val dir: File) {
        @Volatile var localPath: String? = null
        @Volatile var handedOut = false
        val playlists = ConcurrentHashMap<String, String>()
        val segments = ConcurrentHashMap<String, Segment>()
        @Volatile var headFile: File? = null
        @Volatile var headLength = 0L
        @Volatile var totalLength = -1L
        @Volatile var contentType = "application/octet-stream"
    }

    /**
     * Picks the stream the player is most likely to open for [nextEpisode] and loads its first minute.
     * [currentServer] and [currentVideo] are what is playing now; [currentDurationSec] sizes the
     * download for single-file videos.
     */
    fun preload(
        context: Context,
        nextEpisode: Episode,
        currentServer: String?,
        currentVideo: Video?,
        currentDurationSec: Double,
    ) {
        if (!PrefManager.getVal<Boolean>(PrefName.PreloadNextEpisode)) return
        val video = pickVideo(nextEpisode, currentServer, currentVideo) ?: return
        val url = video.file.url
        if (!isPreloadable(video)) return
        // the same stream again: keep a preload that worked or is still going, retry one that failed
        val current = entry
        if (current?.url == url && (current.localPath != null || job?.isActive == true)) return

        job?.cancel()
        // keep the episode playing now if it came from a preload, drop anything older
        val keep = entry?.takeIf { it.handedOut }
        listOfNotNull(previous, entry).filter { it !== keep }.forEach { it.dir.deleteRecursively() }
        previous = keep
        val root = File(context.cacheDir, "next_episode_preload").also { cacheRoot = it }
        root.listFiles()?.filter { it != keep?.dir }?.forEach { it.deleteRecursively() }
        val id = System.currentTimeMillis().toString()
        val dir = File(root, id).apply { mkdirs() }
        val headers = linkedMapOf<String, String>().apply {
            putAll(defaultHeaders)
            video.file.headers.forEach { (k, v) ->
                keys.removeAll { it.equals(k, ignoreCase = true) }
                put(k, v)
            }
        }
        val newEntry = Entry(id, url, headers, dir)
        entry = newEntry
        job = scope.launch {
            runCatching {
                ensureServer()
                if (looksLikeHls(url)) preloadHls(newEntry) else preloadFile(newEntry, currentDurationSec)
            }.onFailure {
                Logger.log("NextEpisodePreloader: preload failed: ${it.message}")
                newEntry.localPath = null
            }
        }
    }

    /**
     * The local URL to play instead of [url] when it was preloaded. Given out once, so a retry after
     * a playback error goes straight to the source.
     */
    fun localUrlFor(url: String): String? {
        if (!PrefManager.getVal<Boolean>(PrefName.PreloadNextEpisode)) return null
        val e = entry ?: return null
        if (e.url != url || e.handedOut) return null
        val path = e.localPath ?: return null
        val port = server?.listeningPort?.takeIf { it > 0 } ?: return null
        e.handedOut = true
        return "http://127.0.0.1:$port/${e.id}$path"
    }

    /**
     * The server name and video index in [ep] whose stream is preloaded and ready to play, so the
     * player can switch to it without the server picker. Null when nothing usable is preloaded.
     */
    fun preloadedStreamIn(ep: Episode): Pair<String, Int>? {
        if (!PrefManager.getVal<Boolean>(PrefName.PreloadNextEpisode)) return null
        val e = entry ?: return null
        if (e.handedOut || e.localPath == null) return null
        ep.extractors?.forEach { ext ->
            val index = ext.videos.indexOfFirst { it.file.url == e.url }
            if (index >= 0) return ext.server.name to index
        }
        return null
    }

    /** Drops the preloaded data. Called when another preload starts and when the last player closes. */
    fun clear() {
        job?.cancel()
        job = null
        entry?.dir?.deleteRecursively()
        previous?.dir?.deleteRecursively()
        entry = null
        previous = null
        cacheRoot?.listFiles()?.forEach { it.deleteRecursively() }
    }

    fun shutdown() {
        clear()
        server?.stop()
        server = null
    }

    private fun pickVideo(ep: Episode, currentServer: String?, currentVideo: Video?): Video? {
        val playable = ep.extractors?.filter { it.videos.isNotEmpty() }.orEmpty()
        if (playable.isEmpty()) return null
        // the server playing now, then the extension's preferred one, then the first with streams
        val ext = currentServer?.let { name -> playable.find { it.server.name == name } }
            ?: playable.firstOrNull { it.isPreferred }
            ?: playable.first()
        return currentVideo?.quality?.let { q -> ext.videos.firstOrNull { it.quality == q } }
            ?: ext.videos.first()
    }

    private fun isPreloadable(video: Video): Boolean {
        val url = video.file.url
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return false
        if (StreamTypeDetector.isLocalhostUrl(url)) return false
        if (video.drm != null) return false
        val path = runCatching { URI(url).path.orEmpty() }.getOrDefault("").lowercase()
        if (path.endsWith(".mpd") || path.endsWith(".torrent")) return false
        return true
    }

    private fun looksLikeHls(url: String): Boolean {
        val path = runCatching { URI(url).path.orEmpty() }.getOrDefault("").lowercase()
        return path.endsWith(".m3u8") || path.endsWith(".m3u")
    }

    @Synchronized
    private fun ensureServer() {
        if (server?.isAlive == true) return
        server = LocalServer().apply { start(NanoHTTPD.SOCKET_READ_TIMEOUT, true) }
    }

    private fun request(e: Entry, url: String, range: String? = null): Request =
        Request.Builder().url(url).apply {
            e.headers.forEach { (k, v) -> header(k, v) }
            if (range != null) {
                header("Range", range)
                header("Accept-Encoding", "identity")
            }
        }.build()

    // ---- HLS ----

    private fun preloadHls(e: Entry) {
        val first = fetchText(e, e.url) ?: return
        val media: String
        val mediaUrl: String
        if (first.contains("#EXT-X-STREAM-INF")) {
            val variant = bestVariant(first, e.url) ?: return
            mediaUrl = variant
            media = fetchText(e, variant) ?: return
            val masterId = "master"
            e.playlists[masterId] = rewriteMaster(first, e.url, variant)
            if (!prepareMedia(e, media, mediaUrl)) return
            e.localPath = "/p/$masterId.m3u8"
        } else {
            mediaUrl = e.url
            media = first
            if (!prepareMedia(e, media, mediaUrl)) return
            e.localPath = "/p/media.m3u8"
        }
        // download the first minute in order, so playback can start on the first segment
        for (seg in e.segments.values.sortedBy { it.file.name }) {
            if (entry !== e) return
            val ok = runCatching {
                client.newCall(request(e, seg.url)).execute().use { resp ->
                    if (!resp.isSuccessful) return@use false
                    resp.header("Content-Type")?.let { seg.contentType = it }
                    seg.file.outputStream().use { out -> resp.body.byteStream().copyTo(out) }
                    true
                }
            }.getOrDefault(false)
            seg.done.complete(ok)
        }
    }

    private fun fetchText(e: Entry, url: String): String? = runCatching {
        client.newCall(request(e, url)).execute().use { if (it.isSuccessful) it.body.string() else null }
    }.getOrNull()

    /** The variant mpv opens by default (hls-bitrate=max): the highest BANDWIDTH. */
    private fun bestVariant(master: String, base: String): String? {
        val lines = master.lines()
        var best: String? = null
        var bestBandwidth = -1L
        lines.forEachIndexed { i, line ->
            if (!line.startsWith("#EXT-X-STREAM-INF")) return@forEachIndexed
            val bw = BANDWIDTH.find(line)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            val uri = lines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") } ?: return@forEachIndexed
            if (bw > bestBandwidth) {
                bestBandwidth = bw
                best = resolve(base, uri.trim())
            }
        }
        return best
    }

    private fun rewriteMaster(master: String, base: String, variant: String): String = buildString {
        master.lines().forEach { line ->
            val t = line.trim()
            when {
                t.isEmpty() -> appendLine(line)
                t.startsWith("#") -> appendLine(absoluteAttrUris(line, base))
                resolve(base, t) == variant -> appendLine("media.m3u8")
                else -> appendLine(resolve(base, t))
            }
        }
    }

    /**
     * Rewrites the media playlist: segments inside the first minute (and the init segment) point at
     * the local server, every other URI is made absolute so it loads from the source as before.
     */
    private fun prepareMedia(e: Entry, playlist: String, base: String): Boolean {
        if (playlist.contains("#EXT-X-BYTERANGE")) return false
        var seconds = 0.0
        var index = 0
        var pendingDuration = 0.0
        val text = buildString {
            playlist.lines().forEach { line ->
                val t = line.trim()
                when {
                    t.isEmpty() -> appendLine(line)
                    t.startsWith("#EXT-X-MAP") -> {
                        val uri = ATTR_URI.find(t)?.groupValues?.get(1)
                        if (uri != null) {
                            val local = addSegment(e, resolve(base, uri), index++)
                            appendLine(ATTR_URI.replace(line) { "URI=\"$local\"" })
                        } else {
                            appendLine(line)
                        }
                    }
                    t.startsWith("#EXTINF:") -> {
                        pendingDuration = t.removePrefix("#EXTINF:").substringBefore(',').trim().toDoubleOrNull() ?: 0.0
                        appendLine(line)
                    }
                    t.startsWith("#") -> appendLine(absoluteAttrUris(line, base))
                    else -> {
                        val full = resolve(base, t)
                        if (seconds < PRELOAD_SECONDS) {
                            appendLine(addSegment(e, full, index++))
                            seconds += pendingDuration
                        } else {
                            appendLine(full)
                        }
                    }
                }
            }
        }
        if (e.segments.isEmpty()) return false
        e.playlists["media"] = text
        return true
    }

    private fun addSegment(e: Entry, url: String, index: Int): String {
        val id = "%04d".format(index)
        val name = runCatching { URI(url).path.substringAfterLast('/') }.getOrNull()
            ?.takeIf { it.isNotBlank() && it.length < 120 } ?: "seg"
        e.segments[id] = Segment(url, File(e.dir, id))
        // keep the source's file name, so mpv sees the same extension as before
        return "../s/$id/$name"
    }

    private fun absoluteAttrUris(line: String, base: String): String =
        ATTR_URI.replace(line) { "URI=\"${resolve(base, it.groupValues[1])}\"" }

    private fun resolve(base: String, relative: String): String {
        if (relative.startsWith("http://", true) || relative.startsWith("https://", true)) return relative
        return runCatching { URI(base).resolve(relative).toString() }.getOrDefault(relative)
    }

    // ---- single file ----

    private fun preloadFile(e: Entry, currentDurationSec: Double) {
        client.newCall(request(e, e.url, "bytes=0-")).execute().use { resp ->
            if (resp.code != 206) return
            val total = resp.header("Content-Range")?.substringAfter('/')?.toLongOrNull()
                ?: return
            val want = if (currentDurationSec > 0) {
                (total * PRELOAD_SECONDS / currentDurationSec).toLong()
            } else {
                FALLBACK_BYTES
            }.coerceIn(1L, minOf(MAX_BYTES, total))
            val file = File(e.dir, "head")
            var written = 0L
            file.outputStream().use { out ->
                val input = resp.body.byteStream()
                val buf = ByteArray(64 * 1024)
                while (written < want && entry === e) {
                    val n = input.read(buf, 0, minOf(buf.size.toLong(), want - written).toInt())
                    if (n < 0) break
                    out.write(buf, 0, n)
                    written += n
                }
            }
            if (written <= 0 || entry !== e) return
            e.contentType = resp.header("Content-Type") ?: e.contentType
            e.totalLength = total
            e.headLength = written
            e.headFile = file
            e.localPath = "/f/" + (runCatching { URI(e.url).path.substringAfterLast('/') }.getOrNull()
                ?.takeIf { it.isNotBlank() && it.length < 120 } ?: "video")
        }
    }

    // ---- local server ----

    private class LocalServer : NanoHTTPD("127.0.0.1", 0) {
        override fun serve(session: IHTTPSession): Response {
            val eid = session.uri.removePrefix("/").substringBefore('/')
            val e = listOfNotNull(entry, previous).firstOrNull { it.id == eid } ?: return notFound()
            val uri = session.uri.removePrefix("/$eid")
            return runCatching {
                when {
                    uri.startsWith("/p/") -> {
                        val id = uri.removePrefix("/p/").removeSuffix(".m3u8")
                        val text = e.playlists[id] ?: return notFound()
                        newFixedLengthResponse(Response.Status.OK, "application/vnd.apple.mpegurl", text)
                    }
                    uri.startsWith("/s/") -> serveSegment(e, uri.removePrefix("/s/").substringBefore('/'))
                    uri.startsWith("/f/") -> serveFile(e, session.headers["range"])
                    else -> notFound()
                }
            }.getOrElse {
                Logger.log("NextEpisodePreloader: serve failed: ${it.message}")
                newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "")
            }
        }

        private fun serveSegment(e: Entry, id: String): Response {
            val seg = e.segments[id] ?: return notFound()
            // wait briefly for a segment that is still downloading, else fetch it from the source
            val ok = runBlocking { withTimeoutOrNull(15_000) { seg.done.await() } } == true
            if (ok && seg.file.exists()) {
                return newFixedLengthResponse(
                    Response.Status.OK, seg.contentType, FileInputStream(seg.file), seg.file.length()
                )
            }
            val resp = client.newCall(request(e, seg.url)).execute()
            if (!resp.isSuccessful) {
                resp.close()
                return newFixedLengthResponse(Response.Status.lookup(resp.code) ?: Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "")
            }
            val len = resp.body.contentLength()
            val type = resp.header("Content-Type") ?: "video/mp2t"
            return if (len >= 0) newFixedLengthResponse(Response.Status.OK, type, resp.body.byteStream(), len)
            else newChunkedResponse(Response.Status.OK, type, resp.body.byteStream())
        }

        private fun serveFile(e: Entry, rangeHeader: String?): Response {
            val head = e.headFile ?: return notFound()
            val total = e.totalLength
            val range = rangeHeader?.removePrefix("bytes=")?.substringBefore(',')?.split('-')
            val first = range?.getOrNull(0)?.trim()?.toLongOrNull()
            val second = range?.getOrNull(1)?.trim()?.toLongOrNull()
            // "bytes=-N" asks for the last N bytes
            val start = first ?: second?.let { (total - it).coerceAtLeast(0L) } ?: 0L
            val end = if (first == null) total - 1 else second?.coerceAtMost(total - 1) ?: (total - 1)
            if (start >= total || end < start) {
                return newFixedLengthResponse(Response.Status.RANGE_NOT_SATISFIABLE, MIME_PLAINTEXT, "")
                    .apply { addHeader("Content-Range", "bytes */$total") }
            }
            val stream = HeadThenSourceStream(e, head, start, end)
            return newFixedLengthResponse(Response.Status.PARTIAL_CONTENT, e.contentType, stream, end - start + 1)
                .apply {
                    addHeader("Accept-Ranges", "bytes")
                    addHeader("Content-Range", "bytes $start-$end/$total")
                }
        }

        private fun notFound() = newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "")
    }

    /** Reads bytes [start, end] from the cached head, then from the source for whatever is past it. */
    private class HeadThenSourceStream(
        private val e: Entry,
        head: File,
        start: Long,
        private val end: Long,
    ) : InputStream() {
        private var pos = start
        private var headStream: InputStream? =
            if (start < e.headLength) FileInputStream(head).also { it.skip(start) } else null
        private var source: InputStream? = null
        private var sourceResponse: okhttp3.Response? = null

        override fun read(): Int {
            val b = ByteArray(1)
            return if (read(b, 0, 1) <= 0) -1 else b[0].toInt() and 0xff
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (pos > end) return -1
            val max = minOf(len.toLong(), end - pos + 1).toInt()
            headStream?.let { hs ->
                if (pos < e.headLength) {
                    val n = hs.read(b, off, minOf(max.toLong(), e.headLength - pos).toInt())
                    if (n > 0) {
                        pos += n
                        return n
                    }
                }
                hs.close()
                headStream = null
            }
            val src = source ?: openSource()
            val n = src.read(b, off, max)
            if (n > 0) pos += n
            return n
        }

        private fun openSource(): InputStream {
            val resp = client.newCall(request(e, e.url, "bytes=$pos-$end")).execute()
            if (resp.code != 206) {
                resp.close()
                throw java.io.IOException("source refused range $pos-$end (${resp.code})")
            }
            sourceResponse = resp
            return resp.body.byteStream().also { source = it }
        }

        override fun close() {
            try { headStream?.close() } catch (_: Exception) {}
            try { sourceResponse?.close() } catch (_: Exception) {}
        }
    }

    private val BANDWIDTH = Regex("""BANDWIDTH=(\d+)""")
    private val ATTR_URI = Regex("""URI="([^"]+)"""")
}
