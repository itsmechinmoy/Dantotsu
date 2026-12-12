package ani.dantotsu.util

import androidx.compose.runtime.saveable.rememberSaveable
import android.os.Bundle
import android.widget.EditText
import android.widget.TextView
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.getThemeColor
import ani.dantotsu.px
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import androidx.core.view.isVisible
import androidx.core.widget.addTextChangedListener
import ani.dantotsu.R
import ani.dantotsu.buildMarkwon
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.initActivity
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.toast
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import io.noties.markwon.editor.MarkwonEditor
import io.noties.markwon.editor.MarkwonEditorTextWatcher
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tachiyomi.core.util.lang.launchIO

class ActivityMarkdownCreator : AppCompatActivity() {
    private lateinit var editText: EditText
    private lateinit var previewView: TextView
    private var uploading by mutableStateOf(false)
    private var reviewSummary by mutableStateOf("")
    private var reviewScore by mutableStateOf("")
    private var threadTitle by mutableStateOf("")
    private var threadCategoryId by mutableStateOf(1)
    private var privateChecked by mutableStateOf(false)
    private var bodyLength by mutableStateOf(0)
    private var previewing by mutableStateOf(false)
    private lateinit var type: String
    private var text: String = ""
    private var ping: String? = null
    private var parentId: Int = 0
    private var isPreviewMode: Boolean = false
    private var pendingImageInsertPos: Int = 0
    private val pickLocalMediaLauncher =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri == null) return@registerForActivityResult
            uploading = true
            toast("Uploading image...")
            lifecycleScope.launch {
                try {
                    val outcome = LocalMediaUploader.uploadUri(this@ActivityMarkdownCreator, uri).getOrThrow()
                    val formatted = String.format(MarkdownFormat.IMAGE.syntax, outcome.url)
                    val editable = editText.text
                    val pos = pendingImageInsertPos.coerceIn(0, editable?.length ?: 0)
                    editable?.insert(pos, formatted)
                    editText.setSelection((pos + formatted.length).coerceAtMost(editable?.length ?: 0))
                    if (!outcome.showsOnAniList) {
                        toast("Uploaded, though this fallback host may not render on AniList web")
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    toast(e.message ?: "Failed to upload image")
                } finally {
                    uploading = false
                }
            }
        }

    enum class MarkdownFormat(
        val syntax: String,
        val selectionOffset: Int,
        val iconRes: Int
    ) {
        BOLD("****", 2, R.drawable.format_bold_24),
        ITALIC("**", 1, R.drawable.format_italic_24),
        STRIKETHROUGH("~~~~", 2, R.drawable.format_strikethrough_24),
        SPOILER("~!!~", 2, R.drawable.format_spoiler_24),
        LINK("[Placeholder](%s)", 0, R.drawable.format_link_24),
        IMAGE("img(%s)", 0, R.drawable.format_image_24),
        YOUTUBE("youtube(%s)", 0, R.drawable.format_youtube_24),
        VIDEO("webm(%s)", 0, R.drawable.format_video_24),
        ORDERED_LIST("1. ", 3, R.drawable.format_list_numbered_24),
        UNORDERED_LIST("- ", 2, R.drawable.format_list_bulleted_24),
        HEADING("# ", 2, R.drawable.format_title_24),
        CENTERED("~~~~~~", 3, R.drawable.format_align_center_24),
        QUOTE("> ", 2, R.drawable.format_quote_24),
        CODE("``", 1, R.drawable.format_code_24),
        UNDERLINE("<u></u>", 4, 0)
    }

    companion object {
        val FORUM_CATEGORIES = listOf(
            1 to "General Discussion",
            2 to "Anime",
            3 to "Manga",
            4 to "Release Discussion",
            5 to "News",
            7 to "Music",
            8 to "Light Novels",
            17 to "Gaming",
            18 to "Visual Novels"
        )
    }

    private class CreatorData(
        val editId: Int,
        val userId: Int,
        val mediaId: Int,
        var selectedCategoryId: Int,
        var isPrivate: Boolean
    )

    private fun extractCreatorData(): CreatorData {
        val initialCategories = intent.getIntegerArrayListExtra("categories")
        return CreatorData(
            editId = intent.getIntExtra("edit", -1),
            userId = intent.getIntExtra("userId", -1),
            mediaId = intent.getIntExtra("mediaId", -1),
            selectedCategoryId = initialCategories?.firstOrNull() ?: 1,
            isPrivate = intent.getBooleanExtra("private", false)
        )
    }

    private fun setupTypeViews(
        data: CreatorData,
        initialSummary: String,
        initialScore: Int,
        initialTitle: String
    ) {
        when (type) {
            "replyActivity" -> if (parentId == -1) {
                toast("Error: No parent ID")
                finish()
            }
            "review" -> {
                reviewSummary = initialSummary
                if (initialScore > 0) reviewScore = initialScore.toString()
                privateChecked = data.isPrivate
            }
            "thread" -> {
                threadTitle = initialTitle
                threadCategoryId = FORUM_CATEGORIES.find { it.first == data.selectedCategoryId }?.first
                    ?: FORUM_CATEGORIES.first().first
            }
        }
    }

    private val showPrivate: Boolean
        get() = type == "review" || (type == "message" && intent.getIntExtra("edit", -1) == -1)

    private fun validateCreatorInputs(): Boolean {
        if (text.isBlank()) {
            toast(getString(R.string.cannot_be_empty))
            return false
        }
        val summary = reviewSummary.trim()
        val scoreText = reviewScore.trim()
        val titleText = threadTitle.trim()

        if (type == "review") {
            if (text.length < 2200) {
                toast(getString(R.string.review_body_min_length_error, text.length))
                return false
            }
            if (summary.length < 20 || summary.length > 120) {
                toast(getString(R.string.review_summary_length_error))
                return false
            }
            val score = scoreText.toIntOrNull()
            if (score == null || score < 0 || score > 100) {
                toast("Please enter a valid score between 0 and 100")
                return false
            }
        } else if (type == "thread") {
            if (titleText.length < 6) {
                toast(getString(R.string.thread_title_length_error))
                return false
            }
        }
        return true
    }

    private suspend fun postActivityMutation(data: CreatorData, isEdit: Boolean): String {
        return if (isEdit) Anilist.mutation.postActivity(text, data.editId) else Anilist.mutation.postActivity(text)
    }

    private suspend fun postReplyActivityMutation(data: CreatorData, isEdit: Boolean): String {
        return if (isEdit) Anilist.mutation.postReply(parentId, text, data.editId) else Anilist.mutation.postReply(parentId, text)
    }

    private suspend fun postMessageMutation(data: CreatorData, isEdit: Boolean): String {
        return if (isEdit) {
            Anilist.mutation.postMessage(data.userId, text, data.editId)
        } else {
            Anilist.mutation.postMessage(data.userId, text, isPrivate = data.isPrivate)
        }
    }

    private suspend fun postReviewMutation(data: CreatorData, isEdit: Boolean): String {
        val score = reviewScore.trim().toIntOrNull() ?: 0
        val summary = reviewSummary.trim()
        val edit = if (isEdit) data.editId else null
        return Anilist.mutation.postReview(
            summary = summary,
            body = text,
            mediaId = data.mediaId,
            score = score,
            edit = edit,
            isPrivate = data.isPrivate
        )
    }

    private suspend fun postThreadMutation(data: CreatorData, isEdit: Boolean): String {
        val titleText = threadTitle.trim()
        val mediaCategories = intent.getIntegerArrayListExtra("mediaCategories")
        val edit = if (isEdit) data.editId else null
        return Anilist.mutation.saveThread(
            title = titleText,
            body = text,
            categories = arrayListOf(threadCategoryId),
            mediaCategories = mediaCategories,
            edit = edit
        )
    }

    private suspend fun postThreadCommentMutation(data: CreatorData, isEdit: Boolean): String {
        val parentCommentId = if (parentId != -1) parentId else null
        val threadId = intent.getIntExtra("threadId", -1)
        val edit = if (isEdit) data.editId else null
        return Anilist.mutation.saveThreadComment(
            threadId = threadId,
            comment = text,
            parentCommentId = parentCommentId,
            edit = edit
        )
    }

    private suspend fun updateUserBioMutation(): String {
        val ok = Anilist.mutation.updateUserBio(text)
        return if (ok) "Profile bio updated" else "Failed to update bio"
    }

    private suspend fun executePostMutation(data: CreatorData): String {
        val isEdit = data.editId != -1
        return when (type) {
            "activity" -> postActivityMutation(data, isEdit)
            "review" -> postReviewMutation(data, isEdit)
            "bio" -> updateUserBioMutation()
            "thread" -> postThreadMutation(data, isEdit)
            "threadComment" -> postThreadCommentMutation(data, isEdit)
            "replyActivity" -> postReplyActivityMutation(data, isEdit)
            "message" -> postMessageMutation(data, isEdit)
            else -> "Error: Unknown type"
        }
    }

    private fun showPostConfirmationDialog(data: CreatorData) {
        customAlertDialog().apply {
            setTitle(R.string.warning)
            setMessage(R.string.post_to_anilist_warning)
            setPosButton(R.string.ok) {
                launchIO {
                    val success = executePostMutation(data)
                    val isSuccess = success == getString(R.string.success) ||
                            success == "Success" ||
                            success == "Profile bio updated"
                    withContext(Dispatchers.Main) {
                        toast(success)
                        if (isSuccess) finish()
                    }
                }
            }
            setNeutralButton(R.string.open_rules) {
                openLinkInBrowser("https://anilist.co/forum/thread/14")
            }
            setNegButton(R.string.cancel)
            show()
        }
    }

    private fun checkAndLoadBio() {
        if (type == "bio" && text.isBlank()) {
            launchIO {
                val currentBio = Anilist.userid?.let { Anilist.query.getUserRawBio(it) } ?: ""
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    if (currentBio.isNotBlank() && !isFinishing) {
                        text = currentBio
                        editText.setText(currentBio)
                        editText.setSelection(currentBio.length)
                    }
                }
            }
        }
    }

    @OptIn(DelicateCoroutinesApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)

        if (!intent.hasExtra("type")) {
            toast("Error: No type")
            finish()
            return
        }
        type = intent.getStringExtra("type")!!
        parentId = intent.getIntExtra("parentId", -1)
        val data = extractCreatorData()

        editText = EditText(this).apply {
            setHint(R.string.reply_hint)
            typeface = androidx.core.content.res.ResourcesCompat.getFont(context, R.font.poppins_semi_bold)
            setPadding(16f.px, 16f.px, 16f.px, 16f.px)
            setTextColor(getThemeColor(com.google.android.material.R.attr.colorOnBackground))
            setTextIsSelectable(true)
            textSize = 18f
            gravity = android.view.Gravity.TOP or android.view.Gravity.START
            background = null
        }
        previewView = TextView(this).apply {
            setHint(R.string.reply_hint)
            typeface = androidx.core.content.res.ResourcesCompat.getFont(context, R.font.poppins_semi_bold)
            setPadding(16f.px, 16f.px, 16f.px, 16f.px)
            setTextColor(getThemeColor(com.google.android.material.R.attr.colorOnBackground))
            setTextIsSelectable(true)
            textSize = 18f
            visibility = android.view.View.GONE
        }

        ping = intent.getStringExtra("other")
        text = ping ?: ""
        editText.setText(text)
        bodyLength = text.length
        editText.addTextChangedListener {
            if (!isPreviewMode) text = it.toString()
            bodyLength = it?.length ?: 0
        }

        setupTypeViews(
            data,
            initialSummary = intent.getStringExtra("summary") ?: "",
            initialScore = intent.getIntExtra("score", 0),
            initialTitle = intent.getStringExtra("title") ?: ""
        )
        checkAndLoadBio()
        previewMarkdown(false)
        editText.requestFocus()

        setContent {
            DantotsuTheme {
                val onBackground = MaterialTheme.colorScheme.onBackground
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding().imePadding()) {
                    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            painterResource(R.drawable.ic_round_arrow_back_ios_new_24), null, tint = onBackground,
                            modifier = Modifier.padding(start = 12.dp).clickable { onBackPressedDispatcher.onBackPressed() },
                        )
                        Box(Modifier.weight(1f))
                        if (showPrivate) {
                            Checkbox(privateChecked, { privateChecked = it; data.isPrivate = it })
                            Text(getString(R.string.private_mode), color = onBackground, modifier = Modifier.padding(end = 8.dp))
                        }
                        Checkbox(previewing, {
                            previewing = it
                            isPreviewMode = it
                            previewMarkdown(it)
                            toast(if (it) "Preview enabled" else "Preview disabled")
                        })
                        Text(getString(R.string.preview), color = onBackground, modifier = Modifier.padding(end = 8.dp))
                        Icon(
                            painterResource(R.drawable.ic_round_send_24), null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(end = 12.dp).size(32.dp).clickable {
                                if (validateCreatorInputs()) showPostConfirmationDialog(data)
                            },
                        )
                    }
                    Column(Modifier.weight(1f).fillMaxWidth().padding(16.dp)) {
                        if (type == "thread") {
                            OutlinedTextField(
                                threadTitle, { threadTitle = it }, singleLine = true,
                                label = { Text(getString(R.string.thread_title)) },
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                            )
                            var open by rememberSaveable { mutableStateOf(false) }
                            Box(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                                OutlinedTextField(
                                    FORUM_CATEGORIES.find { it.first == threadCategoryId }?.second ?: "", {}, readOnly = true,
                                    label = { Text(getString(R.string.forum_category)) },
                                    shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Box(Modifier.matchParentSizeClickable { open = true })
                                DropdownMenu(open, { open = false }) {
                                    FORUM_CATEGORIES.forEach { (id, name) ->
                                        DropdownMenuItem(text = { Text(name) }, onClick = { threadCategoryId = id; open = false })
                                    }
                                }
                            }
                        }
                        if (type == "review") {
                            OutlinedTextField(
                                reviewSummary, { reviewSummary = it.take(120) }, singleLine = true,
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                                supportingText = { Text("${reviewSummary.length}/120", Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.End) },
                                label = { Text(getString(R.string.review_summary)) },
                                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                            )
                            OutlinedTextField(
                                reviewScore, { reviewScore = it.take(3) }, singleLine = true,
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                label = { Text(getString(R.string.review_score)) },
                                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                            )
                            Text(
                                "Review body: $bodyLength / 2200 min characters", color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = TextStyle(fontFamily = ani.dantotsu.ui.theme.PoppinsFamily, fontSize = 12.sp), modifier = Modifier.padding(bottom = 12.dp),
                            )
                        }
                        AndroidView(
                            factory = { ctx ->
                                android.widget.ScrollView(ctx).apply {
                                    addView(android.widget.LinearLayout(ctx).apply {
                                        orientation = android.widget.LinearLayout.VERTICAL
                                        addView(editText, android.widget.LinearLayout.LayoutParams(-1, -2))
                                        addView(previewView, android.widget.LinearLayout.LayoutParams(-1, -2))
                                    })
                                }
                            },
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                        )
                    }
                    val formats = MarkdownFormat.entries.filter { it.iconRes != 0 }
                    Column(Modifier.fillMaxWidth().padding(horizontal = 13.dp).padding(8.dp)) {
                        listOf(formats.take(7), formats.drop(7)).forEach { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { format ->
                                    val enabled = !(format == MarkdownFormat.IMAGE && uploading)
                                    Icon(
                                        painterResource(format.iconRes), null, tint = onBackground,
                                        modifier = Modifier.weight(1f).height(36.dp).alpha(if (enabled) 1f else 0.4f)
                                            .clickable(enabled = enabled) { applyMarkdownFormat(format) }.padding(6.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun Modifier.matchParentSizeClickable(onClick: () -> Unit): Modifier =
        this.fillMaxWidth().height(56.dp).clickable(onClick = onClick)

    private fun applyMarkdownFormat(format: MarkdownFormat) {
        val start = editText.selectionStart
        val end = editText.selectionEnd

        if (start != end) {
            val selectedText = editText.text?.substring(start, end) ?: ""
            val lines = selectedText.split("\n")

            val newText = when (format) {
                MarkdownFormat.UNORDERED_LIST -> {
                    lines.joinToString("\n") { "- $it" }
                }

                MarkdownFormat.ORDERED_LIST -> {
                    lines.mapIndexed { index, line -> "${index + 1}. $line" }.joinToString("\n")
                }

                else -> {
                    if (format.syntax.contains("%s")) {
                        String.format(format.syntax, selectedText)
                    } else {
                        format.syntax.substring(0, format.selectionOffset) +
                                selectedText +
                                format.syntax.substring(format.selectionOffset)
                    }
                }
            }

            editText.text?.replace(start, end, newText)
            editText.setSelection(start + newText.length)
        } else {
            if (format.syntax.contains("%s")) {
                showInputDialog(format, start)
            } else {
                val newText = format.syntax
                editText.text?.insert(start, newText)
                editText.setSelection(start + format.selectionOffset)
            }
        }
    }


    private fun showInputDialog(format: MarkdownFormat, position: Int) {
        val inputLayout = TextInputLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
            isHintEnabled = true
        }

        val inputEditText = TextInputEditText(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        inputLayout.addView(inputEditText)

        val container = FrameLayout(this).apply {
            addView(inputLayout)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setPadding(0, 0, 0, 0)
        }
        if (format == MarkdownFormat.IMAGE) {
            inputLayout.hint = "Image URL (or tap Upload Photo / GIF)"
        }
        customAlertDialog().apply {
            setTitle(if (format == MarkdownFormat.IMAGE) "Insert Image" else "Paste your link here")
            setCustomView(container)
            setPosButton(getString(R.string.ok)) {
                val input = inputEditText.text.toString()
                val formattedText = String.format(format.syntax, input)
                editText.text?.insert(position, formattedText)
                editText.setSelection(position + formattedText.length)
            }
            if (format == MarkdownFormat.IMAGE) {
                setNeutralButton("Upload Photo / GIF") {
                    pendingImageInsertPos = position
                    pickLocalMediaLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                }
            }
            setNegButton(getString(R.string.cancel))
        }.show()

        inputEditText.requestFocus()
    }

    private fun previewMarkdown(preview: Boolean) {
        val markwon = buildMarkwon(this, false, anilist = true)
        if (preview) {
            editText.isVisible = false
            editText.isEnabled = false
            previewView.isVisible = true
            markwon.setMarkdown(previewView, AniMarkdown.getBasicAniHTML(text))
        } else {
            editText.isVisible = true
            previewView.isVisible = false
            editText.setText(text)
            editText.isEnabled = true
            val markwonEditor = MarkwonEditor.create(markwon)
            editText.addTextChangedListener(
                MarkwonEditorTextWatcher.withProcess(markwonEditor)
            )
        }
    }
}
