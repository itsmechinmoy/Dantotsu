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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit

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
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile private var socket: WebSocket? = null
    @Volatile private var ready = false
    @Volatile private var seq: Int? = null
    private var heartbeatJob: Job? = null
    @Volatile private var pendingPresence: DiscordPresence? = null
    @Volatile private var pendingClearOnly = false

    fun updatePresence(presence: DiscordPresence) {
        val token = Discord.token?.takeIf { it.isNotBlank() } ?: return
        pendingPresence = presence
        pendingClearOnly = false
        val ws = socket
        if (ws != null && ready) {
            sendPresencePayload(ws, presence)
        } else if (ws == null) {
            connect(token)
        }
    }

    fun updateStatusOnly() {
        val ws = socket
        if (ws != null && ready) {
            sendPresencePayload(ws, pendingPresence)
        }
    }

    fun clearAndDisconnect() {
        pendingPresence = null
        pendingClearOnly = true
        val ws = socket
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
                ws.send(payload)
            }
        }
        disconnectImmediate()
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
                                sendPresencePayload(webSocket, p)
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
