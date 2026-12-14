package ani.dantotsu.connections.remote

import org.json.JSONObject
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.Socket
import java.nio.ByteBuffer
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Length-prefixed messages over a socket. After [secure] every message is AES-GCM sealed with a key
 * per direction and a running counter as the nonce, so a changed, replayed or reordered one fails.
 */
internal class RemoteChannel(private val socket: Socket) : Closeable {
    private val input = DataInputStream(socket.getInputStream().buffered())
    private val output = DataOutputStream(socket.getOutputStream().buffered())
    private var sealing: Direction? = null
    private var opening: Direction? = null

    private class Direction(key: ByteArray) {
        private val key = SecretKeySpec(key, "AES")
        private var count = 0L

        fun run(mode: Int, data: ByteArray): ByteArray {
            val nonce = ByteBuffer.allocate(NONCE_BYTES).putLong(NONCE_BYTES - Long.SIZE_BYTES, count++).array()
            return Cipher.getInstance("AES/GCM/NoPadding").run {
                init(mode, key, GCMParameterSpec(TAG_BITS, nonce))
                doFinal(data)
            }
        }
    }

    fun secure(sessionKey: ByteArray, isPhone: Boolean) {
        val fromPhone = Direction(RemoteCrypto.hmac(sessionKey, "phone".toByteArray()))
        val fromTv = Direction(RemoteCrypto.hmac(sessionKey, "tv".toByteArray()))
        sealing = if (isPhone) fromPhone else fromTv
        opening = if (isPhone) fromTv else fromPhone
    }

    /** How long [receive] may wait; 0 waits for ever. */
    fun timeout(millis: Int) {
        socket.soTimeout = millis
    }

    @Synchronized
    fun send(message: JSONObject) {
        val plain = message.toString().toByteArray()
        val frame = sealing?.run(Cipher.ENCRYPT_MODE, plain) ?: plain
        output.writeInt(frame.size)
        output.write(frame)
        output.flush()
    }

    fun receive(): JSONObject {
        val size = input.readInt()
        if (size !in 1..MAX_FRAME) throw IOException("Bad frame size $size")
        val frame = ByteArray(size).also { input.readFully(it) }
        val plain = opening?.run(Cipher.DECRYPT_MODE, frame) ?: frame
        return JSONObject(String(plain))
    }

    override fun close() {
        runCatching { socket.close() }
    }

    private companion object {
        const val MAX_FRAME = 16 * 1024
        const val NONCE_BYTES = 12
        const val TAG_BITS = 128
    }
}
