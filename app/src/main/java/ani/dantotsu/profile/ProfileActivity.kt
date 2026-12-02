package ani.dantotsu.profile

import android.animation.ObjectAnimator
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.PopupMenu
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isGone
import androidx.core.view.updateLayoutParams
import androidx.core.view.updateMargins
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.viewpager2.adapter.FragmentStateAdapter
import ani.dantotsu.R
import ani.dantotsu.blurImage
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.copyToClipboard
import ani.dantotsu.databinding.ActivityProfileBinding
import ani.dantotsu.databinding.ItemProfileAppBarBinding
import ani.dantotsu.initActivity
import ani.dantotsu.loadImage
import ani.dantotsu.media.user.ListActivity
import ani.dantotsu.navBarHeight
import ani.dantotsu.openImage
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.profile.activity.ActivityFragment
import ani.dantotsu.profile.activity.ActivityFragment.Companion.ActivityType
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.statusBarHeight
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.toast
import ani.dantotsu.util.customAlertDialog
import com.google.android.material.appbar.AppBarLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.joery.animatedbottombar.AnimatedBottomBar
import kotlin.math.abs


class ProfileActivity : AppCompatActivity(), AppBarLayout.OnOffsetChangedListener {
    lateinit var binding: ActivityProfileBinding
    private lateinit var bindingProfileAppBar: ItemProfileAppBarBinding
    private var selected: Int = 0
    lateinit var navBar: AnimatedBottomBar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        if (savedInstanceState != null) {
            selected = savedInstanceState.getInt("selectedTab", 0)
        }
        binding = ActivityProfileBinding.inflate(layoutInflater)
        setContentView(binding.root)
        screenWidth = resources.displayMetrics.widthPixels.toFloat()
        setupNavBarTabs()
        loadUserProfile()
    }

    private fun setupNavBarTabs() {
        navBar = binding.profileNavBar
        val feedTab = navBar.createTab(R.drawable.ic_round_filter_24, "Feed")
        val profileTab = navBar.createTab(R.drawable.ic_round_person_24, "Profile")
        val statsTab = navBar.createTab(R.drawable.ic_stats_24, "Stats")
        navBar.addTab(profileTab)
        navBar.addTab(feedTab)
        navBar.addTab(statsTab)
        navBar.visibility = View.GONE
        binding.profileViewPager.isUserInputEnabled = false
    }

    private fun loadUserProfile() {
        lifecycleScope.launch(Dispatchers.IO) {
            val userid = intent.getIntExtra("userId", -1)
            val username = intent.getStringExtra("username") ?: ""
            val respond = when {
                userid > 0 -> Anilist.query.getUserProfile(userid)
                    ?: username.takeIf { it.isNotBlank() }?.let { Anilist.query.getUserProfile(it) }
                username.isNotBlank() -> Anilist.query.getUserProfile(username)
                else -> null
            }
            val user = respond?.data?.user
            if (user == null) {
                toast("User not found")
                finish()
                return@launch
            }

            withContext(Dispatchers.Main) {
                setupUserProfileViews(user, respond)
            }
        }
    }

    private fun setupUserProfileViews(user: Query.UserProfile, respond: Query.UserProfileResponse) {
        setupViewPager(user)
        bindingProfileAppBar = ItemProfileAppBarBinding.bind(binding.root).apply {
            binding.profileProgressBar.visibility = View.GONE
            profileAppBar.visibility = View.VISIBLE
            setupFollowButton(this, user)
            setupProfileMenu(this, user)
            setupProfileHeaderImages(this, user)
            setupProfileCounters(this, user, respond)
        }
    }

    private fun setupViewPager(user: Query.UserProfile) {
        binding.profileViewPager.adapter =
            ViewPagerAdapter(supportFragmentManager, lifecycle, user)
        binding.profileViewPager.setOffscreenPageLimit(3)
        binding.profileViewPager.setCurrentItem(selected, false)
        navBar.visibility = View.VISIBLE
        navBar.selectTabAt(selected)
        navBar.setOnTabSelectListener(object : AnimatedBottomBar.OnTabSelectListener {
            override fun onTabSelected(
                lastIndex: Int,
                lastTab: AnimatedBottomBar.Tab?,
                newIndex: Int,
                newTab: AnimatedBottomBar.Tab
            ) {
                selected = newIndex
                binding.profileViewPager.setCurrentItem(selected, true)
            }
        })
    }

    private fun setupFollowButton(appBarBinding: ItemProfileAppBarBinding, user: Query.UserProfile) {
        appBarBinding.followButton.isGone =
            user.id == Anilist.userid || Anilist.userid == null

        fun followText(): String {
            return getString(
                when {
                    user.isFollowing && user.isFollower -> R.string.mutual
                    user.isFollowing -> R.string.unfollow
                    user.isFollowRequested -> R.string.requested_follow
                    user.isFollower -> R.string.follows_you
                    user.privacy == "FOLLOWER_REQUESTS" || user.isLocked -> R.string.request_to_follow
                    else -> R.string.follow
                }
            )
        }

        appBarBinding.followButton.text = followText()
        appBarBinding.followButton.setOnClickListener {
            lifecycleScope.launch(Dispatchers.IO) {
                if (user.isFollowRequested) {
                    val cancelled = Anilist.mutation.cancelFollowRequest(user.id)
                    if (cancelled != null) {
                        withContext(Dispatchers.Main) {
                            snackString(R.string.success)
                            user.isFollowing = cancelled.isFollowing
                            user.isFollowRequested = cancelled.isFollowRequested
                            appBarBinding.followButton.text = followText()
                        }
                    }
                } else {
                    val res = Anilist.mutation.toggleFollow(user.id)
                    if (res?.data?.toggleFollow != null) {
                        withContext(Dispatchers.Main) {
                            snackString(R.string.success)
                            user.isFollowing = res.data.toggleFollow.isFollowing
                            user.isFollowRequested = res.data.toggleFollow.isFollowRequested
                            appBarBinding.followButton.text = followText()
                        }
                    }
                }
            }
        }
    }

    private fun setupProfileMenu(appBarBinding: ItemProfileAppBarBinding, user: Query.UserProfile) {
        val context = this
        appBarBinding.profileMenuButton.setOnClickListener {
            val popup = PopupMenu(context, appBarBinding.profileMenuButton)
            popup.menuInflater.inflate(R.menu.menu_profile, popup.menu)
            popup.setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    R.id.action_view_on_anilist -> {
                        openLinkInBrowser(getString(R.string.anilist_link, user.name))
                        true
                    }

                    R.id.action_share_profile -> {
                        val shareIntent = Intent(Intent.ACTION_SEND)
                        shareIntent.type = "text/plain"
                        shareIntent.putExtra(
                            Intent.EXTRA_TEXT,
                            getString(R.string.anilist_link, user.name)
                        )
                        startActivity(
                            Intent.createChooser(
                                shareIntent,
                                "Share Profile"
                            )
                        )
                        true
                    }

                    R.id.action_copy_user_id -> {
                        copyToClipboard(user.id.toString(), true)
                        true
                    }

                    R.id.action_block_user -> {
                        if (user.id == Anilist.userid) {
                            snackString("Cannot block yourself")
                            return@setOnMenuItemClickListener true
                        }
                        customAlertDialog().apply {
                            setTitle(R.string.warning)
                            setMessage("Toggle block status for ${user.name}?")
                            setPosButton(R.string.ok) {
                                lifecycleScope.launch(Dispatchers.IO) {
                                    val success = Anilist.mutation.toggleBlock(user.id)
                                    withContext(Dispatchers.Main) {
                                        snackString(if (success) "Updated block status" else "Failed to update block status")
                                    }
                                }
                            }
                            setNegButton(R.string.cancel)
                            show()
                        }
                        true
                    }

                    else -> false
                }
            }
            popup.show()
        }
    }

    private fun setupProfileHeaderImages(appBarBinding: ItemProfileAppBarBinding, user: Query.UserProfile) {
        val context = this
        appBarBinding.apply {
            profileUserAvatar.loadImage(user.avatar?.medium)
            profileUserAvatar.openImage(
                context.getString(R.string.avatar, user.name),
                user.avatar?.medium ?: ""
            )
            profileUserName.text = user.name
            profileUserName.setOnClickListener {
                copyToClipboard(profileUserName.text.toString(), true)
            }

            val bannerAnimations: ImageView =
                if (PrefManager.getVal(PrefName.BannerAnimations)) profileBannerImage else profileBannerImageNoKen

            blurImage(
                bannerAnimations,
                user.bannerImage ?: user.avatar?.medium
            )
            profileBannerImage.updateLayoutParams { height += statusBarHeight }
            profileBannerImageNoKen.updateLayoutParams { height += statusBarHeight }
            profileBannerGradient.updateLayoutParams { height += statusBarHeight }
            profileCloseButton.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin += statusBarHeight }
            profileMenuButton.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin += statusBarHeight }
            profileButtonContainer.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin += statusBarHeight }

            profileBannerImage.openImage(
                context.getString(R.string.banner, user.name),
                user.bannerImage ?: user.avatar?.medium ?: ""
            )

            mMaxScrollSize = profileAppBar.totalScrollRange
            profileAppBar.addOnOffsetChangedListener(context)
            profileCloseButton.setOnClickListener {
                onBackPressedDispatcher.onBackPressed()
            }
        }
    }

    private fun setupProfileCounters(
        appBarBinding: ItemProfileAppBarBinding,
        user: Query.UserProfile,
        respond: Query.UserProfileResponse
    ) {
        val context = this
        appBarBinding.apply {
            profileFollowerCount.text =
                (respond.data.followerPage?.pageInfo?.total ?: 0).toString()
            profileFollowerCountContainer.setOnClickListener {
                ContextCompat.startActivity(
                    context,
                    Intent(context, FollowActivity::class.java)
                        .putExtra("title", getString(R.string.followers))
                        .putExtra("userId", user.id),
                    null
                )
            }
            profileFollowingCount.text =
                (respond.data.followingPage?.pageInfo?.total ?: 0).toString()
            profileFollowingCountContainer.setOnClickListener {
                ContextCompat.startActivity(
                    context,
                    Intent(context, FollowActivity::class.java)
                        .putExtra("title", "Following")
                        .putExtra("userId", user.id),
                    null
                )
            }

            profileAnimeCount.text = (user.statistics?.anime?.count ?: 0).toString()
            profileAnimeCountContainer.setOnClickListener {
                ContextCompat.startActivity(
                    context,
                    Intent(context, ListActivity::class.java)
                        .putExtra("anime", true)
                        .putExtra("userId", user.id)
                        .putExtra("username", user.name),
                    null
                )
            }

            profileMangaCount.text = (user.statistics?.manga?.count ?: 0).toString()
            profileMangaCountContainer.setOnClickListener {
                ContextCompat.startActivity(
                    context,
                    Intent(context, ListActivity::class.java)
                        .putExtra("anime", false)
                        .putExtra("userId", user.id)
                        .putExtra("username", user.name),
                    null
                )
            }
        }
    }

    //Collapsing UI Stuff
    private var isCollapsed = false
    private val percent = 65
    private var mMaxScrollSize = 0
    private var screenWidth: Float = 0f

    override fun onOffsetChanged(appBar: AppBarLayout, i: Int) {
        if (mMaxScrollSize == 0) mMaxScrollSize = appBar.totalScrollRange
        val percentage = abs(i) * 100 / mMaxScrollSize

        with(bindingProfileAppBar) {
            profileUserAvatarContainer.visibility =
                if (profileUserAvatarContainer.scaleX == 0f) View.GONE else View.VISIBLE
            val duration = (200 * PrefManager.getVal<Float>(PrefName.AnimationSpeed)).toLong()
            if (percentage >= percent && !isCollapsed) {
                isCollapsed = true
                ObjectAnimator.ofFloat(profileUserDataContainer, "translationX", screenWidth)
                    .setDuration(duration).start()
                ObjectAnimator.ofFloat(profileUserAvatarContainer, "translationX", screenWidth)
                    .setDuration(duration).start()
                ObjectAnimator.ofFloat(profileButtonContainer, "translationX", screenWidth)
                    .setDuration(duration).start()
                profileBannerImage.pause()
            }
            if (percentage <= percent && isCollapsed) {
                isCollapsed = false
                ObjectAnimator.ofFloat(profileUserDataContainer, "translationX", 0f)
                    .setDuration(duration).start()
                ObjectAnimator.ofFloat(profileUserAvatarContainer, "translationX", 0f)
                    .setDuration(duration).start()
                ObjectAnimator.ofFloat(profileButtonContainer, "translationX", 0f)
                    .setDuration(duration).start()

                if (PrefManager.getVal(PrefName.BannerAnimations)) profileBannerImage.resume()
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("selectedTab", selected)
    }

    override fun onResume() {
        if (this::navBar.isInitialized) {
            navBar.selectTabAt(selected)
        }
        super.onResume()
    }

    private class ViewPagerAdapter(
        fragmentManager: FragmentManager,
        lifecycle: Lifecycle,
        private val user: Query.UserProfile
    ) :
        FragmentStateAdapter(fragmentManager, lifecycle) {

        override fun getItemCount(): Int = 3
        override fun createFragment(position: Int): Fragment = when (position) {
            0 -> ProfileFragment.newInstance(user)
            1 -> ActivityFragment.newInstance(ActivityType.OTHER_USER, user.id)
            2 -> StatsFragment.newInstance(user)
            else -> ProfileFragment.newInstance(user)
        }
    }
}
