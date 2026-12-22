package ani.dantotsu.profile

import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import ani.dantotsu.ui.components.fadingEdges
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.layout.offset
import ani.dantotsu.ui.components.uniqueKeys
import ani.dantotsu.ui.theme.padding
import android.content.Intent
import android.os.Bundle
import android.widget.ImageView
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import ani.dantotsu.ui.components.ProgressSpinner
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.blurImage
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.User
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ani.dantotsu.initActivity
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.components.ScreenTopBar
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily

class FollowActivity : AppCompatActivity() {
    private val viewModel: FollowViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        val title = intent.getStringExtra("title")
        val userID = intent.getIntExtra("userId", 0)
        viewModel.load(title, userID)

        setContent {
            DantotsuTheme {
                val users by viewModel.users.collectAsState()
                val loading by viewModel.loading.collectAsState()
                val layout by viewModel.layout.collectAsState()
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).navigationBarsPadding()) {
                    ScreenTopBar(title ?: "", onBack = { onBackPressedDispatcher.onBackPressed() }) {
                        LayoutToggle(layout, viewModel::setLayout)
                    }
                    Box(Modifier.fillMaxSize()) {
                        val list = users
                        if (list != null) {
                            if (layout == 1) {
                                val grid = rememberLazyGridState()
                                LazyVerticalGrid(
                                    columns = GridCells.Adaptive(120.dp),
                                    state = grid,
                                    modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp).fadingEdges(grid),
                                ) {
                                    val keys = list.uniqueKeys { it.id }
                                    itemsIndexed(list, key = { i, _ -> keys[i] }) { _, user -> FollowerGridItem(user, ::onUserClick) }
                                }
                            } else {
                                val rows = rememberLazyListState()
                                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp).fadingEdges(rows), rows) {
                                    val keys = list.uniqueKeys { it.id }
                                    itemsIndexed(list, key = { i, _ -> keys[i] }) { _, user -> FollowerRow(user, ::onUserClick) }
                                }
                            }
                        }
                        if (loading) ProgressSpinner(Modifier.align(Alignment.Center))
                    }
                }
            }
        }
    }

    private fun onUserClick(id: Int) {
        startActivity(Intent(this, ProfileActivity::class.java).putExtra("userId", id))
    }
}

@Composable
private fun LayoutToggle(selected: Int, onSelect: (Int) -> Unit) {
    // old toolbar: the grid card sat at marginEnd 46 and the list card at 8, so they overlap by 10dp
    Surface(shape = RoundedCornerShape(16.dp), color = colorResource(R.color.nav_bg_inv), modifier = Modifier.offset(x = 10.dp)) {
        androidx.compose.foundation.layout.Row {
            Icon(
                painterResource(R.drawable.ic_round_grid_view_24), null,
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(48.dp).padding(12.dp).alpha(if (selected == 1) 1f else 0.33f).clickable { onSelect(1) },
            )
        }
    }
    Surface(shape = RoundedCornerShape(16.dp), color = colorResource(R.color.nav_bg_inv)) {
        Icon(
            painterResource(R.drawable.ic_round_view_list_24), null,
            tint = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.size(48.dp).padding(12.dp).scale(scaleX = -1f, scaleY = 1f).alpha(if (selected == 0) 1f else 0.33f).clickable { onSelect(0) },
        )
    }
}

@Composable
private fun FollowerRow(user: User, onClick: (Int) -> Unit) {
    var following by remember(user.id) { mutableStateOf(user.isFollowing) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    Box(
        Modifier.fillMaxWidth().padding(top = 16.dp).height(90.dp).clip(RoundedCornerShape(24.dp))
            .background(colorResource(R.color.bg_white)).clickable { onClick(user.id) }
    ) {
        AndroidView(
            factory = { ctx -> ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP } },
            update = { blurImage(it, user.bannerImage ?: user.avatar?.medium) },
            modifier = Modifier.fillMaxSize().clipToBounds(),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(colorResource(R.color.nav_bg_inv), colorResource(R.color.nav_bg)))
            )
        )
        NetworkImage(
            user.avatar?.medium,
            Modifier.align(Alignment.CenterStart).padding(start = 16.dp).size(64.dp).clip(ani.dantotsu.ui.components.avatarShape()),
        )
        Text(
            user.name ?: "Unknown",
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 18.sp),
            modifier = Modifier.align(Alignment.CenterStart).padding(start = 100.dp, end = 110.dp),
        )
        val showChip = !(user.id == Anilist.userid || Anilist.userid == null || following == null || user.isFollower == null)
        if (showChip) {
            val label = context.getString(
                when {
                    following == true && user.isFollower == true -> R.string.mutual
                    following == true -> R.string.unfollow
                    user.isFollower == true -> R.string.follows_you
                    else -> R.string.follow
                }
            )
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 12.dp).height(24.dp).clickable {
                    scope.launch {
                        val res = withContext(Dispatchers.IO) { Anilist.mutation.toggleFollow(user.id) }
                        if (res?.data?.toggleFollow != null) {
                            snackString(R.string.success)
                            user.isFollowing = res.data.toggleFollow.isFollowing
                            following = user.isFollowing
                        }
                    }
                },
            ) {
                Box(Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                    Text(
                        label,
                        color = MaterialTheme.colorScheme.primary,
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 10.sp),
                    )
                }
            }
        }
    }
}

@Composable
private fun FollowerGridItem(user: User, onClick: (Int) -> Unit) {
    Column(
        Modifier.padding(MaterialTheme.padding.small).clickable { onClick(user.id) },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        NetworkImage(user.avatar?.medium, Modifier.size(92.dp).clip(ani.dantotsu.ui.components.avatarShape()))
        Text(
            user.name ?: "Unknown",
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            style = TextStyle(fontFamily = PoppinsFamily, fontSize = 14.sp),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
