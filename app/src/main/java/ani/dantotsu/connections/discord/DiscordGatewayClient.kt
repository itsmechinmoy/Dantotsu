package ani.dantotsu.connections.discord

import ani.dantotsu.connections.discord.rpc.DiscordPresence
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * In-process Discord Gateway client used when the user is signed into a Discord account token,
 * supporting all 4 status modes (online/idle/dnd/invisible) without any foreground notification.
 * Closes immediately when the app leaves foreground or is removed from recents.
 */
object DiscordGatewayClient {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .build()
    }
    private val restClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }
    private val json = Json { ignoreUnknownKeys = true }
    private val externalAssetCache = ConcurrentHashMap<String, String>()
    private val presenceSeq = AtomicLong(0L)
    private const val ASSET_CACHE_MAX = 256
    private const val CLEAR_FLUSH_MS = 450L

    @Volatile private var socket: WebSocket? = null
    @Volatile private var ready = false
    @Volatile private var seq: Int? = null
    private var heartbeatJob: Job? = null
    private var disconnectFlushJob: Job? = null
    @Volatile private var pendingPresence: DiscordPresence? = null
    @Volatile private var pendingClearOnly = false

    fun updatePresence(presence: DiscordPresence) {
        val token = Discord.token?.takeIf { it.isNotBlank() } ?: return
        disconnectFlushJob?.cancel()
        disconnectFlushJob = null
        pendingPresence = presence
        pendingClearOnly = false
        val ws = socket
        if (ws != null && ready) {
            dispatchPresenceUpdate(ws, presence, token)
        } else if (ws == null) {
            connect(token)
        }
    }

    fun updateStatusOnly() {
        val ws = socket
        val token = Discord.token?.takeIf { it.isNotBlank() } ?: return
        if (ws != null && ready) {
            dispatchPresenceUpdate(ws, pendingPresence, token)
        }
    }

    fun clearAndDisconnect(blocking: Boolean = false) {
        pendingPresence = null
        pendingClearOnly = true
        val clearSeq = presenceSeq.incrementAndGet()
        disconnectFlushJob?.cancel()
        val ws = socket
        var sentClear = false
        if (ws != null && ready) {
            runCatching {
                val payload = buildJsonObject {
                    put("op", 3)
                    putJsonObject("d") {
                        put("since", JsonPrimitive(null as Long?))
                        putJsonArray("activities") {}
                        put("status", PrefManager.getVal<String>(PrefName.DiscordStatus).ifBlank { "online" })
                        put("afk", false)
                    }
                }.toString()
                sentClear = ws.send(payload)
            }
        }
        if (blocking) {
            if (sentClear) runCatching { Thread.sleep(CLEAR_FLUSH_MS) }
            disconnectImmediate()
        } else if (sentClear) {
            // Allow OkHttp's WebSocket writer thread to transmit the op=3 clear frame before closing TLS.
            disconnectFlushJob = scope.launch {
                delay(CLEAR_FLUSH_MS)
                if (presenceSeq.get() == clearSeq && pendingClearOnly) {
                    disconnectImmediate()
                }
            }
        } else {
            disconnectImmediate()
        }
    }

    fun disconnectImmediate() {
        heartbeatJob?.cancel()
        heartbeatJob = null
        ready = false
        seq = null
        val ws = socket
        socket = null
        if (ws != null) {
            runCatching { ws.close(1000, "closed") }
        }
    }

    private fun connect(token: String) {
        disconnectImmediate()
        pendingClearOnly = false
        val req = Request.Builder()
            .url("wss://gateway.discord.gg/?v=10&encoding=json")
            .build()
        socket = httpClient.newWebSocket(req, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                val obj = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return
                obj["s"]?.jsonPrimitive?.intOrNull?.let { seq = it }
                when (obj["op"]?.jsonPrimitive?.intOrNull) {
                    10 -> { // Hello
                        val interval = (obj["d"] as? JsonObject)?.get("heartbeat_interval")?.jsonPrimitive?.intOrNull?.toLong() ?: 41250L
                        startHeartbeat(webSocket, interval)
                        sendIdentify(webSocket, token)
                    }
                    0 -> { // Dispatch
                        val event = obj["t"]?.jsonPrimitive?.contentOrNull ?: ""
                        if (event == "READY") {
                            ready = true
                            val p = pendingPresence
                            if (p != null && !pendingClearOnly) {
                                dispatchPresenceUpdate(webSocket, p, token)
                            }
                        }
                    }
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (socket === webSocket) disconnectImmediate()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Logger.log("DiscordGateway: failure ${t.message}")
                if (socket === webSocket) disconnectImmediate()
            }
        })
    }

    private fun startHeartbeat(ws: WebSocket, intervalMs: Long) {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive && socket === ws) {
                delay(intervalMs)
                if (socket !== ws) break
                val hb = buildJsonObject {
                    put("op", 1)
                    put("d", seq?.let { JsonPrimitive(it) } ?: JsonPrimitive(null as Int?))
                }.toString()
                if (!ws.send(hb)) break
            }
        }
    }

    private fun sendIdentify(ws: WebSocket, token: String) {
        val status = PrefManager.getVal<String>(PrefName.DiscordStatus).ifBlank { "online" }
        val payload = buildJsonObject {
            put("op", 2)
            putJsonObject("d") {
                put("token", token)
                put("intents", 0)
                putJsonObject("properties") {
                    put("os", "android")
                    put("browser", "Discord Android")
                    put("device", "Dantotsu")
                }
                putJsonObject("presence") {
                    put("status", status)
                    put("afk", false)
                    putJsonArray("activities") {}
                }
            }
        }.toString()
        ws.send(payload)
    }

    private fun dispatchPresenceUpdate(ws: WebSocket, p: DiscordPresence?, token: String) {
        val mySeq = presenceSeq.incrementAndGet()
        if (p == null || !hasUncachedHttpAssets(p)) {
            sendPresencePayload(ws, p?.let(::withCachedAssets))
            return
        }
        scope.launch {
            resolveExternalAssets(p, token)
            if (presenceSeq.get() != mySeq || socket !== ws || !ready || pendingClearOnly) return@launch
            sendPresencePayload(ws, withCachedAssets(p))
        }
    }

    private fun isHttpUrl(url: String?): Boolean =
        !url.isNullOrBlank() && (url.startsWith("http://") || url.startsWith("https://"))

    private fun hasUncachedHttpAssets(p: DiscordPresence): Boolean =
        (isHttpUrl(p.largeImageKey) && !externalAssetCache.containsKey(p.largeImageKey)) ||
            (isHttpUrl(p.smallImageKey) && !externalAssetCache.containsKey(p.smallImageKey))

    private fun withCachedAssets(p: DiscordPresence): DiscordPresence {
        val largeKey = p.largeImageKey?.let { key ->
            if (isHttpUrl(key)) externalAssetCache[key] else key
        }
        val smallKey = p.smallImageKey?.let { key ->
            if (isHttpUrl(key)) externalAssetCache[key] else key
        }
        return p.copy(largeImageKey = largeKey, smallImageKey = smallKey)
    }

    private suspend fun resolveExternalAssets(p: DiscordPresence, token: String) = withContext(Dispatchers.IO) {
        val toResolve = listOfNotNull(p.largeImageKey, p.smallImageKey)
            .distinct()
            .filter { isHttpUrl(it) && !externalAssetCache.containsKey(it) }
        if (toResolve.isEmpty()) return@withContext

        val reqBody = buildJsonObject {
            put("urls", JsonArray(toResolve.map(::JsonPrimitive)))
        }.toString().toRequestBody("application/json".toMediaType())

        val req = Request.Builder()
            .url("https://discord.com/api/v9/applications/${Discord.application_Id}/external-assets")
            .header("Authorization", token)
            .header("Accept", "application/json")
            .post(reqBody)
            .build()

        runCatching {
            restClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    Logger.log("DiscordGateway: external-assets HTTP ${resp.code}")
                    return@use
                }
                val body = resp.body.string()
                val arr = json.parseToJsonElement(body) as? JsonArray ?: return@use
                if (externalAssetCache.size > ASSET_CACHE_MAX) {
                    externalAssetCache.clear()
                }
                arr.forEach { el ->
                    val obj = el as? JsonObject ?: return@forEach
                    val origUrl = obj["url"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                    val rawPath = obj["external_asset_path"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                    if (rawPath.isNotBlank()) {
                        val mpPath = if (rawPath.startsWith("mp:")) rawPath else "mp:$rawPath"
                        externalAssetCache[origUrl] = mpPath
                    }
                }
            }
        }.onFailure { e ->
            Logger.log("DiscordGateway: external-assets failed - ${e.message}")
        }
    }

    private fun sendPresencePayload(ws: WebSocket, p: DiscordPresence?) {
        val status = PrefManager.getVal<String>(PrefName.DiscordStatus).ifBlank { "online" }
        val activities = buildJsonArray {
            if (p != null) {
                add(buildJsonObject {
                    put("name", p.name)
                    put("type", p.type.value)
                    put("application_id", Discord.application_Id)
                    p.details?.let { put("details", it) }
                    p.state?.let { put("state", it) }
                    if (p.startTimestamp != null || p.endTimestamp != null) {
                        putJsonObject("timestamps") {
                            p.startTimestamp?.let { put("start", it) }
                            p.endTimestamp?.let { put("end", it) }
                        }
                    }
                    if (!p.largeImageKey.isNullOrBlank() || !p.smallImageKey.isNullOrBlank()) {
                        putJsonObject("assets") {
                            p.largeImageKey?.let { put("large_image", it) }
                            p.largeImageText?.let { put("large_text", it) }
                            p.smallImageKey?.let { put("small_image", it) }
                            p.smallImageText?.let { put("small_text", it) }
                        }
                    }
                    if (p.buttons.isNotEmpty()) {
                        put("buttons", JsonArray(p.buttons.map { JsonPrimitive(it.label) }))
                        putJsonObject("metadata") {
                            put("button_urls", JsonArray(p.buttons.map { JsonPrimitive(it.url) }))
                        }
                    }
                })
            }
        }
        val payload = buildJsonObject {
            put("op", 3)
            putJsonObject("d") {
                put("since", p?.startTimestamp ?: System.currentTimeMillis())
                put("activities", activities)
                put("status", status)
                put("afk", false)
            }
        }.toString()
        ws.send(payload)
    }
}
