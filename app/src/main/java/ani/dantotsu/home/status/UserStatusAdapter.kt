package ani.dantotsu.home.status

import android.content.Intent
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import androidx.compose.ui.platform.LocalContext
import ani.dantotsu.media.StoryBubble
import ani.dantotsu.ui.components.ComposeItemHolder
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.getAppString
import ani.dantotsu.loadImage
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.profile.User
import ani.dantotsu.setAnimation
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.snackString
import ani.dantotsu.util.ActivityMarkdownCreator

fun sortUserStatusList(users: List<User>): ArrayList<User> {
    if (users.isEmpty()) return arrayListOf()
    val watchedActivity = PrefManager.getCustomVal<Set<String>>("activities", emptySet())
        .mapNotNull { it.toIntOrNull() }.toSet()

    val currentUser = users.firstOrNull { it.id == Anilist.userid }
    val otherUsers = users.filter { it.id != Anilist.userid }

    val sortedOthers = otherUsers.sortedWith(
        compareBy<User> { user ->
            user.activity.isNotEmpty() && user.activity.all { watchedActivity.contains(it.id) }
        }.thenByDescending { user ->
            user.activity.maxOfOrNull { it.createdAt } ?: 0
        }
    )

    val result = ArrayList<User>()
    if (currentUser != null) {
        result.add(currentUser)
    }
    result.addAll(sortedOthers)
    return result
}

class UserStatusAdapter(userList: ArrayList<User>) :
    RecyclerView.Adapter<ComposeItemHolder>() {

    private val user: ArrayList<User> = sortUserStatusList(userList)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        ComposeItemHolder.create(parent, matchWidth = false)

    override fun onBindViewHolder(holder: ComposeItemHolder, position: Int) {
        setAnimation(holder.itemView.context, holder.itemView)
        val u = user[position]
        val watched = PrefManager.getCustomVal<Set<String>>("activities", emptySet())
            .mapNotNull { it.toIntOrNull() }.toSet()
        holder.show {
            val context = LocalContext.current
            StoryBubble(
                name = if (Anilist.userid == u.id) getAppString(R.string.your_story) else u.name,
                avatar = u.pfp,
                parts = u.activity.size,
                seen = u.activity.map { watched.contains(it.id) },
                isUser = u.id == Anilist.userid,
                onClick = {
                    if (u.activity.isEmpty()) {
                        snackString("No activity")
                    } else {
                        StatusActivity.user = user
                        ContextCompat.startActivity(
                            context, Intent(context, StatusActivity::class.java).putExtra("position", position), null
                        )
                    }
                },
                onLongClick = {
                    if (u.id == Anilist.userid) {
                        ContextCompat.startActivity(
                            context, Intent(context, ActivityMarkdownCreator::class.java).putExtra("type", "activity"), null
                        )
                    } else {
                        ContextCompat.startActivity(
                            context, Intent(context, ProfileActivity::class.java).putExtra("userId", u.id), null
                        )
                    }
                },
            )
        }
    }

    override fun getItemCount(): Int = user.size
}
