package ani.dantotsu.together

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.alpha
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBarsPadding
import ani.dantotsu.ui.theme.padding
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.copyToClipboard
import ani.dantotsu.media.anime.MpvPlayerActivity
import ani.dantotsu.snackString
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily

class WatchRoomActivity : AppCompatActivity() {

    private var username by mutableStateOf("")
    private var server by mutableStateOf("")
    private var roomInput by mutableStateOf("")
    private var chatInput by mutableStateOf("")
    private var mediaTitle by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()

        val currentState = WatchRoomManager.state.value
        username = currentState.username
        server = currentState.server
        mediaTitle = intent.getStringExtra(EXTRA_MEDIA_TITLE)?.takeIf { it.isNotBlank() }
        handleIncomingUri()

        setContent {
            DantotsuTheme {
                val st by WatchRoomManager.state.collectAsState()
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
                    Header(st)
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val activeOrConnecting = st.isConnected || st.status == WatchRoomStatus.CONNECTING
                        if (!activeOrConnecting) SetupCard() else ActiveCard(st)
                        if (st.isConnected && st.sharedStream != null) StreamCard(st)
                        if (st.isConnected) MembersCard(st)
                        if (activeOrConnecting) ChatCard(st)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingUri()
    }

    private fun handleIncomingUri() {
        val invite = TogetherLink.parse(intent?.data)
            ?: TogetherLink.parse(intent?.getStringExtra(EXTRA_INVITE_URL))
        if (invite != null) {
            roomInput = invite.room
            if (!invite.server.isNullOrBlank()) server = invite.server
            WatchRoomManager.joinRoom(
                roomName = invite.room,
                server = invite.server ?: WatchRoomManager.loadSavedServer(),
                username = username.takeIf { it.isNotBlank() } ?: WatchRoomManager.loadDefaultUsername()
            )
        }
    }

    private fun submitChat() {
        val text = chatInput.trim()
        if (text.isBlank()) return
        WatchRoomManager.sendChat(text)
        chatInput = ""
    }

    /** Back button, title over the server line, and the connection badge. */
    @Composable
    private fun Header(st: WatchRoomState) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { finish() }, modifier = Modifier.size(44.dp)) {
                Icon(painterResource(R.drawable.ic_round_arrow_back_ios_new_24), null, tint = MaterialTheme.colorScheme.onBackground)
            }
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text(
                    stringResource(R.string.watch_rooms), color = MaterialTheme.colorScheme.onBackground,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 19.sp),
                )
                Text(
                    if (st.isConnected) "${st.server} · ${st.username}" else st.errorMessage ?: mediaTitle ?: st.server,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.alpha(0.72f),
                    style = TextStyle(fontFamily = PoppinsFamily, fontSize = 12.sp),
                )
            }
            StatusBadge(st)
        }
    }

    @Composable
    private fun StatusBadge(st: WatchRoomState) {
        val scheme = MaterialTheme.colorScheme
        val (label, bg, fg) = when (st.status) {
            WatchRoomStatus.CONNECTED -> Triple("Connected", scheme.primaryContainer, scheme.onPrimaryContainer)
            WatchRoomStatus.CONNECTING -> Triple("Connecting...", scheme.secondaryContainer, scheme.onSecondaryContainer)
            WatchRoomStatus.ERROR -> Triple("Error", scheme.errorContainer, scheme.onErrorContainer)
            WatchRoomStatus.DISCONNECTED -> Triple("Offline", scheme.surfaceVariant, scheme.onSurfaceVariant)
        }
        Text(
            label, color = fg,
            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp),
            modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(bg).padding(horizontal = 12.dp, vertical = 5.dp),
        )
    }

    @Composable
    private fun RoomCard(container: Color? = null, content: @Composable () -> Unit) {
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = container ?: MaterialTheme.colorScheme.surfaceContainer),
            modifier = Modifier.fillMaxWidth(),
        ) { Column(Modifier.padding(16.dp)) { content() } }
    }

    @Composable
    private fun Line(
        text: String, size: Int, bold: Boolean = false, color: Color = MaterialTheme.colorScheme.onSurface,
        modifier: Modifier = Modifier,
    ) = Text(
        text, color = color, modifier = modifier,
        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, fontSize = size.sp),
    )

    @Composable
    private fun SetupCard() = RoomCard {
        Line("Create or Join WatchRoom", 16, bold = true)
        Line("Sync playback & chat with friends (Syncplay & Dartotsu compatible)", 12, modifier = Modifier.padding(top = 2.dp).alpha(0.75f))
        OutlinedTextField(username, { username = it }, label = { Text("Display Name") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
        OutlinedTextField(
            server, { server = it }, label = { Text("Syncplay Server (default syncplay.pl:8999)") },
            singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        )
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(roomInput, { roomInput = it }, label = { Text("Room Code or Invite Link") }, singleLine = true, modifier = Modifier.weight(1f))
            FilledTonalButton(
                onClick = { roomInput = WatchRoomManager.generateRandomRoomName() },
                // 52dp less the insets a MaterialButton keeps above and below
                modifier = Modifier.padding(start = 8.dp).height(52.dp).padding(vertical = 6.dp),
            ) { Text("Random") }
        }
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(modifier = Modifier.weight(1f), onClick = {
                val invite = TogetherLink.parse(roomInput)
                val targetRoom = invite?.room ?: roomInput.ifBlank { WatchRoomManager.generateRandomRoomName() }
                val targetServer = invite?.server ?: server
                roomInput = targetRoom
                WatchRoomManager.createRoom(targetRoom, targetServer, username)
            }) { Text("Create Room", fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold) }
            FilledTonalButton(modifier = Modifier.weight(1f), onClick = {
                val raw = roomInput.trim()
                val invite = TogetherLink.parse(raw)
                val targetRoom = invite?.room ?: raw
                if (targetRoom.isBlank()) {
                    snackString("Enter a room code or invite link")
                } else {
                    WatchRoomManager.joinRoom(targetRoom, invite?.server ?: server, username)
                }
            }) { Text("Join Room", fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold) }
        }
    }

    @Composable
    private fun ActiveCard(st: WatchRoomState) = RoomCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Line("Room: ${st.room}", 17, bold = true)
                Line(
                    buildString {
                        append(if (st.isHost) "Host" else "Guest")
                        if (st.rttMs > 0) append(" · Ping ${st.rttMs}ms")
                    },
                    12, modifier = Modifier.alpha(0.75f),
                )
            }
            FilledTonalButton(onClick = { WatchRoomManager.toggleReady() }) { Text(if (st.isReady) "Ready ✓" else "Not Ready") }
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(modifier = Modifier.weight(1f), onClick = {
                if (st.inviteUrl.isNotBlank()) copyToClipboard(st.inviteUrl, toast = true)
            }) { Text("Copy Invite", maxLines = 1) }
            OutlinedButton(modifier = Modifier.weight(1f), onClick = {
                if (st.inviteUrl.isNotBlank()) {
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, "Join my Dantotsu WatchRoom: ${st.inviteUrl}")
                    }
                    startActivity(Intent.createChooser(share, getString(R.string.watch_rooms)))
                }
            }) { Text("Share") }
            Button(
                onClick = { WatchRoomManager.leaveRoom() },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
            ) { Text("Leave") }
        }
    }

    @Composable
    private fun StreamCard(st: WatchRoomState) {
        val shared = st.sharedStream ?: return
        val on = MaterialTheme.colorScheme.onSecondaryContainer
        RoomCard(MaterialTheme.colorScheme.secondaryContainer) {
            Line("Shared Stream", 14, bold = true, color = on)
            Line(
                buildString {
                    append(shared.mediaTitle.ifBlank { "Shared Video" })
                    if (shared.episodeLabel.isNotBlank()) append(" — ${shared.episodeLabel}")
                },
                16, bold = true, color = on, modifier = Modifier.padding(top = 4.dp),
            )
            Line("Shared by ${shared.sharedBy ?: "Room"}", 12, color = on, modifier = Modifier.alpha(0.8f))
            Button(
                onClick = { MpvPlayerActivity.launchTogetherStream(this@WatchRoomActivity, shared) },
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            ) {
                Icon(painterResource(R.drawable.ic_round_play_arrow_24), null, modifier = Modifier.size(18.dp))
                Text("Watch Shared Stream", fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp))
            }
        }
    }

    @Composable
    private fun MembersCard(st: WatchRoomState) = RoomCard {
        Line("Participants", 15, bold = true)
        Column(Modifier.padding(top = 8.dp)) {
            if (st.participants.isEmpty()) {
                Line("• ${st.username} (You)", 13)
            } else {
                st.participants.forEach { Line(formatParticipantLine(it, st.username), 13) }
            }
        }
    }

    @Composable
    private fun ChatCard(st: WatchRoomState) = RoomCard {
        Line("Room Chat", 15, bold = true)
        Line(
            st.messages.takeLast(30).joinToString("\n") { msg ->
                if (msg.isSystem) "[System] ${msg.text}" else "${msg.sender}: ${msg.text}"
            }.ifBlank { "No messages yet." },
            13, modifier = Modifier.padding(top = 8.dp).heightIn(min = 110.dp),
        )
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                chatInput, { chatInput = it }, label = { Text("Message room...") }, singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submitChat() }),
                modifier = Modifier.weight(1f),
            )
            // the old send button was a 46dp rounded square, not a circle
            Box(
                Modifier.padding(start = 8.dp).size(46.dp).clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer).clickable { submitChat() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_round_send_24), stringResource(R.string.send),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
    }

    private fun formatParticipantLine(p: SyncplayParticipant, selfUsername: String): String {
        val roleTag = when (p.role) {
            TogetherRole.HOST -> " [Host]"
            TogetherRole.GUEST -> " [Guest]"
            null -> ""
        }
        val readyTag = when (p.isReady) {
            true -> " ✓"
            false -> " (paused)"
            null -> ""
        }
        val selfTag = if (p.username == selfUsername) " (You)" else ""
        return "• ${p.username}$selfTag$roleTag$readyTag"
    }

    companion object {
        const val EXTRA_INVITE_URL = "invite_url"
        const val EXTRA_MEDIA_TITLE = "media_title"
    }
}
