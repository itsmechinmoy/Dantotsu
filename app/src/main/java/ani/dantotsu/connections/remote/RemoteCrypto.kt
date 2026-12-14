package ani.dantotsu.connections.remote

import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** The pieces of the pairing: an ECDH exchange, hashes over it, and the code both screens show. */
internal object RemoteCrypto {
    private val random = SecureRandom()

    fun random(bytes: Int = 32) = ByteArray(bytes).also(random::nextBytes)

    fun keyPair(): KeyPair = KeyPairGenerator.getInstance("EC").run {
        initialize(ECGenParameterSpec("secp256r1"), random)
        generateKeyPair()
    }

    fun sharedSecret(own: KeyPair, otherPublicKey: ByteArray): ByteArray =
        KeyAgreement.getInstance("ECDH").run {
            init(own.private)
            doPhase(KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(otherPublicKey)), true)
            generateSecret()
        }

    /** Each part goes in with its length, so no two lists of parts hash alike. */
    fun sha256(vararg parts: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(joined(parts))

    fun hmac(key: ByteArray, vararg parts: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(key, "HmacSHA256"))
        doFinal(joined(parts))
    }

    /** Six digits from the secret. They only match if nobody swapped a key on the way. */
    fun code(secret: ByteArray, transcript: ByteArray): String {
        val number = ByteBuffer.wrap(hmac(secret, "code".toByteArray(), transcript)).int
        return (Math.floorMod(number, CODES)).toString().padStart(CODE_DIGITS, '0')
    }

    fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    fun decode(text: String): ByteArray = Base64.getDecoder().decode(text)

    private fun joined(parts: Array<out ByteArray>): ByteArray {
        val buffer = ByteBuffer.allocate(parts.sumOf { Int.SIZE_BYTES + it.size })
        parts.forEach { buffer.putInt(it.size).put(it) }
        return buffer.array()
    }

    private const val CODES = 1_000_000
    private const val CODE_DIGITS = 6
}
