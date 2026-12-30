package ani.dantotsu.connections.discord

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.webkit.WebStorage
import android.widget.TextView
import ani.dantotsu.R
import ani.dantotsu.client
import ani.dantotsu.others.CustomBottomDialog
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.toast
import ani.dantotsu.tryWith
import ani.dantotsu.tryWithSuspend
import io.noties.markwon.Markwon
import io.noties.markwon.SoftBreakAddsNewLinePlugin
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

object Discord {

    var token: String? = null
    var userId: String? = null
    var username: String? = null
    var avatar: String? = null

    fun getSavedToken(): Boolean {
        token = PrefManager.getVal(PrefName.DiscordToken, null as String?)?.takeIf { it.isNotBlank() }
        userId = PrefManager.getVal(PrefName.DiscordId, null as String?)?.takeIf { it.isNotBlank() }
        username = PrefManager.getVal(PrefName.DiscordUserName, null as String?)?.takeIf { it.isNotBlank() }
        avatar = PrefManager.getVal(PrefName.DiscordAvatar, null as String?)?.takeIf { it.isNotBlank() }
        return token != null
    }

    fun saveToken(token: String) {
        this.token = token
        PrefManager.setVal(PrefName.DiscordToken, token)
    }

    sealed class VerifyResult {
        data object Success : VerifyResult()
        data object Unauthorized : VerifyResult()
        data object NetworkError : VerifyResult()
    }

    suspend fun verifyToken(tok: String): VerifyResult {
        return try {
            val res = client.get(
                "https://discord.com/api/v10/users/@me",
                headers = mapOf("Authorization" to tok, "Accept" to "application/json")
            )
            when (res.code) {
                in 200..299 -> {
                    val obj = Json.parseToJsonElement(res.text) as? JsonObject ?: return VerifyResult.NetworkError
                    saveToken(tok)
                    applyUserProfileJson(obj)
                    VerifyResult.Success
                }
                401, 403 -> VerifyResult.Unauthorized
                else -> VerifyResult.NetworkError
            }
        } catch (_: Exception) {
            VerifyResult.NetworkError
        }
    }

    suspend fun getUserData(): Boolean {
        val tok = token ?: return false
        return tryWithSuspend(false) {
            val res = client.get(
                "https://discord.com/api/v10/users/@me",
                headers = mapOf("Authorization" to tok, "Accept" to "application/json")
            )
            if (res.code !in 200..299) return@tryWithSuspend false
            val obj = Json.parseToJsonElement(res.text) as? JsonObject ?: return@tryWithSuspend false
            applyUserProfileJson(obj)
            true
        } ?: false
    }

    private fun applyUserProfileJson(obj: JsonObject) {
        val id = obj["id"]?.jsonPrimitive?.contentOrNull
        val name = obj["global_name"]?.jsonPrimitive?.contentOrNull
            ?: obj["username"]?.jsonPrimitive?.contentOrNull
        val avatarHash = obj["avatar"]?.jsonPrimitive?.contentOrNull
        val avatarUrl = if (!id.isNullOrBlank() && !avatarHash.isNullOrBlank()) {
            val ext = if (avatarHash.startsWith("a_")) "gif" else "png"
            "https://cdn.discordapp.com/avatars/$id/$avatarHash.$ext"
        } else {
            null
        }
        userId = id
        username = name
        avatar = avatarUrl
        if (!id.isNullOrBlank()) PrefManager.setVal(PrefName.DiscordId, id)
        if (!name.isNullOrBlank()) PrefManager.setVal(PrefName.DiscordUserName, name)
        if (!avatarUrl.isNullOrBlank()) PrefManager.setVal(PrefName.DiscordAvatar, avatarUrl)
    }

    fun removeSavedToken(context: Context) {
        listOf(PrefName.DiscordToken, PrefName.DiscordId, PrefName.DiscordUserName, PrefName.DiscordAvatar)
            .forEach { PrefManager.removeVal(it) }
        listOf(
            "discord_activity_token",
            "discord_oauth_access",
            "discord_oauth_refresh",
            "discord_oauth_expires_at",
            "discord_oauth_token_sig",
        ).forEach { PrefManager.removeCustomVal(it) }
        token = null
        userId = null
        username = null
        avatar = null
        DiscordGatewayClient.disconnectImmediate()
        tryWith(true) {
            val dir = File(context.filesDir, "discord")
            dir.deleteRecursively()
        }
        Handler(Looper.getMainLooper()).post {
            tryWith(true) { WebStorage.getInstance().deleteOrigin("https://discord.com") }
        }
        tryWith(true) {
            toast(context.getString(R.string.discord_logout_success))
        }
    }

    fun warning(context: Context) = CustomBottomDialog().apply {
        title = context.getString(R.string.warning)
        val md = context.getString(R.string.discord_warning)
        addView(TextView(context).apply {
            val markWon =
                Markwon.builder(context).usePlugin(SoftBreakAddsNewLinePlugin.create()).build()
            markWon.setMarkdown(this, md)
        })

        setNegativeButton(context.getString(R.string.cancel)) {
            dismiss()
        }

        setPositiveButton(context.getString(R.string.login)) {
            dismiss()
            loginIntent(context)
        }
    }

    fun loginIntent(context: Context) {
        val intent = Intent(context, Login::class.java)
        context.startActivity(intent)
    }

    const val application_Id = "1163925779692912771"
    const val small_Image: String =
        "https://cdn.discordapp.com/emojis/1167344924874784828.gif?size=128&animated=true"
    const val small_Image_AniList: String =
        "https://anilist.co/img/icons/android-chrome-512x512.png"
    const val small_Image_MAL: String =
        "https://cdn.myanimelist.net/img/sp/icon/apple-touch-icon-256.png"
    const val small_Image_Simkl: String =
        "https://eu.simkl.in/img_favicon/v2/favicon-192x192.png"
}
