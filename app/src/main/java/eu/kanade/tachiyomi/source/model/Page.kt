package eu.kanade.tachiyomi.source.model

import android.net.Uri
import eu.kanade.tachiyomi.network.ProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient as KotlinxTransient

@Serializable
open class Page(
    val url: String = "",
    var imageUrl: String? = null,
    /**
     * Key of the music that plays on this page, passed to the source's music request.
     *
     * @since tachiyomix 1.7
     */
    var musicKey: String? = null,
) : ProgressListener {

    @SerialName("index")
    private var legacyIndex: Int? = null

    /**
     * Position of the page in its chapter. Sources built on tachiyomix 1.7 no longer set it; the
     * app numbers pages by their order in the list, so those read as 0 until it does.
     */
    open val index: Int
        get() = legacyIndex ?: 0

    @kotlin.jvm.Transient
    @KotlinxTransient
    var uri: Uri? = null // Deprecated but can't be deleted due to extensions

    constructor(index: Int, url: String, imageUrl: String?, musicKey: String?) : this(url, imageUrl, musicKey) {
        legacyIndex = index
    }

    @Deprecated("The app doesn't utilize the index and uri fields", ReplaceWith("Page(url, imageUrl)"))
    constructor(
        index: Int,
        url: String = "",
        imageUrl: String? = null,
        uri: Uri? = null,
    ) : this(url, imageUrl) {
        legacyIndex = index
        this.uri = uri
    }

    val number: Int
        get() = index + 1

    @kotlin.jvm.Transient
    @KotlinxTransient
    private val _statusFlow = MutableStateFlow(State.QUEUE)

    @kotlin.jvm.Transient
    @KotlinxTransient
    val statusFlow = _statusFlow.asStateFlow()
    var status: State
        get() = _statusFlow.value
        set(value) {
            _statusFlow.value = value
        }

    @kotlin.jvm.Transient
    @KotlinxTransient
    private val _progressFlow = MutableStateFlow(0)

    @kotlin.jvm.Transient
    @KotlinxTransient
    val progressFlow = _progressFlow.asStateFlow()
    var progress: Int
        get() = _progressFlow.value
        set(value) {
            _progressFlow.value = value
        }

    override fun update(bytesRead: Long, contentLength: Long, done: Boolean) {
        progress = if (contentLength > 0) {
            (100 * bytesRead / contentLength).toInt()
        } else {
            -1
        }
    }

    enum class State {
        QUEUE,
        LOAD_PAGE,
        DOWNLOAD_IMAGE,
        READY,
        ERROR,
    }
}