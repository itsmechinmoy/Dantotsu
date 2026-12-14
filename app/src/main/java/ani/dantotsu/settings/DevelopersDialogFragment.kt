package ani.dantotsu.settings

import ani.dantotsu.zoomEntrance
import androidx.compose.foundation.lazy.rememberLazyListState
import ani.dantotsu.ui.components.fadingEdges
import androidx.compose.foundation.layout.wrapContentHeight
import ani.dantotsu.ui.components.cardViewColor
import androidx.compose.runtime.saveable.rememberSaveable
import ani.dantotsu.ui.theme.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import androidx.fragment.app.viewModels
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.connections.github.Contributors
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.components.SheetSurface
import ani.dantotsu.ui.theme.PoppinsFamily

/** Lists the project's contributors from GitHub. */
class DevelopersDialogFragment : ComposeBottomSheetFragment() {
    private val viewModel: DevelopersViewModel by viewModels()

    @Composable
    override fun Content() {
        val developers by viewModel.developers.collectAsState()
        val failed by viewModel.failed.collectAsState()
        PeopleSheet(R.string.devs, developers, loading = developers == null && !failed)
    }
}

/** Title, then a list of [Developer] cards that open their link; shared by the developers and forks sheets. */
@Composable
internal fun PeopleSheet(title: Int, people: List<Developer>?, loading: Boolean) {
    SheetSurface {
        Text(
            stringResource(title),
            color = MaterialTheme.colorScheme.onSurface,
            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp),
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .wrapContentHeight(Alignment.Bottom),
        )
        Box(Modifier.fillMaxWidth().heightIn(min = 120.dp), contentAlignment = Alignment.Center) {
            if (loading) {
                CircularProgressIndicator()
            } else if (people != null) {
                val state = rememberLazyListState()
                LazyColumn(Modifier.fadingEdges(state), state, PaddingValues(16.dp)) {
                    items(people) { DeveloperCard(it) }
                }
            }
        }
    }
}

@Composable
private fun DeveloperCard(dev: Developer) {
    Row(
        Modifier
            .zoomEntrance()
            .fillMaxWidth()
            .padding(MaterialTheme.padding.small)
            .clip(RoundedCornerShape(16.dp))
            .background(cardViewColor())
            .clickable { openLinkInBrowser(dev.url) }
            .padding(MaterialTheme.padding.medium),
    ) {
        NetworkImage(dev.pfp, Modifier.size(64.dp).clip(CircleShape))
        Column(Modifier.weight(1f).padding(start = 16.dp).align(Alignment.CenterVertically)) {
            Text(
                dev.name,
                color = MaterialTheme.colorScheme.secondary,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
            )
            Text(
                dev.role,
                color = MaterialTheme.colorScheme.onSurface,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
