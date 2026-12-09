package ani.dantotsu

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.core.content.getSystemService

private val ONLINE_TRANSPORTS = intArrayOf(
    NetworkCapabilities.TRANSPORT_BLUETOOTH,
    NetworkCapabilities.TRANSPORT_CELLULAR,
    NetworkCapabilities.TRANSPORT_ETHERNET,
    NetworkCapabilities.TRANSPORT_LOWPAN,
    NetworkCapabilities.TRANSPORT_USB,
    NetworkCapabilities.TRANSPORT_VPN,
    NetworkCapabilities.TRANSPORT_WIFI,
    NetworkCapabilities.TRANSPORT_WIFI_AWARE,
)

private val UNMETERED_TRANSPORTS = intArrayOf(
    NetworkCapabilities.TRANSPORT_WIFI,
    NetworkCapabilities.TRANSPORT_ETHERNET,
    NetworkCapabilities.TRANSPORT_WIFI_AWARE,
)

private fun Context.activeCapabilities(): NetworkCapabilities? = runCatching {
    getSystemService<ConnectivityManager>()?.let { it.getNetworkCapabilities(it.activeNetwork) }
}.getOrNull()

/** minSdk is 26, so the NetworkCapabilities API is always available. */
fun isOnline(context: Context): Boolean =
    context.activeCapabilities()?.let { cap -> ONLINE_TRANSPORTS.any(cap::hasTransport) } ?: false

fun isWifiConnected(context: Context): Boolean =
    context.activeCapabilities()?.let { cap -> UNMETERED_TRANSPORTS.any(cap::hasTransport) } ?: false
