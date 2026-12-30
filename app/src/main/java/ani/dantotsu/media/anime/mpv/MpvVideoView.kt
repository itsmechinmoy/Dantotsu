package ani.dantotsu.media.anime.mpv

import android.content.Context
import android.graphics.Color
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import ani.dantotsu.R
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.Logger
import `is`.xyz.mpv.KeyMapping
import `is`.xyz.mpv.MPV
import `is`.xyz.mpv.MPVNode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Native SurfaceView-backed MPV player wrapping `io.github.animiruorg:mpv-android-lib`.
 * Exposes reactive flows for position, duration, buffering, playback state, and tracks.
 */
class MpvVideoView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : SurfaceView(context, attrs), SurfaceHolder.Callback {

    private var mpv: MPV? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _currentPosition = MutableStateFlow(0L)
    val currentPosition: StateFlow<Long> = _currentPosition.asStateFlow()

    private val _duration = MutableStateFlow(0L)
    val duration: StateFlow<Long> = _duration.asStateFlow()

    private val _bufferedPosition = MutableStateFlow(0L)
    val bufferedPosition: StateFlow<Long> = _bufferedPosition.asStateFlow()

    private val _playbackState = MutableStateFlow(PlaybackState.IDLE)
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    private val _audioTracks = MutableStateFlow<List<AudioTrack>>(emptyList())
    val audioTracks: StateFlow<List<AudioTrack>> = _audioTracks.asStateFlow()

    private val _subtitleTracks = MutableStateFlow<List<SubtitleTrack>>(emptyList())
    val subtitleTracks: StateFlow<List<SubtitleTrack>> = _subtitleTracks.asStateFlow()

    private val _videoTracks = MutableStateFlow<List<VideoTrack>>(emptyList())
    val videoTracks: StateFlow<List<VideoTrack>> = _videoTracks.asStateFlow()

    private val _currentAudioTrack = MutableStateFlow<AudioTrack?>(null)
    val currentAudioTrack: StateFlow<AudioTrack?> = _currentAudioTrack.asStateFlow()

    private val _currentSubtitleTrack = MutableStateFlow<SubtitleTrack?>(null)
    val currentSubtitleTrack: StateFlow<SubtitleTrack?> = _currentSubtitleTrack.asStateFlow()

    private val _currentVideoTrack = MutableStateFlow<VideoTrack?>(null)
    val currentVideoTrack: StateFlow<VideoTrack?> = _currentVideoTrack.asStateFlow()

    private val _videoScaleMode = MutableStateFlow(VideoScaleMode.FIT)
    val videoScaleMode: StateFlow<VideoScaleMode> = _videoScaleMode.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private val _chapters = MutableStateFlow<List<MpvChapter>>(emptyList())
    val chapters: StateFlow<List<MpvChapter>> = _chapters.asStateFlow()

    private val _currentChapterIndex = MutableStateFlow(-1)
    val currentChapterIndex: StateFlow<Int> = _currentChapterIndex.asStateFlow()

    var onError: ((String) -> Unit)? = null
    var onEnded: (() -> Unit)? = null
    var onFileLoaded: (() -> Unit)? = null
    var onSeekCompleted: (() -> Unit)? = null
    var onLuaEvent: ((property: String, value: String) -> Unit)? = null

    var isInitialized = false
        private set
    var surfaceReady = false
        private set
    var playWhenReady = true
        private set

    private var isFileLoaded = false
    private var initialBufferingDone = false
    private var waitingForPlaybackStart = false
    private var wasSeeking = false
    private var eofNotified = false
    private var userDisabledAudio = false

    /** Where the audio track the user picks is remembered, so the next episode starts with it too. */
    var audioPreferenceKey: String? = null
    private var preferredAudioApplied = false
    private var pendingMediaState: PendingMediaState? = null
    private var lastGoodPositionMs = 0L
    private var wasBackgrounded = false
    private var isInPipMode = false
    private var httpError: String? = null
    @Volatile
    private var activeContentPfd: android.os.ParcelFileDescriptor? = null
    private val isShutdown = AtomicBoolean(false)
    private val startPlaybackFallbackRunnable = Runnable { completePlaybackStart(force = true) }
    private val seekCompletedFallbackRunnable = Runnable {
        if (isFileLoaded && !isShutdown.get()) {
            onSeekCompleted?.invoke()
        }
    }

    // mpv_get_property blocks while the core is busy (e.g. opening a network stream), which froze
    // the UI thread right after picking a server. Values pushed by the observer are cached here.
    private val propCache = java.util.concurrent.ConcurrentHashMap<String, Any>()

    // loadfile, option writes and sub-add/audio-add wait on the mpv core (and on HTTP fetches), so
    // they must not run on the UI thread. One ordered worker keeps their sequence intact.
    private val mpvWorker = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "mpv-load").apply { isDaemon = true }
    }
    private val loadGeneration = java.util.concurrent.atomic.AtomicInteger(0)

    private fun runOnMpvWorker(m: MPV, generation: Int, block: () -> Unit) {
        mpvWorker.execute {
            if (generation != loadGeneration.get() || isShutdown.get() || mpv !== m) return@execute
            runCatching(block).onFailure { Logger.log(it) }
        }
    }

    private fun cachedFlag(name: String, default: Boolean): Boolean =
        propCache[name] as? Boolean ?: default

    private fun cachedDouble(name: String): Double? = propCache[name] as? Double

    private fun hasVideoFrame(): Boolean {
        if (_videoTracks.value.isEmpty()) return true
        val width = _currentVideoTrack.value?.width ?: cachedDouble("video-params/w")?.toInt() ?: 0
        return cachedFlag("vo-configured", false) && width > 0
    }

    private val eventObserver = object : MPV.EventObserver {
        override fun eventProperty(property: String) {
            // Property became unavailable (e.g. time-pos between files).
            propCache.remove(property)
            mainHandler.post { handlePropertyChange(property) }
        }
        override fun eventProperty(property: String, value: Long) = mainHandler.post { handlePropertyChange(property) }.let {}
        override fun eventProperty(property: String, value: Boolean) {
            propCache[property] = value
            mainHandler.post { handlePropertyChange(property) }
        }
        override fun eventProperty(property: String, value: String) {
            mainHandler.post {
                if (property.startsWith("user-data/aniyomi/") || property.startsWith("user-data/dantotsu/")) {
                    onLuaEvent?.invoke(property, value)
                } else {
                    handlePropertyChange(property)
                }
            }
        }
        override fun eventProperty(property: String, value: Double) {
            propCache[property] = value
            mainHandler.post { handlePropertyChange(property) }
        }
        override fun eventProperty(property: String, value: MPVNode) = mainHandler.post { handlePropertyChange(property) }.let {}
        override fun event(eventId: Int, data: MPVNode) {
            mainHandler.post { handleEvent(eventId, data) }
        }
    }

    private val logObserver = object : MPV.LogObserver {
        override fun logMessage(prefix: String, level: Int, text: String) {
            if (text.contains("HTTP error", ignoreCase = true)) {
                httpError = text.removePrefix("http: ").trim()
            }
            if (level <= MPV.mpvLogLevel.MPV_LOG_LEVEL_WARN) {
                Logger.log("MPV/$prefix: $text")
            }
        }
    }

    init {
        holder.addCallback(this)
    }

    private fun copyAssetIfNeeded(assetPath: String, destFile: File) {
        runCatching {
            val bytes = context.assets.open(assetPath).use { it.readBytes() }
            if (!destFile.exists() || destFile.length() != bytes.size.toLong()) {
                destFile.parentFile?.mkdirs()
                destFile.writeBytes(bytes)
            }
        }
    }

    private fun prepareMpvDirs(): Triple<String, String, Set<String>> {
        val configDir = File(context.filesDir, "mpv_config").apply { mkdirs() }
        val fontsDir = File(configDir, "fonts").apply { mkdirs() }
        val scriptsDir = File(configDir, "scripts").apply { mkdirs() }
        val cacheDir = context.cacheDir.absolutePath

        val mpvConf = PrefManager.getVal<String>(PrefName.MpvConf)
        File(configDir, "mpv.conf").writeText(mpvConf)
        File(configDir, "input.conf").writeText(PrefManager.getVal<String>(PrefName.MpvInput))

        val optionNameRegex = Regex("""^(?:--)?([\w-]+)(?:=|$)""", RegexOption.MULTILINE)
        val overriddenOptions = optionNameRegex.findAll(mpvConf)
            .map { it.groupValues[1].removePrefix("no-") }
            .toSet()

        copyAssetIfNeeded("cacert.pem", File(configDir, "cacert.pem"))
        copyAssetIfNeeded("aniyomi.lua", File(scriptsDir, "aniyomi.lua"))
        File(scriptsDir, "dantotsu.lua").writeText("return require 'aniyomi'\n")

        val userScripts = runCatching { PrefManager.getVal<Set<String>>(PrefName.MpvUserScripts) }.getOrNull().orEmpty()
        userScripts.forEachIndexed { idx, entry ->
            runCatching {
                val trimmed = entry.trim()
                if (trimmed.startsWith("content://")) {
                    val uri = android.net.Uri.parse(trimmed)
                    val outScript = File(scriptsDir, "user_script_$idx.lua")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        outScript.outputStream().use { input.copyTo(it) }
                    }
                } else if (trimmed.isNotBlank()) {
                    val srcFile = File(trimmed)
                    if (srcFile.isFile && srcFile.canRead()) {
                        srcFile.copyTo(File(scriptsDir, srcFile.name), overwrite = true)
                    }
                }
            }
        }

        val fontResources = mapOf(
            "poppins_semi_bold.ttf" to R.font.poppins_semi_bold,
            "poppins_bold.ttf" to R.font.poppins_bold,
            "poppins.ttf" to R.font.poppins,
            "poppins_thin.ttf" to R.font.poppins_thin,
            "century_gothic_regular.ttf" to R.font.century_gothic_regular,
            "levenim_mt_bold.ttf" to R.font.levenim_mt_bold,
            "blocky.ttf" to R.font.blocky,
        )
        fontResources.forEach { (filename, resId) ->
            val outFile = File(fontsDir, filename)
            if (!outFile.exists()) {
                runCatching {
                    context.resources.openRawResource(resId).use { input ->
                        outFile.outputStream().use { input.copyTo(it) }
                    }
                }
            }
        }
        return Triple(configDir.absolutePath, cacheDir, overriddenOptions)
    }

    fun ensureInitialized() {
        if (isInitialized && !isShutdown.get()) return
        if (isShutdown.get()) {
            releaseInternal()
            isShutdown.set(false)
        }

        val (configDir, cacheDir, overriddenOptions) = prepareMpvDirs()
        val vo = if (PrefManager.getVal(PrefName.MpvGpuNext)) "gpu-next" else "gpu"

        val instance = MPV(context) { m ->
            fun setSafe(name: String, value: String) {
                if (name !in overriddenOptions) {
                    m.setOptionString(name, value)
                }
            }

            m.setOptionString("config", "yes")
            m.setOptionString("config-dir", configDir)
            m.setOptionString("gpu-shader-cache-dir", cacheDir)
            m.setOptionString("icc-cache-dir", cacheDir)
            m.setOptionString("vo", vo)
            setSafe("profile", "fast")
            m.setOptionString("idle", "yes")
            m.setOptionString("keep-open", "yes")
            m.setOptionString("ytdl", "no")
            m.setOptionString("input-default-bindings", "yes")

            val caFile = File(configDir, "cacert.pem")
            if (caFile.exists()) {
                setSafe("tls-verify", "yes")
                setSafe("tls-ca-file", caFile.absolutePath)
            } else {
                setSafe("tls-verify", "no")
            }

            val hwdec = PrefManager.getVal<String>(PrefName.MpvHwDec).ifBlank { "mediacodec,mediacodec-copy" }
            setSafe("hwdec", hwdec)
            setSafe("vd-lavc-film-grain", "cpu")

            applyDecoderInitOptions(::setSafe)
            applyAudioInitOptions(::setSafe)
            applyCacheInitOptions(::setSafe)
            applySubtitleInitOptions(::setSafe, configDir)

            setSafe("network-timeout", "15")
            setSafe("stream-lavf-o", "reconnect=1,reconnect_streamed=1,reconnect_delay_max=5")

            val screenshotDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES).apply { mkdirs() }
            m.setOptionString("screenshot-directory", screenshotDir.absolutePath)
        }

        mpv = instance
        ExtensionStreamHttpServer.applyToMpv()
        instance.addObserver(eventObserver)
        instance.addLogObserver(logObserver)
        observeProperties(instance)
        isInitialized = true
        val currentSurface = holder.surface
        if (currentSurface != null && currentSurface.isValid) {
            surfaceReady = true
            instance.attachSurface(currentSurface)
            instance.setOptionString("force-window", "yes")
            instance.setPropertyString("vo", vo)
            instance.setOptionString("vid", "auto")
        }
    }

    private fun applyDecoderInitOptions(setSafe: (String, String) -> Unit) {
        val vfFilters = mutableListOf<String>()
        if (PrefManager.getVal(PrefName.MpvYuv420p)) vfFilters += "format=yuv420p"
        when (PrefManager.getVal<Int>(PrefName.MpvDebanding)) {
            1 -> vfFilters += "gradfun=radius=12"
            2 -> setSafe("deband", "yes")
        }
        if (vfFilters.isNotEmpty()) {
            setSafe("vf", vfFilters.joinToString(","))
        }
        setSafe("brightness", PrefManager.getVal<Int>(PrefName.MpvBrightness).toString())
        setSafe("contrast", PrefManager.getVal<Int>(PrefName.MpvContrast).toString())
        setSafe("saturation", PrefManager.getVal<Int>(PrefName.MpvSaturation).toString())
        setSafe("gamma", PrefManager.getVal<Int>(PrefName.MpvGamma).toString())
        setSafe("hue", PrefManager.getVal<Int>(PrefName.MpvHue).toString())
    }

    private fun applyAudioInitOptions(setSafe: (String, String) -> Unit) {
        setSafe("alang", "jpn,ja,eng,en")
        setSafe("audio-channels", PrefManager.getVal<String>(PrefName.MpvAudioChannels).ifBlank { "auto-safe" })
        setSafe("audio-pitch-correction", if (PrefManager.getVal(PrefName.MpvAudioPitchCorrection)) "yes" else "no")
        setSafe("audio-delay", (PrefManager.getVal<Int>(PrefName.MpvAudioDelay) / 1000.0).toString())
        val volMax = PrefManager.getVal<Int>(PrefName.MpvVolumeBoostCap).coerceIn(100, 200)
        setSafe("volume-max", volMax.toString())
        setSafe("volume", "100")
    }

    private fun applyCacheInitOptions(setSafe: (String, String) -> Unit) {
        val bufferSecs = PrefManager.getVal<Int>(PrefName.PlayerBufferSize).coerceIn(10, 240)
        setSafe("demuxer-thread", "yes")
        setSafe("demuxer-readahead-secs", bufferSecs.toString())
        setSafe("cache", "yes")
        setSafe("cache-pause", "yes")
        val defaultMb = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) 64 else 32
        val cacheMb = PrefManager.getVal<Int>(PrefName.MpvDemuxerCacheMb).coerceIn(16, 256).takeIf { it > 0 } ?: defaultMb
        val cacheBytes = cacheMb.toLong() * 1024L * 1024L
        setSafe("demuxer-max-bytes", cacheBytes.toString())
        setSafe("demuxer-max-back-bytes", cacheBytes.toString())
    }

    private fun applySubtitleInitOptions(setSafe: (String, String) -> Unit, configDir: String) {
        val enabled = PrefManager.getVal<Boolean>(PrefName.Subtitles)
        setSafe("sub-visibility", if (enabled) "yes" else "no")
        applySubtitleStyleOptions(setSafe, configDir)
    }

    private fun applySubtitleStyleOptions(setOpt: (String, String) -> Unit, configDir: String) {
        setOpt("sub-fonts-dir", File(configDir, "fonts").absolutePath)
        val fontSpec = SUBTITLE_FONTS.getOrNull(PrefManager.getVal(PrefName.Font)) ?: SUBTITLE_FONTS[0]
        setOpt("sub-font", fontSpec.familyName)
        setOpt("sub-bold", if (fontSpec.isBold) "yes" else "no")

        val baseSubSize = (PrefManager.getVal<Int>(PrefName.FontSize).coerceIn(10, 80) * 55 + 10) / 20f
        val pipScale = if (isInPipMode) 0.55f else 1.0f
        val scaledSubFontSize = kotlin.math.round(baseSubSize * fontSpec.sizeScale * pipScale)
            .toInt()
            .coerceIn(14, 220)
        setOpt("sub-font-size", scaledSubFontSize.toString())

        setOpt("sub-ass-override", PrefManager.getVal<String>(PrefName.MpvSubAssOverride).ifBlank { "yes" })
        setOpt("sub-delay", (PrefManager.getVal<Int>(PrefName.MpvSubDelay) / 1000.0).toString())
        setOpt("sub-speed", PrefManager.getVal<Float>(PrefName.MpvSubSpeed).toString())
        setOpt("secondary-sub-delay", (PrefManager.getVal<Int>(PrefName.MpvSubSecondaryDelay) / 1000.0).toString())

        val subAlpha = PrefManager.getVal<Float>(PrefName.SubAlpha).coerceIn(0.05f, 1.0f)
        val primaryColor = PrefManager.getVal<Int>(PrefName.PrimaryColor)
        val secondaryColor = PrefManager.getVal<Int>(PrefName.SecondaryColor)
        setOpt("sub-color", intColorToMpvHex(primaryColor, subAlpha))
        applySubtitleBackgroundAndOutline(setOpt, secondaryColor, subAlpha)

        val bottomMargin = PrefManager.getVal<Float>(PrefName.SubBottomMargin).coerceIn(0f, 50f)
        val marginY = kotlin.math.round(18f + bottomMargin * 3.5f).toInt()
        setOpt("sub-margin-y", marginY.toString())
        setOpt("sub-pos", "100")
        setOpt("sub-use-margins", "yes")
    }

    private fun applySubtitleBackgroundAndOutline(
        setOpt: (String, String) -> Unit,
        secondaryColor: Int,
        subAlpha: Float
    ) {
        val subBg = PrefManager.getVal<Int>(PrefName.SubBackground)
        val subWindow = PrefManager.getVal<Int>(PrefName.SubWindow)
        val effectiveBg = if (Color.alpha(subBg) > 0) subBg else subWindow
        if (Color.alpha(effectiveBg) > 0) {
            setOpt("sub-border-style", "background-box")
            setOpt("sub-back-color", intColorToMpvHex(effectiveBg, subAlpha))
        } else {
            setOpt("sub-border-style", "outline-and-shadow")
            setOpt("sub-back-color", "0.000/0.000/0.000/0.000")
        }

        val subStroke = PrefManager.getVal<Float>(PrefName.SubStroke).coerceIn(0f, 16f)
        val secHex = intColorToMpvHex(secondaryColor, subAlpha)
        when (PrefManager.getVal<Int>(PrefName.Outline)) {
            1 -> {
                // Shine / halo effect using blurred outline
                setOpt("sub-outline-color", secHex)
                setOpt("sub-outline-size", "%.2f".format(java.util.Locale.US, kotlin.math.max(1.5f, subStroke * 0.30f)))
                setOpt("sub-shadow-color", "0.000/0.000/0.000/0.000")
                setOpt("sub-shadow-offset", "0")
                setOpt("sub-blur", "1.8")
            }
            2 -> {
                // Drop shadow using secondary color
                setOpt("sub-outline-color", secHex)
                setOpt("sub-outline-size", "0")
                setOpt("sub-shadow-color", secHex)
                setOpt("sub-shadow-offset", "%.2f".format(java.util.Locale.US, kotlin.math.max(2.0f, subStroke * 0.35f)))
                setOpt("sub-blur", "0")
            }
            3 -> {
                // None
                setOpt("sub-outline-size", "0")
                setOpt("sub-shadow-offset", "0")
                setOpt("sub-blur", "0")
            }
            else -> {
                // Standard outline
                setOpt("sub-outline-color", secHex)
                setOpt("sub-outline-size", "%.2f".format(java.util.Locale.US, subStroke * 0.25f))
                setOpt("sub-shadow-color", "0.000/0.000/0.000/0.000")
                setOpt("sub-shadow-offset", "0")
                setOpt("sub-blur", "0")
            }
        }
    }

    private fun intColorToMpvHex(color: Int, alphaMultiplier: Float = 1.0f): String {
        val a = Color.alpha(color) / 255.0 * alphaMultiplier.coerceIn(0f, 1f)
        val r = Color.red(color) / 255.0
        val g = Color.green(color) / 255.0
        val b = Color.blue(color) / 255.0
        return "%.3f/%.3f/%.3f/%.3f".format(java.util.Locale.US, r, g, b, a)
    }

    private fun observeProperties(m: MPV) {
        listOf(
            "time-pos" to MPV.mpvFormat.MPV_FORMAT_DOUBLE,
            "duration" to MPV.mpvFormat.MPV_FORMAT_DOUBLE,
            "pause" to MPV.mpvFormat.MPV_FORMAT_FLAG,
            "speed" to MPV.mpvFormat.MPV_FORMAT_DOUBLE,
            "track-list" to MPV.mpvFormat.MPV_FORMAT_NODE,
            "sid" to MPV.mpvFormat.MPV_FORMAT_STRING,
            "aid" to MPV.mpvFormat.MPV_FORMAT_STRING,
            "vid" to MPV.mpvFormat.MPV_FORMAT_STRING,
            "eof-reached" to MPV.mpvFormat.MPV_FORMAT_FLAG,
            "demuxer-cache-duration" to MPV.mpvFormat.MPV_FORMAT_DOUBLE,
            "paused-for-cache" to MPV.mpvFormat.MPV_FORMAT_FLAG,
            "seeking" to MPV.mpvFormat.MPV_FORMAT_FLAG,
            "core-idle" to MPV.mpvFormat.MPV_FORMAT_FLAG,
            "vo-configured" to MPV.mpvFormat.MPV_FORMAT_FLAG,
            "video-params/w" to MPV.mpvFormat.MPV_FORMAT_DOUBLE,
            "chapter-list" to MPV.mpvFormat.MPV_FORMAT_NODE,
            "chapter" to MPV.mpvFormat.MPV_FORMAT_INT64,
        ).forEach { (prop, format) ->
            m.observeProperty(prop, format)
        }
        val luaActions = listOf(
            "show_text", "toggle_ui", "show_panel", "software_keyboard",
            "set_button_title", "reset_button_title", "toggle_button",
            "switch_episode", "pause", "seek_by", "seek_to",
            "seek_by_with_text", "seek_to_with_text", "launch_int_picker", "show_seek_text"
        )
        listOf("user-data/aniyomi", "user-data/dantotsu").forEach { ns ->
            luaActions.forEach { action ->
                m.observeProperty("$ns/$action", MPV.mpvFormat.MPV_FORMAT_STRING)
            }
        }
    }

    private fun handleEvent(eventId: Int, data: MPVNode) {
        val m = mpv ?: return
        if (isShutdown.get()) return
        when (eventId) {
            MPV.mpvEvent.MPV_EVENT_FILE_LOADED -> {
                isFileLoaded = true
                initialBufferingDone = false
                httpError = null
                pendingMediaState?.let { pending ->
                    pendingMediaState = null
                    runOnMpvWorker(m, loadGeneration.get()) {
                        m.command("set", "start", "none")
                        attachPendingExternalTracks(m, pending)
                    }
                }
                refreshTracks()
                refreshChapters()
                forceUpdateDurationAndPosition()
                refreshPlayerState()
                val statsPage = PrefManager.getVal<Int>(PrefName.MpvStatsPage)
                if (statsPage in 1..3) {
                    m.command("script-binding", "stats/display-stats-toggle")
                    m.command("script-binding", "stats/display-page-$statsPage")
                }
                onFileLoaded?.invoke()
                if (waitingForPlaybackStart) {
                    mainHandler.removeCallbacks(startPlaybackFallbackRunnable)
                    mainHandler.postDelayed(startPlaybackFallbackRunnable, 400L)
                    maybeCompletePlaybackStart()
                }
            }
            MPV.mpvEvent.MPV_EVENT_END_FILE -> {
                val errorMsg = data.asMap()?.get("file_error")?.asString()
                if (!errorMsg.isNullOrBlank()) {
                    val detail = listOfNotNull(errorMsg, httpError).joinToString(": ")
                    httpError = null
                    isFileLoaded = false
                    _playbackState.value = PlaybackState.IDLE
                    _isPlaying.value = false
                    onError?.invoke(detail)
                    return
                }
                // "stop" means the file was replaced by another load, which also reaches here when
                // an episode is loaded twice in a row. Only "eof" means it was watched to the end.
                val reason = data.asMap()?.get("reason")?.asString()
                if (reason != null && reason != "eof") return
                if (pendingMediaState != null || !isFileLoaded || wasBackgrounded) return
                if (_duration.value > 0L) {
                    _playbackState.value = PlaybackState.ENDED
                    _isPlaying.value = false
                    onEnded?.invoke()
                }
            }
            MPV.mpvEvent.MPV_EVENT_SHUTDOWN -> {
                isFileLoaded = false
                _playbackState.value = PlaybackState.IDLE
                _isPlaying.value = false
                isShutdown.set(true)
            }
        }
    }

    private fun formatHttpHeaders(headers: Map<String, String>): String {
        if (headers.isEmpty()) return ""
        val deduped = linkedMapOf<String, String>()
        headers.forEach { (rawKey, rawVal) ->
            val key = rawKey.replace("\r", "").replace("\n", "").trim()
            val value = rawVal.replace("\r", "").replace("\n", "").trim()
            if (key.isBlank()) return@forEach
            deduped.keys.removeAll { it.equals(key, ignoreCase = true) }
            deduped[key] = value
        }
        return deduped.entries.joinToString(",") { (key, value) ->
            "$key: ${value.replace(",", "\\,")}"
        }
    }

    private fun applyHttpHeaders(m: MPV, url: String, headers: Map<String, String>) {
        val headerStr = if (headers.isNotEmpty() && url.startsWith("http", ignoreCase = true)) {
            formatHttpHeaders(headers)
        } else {
            ""
        }
        m.setOptionString("http-header-fields", headerStr)
        m.setPropertyString("http-header-fields", headerStr)
    }

    private fun attachPendingExternalTracks(m: MPV, state: PendingMediaState) {
        val currentAid = m.getPropertyString("aid")?.toIntOrNull() ?: 0
        state.audioTracks.distinctBy { it.url }.forEachIndexed { idx, audio ->
            if (audio.headers.isNotEmpty()) {
                applyHttpHeaders(m, audio.url, audio.headers)
            }
            val flag = if (idx == 0 && currentAid <= 0 && !userDisabledAudio) "select" else "auto"
            val title = audio.label?.takeIf { it.isNotBlank() } ?: "Audio ${idx + 1}"
            val cmd = mutableListOf("audio-add", audio.url, flag, title)
            if (!audio.language.isNullOrBlank()) cmd.add(audio.language)
            m.command(*cmd.toTypedArray())
        }
        // "auto" adds the track without selecting it; PlayerSubtitleManager picks the track by id once it is listed.
        // "cached" would select every file as it is added, turning a saved "Subtitles Off" back on.
        state.subtitles.distinctBy { it.url }.forEachIndexed { idx, sub ->
            if (sub.headers.isNotEmpty()) {
                applyHttpHeaders(m, sub.url, sub.headers)
            }
            val title = sub.label?.takeIf { it.isNotBlank() } ?: sub.language ?: "Subtitle ${idx + 1}"
            val cmd = mutableListOf("sub-add", sub.url, "auto", title)
            if (!sub.language.isNullOrBlank()) cmd.add(sub.language)
            m.command(*cmd.toTypedArray())
        }
    }

    private fun handlePropertyChange(property: String) {
        val m = mpv ?: return
        if (isShutdown.get()) return
        when (property) {
            "time-pos" -> {
                val pos = ((cachedDouble("time-pos") ?: 0.0) * 1000.0).toLong()
                _currentPosition.value = pos.coerceAtLeast(0L)
                val cacheMs = ((cachedDouble("demuxer-cache-duration") ?: 0.0) * 1000.0).toLong()
                _bufferedPosition.value = (_currentPosition.value + cacheMs).coerceAtLeast(_currentPosition.value)
                if (waitingForPlaybackStart) maybeCompletePlaybackStart()
            }
            "duration" -> {
                _duration.value = ((cachedDouble("duration") ?: 0.0) * 1000.0).toLong().coerceAtLeast(0L)
                if (waitingForPlaybackStart) maybeCompletePlaybackStart()
            }
            "speed" -> _playbackSpeed.value = (m.getPropertyDouble("speed") ?: 1.0).toFloat()
            "track-list" -> {
                refreshTracks()
                if (waitingForPlaybackStart) maybeCompletePlaybackStart()
            }
            "chapter-list" -> refreshChapters()
            "chapter" -> _currentChapterIndex.value = m.getPropertyInt("chapter") ?: -1
            "vid" -> {
                val vid = m.getPropertyString("vid")?.toIntOrNull() ?: 0
                _currentVideoTrack.value = _videoTracks.value.firstOrNull { it.id == vid }
                if (waitingForPlaybackStart) maybeCompletePlaybackStart()
            }
            "aid" -> {
                val aid = m.getPropertyString("aid")?.toIntOrNull() ?: 0
                _currentAudioTrack.value = _audioTracks.value.firstOrNull { it.id == aid }
            }
            "sid" -> {
                val sid = m.getPropertyString("sid")?.toIntOrNull() ?: -1
                _currentSubtitleTrack.value = _subtitleTracks.value.firstOrNull { it.id == sid }
            }
            "vo-configured", "video-params/w" -> {
                if (waitingForPlaybackStart) maybeCompletePlaybackStart()
            }
            "demuxer-cache-duration" -> {
                val cacheMs = ((cachedDouble("demuxer-cache-duration") ?: 0.0) * 1000.0).toLong()
                _bufferedPosition.value = (_currentPosition.value + cacheMs).coerceAtLeast(_currentPosition.value)
                refreshPlayerState()
                if (waitingForPlaybackStart) maybeCompletePlaybackStart()
            }
            "pause", "paused-for-cache", "core-idle", "seeking", "eof-reached" -> {
                refreshPlayerState()
                if (waitingForPlaybackStart) maybeCompletePlaybackStart()
            }
        }
    }

    private fun forceUpdateDurationAndPosition() {
        val m = mpv ?: return
        val dur = ((m.getPropertyDouble("duration") ?: 0.0) * 1000.0).toLong()
        if (dur > 0L) _duration.value = dur
        val pos = ((m.getPropertyDouble("time-pos") ?: 0.0) * 1000.0).toLong()
        _currentPosition.value = pos.coerceAtLeast(0L)
    }

    private fun maybeCompletePlaybackStart() {
        if (!waitingForPlaybackStart || !isFileLoaded || !surfaceReady || wasBackgrounded || isShutdown.get()) return
        val hasDuration = _duration.value > 0L
        val isCoreIdle = cachedFlag("core-idle", true)
        val pausedForCache = cachedFlag("paused-for-cache", false)
        if (hasDuration && hasVideoFrame() && (!isCoreIdle || !pausedForCache)) {
            mainHandler.post { completePlaybackStart(force = false) }
        }
    }

    private fun completePlaybackStart(force: Boolean) {
        if (!waitingForPlaybackStart || !isFileLoaded || !surfaceReady || wasBackgrounded || isShutdown.get()) return
        if (!force) {
            if (_duration.value <= 0L || !hasVideoFrame()) return
        }
        mainHandler.removeCallbacks(startPlaybackFallbackRunnable)
        waitingForPlaybackStart = false
        forceUpdateDurationAndPosition()
        if (playWhenReady) {
            mpv?.command("set", "pause", "no")
        }
        refreshPlayerState()
    }

    private fun refreshPlayerState() {
        val m = mpv ?: return
        if (isShutdown.get()) return
        val isPaused = cachedFlag("pause", true)
        val isCoreIdle = cachedFlag("core-idle", true)
        val eof = cachedFlag("eof-reached", false)
        val seeking = cachedFlag("seeking", false)
        val pausedForCache = cachedFlag("paused-for-cache", false)
        val cacheDur = cachedDouble("demuxer-cache-duration") ?: 0.0

        val seekCompletedNow = wasSeeking && !seeking && isFileLoaded
        wasSeeking = seeking
        if (seeking) {
            mainHandler.removeCallbacks(seekCompletedFallbackRunnable)
        }

        if (!initialBufferingDone && isFileLoaded && (!isCoreIdle || cacheDur >= 1.5)) {
            initialBufferingDone = true
        }

        val state = when {
            !isFileLoaded -> when {
                pendingMediaState == null -> PlaybackState.IDLE
                playWhenReady -> PlaybackState.BUFFERING
                else -> PlaybackState.PAUSED
            }
            eof && !wasBackgrounded -> PlaybackState.ENDED
            seeking -> PlaybackState.BUFFERING
            !playWhenReady -> PlaybackState.PAUSED
            !initialBufferingDone || waitingForPlaybackStart || pausedForCache -> PlaybackState.BUFFERING
            isPaused -> PlaybackState.PAUSED
            isCoreIdle -> PlaybackState.BUFFERING
            else -> PlaybackState.PLAYING
        }
        _playbackState.value = state
        _isPlaying.value = state == PlaybackState.PLAYING
        if (seekCompletedNow) {
            mainHandler.removeCallbacks(seekCompletedFallbackRunnable)
            onSeekCompleted?.invoke()
        }
        if (state == PlaybackState.ENDED && isFileLoaded && !eofNotified && _duration.value > 0L) {
            eofNotified = true
            onEnded?.invoke()
        }
    }

    private fun refreshTracks() {
        val m = mpv ?: return
        val node = m.getPropertyNode("track-list") ?: return
        val (audio, sub, video) = TrackParser.parseTrackList(node)
        _audioTracks.value = audio
        _subtitleTracks.value = sub
        _videoTracks.value = video
        applyPreferredAudio(m, audio)
        val aid = m.getPropertyString("aid")?.toIntOrNull()
        var currentAudio = audio.firstOrNull { it.id == aid } ?: audio.firstOrNull { it.isSelected }
        if (currentAudio == null && audio.isNotEmpty() && !userDisabledAudio) {
            val fallbackAudio = audio.firstOrNull { it.isDefault } ?: audio.first()
            m.setPropertyInt("aid", fallbackAudio.id)
            currentAudio = fallbackAudio
        }
        _currentAudioTrack.value = currentAudio
        val sid = m.getPropertyString("sid")?.toIntOrNull()
        _currentSubtitleTrack.value = sub.firstOrNull { it.id == sid } ?: sub.firstOrNull { it.isSelected }
        val vid = m.getPropertyString("vid")?.toIntOrNull()
        _currentVideoTrack.value = video.firstOrNull { it.id == vid } ?: video.firstOrNull { it.isSelected }
    }

    private fun refreshChapters() {
        val m = mpv ?: return
        val node = m.getPropertyNode("chapter-list")
        _chapters.value = TrackParser.parseChapterList(node)
        _currentChapterIndex.value = m.getPropertyInt("chapter") ?: -1
    }

    fun loadMedia(
        videoUrl: String,
        headers: Map<String, String> = emptyMap(),
        startPositionMs: Long = 0L,
        audioTracks: List<ExternalAudio> = emptyList(),
        subtitles: List<ExternalSubtitle> = emptyList(),
        cencKeyHex: String? = null,
        mpvArgs: List<Pair<String, String>> = emptyList(),
        subtitlesEnabled: Boolean = PrefManager.getVal(PrefName.Subtitles),
    ) {
        val state = PendingMediaState(
            videoUrl = videoUrl,
            headers = headers,
            startPositionMs = startPositionMs,
            audioTracks = audioTracks,
            subtitles = subtitles,
            cencKeyHex = cencKeyHex,
            mpvArgs = mpvArgs,
            subtitlesEnabled = subtitlesEnabled,
        )
        pendingMediaState = state
        wasBackgrounded = false
        playWhenReady = true
        ensureInitialized()
        if (!surfaceReady) {
            _playbackState.value = PlaybackState.BUFFERING
            return
        }
        loadMediaInternal(state)
    }

    private fun loadMediaInternal(state: PendingMediaState) {
        val m = mpv ?: return
        isFileLoaded = false
        initialBufferingDone = false
        propCache.keys.removeAll(setOf("eof-reached", "vo-configured", "video-params/w", "duration", "demuxer-cache-duration", "paused-for-cache"))
        waitingForPlaybackStart = playWhenReady
        wasSeeking = false
        eofNotified = false
        userDisabledAudio = false
        preferredAudioApplied = false
        httpError = null
        mainHandler.removeCallbacks(startPlaybackFallbackRunnable)
        _playbackState.value = PlaybackState.BUFFERING
        _duration.value = 0L
        _currentPosition.value = 0L
        _bufferedPosition.value = 0L
        _audioTracks.value = emptyList()
        _subtitleTracks.value = emptyList()
        _videoTracks.value = emptyList()
        _chapters.value = emptyList()
        _currentChapterIndex.value = -1

        val generation = loadGeneration.incrementAndGet()
        runOnMpvWorker(m, generation) {
            applyHttpHeaders(m, state.videoUrl, state.headers)

            if (!state.cencKeyHex.isNullOrBlank()) {
                m.setOptionString("demuxer-lavf-o", "cenc_decryption_key=${state.cencKeyHex}")
            } else {
                m.setOptionString("demuxer-lavf-o", "")
            }

            runCatching { activeContentPfd?.close() }
            activeContentPfd = null

            val targetUrl = if (state.videoUrl.startsWith("content://")) {
                val pfd = runCatching {
                    context.contentResolver.openFileDescriptor(android.net.Uri.parse(state.videoUrl), "r")
                }.getOrNull()
                if (pfd != null) {
                    activeContentPfd = pfd
                    "fd://${pfd.fd}"
                } else {
                    state.videoUrl
                }
            } else {
                state.videoUrl
            }

            if (state.startPositionMs > 0L) {
                m.command("set", "start", (state.startPositionMs / 1000.0).toString())
            } else {
                m.command("set", "start", "none")
            }
            m.command("set", "pause", "yes")
            val mergedOpts = linkedMapOf(
                "vid" to "auto",
                "aid" to "auto",
                "sid" to if (state.subtitlesEnabled) "auto" else "no",
            )
            state.mpvArgs.forEach { (k, v) -> mergedOpts[k] = v }
            if (!state.subtitlesEnabled) {
                mergedOpts["sid"] = "no"
            }
            val videoOptions = mergedOpts.entries.joinToString(",") { (option, value) ->
                "$option=\"${value.replace("\"", "\\\"")}\""
            }
            m.command("loadfile", targetUrl, "replace", "0", videoOptions)
        }
    }

    fun play() {
        playWhenReady = true
        if (!isInitialized || isShutdown.get()) return
        if (!waitingForPlaybackStart) {
            propCache["pause"] = "no"
            mpv?.command("set", "pause", "no")
        }
        refreshPlayerState()
    }

    fun pause() {
        playWhenReady = false
        waitingForPlaybackStart = false
        mainHandler.removeCallbacks(startPlaybackFallbackRunnable)
        if (!isInitialized || isShutdown.get()) return
        propCache["pause"] = "yes"
        mpv?.command("set", "pause", "yes")
        refreshPlayerState()
    }

    fun togglePlayPause() {
        if (playWhenReady || _isPlaying.value) pause() else play()
    }

    fun seekTo(positionMs: Long) {
        if (!isInitialized || isShutdown.get()) return
        val clamped = positionMs.coerceAtLeast(0L)
        mpv?.command("seek", (clamped / 1000.0).toString(), "absolute")
        _currentPosition.value = clamped
        if (isFileLoaded) {
            mainHandler.removeCallbacks(seekCompletedFallbackRunnable)
            mainHandler.postDelayed(seekCompletedFallbackRunnable, 150L)
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        if (!isInitialized || isShutdown.get()) return
        val clamped = speed.coerceIn(0.25f, 50.0f)
        mpv?.setPropertyDouble("speed", clamped.toDouble())
        _playbackSpeed.value = clamped
    }

    /** The language (or title) of a track, without the codec details that differ between files. */
    private fun AudioTrack.label() = name.substringBefore(" (")

    /** Switches to the remembered audio once per load; external tracks can arrive after the first list. */
    private fun applyPreferredAudio(m: MPV, tracks: List<AudioTrack>) {
        if (preferredAudioApplied || userDisabledAudio) return
        val key = audioPreferenceKey ?: return
        val wanted = PrefManager.getCustomVal(key, "").takeIf { it.isNotBlank() } ?: return
        val match = tracks.firstOrNull { it.name == wanted }
            ?: tracks.firstOrNull { it.label().equals(wanted.substringBefore(" ("), ignoreCase = true) }
            ?: return
        preferredAudioApplied = true
        m.setPropertyInt("aid", match.id)
    }

    fun selectAudioTrack(trackId: Int) {
        if (!isInitialized || isShutdown.get()) return
        val m = mpv ?: return
        preferredAudioApplied = true
        val key = audioPreferenceKey
        val picked = _audioTracks.value.firstOrNull { it.id == trackId }
        if (key != null && picked != null) PrefManager.setCustomVal(key, picked.name)
        if (trackId == -1) {
            userDisabledAudio = true
            m.setPropertyString("aid", "no")
        } else {
            userDisabledAudio = false
            m.setPropertyInt("aid", trackId)
        }
    }

    fun selectSubtitleTrack(trackId: Int) {
        if (!isInitialized || isShutdown.get()) return
        val m = mpv ?: return
        if (trackId == -1) m.setPropertyString("sid", "no") else m.setPropertyInt("sid", trackId)
    }

    fun selectVideoTrack(trackId: Int) {
        if (!isInitialized || isShutdown.get()) return
        val m = mpv ?: return
        if (trackId == -1) m.setPropertyString("vid", "no") else m.setPropertyInt("vid", trackId)
    }

    fun setLuaPropertyString(property: String, value: String) {
        if (!isInitialized || isShutdown.get()) return
        mpv?.setPropertyString(property, value)
    }

    fun setLuaPropertyInt(property: String, value: Int) {
        if (!isInitialized || isShutdown.get()) return
        mpv?.setPropertyInt(property, value)
    }

    fun getLuaPropertyInt(property: String): Int? {
        if (!isInitialized || isShutdown.get()) return null
        return mpv?.getPropertyInt(property)
    }

    fun setAnimeMetadata(animeTitle: String, episodeTitle: String, episodeNumber: String, introLengthSec: Int = 0) {
        if (!isInitialized || isShutdown.get()) return
        val m = mpv ?: return
        m.setPropertyString("user-data/current-anime/anime-title", animeTitle)
        m.setPropertyString("user-data/current-anime/episode-title", episodeTitle)
        episodeNumber.toDoubleOrNull()?.let { m.setPropertyDouble("user-data/current-anime/episode-number", it) }
        m.setPropertyInt("user-data/current-anime/intro-length", introLengthSec)
    }

    fun addAndSelectExternalSubtitle(url: String, headers: Map<String, String> = emptyMap(), label: String? = null, language: String? = null) {
        if (!isInitialized || isShutdown.get()) return
        val m = mpv ?: return
        if (headers.isNotEmpty()) {
            applyHttpHeaders(m, url, headers)
        }
        val title = label?.takeIf { it.isNotBlank() } ?: language ?: "Subtitle"
        val cmd = mutableListOf("sub-add", url, "select", title)
        if (!language.isNullOrBlank()) cmd.add(language)
        m.command(*cmd.toTypedArray())
        m.setPropertyString("sub-visibility", "yes")
    }

    fun setSubDelaySeconds(seconds: Double) {
        if (!isInitialized || isShutdown.get()) return
        mpv?.setPropertyDouble("sub-delay", seconds)
    }

    fun setAudioDelaySeconds(seconds: Double) {
        if (!isInitialized || isShutdown.get()) return
        mpv?.setPropertyDouble("audio-delay", seconds)
    }

    fun setSubVisibility(visible: Boolean) {
        if (!isInitialized || isShutdown.get()) return
        mpv?.setPropertyString("sub-visibility", if (visible) "yes" else "no")
    }

    fun getVideoWidth(): Int = _currentVideoTrack.value?.width ?: (mpv?.getPropertyInt("width") ?: 0)
    fun getVideoHeight(): Int = _currentVideoTrack.value?.height ?: (mpv?.getPropertyInt("height") ?: 0)

    fun setVideoScaleMode(mode: VideoScaleMode) {
        _videoScaleMode.value = mode
        val m = mpv ?: return
        if (!isInitialized || isShutdown.get()) return
        when (mode) {
            VideoScaleMode.FIT -> {
                m.setPropertyBoolean("keepaspect", true)
                m.setPropertyString("video-unscaled", "no")
                m.setPropertyDouble("panscan", 0.0)
            }
            VideoScaleMode.STRETCH -> {
                m.setPropertyBoolean("keepaspect", false)
                m.setPropertyString("video-unscaled", "no")
                m.setPropertyDouble("panscan", 0.0)
            }
            VideoScaleMode.CROP -> {
                m.setPropertyBoolean("keepaspect", true)
                m.setPropertyString("video-unscaled", "no")
                m.setPropertyDouble("panscan", 1.0)
            }
            VideoScaleMode.ZOOM -> {
                m.setPropertyBoolean("keepaspect", true)
                m.setPropertyString("video-unscaled", "no")
                m.setPropertyDouble("panscan", 0.5)
            }
            VideoScaleMode.ORIGINAL -> {
                m.setPropertyBoolean("keepaspect", true)
                m.setPropertyString("video-unscaled", "yes")
                m.setPropertyDouble("panscan", 0.0)
            }
        }
    }

    fun setPipMode(inPip: Boolean) {
        if (isInPipMode == inPip) return
        isInPipMode = inPip
        applySubtitleStylePreferences()
    }

    fun applySubtitleStylePreferences() {
        val m = mpv ?: return
        if (!isInitialized || isShutdown.get()) return
        val configDir = File(context.filesDir, "mpv_config").absolutePath
        applySubtitleStyleOptions({ k, v -> m.setPropertyString(k, v) }, configDir)
    }

    fun applyRuntimePreferences(syncSubtitlePref: Boolean = true) {
        val m = mpv ?: return
        if (!isInitialized || isShutdown.get()) return
        val configDir = File(context.filesDir, "mpv_config").absolutePath
        applySubtitleStyleOptions({ k, v -> m.setPropertyString(k, v) }, configDir)
        if (syncSubtitlePref) {
            val enabled = PrefManager.getVal<Boolean>(PrefName.Subtitles)
            m.setPropertyString("sub-visibility", if (enabled) "yes" else "no")
            if (!enabled) {
                m.setPropertyString("sid", "no")
            } else {
                val curSid = m.getPropertyString("sid")
                if (curSid == null || curSid == "no") m.setPropertyString("sid", "auto")
            }
        }
        m.setPropertyDouble("brightness", PrefManager.getVal<Int>(PrefName.MpvBrightness).toDouble())
        m.setPropertyDouble("contrast", PrefManager.getVal<Int>(PrefName.MpvContrast).toDouble())
        m.setPropertyDouble("saturation", PrefManager.getVal<Int>(PrefName.MpvSaturation).toDouble())
        m.setPropertyDouble("gamma", PrefManager.getVal<Int>(PrefName.MpvGamma).toDouble())
        m.setPropertyDouble("hue", PrefManager.getVal<Int>(PrefName.MpvHue).toDouble())
        m.setPropertyString("audio-channels", PrefManager.getVal<String>(PrefName.MpvAudioChannels).ifBlank { "auto-safe" })
        m.setPropertyDouble("audio-delay", PrefManager.getVal<Int>(PrefName.MpvAudioDelay) / 1000.0)
    }

    fun handleKeyEvent(event: KeyEvent): Boolean {
        val m = mpv ?: return false
        if (event.action == KeyEvent.ACTION_MULTIPLE || KeyEvent.isModifierKey(event.keyCode)) return false
        var mapped = KeyMapping[event.keyCode]
        if (mapped == null) {
            if (!event.isPrintingKey) return false
            val ch = event.unicodeChar
            if (ch and KeyCharacterMap.COMBINING_ACCENT != 0) return false
            mapped = ch.toChar().toString()
        }
        if (event.repeatCount > 0) return true
        val mod = mutableListOf<String>()
        if (event.isShiftPressed) mod += "shift"
        if (event.isCtrlPressed) mod += "ctrl"
        if (event.isAltPressed) mod += "alt"
        if (event.isMetaPressed) mod += "meta"
        mod += mapped
        m.command(if (event.action == KeyEvent.ACTION_DOWN) "keydown" else "keyup", mod.joinToString("+"))
        return true
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        ensureInitialized()
        surfaceReady = true
        val m = mpv ?: return
        val vo = if (PrefManager.getVal(PrefName.MpvGpuNext)) "gpu-next" else "gpu"
        m.attachSurface(holder.surface)
        m.setOptionString("force-window", "yes")
        m.setPropertyString("vo", vo)
        m.setOptionString("vid", "auto")

        val pending = pendingMediaState
        when {
            pending != null -> loadMediaInternal(pending)
            isFileLoaded && wasBackgrounded -> {
                wasBackgrounded = false
                seekTo(lastGoodPositionMs)
                if (playWhenReady) m.command("set", "pause", "no")
            }
        }
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        surfaceReady = true
        mpv?.setPropertyString("android-surface-size", "${width}x$height")
        // sub-font-size is relative to the window height, which is ~2x larger in portrait; size
        // against the video instead there so subtitles stay proportional to the picture.
        mpv?.setPropertyString("sub-scale-with-window", if (height > width) "no" else "yes")
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        surfaceReady = false
        waitingForPlaybackStart = false
        mainHandler.removeCallbacks(startPlaybackFallbackRunnable)
        lastGoodPositionMs = _currentPosition.value
        val m = mpv ?: return
        if (!isShutdown.get()) {
            if (isFileLoaded) {
                m.command("set", "pause", "yes")
                wasBackgrounded = true
            }
            m.setPropertyString("vid", "no")
            m.setPropertyString("vo", "null")
            m.setPropertyString("force-window", "no")
            m.detachSurface()
        }
    }

    private fun releaseInternal() {
        mainHandler.removeCallbacksAndMessages(null)
        runCatching { activeContentPfd?.close() }
        activeContentPfd = null
        mpv?.let {
            it.removeObserver(eventObserver)
            it.removeLogObserver(logObserver)
            runCatching { it.close() }
        }
        mpv = null
    }

    fun release() {
        if (!isInitialized) return
        isInitialized = false
        surfaceReady = false
        isFileLoaded = false
        waitingForPlaybackStart = false
        wasSeeking = false
        pendingMediaState = null
        releaseInternal()
        isShutdown.set(true)
        _playbackState.value = PlaybackState.IDLE
        _isPlaying.value = false
    }

    private data class MpvSubtitleFont(
        val familyName: String,
        val isBold: Boolean,
        // Normalize libass typographic bbox height against Poppins SemiBold so switching fonts keeps visual size uniform.
        val sizeScale: Float = 1.0f,
    )

    companion object {
        private val SUBTITLE_FONTS = listOf(
            MpvSubtitleFont("Poppins SemiBold", isBold = false, sizeScale = 1.00f),
            MpvSubtitleFont("Poppins", isBold = true, sizeScale = 1.16f),
            MpvSubtitleFont("Poppins", isBold = false, sizeScale = 1.18f),
            MpvSubtitleFont("Poppins Thin", isBold = false, sizeScale = 1.00f),
            MpvSubtitleFont("Century Gothic", isBold = false, sizeScale = 0.85f),
            MpvSubtitleFont("Levenim MT", isBold = true, sizeScale = 0.97f),
            MpvSubtitleFont("Minecraft", isBold = false, sizeScale = 0.72f),
        )
    }
}
