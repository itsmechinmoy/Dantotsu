/*
 * Adapted from Anikku (komikku-app/anikku#376), Apache License 2.0.
 */
package eu.kanade.tachiyomi.network

import android.net.ConnectivityManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import ani.dantotsu.App
import ani.dantotsu.currContext
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.Logger
import okhttp3.Dns
import okhttp3.Interceptor
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Opt-in local HTTP CONNECT proxy used while a Cloudflare-solving WebView is open so the
 * WebView connects using the same IP address family (IPv4 vs IPv6) as OkHttp and stays off QUIC.
 *
 * Only acquired when [PrefName.WebViewProxyEnabled] is enabled or toggled on from a WebView.
 */
object WebViewProxy {

    private const val READY_TIMEOUT_MS = 5_000L
    private const val TUNNEL_GRACE_MS = 30_000L
    private const val MAX_RECORDED_HOSTS = 256

    private val mainHandler = Handler(Looper.getMainLooper())
    private val mainExecutor = Executor { mainHandler.post(it) }

    // Main-thread state guarded by mainHandler/mainExecutor
    private val holders = mutableSetOf<Holder>()
    private var server: TunnelServer? = null
    private var isReady = false
    private var generation = 0L

    private val okHttpAddresses: MutableMap<String, InetAddress> = Collections.synchronizedMap(
        object : LinkedHashMap<String, InetAddress>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, InetAddress>?) =
                size > MAX_RECORDED_HOSTS
        },
    )

    /** Records the IP address of each direct OkHttp route so the proxy prefers the same family. */
    val okHttpAddressRecorder = Interceptor { chain ->
        val route = chain.connection()?.route()
        val address = route?.socketAddress?.address
        if (route?.proxy?.type() == Proxy.Type.DIRECT && address != null) {
            okHttpAddresses[chain.request().url.host] = address
        }
        chain.proceed(chain.request())
    }

    /**
     * Holds the proxy override until the returned [Closeable] is closed.
     * Invokes [onReady] on the main thread once active, bypassed, or after [READY_TIMEOUT_MS].
     */
    fun acquire(onReady: () -> Unit): Closeable {
        val holder = Holder(onReady)
        runOnMain {
            if (holder.isClosed) return@runOnMain
            holders += holder
            if (holders.size == 1) start()
            if (isReady) holder.notifyReady()
            mainHandler.postDelayed({ holder.notifyReady() }, READY_TIMEOUT_MS)
        }
        return holder
    }

    /** Blocking variant of [acquire] for background OkHttp interceptors; never call on main thread. */
    fun acquireBlocking(): Closeable {
        val latch = CountDownLatch(1)
        val holder = acquire { latch.countDown() }
        try {
            latch.await(READY_TIMEOUT_MS + 1_000L, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            holder.close()
            throw e
        }
        return holder
    }

    private fun release(holder: Holder) {
        if (holders.remove(holder) && holders.isEmpty()) stop()
    }

    private fun start() {
        val startGen = ++generation
        isReady = false
        val isSupported = try {
            WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)
        } catch (e: Throwable) {
            Logger.log("WebViewProxy: failed proxy support check: ${e.message}")
            false
        }
        if (!isSupported || hasSystemOrSocksProxy()) {
            markReady()
            return
        }

        val newServer = try {
            TunnelServer(
                dns = { Injekt.get<NetworkHelper>().client.dns },
                okHttpAddress = okHttpAddresses::get,
            )
        } catch (e: Exception) {
            Logger.log("WebViewProxy: failed to start tunnel server: ${e.message}")
            markReady()
            return
        }
        server = newServer

        val config = ProxyConfig.Builder()
            .addProxyRule(newServer.address, ProxyConfig.MATCH_HTTPS)
            .build()
        try {
            ProxyController.getInstance().setProxyOverride(config, mainExecutor) {
                if (generation == startGen && server === newServer) markReady()
            }
        } catch (e: Exception) {
            Logger.log("WebViewProxy: setProxyOverride failed: ${e.message}")
            if (server === newServer) server = null
            newServer.close()
            markReady()
        }
    }

    private fun stop() {
        val stopGen = ++generation
        isReady = false
        val oldServer = server ?: return
        server = null
        try {
            ProxyController.getInstance().clearProxyOverride(mainExecutor) {
                // Only retire oldServer; a newer generation may already have installed a fresh proxy.
                if (generation >= stopGen) {
                    oldServer.stopAccepting()
                    mainHandler.postDelayed({ oldServer.close() }, TUNNEL_GRACE_MS)
                }
            }
        } catch (e: Exception) {
            Logger.log("WebViewProxy: clearProxyOverride failed: ${e.message}")
            oldServer.close()
        }
    }

    private fun hasSystemOrSocksProxy(): Boolean {
        if (PrefManager.getVal<Boolean>(PrefName.EnableSocks5Proxy)) return true
        return try {
            val ctx = App.context ?: currContext()?.applicationContext
            val networkProxy = ctx?.getSystemService(ConnectivityManager::class.java)?.defaultProxy
            val hasNetworkProxy = networkProxy != null &&
                (!networkProxy.host.isNullOrEmpty() || networkProxy.pacFileUrl != Uri.EMPTY)
            hasNetworkProxy ||
                ProxySelector.getDefault()?.select(URI("https://example.com"))
                    .orEmpty()
                    .any { it.type() != Proxy.Type.DIRECT }
        } catch (e: Exception) {
            Logger.log("WebViewProxy: failed system proxy check: ${e.message}")
            false
        }
    }

    private fun markReady() {
        isReady = true
        holders.toList().forEach { it.notifyReady() }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else mainHandler.post(block)
    }

    private class Holder(private val onReady: () -> Unit) : Closeable {
        private val closed = AtomicBoolean(false)
        val isClosed get() = closed.get()
        private var isNotified = false

        fun notifyReady() {
            if (isNotified || isClosed) return
            isNotified = true
            onReady()
        }

        override fun close() {
            if (closed.compareAndSet(false, true)) runOnMain { release(this) }
        }
    }
}

internal class TunnelServer(
    private val dns: () -> Dns,
    private val okHttpAddress: (host: String) -> InetAddress?,
    private val isAllowedTarget: (InetAddress) -> Boolean = { !it.isOnDevice() },
    maxConnections: Int = MAX_CONNECTIONS,
) : Closeable {

    private val serverSocket = ServerSocket(0, 50, InetAddress.getByName(LOOPBACK))
    private val sockets: MutableSet<Socket> = ConcurrentHashMap.newKeySet()
    private val freeConnections = Semaphore(maxConnections)
    private val executor: ExecutorService = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "WebViewProxy").apply { isDaemon = true }
    }

    val address: String = "$LOOPBACK:${serverSocket.localPort}"

    init {
        executor.execute(::acceptLoop)
    }

    private fun acceptLoop() {
        while (!serverSocket.isClosed) {
            val client = try {
                serverSocket.accept()
            } catch (_: IOException) {
                break
            }
            if (!freeConnections.tryAcquire()) {
                client.closeQuietly()
                continue
            }
            try {
                executor.execute {
                    try {
                        handle(client)
                    } finally {
                        freeConnections.release()
                    }
                }
            } catch (_: Exception) {
                freeConnections.release()
                client.closeQuietly()
                break
            }
        }
    }

    private fun handle(client: Socket) {
        sockets += client
        var upstream: Socket? = null
        try {
            client.soTimeout = HEADER_TIMEOUT_MS
            val (host, port) = client.getInputStream().readConnectTarget() ?: run {
                client.reply("405 Method Not Allowed")
                client.closeTracked()
                return
            }

            val remote = connectAllowedTarget(client, host, port) ?: return
            upstream = remote
            sockets += remote

            client.reply("200 Connection established")
            client.soTimeout = 0
            client.tcpNoDelay = true

            val tunnel = Tunnel(client, remote)
            executor.execute { tunnel.relay(remote, client) }
            tunnel.relay(client, remote)
        } catch (_: Exception) {
            client.closeTracked()
            upstream?.closeTracked()
        }
    }

    private fun connectAllowedTarget(client: Socket, host: String, port: Int): Socket? {
        val addresses = resolve(host)
        if (addresses == null) {
            client.reply("502 Bad Gateway")
            client.closeTracked()
            return null
        }
        val allowed = addresses.filter(isAllowedTarget)
        if (allowed.isEmpty()) {
            client.reply("403 Forbidden")
            client.closeTracked()
            return null
        }
        val remote = connect(allowed, port)
        if (remote == null) {
            client.reply("502 Bad Gateway")
            client.closeTracked()
        }
        return remote
    }

    private fun resolve(host: String): List<InetAddress>? = try {
        if (host.contains(':') || IPV4_REGEX.matches(host)) {
            listOf(InetAddress.getByName(host))
        } else {
            dns().lookup(host).orderLikeOkHttp(okHttpAddress(host))
        }
    } catch (_: Exception) {
        null
    }

    private fun connect(addresses: List<InetAddress>, port: Int): Socket? {
        addresses.forEachIndexed { index, address ->
            val socket = Socket()
            try {
                socket.tcpNoDelay = true
                val timeout = if (index < addresses.lastIndex) FALLBACK_CONNECT_TIMEOUT_MS else CONNECT_TIMEOUT_MS
                socket.connect(InetSocketAddress(address, port), timeout)
                return socket
            } catch (_: IOException) {
                socket.closeQuietly()
            }
        }
        return null
    }

    private inner class Tunnel(private val client: Socket, private val upstream: Socket) {
        private val finished = AtomicInteger(0)

        fun relay(from: Socket, to: Socket) {
            try {
                val input = from.getInputStream()
                val output = to.getOutputStream()
                val buffer = ByteArray(BUFFER_SIZE)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                }
                to.shutdownOutput()
                if (finished.incrementAndGet() == 2) closeBoth()
            } catch (_: IOException) {
                closeBoth()
            }
        }

        private fun closeBoth() {
            client.closeTracked()
            upstream.closeTracked()
        }
    }

    private fun Socket.reply(status: String) {
        getOutputStream().apply {
            write("HTTP/1.1 $status\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
            flush()
        }
    }

    private fun Socket.closeTracked() {
        sockets -= this
        closeQuietly()
    }

    fun stopAccepting() {
        serverSocket.closeQuietly()
    }

    override fun close() {
        serverSocket.closeQuietly()
        sockets.forEach { it.closeQuietly() }
        sockets.clear()
        executor.shutdown()
    }

    companion object {
        private const val LOOPBACK = "127.0.0.1"
        private const val MAX_CONNECTIONS = 128
        private const val HEADER_TIMEOUT_MS = 10_000
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val FALLBACK_CONNECT_TIMEOUT_MS = 3_000
        private const val MAX_HEADER_SIZE = 16 * 1024
        private const val BUFFER_SIZE = 16 * 1024
        private val IPV4_REGEX = Regex("""\d{1,3}(\.\d{1,3}){3}""")

        private fun InputStream.readConnectTarget(): Pair<String, Int>? {
            val head = StringBuilder()
            while (!head.endsWith("\r\n\r\n")) {
                val byte = read()
                if (byte < 0 || head.length >= MAX_HEADER_SIZE) return null
                head.append(byte.toChar())
            }
            val parts = head.substring(0, head.indexOf("\r\n")).split(' ')
            if (parts.size != 3 || parts[0] != "CONNECT") return null
            val authority = parts[1]
            val separator = authority.lastIndexOf(':')
            if (separator <= 0) return null
            val host = authority.substring(0, separator).removePrefix("[").removeSuffix("]")
            val port = authority.substring(separator + 1).toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            return host to port
        }

        private fun InetAddress.isOnDevice() =
            isLoopbackAddress || isAnyLocalAddress || isLinkLocalAddress || isMulticastAddress

        private fun Closeable.closeQuietly() {
            try {
                close()
            } catch (_: Exception) {
            }
        }
    }
}

internal fun List<InetAddress>.orderLikeOkHttp(okHttpAddress: InetAddress?): List<InetAddress> {
    val (ipv6, ipv4) = partition { it is Inet6Address }
    val interleaved = buildList(size) {
        for (index in 0 until maxOf(ipv6.size, ipv4.size)) {
            ipv6.getOrNull(index)?.let(::add)
            ipv4.getOrNull(index)?.let(::add)
        }
    }
    if (okHttpAddress == null) return interleaved
    val isOkHttpIpv6 = okHttpAddress is Inet6Address
    return interleaved.sortedWith(
        compareBy({ it is Inet6Address != isOkHttpIpv6 }, { it != okHttpAddress }),
    )
}
