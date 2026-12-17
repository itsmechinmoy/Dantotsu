package ani.dantotsu.connections.remote

import android.app.Application
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ani.dantotsu.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** The phone's end of the remote: finds TVs, pairs with one and sends it presses. */
class PhoneRemoteViewModel(application: Application) : AndroidViewModel(application) {

    data class Tv(val name: String, val host: String, val port: Int)

    sealed interface Screen {
        /** [problem] is why the last attempt ended, or 0. */
        data class Choosing(val problem: Int = 0) : Screen
        data class Connecting(val name: String) : Screen
        data class Comparing(val name: String, val code: String) : Screen
        data class Connected(val name: String) : Screen
    }

    private val mutableScreen = MutableStateFlow<Screen>(Screen.Choosing())
    val screen = mutableScreen.asStateFlow()

    private val mutableTvs = MutableStateFlow(emptyList<Tv>())
    val tvs = mutableTvs.asStateFlow()

    /** How sending sign-ins to the TV went, as a string id, or 0. */
    private val mutableAccountNote = MutableStateFlow(0)
    val accountNote = mutableAccountNote.asStateFlow()

    /** A MAL page to open for the TV; the screen opens it and clears it. */
    private val mutableMalUrl = MutableStateFlow<String?>(null)
    val malUrl = mutableMalUrl.asStateFlow()

    private val nsd = application.getSystemService(NsdManager::class.java)
    private var discovery: NsdManager.DiscoveryListener? = null
    private val unresolved = ArrayDeque<NsdServiceInfo>()
    private var resolving = false

    private var channel: RemoteChannel? = null
    private var answer: CompletableFuture<Boolean>? = null
    private val sender = Executors.newSingleThreadExecutor()

    init {
        discover()
    }

    fun connect(name: String, host: String, port: Int = RemoteReceiver.PORT) {
        if (mutableScreen.value !is Screen.Choosing) return
        mutableScreen.value = Screen.Connecting(name)
        viewModelScope.launch(Dispatchers.IO) {
            val problem = runCatching { talk(name, host, port) }.exceptionOrNull()
            channel = null
            // leaving on purpose already put the list back, with nothing to explain
            mutableScreen.update { if (it is Screen.Choosing) it else Screen.Choosing(explain(it, problem)) }
        }
    }

    fun answerCode(matches: Boolean) {
        answer?.complete(matches)
        if (!matches) disconnect()
    }

    fun disconnect() {
        mutableScreen.value = Screen.Choosing()
        channel?.close()
    }

    fun press(code: Int) = send(JSONObject().put("type", "key").put("code", code))

    fun type(text: String) = send(JSONObject().put("type", "text").put("text", text))

    internal fun sendAccounts(chosen: List<RemoteAccounts.Account>) {
        if (chosen.isEmpty()) return
        mutableAccountNote.value = R.string.remote_account_waiting
        send(RemoteAccounts.pack(chosen))
    }

    fun malUrlOpened() {
        mutableMalUrl.value = null
    }

    /** Sends MAL's answer to the TV after the phone's browser sign-in for it. */
    fun sendMalCode() {
        val (code, state) = RemoteMalLogin.take() ?: return
        send(JSONObject().put("type", "mal_code").put("code", code).put("state", state))
        mutableAccountNote.value = R.string.remote_account_sent
    }

    private fun hear(message: JSONObject) {
        when (message.optString("type")) {
            "account_no" -> mutableAccountNote.value = R.string.remote_account_refused
            "account_ok" -> {
                val url = message.optString("mal_url").takeIf { it.isNotBlank() }
                if (url != null) {
                    RemoteMalLogin.expect(url)
                    mutableMalUrl.value = url
                    mutableAccountNote.value = R.string.remote_account_mal_note
                } else {
                    mutableAccountNote.value = R.string.remote_account_sent
                }
            }
        }
    }

    private fun send(message: JSONObject) {
        val open = channel ?: return
        sender.execute { runCatching { open.send(message) }.onFailure { open.close() } }
    }

    /** Returns when the TV goes away. */
    private fun talk(name: String, host: String, port: Int) {
        val tvs = RemoteStore.tvs
        var forgot = false
        while (true) {
            val socket = Socket().apply { connect(InetSocketAddress(host, port), CONNECT_MILLIS) }
            RemoteChannel(socket).use { open ->
                channel = open
                open.timeout(HANDSHAKE_MILLIS)
                var tvId = ""
                val side = object : PairingSide {
                    override val self get() = tvs.self
                    override fun keyFor(id: String) = tvs.keyFor(id).also { tvId = id }
                    override fun remember(other: RemoteDevice, key: ByteArray) = tvs.remember(other.id, key)
                    override fun confirm(other: RemoteDevice, code: String) = ask(name, code)
                }
                val refused = runCatching { RemoteHandshake.asPhone(open, side) }.exceptionOrNull()
                if (refused is RemoteHandshake.Refused && refused.reason == RemoteHandshake.UNPAIRED && !forgot) {
                    // the TV forgot this phone, so pair again from the start
                    tvs.forget(tvId)
                    forgot = true
                } else {
                    refused?.let { throw it }
                    mutableScreen.value = Screen.Connected(name)
                    open.timeout(0)
                    while (true) hear(open.receive())
                }
            }
        }
    }

    private fun ask(name: String, code: String): Boolean {
        val asked = CompletableFuture<Boolean>()
        answer = asked
        mutableScreen.value = Screen.Comparing(name, code)
        return runCatching { asked.get(ANSWER_SECONDS, TimeUnit.SECONDS) }.getOrDefault(false)
            .also { if (it) mutableScreen.value = Screen.Connecting(name) }
    }

    private fun explain(last: Screen, problem: Throwable?) = when {
        problem is RemoteHandshake.Refused -> R.string.remote_refused
        last is Screen.Connected -> R.string.remote_lost
        else -> R.string.remote_unreachable
    }

    private fun discover() {
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onStartDiscoveryFailed(type: String, error: Int) = Unit
            override fun onStopDiscoveryFailed(type: String, error: Int) = Unit
            override fun onServiceFound(service: NsdServiceInfo) = resolve(service)
            override fun onServiceLost(service: NsdServiceInfo) =
                mutableTvs.update { found -> found.filterNot { it.name == service.serviceName } }
        }
        runCatching { nsd.discoverServices(RemoteReceiver.SERVICE, NsdManager.PROTOCOL_DNS_SD, listener) }
            .onSuccess { discovery = listener }
    }

    // older Android resolves one service at a time and fails the rest
    @Synchronized
    private fun resolve(service: NsdServiceInfo?) {
        service?.let(unresolved::add)
        if (resolving) return
        val next = unresolved.removeFirstOrNull() ?: return
        resolving = true
        @Suppress("DEPRECATION")
        nsd.resolveService(next, object : NsdManager.ResolveListener {
            override fun onResolveFailed(info: NsdServiceInfo, error: Int) = done()

            override fun onServiceResolved(info: NsdServiceInfo) {
                val host = info.host?.hostAddress
                if (host != null) {
                    val tv = Tv(info.serviceName, host, info.port)
                    mutableTvs.update { found -> found.filterNot { it.name == tv.name } + tv }
                }
                done()
            }
        })
    }

    @Synchronized
    private fun done() {
        resolving = false
        resolve(null)
    }

    override fun onCleared() {
        discovery?.let { runCatching { nsd.stopServiceDiscovery(it) } }
        answer?.complete(false)
        channel?.close()
        sender.shutdown()
    }

    private companion object {
        const val CONNECT_MILLIS = 8_000
        const val HANDSHAKE_MILLIS = 90_000
        const val ANSWER_SECONDS = 80L
    }
}
