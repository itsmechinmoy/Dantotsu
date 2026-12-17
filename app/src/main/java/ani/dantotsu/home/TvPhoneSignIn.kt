package ani.dantotsu.home

import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.connections.remote.RemoteReceiver
import ani.dantotsu.ui.theme.PoppinsFamily
import io.nayuki.qrcodegen.QrCode
import kotlinx.coroutines.delay
import java.net.Inet4Address

/** Where a phone can reach this TV, and the link its QR code carries. */
private data class PairTarget(val host: String, val port: Int) {
    val address get() = if (port == RemoteReceiver.PORT) host else "$host:$port"

    fun link(name: String): String = Uri.Builder().scheme("dantotsu").authority("pair")
        .appendQueryParameter("host", host)
        .appendQueryParameter("port", port.toString())
        .appendQueryParameter("name", name)
        .build().toString()
}

/**
 * The TV half of the sign-in screen: scan the code with the phone, pair over the phone remote and
 * send the phone's sign-ins. The remote listens while this shows, even with its setting off.
 */
@Composable
internal fun TvPhoneSignIn(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    DisposableEffect(Unit) {
        RemoteReceiver.signInScreenOpen = true
        onDispose { RemoteReceiver.signInScreenOpen = false }
    }
    // the server starts a moment after the screen, and the network can change while it shows
    val target by produceState<PairTarget?>(null) {
        while (true) {
            val host = localAddress(context)
            val port = RemoteReceiver.port
            value = if (host != null && port != null) PairTarget(host, port) else null
            delay(2_000)
        }
    }
    Column(modifier.width(430.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.tv_sign_in_title), style = bold(22), color = MaterialTheme.colorScheme.onBackground)
        Text(stringResource(R.string.tv_sign_in_steps), color = MaterialTheme.colorScheme.onSurfaceVariant)
        val now = target
        if (now == null) {
            Text(stringResource(R.string.tv_sign_in_offline), color = MaterialTheme.colorScheme.error)
        } else {
            val name = "Dantotsu ${android.os.Build.MODEL}"
            QrPanel(remember(now) { now.link(name) })
            Text(
                stringResource(R.string.tv_sign_in_address, now.address), style = bold(20),
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** Dark modules on white with a quiet zone, which every phone camera reads, whatever the app theme. */
@Composable
private fun QrPanel(text: String) {
    val qr = remember(text) { QrCode.encodeText(text, QrCode.Ecc.MEDIUM) }
    Box(
        Modifier.clip(RoundedCornerShape(16.dp)).background(Color.White).padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(168.dp)) {
            val cell = size.width / qr.size
            for (y in 0 until qr.size) {
                for (x in 0 until qr.size) {
                    if (qr.getModule(x, y)) {
                        drawRect(Color.Black, Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
                    }
                }
            }
        }
    }
}

private fun localAddress(context: Context): String? {
    val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return null
    val links = connectivity.getLinkProperties(connectivity.activeNetwork) ?: return null
    return links.linkAddresses.map { it.address }
        .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }?.hostAddress
}

private fun bold(size: Int) = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = size.sp)
