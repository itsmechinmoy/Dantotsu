package ani.dantotsu.home

import android.animation.ObjectAnimator
import android.annotation.SuppressLint
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import androidx.core.view.marginBottom
import androidx.core.view.updatePaddingRelative
import androidx.fragment.app.Fragment
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.bottomBarOrNull
import ani.dantotsu.connections.MediaServiceType
import ani.dantotsu.connections.anilist.AniMangaSearchResults
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.AnilistMangaViewModel
import ani.dantotsu.connections.anilist.getUserId
import ani.dantotsu.connections.mapping.IdMapper
import ani.dantotsu.databinding.FragmentMangaBinding
import ani.dantotsu.media.CarouselLogoResolver
import ani.dantotsu.media.MediaAdaptor
import ani.dantotsu.media.ProgressAdapter
import ani.dantotsu.navBarHeight
import ani.dantotsu.px
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.statusBarHeight
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

class MangaFragment : Fragment() {
    private var _binding: FragmentMangaBinding? = null
    private val binding get() = _binding!!
    private lateinit var mangaPageAdapter: MangaPageAdapter

    private val isNovel: Boolean
        get() = arguments?.getBoolean(ARG_IS_NOVEL, false) ?: false

    val model: AnilistMangaViewModel by lazy {
        ViewModelProvider(requireActivity())[
            if (isNovel) "manga_vm_novel" else "manga_vm_manga",
            AnilistMangaViewModel::class.java
        ]
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentMangaBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onDestroyView() {
        super.onDestroyView()
        Refresh.activity.remove(this.hashCode())
        _binding = null
    }

    private fun resolveCutoutHeight(): Int {
        var height = statusBarHeight
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val displayCutout = activity?.window?.decorView?.rootWindowInsets?.displayCutout
            if (displayCutout != null && displayCutout.boundingRects.size > 0) {
                height = max(
                    statusBarHeight,
                    min(
                        displayCutout.boundingRects[0].width(),
                        displayCutout.boundingRects[0].height()
                    )
                )
            }
        }
        return height
    }

    private fun setupScrollBehavior(
        scope: androidx.lifecycle.LifecycleCoroutineScope,
        layout: LinearLayoutManager,
        isLoading: () -> Boolean,
        setLoading: (Boolean) -> Unit
    ) {
        var visible = false
        fun animate() {
            val start = if (visible) 0f else 1f
            val end = if (!visible) 0f else 1f
            ObjectAnimator.ofFloat(binding.mangaPageScrollTop, "scaleX", start, end).apply {
                duration = 300
                interpolator = OvershootInterpolator(2f)
                start()
            }
            ObjectAnimator.ofFloat(binding.mangaPageScrollTop, "scaleY", start, end).apply {
                duration = 300
                interpolator = OvershootInterpolator(2f)
                start()
            }
        }

        binding.mangaPageScrollTop.setOnClickListener {
            binding.mangaPageRecyclerView.scrollToPosition(4)
            binding.mangaPageRecyclerView.smoothScrollToPosition(0)
        }

        binding.mangaPageRecyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(v: RecyclerView, dx: Int, dy: Int) {
                if (!v.canScrollVertically(1) &&
                    model.aniMangaSearchResults.hasNextPage &&
                    model.aniMangaSearchResults.results.isNotEmpty() &&
                    !isLoading()
                ) {
                    setLoading(true)
                    scope.launch(Dispatchers.IO) {
                        model.loadNextPage(model.aniMangaSearchResults)
                    }
                }
                if (layout.findFirstVisibleItemPosition() > 1 && !visible) {
                    binding.mangaPageScrollTop.visibility = View.VISIBLE
                    visible = true
                    animate()
                }
                if (!v.canScrollVertically(-1)) {
                    visible = false
                    animate()
                    scope.launch {
                        delay(300)
                        binding.mangaPageScrollTop.visibility = View.GONE
                    }
                }
                super.onScrolled(v, dx, dy)
            }
        })
    }

    @SuppressLint("NotifyDataSetChanged")
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val scope = viewLifecycleOwner.lifecycleScope

        val height = resolveCutoutHeight()
        binding.mangaRefresh.setSlingshotDistance(height + 128)
        binding.mangaRefresh.setProgressViewEndTarget(false, height + 128)
        binding.mangaRefresh.setOnRefreshListener {
            Refresh.activity[this.hashCode()]!!.postValue(true)
        }

        binding.mangaPageRecyclerView.updatePaddingRelative(bottom = navBarHeight + 160f.px)

        mangaPageAdapter = MangaPageAdapter(isNovel = isNovel)
        var loading = true
        if (model.notSet) {
            model.notSet = false
            model.aniMangaSearchResults = AniMangaSearchResults(
                "MANGA",
                isAdult = false,
                onList = false,
                format = if (isNovel) "NOVEL" else null,
                results = arrayListOf(),
                hasNextPage = true,
                sort = Anilist.sortBy[1]
            )
        }
        val popularAdaptor = MediaAdaptor(1, model.aniMangaSearchResults.results, requireActivity())
        val progressAdaptor = ProgressAdapter(searched = model.searched)
        binding.mangaPageRecyclerView.adapter =
            ConcatAdapter(mangaPageAdapter, popularAdaptor, progressAdaptor)
        val layout = LinearLayoutManager(requireContext())
        binding.mangaPageRecyclerView.layoutManager = layout
        ani.dantotsu.util.BounceEffect.apply(binding.mangaPageRecyclerView)

        setupScrollBehavior(scope, layout, { loading }, { loading = it })
        setupAdapterReadyObserver()

                var oldIncludeList = true

        mangaPageAdapter.onIncludeListClick = { checked ->
            oldIncludeList = !checked
            loading = true
            model.aniMangaSearchResults.results.clear()
            popularAdaptor.notifyDataSetChanged()
            scope.launch(Dispatchers.IO) {
                model.loadPopular(
                    if (isNovel) "NOVEL" else "MANGA",
                    sort = Anilist.sortBy[1],
                    onList = checked
                )
            }
        }

        IdMapper.mangaLoadedLiveData.observe(viewLifecycleOwner) { loaded ->
            if (loaded == true) {
                popularAdaptor.notifyDataSetChanged()
            }
        }

        model.getPopular().observe(viewLifecycleOwner) {
            if (it != null) {
                HomePageAdapterHelper.handlePopularResults(
                    it, model.aniMangaSearchResults, popularAdaptor, progressAdaptor, oldIncludeList,
                    { updated -> oldIncludeList = updated },
                    { msg -> snackString(msg) },
                    getString(R.string.jobless_message)
                )
                loading = false
            }
        }

        fun load() = scope.launch(Dispatchers.Main) {
            mangaPageAdapter.updateAvatar()
        }

        setupRefreshObserver(scope)
    }

    override fun onResume() {
        if (!model.loaded) Refresh.activity[this.hashCode()]!!.postValue(true)
        //make sure mangaPageAdapter is initialized
        if (mangaPageAdapter.trendingViewPager != null) {
            binding.root.requestApplyInsets()
            binding.root.requestLayout()
        }
        if (this::mangaPageAdapter.isInitialized && _binding != null) {
            mangaPageAdapter.updateNotificationCount()
        }
        super.onResume()
    }

    private fun setupAdapterReadyObserver() {
        mangaPageAdapter.ready.observe(viewLifecycleOwner) { i ->
            if (i == true) {
                if (isNovel || MediaServiceType.current() != MediaServiceType.MANGABAKA) {
                    model.getPopularNovel().observe(viewLifecycleOwner) {
                        if (it != null) {
                            mangaPageAdapter.updateNovel(MediaAdaptor(0, it, requireActivity()), it)
                        }
                    }
                }
                if (!isNovel) {
                    model.getPopularManga().observe(viewLifecycleOwner) {
                        if (it != null) {
                            mangaPageAdapter.updateTrendingManga(
                                MediaAdaptor(0, it, requireActivity()),
                                it
                            )
                        }
                    }
                    model.getPopularManhwa().observe(viewLifecycleOwner) {
                        if (it != null) {
                            mangaPageAdapter.updateTrendingManhwa(
                                MediaAdaptor(
                                    0,
                                    it,
                                    requireActivity()
                                ), it
                            )
                        }
                    }
                }
                model.getTopRated().observe(viewLifecycleOwner) {
                    if (it != null) {
                        mangaPageAdapter.updateTopRated(MediaAdaptor(0, it, requireActivity()), it)
                    }
                }
                model.getMostFav().observe(viewLifecycleOwner) {
                    if (it != null) {
                        mangaPageAdapter.updateMostFav(MediaAdaptor(0, it, requireActivity()), it)
                    }
                }
                if (mangaPageAdapter.trendingViewPager != null) {
                    mangaPageAdapter.updateHeight()
                    model.getTrending().observe(viewLifecycleOwner) {
                        if (it != null) {
                            if (PrefManager.getVal(PrefName.CarouselClearLogo)) {
                                viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
                                    CarouselLogoResolver.preload(it)
                                }
                            }
                            mangaPageAdapter.updateTrending(
                                MediaAdaptor(
                                    if (PrefManager.getVal(PrefName.SmallView)) 3 else 2,
                                    it,
                                    requireActivity(),
                                    viewPager = mangaPageAdapter.trendingViewPager
                                )
                            )
                            mangaPageAdapter.updateAvatar()
                        }
                    }
                }
                binding.mangaPageScrollTop.translationY =
                    -(navBarHeight + (bottomBarOrNull?.height ?: 0) + (bottomBarOrNull?.marginBottom ?: 0)).toFloat()
            }
        }
    }

    private fun setupRefreshObserver(
        scope: androidx.lifecycle.LifecycleCoroutineScope
    ) {
        fun load() = scope.launch(Dispatchers.Main) {
            mangaPageAdapter.updateAvatar()
        }
        var running = false
        val live = Refresh.activity.getOrPut(this.hashCode()) { MutableLiveData(true) }
        live.observe(viewLifecycleOwner) {
            if (!running && it) {
                running = true
                scope.launch {
                    withContext(Dispatchers.IO) {
                        if (ani.dantotsu.connections.MediaServiceType.current() != ani.dantotsu.connections.MediaServiceType.ANILIST) {
                            withContext(Dispatchers.Main) { load() }
                        } else {
                            if (Anilist.userid == null) {
                                Anilist.userid =
                                    PrefManager.getNullableVal<String>(PrefName.AnilistUserId, null)
                                        ?.toIntOrNull()
                            }
                            getUserId(context) {
                                load()
                            }
                        }
                    }
                    val isPullToRefresh = _binding?.mangaRefresh?.isRefreshing == true
                    val loadedOk = withContext(Dispatchers.IO) {
                        model.loadAll(
                            onList = PrefManager.getVal(PrefName.PopularMangaList),
                            forceRefresh = isPullToRefresh,
                            isNovel = isNovel,
                        )
                    }
                    model.loaded = loadedOk

                    live.postValue(false)
                    _binding?.mangaRefresh?.isRefreshing = false
                    running = false
                }
            }
        }
    }

    companion object {
        private const val ARG_IS_NOVEL = "is_novel"

        fun newInstance(isNovel: Boolean = false): MangaFragment {
            return MangaFragment().apply {
                arguments = Bundle().apply {
                    putBoolean(ARG_IS_NOVEL, isNovel)
                }
            }
        }
    }

}
