package ani.dantotsu.home

import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import ani.dantotsu.MediaPageTransformer
import ani.dantotsu.media.MediaAdaptor
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

private const val TRENDING_AUTO_SCROLL_DELAY_MS = 4000L

/**
 * Shared setup for the trending carousel on the Anime and Manga pages: adapter, page transformer
 * and the optional auto-advance (driven by the pager's own message queue, so nothing is left
 * running once the view is gone).
 */
fun ViewPager2.setupTrending(adaptor: MediaAdaptor) {
    this.adapter = adaptor
    offscreenPageLimit = 3
    getChildAt(0).overScrollMode = RecyclerView.OVER_SCROLL_NEVER
    setPageTransformer(MediaPageTransformer())
    val advance = Runnable { currentItem += 1 }
    registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
        override fun onPageSelected(position: Int) {
            removeCallbacks(advance)
            if (PrefManager.getVal(PrefName.TrendingScroller)) {
                postDelayed(advance, TRENDING_AUTO_SCROLL_DELAY_MS)
            }
        }
    })
}
