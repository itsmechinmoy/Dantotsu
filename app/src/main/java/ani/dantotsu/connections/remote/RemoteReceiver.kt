package ani.dantotsu.connections.remote

import android.app.Activity
import android.app.Application
import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import ani.dantotsu.R
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.util.Logger
import ani.dantotsu.startMainActivity
import ani.dantotsu.util.AlertDialogBuilder
import ani.dantotsu.util.customAlertDialog
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.IOException
import java.lang.ref.WeakReference
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * The TV's end of the phone remote. It listens on the local network only while the setting is on and
 * the app is in front, and takes presses only from phones the person has paired.
 */
object RemoteReceiver : Application.ActivityLifecycleCallbacks {
    const val SERVICE = "_dantotsu-remote._tcp."
    const val PORT = 47113

    private const val MAX_CLIENTS = 4
    private const val HANDSHAKE_MILLIS = 90_000
    private const val ANSWER_SECONDS = 60L
    private const val STOP_DELAY_MILLIS = 2_000L
    private const val AFTER_DENIAL_MILLIS = 10_000L

    private lateinit var app: Context
    private val main = Handler(Looper.getMainLooper())
    private var front = WeakReference<Activity>(null)
    private var started = 0

    private var server: ServerSocket? = null
    private var registration: NsdManager.RegistrationListener? = null
    private val clients = Collections.synchronizedSet(mutableSetOf<Socket>())
    private val pairing = AtomicBoolean()

    @Volatile
    private var deniedAt = -AFTER_DENIAL_MILLIS

    // a rotation or screen change stops one activity before the next starts
    private val stopLater = Runnable { if (started == 0) stop() }

    fun install(application: Application) {
        app = application
        application.registerActivityLifecycleCallbacks(this)
    }

    /** While a TV sign-in screen is showing it listens even with the setting off. */
    @Volatile
    var signInScreenOpen = false
        set(value) {
            field = value
            main.post { refresh() }
        }

    /** Call after the setting changes. */
    fun refresh() {
        val wanted = started > 0 && (signInScreenOpen || PrefManager.getVal<Boolean>(PrefName.PhoneRemoteReceiver))
        if (wanted) start() else stop()
    }

    /** The port phones should connect to, while listening. */
    val port: Int? get() = server?.localPort

    private fun start() {
        if (server != null) return
        val socket = runCatching { ServerSocket(PORT) }.recoverCatching { ServerSocket(0) }
            .onFailure { Logger.log("Phone remote could not listen: $it") }
            .getOrNull() ?: return
        server = socket
        announce(socket.localPort)
        thread(name = "phone-remote", isDaemon = true) {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: continue
                if (clients.size >= MAX_CLIENTS) client.close() else serve(client)
            }
        }
    }

    private fun stop() {
        val socket = server ?: return
        server = null
        runCatching { socket.close() }
        synchronized(clients) { clients.forEach { runCatching { it.close() } } }
        registration?.let { runCatching { nsd().unregisterService(it) } }
        registration = null
    }

    private fun nsd() = app.getSystemService(NsdManager::class.java)

    private fun announce(port: Int) {
        val info = NsdServiceInfo().apply {
            serviceName = "Dantotsu ${RemoteStore.phones.self.name}"
            serviceType = SERVICE
            setPort(port)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = Unit
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, error: Int) = Unit
            override fun onRegistrationFailed(info: NsdServiceInfo, error: Int) =
                Logger.log("Phone remote not announced: $error")
        }
        registration = listener
        runCatching { nsd().registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
            .onFailure { Logger.log("Phone remote not announced: $it") }
    }

    private fun serve(socket: Socket) {
        clients.add(socket)
        thread(name = "phone-remote-client", isDaemon = true) {
            runCatching {
                RemoteChannel(socket).use { channel ->
                    channel.timeout(HANDSHAKE_MILLIS)
                    val phone = RemoteHandshake.asTv(channel, side)
                    channel.timeout(0)
                    main.post { snackString(app.getString(R.string.remote_phone_connected, phone.name)) }
                    while (true) obey(channel, phone, channel.receive())
                }
            }.onFailure { Logger.log("Phone remote disconnected: $it") }
            clients.remove(socket)
        }
    }

    private fun obey(channel: RemoteChannel, phone: RemoteDevice, message: JSONObject) {
        val type = message.optString("type")
        // sign-ins wait for the person's answer, so they run on this phone's own thread
        when (type) {
            "account" -> return signIn(channel, phone, message)
            "mal_code" -> return finishMal(message)
        }
        val code = message.optInt("code")
        val text = message.optString("text")
        main.post {
            val activity = front.get() ?: return@post
            runCatching {
                when (type) {
                    "key" -> RemoteInput.press(activity, code)
                    "text" -> RemoteInput.type(activity, text)
                }
            }.onFailure { Logger.log("Phone remote press failed: $it") }
        }
    }

    private fun signIn(channel: RemoteChannel, phone: RemoteDevice, message: JSONObject) {
        val names = RemoteAccounts.describe(message)
        if (names.isEmpty()) return
        if (!askToSignIn(phone, names)) {
            channel.send(JSONObject().put("type", "account_no"))
            return
        }
        runCatching { RemoteAccounts.save(message) }.onFailure { Logger.log("Phone sign-in not saved: $it") }
        val reply = JSONObject().put("type", "account_ok")
        if (RemoteAccounts.wantsMal(message)) {
            reply.put("mal_url", RemoteMalLogin.begin())
            main.post { snackString(app.getString(R.string.remote_account_mal_wait)) }
        } else {
            restartSignedIn()
        }
        channel.send(reply)
    }

    private fun finishMal(message: JSONObject) {
        val signedIn = runBlocking {
            RemoteMalLogin.finish(message.optString("code"), message.optString("state"))
        }
        if (!signedIn) main.post { snackString(app.getString(R.string.remote_account_mal_failed)) }
        restartSignedIn()
    }

    // the app starts again so every screen loads as the new account, like after a browser sign-in
    private fun restartSignedIn() = main.post {
        val activity = front.get() ?: return@post
        snackString(app.getString(R.string.remote_account_done))
        startMainActivity(activity)
    }

    private fun askToSignIn(phone: RemoteDevice, names: List<String>): Boolean = answer { activity, complete ->
        activity.customAlertDialog().apply {
            setTitle(R.string.remote_account_title)
            setMessage(R.string.remote_account_message, phone.name, names.joinToString("\n"))
            setCancelable(false)
            setPosButton(R.string.remote_account_sign_in) { complete(true) }
            setNegButton(R.string.cancel) { complete(false) }
        }
    }

    private val side = object : PairingSide {
        override val self get() = RemoteStore.phones.self

        override fun keyFor(id: String) = RemoteStore.phones.keyFor(id)

        override fun remember(other: RemoteDevice, key: ByteArray) = RemoteStore.phones.remember(other.id, key)

        override fun confirm(other: RemoteDevice, code: String): Boolean {
            // one question at a time, and a refused phone cannot ask again straight away
            if (SystemClock.elapsedRealtime() - deniedAt < AFTER_DENIAL_MILLIS) return false
            if (!pairing.compareAndSet(false, true)) return false
            return try {
                ask(other, code).also { if (!it) deniedAt = SystemClock.elapsedRealtime() }
            } finally {
                pairing.set(false)
            }
        }
    }

    private fun ask(phone: RemoteDevice, code: String): Boolean = answer { activity, complete ->
        activity.customAlertDialog().apply {
            setTitle(R.string.remote_pair_title)
            setMessage(R.string.remote_pair_message, phone.name, code)
            setCancelable(false)
            setPosButton(R.string.remote_allow) { complete(true) }
            setNegButton(R.string.cancel) { complete(false) }
        }
    }

    /** Shows the dialog [build] makes on the TV and waits for a yes or no; no answer in time is a no. */
    private fun answer(build: (Activity, (Boolean) -> Unit) -> AlertDialogBuilder): Boolean {
        val answer = CompletableFuture<Boolean>()
        var close: () -> Unit = {}
        main.post {
            val activity = front.get()
            if (activity == null || activity.isFinishing) {
                answer.complete(false)
                return@post
            }
            build(activity) { answer.complete(it) }.apply {
                attach { dialog -> close = { dialog.dismiss() } }
                show()
            }
        }
        return runCatching { answer.get(ANSWER_SECONDS, TimeUnit.SECONDS) }.getOrElse {
            main.post { runCatching { close() } }
            false
        }
    }

    override fun onActivityStarted(activity: Activity) {
        front = WeakReference(activity)
        started++
        main.removeCallbacks(stopLater)
        refresh()
    }

    override fun onActivityResumed(activity: Activity) {
        front = WeakReference(activity)
    }

    override fun onActivityStopped(activity: Activity) {
        started = (started - 1).coerceAtLeast(0)
        if (started == 0) main.postDelayed(stopLater, STOP_DELAY_MILLIS)
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
