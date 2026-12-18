package ani.dantotsu.profile

import androidx.compose.foundation.lazy.rememberLazyListState
import ani.dantotsu.ui.components.fadingEdges
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.components.SheetSurface
import ani.dantotsu.ui.theme.PoppinsFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "Liked by": the users who liked an activity or reply, each a profile card. */
class UsersDialogFragment : ComposeBottomSheetFragment() {

    private var userList = arrayListOf<User>()
    fun userList(user: ArrayList<User>) {
        userList = user
    }

    @Composable
    override fun Content() {
        SheetSurface {
            Text(
                stringResource(R.string.liked_by),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp),
                modifier = Modifier.fillMaxWidth().height(48.dp).wrapContentHeight(Alignment.Bottom),
            )
            val state = rememberLazyListState()
            LazyColumn(Modifier.fadingEdges(state), state, PaddingValues(16.dp)) {
                items(userList) { UserCard(it) }
            }
        }
    }
}

/** A user's banner card: avatar, name and, when it applies, the follow chip. Tapping opens the profile. */
@Composable
internal fun UserCard(user: User) {
    val context = LocalContext.current
    val rescueMode = remember { PrefManager.getVal<Boolean>(PrefName.RescueMode) }
    val scope = rememberCoroutineScope()
    var isFollowing by remember(user) { mutableStateOf(user.isFollowing) }
    val showChip = !(rescueMode || user.id == Anilist.userid || user.isFollowing == null)

    fun chipText() = when {
        isFollowing == true && user.isFollower == true -> R.string.mutual
        isFollowing == true -> R.string.unfollow
        user.isFollower == true -> R.string.follows_you
        else -> R.string.follow
    }

    Box(
        Modifier
            .fillMaxWidth()
            .padding(top = 16.dp)
            .height(90.dp)
            .clip(RoundedCornerShape(24.dp))
            .clickable {
                if (rescueMode) {
                    ani.dantotsu.profile.service.ServiceProfileActivity.open(context, ani.dantotsu.connections.MediaServiceType.MAL, user.name)
                } else {
                    context.startActivity(Intent(context, ProfileActivity::class.java).putExtra("userId", user.id))
                }
            },
    ) {
        NetworkImage(if (rescueMode) user.pfp else user.banner ?: user.pfp, Modifier.fillMaxSize())
        androidx.compose.ui.viewinterop.AndroidView(
            factory = { ctx -> android.widget.ImageView(ctx).apply { setImageResource(R.drawable.linear_gradient_nav) } },
            modifier = Modifier.fillMaxWidth().height(92.dp),
        )
        NetworkImage(
            user.pfp,
            Modifier.align(Alignment.CenterStart).padding(start = 16.dp).size(64.dp).clip(CircleShape),
        )
        Text(
            user.name,
            color = MaterialTheme.colorScheme.onBackground,
            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 18.sp),
            modifier = Modifier.align(Alignment.CenterStart).padding(start = 100.dp),
        )
        if (showChip) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 12.dp)
                    .height(24.dp)
                    .clickable {
                        scope.launch(Dispatchers.IO) {
                            val res = Anilist.mutation.toggleFollow(user.id)
                            if (res?.data?.toggleFollow != null) {
                                withContext(Dispatchers.Main) {
                                    snackString(R.string.success)
                                    user.isFollowing = res.data.toggleFollow.isFollowing
                                    isFollowing = user.isFollowing
                                }
                            }
                        }
                    },
            ) {
                Box(Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                    Text(
                        stringResource(chipText()),
                        color = MaterialTheme.colorScheme.primary,
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 10.sp),
                    )
                }
            }
        }
    }
}
