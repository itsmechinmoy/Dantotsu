package ani.dantotsu.profile

import ani.dantotsu.setAnimation
import android.content.Intent
import android.view.ViewGroup
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.ui.components.ComposeItemHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class UsersAdapter(private val user: MutableList<User>, private val grid: Boolean = false) :
    RecyclerView.Adapter<ComposeItemHolder>() {

    private val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ComposeItemHolder =
        ComposeItemHolder.create(parent, matchWidth = !grid)

    override fun onBindViewHolder(holder: ComposeItemHolder, position: Int) {
        setAnimation(holder.itemView.context, holder.itemView)
        val u = user.getOrNull(position) ?: return
        holder.show {
            val context = LocalContext.current
            val open = {
                if (rescueMode) {
                    ani.dantotsu.profile.service.ServiceProfileActivity.open(context, ani.dantotsu.connections.MediaServiceType.MAL, u.name)
                } else {
                    ContextCompat.startActivity(context, Intent(context, ProfileActivity::class.java).putExtra("userId", u.id), null)
                }
            }
            if (grid) {
                UserGridCard(name = u.name, avatar = u.pfp, onClick = open)
            } else {
                val scope = LocalLifecycleOwner.current.lifecycleScope
                fun followText(): String = context.getString(
                    when {
                        u.isFollowing == true && u.isFollower == true -> R.string.mutual
                        u.isFollowing == true -> R.string.unfollow
                        u.isFollower == true -> R.string.follows_you
                        else -> R.string.follow
                    }
                )
                var chip by remember(u.id) { mutableStateOf(followText()) }
                val showChip = !(rescueMode || u.id == Anilist.userid || u.isFollowing == null)
                UserBannerCard(
                    name = u.name, avatar = u.pfp,
                    banner = if (rescueMode) u.pfp else u.banner ?: u.pfp,
                    chip = if (showChip) chip else null,
                    onChipClick = {
                        scope.launch(Dispatchers.IO) {
                            val res = Anilist.mutation.toggleFollow(u.id)
                            if (res?.data?.toggleFollow != null) {
                                withContext(Dispatchers.Main) {
                                    snackString(R.string.success)
                                    u.isFollowing = res.data.toggleFollow.isFollowing
                                    chip = followText()
                                }
                            }
                        }
                    },
                    onClick = open,
                )
            }
        }
    }

    override fun getItemCount(): Int = user.size
}
