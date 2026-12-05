package ani.dantotsu.connections.discord.rpc

/** IDLE -> BINDING -> CONNECTED -> READY, CLOSING on shutdown. */
enum class DiscordRpcState { IDLE, BINDING, CONNECTED, READY, CLOSING }

/** Sends one frame on the live connection; false if nothing accepted it. */
fun interface DiscordRpcTransport {
    fun send(frame: String): Boolean
}

/**
 * Connection state and presence dispatch, free of Android so it can be unit tested.
 * SET_ACTIVITY goes out only after READY; until then only the latest presence is kept.
 * [onBinderLost] only reports whether a rebind is wanted, the caller schedules it.
 */
class DiscordRpcController(
    private val appId: Long,
    private val logger: DiscordRpcLogger = NoopDiscordRpcLogger,
    private val onStateChanged: (DiscordRpcState) -> Unit = {},
    private val onClearAcknowledged: () -> Unit = {},
) {
    @Volatile private var transport: DiscordRpcTransport? = null
    private val lock = Any()

    @Volatile private var state = DiscordRpcState.IDLE
    private var pid = 0

    // Latest wanted presence; pendingClear means "show nothing".
    private var pending: DiscordPresence? = null
    private var pendingClear = false

    // Nonces of frames sent, matched against SET_ACTIVITY responses.
    private val outstandingNonces = mutableSetOf<String>()
    private var clearNonce: String? = null

    fun getState(): DiscordRpcState = state

    fun requestPresence(presence: DiscordPresence) = synchronized(lock) {
        pending = presence
        pendingClear = false
        clearNonce = null
        when (state) {
            DiscordRpcState.IDLE -> setState(DiscordRpcState.BINDING)
            DiscordRpcState.CLOSING -> {
                if (transport != null) {
                    setState(DiscordRpcState.READY)
                    sendSetActivity(presence)
                } else {
                    setState(DiscordRpcState.BINDING)
                }
            }
            DiscordRpcState.READY -> sendSetActivity(presence)
            else -> Unit // sent on READY
        }
    }

    fun clearPresence() = synchronized(lock) {
        pending = null
        pendingClear = true
        if (state == DiscordRpcState.READY) sendClear()
    }

    fun isAwaitingClearAck(): Boolean = synchronized(lock) {
        state == DiscordRpcState.CLOSING && clearNonce != null
    }

    fun shutdown(): Boolean = synchronized(lock) {
        val sentClear = if (state == DiscordRpcState.READY && transport != null) {
            sendClear()
        } else {
            false
        }
        pending = null
        pendingClear = true
        setState(DiscordRpcState.CLOSING)
        sentClear
    }

    fun onEstablishmentTimeout() = synchronized(lock) {
        if (state == DiscordRpcState.CONNECTED || state == DiscordRpcState.BINDING) {
            logger.warn("rpc: no READY in time, giving up this attempt")
            resetLocked()
        }
    }

    fun reset() = synchronized(lock) { resetLocked() }

    fun attachTransport(t: DiscordRpcTransport) = synchronized(lock) { transport = t }

    fun onBinderConnected(pid: Int) = synchronized(lock) {
        if (state == DiscordRpcState.CLOSING) return@synchronized
        this.pid = pid
        outstandingNonces.clear()
        clearNonce = null
        setState(DiscordRpcState.CONNECTED)
    }

    /** True if a presence is still wanted and the caller should try one more bind. */
    fun onBinderLost(): Boolean = synchronized(lock) {
        transport = null
        outstandingNonces.clear()
        clearNonce = null
        if (state == DiscordRpcState.CLOSING || state == DiscordRpcState.IDLE) return@synchronized false
        val needRebind = pending != null && !pendingClear
        if (needRebind) setState(DiscordRpcState.BINDING) else resetLocked()
        needRebind
    }

    fun onFrame(frame: String) {
        val f = DiscordRpcCodec.parseInbound(frame)
        var ackedClear = false
        synchronized(lock) {
            when {
                f.isReady -> {
                    if (state != DiscordRpcState.CONNECTED) {
                        logger.warn("rpc: READY while $state, ignored")
                        return
                    }
                    setState(DiscordRpcState.READY)
                    val p = pending
                    if (!pendingClear && p != null) sendSetActivity(p)
                }

                f.isError -> {
                    f.nonce?.let {
                        outstandingNonces.remove(it)
                        if (it == clearNonce && state == DiscordRpcState.CLOSING) {
                            clearNonce = null
                            ackedClear = true
                        }
                    }
                    logger.warn("rpc: ERROR ${f.errorCode} ${f.errorMessage.orEmpty()}")
                }

                f.isActivityResponse -> {
                    val nonce = f.nonce
                    if (nonce != null && outstandingNonces.remove(nonce)) {
                        logger.log("rpc: SET_ACTIVITY acknowledged")
                        if (nonce == clearNonce && state == DiscordRpcState.CLOSING) {
                            clearNonce = null
                            ackedClear = true
                        }
                    } else {
                        logger.log("rpc: SET_ACTIVITY response with unmatched nonce, ignored")
                    }
                }
            }
        }
        if (ackedClear) {
            onClearAcknowledged()
        }
    }

    private fun setState(s: DiscordRpcState) {
        state = s
        onStateChanged(s)
    }

    private fun resetLocked() {
        transport = null
        pending = null
        pendingClear = false
        outstandingNonces.clear()
        clearNonce = null
        setState(DiscordRpcState.IDLE)
    }

    private fun sendSetActivity(p: DiscordPresence): Boolean =
        send(DiscordRpcCodec.encodeSetActivity(p, pid, appId), "SET_ACTIVITY") != null

    private fun sendClear(): Boolean {
        val nonce = send(DiscordRpcCodec.encodeClear(pid), "CLEAR")
        clearNonce = nonce
        return nonce != null
    }

    private fun send(frame: String, what: String): String? {
        if (transport?.send(frame) != true) {
            logger.warn("rpc: $what dropped (no connection)")
            return null
        }
        val nonce = DiscordRpcCodec.parseInbound(frame).nonce
        nonce?.let {
            if (outstandingNonces.size >= MAX_OUTSTANDING_NONCES) {
                outstandingNonces.remove(outstandingNonces.first())
            }
            outstandingNonces.add(it)
        }
        logger.log("rpc: $what sent")
        return nonce
    }

    private companion object {
        const val MAX_OUTSTANDING_NONCES = 64
    }
}
