package ani.dantotsu.settings


import android.app.NotificationManager
import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import ani.dantotsu.ui.components.ComposeItemHolder
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import ani.dantotsu.R
import ani.dantotsu.connections.crashlytics.CrashlyticsInterface
import ani.dantotsu.others.LanguageMapper
import ani.dantotsu.others.LanguageMapper.Companion.getLanguageName
import ani.dantotsu.parsers.MangaSources
import ani.dantotsu.settings.extensionprefs.MangaSourcePreferencesFragment
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.util.Logger
import ani.dantotsu.util.customAlertDialog
import com.google.android.material.tabs.TabLayout
import com.google.android.material.textfield.TextInputLayout
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.extension.manga.MangaExtensionManager
import eu.kanade.tachiyomi.extension.manga.model.MangaExtension
import eu.kanade.tachiyomi.source.ConfigurableSource
import kotlinx.coroutines.launch
import rx.android.schedulers.AndroidSchedulers
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class InstalledMangaExtensionsFragment : BaseInstalledExtensionsFragment(), SearchQueryHandler {
    private var query = ""
    private var _binding: ExtensionListView? = null
    private val binding get() = _binding!!
    private lateinit var extensionsRecyclerView: RecyclerView
    private val skipIcons: Boolean = PrefManager.getVal(PrefName.SkipExtensionIcons)
    private val mangaExtensionManager: MangaExtensionManager = Injekt.get()
    private val extensionsAdapter = MangaExtensionsAdapter(
        { pkg ->
            val name = pkg.name
            val allSettings = pkg.sources.filterIsInstance<ConfigurableSource>()
            if (allSettings.isNotEmpty()) {
                val openPrefFragment: (ConfigurableSource) -> Unit = { source ->
                    changeExtensionsUIVisibility(false, name)
                    val fragment = MangaSourcePreferencesFragment().getInstance(source.id) {
                        changeExtensionsUIVisibility(true)
                    }
                    parentFragmentManager.beginTransaction()
                        .setCustomAnimations(R.anim.slide_up, R.anim.slide_down)
                        .replace(R.id.fragmentExtensionsContainer, fragment)
                        .addToBackStack(null)
                        .commit()
                }
                showConfigurableSourceSelection(
                    requireContext(),
                    allSettings,
                    { getLanguageName(it.lang) },
                    openPrefFragment,
                    { changeExtensionsUIVisibility(true) }
                )
            } else {
                Toast.makeText(requireContext(), "Source is not configurable", Toast.LENGTH_SHORT).show()
            }
        },
        { pkg: MangaExtension.Installed ->
            if (isAdded) {
                mangaExtensionManager.uninstallExtension(pkg.pkgName)
                snackString("Extension uninstalled")
            }
        }, { pkg ->
            if (isAdded) {
                if (pkg.hasUpdate) {
                    update(pkg.pkgName) { mangaExtensionManager.updateExtension(pkg) }
                } else {
                    snackString("No update available")
                }
            }
        }, skipIcons, updating
    )

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = ExtensionListView(requireContext())

        extensionsRecyclerView = binding.recycler
        setupExtensionsRecyclerView(extensionsRecyclerView, extensionsAdapter, ::saveOrder)
        observeFailedExtensions(
            binding,
            mangaExtensionManager.failedExtensionsFlow
        ) { pkgName ->
            mangaExtensionManager.uninstallExtension(pkgName)
        }


        lifecycleScope.launch {
            mangaExtensionManager.installedExtensionsFlow.collect { extensions ->
                showExtensions()
                binding.setUpdateAll(extensions.count { it.hasUpdate }) {
                    mangaExtensionManager.installedExtensionsFlow.value.filter { it.hasUpdate }
                        .forEach { update(it.pkgName) { mangaExtensionManager.updateExtension(it) } }
                }
            }
        }
        return binding.root
    }

    private fun userOrder(): List<MangaExtension.Installed> =
        mangaExtensionManager.installedExtensionsFlow.value.inUserOrder(MangaSources.pinnedMangaSources)

    private fun showExtensions() {
        extensionsAdapter.submitList(
            userOrder().inDisplayOrder().filter { it.name.contains(query, ignoreCase = true) }
        )
    }

    private fun saveOrder(moved: MangaExtension.Installed, displayed: List<MangaExtension.Installed>) {
        val names = userOrder().afterDrag(moved, displayed).map { it.name }
        PrefManager.setVal(PrefName.MangaSourcesOrder, names)
        MangaSources.pinnedMangaSources = names
        MangaSources.performReorderMangaSources()
        showExtensions()
    }

    override fun onDestroyView() {
        super.onDestroyView();_binding = null
    }

    override fun updateContentBasedOnQuery(query: String?) {
        this.query = query.orEmpty()
        showExtensions()
    }

    override fun notifyDataChanged() { // Do nothing
    }

    private class MangaExtensionsAdapter(
        private val onSettingsClicked: (MangaExtension.Installed) -> Unit,
        private val onUninstallClicked: (MangaExtension.Installed) -> Unit,
        private val onUpdateClicked: (MangaExtension.Installed) -> Unit,
        val skipIcons: Boolean,
        private val updating: List<String>,
    ) : ListAdapter<MangaExtension.Installed, ComposeItemHolder>(
        DIFF_CALLBACK_INSTALLED
    ) {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ComposeItemHolder =
            ComposeItemHolder.create(parent)

        override fun onBindViewHolder(holder: ComposeItemHolder, position: Int) {
            val extension = getItem(position)
            val nsfw = extension.contentWarning.badgeLabel()
            val lang = getLanguageName(extension.lang)
            val displayVersion = mangaExtensionDisplayVersion(extension.libVersion, extension.versionName)
            val repo = extension.repoName ?: extension.repository?.let { ani.dantotsu.parsers.ExtensionRepoMetaHelper.getRepoBadgeName(it) } ?: ani.dantotsu.parsers.ExtensionRepoMetaHelper.getInstalledRepo(extension.pkgName)?.let { ani.dantotsu.parsers.ExtensionRepoMetaHelper.getRepoBadgeName(it) }
            val repoBadge = if (!repo.isNullOrBlank()) "@$repo" else ""
            val versionText = listOf(lang, displayVersion, nsfw, repoBadge).filter { it.isNotBlank() }.joinToString(" ")
            holder.show {
                InstalledExtensionRow(
                    name = extension.name, version = versionText, iconUrl = null, iconDrawable = extension.icon,
                    showIcon = !skipIcons, hasUpdate = extension.hasUpdate,
                    updating = extension.pkgName in updating,
                    orphaned = extension.isObsolete,
                    onUpdate = { onUpdateClicked(extension) }, onDelete = { onUninstallClicked(extension) },
                    onSettings = { onSettingsClicked(extension) },
                )
            }
        }

        companion object {
            val DIFF_CALLBACK_INSTALLED =
                object : DiffUtil.ItemCallback<MangaExtension.Installed>() {
                    override fun areItemsTheSame(
                        oldItem: MangaExtension.Installed,
                        newItem: MangaExtension.Installed
                    ): Boolean {
                        return oldItem.pkgName == newItem.pkgName
                    }

                    override fun areContentsTheSame(
                        oldItem: MangaExtension.Installed,
                        newItem: MangaExtension.Installed
                    ): Boolean {
                        return oldItem == newItem
                    }
                }
        }
    }


}
