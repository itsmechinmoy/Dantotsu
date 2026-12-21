package ani.dantotsu.notifications.subscription

import ani.dantotsu.R
import ani.dantotsu.currContext
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.media.Selected
import ani.dantotsu.parsers.AnimeParser
import ani.dantotsu.parsers.AnimeSources
import ani.dantotsu.parsers.BaseParser
import ani.dantotsu.parsers.BaseSources
import ani.dantotsu.parsers.HAnimeSources
import ani.dantotsu.parsers.HMangaSources
import ani.dantotsu.parsers.Episode
import ani.dantotsu.parsers.MangaChapter
import ani.dantotsu.parsers.MangaParser
import ani.dantotsu.parsers.MangaSources
import ani.dantotsu.parsers.ShowResponse
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.toast
import ani.dantotsu.tryWithSuspend
import ani.dantotsu.util.Logger
import kotlinx.coroutines.withTimeoutOrNull

class SubscriptionHelper {
    companion object {
        private fun loadSelected(
            mediaId: Int
        ): Selected {
            val data =
                PrefManager.getNullableCustomVal("Selected-${mediaId}", null, Selected::class.java)
                    ?: Selected().let {
                        it.sourceIndex = 0
                        it.preferDub = PrefManager.getVal(PrefName.SettingsPreferDub)
                        it
                    }
            return data
        }

        private fun saveSelected(mediaId: Int, data: Selected) {
            PrefManager.setCustomVal("Selected-${mediaId}", data)
        }

        private fun sourceNameKey(mediaId: Int) = "SelectedSourceName-$mediaId"

        /**
         * Remembers the source a title is watched or read on by name. [Selected.sourceIndex] alone
         * points at another extension once one is installed, removed or reordered.
         */
        fun rememberSource(mediaId: Int, sourceName: String?) {
            if (sourceName.isNullOrBlank() || sourceName == "Downloaded" || sourceName == "Local") return
            PrefManager.setCustomVal(sourceNameKey(mediaId), sourceName)
        }

        /** [sources]'s index for the title: where its remembered source now is, else the saved index. */
        private fun sourceIndex(id: Int, sources: BaseSources): Selected =
            alignSource(id, loadSelected(id), sources)

        /** Moves [selected] to where the title's remembered source now sits in [sources], and saves it. */
        fun alignSource(id: Int, selected: Selected, sources: BaseSources): Selected {
            val name = PrefManager.getNullableCustomVal(sourceNameKey(id), null, String::class.java)
            val byName = name?.let { sources.names.indexOf(it) }?.takeIf { it >= 0 }
                ?: if (name == null) repairedIndex(id, selected.sourceIndex, sources) else null
            when {
                byName != null && byName != selected.sourceIndex -> {
                    selected.sourceIndex = byName
                    saveSelected(id, selected)
                }
                byName == null && selected.sourceIndex >= sources.list.size -> {
                    selected.sourceIndex = 0
                    saveSelected(id, selected)
                }
            }
            return selected
        }

        /** Whether [parser] holds the search result it found for the title, so it was used for it. */
        private fun hasSavedResult(parser: BaseParser?, mediaId: Int): Boolean {
            val key = parser?.saveName?.takeIf { it.isNotEmpty() } ?: return false
            return runCatching {
                PrefManager.getNullableCustomVal("${key}_$mediaId", null, ShowResponse::class.java) != null
            }.getOrDefault(false)
        }

        /**
         * For subscriptions saved before sources were remembered by name: when the saved index
         * points at a source that never searched the title, the one source that did is where it
         * was subscribed. Null when that is not clear.
         */
        private fun repairedIndex(id: Int, index: Int, sources: BaseSources): Int? {
            val names = sources.names
            if (hasSavedResult(sources.list.getOrNull(index)?.get?.value, id)) {
                rememberSource(id, names.getOrNull(index))
                return null
            }
            val used = names.indices.filter { i ->
                names[i] != "Downloaded" && names[i] != "Local" &&
                    hasSavedResult(sources.list[i].get.value, id)
            }
            val found = used.singleOrNull() ?: return null
            Logger.log("Subscription $id: source moved from ${names.getOrNull(index)} to ${names[found]}")
            rememberSource(id, names[found])
            return found
        }

        fun getAnimeParser(id: Int, isAdult: Boolean = false): AnimeParser {
            val sources = if (isAdult) HAnimeSources else AnimeSources
            Logger.log("getAnimeParser size: ${sources.list.size}")
            val selected = sourceIndex(id, sources)
            val parser = sources[selected.sourceIndex]
            parser.selectDub = selected.preferDub
            return parser
        }

        suspend fun getEpisode(
            parser: AnimeParser,
            subscribeMedia: SubscribeMedia
        ): Episode? {

            val selected = loadSelected(subscribeMedia.id)
            val ep = withTimeoutOrNull(10 * 1000) {
                tryWithSuspend {
                    val show = parser.loadSavedShowResponse(subscribeMedia.id)
                        ?: forceLoadShowResponse(subscribeMedia, selected, parser)
                        ?: throw Exception(
                            currContext()?.getString(
                                R.string.failed_to_load_data,
                                subscribeMedia.id
                            )
                        )
                    show.sAnime?.let {
                        parser.getLatestEpisode(
                            show.link, show.extra,
                            it, selected.latest
                        )
                    }
                }
            }

            return ep?.apply {
                selected.latest = number.toFloat()
                saveSelected(subscribeMedia.id, selected)
            }
        }

        fun getMangaParser(id: Int, isAdult: Boolean = false): MangaParser {
            val sources = if (isAdult) HMangaSources else MangaSources
            Logger.log("getMangaParser size: ${sources.list.size}")
            return sources[sourceIndex(id, sources).sourceIndex]
        }

        suspend fun getChapter(
            parser: MangaParser,
            subscribeMedia: SubscribeMedia
        ): MangaChapter? {
            val selected = loadSelected(subscribeMedia.id)
            val chp = withTimeoutOrNull(10 * 1000) {
                tryWithSuspend {
                    val show = parser.loadSavedShowResponse(subscribeMedia.id)
                        ?: forceLoadShowResponse(subscribeMedia, selected, parser)
                        ?: throw Exception(
                            currContext()?.getString(
                                R.string.failed_to_load_data,
                                subscribeMedia.id
                            )
                        )
                    show.sManga?.let {
                        parser.getLatestChapter(
                            show.link, show.extra,
                            it, selected.latest
                        )
                    }
                }
            }

            return chp?.apply {
                selected.latest = MediaNameAdapter.findChapterNumber(number) ?: 0f
                saveSelected(subscribeMedia.id, selected)
            }
        }

        private suspend fun forceLoadShowResponse(
            subscribeMedia: SubscribeMedia,
            selected: Selected,
            parser: BaseParser
        ): ShowResponse? {
            val tempMedia = Media(
                id = subscribeMedia.id,
                name = null,
                nameRomaji = subscribeMedia.name,
                userPreferredName = subscribeMedia.name,
                isAdult = subscribeMedia.isAdult,
                isFav = false,
                isListPrivate = false,
                userScore = 0,
                userRepeat = 0,
                format = null,
                selected = selected
            )
            parser.autoSearch(tempMedia)
            return parser.loadSavedShowResponse(subscribeMedia.id)
        }

        data class SubscribeMedia(
            val isAnime: Boolean,
            val isAdult: Boolean,
            val id: Int,
            val name: String,
            val image: String?,
            val banner: String? = null
        ) : java.io.Serializable {
            companion object {
                private const val serialVersionUID = 1L
            }
        }

        private const val SUBSCRIPTIONS = "subscriptions"

        @Suppress("UNCHECKED_CAST")
        fun getSubscriptions(): Map<Int, SubscribeMedia> =
            PrefManager.getNullableCustomVal(
                SUBSCRIPTIONS,
                null,
                Map::class.java
            ) as? Map<Int, SubscribeMedia>
                ?: mapOf<Int, SubscribeMedia>().also { PrefManager.setCustomVal(SUBSCRIPTIONS, it) }

        @Suppress("UNCHECKED_CAST")
        fun deleteSubscription(id: Int, showSnack: Boolean = false) {
            val data = PrefManager.getNullableCustomVal(
                SUBSCRIPTIONS,
                null,
                Map::class.java
            ) as? MutableMap<Int, SubscribeMedia>
                ?: mutableMapOf()
            data.remove(id)
            PrefManager.setCustomVal(SUBSCRIPTIONS, data)
            if (showSnack) toast(R.string.subscription_deleted)
        }

        @Suppress("UNCHECKED_CAST")
        fun saveSubscription(media: Media, subscribed: Boolean) {
            val data = PrefManager.getNullableCustomVal(
                SUBSCRIPTIONS,
                null,
                Map::class.java
            ) as? MutableMap<Int, SubscribeMedia>
                ?: mutableMapOf()
            if (subscribed) {
                val sources = when {
                    media.anime != null -> if (media.isAdult) HAnimeSources else AnimeSources
                    else -> if (media.isAdult) HMangaSources else MangaSources
                }
                media.selected?.let { rememberSource(media.id, sources.names.getOrNull(it.sourceIndex)) }
                if (!data.containsKey(media.id)) {
                    val new = SubscribeMedia(
                        media.anime != null,
                        media.isAdult,
                        media.id,
                        media.userPreferredName,
                        media.cover,
                        media.banner
                    )
                    data[media.id] = new
                    val current = PrefManager.getNullableCustomVal(
                        "Selected-${media.id}", null, Selected::class.java
                    )
                    if (current == null) {
                        val selected = Selected().apply {
                            sourceIndex = media.selected?.sourceIndex ?: 0
                            preferDub = media.selected?.preferDub
                                ?: PrefManager.getVal(PrefName.SettingsPreferDub)
                            latest = media.selected?.latest ?: 0f
                        }
                        saveSelected(media.id, selected)
                    }
                }
            } else {
                data.remove(media.id)
            }
            PrefManager.setCustomVal(SUBSCRIPTIONS, data)
        }
    }
}
