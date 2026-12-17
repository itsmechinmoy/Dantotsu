package ani.dantotsu.connections.anilist

import android.net.Uri
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** Signing in by pasting an AniList token, for devices whose browser can't hand it back to the app. */
object AnilistTokenLogin {
    private const val CLIENT_ID = 14959

    /** AniList's page that asks the user to allow Dantotsu and then sends back a token. */
    const val AUTHORIZE_URL = "https://anilist.co/api/v2/oauth/authorize?client_id=$CLIENT_ID&response_type=token"

    /**
     * The token in what the user pasted: the token alone, or the whole address AniList redirected
     * to, where it sits after `access_token=`.
     */
    fun parse(input: String): String? {
        // a token copied across lines comes with breaks in it; they are never part of it
        val text = input.filterNot { it.isWhitespace() }
        if (text.isEmpty()) return null
        val token = if (!text.contains("access_token=")) {
            text
        } else {
            val fragment = Uri.parse(text).let { it.encodedFragment ?: it.encodedQuery }
            fragment?.let { Uri.parse("https://localhost?$it").getQueryParameter("access_token") }
                ?.takeIf { it.isNotBlank() }
                ?: Regex("""(?<=access_token=)[^&]+""").find(text)?.value
        }
        return token?.takeIf { looksLikeToken(it) }
    }

    /** Whether the pasted text was shortened with "…", as some browsers and apps show long text. */
    fun isCutOff(input: String) = '\u2026' in input || "..." in input

    /** An AniList token is a JWT: three Base64URL parts joined by dots, nothing else. */
    private fun looksLikeToken(token: String) =
        token.split('.').size == 3 && token.all { it.isLetterOrDigit() && it.code < 128 || it in "-_." }

    /** The name of the AniList account the token belongs to, or null if AniList refuses it. */
    suspend fun viewerName(token: String): String? = withContext(Dispatchers.IO) {
        // building the request is inside runCatching too: OkHttp throws on a header it can't send
        runCatching {
            val body = """{"query":"{Viewer{name}}"}""".toRequestBody("application/json".toMediaType())
            val request = Request.Builder()
                .url("https://graphql.anilist.co")
                .post(body)
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/json")
                .build()
            Injekt.get<NetworkHelper>().client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                JSONObject(response.body.string()).optJSONObject("data")
                    ?.optJSONObject("Viewer")?.optString("name")?.takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }
}
