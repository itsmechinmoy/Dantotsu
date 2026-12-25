package ani.dantotsu.offline

import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.material3.Tab
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.foundation.layout.height
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.Fragment
import ani.dantotsu.R
import ani.dantotsu.connections.MediaServiceType
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.MediaIndexClient
import ani.dantotsu.isOnline
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.startMainActivity
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class OfflineFragment : Fragment() {
    private var offline = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        offline = PrefManager.getVal(PrefName.OfflineMode)
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                DantotsuTheme {
                    val ctx = requireContext()
                    val isAnilist = MediaServiceType.current() == MediaServiceType.ANILIST
                    val hasCachedOfflineIndex by produceState(initialValue = false, key1 = isAnilist) {
                        value = if (isAnilist) {
                            withContext(Dispatchers.IO) {
                                MediaIndexClient.hasCachedData(ctx) || Anilist.query.hasHomePageCache()
                            }
                        } else {
                            false
                        }
                    }
                    Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                        QueueTabs()
                        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Text(
                                stringResource(R.string.sad), color = MaterialTheme.colorScheme.primary,
                                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Thin, fontSize = 64.sp),
                            )
                            Text(
                                if (offline) "Offline Mode" else stringResource(R.string.no_internet),
                                color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center,
                                modifier = Modifier.width(200.dp),
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp, vertical = 128.dp),
                        ) {
                            Button(
                                onClick = {
                                    val ctx = requireContext()
                                    if (offline && isOnline(ctx)) {
                                        PrefManager.setVal(PrefName.OfflineMode, false)
                                        startMainActivity(requireActivity())
                                    } else if (isOnline(ctx)) {
                                        startMainActivity(requireActivity())
                                    }
                                },
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.height(52.dp),
                            ) {
                                Icon(painterResource(R.drawable.ic_round_refresh_24), null, modifier = Modifier.size(18.dp))
                                Text(
                                    if (offline) "Go Online" else stringResource(R.string.refresh),
                                    modifier = Modifier.padding(start = 8.dp),
                                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
                                )
                            }
                            if (!offline && isAnilist && hasCachedOfflineIndex) {
                                OutlinedButton(
                                    onClick = {
                                        Anilist.allowOfflineCacheInMain = true
                                        Anilist.setAnilistDisabled(true)
                                        Anilist.offlinePromptShownThisSession = true
                                        startMainActivity(requireActivity())
                                    },
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.height(52.dp),
                                ) {
                                    Text(
                                        stringResource(R.string.use_offline_cache),
                                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /** The two "(WIP)" queue tabs the old screen showed along its top edge. */
    @Composable
    private fun QueueTabs() {
        var selected by remember { mutableIntStateOf(0) }
        PrimaryTabRow(selectedTabIndex = selected, containerColor = Color.Transparent) {
            listOf(R.string.anime_queue, R.string.manga_queue).forEachIndexed { i, title ->
                Tab(
                    selected = selected == i,
                    onClick = { selected = i },
                    selectedContentColor = MaterialTheme.colorScheme.primary,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.height(48.dp),
                    text = {
                        Text(
                            stringResource(title).uppercase(),
                            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                        )
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        offline = PrefManager.getVal(PrefName.OfflineMode)
    }
}
