package ani.dantotsu.connections

import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

enum class MediaServiceType(val id: String) {
    ANILIST("anilist"),
    MAL("mal"),
    MANGABAKA("mangabaka"),
    COMICK("comick");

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

        fun select(type: MediaServiceType) {
            PrefManager.setVal(PrefName.SelectedMediaService, type.id)
            PrefManager.setVal(PrefName.RescueMode, type == MAL)
        }
    }
}
