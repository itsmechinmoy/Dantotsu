package ani.dantotsu.media.manga.mangareader

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import ani.dantotsu.parsers.DynamicMangaParser
import ani.dantotsu.parsers.MangaImage
import ani.dantotsu.util.Logger
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.online.HttpSource
import `is`.xyz.mpv.MPV
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Plays background music attached to manga pages (`Page.musicKey` / `HttpSource.musicRequest`)
 * using headless `libmpv` backed by [ReaderMusicHttpServer] so extension auth headers,
 * SAF URIs, and CBZ streams all work without adding ExoPlayer.
 */
class ReaderMusicPlayer(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    private val server = ReaderMusicHttpServer(context, scope)
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "manga-music-mpv").apply { isDaemon = true }
    }
    private val switchMutex = Mutex()
    private val released = AtomicBoolean(false)

    @Volatile
    private var mpv: MPV? = null
    @Volatile
    private var currentVolume = 0.0

    private var selectedChapterId: String = ""
    private var selectedSource: HttpSource? = null
    private var selectedPages: List<MangaImage> = emptyList()
    private var selectedIndex: Int = -1
    private var currentTrackId: String? = null
    private var loadJob: Job? = null
    private var fadeJob: Job? = null
    private var paused = false

    private var focusRequest: AudioFocusRequest? = null
    @Suppress("DEPRECATION")
    private val focusListener = AudioManager.OnAudioFocusChangeListener { focus ->
        when (focus) {
            AudioManager.AUDIOFOCUS_LOSS -> pause()
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> runMpv { setPropertyBoolean("pause", true) }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> runMpv { setPropertyDouble("volume", 30.0) }
            AudioManager.AUDIOFOCUS_GAIN -> if (!paused && currentTrackId != null) {
                runMpv {
                    setPropertyDouble("volume", 100.0)
                    setPropertyBoolean("pause", false)
                }
            }
        }
    }

    var enabled = true
        set(value) {
            field = value
            if (value) {
                val pages = selectedPages
                val idx = selectedIndex
                if (idx in pages.indices) {
                    onPageSelected(selectedChapterId, selectedSource, pages, idx)
                }
            } else {
                stop()
            }
        }

    fun onPageSelected(
        chapterId: String,
        source: HttpSource?,
        pages: List<MangaImage>,
        pageIndex: Int,
    ) {
        if (released.get()) return
        selectedChapterId = chapterId
        selectedSource = source
        selectedPages = pages
        selectedIndex = pageIndex
        if (!enabled) return

        val page = pages.getOrNull(pageIndex)?.page
        val track = page?.musicKey?.takeIf { it.isNotBlank() }
        if (source != null) prefetchNextTracks(source, pages, pageIndex, track)

        val trackId = track?.let { if (isLocalUri(it)) "$chapterId/$it" else it }
        if (trackId == currentTrackId) return
        currentTrackId = trackId

        loadJob?.cancel()
        if (track == null || page == null) {
            fadeOutAndStop()
            return
        }

        val resolvedId = trackId ?: return
        scheduleTrackTransition(resolvedId, source, page, track)
    }

    private fun scheduleTrackTransition(
        resolvedId: String,
        source: HttpSource?,
        page: eu.kanade.tachiyomi.source.model.Page,
        track: String,
    ) {
        loadJob = scope.launch {
            switchMutex.withLock {
                if (released.get() || currentTrackId != resolvedId) return@withLock
                if (source != null && !isLocalUri(track)) {
                    server.prefetch(resolvedId, source, page)
                }
                val streamUrl = server.register(resolvedId, source, page, track)
                fadeOutJob().join()
                if (released.get() || currentTrackId != resolvedId) return@withLock
                val activeMpv = ensureMpv() ?: return@withLock
                requestFocusIfNeeded()
                executor.execute {
                    if (released.get()) return@execute
                    runCatching {
                        activeMpv.setPropertyDouble("volume", 0.0)
                        currentVolume = 0.0
                        activeMpv.command("loadfile", streamUrl, "replace")
                        activeMpv.setPropertyBoolean("pause", paused)
                    }.onFailure { Logger.log("ReaderMusicPlayer load failed: ${it.message}") }
                }
                if (!paused) fadeTo(100.0)
            }
        }
    }

    fun onTransitionSelected() {
        selectedIndex = -1
        stop()
    }

    fun pause() {
        paused = true
        abandonFocus()
        runMpv { setPropertyBoolean("pause", true) }
    }

    fun resume() {
        paused = false
        if (enabled && currentTrackId != null) {
            requestFocusIfNeeded()
            runMpv {
                setPropertyBoolean("pause", false)
                setPropertyDouble("volume", 100.0)
            }
            currentVolume = 100.0
        }
    }

    fun release() {
        if (!released.compareAndSet(false, true)) return
        loadJob?.cancel()
        fadeJob?.cancel()
        abandonFocus()
        server.clearAll()
        try { server.stop() } catch (_: Throwable) {}
        executor.execute {
            try { mpv?.close() } catch (_: Throwable) {}
            mpv = null
        }
        executor.shutdown()
    }

    private fun stop() {
        currentTrackId = null
        loadJob?.cancel()
        fadeOutAndStop()
    }

    private fun prefetchNextTracks(
        source: HttpSource,
        pages: List<MangaImage>,
        pageIndex: Int,
        currentKey: String?,
    ) {
        val next = pages.drop(pageIndex + 1)
            .take(PREFETCH_PAGES)
            .mapNotNull { it.page }
            .firstOrNull { !it.musicKey.isNullOrBlank() && it.musicKey != currentKey }
            ?: return
        val key = next.musicKey!!
        if (!isLocalUri(key)) {
            server.prefetch(key, source, next)
        }
    }

    private fun ensureMpv(): MPV? {
        mpv?.let { return it }
        if (released.get()) return null
        return runCatching {
            MPV(context) { m ->
                m.setOptionString("vo", "null")
                m.setOptionString("vid", "no")
                m.setOptionString("ao", "audiotrack,opensles")
                m.setOptionString("idle", "yes")
                m.setOptionString("keep-open", "yes")
                m.setOptionString("loop-file", "inf")
                m.setOptionString("ytdl", "no")
                m.setOptionString("tls-verify", "no")
                m.setOptionString("volume", "0")
            }.also { mpv = it }
        }.onFailure {
            Logger.log("ReaderMusicPlayer init failed: ${it.message}")
        }.getOrNull()
    }

    private fun fadeOutAndStop() {
        fadeOutJob().invokeOnCompletion { err ->
            if (err == null && !released.get()) {
                abandonFocus()
                runMpv { command("stop") }
            }
        }
    }

    private fun fadeOutJob(): Job {
        if (mpv == null || currentVolume <= 0.0) {
            fadeJob?.cancel()
            return Job().apply { complete() }
        }
        return fadeTo(0.0)
    }

    private fun fadeTo(target: Double): Job {
        fadeJob?.cancel()
        return scope.launch {
            if (mpv == null || released.get()) return@launch
            val start = currentVolume
            for (step in 1..FADE_STEPS) {
                if (released.get()) return@launch
                val vol = start + (target - start) * step / FADE_STEPS
                currentVolume = vol
                runMpv { setPropertyDouble("volume", vol) }
                delay(FADE_MS / FADE_STEPS)
            }
        }.also { fadeJob = it }
    }

    private fun runMpv(block: MPV.() -> Unit) {
        if (released.get()) return
        val active = mpv ?: return
        try {
            executor.execute {
                if (!released.get()) {
                    try { active.block() } catch (_: Throwable) {}
                }
            }
        } catch (_: Throwable) {}
    }

    private fun requestFocusIfNeeded() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setOnAudioFocusChangeListener(focusListener)
                .build()
                .also { focusRequest = it }
            am.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        }
    }

    private fun abandonFocus() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { am.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            am.abandonAudioFocus(focusListener)
        }
    }

    private fun isLocalUri(uri: String): Boolean =
        uri.startsWith("file:", ignoreCase = true) || uri.startsWith("content:", ignoreCase = true)

    companion object {
        private const val PREFETCH_PAGES = 3
        private const val FADE_STEPS = 10
        private const val FADE_MS = 400L

        fun sourceFromParser(parser: Any?): HttpSource? {
            val dynamic = parser as? DynamicMangaParser ?: return null
            return (dynamic.extension.sources.getOrNull(dynamic.sourceLanguage)
                ?: dynamic.extension.sources.firstOrNull()) as? HttpSource
        }
    }
}
