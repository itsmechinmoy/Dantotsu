package ani.dantotsu.media

import ani.dantotsu.setAnimation
import android.content.Intent
import android.view.ViewGroup
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.getAppString
import ani.dantotsu.others.ImageViewDialog
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.profile.User
import ani.dantotsu.profile.UserGridCard
import ani.dantotsu.ui.components.ComposeItemHolder

class MediaSocialAdapter(
    val user: ArrayList<User>,
    val type: String,
    val activity: FragmentActivity
) : RecyclerView.Adapter<ComposeItemHolder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ComposeItemHolder =
        ComposeItemHolder.create(parent, matchWidth = false)

    override fun onBindViewHolder(holder: ComposeItemHolder, position: Int) {
        setAnimation(holder.itemView.context, holder.itemView)
        val u = user[position]
        val score = u.score?.div(10.0) ?: 0.0
        val info = when (u.status) {
            "CURRENT" -> if (type == "ANIME") getAppString(R.string.watching) else getAppString(R.string.reading)
            else -> u.status ?: ""
        }
        holder.show {
            val context = LocalContext.current
            UserGridCard(
                name = u.name, avatar = u.pfp, info = info, score = score,
                progress = u.progress.toString(), total = " | ${u.totalEpisodes ?: "~"}",
                onClick = {
                    ContextCompat.startActivity(context, Intent(context, ProfileActivity::class.java).putExtra("userId", u.id), null)
                },
                onAvatarLongClick = {
                    ImageViewDialog.newInstance(activity, activity.getString(R.string.avatar, u.name), u.pfp)
                },
            )
        }
    }

    override fun getItemCount(): Int = user.size
}
