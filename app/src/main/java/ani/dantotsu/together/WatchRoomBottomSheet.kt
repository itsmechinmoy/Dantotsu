package ani.dantotsu.together

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.runtime.saveable.rememberSaveable
import android.content.Intent
import android.os.Bundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.copyToClipboard
import ani.dantotsu.media.anime.MpvPlayerActivity
import ani.dantotsu.snackString
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.components.SheetSurface
import ani.dantotsu.ui.theme.PoppinsFamily

class WatchRoomBottomSheet : ComposeBottomSheetFragment() {

    private var mediaTitle: String? = null
    private var inPlayer: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mediaTitle = arguments?.getString(ARG_MEDIA_TITLE)
        inPlayer = arguments?.getBoolean(ARG_IN_PLAYER, false) == true
    }

    @Composable
    override fun Content() {
        val st by WatchRoomManager.state.collectAsState()
        var joinInput by rememberSaveable { mutableStateOf("") }
        var chatInput by rememberSaveable { mutableStateOf("") }
        val connectedOrBusy = st.isConnected || st.status == WatchRoomStatus.CONNECTING

        fun submitChat() {
            val text = chatInput.trim()
            if (text.isBlank()) return
            WatchRoomManager.sendChat(text)
            chatInput = ""
        }

        // bottom_sheet_watch_room had no grab handle
        SheetSurface(handle = false) {
            Column(Modifier.fillMaxWidth().padding(20.dp)) {
                RoomHeader(st)
                RoomStatusLine(st)
                if (!connectedOrBusy) {
                    IdleControls(joinInput) { joinInput = it }
                } else {
                    ConnectedControls(st, chatInput, { chatInput = it }) { submitChat() }
                }
            }
        }
    }

    @Composable
    private fun RoomHeader(st: WatchRoomState) {
        val onSurface = MaterialTheme.colorScheme.onSurface
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_round_groups_24), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
            Text(
                if (st.isConnected) "WatchRoom · ${st.room}" else mediaTitle?.let { "Watch Party — $it" } ?: "Watch Party",
                color = onSurface,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp),
                modifier = Modifier.weight(1f).padding(start = 10.dp),
            )
            TextButton(onClick = {
                startActivity(
                    Intent(requireContext(), WatchRoomActivity::class.java).apply {
                        mediaTitle?.let { putExtra(WatchRoomActivity.EXTRA_MEDIA_TITLE, it) }
                    }
                )
                dismiss()
            }) { Text("Full Page") }
        }
    }

    @Composable
    private fun RoomStatusLine(st: WatchRoomState) {
        val onSurface = MaterialTheme.colorScheme.onSurface
        Text(
            when (st.status) {
                WatchRoomStatus.CONNECTED ->
                    "Connected to ${st.server} as ${st.username} (${if (st.isHost) "Host" else "Guest"})"
                WatchRoomStatus.CONNECTING -> "Connecting to ${st.room}..."
                WatchRoomStatus.ERROR -> st.errorMessage ?: "Connection failed"
                WatchRoomStatus.DISCONNECTED ->
                    if (!mediaTitle.isNullOrBlank()) "Start a room and play an episode to watch $mediaTitle together."
                    else "Start a Syncplay room so friends can watch together."
            },
            color = onSurface, style = TextStyle(fontFamily = ani.dantotsu.ui.theme.PoppinsFamily, fontSize = 13.sp),
            modifier = Modifier.padding(top = 4.dp).alpha(0.78f),
        )
    }

    @Composable
    private fun IdleControls(joinInput: String, onJoinInput: (String) -> Unit) {
            Column(Modifier.padding(top = 14.dp)) {
                Button(
                    onClick = {
                        val room = WatchRoomManager.generateRandomRoomName()
                        WatchRoomManager.createRoom(roomName = room)
                        snackString("Created WatchRoom: $room")
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(painterResource(R.drawable.ic_round_groups_24), null, modifier = Modifier.size(18.dp))
                    Text("Start Watch Party Room", style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold), modifier = Modifier.padding(start = 8.dp))
                }
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        joinInput, { onJoinInput(it) }, singleLine = true,
                        label = { Text("Room Code or Invite Link") },
                        modifier = Modifier.weight(1f),
                    )
                    FilledTonalButton(
                        onClick = {
                            val raw = joinInput.trim()
                            if (raw.isBlank()) {
                                snackString("Enter a room code or invite link")
                            } else {
                                val invite = TogetherLink.parse(raw)
                                WatchRoomManager.joinRoom(
                                    roomName = invite?.room ?: raw,
                                    server = invite?.server ?: WatchRoomManager.loadSavedServer()
                                )
                            }
                        },
                        // 52dp less the insets a MaterialButton keeps above and below
                        modifier = Modifier.padding(start = 8.dp).height(52.dp).padding(vertical = 6.dp),
                    ) { Text("Join") }
                }
            }
    }

    @Composable
    private fun ConnectedControls(st: WatchRoomState, chatInput: String, onChatInput: (String) -> Unit, submitChat: () -> Unit) {
        val onSurface = MaterialTheme.colorScheme.onSurface
        val shared = st.sharedStream
            Column(Modifier.padding(top = 14.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FilledTonalButton(
                        onClick = {
                            val url = st.inviteUrl
                            if (url.isNotBlank()) copyToClipboard(url, toast = true)
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("Copy Invite") }
                    if (st.isConnected && inPlayer) {
                        Button(
                            onClick = {
                                if (WatchRoomManager.shareCurrentPlayerStream()) snackString("Stream shared with WatchRoom")
                                else snackString("Only public HTTP/HTTPS or magnet streams can be shared")
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text("Share Stream") }
                    }
                }
                if (st.isConnected && !inPlayer && shared != null) {
                    FilledTonalButton(
                        onClick = {
                            MpvPlayerActivity.launchTogetherStream(requireContext(), shared)
                            dismiss()
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_round_play_arrow_24), null, modifier = Modifier.size(18.dp))
                        Text("Watch ${shared.mediaTitle} ${shared.episodeLabel}".trim(), modifier = Modifier.padding(start = 8.dp))
                    }
                }
                val memberNames = st.participants.joinToString(", ") { p ->
                    when (p.role) {
                        TogetherRole.HOST -> "${p.username} (Host)"
                        TogetherRole.GUEST -> p.username
                        null -> p.username
                    }
                }.ifBlank { st.username }
                Text(
                    "In room: $memberNames", color = onSurface, style = TextStyle(fontFamily = ani.dantotsu.ui.theme.PoppinsFamily, fontSize = 12.sp),
                    modifier = Modifier.padding(top = 10.dp).alpha(0.8f),
                )
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        chatInput, { onChatInput(it) }, singleLine = true,
                        label = { Text("Quick message...") },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { submitChat() }),
                        modifier = Modifier.weight(1f),
                    )
                    // a 44dp rounded square, as round_corner made it
                    Box(
                        Modifier.padding(start = 8.dp).size(44.dp).clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer).clickable { submitChat() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_round_send_24), getString(R.string.send),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
                TextButton(
                    onClick = { WatchRoomManager.leaveRoom() },
                    modifier = Modifier.align(Alignment.End).padding(top = 6.dp),
                ) { Text("Leave Room", color = MaterialTheme.colorScheme.error) }
            }
    }


    companion object {
        private const val ARG_MEDIA_TITLE = "media_title"
        private const val ARG_IN_PLAYER = "in_player"

        fun newInstance(mediaTitle: String? = null, inPlayer: Boolean = false): WatchRoomBottomSheet {
            return WatchRoomBottomSheet().apply {
                arguments = Bundle().apply {
                    putString(ARG_MEDIA_TITLE, mediaTitle)
                    putBoolean(ARG_IN_PLAYER, inPlayer)
                }
            }
        }
    }
}
