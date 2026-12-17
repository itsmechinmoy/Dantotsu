package ani.dantotsu.connections.remote

import android.net.Uri
import ani.dantotsu.client
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.tryWithSuspend

/**
 * MAL sign-in for a TV, done in the phone's browser. MAL revokes an access token as soon as a new one
 * is issued, so a TV sharing the phone's session would keep signing the phone out. Instead the TV
 * makes its own PKCE verifier and a state, the phone opens that link, and MAL's code comes back to
 * the phone, which passes it to the TV to exchange: each device ends up with its own session.
 */
internal object RemoteMalLogin {
    // ----- TV side -----
    private var pendingState: String? = null
    private var pendingVerifier: String? = null

    /** The link the phone should open for this TV. */
    @Synchronized
    fun begin(): String {
        val verifier = MAL.newCodeVerifier()
        val state = "tv" + RemoteCrypto.random(12).joinToString("") { "%02x".format(it) }
        pendingVerifier = verifier
        pendingState = state
        return MAL.authorizeUrl(verifier, state)
    }

    val waiting: Boolean @Synchronized get() = pendingState != null

    /** Exchanges the phone's code for this TV's own tokens. */
    suspend fun finish(code: String, state: String): Boolean {
        val verifier = synchronized(this) {
            if (state != pendingState) return false
            pendingVerifier.also {
                pendingState = null
                pendingVerifier = null
            }
        } ?: return false
        return tryWithSuspend(false) {
            val res = client.post(
                "https://myanimelist.net/v1/oauth2/token",
                data = mapOf(
                    "client_id" to MAL.clientId,
                    "code" to code,
                    "code_verifier" to verifier,
                    "grant_type" to "authorization_code"
                )
            ).parsed<MAL.ResponseToken>()
            MAL.saveResponse(res)
            MAL.token = res.accessToken
            MAL.query.getUserData()
            true
        } ?: false
    }

    // ----- phone side -----
    @Volatile
    private var expectedState: String? = null

    @Volatile
    private var received: Pair<String, String>? = null

    /** The phone is about to open [url] for a TV. */
    fun expect(url: String) {
        expectedState = Uri.parse(url).getQueryParameter("state")
        received = null
    }

    /** Keeps MAL's answer if it is the TV's; false means it is the phone's own sign-in. */
    fun keepIfForTv(code: String, state: String?): Boolean {
        if (state == null || state != expectedState) return false
        expectedState = null
        received = code to state
        return true
    }

    /** The code and state waiting to go to the TV, once. */
    fun take(): Pair<String, String>? = received.also { received = null }
}
