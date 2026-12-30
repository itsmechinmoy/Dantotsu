package ani.dantotsu.settings.extensionprefs

import android.content.Context
import android.os.Bundle
import android.view.View
import androidx.core.os.bundleOf
import androidx.lifecycle.LifecycleCoroutineScope
import androidx.lifecycle.lifecycleScope
import androidx.preference.DialogPreference
import androidx.preference.EditTextPreference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroup
import androidx.preference.forEach
import androidx.preference.getOnBindEditTextListener
import ani.dantotsu.getThemeColor
import ani.dantotsu.snackString
import ani.dantotsu.themes.ThemeManager
import eu.kanade.tachiyomi.PreferenceScreen
import eu.kanade.tachiyomi.data.preference.SharedPreferencesDataStore
import eu.kanade.tachiyomi.source.ConfigurableSource
import eu.kanade.tachiyomi.source.manga.getPreferenceKey
import eu.kanade.tachiyomi.widget.TachiyomiTextInputEditText.Companion.setIncognito
import tachiyomi.domain.source.manga.service.MangaSourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class MangaSourcePreferencesFragment : PreferenceFragmentCompat() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(requireActivity()).applyTheme()
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        preferenceScreen = populateMangaPreferenceScreen()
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

    fun populateMangaPreferenceScreen(): PreferenceScreen {
        val sourceId = requireArguments().getLong(SOURCE_ID)
        val source = Injekt.get<MangaSourceManager>().get(sourceId) as? ConfigurableSource
        if (source == null) {
            snackString("Source preferences unavailable")
            return preferenceManager.createPreferenceScreen(requireContext())
        }
        val sharedPreferences =
            requireContext().getSharedPreferences(source.getPreferenceKey(), Context.MODE_PRIVATE)
        val dataStore = SharedPreferencesDataStore(sharedPreferences)
        preferenceManager.preferenceDataStore = dataStore
        val sourceScreen = preferenceManager.createPreferenceScreen(requireContext())
        source.setupPreferenceScreen(sourceScreen)
        configureExtensionPreferenceGroup(sourceScreen, lifecycleScope)

        return sourceScreen
    }

    fun getInstance(
        sourceId: Long,
        onCloseAction: (() -> Unit)? = null
    ): MangaSourcePreferencesFragment {
        val fragment = MangaSourcePreferencesFragment()
        fragment.arguments = bundleOf(SOURCE_ID to sourceId)
        fragment.onCloseAction = onCloseAction
        return fragment
    }

    companion object {
        private const val SOURCE_ID = "source_id"
    }
}

internal fun configureExtensionPreferenceGroup(group: PreferenceGroup, scope: LifecycleCoroutineScope) {
    group.forEach { pref ->
        pref.isIconSpaceReserved = false
        if (pref is DialogPreference) {
            pref.dialogTitle = pref.title
        }
        if (pref is EditTextPreference) {
            val setListener = pref.getOnBindEditTextListener()
            pref.setOnBindEditTextListener {
                setListener?.onBindEditText(it)
                it.setIncognito(scope)
            }
        }
        if (pref is PreferenceGroup) {
            configureExtensionPreferenceGroup(pref, scope)
        }
    }
}
