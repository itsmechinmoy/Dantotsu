package ani.dantotsu.connections.remote

import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.comick.Comick
import ani.dantotsu.connections.comick.ComickToken
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.connections.mangabaka.MangaBaka
import ani.dantotsu.connections.mangabaka.MangaBakaToken
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import kotlinx.serialization.json.Json
import org.json.JSONObject

/**
 * The tracker sign-ins a phone can hand to a TV over the paired, encrypted remote. Discord is never
 * offered. MAL is not copied: the TV gets its own session through [RemoteMalLogin].
 */
internal object RemoteAccounts {
    enum class Service(val label: String) { ANILIST("AniList"), MAL("MyAnimeList"), MANGABAKA("MangaBaka"), COMICK("Comick") }

    data class Account(val service: Service, val name: String)

    private val json = Json { ignoreUnknownKeys = true }

    /** The trackers this phone is signed in to. */
    fun signedIn(): List<Account> = listOfNotNull(
        Anilist.token?.takeIf { it.isNotBlank() }
            ?.let { Account(Service.ANILIST, Anilist.username ?: pref(PrefName.AnilistUserName)) },
        MAL.token?.let { Account(Service.MAL, MAL.username ?: pref(PrefName.MALUserName)) },
        mangaBakaToken()?.let { Account(Service.MANGABAKA, MangaBaka.username ?: pref(PrefName.MangaBakaUserName)) },
        comickToken()?.let { Account(Service.COMICK, Comick.username ?: pref(PrefName.ComickUserName)) },
    )

    /** The message carrying [chosen]; MAL is only asked for, the TV starts its own sign-in. */
    fun pack(chosen: List<Account>): JSONObject {
        val message = JSONObject().put("type", "account")
        chosen.forEach { account ->
            val entry = JSONObject().put("name", account.name)
            when (account.service) {
                Service.ANILIST -> entry.put("token", Anilist.token)
                Service.MAL -> Unit
                Service.MANGABAKA -> entry.put("token", json.encodeToString(MangaBakaToken.serializer(), mangaBakaToken()!!))
                    .put("avatar", pref(PrefName.MangaBakaAvatar)).put("id", pref(PrefName.MangaBakaUserId))
                Service.COMICK -> entry.put("token", json.encodeToString(ComickToken.serializer(), comickToken()!!))
                    .put("avatar", pref(PrefName.ComickAvatar)).put("id", pref(PrefName.ComickUserId))
            }
            message.put(account.service.name, entry)
        }
        return message
    }

    /** What a TV shows when asking whether to sign in: "AniList: name" per tracker. */
    fun describe(message: JSONObject): List<String> = Service.entries.mapNotNull { service ->
        message.optJSONObject(service.name)?.let { "${service.label}: ${it.optString("name")}" }
    }

    fun wantsMal(message: JSONObject) = message.has(Service.MAL.name)

    /** Saves what the phone sent the way each tracker's own sign-in does; MAL follows separately. */
    fun save(message: JSONObject) {
        message.optJSONObject(Service.ANILIST.name)?.optString("token")?.takeIf { it.isNotBlank() }
            ?.let { Anilist.saveToken(it) }
        message.optJSONObject(Service.MANGABAKA.name)?.let { entry ->
            // the expiry is already a time, so it is stored as is rather than through saveResponse
            PrefManager.setVal(PrefName.MangaBakaToken, json.decodeFromString(MangaBakaToken.serializer(), entry.getString("token")))
            saveProfile(entry, PrefName.MangaBakaUserName, PrefName.MangaBakaAvatar, PrefName.MangaBakaUserId)
        }
        message.optJSONObject(Service.COMICK.name)?.let { entry ->
            PrefManager.setVal(PrefName.ComickToken, json.decodeFromString(ComickToken.serializer(), entry.getString("token")))
            saveProfile(entry, PrefName.ComickUserName, PrefName.ComickAvatar, PrefName.ComickUserId)
        }
    }

    private fun saveProfile(entry: JSONObject, name: PrefName, avatar: PrefName, id: PrefName) {
        PrefManager.setVal(name, entry.optString("name"))
        PrefManager.setVal(avatar, entry.optString("avatar"))
        PrefManager.setVal(id, entry.optString("id"))
    }

    private fun mangaBakaToken() = PrefManager.getNullableVal<MangaBakaToken>(PrefName.MangaBakaToken, null)

    private fun comickToken() = PrefManager.getNullableVal<ComickToken>(PrefName.ComickToken, null)

    private fun pref(name: PrefName): String = PrefManager.getVal(name, "")
}
