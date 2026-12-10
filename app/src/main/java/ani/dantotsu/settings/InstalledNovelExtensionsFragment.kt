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
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.tabs.TabLayout
import com.google.android.material.textfield.TextInputLayout
import ani.dantotsu.util.customAlertDialog
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.connections.crashlytics.CrashlyticsInterface
import ani.dantotsu.others.LanguageMapper
import ani.dantotsu.parsers.NovelSources
import ani.dantotsu.parsers.novel.NovelExtension
import com.bumptech.glide.Glide
import ani.dantotsu.parsers.novel.NovelExtensionManager
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.util.Logger
import eu.kanade.tachiyomi.data.notification.Notifications
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import rx.android.schedulers.AndroidSchedulers
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.util.Locale

class InstalledNovelExtensionsFragment : BaseInstalledExtensionsFragment(), SearchQueryHandler {
    private var _binding: ExtensionListView? = null
    private val binding get() = _binding!!
    private lateinit var extensionsRecyclerView: RecyclerView
    private val skipIcons: Boolean = PrefManager.getVal(PrefName.SkipExtensionIcons)
    private val novelExtensionManager: NovelExtensionManager = Injekt.get()
    private val extensionsAdapter = NovelExtensionsAdapter(
        { ext ->
            showExtensionInfoDialog(ext)
        },
        { ext ->
            if (isAdded) {
                when (ext) {
                    is NovelExtension.JsPlugin -> {
                        novelExtensionManager.uninstallLnReaderPlugin(ext.pkgName)
                        snackString("Extension uninstalled")
                    }
                    is NovelExtension.Tsundoku -> {
                        novelExtensionManager.tsundokuManager.uninstall(ext.pkgName)
                        snackString("Extension uninstalled")
                    }
                    else -> {}
                }
            }
        },
        { ext ->
            if (isAdded) {
                val context = requireContext()
                val notificationManager =
                    context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                when (ext) {
                    is NovelExtension.JsPlugin -> {
                        if (ext.hasUpdate) {
                            lifecycleScope.launch {
                                val success = novelExtensionManager.updateLnReaderPlugin(ext.pkgName)
                                if (success) {
                                    snackString("Extension updated")
                                } else {
                                    snackString("Update failed")
                                }
                            }
                        } else {
                            snackString("No update available")
                        }
                    }
                    is NovelExtension.Tsundoku -> {
                        if (ext.hasUpdate) {
                            lifecycleScope.launch {
                                val success = novelExtensionManager.tsundokuManager.update(ext.pkgName)
                                snackString(if (success) "Extension updated" else "Update failed")
                            }
                        } else {
                            snackString("No update available")
                        }
                    }
                    else -> snackString("No update available")
                }
            }
        }, skipIcons
    )

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = ExtensionListView(requireContext())

        extensionsRecyclerView = binding.recycler
        setupExtensionsRecyclerView(extensionsRecyclerView, extensionsAdapter) {
            extensionsAdapter.updatePref()
        }
        lifecycleScope.launch {
            novelExtensionManager.allInstalledExtensionsFlow.collect { extensions ->
                extensionsAdapter.updateData(sortToNovelSourcesList(extensions))
            }
        }
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            novelExtensionManager.findAvailableExtensions()
        }
        return binding.root
    }

    private fun sortToNovelSourcesList(inpt: List<NovelExtension>): List<NovelExtension> {
        val sourcesMap = inpt.associateBy { it.name }
        val orderedSources = NovelSources.pinnedNovelSources.mapNotNull { name ->
            sourcesMap[name]
        }
        return orderedSources + inpt.filter { !NovelSources.pinnedNovelSources.contains(it.name) }
    }

    private fun showExtensionInfoDialog(ext: NovelExtension) {
        requireContext().customAlertDialog().apply {
            setTitle(ext.name)
            val msg = buildString {
                append("Package: ${ext.pkgName}\n")
                append("Version: ${ext.versionName}\n")
            }
            setMessage(msg)
            setPosButton(R.string.ok)
            show()
        }
    }


    override fun onDestroyView() {
        super.onDestroyView();_binding = null
    }

    override fun updateContentBasedOnQuery(query: String?) {
        lifecycleScope.launch {
            val allInstalled = novelExtensionManager.allInstalledExtensionsFlow.first()
            extensionsAdapter.filter(
                query ?: "",
                sortToNovelSourcesList(allInstalled)
            )
        }
    }

    override fun notifyDataChanged() { // do nothing
    }

    private class NovelExtensionsAdapter(
        private val onSettingsClicked: (NovelExtension) -> Unit,
        private val onUninstallClicked: (NovelExtension) -> Unit,
        private val onUpdateClicked: (NovelExtension) -> Unit,
        val skipIcons: Boolean
    ) : ListAdapter<NovelExtension, ComposeItemHolder>(
        DIFF_CALLBACK_INSTALLED
    ) {

        fun updateData(newExtensions: List<NovelExtension>) {
            submitList(newExtensions)
        }

        fun updatePref() {
            val map = currentList.map { it.name }
            PrefManager.setVal(PrefName.NovelSourcesOrder, map)
            NovelSources.pinnedNovelSources = map
            NovelSources.performReorderNovelSources()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ComposeItemHolder =
            ComposeItemHolder.create(parent)

        override fun onBindViewHolder(holder: ComposeItemHolder, position: Int) {
            val extension = getItem(position)
            var versionText = ""
            var iconUrl: String? = null
            var hasUpdate = false
            when (extension) {
                is NovelExtension.JsPlugin -> {
                    val lang = LanguageMapper.getLanguageName(extension.plugin.lang)
                    val repo = ani.dantotsu.parsers.ExtensionRepoMetaHelper.getInstalledRepo(extension.pkgName)?.let { ani.dantotsu.parsers.ExtensionRepoMetaHelper.getRepoBadgeName(it) }
                    val repoBadge = if (!repo.isNullOrBlank()) "@$repo" else ""
                    versionText = listOf(lang, extension.versionName, repoBadge).filter { it.isNotBlank() }.joinToString(" ")
                    iconUrl = extension.iconUrl
                    hasUpdate = extension.hasUpdate
                }
                is NovelExtension.Tsundoku -> {
                    val lang = LanguageMapper.getLanguageName(extension.ext.lang)
                    versionText = listOf(lang, extension.versionName).filter { it.isNotBlank() }.joinToString(" ")
                    iconUrl = extension.iconUrl
                    hasUpdate = extension.hasUpdate
                }
                else -> {}
            }
            holder.show {
                InstalledExtensionRow(
                    name = extension.name, version = versionText, iconUrl = iconUrl, iconDrawable = null,
                    showIcon = !skipIcons, hasUpdate = hasUpdate,
                    onUpdate = { onUpdateClicked(extension) }, onDelete = { onUninstallClicked(extension) },
                    onSettings = { onSettingsClicked(extension) },
                )
            }
        }

        fun filter(query: String, currentList: List<NovelExtension>) {
            val filteredList = ArrayList<NovelExtension>()
            for (extension in currentList) {
                if (extension.name.lowercase(Locale.ROOT).contains(query.lowercase(Locale.ROOT))) {
                    filteredList.add(extension)
                }
            }
            if (filteredList != currentList)
                submitList(filteredList)
        }

        companion object {
            val DIFF_CALLBACK_INSTALLED =
                object : DiffUtil.ItemCallback<NovelExtension>() {
                    override fun areItemsTheSame(
                        oldItem: NovelExtension,
                        newItem: NovelExtension
                    ): Boolean {
                        return oldItem.pkgName == newItem.pkgName
                    }

                    override fun areContentsTheSame(
                        oldItem: NovelExtension,
                        newItem: NovelExtension
                    ): Boolean {
                        return oldItem == newItem
                    }
                }
        }
    }
}