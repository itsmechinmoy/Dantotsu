package ani.dantotsu.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.foundation.layout.wrapContentHeight
import ani.dantotsu.ui.theme.padding
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.ui.theme.PoppinsFamily
import ani.dantotsu.ui.tv.rememberTvEditState
import ani.dantotsu.ui.tv.tvClickToEdit

/**
 * The frame shared by the replies, watch order and news sheets: handle, bold title with optional
 * subscribe/reply buttons, then a spinner, an empty message or the supplied [content].
 */
@Composable
fun ListSheetFrame(
    title: String,
    loading: Boolean = false,
    emptyText: String? = null,
    showSubscribe: Boolean = false,
    subscribed: Boolean = false,
    onSubscribe: () -> Unit = {},
    showReply: Boolean = false,
    onReply: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    SheetSurface {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title, color = MaterialTheme.colorScheme.onSurface,
                    style = emphasized(TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp)),
                    modifier = Modifier.weight(1f).height(48.dp).wrapCenter(),
                )
                if (showSubscribe) {
                    Icon(
                        painterResource(R.drawable.ic_round_notifications_active_24), null,
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(end = 8.dp).size(36.dp).alpha(if (subscribed) 1f else 0.5f)
                            .clickable(onClick = onSubscribe).padding(6.dp),
                    )
                }
                if (showReply) {
                    Icon(
                        painterResource(R.drawable.ic_add), null, tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(36.dp).clickable(onClick = onReply).padding(6.dp),
                    )
                }
            }
            when {
                loading -> Box(Modifier.fillMaxWidth().padding(top = 32.dp), contentAlignment = Alignment.Center) { ProgressSpinner() }
                emptyText != null -> Column(Modifier.fillMaxWidth().padding(MaterialTheme.padding.extraLarge), horizontalAlignment = Alignment.CenterHorizontally) {
                    EmptyStateIcon(R.drawable.ic_round_help_outline, MaterialTheme.colorScheme.onSurfaceVariant, size = 48.dp)
                    Text(
                        emptyText, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                        style = TextStyle(fontFamily = PoppinsFamily, fontSize = 15.sp), modifier = Modifier.padding(top = 12.dp),
                    )
                }
                else -> content()
            }
        }
    }
}

private fun Modifier.wrapCenter(): Modifier = this.wrapContentHeight(Alignment.CenterVertically)

/**
 * A rounded outlined row card used by the content sheets. Given its [index] in a list of [count],
 * with M3 Expressive on the rows join into one group: large outer corners, small inner ones, 2dp
 * gaps and no outline.
 */
@Composable
fun SheetRowCard(
    modifier: Modifier = Modifier,
    corner: Dp = 14.dp,
    container: Color = MaterialTheme.colorScheme.surfaceVariant,
    borderColor: Color = MaterialTheme.colorScheme.outline,
    borderWidth: Dp = 0.5.dp,
    verticalMargin: Dp = 5.dp,
    index: Int = -1,
    count: Int = 0,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    if (ani.dantotsu.ui.theme.LocalExpressive.current && index in 0 until count) {
        val outer = 24.dp
        val first = index == 0
        val last = index == count - 1
        // Pressed, a row's inner corners round out towards the group's outer ones.
        val interaction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        val pressed by interaction.collectIsPressedAsState()
        val inner by androidx.compose.animation.core.animateDpAsState(
            if (pressed) 18.dp else 6.dp, MaterialTheme.motionScheme.fastSpatialSpec(), label = "corner",
        )
        Card(
            onClick = onClick,
            shape = RoundedCornerShape(
                topStart = if (first) outer else inner, topEnd = if (first) outer else inner,
                bottomStart = if (last) outer else inner, bottomEnd = if (last) outer else inner,
            ),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            interactionSource = interaction,
            modifier = modifier.springEntrance(index).fillMaxWidth().padding(horizontal = 16.dp).padding(top = if (first) 0.dp else 2.dp),
        ) { content() }
        return
    }
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(corner),
        colors = CardDefaults.cardColors(containerColor = container),
        border = BorderStroke(borderWidth, borderColor),
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = verticalMargin),
    ) { content() }
}

/** Icon tile + title/subtitle + chevron row, as in the news and related-media sheets. */
@Composable
fun InfoRow(icon: Int, title: String, subtitle: String, index: Int = -1, count: Int = 0, onClick: () -> Unit) {
    SheetRowCard(onClick = onClick, corner = 14.dp, index = index, count = count) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip10().background10(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(MaterialTheme.padding.small))
            }
            Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    title, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                )
                Text(
                    subtitle, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = PoppinsFamily, fontSize = 12.sp),
                )
            }
            Icon(
                painterResource(R.drawable.ic_round_arrow_forward_ios_24), null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp).size(16.dp),
            )
        }
    }
}

/** Icon + title/subtitle + chevron card, as the old item_media_info_card (28dp icon, 12dp corners, 1dp outline). */
@Composable
fun MediaInfoCard(icon: Int, title: String, subtitle: String, index: Int = -1, count: Int = 0, onClick: () -> Unit) {
    SheetRowCard(onClick = onClick, corner = 12.dp, borderWidth = 1.dp, verticalMargin = 6.dp, index = index, count = count) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 14.dp).size(28.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                )
                Text(
                    subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = PoppinsFamily, fontSize = 12.sp), modifier = Modifier.padding(top = 2.dp),
                )
            }
            Icon(
                painterResource(R.drawable.ic_round_arrow_forward_ios_24), null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp).size(20.dp),
            )
        }
    }
}

private fun Modifier.clip10(): Modifier = this.then(Modifier.clip(RoundedCornerShape(10.dp)))
private fun Modifier.background10(color: Color): Modifier = this.then(Modifier.background(color))

/** A sheet with a bold title, a rounded search field with a trailing search button and a results area. */
@Composable
fun SearchSheet(
    title: String,
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    loading: Boolean,
    content: @Composable () -> Unit,
) {
    // bottom_sheet_source_search had no grab handle
    SheetSurface(handle = false) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            Text(
                title, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp),
                modifier = Modifier.fillMaxWidth().height(48.dp).wrapContentHeight(Alignment.Bottom),
            )
            val editState = rememberTvEditState()
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                readOnly = editState.readOnly,
                singleLine = true,
                label = { Text(stringResource(R.string.search)) },
                trailingIcon = {
                    Icon(
                        painterResource(R.drawable.ic_round_search_24), null,
                        modifier = Modifier.clickable { onSearch() },
                    )
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { editState.deactivate(); onSearch() }),
                textStyle = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                shape = RoundedCornerShape(28.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedBorderColor = MaterialTheme.colorScheme.primaryContainer,
                    unfocusedContainerColor = MaterialTheme.colorScheme.background,
                    focusedContainerColor = MaterialTheme.colorScheme.background,
                ),
                modifier = Modifier.fillMaxWidth().padding(16.dp).height(56.dp).tvClickToEdit(editState),
            )
            if (loading) {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { ProgressSpinner() }
            } else {
                content()
            }
        }
    }
}
