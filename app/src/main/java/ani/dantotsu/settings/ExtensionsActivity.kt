package ani.dantotsu.settings

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import ani.dantotsu.R
import ani.dantotsu.initActivity
import ani.dantotsu.media.MediaType
import ani.dantotsu.others.LanguageMapper
import ani.dantotsu.parsers.ParserTestActivity
import ani.dantotsu.parsers.novel.NovelExtensionManager
import ani.dantotsu.settings.paging.ExtensionPagingHelper
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import ani.dantotsu.ui.tv.keepFocusOnCurrentPage
import ani.dantotsu.ui.tv.rememberTvEditState
import ani.dantotsu.ui.tv.tvClickToEdit
import ani.dantotsu.util.customAlertDialog
import eu.kanade.tachiyomi.extension.anime.AnimeExtensionManager
import eu.kanade.tachiyomi.extension.manga.MangaExtensionManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class ExtensionsActivity : AppCompatActivity(), ExtensionsPrefHost {
    private val tabs = EXTENSION_MANAGER_TABS
    private var selectedTab by mutableIntStateOf(0)
    private var query by mutableStateOf("")
    private var prefShown by mutableStateOf(false)
    private var title by mutableStateOf("")

    /** Called by installed-extension fragments when they open a settings page over the lists. */
    override fun setPrefFragmentShown(shown: Boolean, titleName: String?) {
        prefShown = shown
        title = if (shown) titleName ?: "" else getString(R.string.extensions)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        title = getString(R.string.extensions)

        supportFragmentManager.addOnBackStackChangedListener {
            val has = supportFragmentManager.findFragmentById(R.id.fragmentExtensionsContainer) != null
            setPrefFragmentShown(has, title)
        }

        setContent {
            DantotsuTheme {
                val focus = LocalFocusManager.current
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding().imePadding()) {
                    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            title, color = MaterialTheme.colorScheme.primary,
                            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
                            modifier = Modifier.weight(1f).padding(horizontal = 32.dp),
                        )
                        if (!prefShown) {
                            HeaderIcon(R.drawable.ic_round_search_sources_24) {
                                startActivity(Intent(this@ExtensionsActivity, ParserTestActivity::class.java))
                            }
                            HeaderIcon(R.drawable.ic_github) { openRepositories() }
                            if (!tabs[selectedTab].contains("Installed")) {
                                HeaderIcon(R.drawable.ic_round_translate_24) { pickLanguage() }
                            }
                            Box(Modifier.padding(end = 16.dp))
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        Column(Modifier.fillMaxSize()) {
                            if (!prefShown) {
                                PrimaryScrollableTabRow(
                                    selectedTabIndex = selectedTab,
                                    containerColor = MaterialTheme.colorScheme.background,
                                    edgePadding = 16.dp,
                                ) {
                                    tabs.forEachIndexed { i, name ->
                                        Tab(
                                            selected = selectedTab == i,
                                            onClick = { selectedTab = i },
                                            text = {
                                                Text(name.uppercase(), style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp))
                                            },
                                        )
                                    }
                                }
                            }
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                // A ViewPager2 as before, so the tabs can be swiped. It stays composed while a
                                // settings page is open: a new one would leave the lists empty.
                                AndroidView(
                                    factory = { ctx -> createPager(ctx) { focus.clearFocus() } },
                                    update = { pager ->
                                        pager.visibility = if (prefShown) android.view.View.GONE else android.view.View.VISIBLE
                                        if (pager.currentItem != selectedTab) pager.currentItem = selectedTab
                                    },
                                    modifier = Modifier.fillMaxSize(),
                                )
                                AndroidView(
                                    factory = { ctx ->
                                        android.widget.FrameLayout(ctx).apply { id = R.id.fragmentExtensionsContainer }
                                    },
                                    update = { it.visibility = if (prefShown) android.view.View.VISIBLE else android.view.View.GONE },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                    if (!prefShown) {
                        val editState = rememberTvEditState()
                        val keyboard = LocalSoftwareKeyboardController.current
                        OutlinedTextField(
                            value = query,
                            onValueChange = {
                                query = it
                                (supportFragmentManager.findFragmentByTag("f$selectedTab") as? SearchQueryHandler)
                                    ?.updateContentBasedOnQuery(it.trim())
                            },
                            readOnly = editState.readOnly,
                            singleLine = true,
                            label = { Text(getString(R.string.search), style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp)) },
                            trailingIcon = { Icon(painterResource(R.drawable.ic_round_search_24), null) },
                            textStyle = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = {
                                editState.deactivate()
                                focus.clearFocus()
                                keyboard?.hide()
                            }),
                            shape = RoundedCornerShape(28.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.background,
                                unfocusedContainerColor = MaterialTheme.colorScheme.background,
                            ),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).tvClickToEdit(editState),
                        )
                    }
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun HeaderIcon(icon: Int, onClick: () -> Unit) {
        Icon(
            painterResource(icon), null, tint = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.size(48.dp).clickable(onClick = onClick).padding(12.dp),
        )
    }

    private fun createPager(context: android.content.Context, onPageChanged: () -> Unit): ViewPager2 =
        ViewPager2(context).apply {
            id = R.id.extensionsViewPager
            keepFocusOnCurrentPage()
            offscreenPageLimit = 1
            adapter = object : FragmentStateAdapter(this@ExtensionsActivity) {
                override fun getItemCount(): Int = tabs.size
                override fun createFragment(position: Int): Fragment = createTab(position)
            }
            setCurrentItem(selectedTab, false)
            registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
                override fun onPageSelected(position: Int) {
                    selectedTab = position
                    query = ""
                    onPageChanged()
                    (supportFragmentManager.findFragmentByTag("f$position") as? SearchQueryHandler)
                        ?.updateContentBasedOnQuery("")
                }
            })
        }

    private fun createTab(position: Int): Fragment = createExtensionManagerTab(position)

    private fun selectedMediaType(): MediaType = extensionManagerMediaType(selectedTab)

    private fun pickLanguage() {
        openExtensionLanguagePicker(this, selectedMediaType()) {
            (supportFragmentManager.findFragmentByTag("f$selectedTab") as? SearchQueryHandler)?.notifyDataChanged()
        }
    }

    private fun openRepositories() {
        openExtensionRepositories(this, selectedMediaType(), supportFragmentManager)
    }
}

internal val EXTENSION_MANAGER_TABS = listOf(
    "Installed Anime", "Available Anime", "Installed Manga", "Available Manga", "Installed Novels", "Available Novels",
)

internal fun createExtensionManagerTab(position: Int): Fragment = when (position) {
    0 -> InstalledAnimeExtensionsFragment()
    1 -> AnimeExtensionsFragment()
    2 -> InstalledMangaExtensionsFragment()
    3 -> MangaExtensionsFragment()
    4 -> InstalledNovelExtensionsFragment()
    5 -> NovelExtensionsFragment()
    else -> AnimeExtensionsFragment()
}

internal fun extensionManagerMediaType(tabIndex: Int): MediaType {
    val name = EXTENSION_MANAGER_TABS.getOrElse(tabIndex) { "" }
    return when {
        name.contains("Manga") -> MediaType.MANGA
        name.contains("Novels") -> MediaType.NOVEL
        else -> MediaType.ANIME
    }
}

internal fun extensionManagerRepoLanguages(type: MediaType): Set<String> = when (type) {
    MediaType.ANIME -> ExtensionPagingHelper.availableLanguages(
        Injekt.get<AnimeExtensionManager>().availableExtensionsFlow.value,
    )
    MediaType.MANGA -> ExtensionPagingHelper.availableLanguages(
        Injekt.get<MangaExtensionManager>().availableExtensionsFlow.value,
    )
    MediaType.NOVEL -> ExtensionPagingHelper.availableLanguages(Injekt.get<NovelExtensionManager>())
}

internal fun openExtensionLanguagePicker(
    activity: FragmentActivity,
    type: MediaType,
    onPicked: () -> Unit,
) {
    val offered = extensionManagerRepoLanguages(type)
    val languages = listOf("all") + offered.sortedWith(
        compareBy({ it != LanguageMapper.MULTI_FILTER }, { LanguageMapper.getLanguageName(it).lowercase() }),
    )
    val names = languages.map { if (it == "all") activity.getString(R.string.all) else LanguageMapper.getLanguageName(it) }
    activity.customAlertDialog().apply {
        setTitle(activity.getString(R.string.language))
        singleChoiceItems(names.toTypedArray(), languages.indexOf(ExtensionPagingHelper.activeLanguage(offered))) { selected ->
            PrefManager.setVal(PrefName.LangSort, languages[selected])
            onPicked()
        }
        show()
    }
}

internal fun openExtensionRepositories(
    activity: FragmentActivity,
    type: MediaType,
    fm: FragmentManager = activity.supportFragmentManager,
) {
    val repos: Set<String> = when (type) {
        MediaType.ANIME -> PrefManager.getVal(PrefName.AnimeExtensionRepos)
        MediaType.MANGA -> PrefManager.getVal(PrefName.MangaExtensionRepos)
        MediaType.NOVEL -> PrefManager.getVal(PrefName.NovelExtensionRepos)
    }
    AddRepositoryBottomSheet.newInstance(
        type, repos.toList(), AddRepositoryBottomSheet::addRepo, AddRepositoryBottomSheet::removeRepo,
    ).show(fm, "add_repo")
}

interface SearchQueryHandler {
    fun updateContentBasedOnQuery(query: String?)
    fun notifyDataChanged()
}
