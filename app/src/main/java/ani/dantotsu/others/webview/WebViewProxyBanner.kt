package ani.dantotsu.others.webview

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.ui.components.AppSwitch
import ani.dantotsu.ui.theme.PoppinsFamily
import eu.kanade.tachiyomi.network.WebViewProxy

/**
 * Manages acquiring [WebViewProxy] when [proxyEnabled] is true and signaling when the WebView
 * can load (or reload after toggling on).
 */
@Composable
internal fun rememberWebViewProxyReady(
    proxyEnabled: Boolean,
    onBecameEnabled: () -> Unit,
): Boolean {
    var isReady by remember(proxyEnabled) { mutableStateOf(!proxyEnabled) }
    var wasEnabled by remember { mutableStateOf(proxyEnabled) }

    DisposableEffect(proxyEnabled) {
        if (!proxyEnabled) {
            isReady = true
            if (wasEnabled) {
                wasEnabled = false
                onBecameEnabled()
            }
            return@DisposableEffect onDispose {}
        }
        val handle = WebViewProxy.acquire { isReady = true }
        onDispose { handle.close() }
    }

    LaunchedEffect(proxyEnabled, isReady) {
        if (proxyEnabled && isReady && !wasEnabled) {
            wasEnabled = true
            onBecameEnabled()
        }
    }

    return isReady
}

/**
 * Expandable info popup shown below the WebView top bar explaining Cloudflare clearance solving
 * and offering the opt-in WebView Proxy toggle.
 */
@Composable
internal fun WebViewProxyInfoBanner(
    visible: Boolean,
    proxyEnabled: Boolean,
    onToggleProxy: (Boolean) -> Unit,
    onClearCookies: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
        modifier = modifier,
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(16.dp),
            tonalElevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painterResource(R.drawable.ic_round_info_24),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.webview_cloudflare_info_title),
                        color = MaterialTheme.colorScheme.onSurface,
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.webview_cloudflare_info_body),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = TextStyle(fontFamily = PoppinsFamily, fontSize = 12.sp, lineHeight = 17.sp),
                )
                Spacer(Modifier.height(10.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .focusable()
                        .clickable { onToggleProxy(!proxyEnabled) },
                ) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                stringResource(R.string.webview_proxy),
                                color = MaterialTheme.colorScheme.onSurface,
                                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp),
                            )
                            Text(
                                stringResource(R.string.webview_proxy_toggle_desc),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = TextStyle(fontFamily = PoppinsFamily, fontSize = 11.sp, lineHeight = 15.sp),
                            )
                        }
                        AppSwitch(checked = proxyEnabled, onCheckedChange = null)
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onClearCookies) {
                        Text(
                            stringResource(R.string.webview_clear_cookies),
                            style = TextStyle(fontFamily = PoppinsFamily, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                        )
                    }
                    TextButton(onClick = onDismiss) {
                        Text(
                            stringResource(R.string.webview_dismiss),
                            style = TextStyle(fontFamily = PoppinsFamily, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                        )
                    }
                }
            }
        }
    }
}
