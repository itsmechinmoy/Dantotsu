package ani.dantotsu.media.novel

import ani.dantotsu.ui.components.DropdownLabel
import androidx.compose.foundation.layout.width
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.Stable
import ani.dantotsu.ui.theme.padding
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.theme.PoppinsFamily

/** State behind the novel source header; [NovelReadAdapter] keeps it in sync with the fragment. */
@Stable
class NovelHeaderUi {
    var showSourceContainer by mutableStateOf(true)
    var showDivider by mutableStateOf(true)
    var showSearch by mutableStateOf(true)
    var showWrong by mutableStateOf(false)
    var showTitle by mutableStateOf(false)
    var titleText by mutableStateOf("")
    var showChaptersRow by mutableStateOf(false)
    var showLocalHeader by mutableStateOf(false)
    var sourceNames by mutableStateOf<List<String>>(emptyList())
    var sourceText by mutableStateOf("")
    var query by mutableStateOf("")
    var progressVisible by mutableStateOf(false)
    var continueText by mutableStateOf<String?>(null)
    var continueImage by mutableStateOf<String?>(null)
    var sourceNotFound by mutableStateOf(false)
    val chipLabels = mutableStateListOf<String>()
    var chipSelected by mutableIntStateOf(0)

    var onSource: (Int) -> Unit = {}
    var onSearch: () -> Unit = {}
    var onWrong: () -> Unit = {}
    var onOptions: () -> Unit = {}
    var onContinue: () -> Unit = {}
    var onChip: (Int) -> Unit = {}
    var onFaq: () -> Unit = {}
}

private fun bold(size: Int) = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = size.sp)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun NovelHeader(ui: NovelHeaderUi) {
    val onBackground = MaterialTheme.colorScheme.onBackground
    Column(Modifier.fillMaxWidth()) {
        if (ui.showSourceContainer) {
            Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 8.dp)) {
                if (ui.showTitle) {
                    Text(
                        ui.titleText, color = onBackground, style = bold(14), maxLines = 1,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).basicMarquee(),
                    )
                }
                var expanded by rememberSaveable { mutableStateOf(false) }
                var anchorWidth by remember { mutableStateOf(0) }
                ExposedDropdownMenuBox(expanded, { expanded = it }) {
                    OutlinedTextField(
                        value = ui.sourceText.uppercase(), onValueChange = {}, readOnly = true, singleLine = true,
                        label = { Text(stringResource(R.string.source)) },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_round_source_24), null) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                        shape = RoundedCornerShape(8.dp), textStyle = bold(14),
                        colors = OutlinedTextFieldDefaults.colors(
                            unfocusedBorderColor = MaterialTheme.colorScheme.primaryContainer,
                            unfocusedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            focusedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                        modifier = Modifier.fillMaxWidth().onSizeChanged { anchorWidth = it.width }.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
                    )
                    androidx.compose.material3.DropdownMenu(expanded, { expanded = false }, modifier = Modifier.width(with(androidx.compose.ui.platform.LocalDensity.current) { anchorWidth.toDp() })) {
                        ui.sourceNames.forEachIndexed { i, name ->
                            DropdownMenuItem(text = { DropdownLabel(name) }, onClick = { expanded = false; ui.onSource(i) })
                        }
                    }
                }
                if (ui.showWrong) {
                    Text(
                        stringResource(R.string.wrong), color = MaterialTheme.colorScheme.secondary, style = bold(14),
                        textAlign = TextAlign.End,
                        modifier = Modifier.align(Alignment.End).clickable { ui.onWrong() }.padding(12.dp),
                    )
                }
                if (ui.showChaptersRow) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.chaps), color = onBackground, style = bold(16), modifier = Modifier.weight(1f))
                        Icon(
                            painterResource(R.drawable.ic_round_filter_24), null, tint = onBackground,
                            modifier = Modifier.clickable { ui.onOptions() }.padding(MaterialTheme.padding.small),
                        )
                    }
                }
            }
        }
        if (ui.showDivider) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
        if (ui.showSearch) SearchBox(ui)
        if (ui.progressVisible) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.padding(MaterialTheme.padding.small).size(32.dp))
            }
        }
        ui.continueText?.let { ContinueCard(ui, it) }
        if (ui.chipLabels.isNotEmpty()) {
            LazyRow(
                Modifier.fillMaxWidth().padding(bottom = 8.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(ui.chipLabels) { index, label ->
                    FilterChip(
                        ui.chipSelected == index, { ui.chipSelected = index; ui.onChip(index) },
                        { Text(label, fontSize = 14.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) },
                        leadingIcon = if (ui.chipSelected == index) {
                            { Icon(painterResource(R.drawable.ic_check), null, Modifier.size(18.dp)) }
                        } else null,
                        colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            selectedContainerColor = androidx.compose.ui.res.colorResource(ani.dantotsu.R.color.chip),
                            labelColor = MaterialTheme.colorScheme.onSurface,
                            selectedLabelColor = MaterialTheme.colorScheme.onSurface,
                        ),
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primaryContainer),
                    )
                }
            }
        }
        if (ui.showLocalHeader) {
            Row(Modifier.fillMaxWidth().padding(start = 24.dp, top = 16.dp, end = 24.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Volumes", color = onBackground, style = bold(16), modifier = Modifier.weight(1f))
                Icon(
                    painterResource(R.drawable.ic_round_filter_24), null, tint = onBackground,
                    modifier = Modifier.size(48.dp).clickable { ui.onOptions() }.padding(12.dp),
                )
            }
        }
        if (ui.sourceNotFound) {
            Text(
                stringResource(R.string.source_not_found), color = onBackground, style = bold(16),
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(start = 32.dp, top = 32.dp, end = 32.dp, bottom = 16.dp),
            )
            Button(
                onClick = ui.onFaq,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 16.dp).width(120.dp).height(50.dp).padding(vertical = 6.dp),
            ) {
                Icon(painterResource(R.drawable.ic_round_help_outline), null)
                Text(stringResource(R.string.faq), style = bold(14), modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
private fun SearchBox(ui: NovelHeaderUi) {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    OutlinedTextField(
        value = ui.query, onValueChange = { ui.query = it }, singleLine = true,
        label = { Text(stringResource(R.string.search)) },
        trailingIcon = { Icon(painterResource(R.drawable.ic_round_search_24), null, Modifier.clickable { ui.onSearch() }) },
        shape = RoundedCornerShape(28.dp), textStyle = bold(14),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = {
            ui.onSearch()
            focusManager.clearFocus()
            keyboard?.hide()
        }),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = colorResource(R.color.bg), unfocusedContainerColor = colorResource(R.color.bg),
            unfocusedBorderColor = MaterialTheme.colorScheme.primaryContainer,
        ),
        modifier = Modifier.fillMaxWidth().padding(MaterialTheme.padding.medium).height(64.dp),
    )
}

@Composable
private fun ContinueCard(ui: NovelHeaderUi, text: String) {
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).height(80.dp)
            .clip(RoundedCornerShape(16.dp)).clickable { ui.onContinue() },
    ) {
        NetworkImage(ui.continueImage, Modifier.matchParentSize())
        Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.6f)))
        Row(Modifier.align(Alignment.Center).fillMaxWidth().padding(MaterialTheme.padding.medium), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text, color = colorResource(R.color.bg_white), style = bold(14), textAlign = TextAlign.Center,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            Icon(painterResource(R.drawable.ic_round_play_arrow_24), null, tint = colorResource(R.color.bg_white))
        }
    }
}
