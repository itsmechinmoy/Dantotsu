package ani.dantotsu.connections.remote

import org.json.JSONObject
import java.io.IOException

/** A device as it introduces itself, and the key kept for it once paired. */
data class RemoteDevice(val id: String, val name: String)

/** What a pairing needs from the person and from storage, on either side. */
internal interface PairingSide {
    val self: RemoteDevice

    fun keyFor(id: String): ByteArray?

    fun remember(other: RemoteDevice, key: ByteArray)

    /** Shows the code and waits for the person's answer. */
    fun confirm(other: RemoteDevice, code: String): Boolean
}

/**
 * The opening messages of a connection. A paired device proves it holds the kept key. A new one does
 * an ECDH exchange where the phone commits to its key before seeing the TV's, and both screens show
 * a code that the person compares.
 */
internal object RemoteHandshake {
    private const val VERSION = 1

    class Refused(val reason: String) : IOException(reason)

    const val DENIED = "denied"
    const val UNPAIRED = "unpaired"

    fun asTv(channel: RemoteChannel, side: PairingSide): RemoteDevice {
        val tvNonce = RemoteCrypto.random()
        channel.send(hello(side.self).put("nonce", RemoteCrypto.encode(tvNonce)))
        val phone = channel.receive().checkVersion()
        val other = phone.device()
        return if (phone.getString("mode") == "resume") {
            resumeAsTv(channel, side, other, tvNonce, phone.bytes("nonce"))
        } else {
            pairAsTv(channel, side, other, tvNonce, phone.bytes("commit"))
        }
    }

    /** [forgotten] lets the caller drop its key when the TV no longer has this phone. */
    fun asPhone(channel: RemoteChannel, side: PairingSide): RemoteDevice {
        val tv = channel.receive().checkVersion()
        val other = tv.device()
        val tvNonce = tv.bytes("nonce")
        val kept = side.keyFor(other.id)
        if (kept == null) pairAsPhone(channel, side, other, tvNonce) else resumeAsPhone(channel, side, other, tvNonce, kept)
        return other
    }

    private fun resumeAsTv(
        channel: RemoteChannel,
        side: PairingSide,
        other: RemoteDevice,
        tvNonce: ByteArray,
        phoneNonce: ByteArray,
    ): RemoteDevice {
        val kept = side.keyFor(other.id) ?: run {
            channel.send(error(UNPAIRED))
            throw Refused(UNPAIRED)
        }
        channel.send(JSONObject().put("type", "resume"))
        channel.secure(sessionKey(kept, tvNonce, phoneNonce), isPhone = false)
        channel.send(ready())
        channel.receive().expect("ready")
        return other
    }

    private fun resumeAsPhone(
        channel: RemoteChannel,
        side: PairingSide,
        other: RemoteDevice,
        tvNonce: ByteArray,
        kept: ByteArray,
    ) {
        val phoneNonce = RemoteCrypto.random()
        channel.send(hello(side.self).put("mode", "resume").put("nonce", RemoteCrypto.encode(phoneNonce)))
        channel.receive().expect("resume")
        channel.secure(sessionKey(kept, tvNonce, phoneNonce), isPhone = true)
        channel.receive().expect("ready")
        channel.send(ready())
    }

    private fun pairAsTv(
        channel: RemoteChannel,
        side: PairingSide,
        other: RemoteDevice,
        tvNonce: ByteArray,
        commit: ByteArray,
    ): RemoteDevice {
        val keys = RemoteCrypto.keyPair()
        channel.send(JSONObject().put("type", "key").put("key", RemoteCrypto.encode(keys.public.encoded)))
        val reveal = channel.receive().expect("key")
        val phoneKey = reveal.bytes("key")
        val salt = reveal.bytes("salt")
        if (!RemoteCrypto.sha256(phoneKey, salt).contentEquals(commit)) throw IOException("Key does not match")
        val secret = RemoteCrypto.sharedSecret(keys, phoneKey)
        val transcript = transcript(side.self, tvNonce, keys.public.encoded, other, phoneKey, salt)
        channel.secure(RemoteCrypto.hmac(secret, "session".toByteArray(), transcript), isPhone = false)

        val allowed = side.confirm(other, RemoteCrypto.code(secret, transcript))
        // the phone's own answer is already waiting, or arrives while the person reads the code
        channel.receive().expect("confirm")
        if (!allowed) {
            channel.send(error(DENIED))
            throw Refused(DENIED)
        }
        side.remember(other, RemoteCrypto.hmac(secret, "pair".toByteArray(), transcript))
        channel.send(JSONObject().put("type", "paired"))
        return other
    }

    private fun pairAsPhone(channel: RemoteChannel, side: PairingSide, other: RemoteDevice, tvNonce: ByteArray) {
        val keys = RemoteCrypto.keyPair()
        val salt = RemoteCrypto.random()
        val commit = RemoteCrypto.sha256(keys.public.encoded, salt)
        channel.send(hello(side.self).put("mode", "pair").put("commit", RemoteCrypto.encode(commit)))
        val tvKey = channel.receive().expect("key").bytes("key")
        channel.send(
            JSONObject().put("type", "key")
                .put("key", RemoteCrypto.encode(keys.public.encoded))
                .put("salt", RemoteCrypto.encode(salt))
        )
        val secret = RemoteCrypto.sharedSecret(keys, tvKey)
        val transcript = transcript(other, tvNonce, tvKey, side.self, keys.public.encoded, salt)
        channel.secure(RemoteCrypto.hmac(secret, "session".toByteArray(), transcript), isPhone = true)

        if (!side.confirm(other, RemoteCrypto.code(secret, transcript))) throw Refused(DENIED)
        channel.send(JSONObject().put("type", "confirm"))
        channel.receive().expect("paired")
        side.remember(other, RemoteCrypto.hmac(secret, "pair".toByteArray(), transcript))
    }

    private fun transcript(
        tv: RemoteDevice,
        tvNonce: ByteArray,
        tvKey: ByteArray,
        phone: RemoteDevice,
        phoneKey: ByteArray,
        salt: ByteArray,
    ) = RemoteCrypto.sha256(tv.id.toByteArray(), tvNonce, tvKey, phone.id.toByteArray(), phoneKey, salt)

    private fun sessionKey(kept: ByteArray, tvNonce: ByteArray, phoneNonce: ByteArray) =
        RemoteCrypto.hmac(kept, "session".toByteArray(), tvNonce, phoneNonce)

    private fun hello(self: RemoteDevice) =
        JSONObject().put("v", VERSION).put("id", self.id).put("name", self.name)

    private fun ready() = JSONObject().put("type", "ready")

    private fun error(reason: String) = JSONObject().put("type", "error").put("reason", reason)

    private fun JSONObject.checkVersion() = also {
        if (optInt("v") != VERSION) throw IOException("Different remote version")
    }

    private fun JSONObject.device() =
        RemoteDevice(getString("id").take(MAX_ID), getString("name").take(MAX_NAME))

    private fun JSONObject.expect(type: String) = also {
        val got = optString("type")
        if (got == "error") throw Refused(optString("reason"))
        if (got != type) throw IOException("Expected $type, got $got")
    }

    private fun JSONObject.bytes(name: String) = RemoteCrypto.decode(getString(name))

    private const val MAX_ID = 64
    private const val MAX_NAME = 40
}
