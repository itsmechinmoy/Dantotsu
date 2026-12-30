package ani.dantotsu.connections

import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class MediaServiceType(val id: String) {
    ANILIST("anilist"),
    MAL("mal"),
    MANGABAKA("mangabaka"),
    COMICK("comick"),
    EXTENSIONS("extensions");

    companion object {
        fun fromId(id: String?): MediaServiceType =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: ANILIST

        fun current(): MediaServiceType {
            val saved = PrefManager.getVal<String>(PrefName.SelectedMediaService)
            val parsed = fromId(saved)
            if (parsed == ANILIST && PrefManager.getVal<Boolean>(PrefName.RescueMode)) {
                return MAL
            }
            return parsed
        }

        /**
         * Whether AniList-only parts of the app (favourites, comments, reviews, social, AniList
         * list writes) belong on screen. They show only while AniList is the active service.
         */
        fun anilistFeatures(): Boolean = current() == ANILIST

        /** The service a title came from: its own origin tag, else the active service. */
        fun of(media: ani.dantotsu.media.Media): MediaServiceType =
            media.origin?.let { fromId(it) } ?: current().let { if (it == MAL || it == ANILIST) it else ANILIST }

        private val selectedFlow = MutableStateFlow(0)

        /** Bumped on every [select], so screens can follow a service switch. */
        val selections: StateFlow<Int> = selectedFlow.asStateFlow()

        fun select(type: MediaServiceType) {
            PrefManager.setVal(PrefName.SelectedMediaService, type.id)
            PrefManager.setVal(PrefName.RescueMode, type == MAL)
            selectedFlow.value++
        }
    }
}
