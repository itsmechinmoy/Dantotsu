package ani.dantotsu.connections.remote

import android.content.Intent
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.browser.customtabs.CustomTabsIntent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.initActivity
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.snackString
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.components.ScreenTopBar
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import ani.dantotsu.util.customAlertDialog
import androidx.core.net.toUri

/** The phone as a remote for Dantotsu on a TV. */
class PhoneRemoteActivity : AppCompatActivity() {
    private val model: PhoneRemoteViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        if (savedInstanceState == null) connectFromLink(intent)
        setContent {
            DantotsuTheme {
                Column(
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
                        .navigationBarsPadding().imePadding(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    ScreenTopBar(getString(R.string.remote_title), onBack = { onBackPressedDispatcher.onBackPressed() })
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                        val minBodyHeight = maxHeight
                        Column(
                            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Content(minBodyHeight)
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        connectFromLink(intent)
    }

    override fun onResume() {
        super.onResume()
        // back from MAL's page, where the person signed the TV in
        model.sendMalCode()
    }

    /** A TV's QR code opens dantotsu://pair?host=…&port=…&name=…, which connects straight to it. */
    private fun connectFromLink(intent: Intent?) {
        val link = intent?.data?.takeIf { it.scheme == "dantotsu" && it.host == "pair" } ?: return
        val host = link.getQueryParameter("host")?.takeIf { it.isNotBlank() } ?: return
        val port = link.getQueryParameter("port")?.toIntOrNull() ?: RemoteReceiver.PORT
        model.connect(link.getQueryParameter("name") ?: host, host, port)
    }

    private fun chooseAccounts() {
        val accounts = RemoteAccounts.signedIn()
        if (accounts.isEmpty()) {
            snackString(R.string.remote_account_none)
            return
        }
        val checked = BooleanArray(accounts.size) { true }
        customAlertDialog().apply {
            setTitle(R.string.remote_account_send)
            multiChoiceItems(accounts.map { "${it.service.label}: ${it.name}" }.toTypedArray(), checked) { picked ->
                picked.copyInto(checked)
            }
            setPosButton(R.string.remote_send) { model.sendAccounts(accounts.filterIndexed { i, _ -> checked[i] }) }
            setNegButton(R.string.cancel)
        }.show()
    }

    @Composable
    private fun AccountRow() {
        val note by model.accountNote.collectAsState()
        val malUrl by model.malUrl.collectAsState()
        LaunchedEffect(malUrl) {
            malUrl?.let { url ->
                model.malUrlOpened()
                runCatching { CustomTabsIntent.Builder().build().launchUrl(this@PhoneRemoteActivity, url.toUri()) }
                    .onFailure { openLinkInBrowser(url) }
            }
        }
        FilledTonalButton(onClick = ::chooseAccounts, modifier = Modifier.padding(top = 8.dp)) {
            Label(stringResource(R.string.remote_account_send))
        }
        if (note != 0) Note(stringResource(note))
    }

    @Composable
    private fun Content(minBodyHeight: androidx.compose.ui.unit.Dp) {
        val screen by model.screen.collectAsState()
        when (val now = screen) {
            is PhoneRemoteViewModel.Screen.Choosing -> Choosing(now.problem)
            is PhoneRemoteViewModel.Screen.Connecting -> {
                Note(stringResource(R.string.remote_connecting, now.name))
                TextButton(onClick = model::disconnect) { Label(stringResource(R.string.cancel)) }
            }
            is PhoneRemoteViewModel.Screen.Comparing -> Comparing(now.code)
            is PhoneRemoteViewModel.Screen.Connected -> Pad(now.name, minBodyHeight)
        }
    }

    @Composable
    private fun Choosing(problem: Int) {
        val tvs by model.tvs.collectAsState()
        var address by rememberSaveable { mutableStateOf("") }
        if (problem != 0) Note(stringResource(problem), isProblem = true)
        Note(stringResource(R.string.remote_how_to))
        tvs.forEach { tv ->
            FilledTonalButton(
                onClick = { model.connect(tv.name, tv.host, tv.port) },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp).height(56.dp),
            ) { Label(tv.name) }
        }
        if (tvs.isEmpty()) Note(stringResource(R.string.remote_searching))
        OutlinedTextField(
            value = address,
            onValueChange = { address = it.trim() },
            label = { Label(stringResource(R.string.remote_address)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
        )
        Button(onClick = { model.connect(address, address) }, enabled = address.isNotEmpty()) {
            Label(stringResource(R.string.remote_connect))
        }
    }

    @Composable
    private fun Comparing(code: String) {
        Note(stringResource(R.string.remote_compare))
        Text(
            code,
            color = MaterialTheme.colorScheme.primary,
            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 48.sp, letterSpacing = 6.sp),
            modifier = Modifier.padding(vertical = 24.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            TextButton(onClick = { model.answerCode(false) }) { Label(stringResource(R.string.cancel)) }
            Button(onClick = { model.answerCode(true) }) { Label(stringResource(R.string.remote_codes_match)) }
        }
    }

    @Composable
    private fun Pad(name: String, minBodyHeight: androidx.compose.ui.unit.Dp) {
        var text by rememberSaveable { mutableStateOf("") }
        Column(
            Modifier.fillMaxWidth().heightIn(min = minBodyHeight),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        name,
                        color = MaterialTheme.colorScheme.onBackground,
                        fontFamily = PoppinsFamily,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = model::disconnect) {
                        Label(stringResource(R.string.remote_disconnect))
                    }
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Label(stringResource(R.string.remote_type)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            model.type(text)
                            text = ""
                        },
                        enabled = text.isNotEmpty(),
                    ) { Label(stringResource(R.string.remote_send)) }
                    Word(KeyEvent.KEYCODE_DEL, R.string.remote_delete)
                    Word(KeyEvent.KEYCODE_ENTER, R.string.remote_enter)
                }
                AccountRow()
            }

            // Keep the D-pad, navigation and media controls at the bottom within thumb reach.
            Column(
                Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Arrow(KeyEvent.KEYCODE_DPAD_UP, 90f, R.string.remote_up)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Arrow(KeyEvent.KEYCODE_DPAD_LEFT, 0f, R.string.remote_left)
                    Spacer(Modifier.width(12.dp))
                    val press = pressing(KeyEvent.KEYCODE_DPAD_CENTER)
                    Button(onClick = press, shape = CircleShape, modifier = Modifier.size(88.dp)) {
                        Label(stringResource(R.string.ok))
                    }
                    Spacer(Modifier.width(12.dp))
                    Arrow(KeyEvent.KEYCODE_DPAD_RIGHT, 180f, R.string.remote_right)
                }
                Arrow(KeyEvent.KEYCODE_DPAD_DOWN, 270f, R.string.remote_down)

                Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Word(KeyEvent.KEYCODE_BACK, R.string.remote_back)
                    Word(KeyEvent.KEYCODE_MENU, R.string.remote_menu)
                }
                Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Media(KeyEvent.KEYCODE_MEDIA_PREVIOUS, R.drawable.ic_round_skip_previous_24, R.string.remote_previous)
                    Media(KeyEvent.KEYCODE_MEDIA_REWIND, R.drawable.ic_round_fast_rewind_24, R.string.remote_rewind)
                    Media(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, R.drawable.ic_round_play_arrow_24, R.string.remote_play_pause)
                    Media(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, R.drawable.ic_round_fast_forward_24, R.string.remote_forward)
                    Media(KeyEvent.KEYCODE_MEDIA_NEXT, R.drawable.ic_round_skip_next_24, R.string.remote_next)
                }
            }
        }
    }

    @Composable
    private fun pressing(code: Int): () -> Unit {
        val view = LocalView.current
        return {
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            model.press(code)
        }
    }

    /** The back chevron, turned to point the way it moves. */
    @Composable
    private fun Arrow(code: Int, turn: Float, description: Int) {
        FilledTonalIconButton(onClick = pressing(code), modifier = Modifier.padding(6.dp).size(72.dp)) {
            Icon(
                painterResource(R.drawable.ic_round_arrow_back_ios_new_24),
                stringResource(description),
                modifier = Modifier.graphicsLayer { rotationZ = turn },
            )
        }
    }

    @Composable
    private fun Media(code: Int, icon: Int, description: Int) {
        FilledTonalIconButton(onClick = pressing(code), modifier = Modifier.size(56.dp)) {
            Icon(painterResource(icon), stringResource(description))
        }
    }

    @Composable
    private fun Word(code: Int, label: Int) {
        FilledTonalButton(onClick = pressing(code)) { Label(stringResource(label)) }
    }

    @Composable
    private fun Label(text: String) = Text(text, fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold)

    @Composable
    private fun Note(text: String, isProblem: Boolean = false) = Text(
        text,
        color = if (isProblem) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onBackground,
        fontFamily = PoppinsFamily,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
    )
}
