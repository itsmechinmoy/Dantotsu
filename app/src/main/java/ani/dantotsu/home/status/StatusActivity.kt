package ani.dantotsu.home.status

import android.os.Bundle
import android.view.ViewGroup
import android.widget.FrameLayout
import android.view.animation.Animation
import android.view.animation.AnimationUtils
import androidx.appcompat.app.AppCompatActivity
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.api.Activity
import ani.dantotsu.home.status.listener.StoriesCallback
import ani.dantotsu.initActivity
import ani.dantotsu.navBarHeight
import ani.dantotsu.profile.User
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.statusBarHeight
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.util.Logger

class StatusActivity : AppCompatActivity(), StoriesCallback {
    private lateinit var activity: ArrayList<User>
    private lateinit var stories: Stories
    private var position: Int = -1
    private lateinit var slideInLeft: Animation
    private lateinit var slideOutRight: Animation
    private lateinit var slideOutLeft: Animation
    private lateinit var slideInRight: Animation
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        stories = Stories(this)
        setContentView(
            FrameLayout(this).apply {
                addView(stories, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            }
        )
        activity = user
        position = intent.getIntExtra("position", -1)
        (stories.parent as FrameLayout).setPadding(0, statusBarHeight, 0, navBarHeight)
        slideInLeft = AnimationUtils.loadAnimation(this, R.anim.slide_in_left)
        slideOutRight = AnimationUtils.loadAnimation(this, R.anim.slide_out_right)
        slideOutLeft = AnimationUtils.loadAnimation(this, R.anim.slide_out_left)
        slideInRight = AnimationUtils.loadAnimation(this, R.anim.slide_in_right)

        val key = "activities"
        val watchedActivity = PrefManager.getCustomVal<Set<String>>(key, emptySet())
            .mapNotNull { it.toIntOrNull() }.toSet()
        if (activity.getOrNull(position) != null) {
            val startFrom = findFirstNonMatch(watchedActivity, activity[position].activity)
            val startIndex = if (startFrom > 0) startFrom else 0
            stories.setStoriesList(
                activityList = activity[position].activity,
                startIndex = startIndex + 1
            )
        } else {
            Logger.log("index out of bounds for position $position of size ${activity.size}")
            finish()
        }

    }

    private fun findFirstNonMatch(watchedActivity: Set<Int>, activity: List<Activity>): Int {
        for (activityItem in activity) {
            if (activityItem.id !in watchedActivity) {
                return activity.indexOf(activityItem)
            }
        }
        return -1
    }

    override fun onPause() {
        super.onPause()
        stories.pause()
    }

    override fun onResume() {
        super.onResume()
        if (hasWindowFocus())
            stories.resume()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            stories.resume()
        } else {
            stories.pause()
        }
    }

    override fun onStoriesEnd() {
        position += 1
        if (position < activity.size) {
            val key = "activities"
            val watchedActivity = PrefManager.getCustomVal<Set<Int>>(key, setOf())
            val startFrom = findFirstNonMatch(watchedActivity, activity[position].activity)
            val startIndex = if (startFrom > 0) startFrom else 0
            stories.startAnimation(slideOutLeft)
            stories.setStoriesList(activity[position].activity, startIndex + 1)
            stories.startAnimation(slideInRight)
        } else {
            finish()
        }
    }

    override fun onStoriesStart() {
        position -= 1
        if (position >= 0 && activity[position].activity.isNotEmpty()) {
            val key = "activities"
            val watchedActivity = PrefManager.getCustomVal<Set<Int>>(key, setOf())
            val startFrom = findFirstNonMatch(watchedActivity, activity[position].activity)
            val startIndex = if (startFrom > 0) startFrom else 0
            stories.startAnimation(slideOutRight)
            stories.setStoriesList(activity[position].activity, startIndex + 1)
            stories.startAnimation(slideInLeft)
        } else {
            finish()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        val current = PrefManager.getVal<Boolean>(PrefName.RefreshStatus)
        PrefManager.setVal(PrefName.RefreshStatus, !current)
    }

    companion object {
        var user: ArrayList<User> = arrayListOf()
    }
}
