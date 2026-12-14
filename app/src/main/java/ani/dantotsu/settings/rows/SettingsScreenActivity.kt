package ani.dantotsu.settings.rows

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import ani.dantotsu.initActivity
import ani.dantotsu.navBarHeight
import ani.dantotsu.statusBarHeight
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.theme.DantotsuTheme

/**
 * Shows one [SettingsScreen]. The group activities (PlayerSettingsActivity, ...) are thin
 * subclasses so intents and the manifest keep their names.
 */
abstract class SettingsScreenActivity : AppCompatActivity(), SettingsHost {

    abstract val screen: SettingsScreen

    override val activity: AppCompatActivity get() = this

    /** Sections whose advanced rows are open; shared per screen, see [openSections]. */
    private val expanded: MutableSet<Int> get() = openSections.getOrPut(screen.id) { HashSet() }

    private var items by mutableStateOf<List<ScreenItem>>(emptyList())

    /** Bumped on every refresh; rows read their value again when it changes. */
    private var tick by mutableIntStateOf(0)

    /** Runs before the first draw, e.g. to read intent extras. */
    protected open fun onScreenCreate(savedInstanceState: Bundle?) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        onScreenCreate(savedInstanceState)

        val highlight = intent.getStringExtra(EXTRA_ROW)
        val highlighted = highlight?.let { id -> screen.rows().firstOrNull { it.id == id } }
        savedInstanceState?.getIntArray(STATE_EXPANDED)?.let { expanded.addAll(it.toList()) }
        if (savedInstanceState == null) intent.getIntArrayExtra(EXTRA_OPEN_SECTIONS)?.let { expanded.addAll(it.toList()) }
        if (highlighted?.advanced == true) {
            expanded += ScreenItems.sectionOf(screen.sections(), highlighted.id)
        }
        val highlightId = if (savedInstanceState == null) highlighted?.id else null
        refresh()

        val density = resources.displayMetrics.density
        setContent {
            DantotsuTheme {
                val listState = rememberLazyListState()
                val flashId = remember { highlightId }
                if (flashId != null) {
                    LaunchedEffect(Unit) {
                        val index = items.indexOfFirst { it.key == flashId }
                        // +1 for the title item; leave a little of the row above in view.
                        if (index >= 0) listState.scrollToItem(index + 1, -(resources.displayMetrics.heightPixels / 4))
                    }
                }
                SettingsScreenContent(
                    title = screen.title,
                    icon = screen.icon,
                    items = items,
                    tick = tick,
                    host = this,
                    listState = listState,
                    topInset = (statusBarHeight / density).dp,
                    bottomInset = (navBarHeight / density).dp,
                    highlightId = flashId,
                    onToggleSection = { section ->
                        if (!expanded.remove(section)) expanded += section
                        refresh()
                    },
                    onBack = { onBackPressedDispatcher.onBackPressed() },
                )
            }
        }
    }

    override fun refresh() {
        items = ScreenItems.build(screen.sections(), expanded)
        tick++
    }

    /** This screen with its open sections, for [ani.dantotsu.settings.data.ProcessRestart]. */
    fun reopenIntent(): Intent = Intent(this, this::class.java).putExtra(EXTRA_OPEN_SECTIONS, expanded.toIntArray())

    override fun onResume() {
        super.onResume()
        // Values can change on screens and dialogs opened from here.
        refresh()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putIntArray(STATE_EXPANDED, expanded.toIntArray())
    }

    companion object {
        /** Row id to scroll to and flash (from search). */
        const val EXTRA_ROW = "settings_row"
        private const val STATE_EXPANDED = "settings_open_sections"
        private const val EXTRA_OPEN_SECTIONS = "settings_reopen_sections"

        /**
         * Open advanced sections by screen id, for the life of the process. Rows that restart
         * the process (DNS, proxy) pass the open sections along in [reopenIntent].
         */
        private val openSections = HashMap<String, MutableSet<Int>>()

        /** Tests start every screen with its sections closed. */
        @androidx.annotation.VisibleForTesting
        internal fun closeAllSections() = openSections.clear()

        fun intent(context: Context, screen: SettingsScreen, rowId: String? = null) =
            Intent(context, screen.activity).apply { rowId?.let { putExtra(EXTRA_ROW, it) } }
    }
}
