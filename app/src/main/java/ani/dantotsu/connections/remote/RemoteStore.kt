package ani.dantotsu.connections.remote

import android.os.Build
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import java.util.UUID

/** This device's identity and the keys of the devices paired with it, one list per role. */
internal class RemoteStore(private val list: PrefName) {

    val self: RemoteDevice
        get() {
            val id = PrefManager.getVal<String>(PrefName.RemoteDeviceId).ifEmpty {
                UUID.randomUUID().toString().also { PrefManager.setVal(PrefName.RemoteDeviceId, it) }
            }
            return RemoteDevice(id, Build.MODEL)
        }

    fun keyFor(id: String): ByteArray? =
        entries().firstOrNull { it.startsWith("$id|") }?.let { RemoteCrypto.decode(it.substringAfter('|')) }

    fun remember(id: String, key: ByteArray) =
        PrefManager.setVal(list, without(id) + "$id|${RemoteCrypto.encode(key)}")

    fun forget(id: String) = PrefManager.setVal(list, without(id))

    fun forgetAll() = PrefManager.setVal(list, emptySet<String>())

    val count get() = entries().size

    private fun without(id: String) = entries().filterNot { it.startsWith("$id|") }.toSet()

    private fun entries(): Set<String> = PrefManager.getVal(list)

    companion object {
        /** Phones this TV accepts. */
        val phones get() = RemoteStore(PrefName.RemotePairedPhones)

        /** TVs this phone can control. */
        val tvs get() = RemoteStore(PrefName.RemotePairedTvs)
    }
}
