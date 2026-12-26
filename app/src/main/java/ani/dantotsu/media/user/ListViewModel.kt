package ani.dantotsu.media.user

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import ani.dantotsu.connections.MediaServiceType
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.comick.Comick
import ani.dantotsu.connections.comick.ComickQueries
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.connections.mangabaka.MangaBaka
import ani.dantotsu.media.Media
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.tryWithSuspend

class ListViewModel : ViewModel() {
    var grid = MutableLiveData(PrefManager.getVal<Boolean>(PrefName.ListGrid))

    private val lists = MutableLiveData<MutableMap<String, ArrayList<Media>>>()
    private val unfilteredLists = MutableLiveData<MutableMap<String, ArrayList<Media>>>()
    fun getLists(): LiveData<MutableMap<String, ArrayList<Media>>> = lists
    suspend fun loadLists(
        anime: Boolean,
        userId: Int,
        sortOrder: String? = null,
        isNovel: Boolean? = null
    ) {
        when (MediaServiceType.current()) {
            MediaServiceType.MAL -> {
                loadListsFromMAL(anime, sortOrder)
                return
            }
            MediaServiceType.MANGABAKA -> if (anime) {
                // MangaBaka has no anime; never fall through to the AniList list.
                lists.postValue(mutableMapOf())
                unfilteredLists.postValue(mutableMapOf())
                return
            } else {
                tryWithSuspend {
                    val raw = MangaBaka.query.getUserLibrary(withLists = true)
                    val filtered = if (isNovel != null) {
                        raw.mapValuesTo(mutableMapOf()) { (_, items) ->
                            items.filter {
                                it.format.equals("NOVEL", ignoreCase = true) == isNovel
                            }.toCollection(arrayListOf())
                        }.filterValues { it.isNotEmpty() }.toMutableMap()
                    } else {
                        raw
                    }
                    val res = sortLocalLists(filtered, sortOrder)
                    lists.postValue(res)
                    unfilteredLists.postValue(res)
                }
                return
            }
            MediaServiceType.COMICK -> {
                tryWithSuspend {
                    val type = if (anime) ComickQueries.ANIME else ComickQueries.MANGA
                    val res = sortLocalLists(Comick.query.getUserLibrary(type), sortOrder)
                    lists.postValue(res)
                    unfilteredLists.postValue(res)
                }
                return
            }
            MediaServiceType.ANILIST -> Unit
            MediaServiceType.EXTENSIONS -> {
                lists.postValue(mutableMapOf())
                unfilteredLists.postValue(mutableMapOf())
                return
            }
        }
        tryWithSuspend {
            val res = Anilist.query.getMediaLists(anime, userId, sortOrder)
            lists.postValue(res)
            unfilteredLists.postValue(res)
        }
    }

    private fun sortLocalLists(
        source: MutableMap<String, ArrayList<Media>>,
        sortOrder: String?
    ): MutableMap<String, ArrayList<Media>> {
        if (sortOrder.isNullOrBlank()) return source
        return source.mapValuesTo(mutableMapOf()) { (_, items) ->
            val sorted = when (sortOrder) {
                "score" -> items.sortedByDescending { it.userScore }
                "title" -> items.sortedBy { it.userPreferredName.ifBlank { it.name ?: "" }.lowercase() }
                "updatedAt" -> items.sortedByDescending { it.userUpdatedAt ?: 0L }
                else -> items
            }
            ArrayList(sorted)
        }
    }

    private suspend fun loadListsFromMAL(anime: Boolean, sortOrder: String? = null) {
        tryWithSuspend {
            val statuses = if (anime)
                listOf("watching" to "Watching", "completed" to "Completed", "plan_to_watch" to "Planned",
                    "on_hold" to "Paused", "dropped" to "Dropped")
            else
                listOf("reading" to "Reading", "completed" to "Completed", "plan_to_read" to "Planned",
                    "on_hold" to "Paused", "dropped" to "Dropped")

            val result = mutableMapOf<String, ArrayList<Media>>()
            for ((malStatus, label) in statuses) {
                var offset = 0
                val limit = 1000
                val mediaList = ArrayList<Media>()
                var hasNext = true
                while (hasNext) {
                    val response = if (anime)
                        MAL.query.getUserAnimeList(status = malStatus, limit = limit, offset = offset)
                    else
                        MAL.query.getUserMangaList(status = malStatus, limit = limit, offset = offset)

                    response?.data?.let { entries ->
                        mediaList.addAll(entries.map { Media(it, anime) })
                    }
                    if (response?.paging?.next != null) {
                        offset += limit
                    } else {
                        hasNext = false
                    }
                }
                if (mediaList.isNotEmpty()) {
                    result[label] = mediaList
                }
            }
            val sorted = sortLocalLists(result, sortOrder)
            lists.postValue(sorted)
            unfilteredLists.postValue(sorted)
        }
    }

    fun filterLists(genre: String) {
        if (genre == "All") {
            lists.postValue(unfilteredLists.value)
            return
        }
        val currentLists = unfilteredLists.value ?: return
        val filteredLists = currentLists.mapValues { entry ->
            entry.value.filter { media ->
                genre in media.genres
            } as ArrayList<Media>
        }.toMutableMap()

        lists.postValue(filteredLists)
    }

    fun filterListsByTag(tag: String) {
        if (tag == "All") {
            lists.postValue(unfilteredLists.value)
            return
        }
        val currentLists = unfilteredLists.value ?: return
        val filteredLists = currentLists.mapValues { entry ->
            entry.value.filter { media ->
                tag in media.tags
            } as ArrayList<Media>
        }.toMutableMap()

        lists.postValue(filteredLists)
    }

    fun getAllTags(): List<String> {
        val allMedia = unfilteredLists.value?.values?.flatten() ?: return emptyList()
        return allMedia.flatMap { it.tags }.distinct().sorted()
    }

    fun getAllGenres(): List<String> {
        val allMedia = unfilteredLists.value?.values?.flatten() ?: return emptyList()
        val listGenres = allMedia.flatMap { it.genres }.distinct().sorted()
        return if (listGenres.isNotEmpty()) listGenres else PrefManager.getVal<Set<String>>(PrefName.GenresList).sorted()
    }

    fun searchLists(search: String) {
        if (search.isEmpty()) {
            lists.postValue(unfilteredLists.value)
            return
        }
        val currentLists = unfilteredLists.value ?: return
        val filteredLists = currentLists.mapValues { entry ->
            entry.value.filter { media ->
                media.name?.contains(
                    search,
                    ignoreCase = true
                ) == true || media.synonyms.any { it.contains(search, ignoreCase = true) } ||
                        media.nameRomaji.contains(
                            search,
                            ignoreCase = true
                        )
            } as ArrayList<Media>
        }.toMutableMap()

        lists.postValue(filteredLists)
    }

    fun unfilterLists() {
        lists.postValue(unfilteredLists.value)
    }

}
