package ani.dantotsu.settings

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import ani.dantotsu.ui.theme.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.restartApp
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.components.LabeledField
import ani.dantotsu.ui.components.OutlinedActionButton
import ani.dantotsu.ui.components.SheetSurface
import ani.dantotsu.ui.theme.PoppinsFamily

/** SOCKS5 proxy host, port and optional login. Saving restarts the app when the proxy is on. */
class ProxyDialogFragment : ComposeBottomSheetFragment() {
    private val proxyEnabled: Boolean = PrefManager.getVal<Boolean>(PrefName.EnableSocks5Proxy)

    @Composable
    override fun Content() {
        var host by remember { mutableStateOf(PrefManager.getVal<String>(PrefName.Socks5ProxyHost).orEmpty()) }
        var port by remember { mutableStateOf(PrefManager.getVal<String>(PrefName.Socks5ProxyPort).orEmpty()) }
        var username by remember { mutableStateOf(PrefManager.getVal<String>(PrefName.Socks5ProxyUsername).orEmpty()) }
        var password by remember { mutableStateOf(PrefManager.getVal<String>(PrefName.Socks5ProxyPassword).orEmpty()) }
        var auth by remember { mutableStateOf(PrefManager.getVal<Boolean>(PrefName.ProxyAuthEnabled)) }

        SheetSurface(handle = false) {
          Box(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(MaterialTheme.padding.extraLarge)) {
                Text(
                    stringResource(R.string.socks5),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp),
                    modifier = Modifier.padding(horizontal = 16.dp).height(54.dp).wrapContentHeight(Alignment.CenterVertically),
                )
                Row(Modifier.fillMaxWidth().padding(top = 16.dp)) {
                    LabeledField(
                        host, { host = it }, stringResource(R.string.host),
                        Modifier.weight(5f).padding(end = 8.dp),
                        icon = R.drawable.ic_round_dns_24, keyboardType = KeyboardType.Uri,
                    )
                    LabeledField(
                        port, { port = it }, stringResource(R.string.port),
                        Modifier.weight(3f),
                        icon = R.drawable.network_node_24, keyboardType = KeyboardType.Number,
                    )
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = auth,
                        onCheckedChange = {
                            auth = it
                            PrefManager.setVal(PrefName.ProxyAuthEnabled, it)
                        },
                    )
                    Text(
                        stringResource(R.string.authentication),
                        color = MaterialTheme.colorScheme.onSurface,
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                    )
                }
                LabeledField(
                    username, { username = it }, stringResource(R.string.username),
                    Modifier.fillMaxWidth().padding(top = 10.dp),
                    icon = R.drawable.ic_round_person_24, enabled = auth,
                )
                LabeledField(
                    password, { password = it }, stringResource(R.string.password),
                    Modifier.fillMaxWidth().padding(top = 16.dp),
                    icon = R.drawable.vpn_key_24, enabled = auth, password = true,
                )
                OutlinedActionButton(stringResource(R.string.save), Modifier.padding(top = 16.dp)) {
                    PrefManager.setVal(PrefName.Socks5ProxyHost, host)
                    PrefManager.setVal(PrefName.Socks5ProxyPort, port)
                    PrefManager.setVal(PrefName.Socks5ProxyUsername, username)
                    PrefManager.setVal(PrefName.Socks5ProxyPassword, password)
                    dismiss()
                    if (proxyEnabled) activity?.restartApp()
                }
            }
            // the old layout drew the grab handle over the content, 14dp from the top
            Box(
                Modifier.align(Alignment.TopCenter).padding(top = 14.dp).size(width = 32.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.primary),
            )
          }
        }
    }
}
