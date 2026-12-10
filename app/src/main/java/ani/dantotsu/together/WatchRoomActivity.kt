package ani.dantotsu.together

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
import ani.dantotsu.ui.components.ScreenTopBar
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
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).navigationBarsPadding()) {
                    ScreenTopBar(stringResource(R.string.watch_rooms), onBack = { finish() }) { StatusBadge(st) }
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(MaterialTheme.padding.medium),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            if (st.isConnected) "${st.server} · ${st.username}" else st.errorMessage ?: mediaTitle ?: st.server,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = TextStyle(fontFamily = PoppinsFamily, fontSize = 13.sp),
                        )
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
            modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(bg).padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }

    @Composable
    private fun RoomCard(content: @Composable () -> Unit) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth(),
        ) { Column(Modifier.padding(MaterialTheme.padding.medium), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() } }
    }

    @Composable
    private fun CardTitle(text: String) = Text(
        text, color = MaterialTheme.colorScheme.onSurface,
        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
    )

    @Composable
    private fun Body(text: String) = Text(
        text, color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = TextStyle(fontFamily = PoppinsFamily, fontSize = 13.sp),
    )

    @Composable
    private fun SetupCard() = RoomCard {
        CardTitle("Create or Join WatchRoom")
        Body("Sync playback & chat with friends (Syncplay & Dartotsu compatible)")
        OutlinedTextField(username, { username = it }, label = { Text("Display Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(
            server, { server = it }, label = { Text("Syncplay Server (default syncplay.pl:8999)") },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(roomInput, { roomInput = it }, label = { Text("Room Code or Invite Link") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { roomInput = WatchRoomManager.generateRandomRoomName() }) { Text("Random") }
            Button(onClick = {
                val invite = TogetherLink.parse(roomInput)
                val targetRoom = invite?.room ?: roomInput.ifBlank { WatchRoomManager.generateRandomRoomName() }
                val targetServer = invite?.server ?: server
                roomInput = targetRoom
                WatchRoomManager.createRoom(targetRoom, targetServer, username)
            }) { Text("Create Room") }
            FilledTonalButton(onClick = {
                val raw = roomInput.trim()
                val invite = TogetherLink.parse(raw)
                val targetRoom = invite?.room ?: raw
                if (targetRoom.isBlank()) {
                    snackString("Enter a room code or invite link")
                } else {
                    WatchRoomManager.joinRoom(targetRoom, invite?.server ?: server, username)
                }
            }) { Text("Join Room") }
        }
    }

    @Composable
    private fun ActiveCard(st: WatchRoomState) = RoomCard {
        CardTitle("Room: ${st.room}")
        Body(buildString {
            append(if (st.isHost) "Host" else "Guest")
            if (st.rttMs > 0) append(" · Ping ${st.rttMs}ms")
        })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { WatchRoomManager.toggleReady() }) { Text(if (st.isReady) "Ready ✓" else "Not Ready") }
            OutlinedButton(onClick = {
                if (st.inviteUrl.isNotBlank()) copyToClipboard(st.inviteUrl, toast = true)
            }) { Text("Copy Invite") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                if (st.inviteUrl.isNotBlank()) {
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, "Join my Dantotsu WatchRoom: ${st.inviteUrl}")
                    }
                    startActivity(Intent.createChooser(share, getString(R.string.watch_rooms)))
                }
            }) { Text("Share") }
            OutlinedButton(onClick = { WatchRoomManager.leaveRoom() }) { Text("Leave") }
        }
    }

    @Composable
    private fun StreamCard(st: WatchRoomState) {
        val shared = st.sharedStream ?: return
        RoomCard {
            CardTitle("Shared Stream")
            Body(buildString {
                append(shared.mediaTitle.ifBlank { "Shared Video" })
                if (shared.episodeLabel.isNotBlank()) append(" — ${shared.episodeLabel}")
            })
            Body("Shared by ${shared.sharedBy ?: "Room"}")
            Button(onClick = { MpvPlayerActivity.launchTogetherStream(this@WatchRoomActivity, shared) }) {
                Text("Watch Shared Stream")
            }
        }
    }

    @Composable
    private fun MembersCard(st: WatchRoomState) = RoomCard {
        CardTitle("Participants")
        if (st.participants.isEmpty()) {
            Body("• ${st.username} (You)")
        } else {
            st.participants.forEach { Body(formatParticipantLine(it, st.username)) }
        }
    }

    @Composable
    private fun ChatCard(st: WatchRoomState) = RoomCard {
        CardTitle("Room Chat")
        Body(
            st.messages.takeLast(30).joinToString("\n") { msg ->
                if (msg.isSystem) "[System] ${msg.text}" else "${msg.sender}: ${msg.text}"
            }.ifBlank { "No messages yet." }
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                chatInput, { chatInput = it }, placeholder = { Text("Message room...") }, singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submitChat() }),
                modifier = Modifier.weight(1f),
            )
            Button(onClick = { submitChat() }) { Text("Send") }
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
