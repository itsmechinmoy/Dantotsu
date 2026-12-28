package ani.dantotsu.settings

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import ani.dantotsu.ui.components.switchColors
import androidx.compose.runtime.saveable.rememberSaveable
import ani.dantotsu.ui.theme.padding
import android.widget.ImageView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import ani.dantotsu.ui.components.AppSwitch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.R
import ani.dantotsu.connections.discord.Discord
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.components.SheetSurface
import ani.dantotsu.ui.theme.PoppinsFamily

/** Pick what Discord Rich Presence shows for anime and manga, with a live preview card. */
class DiscordDialogFragment : ComposeBottomSheetFragment() {

    private fun modePref(manga: Boolean) = if (manga) PrefName.DiscordRPCModeManga else PrefName.DiscordRPCModeAnime
    private fun iconPref(manga: Boolean) = if (manga) PrefName.DiscordRPCShowIconManga else PrefName.DiscordRPCShowIconAnime

    @Composable
    override fun Content() {
        var manga by rememberSaveable { mutableStateOf(false) }
        var mode by remember { mutableStateOf(PrefManager.getVal(PrefName.DiscordRPCModeAnime, "dantotsu")) }
        var showIcon by remember { mutableStateOf(PrefManager.getVal(PrefName.DiscordRPCShowIconAnime, true)) }
        var adult by remember { mutableStateOf(PrefManager.getVal(PrefName.DiscordRPCDisableAdultMedia, false)) }
        val malEnabled = remember { MAL.token != null }

        fun selectTab(toManga: Boolean) {
            manga = toManga
            mode = PrefManager.getVal(modePref(toManga), "dantotsu")
            showIcon = PrefManager.getVal(iconPref(toManga), true)
            adult = PrefManager.getVal(PrefName.DiscordRPCDisableAdultMedia, false)
        }

        SheetSurface {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                Text(
                    stringResource(R.string.discord_rich_presence),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).wrapContentHeight(Alignment.Bottom),
                )
                val tabs = listOf("ANIME", "MANGA")
                ani.dantotsu.ui.components.AppSegmentedRow(
                    count = 2, selected = if (manga) 1 else 0, onSelect = { selectTab(it == 1) },
                    modifier = Modifier.fillMaxWidth().padding(start = 24.dp, top = 24.dp, end = 24.dp),
                ) { index -> Text(tabs[index], style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold)) }

                Column(Modifier.fillMaxWidth().padding(start = 16.dp, top = 32.dp, end = 16.dp)) {
                    Text(
                        "Current activity",
                        color = Color(0xFFB9BBBE),
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp),
                    )
                    PreviewCard(manga, mode, showIcon)
                }

                HorizontalDivider(Modifier.padding(vertical = 24.dp))

                val modes = listOf(
                    "nothing" to stringResource(R.string.discord_nothing_button),
                    "dantotsu" to stringResource(R.string.discord_dantotsu_mode),
                    "anilist" to stringResource(R.string.discord_anilist_mode),
                    "mal" to stringResource(R.string.discord_mal_mode) + if (malEnabled) "" else " (Login Required)",
                )
                modes.forEach { (key, label) ->
                    val enabled = key != "mal" || malEnabled
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(enabled = enabled) {
                                mode = key
                                PrefManager.setVal(modePref(manga), key)
                            }
                            .padding(horizontal = 24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = mode == key, onClick = null, enabled = enabled)
                        Text(
                            label,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.5f),
                            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                            modifier = Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp),
                        )
                    }
                }
                ToggleRow(stringResource(R.string.discord_small_icon), showIcon, top = 16, bottom = 16) {
                    showIcon = it
                    PrefManager.setVal(iconPref(manga), it)
                }
                ToggleRow(stringResource(R.string.discord_disable_adult_media_rpc), adult, top = 0, bottom = 8) {
                    adult = it
                    PrefManager.setVal(PrefName.DiscordRPCDisableAdultMedia, it)
                }
            }
        }
    }

    @Composable
    private fun ToggleRow(text: String, checked: Boolean, top: Int, bottom: Int, onChange: (Boolean) -> Unit) {
        Row(
            Modifier.fillMaxWidth().clickable { onChange(!checked) }.heightIn(min = 48.dp)
                .padding(start = 16.dp, top = top.dp, end = 16.dp, bottom = bottom.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text,
                color = MaterialTheme.colorScheme.onSurface,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                modifier = Modifier.weight(1f),
            )
            AppSwitch(checked = checked, onCheckedChange = null, colors = switchColors())
        }
    }

    /** A mock of how the Discord activity card will look for the chosen mode. */
    @Composable
    private fun PreviewCard(manga: Boolean, mode: String, showIcon: Boolean) {
        val bg = Color(0xFF18191C)
        val name = if (manga) "Reading One Piece" else "Watching One-Punch Man Season 3"
        val details = if (manga) "Chapter 1100" else "Episode 1: Strategy Meeting"
        val state = if (manga) "Chapter : 1100/??" else "Episode : 1/??"
        Column(
            Modifier.fillMaxWidth().padding(top = 16.dp).clip(RoundedCornerShape(16.dp)).background(bg).padding(MaterialTheme.padding.medium),
        ) {
            Text(name, color = Color.White, style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp))
            Row(Modifier.fillMaxWidth().padding(top = 16.dp)) {
                Box(Modifier.size(88.dp)) {
                    AndroidView(
                        factory = { ctx ->
                            ImageView(ctx).apply {
                                scaleType = ImageView.ScaleType.CENTER_CROP
                                setImageResource(R.mipmap.ic_launcher)
                            }
                        },
                        modifier = Modifier.size(80.dp).clip(RoundedCornerShape(8.dp)),
                    )
                    if (showIcon && mode != "nothing") {
                        val iconUrl = when (mode) {
                            "anilist" -> Discord.small_Image_AniList
                            "mal" -> Discord.small_Image_MAL
                            else -> Discord.small_Image
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(bg)
                                .padding(3.dp)
                                .clip(CircleShape),
                        ) {
                            NetworkImage(iconUrl, Modifier.fillMaxSize().clip(CircleShape))
                        }
                    }
                }
                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                    Text(
                        details, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                    )
                    Text(
                        state, color = Color(0xFFDCDDDE), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = PoppinsFamily, fontSize = 13.sp),
                    )
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("00:00", color = Color(0xFFB9BBBE), style = TextStyle(fontFamily = ani.dantotsu.ui.theme.PoppinsFamily, fontSize = 12.sp))
                        LinearProgressIndicator(
                            progress = { 0.3f },
                            color = Color(0xFFB9BBBE),
                            trackColor = Color(0xFF4F545C),
                            // the old indicator had neither a gap nor a stop dot
                            gapSize = 0.dp,
                            drawStopIndicator = {},
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                        )
                        Text("24:00", color = Color(0xFFB9BBBE), style = TextStyle(fontFamily = ani.dantotsu.ui.theme.PoppinsFamily, fontSize = 12.sp))
                    }
                }
            }
            if (mode != "nothing") {
                PreviewButton(if (mode == "mal") "VIEW ON MYANIMELIST" else "VIEW ON ANILIST", 20.dp)
                PreviewButton(if (mode == "dantotsu") "DANTOTSU PROFILE" else "VIEW PROFILE", 8.dp)
            }
        }
    }

    @Composable
    private fun PreviewButton(text: String, top: androidx.compose.ui.unit.Dp) {
        OutlinedButton(
            onClick = {},
            shape = RoundedCornerShape(50),
            border = BorderStroke(1.5.dp, Color(0xFF2F3136)),
            // insetTop/insetBottom were 0, so the outline filled the whole 48dp
            modifier = Modifier.fillMaxWidth().padding(top = top).height(48.dp),
        ) {
            Text(text, color = Color(0xFFE8E8E8), style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp))
        }
    }
}
