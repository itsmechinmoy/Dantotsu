package ani.dantotsu.media

import ani.dantotsu.ui.components.AppSwitch
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.BasicTextField
import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.ui.theme.PoppinsFamily
import ani.dantotsu.util.composeDialogView

/** One selectable chapter/episode list style. */
class StyleOption(val style: Int, val icon: Int, val label: String)

/** What a source options dialog offers, and what its controls do. */
class SourceOptionsSpec(
    val styles: List<StyleOption>,
    val showDownload: Boolean,
    val showWebview: Boolean,
    val resetSummary: String,
    val onDownload: () -> Unit,
    val onWebview: () -> Unit,
    val onReset: () -> Unit,
    val metadata: MetadataOption? = null,
    /** Manga only: whether to offer the "cover as chapter thumbnail" switch. */
    val showCoverThumbnails: Boolean = false,
    /** Manga only: whether to offer the "hide locked chapters" switch. */
    val showHideLocked: Boolean = false,
    /** Manga only: chapter languages available across loaded chapters. */
    val chapterLanguages: List<String> = emptyList(),
)

/** The anime-only episode metadata source switch. */
class MetadataOption(val onToggle: (api: Int) -> Unit, initial: Int)

/** Mutable choices made in the dialog; [run] / [refresh] tell the caller what to redo on OK. */
class SourceOptionsState(
    reversed: Boolean,
    style: Int,
    metadataApi: Int = 0,
    coverThumbnails: Boolean = false,
    hideLocked: Boolean = false,
    excludedLanguages: Set<String> = emptySet(),
) {
    var coverThumbnails by mutableStateOf(coverThumbnails)
    var hideLocked by mutableStateOf(hideLocked)
    var excludedLanguages by mutableStateOf(excludedLanguages)
    var reversed by mutableStateOf(reversed)
    var style by mutableIntStateOf(style)
    var metadataApi by mutableIntStateOf(metadataApi)
    var downloadCount by mutableStateOf("0")
    var run = false
    var refresh = false
}

/** The content view for the "Options" dialog of the anime, manga and novel source pages. */
fun Context.sourceOptionsView(state: SourceOptionsState, spec: SourceOptionsSpec) =
    composeDialogView { SourceOptionsContent(state, spec) }

@Composable
private fun SourceOptionsContent(state: SourceOptionsState, spec: SourceOptionsSpec) {
    Column(Modifier.fillMaxWidth().padding(16.dp).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        val current = spec.styles.firstOrNull { it.style == state.style } ?: spec.styles.first()
        OptionLine(stringResource(R.string.layout), current.label) {
            spec.styles.forEach { option ->
                IconCard(option.icon, if (option.style == state.style) 1f else 0.33f, mirrored = option.icon == R.drawable.ic_round_view_list_24) {
                    state.style = option.style
                    state.run = true
                }
            }
        }
        OptionLine(stringResource(R.string.sort), if (state.reversed) "Down to Up" else "Up to Down") {
            IconCard(R.drawable.ic_round_arrow_back_ios_new_24, 1f, rotation = if (state.reversed) -90f else 90f) {
                state.reversed = !state.reversed
                state.run = true
            }
        }
        if (spec.showDownload) {
            // the count was an EditText: it can be typed as well as picked
            OptionLine(stringResource(R.string.download), state.downloadCount, onValueChange = { v -> state.downloadCount = v.filter { it.isDigit() }.take(4) }) {
                IconCard(R.drawable.ic_download_24, 1f, height = 60, onClick = spec.onDownload)
            }
        }
        if (spec.showWebview) {
            OptionLine(stringResource(R.string.set_cookies), stringResource(R.string.open_website), onClick = spec.onWebview) {
                Image(painterResource(R.drawable.ic_internet), null, Modifier.size(48.dp).padding(12.dp))
            }
        }
        if (spec.showCoverThumbnails) {
            val toggle = {
                state.coverThumbnails = !state.coverThumbnails
                state.run = true
            }
            OptionLine(
                stringResource(R.string.chapter_cover_thumbnails),
                if (state.coverThumbnails) "On" else "Off",
                onClick = toggle,
            ) { AppSwitch(state.coverThumbnails, { toggle() }) }
        }
        if (spec.showHideLocked) {
            val toggle = {
                state.hideLocked = !state.hideLocked
                state.run = true
            }
            OptionLine(
                stringResource(R.string.hide_locked_chapters),
                if (state.hideLocked) "On" else "Off",
                onClick = toggle,
            ) { AppSwitch(state.hideLocked, { toggle() }) }
        }
        if (spec.chapterLanguages.size > 1) {
            OptionLine(
                stringResource(R.string.chapter_languages),
                if (state.excludedLanguages.isEmpty()) stringResource(R.string.all) else "${spec.chapterLanguages.size - state.excludedLanguages.size}/${spec.chapterLanguages.size}",
            ) {}
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                spec.chapterLanguages.forEach { lang ->
                    val included = lang !in state.excludedLanguages
                    androidx.compose.material3.FilterChip(
                        selected = included,
                        onClick = {
                            state.excludedLanguages = if (included) state.excludedLanguages + lang else state.excludedLanguages - lang
                            state.run = true
                        },
                        label = {
                            Text(
                                ani.dantotsu.media.manga.languageDisplayName(lang),
                                fontFamily = PoppinsFamily,
                            )
                        },
                    )
                }
            }
        }
        spec.metadata?.let { metadata ->
            OptionLine("Metadata Source", if (state.metadataApi == 0) "Kitsu" else "AniZip") {
                IconCard(R.drawable.ic_round_edit_note_24, 1f) {
                    state.metadataApi = if (state.metadataApi == 0) 1 else 0
                    metadata.onToggle(state.metadataApi)
                    state.refresh = true
                }
            }
        }
        OptionLine(stringResource(R.string.reset), spec.resetSummary, onClick = spec.onReset) {
            Image(painterResource(R.drawable.ic_delete), null, Modifier.size(48.dp).padding(12.dp))
        }
    }
}

@Composable
private fun OptionLine(
    title: String,
    value: String,
    onClick: (() -> Unit)? = null,
    onValueChange: ((String) -> Unit)? = null,
    trailing: @Composable () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().let { if (onClick != null) it.clickable(onClick = onClick) else it },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title, color = MaterialTheme.colorScheme.onBackground,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                modifier = Modifier.alpha(0.58f),
            )
            val valueStyle = TextStyle(
                fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                color = MaterialTheme.colorScheme.secondary,
            )
            if (onValueChange == null) Text(value, style = valueStyle)
            else BasicTextField(
                value = value, onValueChange = onValueChange, singleLine = true,
                textStyle = valueStyle.copy(fontSize = 12.sp),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.secondary),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) { trailing() }
    }
}

@Composable
private fun IconCard(icon: Int, alpha: Float, mirrored: Boolean = false, rotation: Float = 0f, height: Int = 48, onClick: () -> Unit) {
    // the old 48dp cards sat edge to edge
    Box(Modifier.clip(RoundedCornerShape(16.dp)).background(colorResource(R.color.nav_bg_inv))) {
        Icon(
            painterResource(icon), null, tint = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier
                .alpha(alpha)
                .clickable(onClick = onClick)
                .size(width = 48.dp, height = height.dp)
                .padding(horizontal = 12.dp, vertical = ((height - 24) / 2).dp)
                .graphicsLayer { scaleX = if (mirrored) -1f else 1f }
                .rotate(rotation),
        )
    }
}
