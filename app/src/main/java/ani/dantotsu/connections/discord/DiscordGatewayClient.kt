package ani.dantotsu.connections.discord

import android.util.Base64
import ani.dantotsu.connections.discord.rpc.DiscordPresence
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.ceil

/**
 * In-process Discord Rich Presence client based on echo-discord's PreMiD PKCE OAuth2 +
 * `users/@me/headless-sessions` REST flow. Requires no foreground notification and clears cleanly
 * on exit, backgrounding, logout, or adult media suppression.
 */
object DiscordGatewayClient {
    private val ioDispatcher = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "DantotsuDiscordRpc").apply { isDaemon = true }
    }.asCoroutineDispatcher()
    private val scope = CoroutineScope(ioDispatcher + SupervisorJob())
    private val restClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }
    private val json = Json { ignoreUnknownKeys = true }
    private val secureRandom = SecureRandom()

    private const val OAUTH_CLIENT_ID = "503557087041683458"
    private const val REDIRECT_URI = "https://login.premid.app"
    private const val OAUTH_SCOPES = "identify activities.write"
    private const val DISCORD_ORIGIN = "https://discord.com"
    private const val DISCORD_API_V10 = "$DISCORD_ORIGIN/api/v10"
    private const val OAUTH_AUTHORIZE_WEB_URL = "$DISCORD_ORIGIN/oauth2/authorize"
    private const val OAUTH_AUTHORIZE_API_URL = "$DISCORD_API_V10/oauth2/authorize"
    private const val OAUTH_TOKEN_URL = "$DISCORD_API_V10/oauth2/token"
    private const val HEADLESS_SESSIONS_URL = "$DISCORD_API_V10/users/@me/headless-sessions"
    private const val HEADLESS_SESSIONS_DELETE_URL = "$HEADLESS_SESSIONS_URL/delete"
    private const val USER_AGENT = "DantotsuDiscordRPC/1.0 (+https://github.com/brahmkshatriya/echo-discord)"
    private const val WEB_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/136.0.0.0 Safari/537.36"
    private const val WEB_SUPER_PROPERTIES_JSON =
        """{"os":"Windows","browser":"Chrome","device":"","system_locale":"en-US","browser_user_agent":"$WEB_USER_AGENT","browser_version":"136.0.0.0","os_version":"10","referrer":"","referring_domain":"","referrer_current":"","referring_domain_current":"","release_channel":"stable","client_build_number":398000,"client_event_source":null}"""
    private val WEB_SUPER_PROPERTIES: String by lazy {
        Base64.encodeToString(WEB_SUPER_PROPERTIES_JSON.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
    }

    private const val VERIFIER_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"
    private const val STATE_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
    private const val KEY_ACTIVITY_TOKEN = "discord_activity_token"
    private const val KEY_ACCESS_TOKEN = "discord_oauth_access"
    private const val KEY_REFRESH_TOKEN = "discord_oauth_refresh"
    private const val KEY_EXPIRES_AT = "discord_oauth_expires_at"
    private const val KEY_TOKEN_SIG = "discord_oauth_token_sig"
    private const val PROACTIVE_REFRESH_BUFFER_MS = 120_000L
    private const val DEFAULT_RATE_LIMIT_MS = 5_000L
    private const val MAX_RATE_LIMIT_MS = 120_000L
    private const val BLOCKING_CLEAR_TIMEOUT_MS = 1_500L

    private var syncJob: Job? = null

    @Volatile private var pendingPresence: DiscordPresence? = null
    @Volatile private var pendingClearOnly = false
    @Volatile private var oauthRateLimitUntilMs = 0L
    @Volatile private var sessionRateLimitUntilMs = 0L

    fun updatePresence(presence: DiscordPresence) {
        val userToken = Discord.token?.takeIf { it.isNotBlank() } ?: return
        pendingPresence = presence
        pendingClearOnly = false
        syncJob?.cancel()
        syncJob = scope.launch { publishPending(userToken) }
    }

    fun updateStatusOnly() {
        val presence = pendingPresence ?: return
        if (!pendingClearOnly) updatePresence(presence)
    }

    fun clearAndDisconnect(blocking: Boolean = false) {
        pendingPresence = null
        pendingClearOnly = true
        syncJob?.cancel()
        if (blocking) {
            runBlocking(ioDispatcher) {
                withTimeoutOrNull(BLOCKING_CLEAR_TIMEOUT_MS) { clearSessionInternal() }
            }
        } else {
            syncJob = scope.launch { clearSessionInternal() }
        }
    }

    fun disconnectImmediate() {
        pendingPresence = null
        pendingClearOnly = true
        syncJob?.cancel()
        clearLocalOAuthState()
    }

    private fun publishPending(userToken: String) {
        val presence = pendingPresence ?: return
        if (pendingClearOnly) return
        if (System.currentTimeMillis() < sessionRateLimitUntilMs) return
        val accessToken = ensureFreshAccessToken(userToken) ?: return
        postHeadlessSession(presence, userToken, accessToken, allowRefresh = true, allowTokenReset = true)
    }

    private fun clearSessionInternal() {
        val activeToken = loadActivityToken() ?: return
        val userToken = Discord.token?.takeIf { it.isNotBlank() }
        val bearer = currentAccessTokenIfMatched(userToken)
            ?: userToken?.let { ensureFreshAccessToken(it) }
            ?: return
        val body = buildJsonObject { put("token", activeToken) }.toString()
        val first = postDiscordJson(HEADLESS_SESSIONS_DELETE_URL, "Bearer $bearer", body) ?: return
        val finalResp = if (first.first == 401 && userToken != null) {
            val refreshed = refreshAccessToken(userToken, bearer)
            if (refreshed != null) postDiscordJson(HEADLESS_SESSIONS_DELETE_URL, "Bearer $refreshed", body) else first
        } else {
            first
        }
        val code = finalResp?.first ?: return
        if (code in 200..299 || code == 400 || code == 404) {
            saveActivityToken(null)
        } else if (code == 429) {
            recordSessionRateLimit(finalResp.second)
        }
    }

    private fun postHeadlessSession(
        presence: DiscordPresence,
        userToken: String,
        accessToken: String,
        allowRefresh: Boolean,
        allowTokenReset: Boolean,
    ): Boolean {
        val existingToken = loadActivityToken()
        val body = buildSessionPayload(presence, existingToken)
        val (code, rawBody) = postDiscordJson(HEADLESS_SESSIONS_URL, "Bearer $accessToken", body) ?: return false
        return when (code) {
            in 200..299 -> {
                val parsedToken = parseJsonField(rawBody, "token")
                if (!parsedToken.isNullOrBlank()) saveActivityToken(parsedToken)
                true
            }
            401 -> retryUnauthorizedSession(presence, userToken, accessToken, allowRefresh, allowTokenReset)
            400, 404 -> retryRejectedSession(presence, userToken, accessToken, existingToken, allowRefresh, allowTokenReset, code, rawBody)
            429 -> {
                recordSessionRateLimit(rawBody)
                false
            }
            else -> {
                Logger.log("DiscordRPC: headless-sessions HTTP $code: ${rawBody.take(160)}")
                false
            }
        }
    }

    private fun retryUnauthorizedSession(
        presence: DiscordPresence,
        userToken: String,
        failedToken: String,
        allowRefresh: Boolean,
        allowTokenReset: Boolean,
    ): Boolean {
        if (!allowRefresh) return false
        val refreshed = refreshAccessToken(userToken, failedToken) ?: return false
        return postHeadlessSession(presence, userToken, refreshed, allowRefresh = false, allowTokenReset = allowTokenReset)
    }

    private fun retryRejectedSession(
        presence: DiscordPresence,
        userToken: String,
        accessToken: String,
        existingToken: String?,
        allowRefresh: Boolean,
        allowTokenReset: Boolean,
        code: Int,
        rawBody: String,
    ): Boolean {
        if (existingToken != null && allowTokenReset) {
            saveActivityToken(null)
            return postHeadlessSession(presence, userToken, accessToken, allowRefresh = allowRefresh, allowTokenReset = false)
        }
        Logger.log("DiscordRPC: headless-sessions rejected ($code): ${rawBody.take(160)}")
        return false
    }

    private fun ensureFreshAccessToken(userToken: String): String? {
        invalidateIfUserTokenChanged(userToken)
        val current = PrefManager.getNullableCustomVal(KEY_ACCESS_TOKEN, null as String?)?.takeIf { it.isNotBlank() }
        val expiresAt = PrefManager.getCustomVal(KEY_EXPIRES_AT, 0L)
        val now = System.currentTimeMillis()
        if (current != null && (expiresAt <= 0L || now < expiresAt - PROACTIVE_REFRESH_BUFFER_MS)) {
            return current
        }
        return refreshAccessToken(userToken, current) ?: if (current != null && now < expiresAt) current else null
    }

    private fun refreshAccessToken(userToken: String, failedAccess: String?): String? {
        invalidateIfUserTokenChanged(userToken)
        val current = PrefManager.getNullableCustomVal(KEY_ACCESS_TOKEN, null as String?)?.takeIf { it.isNotBlank() }
        if (failedAccess != null && current != null && current != failedAccess) return current
        if (System.currentTimeMillis() < oauthRateLimitUntilMs) return null

        val refreshTok = PrefManager.getNullableCustomVal(KEY_REFRESH_TOKEN, null as String?)?.takeIf { it.isNotBlank() }
        if (refreshTok != null) {
            val refreshed = tryRefreshToken(userToken, refreshTok)
            if (refreshed != null) return refreshed
        }
        return authorizeAndExchange(userToken)
    }

    private fun tryRefreshToken(userToken: String, refreshTok: String): String? {
        val form = formUrlEncode(
            listOf(
                "client_id" to OAUTH_CLIENT_ID,
                "grant_type" to "refresh_token",
                "refresh_token" to refreshTok,
            ),
        )
        val (code, rawBody) = postForm(OAUTH_TOKEN_URL, form) ?: return null
        if (code == 429) {
            oauthRateLimitUntilMs = System.currentTimeMillis() + parseRetryAfterMs(rawBody)
            return null
        }
        if (code !in 200..299) {
            PrefManager.removeCustomVal(KEY_REFRESH_TOKEN)
            return null
        }
        return saveTokenResponse(userToken, rawBody, fallbackRefresh = refreshTok)
    }

    private fun authorizeAndExchange(userToken: String): String? {
        val verifier = randomString(VERIFIER_CHARS, 64)
        val challenge = sha256Base64Url(verifier)
        val state = randomString(STATE_CHARS, 32)
        val query = formUrlEncode(
            listOf(
                "client_id" to OAUTH_CLIENT_ID,
                "response_type" to "code",
                "redirect_uri" to REDIRECT_URI,
                "scope" to OAUTH_SCOPES,
                "code_challenge" to challenge,
                "code_challenge_method" to "S256",
                "state" to state,
            ),
        )
        val authResp = postPreMidAuthorize(userToken, query) ?: return null
        val (code, rawBody) = authResp
        if (code == 429) {
            oauthRateLimitUntilMs = System.currentTimeMillis() + parseRetryAfterMs(rawBody)
            return null
        }
        if (code !in 200..299) {
            Logger.log("DiscordRPC: PreMiD authorize failed HTTP $code")
            return null
        }
        val location = parseJsonField(rawBody, "location") ?: return null
        val authCode = extractQueryParam(location, "code", expectedState = state) ?: return null
        val tokenForm = formUrlEncode(
            listOf(
                "client_id" to OAUTH_CLIENT_ID,
                "grant_type" to "authorization_code",
                "code" to authCode,
                "redirect_uri" to REDIRECT_URI,
                "code_verifier" to verifier,
            ),
        )
        val (tokCode, tokBody) = postForm(OAUTH_TOKEN_URL, tokenForm) ?: return null
        if (tokCode == 429) {
            oauthRateLimitUntilMs = System.currentTimeMillis() + parseRetryAfterMs(tokBody)
            return null
        }
        if (tokCode !in 200..299) {
            Logger.log("DiscordRPC: OAuth token exchange failed HTTP $tokCode")
            return null
        }
        return saveTokenResponse(userToken, tokBody, fallbackRefresh = null)
    }

    private fun postPreMidAuthorize(userToken: String, query: String): Pair<Int, String>? {
        val reqBody = buildJsonObject { put("authorize", true) }.toString()
            .toRequestBody("application/json".toMediaType())
        val req = Request.Builder()
            .url("$OAUTH_AUTHORIZE_API_URL?$query")
            .header("Authorization", userToken)
            .header("User-Agent", WEB_USER_AGENT)
            .header("Accept", "*/*")
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("Origin", DISCORD_ORIGIN)
            .header("Referer", "$OAUTH_AUTHORIZE_WEB_URL?$query")
            .header("X-Discord-Locale", "en-US")
            .header("X-Discord-Timezone", "UTC")
            .header("X-Super-Properties", WEB_SUPER_PROPERTIES)
            .post(reqBody)
            .build()
        return executeTextRequest(req)
    }

    private fun postForm(url: String, formBody: String): Pair<Int, String>? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .post(formBody.toRequestBody("application/x-www-form-urlencoded".toMediaType()))
            .build()
        return executeTextRequest(req)
    }

    private fun postDiscordJson(url: String, authHeader: String, jsonBody: String): Pair<Int, String>? {
        val req = Request.Builder()
            .url(url)
            .header("Authorization", authHeader)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .post(jsonBody.toRequestBody("application/json".toMediaType()))
            .build()
        return executeTextRequest(req)
    }

    private fun executeTextRequest(req: Request): Pair<Int, String>? = try {
        restClient.newCall(req).execute().use { resp ->
            resp.code to resp.body.string()
        }
    } catch (e: Exception) {
        Logger.log("DiscordRPC: request failed - ${e.message}")
        null
    }

    private fun saveTokenResponse(userToken: String, rawBody: String, fallbackRefresh: String?): String? {
        val obj = runCatching { json.parseToJsonElement(rawBody) as? JsonObject }.getOrNull() ?: return null
        val access = obj["access_token"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val refresh = obj["refresh_token"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: fallbackRefresh
        val expiresIn = obj["expires_in"]?.jsonPrimitive?.longOrNull
        PrefManager.setCustomVal(KEY_TOKEN_SIG, tokenSignature(userToken))
        PrefManager.setCustomVal(KEY_ACCESS_TOKEN, access)
        if (refresh != null) PrefManager.setCustomVal(KEY_REFRESH_TOKEN, refresh)
        if (expiresIn != null && expiresIn > 0L) {
            PrefManager.setCustomVal(KEY_EXPIRES_AT, System.currentTimeMillis() + expiresIn * 1_000L)
        }
        return access
    }

    private fun buildSessionPayload(p: DiscordPresence, existingToken: String?): String = buildJsonObject {
        putJsonArray("activities") {
            add(buildActivityJson(p))
        }
        existingToken?.takeIf { it.isNotBlank() }?.let { put("token", it) }
    }.toString()

    private fun buildActivityJson(p: DiscordPresence): JsonObject = buildJsonObject {
        put("application_id", Discord.application_Id)
        put("name", sanitizeText(p.name) ?: "Dantotsu")
        put("platform", "android")
        put("type", p.type.value)
        sanitizeText(p.details)?.let { put("details", it) }
        sanitizeText(p.state)?.let { put("state", it) }
        if (!p.largeImageKey.isNullOrBlank() || !p.smallImageKey.isNullOrBlank()) {
            putJsonObject("assets") {
                p.largeImageKey?.takeIf { it.isNotBlank() }?.let { put("large_image", it) }
                sanitizeText(p.largeImageText)?.let { put("large_text", it) }
                p.smallImageKey?.takeIf { it.isNotBlank() }?.let { put("small_image", it) }
                sanitizeText(p.smallImageText)?.let { put("small_text", it) }
            }
        }
        if (p.startTimestamp != null || p.endTimestamp != null) {
            putJsonObject("timestamps") {
                p.startTimestamp?.let { put("start", it) }
                p.endTimestamp?.let { put("end", it) }
            }
        }
        if (p.buttons.isNotEmpty()) {
            putJsonArray("buttons") {
                p.buttons.take(2).forEach { btn ->
                    val label = sanitizeText(btn.label, maxLen = 32) ?: return@forEach
                    add(buildJsonObject {
                        put("label", label)
                        put("url", btn.url)
                    })
                }
            }
        }
    }

    private fun invalidateIfUserTokenChanged(userToken: String) {
        val storedSig = PrefManager.getNullableCustomVal(KEY_TOKEN_SIG, null as String?)
        if (storedSig != tokenSignature(userToken)) clearLocalOAuthState()
    }

    private fun clearLocalOAuthState() {
        PrefManager.removeCustomVal(KEY_ACTIVITY_TOKEN)
        PrefManager.removeCustomVal(KEY_ACCESS_TOKEN)
        PrefManager.removeCustomVal(KEY_REFRESH_TOKEN)
        PrefManager.removeCustomVal(KEY_EXPIRES_AT)
        PrefManager.removeCustomVal(KEY_TOKEN_SIG)
    }

    private fun currentAccessTokenIfMatched(userToken: String?): String? {
        if (userToken == null) return null
        val storedSig = PrefManager.getNullableCustomVal(KEY_TOKEN_SIG, null as String?) ?: return null
        if (storedSig != tokenSignature(userToken)) return null
        return PrefManager.getNullableCustomVal(KEY_ACCESS_TOKEN, null as String?)?.takeIf { it.isNotBlank() }
    }

    private fun loadActivityToken(): String? =
        PrefManager.getNullableCustomVal(KEY_ACTIVITY_TOKEN, null as String?)?.takeIf { it.isNotBlank() }

    private fun saveActivityToken(tok: String?) {
        if (tok.isNullOrBlank()) PrefManager.removeCustomVal(KEY_ACTIVITY_TOKEN)
        else PrefManager.setCustomVal(KEY_ACTIVITY_TOKEN, tok)
    }

    private fun recordSessionRateLimit(rawBody: String) {
        sessionRateLimitUntilMs = System.currentTimeMillis() + parseRetryAfterMs(rawBody)
    }

    private fun parseRetryAfterMs(rawBody: String): Long {
        val secs = runCatching {
            (json.parseToJsonElement(rawBody) as? JsonObject)?.get("retry_after")?.jsonPrimitive?.doubleOrNull
        }.getOrNull()?.takeIf { it.isFinite() && it > 0.0 } ?: return DEFAULT_RATE_LIMIT_MS
        return ceil(secs * 1_000.0).toLong().coerceIn(1_000L, MAX_RATE_LIMIT_MS)
    }

    private fun parseJsonField(rawBody: String, field: String): String? = runCatching {
        (json.parseToJsonElement(rawBody) as? JsonObject)?.get(field)?.jsonPrimitive?.contentOrNull?.trim()
    }.getOrNull()?.takeIf { it.isNotEmpty() }

    private fun extractQueryParam(location: String, key: String, expectedState: String): String? {
        val query = location.substringAfter('?', "").substringBefore('#')
        if (query.isEmpty()) return null
        val params = query.split('&').mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) null
            else URLDecoder.decode(pair.substring(0, idx), "UTF-8") to
                URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
        }.toMap()
        if (params["state"] != expectedState) return null
        return params[key]?.takeIf { it.isNotBlank() }
    }

    private fun formUrlEncode(params: List<Pair<String, String>>): String =
        params.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }

    private fun randomString(alphabet: String, length: Int): String =
        CharArray(length) { alphabet[secureRandom.nextInt(alphabet.length)] }.concatToString()

    private fun sha256Base64Url(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun tokenSignature(userToken: String): String =
        Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(userToken.toByteArray(Charsets.UTF_8)),
            Base64.NO_WRAP,
        )

    private fun sanitizeText(raw: String?, maxLen: Int = 128): String? {
        val cleaned = raw?.filterNot { it.code in 0x00..0x1F || it.code == 0x7F }?.trim()?.takeIf { it.isNotEmpty() }
            ?: return null
        val capped = if (cleaned.length > maxLen) cleaned.take(maxLen - 1).trimEnd() + "…" else cleaned
        return if (capped.length < 2) capped + "\u200B" else capped
    }
}
