package ani.dantotsu.settings.extensionprefs

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.view.View
import androidx.core.os.bundleOf
import androidx.lifecycle.lifecycleScope
import androidx.preference.PreferenceFragmentCompat
import ani.dantotsu.R
import ani.dantotsu.getThemeColor
import ani.dantotsu.snackString
import ani.dantotsu.themes.ThemeManager
import eu.kanade.tachiyomi.PreferenceScreen
import eu.kanade.tachiyomi.animesource.ConfigurableAnimeSource
import eu.kanade.tachiyomi.data.preference.SharedPreferencesDataStore
import eu.kanade.tachiyomi.source.anime.getPreferenceKey
import eu.kanade.tachiyomi.widget.TachiyomiTextInputEditText.Companion.setIncognito
import tachiyomi.domain.source.anime.service.AnimeSourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class AnimeSourcePreferencesFragment : PreferenceFragmentCompat() {
    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        preferenceScreen = try {
            populateAnimePreferenceScreen()
        } catch (e: Exception) {
            snackString(e.message ?: "Unknown error")
            preferenceManager.createPreferenceScreen(requireContext())
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(requireActivity()).applyTheme()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.setBackgroundColor(requireContext().getThemeColor(com.google.android.material.R.attr.backgroundColor))
        view.isClickable = true
        view.isFocusable = true
    }

    private var onCloseAction: (() -> Unit)? = null

    override fun onDestroyView() {
        super.onDestroyView()
        try {
            onCloseAction?.invoke()
        } catch (e: Exception) {
            // Ignore if parent detached during destroy
        }
    }

    private fun populateAnimePreferenceScreen(): PreferenceScreen {
        val sourceId = requireArguments().getLong(SOURCE_ID)
        val source = Injekt.get<AnimeSourceManager>().get(sourceId) as? ConfigurableAnimeSource
            ?: error("Source with id: $sourceId not found!")
        val sharedPreferences =
            requireContext().getSharedPreferences(source.getPreferenceKey(), Context.MODE_PRIVATE)
        val dataStore = SharedPreferencesDataStore(sharedPreferences)
        preferenceManager.preferenceDataStore = dataStore
        val sourceScreen = preferenceManager.createPreferenceScreen(requireContext())
        source.setupPreferenceScreen(sourceScreen)
        configureExtensionPreferenceGroup(sourceScreen, lifecycleScope)
        val downloadResPref = androidx.preference.Preference(requireContext()).apply {
            key = "pref_download_resolution_priority"
            title = requireContext().getString(R.string.custom_extension_resolution_priority)
            val current = ani.dantotsu.settings.saving.PrefManager.getPreferredDownloadResolutions(source.name)
            summary = current.joinToString(", ")
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                ani.dantotsu.settings.ResolutionPriorityDialog.show(requireContext(), source.name) { updated ->
                    summary = updated.joinToString(", ")
                }
                true
            }
        }
        sourceScreen.addPreference(downloadResPref)
        return sourceScreen
    }

    fun getInstance(
        sourceId: Long,
        onCloseAction: (() -> Unit)? = null
    ): AnimeSourcePreferencesFragment {
        val fragment = AnimeSourcePreferencesFragment()
        fragment.arguments = bundleOf(SOURCE_ID to sourceId)
        fragment.onCloseAction = onCloseAction
        return fragment
    }

    companion object { //idk why it needs both
        private const val SOURCE_ID = "source_id"
    }
}

class InitialAnimeSourcePreferencesFragment(
    val sharedPreferences: SharedPreferences,
    val source: ConfigurableAnimeSource,
    val currContext: Context
) : PreferenceFragmentCompat() {
    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        preferenceScreen = try {
            populateAnimePreferenceScreen()
        } catch (e: Exception) {
            snackString(e.message ?: "Unknown error")
            preferenceManager.createPreferenceScreen(requireContext())
        }
        //set background color
        val color =
            requireContext().getThemeColor(com.google.android.material.R.attr.backgroundColor)
        view?.setBackgroundColor(color)
    }


    fun populateAnimePreferenceScreen(): PreferenceScreen {
        val dataStore = SharedPreferencesDataStore(sharedPreferences)
        preferenceManager.preferenceDataStore = dataStore
        val sourceScreen = preferenceManager.createPreferenceScreen(requireContext())
        source.setupPreferenceScreen(sourceScreen)
        configureExtensionPreferenceGroup(sourceScreen, lifecycleScope)
        val downloadResPref = androidx.preference.Preference(requireContext()).apply {
            key = "pref_download_resolution_priority"
            title = requireContext().getString(R.string.custom_extension_resolution_priority)
            val current = ani.dantotsu.settings.saving.PrefManager.getPreferredDownloadResolutions(source.name)
            summary = current.joinToString(", ")
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                ani.dantotsu.settings.ResolutionPriorityDialog.show(requireContext(), source.name) { updated ->
                    summary = updated.joinToString(", ")
                }
                true
            }
        }
        sourceScreen.addPreference(downloadResPref)
        return sourceScreen
    }
}
