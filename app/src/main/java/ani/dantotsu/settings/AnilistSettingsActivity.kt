package ani.dantotsu.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TextField
import ani.dantotsu.settings.rows.ChoiceSheet
import ani.dantotsu.settings.rows.ChoiceOption
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ani.dantotsu.util.composeDialogView
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.AnilistMutations
import ani.dantotsu.connections.anilist.api.ScoreFormat
import ani.dantotsu.connections.anilist.api.UserStaffNameLanguage
import ani.dantotsu.connections.anilist.api.UserTitleLanguage
import ani.dantotsu.snackString
import ani.dantotsu.settings.rows.Kind
import ani.dantotsu.settings.rows.Row
import ani.dantotsu.settings.rows.Section
import ani.dantotsu.settings.rows.SettingsHost
import ani.dantotsu.settings.rows.SettingsScreen
import ani.dantotsu.settings.rows.SettingsScreenActivity
import ani.dantotsu.settings.rows.actionRow
import ani.dantotsu.toast
import ani.dantotsu.util.customAlertDialog
import kotlinx.coroutines.launch

/** Settings > Accounts > AniList settings: account settings stored on AniList. */
class AnilistSettingsActivity : SettingsScreenActivity() {
    override val screen get() = AnilistScreen

    private data class CustomListEntry(val originalName: String?, val currentName: String)

    /** Custom list names for anime or manga in an editor dialog; Save sends them to AniList. */
    internal fun editCustomLists(isAnime: Boolean) {
        val entries = mutableStateListOf<CustomListEntry>()
        val current = if (isAnime) Anilist.animeCustomLists else Anilist.mangaCustomLists
        current?.forEach { entries.add(CustomListEntry(originalName = it, currentName = it)) }
        val content = composeDialogView {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                entries.forEachIndexed { index, entry ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextField(
                            value = entry.currentName,
                            onValueChange = { entries[index] = entry.copy(currentName = it) },
                            singleLine = true,
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surface,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                                unfocusedIndicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            ),
                            modifier = Modifier.weight(1f),
                            trailingIcon = {
                                IconButton(onClick = {
                                    val savedName = entry.originalName
                                    if (!savedName.isNullOrEmpty()) {
                                        customAlertDialog().apply {
                                            setTitle(getString(R.string.delete_custom_list))
                                            setMessage(getString(R.string.delete_custom_list_confirm, savedName))
                                            setPosButton(getString(R.string.delete)) {
                                                deleteCustomList(savedName, isAnime)
                                                entries.removeAt(index)
                                            }
                                            setNegButton(getString(R.string.cancel))
                                        }.show()
                                    } else {
                                        entries.removeAt(index)
                                    }
                                }) { Icon(painterResource(R.drawable.ic_round_delete_24), null) }
                            },
                        )
                        IconButton(
                            onClick = { entries.add(index - 1, entries.removeAt(index)) },
                            enabled = index > 0,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_round_arrow_back_ios_new_24),
                                null,
                                modifier = Modifier.size(16.dp).rotate(90f),
                            )
                        }
                        IconButton(
                            onClick = { entries.add(index + 1, entries.removeAt(index)) },
                            enabled = index < entries.lastIndex,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_round_arrow_back_ios_new_24),
                                null,
                                modifier = Modifier.size(16.dp).rotate(-90f),
                            )
                        }
                    }
                }
                IconButton(onClick = { entries.add(CustomListEntry(originalName = null, currentName = "")) }, modifier = Modifier.padding(top = 4.dp)) {
                    Icon(painterResource(R.drawable.ic_round_add_circle_outline_24), stringResource(R.string.add_custom_list))
                }
            }
        }
        customAlertDialog().apply {
            setTitle(getString(if (isAnime) R.string.custom_anime_list else R.string.custom_manga_list))
            setCustomView(content)
            setPosButton(getString(R.string.save)) { saveCustomLists(entries.toList(), isAnime) }
            setNegButton(getString(R.string.cancel))
            show()
        }
    }

    private fun deleteCustomList(name: String, isAnime: Boolean) {
        lifecycleScope.launch {
            val type = if (isAnime) "ANIME" else "MANGA"
            if (AnilistMutations().deleteCustomList(name, type)) {
                if (isAnime) {
                    Anilist.animeCustomLists = Anilist.animeCustomLists?.filter { it != name }
                } else {
                    Anilist.mangaCustomLists = Anilist.mangaCustomLists?.filter { it != name }
                }
                toast(getString(R.string.custom_list_deleted))
                refresh()
            } else {
                toast(getString(R.string.failed_to_delete_custom_list, name))
            }
        }
    }

    private fun localCustomLists(isAnime: Boolean): List<String> =
        (if (isAnime) Anilist.animeCustomLists else Anilist.mangaCustomLists).orEmpty()

    private fun updateLocalCustomLists(isAnime: Boolean, names: List<String>) {
        if (isAnime) Anilist.animeCustomLists = names else Anilist.mangaCustomLists = names
        refresh()
    }

    private fun buildCustomListSteps(
        remaining: List<CustomListEntry>,
        baseSaved: List<String>,
    ): List<List<String>> {
        val finalNames = remaining.map { it.currentName }
        val remainingOriginals = remaining.mapNotNull { it.originalName }
        val renamed = remaining.any { it.originalName != null && it.originalName != it.currentName }
        val reordered = remainingOriginals != baseSaved.filter { it in remainingOriginals }
        if (!renamed || !reordered) return listOf(finalNames)

        val renameMap = remaining.mapNotNull { entry ->
            entry.originalName?.let { it to entry.currentName }
        }.toMap()
        val renamedInOriginalOrder = baseSaved.map { renameMap[it] ?: it } +
            remaining.filter { it.originalName == null }.map { it.currentName }
        return listOf(renamedInOriginalOrder, finalNames)
    }

    private suspend fun applyCustomListSteps(
        mutations: AnilistMutations,
        steps: List<List<String>>,
        isAnime: Boolean,
        onCommitted: (List<String>) -> Unit,
    ): Boolean {
        for (step in steps) {
            if (!pushCustomLists(mutations, step, isAnime)) return false
            onCommitted(step)
        }
        return true
    }

    /**
     * Deletes blanked-out existing lists via DeleteCustomList (UpdateUser no longer supports deletion)
     * and splits simultaneous renames + reorders into sequential UpdateUser calls.
     */
    private fun saveCustomLists(entries: List<CustomListEntry>, isAnime: Boolean) {
        val mutations = AnilistMutations()
        val type = if (isAnime) "ANIME" else "MANGA"
        val trimmed = entries.map { it.copy(currentName = it.currentName.trim()) }
        val toDelete = trimmed.mapNotNull { entry ->
            entry.originalName?.takeIf { it.isNotEmpty() && entry.currentName.isEmpty() }
        }
        val remaining = trimmed.filter { it.currentName.isNotEmpty() }
        val initialSaved = localCustomLists(isAnime)
        val steps = buildCustomListSteps(remaining, initialSaved - toDelete.toSet())

        lifecycleScope.launch {
            var committed = initialSaved
            for (name in toDelete) {
                if (!mutations.deleteCustomList(name, type)) {
                    if (committed != initialSaved) updateLocalCustomLists(isAnime, committed)
                    toast(getString(R.string.failed_to_delete_custom_list, name))
                    return@launch
                }
                committed = committed - name
            }
            val ok = applyCustomListSteps(mutations, steps, isAnime) { committed = it }
            if (committed != initialSaved) updateLocalCustomLists(isAnime, committed)
            toast(getString(if (ok) R.string.custom_lists_saved else R.string.failed_to_save_custom_lists))
        }
    }

    private suspend fun pushCustomLists(
        mutations: AnilistMutations,
        names: List<String>,
        isAnime: Boolean,
    ): Boolean = mutations.updateCustomLists(
        animeCustomLists = if (isAnime) names else null,
        mangaCustomLists = if (isAnime) null else names,
    )
}

/** AniList account settings. Every change is sent to AniList, then kept locally. */
object AnilistScreen : SettingsScreen("anilist", R.string.anilist_settings, R.drawable.ic_anilist, R.string.alsettings_desc) {

    override val activity get() = AnilistSettingsActivity::class.java

    private val TITLE_KEYS = listOf("ENGLISH", "ROMAJI", "NATIVE")
    private val STAFF_KEYS = listOf("ROMAJI_WESTERN", "ROMAJI", "NATIVE")
    private val SCORE_KEYS = listOf("POINT_100", "POINT_10_DECIMAL", "POINT_10", "POINT_5", "POINT_3")

    /** Runs [save] (an AniList mutation plus the local copy on success), then refreshes the UI. */
    private fun saveThen(host: SettingsHost, save: suspend (AnilistMutations) -> Boolean) {
        val activity = host.activity
        activity.lifecycleScope.launch {
            val ok = save(AnilistMutations())
            snackString(if (ok) R.string.success else R.string.error)
            host.refresh()
        }
    }

    private fun accountChoice(
        id: String,
        title: Int,
        icon: Int,
        labels: (android.content.Context) -> List<String>,
        get: () -> Int,
        save: suspend (AnilistMutations, Int) -> Boolean,
    ) = Row(
        id = id, title = title, icon = icon,
        kind = Kind.Choice(labels = labels, get = get, set = { host, i ->
            if (i != get()) saveThen(host) { save(it, i) }
        }),
    )

    private fun accountSwitch(id: String, title: Int, summary: Int, icon: Int, get: () -> Boolean,
                              save: suspend (AnilistMutations, Boolean) -> Boolean) = Row(
        id = id, title = title, summary = summary, icon = icon,
        kind = Kind.Switch(get = get, set = { host, checked -> saveThen(host) { save(it, checked) } }),
    )

    private fun customListsRow(id: String, title: Int, isAnime: Boolean) = actionRow(
        id, title, icon = R.drawable.format_list_bulleted_24,
        current = { c ->
            val lists = if (isAnime) Anilist.animeCustomLists else Anilist.mangaCustomLists
            if (lists.isNullOrEmpty()) c.getString(R.string.none) else lists.joinToString(", ")
        },
    ) { host, _ -> (host.activity as? AnilistSettingsActivity)?.editCustomLists(isAnime) }

    override fun sections() = listOf(
        Section(R.string.anime_manga, listOf(
            accountChoice("anilist_title_language", R.string.selected_title_language, R.drawable.ic_round_translate_24,
                labels = { Anilist.titleLang },
                get = {
                    (UserTitleLanguage.entries.firstOrNull { it.name == Anilist.titleLanguage }
                        ?: UserTitleLanguage.ENGLISH).ordinal
                }) { m, i ->
                m.updateSettings(titleLanguage = TITLE_KEYS[i]).also { ok ->
                    if (ok) Anilist.titleLanguage = TITLE_KEYS[i]
                }
            },
            accountChoice("anilist_staff_language", R.string.selected_staff_language, R.drawable.ic_round_person_24,
                labels = { Anilist.staffNameLang },
                get = {
                    (UserStaffNameLanguage.entries.firstOrNull { it.name == Anilist.staffNameLanguage }
                        ?: UserStaffNameLanguage.ROMAJI_WESTERN).ordinal
                }) { m, i ->
                m.updateSettings(staffNameLanguage = STAFF_KEYS[i]).also { ok ->
                    if (ok) Anilist.staffNameLanguage = STAFF_KEYS[i]
                }
            },
            accountChoice("anilist_merge_time", R.string.selected_merge_time, R.drawable.ic_round_notifications_active_24,
                labels = { Anilist.activityMergeTimeMap.keys.toList() },
                get = { Anilist.activityMergeTimeMap.values.indexOf(Anilist.activityMergeTime).coerceAtLeast(0) }) { m, i ->
                val minutes = Anilist.activityMergeTimeMap.values.toList()[i]
                m.updateSettings(activityMergeTime = minutes).also { ok ->
                    if (ok) Anilist.activityMergeTime = minutes
                }
            },
            accountSwitch("anilist_airing_notifications", R.string.airing_notifications,
                R.string.airing_notifications_desc, R.drawable.ic_round_notifications_active_24,
                { Anilist.airingNotifications }) { m, on ->
                m.updateSettings(airingNotifications = on).also { ok ->
                    if (ok) Anilist.airingNotifications = on
                }
            },
            accountSwitch("anilist_adult", R.string.display_adult_content, R.string.display_adult_content_desc,
                R.drawable.ic_round_nsfw_24, { Anilist.adult }) { m, on ->
                m.updateSettings(displayAdultContent = on).also { ok ->
                    if (ok) Anilist.adult = on
                }
            },
        )),
        Section(R.string.list_settings, listOf(
            accountChoice("anilist_score_format", R.string.selected_score_format, R.drawable.ic_round_star_24,
                labels = { Anilist.scoreFormats },
                get = {
                    (ScoreFormat.entries.firstOrNull { it.name == Anilist.scoreFormat } ?: ScoreFormat.POINT_100).ordinal
                }) { m, i ->
                m.updateSettings(scoreFormat = SCORE_KEYS[i]).also { ok ->
                    if (ok) Anilist.scoreFormat = SCORE_KEYS[i]
                }
            },
            accountChoice("anilist_row_order", R.string.selected_row_order, R.drawable.ic_round_sort_24,
                labels = { Anilist.rowOrderMap.keys.toList() },
                get = { Anilist.rowOrderMap.values.indexOf(Anilist.rowOrder).coerceAtLeast(0) }) { m, i ->
                val order = Anilist.rowOrderMap.values.toList()[i]
                m.updateSettings(rowOrder = order).also { ok ->
                    if (ok) Anilist.rowOrder = order
                }
            },
            customListsRow("anilist_custom_anime_lists", R.string.custom_anime_list, isAnime = true),
            customListsRow("anilist_custom_manga_lists", R.string.custom_manga_list, isAnime = false),
        )),
        Section(R.string.other, listOf(
            actionRow("anilist_timezone", R.string.selected_time_zone, icon = R.drawable.ic_globe_24,
                current = { c ->
                    Anilist.timezoneName?.let { Anilist.formatTimezoneDisplay(it) }
                        ?: Anilist.timezone?.let { Anilist.getDisplayTimezone(it, c) }
                        ?: c.getString(R.string.selected_no_time_zone)
                },
            ) { host, _ ->
                val c = host.activity
                val zones = Anilist.availableTimezones()
                val now = Anilist.timezoneName?.let { zones.indexOf(it) }?.takeIf { it >= 0 } ?: -1
                ChoiceSheet.single(
                    c,
                    c.getString(R.string.selected_time_zone),
                    zones.map { ChoiceOption(Anilist.formatTimezoneDisplay(it)) },
                    now,
                    searchable = true,
                ) { i ->
                    val tzName = zones[i]
                    if (tzName != Anilist.timezoneName) saveThen(host) {
                        it.updateSettings(timezoneName = tzName).also { ok ->
                            if (ok) Anilist.timezoneName = tzName
                        }
                    }
                }
            },
            actionRow("anilist_edit_bio", R.string.edit_bio, R.string.edit_bio_desc, R.drawable.ic_round_edit_note_24) { host, _ ->
                host.activity.startActivity(
                    Intent(host.activity, ani.dantotsu.util.ActivityMarkdownCreator::class.java).putExtra("type", "bio")
                )
            },
            accountSwitch("anilist_restrict_messages", R.string.restrict_messages, R.string.restrict_messages_desc,
                R.drawable.ic_round_lock_open_24, { Anilist.restrictMessagesToFollowing }) { m, on ->
                m.updateSettings(restrictMessagesToFollowing = on).also { ok ->
                    if (ok) Anilist.restrictMessagesToFollowing = on
                }
            },
        )),
    )
}
