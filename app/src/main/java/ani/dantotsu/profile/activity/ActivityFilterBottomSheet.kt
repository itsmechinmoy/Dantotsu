package ani.dantotsu.profile.activity

import androidx.compose.foundation.layout.size
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import ani.dantotsu.ui.components.ListDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.theme.PoppinsFamily

class ActivityFilterBottomSheet : ComposeBottomSheetFragment() {

    private var currentFilter: ActivityFilterType = ActivityFilterType.ALL
    private var onFilterApplied: ((ActivityFilterType) -> Unit)? = null

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    override fun Content() {
        var selected by remember { mutableStateOf(currentFilter) }
        val labels = listOf(
            ActivityFilterType.ALL to R.string.all,
            ActivityFilterType.TEXT to R.string.text,
            ActivityFilterType.ANIME_PROGRESS to R.string.anime_progress,
            ActivityFilterType.MANGA_PROGRESS to R.string.manga_progress,
            ActivityFilterType.ALL_PROGRESS to R.string.all_progress,
            ActivityFilterType.MESSAGES to R.string.messages,
            ActivityFilterType.PINNED to R.string.pinned,
            ActivityFilterType.SUBSCRIBED to R.string.subscribed_activities,
        )
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, top = 16.dp, end = 20.dp, bottom = 24.dp)) {
            Text(
                stringResource(R.string.filter_activity),
                color = MaterialTheme.colorScheme.onSurface,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp),
            )
            Text(
                stringResource(R.string.filter_activity_subtitle),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = TextStyle(fontFamily = PoppinsFamily, fontSize = 13.sp),
                modifier = Modifier.padding(top = 4.dp),
            )
            ListDivider(Modifier.padding(vertical = 16.dp))
            Text(
                stringResource(R.string.filter_by_type),
                color = MaterialTheme.colorScheme.onSurface,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                modifier = Modifier.padding(bottom = 12.dp),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                labels.forEach { (type, label) ->
                    FilterChip(
                        selected = selected == type,
                        onClick = { selected = type },
                        label = { Text(stringResource(label)) },
                        leadingIcon = if (selected == type) {
                            { Icon(painterResource(R.drawable.ic_check), null, Modifier.size(18.dp)) }
                        } else null,
                        shape = ani.dantotsu.ui.components.chipShape(selected == type),
                    )
                }
            }
            Button(
                onClick = {
                    onFilterApplied?.invoke(selected)
                    dismiss()
                },
                // 48dp less the insets a MaterialButton keeps above and below
                modifier = Modifier.fillMaxWidth().padding(top = 24.dp).height(48.dp).padding(vertical = 6.dp),
            ) {
                Text(
                    stringResource(R.string.apply_filters),
                    color = Color.White,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                )
            }
        }
    }

    companion object {
        fun newInstance(
            currentFilter: ActivityFilterType,
            onFilterApplied: (ActivityFilterType) -> Unit
        ): ActivityFilterBottomSheet {
            return ActivityFilterBottomSheet().apply {
                this.currentFilter = currentFilter
                this.onFilterApplied = onFilterApplied
            }
        }
    }
}

enum class ActivityFilterType {
    ALL,
    TEXT,
    ANIME_PROGRESS,
    MANGA_PROGRESS,
    ALL_PROGRESS,
    MESSAGES,
    PINNED,
    SUBSCRIBED
}
