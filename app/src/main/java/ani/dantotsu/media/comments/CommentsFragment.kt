package ani.dantotsu.media.comments

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context.INPUT_METHOD_SERVICE
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.widget.PopupMenu
import androidx.core.animation.doOnEnd
import androidx.core.content.res.ResourcesCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import ani.dantotsu.R
import ani.dantotsu.buildMarkwon
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.comments.Comment
import ani.dantotsu.connections.comments.CommentResponse
import ani.dantotsu.connections.comments.CommentsAPI
import ani.dantotsu.util.TextBoxState
import ani.dantotsu.util.textBoxView
import ani.dantotsu.databinding.FragmentCommentsBinding
import ani.dantotsu.loadImage
import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.media.anime.getEpisode
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.media.Media
import ani.dantotsu.media.Selected
import ani.dantotsu.media.manga.MangaChapter
import ani.dantotsu.media.MediaDetailsViewModel
import ani.dantotsu.notifications.comment.MediaNameFetch
import ani.dantotsu.setBaseline
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.toast
import ani.dantotsu.util.LocalMediaUploader
import ani.dantotsu.util.Logger
import ani.dantotsu.util.customAlertDialog
import com.xwray.groupie.GroupieAdapter
import com.xwray.groupie.Section
import io.noties.markwon.editor.MarkwonEditor
import io.noties.markwon.editor.MarkwonEditorTextWatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

@SuppressLint("ClickableViewAccessibility")
class CommentsFragment : Fragment() {
    private var _binding: FragmentCommentsBinding? = null
    val binding get() = _binding!!
    val activity: MediaDetailsActivity get() = requireActivity() as MediaDetailsActivity
    private var interactionState = InteractionState.NONE
    private var commentWithInteraction: CommentItem? = null
    private val section = Section()
    private val adapter = GroupieAdapter()
    private var tag: Int? = null
    private var filterTag: Int? = null
    private var mediaId: Int = -1
    var mediaName: String = ""
    private var backgroundColor: Int = 0
    var pagesLoaded = 1
    var totalPages = 1
    private var userProgress: Int? = null
    private var totalEpisodesOrChapters: Int? = null
    private var mediaStatus: String? = null
    private var isAnime: Boolean = true
    private var commentsLoaded = false
    private var isAutoFilterOn = false
    private var isSpoilerMode = false
    private var markwonTextWatcher: TextWatcher? = null
    private var limitTextWatcher: TextWatcher? = null
    private val pickMediaLauncher =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri == null) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            val mediaActivity = activity
            if (!mediaActivity.bindingReady) return@registerForActivityResult
            val attachBtn = mediaActivity.binding.commentAttachMedia
            attachBtn.isEnabled = false
            attachBtn.alpha = 0.25f
            toast("Uploading image...")
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    val outcome = LocalMediaUploader.uploadUri(ctx, uri).getOrThrow()
                    val currentText = mediaActivity.binding.commentInput.text.toString()
                    val imageMarkdown = "![image](${outcome.url})"
                    val newText = if (currentText.isEmpty()) imageMarkdown else "$currentText\n$imageMarkdown"
                    mediaActivity.binding.commentInput.setText(newText)
                    mediaActivity.binding.commentInput.setSelection(newText.length)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    toast(e.message ?: "Failed to upload image")
                } finally {
                    if (mediaActivity.bindingReady) {
                        mediaActivity.binding.commentAttachMedia.isEnabled = true
                        mediaActivity.binding.commentAttachMedia.alpha = 0.5f
                    }
                }
            }
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentCommentsBinding.inflate(inflater, container, false)
        binding.commentsLayout.isNestedScrollingEnabled = true
        return binding.root
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding?.commentsList?.adapter = null
        _binding = null
        (activity as? MediaDetailsActivity)?.binding?.let { actBinding ->
            markwonTextWatcher?.let { actBinding.commentInput.removeTextChangedListener(it) }
            limitTextWatcher?.let { actBinding.commentInput.removeTextChangedListener(it) }
            actBinding.commentInput.onFocusChangeListener = null
            actBinding.commentLabel.setOnClickListener(null)
            actBinding.commentSpoiler.setOnClickListener(null)
            actBinding.commentAttachMedia.setOnClickListener(null)
            actBinding.commentGif.setOnClickListener(null)
            actBinding.commentSend.setOnClickListener(null)
        }
        markwonTextWatcher = null
        limitTextWatcher = null
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        if (!activity.bindingReady) return
        val baselineAnchor = activity.binding.mediaBottomBarContainer ?: activity.binding.commentMessageContainer
        baselineAnchor.let {
            val includeSystemPaddings = it != activity.binding.mediaBottomBarContainer
            binding.commentsLayout.setBaseline(it, includeSystemNavBar = includeSystemPaddings)
        }
        val mediaId = arguments?.getInt("mediaId") ?: -1
        mediaName = arguments?.getString("mediaName") ?: "unknown"
        if (mediaId == -1) {
            snackString("Invalid Media ID")
            return
        }
        this.mediaId = mediaId
        if (mediaName.isNotBlank() && !mediaName.equals("unknown", ignoreCase = true)) {
            MediaNameFetch.cacheMedia(mediaId, mediaName)
        }
        backgroundColor = (binding.root.background as? ColorDrawable)?.color ?: 0

        val markwon = buildMarkwon(activity, fragment = this@CommentsFragment)
        activity.binding.commentUserAvatar.loadImage(Anilist.avatar)
        val markwonEditor = MarkwonEditor.create(markwon)
        val watcher = MarkwonEditorTextWatcher.withProcess(markwonEditor)
        markwonTextWatcher = watcher
        activity.binding.commentInput.addTextChangedListener(watcher)

        setupCommentsRefresh()

        binding.commentsList.adapter = adapter
        binding.commentsList.layoutManager = LinearLayoutManager(activity)
        adapter.add(section)

        val model: MediaDetailsViewModel by activityViewModels()
        model.getMedia().observe(viewLifecycleOwner) { newMedia ->
            handleMediaUpdate(newMedia)
        }

        setupSortAndRulesButtons()
        setupFilterButtons()
        setupScrollPagination()
        setupCommentInputUi()
        setupSendButton()
    }

    private fun setupCommentsRefresh() {
        binding.commentsRefresh.setOnRefreshListener {
            val refreshOffline = !ani.dantotsu.isOnline(activity)
            if (refreshOffline) {
                binding.commentsRefresh.isRefreshing = false
                return@setOnRefreshListener
            }
            binding.commentsOfflineText.visibility = View.GONE
            binding.commentsListContainer.visibility = View.VISIBLE
            binding.openRules.visibility = View.VISIBLE
            binding.commentFilter.visibility = View.VISIBLE
            binding.commentSort.visibility = View.VISIBLE
            activity.binding.commentMessageContainer.visibility =
                if (CommentsAPI.authToken != null) View.VISIBLE else View.GONE

            viewLifecycleOwner.lifecycleScope.launch {
                loadAndDisplayComments()
                _binding?.commentsRefresh?.isRefreshing = false
            }
            activity.binding.commentReplyToContainer.visibility = View.GONE
        }
    }

    private fun handleMediaUpdate(newMedia: Media?) {
        if (newMedia != null && newMedia.id != 0) {
            val isOfflineOrLocal = !ani.dantotsu.isOnline(activity)
            isAnime = newMedia.anime != null
            userProgress = newMedia.userProgress
            mediaStatus = newMedia.status
            totalEpisodesOrChapters = if (isAnime) newMedia.anime?.totalEpisodes else newMedia.manga?.totalChapters
            updateCurrentProgressButton()

            if (!commentsLoaded || newMedia.id != this.mediaId) {
                this.mediaId = newMedia.id
                commentsLoaded = true

                if (isOfflineOrLocal) {
                    binding.commentsOfflineText.visibility = View.VISIBLE
                    binding.commentsListContainer.visibility = View.GONE
                    binding.openRules.visibility = View.GONE
                    binding.commentFilter.visibility = View.GONE
                    binding.commentSort.visibility = View.GONE
                    binding.commentCurrentProgress.visibility = View.GONE
                    binding.commentsProgressBar.visibility = View.GONE
                    activity.binding.commentMessageContainer.visibility = View.GONE
                } else if (CommentsAPI.authToken != null) {
                    lifecycleScope.launch {
                        val commentId = arguments?.getInt("commentId")
                        if (commentId != null && commentId > 0) {
                            loadCommentThread(commentId)
                        } else {
                            loadAndDisplayComments()
                        }
                    }
                } else {
                    activity.binding.commentMessageContainer.visibility = View.GONE
                }
            }
        }
    }

    private fun setupSortAndRulesButtons() {
        binding.commentSort.setOnClickListener { sortView ->
            val popup = PopupMenu(activity, sortView)
            popup.setOnMenuItemClickListener { item ->
                val sortOrder = when (item.itemId) {
                    R.id.comment_sort_newest -> "newest"
                    R.id.comment_sort_oldest -> "oldest"
                    R.id.comment_sort_highest_rated -> "highest_rated"
                    R.id.comment_sort_lowest_rated -> "lowest_rated"
                    else -> return@setOnMenuItemClickListener false
                }
                PrefManager.setVal(PrefName.CommentSortOrder, sortOrder)
                viewLifecycleOwner.lifecycleScope.launch {
                    loadAndDisplayComments()
                    activity.binding.commentReplyToContainer.visibility = View.GONE
                }
                binding.commentsList.scrollToPosition(0)
                true
            }
            popup.inflate(R.menu.comments_sort_menu)
            popup.show()
        }
        binding.openRules.setOnClickListener {
            activity.customAlertDialog().apply {
                setTitle("Commenting Rules")
                    .setMessage(
                        "🚨 BREAK ANY RULE = YOU'RE GONE\n\n" +
                                "1. NO RACISM, DISCRIMINATION, OR HATE SPEECH\n" +
                                "2. NO SPAMMING OR SELF-PROMOTION\n" +
                                "3. ABSOLUTELY NO NSFW CONTENT\n" +
                                "4. ENGLISH ONLY – NO EXCEPTIONS\n" +
                                "5. NO IMPERSONATION, HARASSMENT, OR ABUSE\n" +
                                "6. NO ILLEGAL CONTENT OR EXTREME DISRESPECT TOWARDS ANY FANDOM\n" +
                                "7. DO NOT REQUEST OR SHARE REPOSITORIES/EXTENSIONS\n" +
                                "8. SPOILERS ALLOWED ONLY WITH SPOILER TAGS AND A WARNING\n" +
                                "9. NO SEXUALIZING OR INAPPROPRIATE COMMENTS ABOUT MINOR CHARACTERS\n" +
                                "10. IF IT'S WRONG, DON'T POST IT!\n\n"
                    )
                setNegButton("I Understand") {}
                show()
            }
        }
    }

    private fun setupFilterButtons() {
        binding.commentFilter.setOnClickListener {
            activity.customAlertDialog().apply {
                val box = TextBoxState()
                val customView = activity.textBoxView(box, "e.g. 1", singleLine = true, numberMaxLength = 4)
                setTitle("Enter a chapter/episode number tag")
                setCustomView(customView)
                setPosButton("OK") {
                    val text = box.text
                    filterTag = text.toIntOrNull()
                    updateCurrentProgressButton()
                    lifecycleScope.launch {
                        loadAndDisplayComments()
                    }
                }
                setNeutralButton("Clear") {
                    filterTag = null
                    updateCurrentProgressButton()
                    lifecycleScope.launch {
                        loadAndDisplayComments()
                    }
                }
                setNegButton("Cancel") {}
                show()
            }
        }

        binding.commentCurrentProgress.setOnClickListener {
            val progress = userProgress ?: return@setOnClickListener
            if (progress <= 0) return@setOnClickListener
            if (filterTag != null && filterTag != progress) {
                filterTag = null
                isAutoFilterOn = false
            } else {
                isAutoFilterOn = !isAutoFilterOn
            }
            updateCurrentProgressButton()
            lifecycleScope.launch {
                loadAndDisplayComments()
            }
        }

        binding.commentCurrentProgress.setOnLongClickListener {
            val progress = userProgress ?: return@setOnLongClickListener false
            if (progress <= 0) return@setOnLongClickListener false
            val total = totalEpisodesOrChapters ?: progress
            val maxEp = maxOf(total, progress)
            val label = if (isAnime) "Ep" else "Ch"

            val items = Array(maxEp) { i -> "$label ${i + 1}" }
            val currentSelection = if (filterTag != null) filterTag!! - 1 else progress - 1
            activity.customAlertDialog().apply {
                setTitle("Filter by ${if (isAnime) "Episode" else "Chapter"}")
                singleChoiceItems(items, currentSelection) { selected ->
                    filterTag = selected + 1
                    isAutoFilterOn = true
                    updateCurrentProgressButton()
                    lifecycleScope.launch {
                        loadAndDisplayComments()
                    }
                }
                show()
            }
            true
        }
    }

    private fun setupScrollPagination() {
        var isFetching = false
        binding.commentsList.setOnTouchListener(
            object : View.OnTouchListener {
                override fun onTouch(v: View?, event: MotionEvent?): Boolean {
                    if (event?.action == MotionEvent.ACTION_UP) {
                        val layoutManager = binding.commentsList.layoutManager as? LinearLayoutManager
                        val lastVisible = layoutManager?.findLastVisibleItemPosition() ?: -1
                        val totalCount = binding.commentsList.adapter?.itemCount ?: 0
                        if (!binding.commentsList.canScrollVertically(1) && !isFetching && lastVisible == totalCount - 1) {
                            if (pagesLoaded < totalPages && totalPages > 1) {
                                binding.commentBottomRefresh.visibility = View.VISIBLE
                                loadMoreComments()
                                viewLifecycleOwner.lifecycleScope.launch {
                                    kotlinx.coroutines.delay(1000)
                                    withContext(Dispatchers.Main) {
                                        _binding?.commentBottomRefresh?.visibility = View.GONE
                                    }
                                }
                            } else {
                                Logger.log("No more comments")
                            }
                        }
                    }
                    return false
                }

                private fun loadMoreComments() {
                    isFetching = true
                    lifecycleScope.launch {
                        val comments = fetchComments()
                        comments?.comments?.forEach { comment ->
                            updateUIWithComment(comment)
                        }
                        totalPages = comments?.totalPages ?: 1
                        pagesLoaded++
                        isFetching = false
                    }
                }

                private suspend fun fetchComments(): CommentResponse? {
                    return withContext(Dispatchers.IO) {
                        CommentsAPI.getCommentsForId(
                            mediaId,
                            pagesLoaded + 1,
                            getEffectiveFilter(),
                            PrefManager.getVal(PrefName.CommentSortOrder, "newest")
                        )
                    }
                }

                private suspend fun updateUIWithComment(comment: Comment) {
                    withContext(Dispatchers.Main) {
                        section.add(
                            CommentItem(
                                comment,
                                buildMarkwon(activity, fragment = this@CommentsFragment),
                                section,
                                this@CommentsFragment,
                                backgroundColor,
                                0
                            )
                        )
                    }
                }
            })
    }

    private fun setupCommentInputUi() {
        val limitWatcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                if (activity.binding.commentInput.text.length > 300) {
                    activity.binding.commentInput.text.delete(
                        300,
                        activity.binding.commentInput.text.length
                    )
                    snackString("Comment cannot be longer than 300 characters")
                }
            }
        }
        limitTextWatcher = limitWatcher
        activity.binding.commentInput.addTextChangedListener(limitWatcher)

        activity.binding.commentInput.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                val targetWidth = activity.binding.commentInputLayout.width -
                        activity.binding.commentLabel.width -
                        activity.binding.commentSend.width -
                        activity.binding.commentUserAvatar.width - 12 + 16
                val anim = ValueAnimator.ofInt(activity.binding.commentInput.width, targetWidth)
                anim.addUpdateListener { valueAnimator ->
                    val layoutParams = activity.binding.commentInput.layoutParams
                    layoutParams.width = valueAnimator.animatedValue as Int
                    activity.binding.commentInput.layoutParams = layoutParams
                }
                anim.duration = 300
                anim.start()
                anim.doOnEnd {
                    activity.binding.commentLabel.visibility = View.VISIBLE
                    activity.binding.commentSend.visibility = View.VISIBLE
                    activity.binding.commentSpoiler.visibility = View.VISIBLE
                    activity.binding.commentAttachMedia.visibility = View.VISIBLE
                    activity.binding.commentGif.visibility = View.VISIBLE
                    activity.binding.commentLabel.animate().translationX(0f).setDuration(300).start()
                    activity.binding.commentSend.animate().translationX(0f).setDuration(300).start()
                }
            }

            activity.binding.commentLabel.setOnClickListener {
                activity.customAlertDialog().apply {
                    val box = TextBoxState()
                val customView = activity.textBoxView(box, "e.g. 1", singleLine = true, numberMaxLength = 4)
                    setTitle("Enter a chapter/episode number tag")
                    setCustomView(customView)
                    setPosButton("OK") {
                        val text = box.text
                        tag = text.toIntOrNull()
                        val iconRes = if (tag == null) R.drawable.ic_label_off_24 else R.drawable.ic_label_24
                        activity.binding.commentLabel.background = ResourcesCompat.getDrawable(resources, iconRes, null)
                    }
                    setNeutralButton("Clear") {
                        tag = null
                        activity.binding.commentLabel.background = ResourcesCompat.getDrawable(resources, R.drawable.ic_label_off_24, null)
                    }
                    setNegButton("Cancel") {
                        tag = null
                        activity.binding.commentLabel.background = ResourcesCompat.getDrawable(resources, R.drawable.ic_label_off_24, null)
                    }
                    show()
                }
            }
        }

        activity.binding.commentSpoiler.setOnClickListener {
            isSpoilerMode = !isSpoilerMode
            activity.binding.commentSpoiler.alpha = if (isSpoilerMode) 1f else 0.5f
            activity.binding.commentSpoiler.setImageResource(
                if (isSpoilerMode) R.drawable.format_spoiler_24
                else R.drawable.ic_round_remove_red_eye_24
            )
        }

        activity.binding.commentAttachMedia.setOnClickListener {
            pickMediaLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }

        activity.binding.commentGif.setOnClickListener {
            val gifPicker = GifPickerBottomDialog.newInstance()
            gifPicker.setOnGifSelectedListener { gifUrl ->
                val currentText = activity.binding.commentInput.text.toString()
                val gifMarkdown = "![gif]($gifUrl)"
                val newText = if (currentText.isEmpty()) gifMarkdown else "$currentText\n$gifMarkdown"
                activity.binding.commentInput.setText(newText)
                activity.binding.commentInput.setSelection(newText.length)
            }
            gifPicker.show(childFragmentManager, "gifPicker")
        }
    }

    private fun setupSendButton() {
        activity.binding.commentSend.setOnClickListener {
            if (CommentsAPI.isBanned) {
                snackString("You are banned from commenting :(")
                return@setOnClickListener
            }
            if (PrefManager.getVal(PrefName.FirstComment)) {
                showCommentRulesDialog()
            } else {
                showTagDialogThenProcess()
            }
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    override fun onResume() {
        super.onResume()
        tag = null
        section.groups.forEach {
            if (it is CommentItem && it.containsGif()) {
                it.notifyChanged()
            }
        }
    }

    enum class InteractionState {
        NONE, EDIT, REPLY
    }

    fun onTimestampClicked(tag: String?, timestampMs: Long) {
        val targetTag = tag ?: filterTag?.toString()
        if (targetTag == null) {
            snackString("No episode tagged in this comment")
            return
        }
        val model: MediaDetailsViewModel by activityViewModels()
        val currentMedia = model.getMedia().value ?: return

        if (isAnime) {
            val ep = currentMedia.anime?.episodes?.getEpisode(targetTag)
            if (ep != null) {
                val cleanEp = MediaNameAdapter.findEpisodeNumber(targetTag)?.let {
                    if (it % 1 == 0f) it.toInt().toString() else it.toString()
                }
                PrefManager.setCustomVal("${currentMedia.id}_$targetTag", timestampMs)
                if (cleanEp != null) {
                    PrefManager.setCustomVal("${currentMedia.id}_$cleanEp", timestampMs)
                }
                ani.dantotsu.media.anime.MpvPlayerActivity.targetStartPosition = timestampMs
                model.onEpisodeClick(currentMedia, targetTag, childFragmentManager, true)
            } else {
                snackString("Episode $targetTag not found for this provider")
            }
        } else {
            onTagClicked(targetTag)
        }
    }

    fun onTagClicked(tag: String) {
        val model: MediaDetailsViewModel by activityViewModels()
        val currentMedia = model.getMedia().value ?: return

        if (isAnime) {
            handleAnimeTagClick(model, currentMedia, tag)
            return
        }

        val selected = currentMedia.selected
        if (selected?.sourceIndex == null) {
            snackString("Please select an extension first")
            return
        }
        val sourceIndex = selected.sourceIndex

        if (currentMedia.format == "NOVEL") {
            handleNovelTagClick(model, sourceIndex, tag)
        } else {
            handleMangaTagClick(model, currentMedia, selected, sourceIndex, tag)
        }
    }

    private fun handleAnimeTagClick(model: MediaDetailsViewModel, currentMedia: Media, tag: String) {
        val ep = currentMedia.anime?.episodes?.getEpisode(tag)
        if (ep != null) {
            model.onEpisodeClick(currentMedia, tag, childFragmentManager, true)
        } else {
            snackString("Episode $tag not found for this provider")
        }
    }

    private fun handleNovelTagClick(model: MediaDetailsViewModel, sourceIndex: Int, tag: String) {
        val chapters = model.getNovelChapters().value?.get(sourceIndex)
        val chpResponse = chapters?.find { it.extra?.get("chapterNumber") == tag }
        if (chpResponse != null) {
            lifecycleScope.launch {
                model.loadBook(chpResponse, sourceIndex)
                val intent = android.content.Intent(activity, ani.dantotsu.media.novel.novelreader.NovelReaderActivity::class.java)
                startActivity(intent)
            }
        } else {
            snackString("Novel chapter $tag not found")
        }
    }

    private fun handleMangaTagClick(
        model: MediaDetailsViewModel,
        currentMedia: Media,
        selected: Selected,
        sourceIndex: Int,
        tag: String
    ) {
        val manga = currentMedia.manga ?: run {
            snackString("Manga not available")
            return
        }
        val cachedChapters = model.getMangaChapters().value?.get(sourceIndex)
        if (manga.chapters.isNullOrEmpty() && cachedChapters != null) {
            manga.chapters = cachedChapters
        }

        val chp = manga.chapters?.values?.find { chapterMatchesTag(it.number, tag) }
        if (chp != null) {
            openMangaChapter(model, currentMedia, selected, chp)
        } else {
            lifecycleScope.launch {
                snackString("Loading chapter for tag...")
                model.loadMangaChapters(currentMedia, sourceIndex)
                val refreshedChapters = model.getMangaChapters().value?.get(sourceIndex)
                if (refreshedChapters != null) {
                    manga.chapters = refreshedChapters
                }
                val foundChp =
                    manga.chapters?.values?.find { chapterMatchesTag(it.number, tag) }
                if (foundChp != null) {
                    openMangaChapter(model, currentMedia, selected, foundChp)
                } else {
                    snackString("Chapter $tag not found for this provider")
                }
            }
        }
    }

    private fun openMangaChapter(
        model: MediaDetailsViewModel,
        currentMedia: Media,
        selected: Selected,
        chp: MangaChapter
    ) {
        model.continueMedia = false
        currentMedia.manga?.selectedChapter = chp
        model.saveSelected(currentMedia.id, selected)
        ani.dantotsu.media.manga.mangareader.ChapterLoaderDialog.newInstance(chp, true)
            .show(childFragmentManager, "dialog")
    }

        private fun chapterMatchesTag(chapterNumber: String, tag: String): Boolean {
        if (chapterNumber == tag) return true

        val chapterValue = MediaNameAdapter.findChapterNumber(chapterNumber)
        val tagValue = MediaNameAdapter.findChapterNumber(tag)
        return chapterValue != null && tagValue != null && chapterValue == tagValue
    }

    /**
     * Loads and displays the comments
     * Called when the activity is created
     * Or when the user refreshes the comments
     */
    private fun getEffectiveFilter(): Int? = when {
        filterTag != null -> filterTag
        isAutoFilterOn && userProgress != null && userProgress!! > 0 -> userProgress
        else -> null
    }

    private fun updateCurrentProgressButton() {
        val progress = userProgress ?: 0
        if (progress <= 0) {
            binding.commentCurrentProgress.visibility = View.GONE
            return
        }
        val label = if (isAnime) "Ep" else "Ch"
        val isManualFilter = filterTag != null && filterTag != progress
        val activeFilter = filterTag ?: progress

        val badge = binding.commentCurrentProgress
        when {
            isManualFilter -> {
                badge.text = "$label $activeFilter  ✕"
                badge.alpha = 1f
                val primaryColor = resolveColorAttr(androidx.appcompat.R.attr.colorPrimary)
                badge.setTextColor(
                    resolveColorAttr(com.google.android.material.R.attr.colorOnPrimary)
                )
                badge.background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                    cornerRadius = 16f * resources.displayMetrics.density
                    setColor(primaryColor)
                }
            }
            isAutoFilterOn -> {
                badge.text = "$label $progress"
                badge.alpha = 1f
                badge.setTextColor(
                    resolveColorAttr(android.R.attr.textColorPrimary)
                )
                badge.background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                    cornerRadius = 16f * resources.displayMetrics.density
                    setColor(android.graphics.Color.TRANSPARENT)
                    setStroke(
                        (1f * resources.displayMetrics.density).toInt(),
                        android.graphics.Color.WHITE
                    )
                }
            }
            else -> {
                badge.text = "$label $progress"
                badge.alpha = 0.33f
                badge.setTextColor(
                    resolveColorAttr(android.R.attr.textColorPrimary)
                )
                badge.background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                    cornerRadius = 16f * resources.displayMetrics.density
                    setColor(android.graphics.Color.TRANSPARENT)
                    setStroke(
                        (1f * resources.displayMetrics.density).toInt(),
                        android.graphics.Color.WHITE
                    )
                }
            }
        }
        badge.visibility = View.VISIBLE
    }

    private fun resolveColorAttr(attr: Int): Int {
        val typedArray = activity.obtainStyledAttributes(intArrayOf(attr))
        val color = typedArray.getColor(0, 0)
        typedArray.recycle()
        return color
    }

    private fun showTagDialogThenProcess() {
        if (interactionState == InteractionState.EDIT) {
            processComment()
            return
        }
        if (activity.binding.commentInput.text.isNullOrEmpty()) {
            snackString("Comment cannot be empty")
            return
        }
        showCommentTagDialog()
    }

    private fun resolveTagLabelAndTotal(): Pair<String, Int?> {
        val label = if (isAnime) "episode" else "chapter"
        val isOngoing = mediaStatus.equals("RELEASING", ignoreCase = true) ||
            mediaStatus.equals("NOT_YET_RELEASED", ignoreCase = true)
        val total = if (!isAnime && isOngoing) null else totalEpisodesOrChapters
        return label to total
    }

    private fun updateCommentLabelIcon() {
        val iconRes = if (tag != null) R.drawable.ic_label_24 else R.drawable.ic_label_off_24
        activity.binding.commentLabel.background =
            ResourcesCompat.getDrawable(resources, iconRes, null)
    }

    private fun showCommentTagDialog() {
        val (label, total) = resolveTagLabelAndTotal()
        val defaultProgress = userProgress ?: 0
        activity.customAlertDialog().apply {
            val box = TextBoxState(if (defaultProgress > 0) defaultProgress.toString() else "")
            val customView = activity.textBoxView(
                box,
                total?.takeIf { it > 0 }?.let { "1–$it" } ?: "$label number",
                singleLine = true,
                numberMaxLength = 4,
            )
            setTitle("Tag $label (optional)")
            setCustomView(customView)
            setPosButton("Send") {
                val entered = box.text.toIntOrNull()
                applyCommentTag(entered, total, label)
                processComment()
            }
            setNeutralButton("No tag") {
                tag = null
                updateCommentLabelIcon()
                processComment()
            }
            setNegButton(R.string.cancel) {}
            show()
        }
    }

    private fun applyCommentTag(entered: Int?, total: Int?, label: String) {
        val exceedsTotal = entered != null && total != null && total > 0 && entered > total
        if (exceedsTotal) {
            snackString("Tag cannot exceed total ${label}s ($total)")
        }
        tag = if (exceedsTotal) null else entered
        updateCommentLabelIcon()
    }

    private suspend fun loadAndDisplayComments() {
        binding.commentsProgressBar.visibility = View.VISIBLE
        binding.commentsList.visibility = View.GONE
        section.clear()
        pagesLoaded = 1

        val sortOrder = PrefManager.getVal(PrefName.CommentSortOrder, "newest")
        val effectiveFilter = getEffectiveFilter()
        
        val comments = withContext(Dispatchers.IO) {
            CommentsAPI.getCommentsForId(
                mediaId,
                page = 1,
                tag = effectiveFilter,
                sort = sortOrder
            )
        }

        sortComments(comments?.comments).forEach { comment ->
            withContext(Dispatchers.Main) {
                section.add(
                    CommentItem(
                        comment,
                        buildMarkwon(activity, fragment = this@CommentsFragment),
                        section,
                        this@CommentsFragment,
                        backgroundColor,
                        0
                    )
                )
            }
        }

        totalPages = comments?.totalPages ?: 1
        binding.commentsProgressBar.visibility = View.GONE
        binding.commentsList.visibility = View.VISIBLE
    }

    private suspend fun resolveCommentChain(targetComment: Comment): List<Comment> {
        val commentChain = mutableListOf<Comment>()
        commentChain.add(targetComment)

        var currentParentId = targetComment.parentCommentId
        var hops = 0
        while (currentParentId != null && currentParentId > 0 && hops < 10) {
            val parent = withContext(Dispatchers.IO) {
                CommentsAPI.getSingleComment(currentParentId)
            } ?: break
            commentChain.add(parent)
            currentParentId = parent.parentCommentId
            hops++
        }
        return commentChain.reversed()
    }

    private fun renderCommentChain(threadList: List<Comment>, targetComment: Comment) {
        val markwon = buildMarkwon(activity, fragment = this@CommentsFragment)
        var currentParentItem: CommentItem? = null

        threadList.forEachIndexed { index, comment ->
            if (index == 0) {
                val rootItem = CommentItem(
                    comment,
                    markwon,
                    section,
                    this@CommentsFragment,
                    backgroundColor,
                    0
                )
                if (threadList.size > 1) {
                    rootItem.updateRepliesVisibility(true)
                }
                section.add(rootItem)
                currentParentItem = rootItem
            } else {
                val parent = currentParentItem!!
                val depth = if (parent.commentDepth + 1 > parent.MAX_DEPTH) parent.commentDepth else parent.commentDepth + 1
                val targetSection = if (parent.commentDepth + 1 > parent.MAX_DEPTH) parent.parentSection else parent.repliesSection
                if (depth >= parent.MAX_DEPTH) {
                    parent.registerSubComment(comment.commentId)
                }
                val childItem = CommentItem(
                    comment,
                    markwon,
                    targetSection,
                    this@CommentsFragment,
                    backgroundColor,
                    depth
                )
                if (index < threadList.size - 1) {
                    childItem.updateRepliesVisibility(true)
                }
                targetSection.add(childItem)
                currentParentItem = childItem
            }
        }

        if (threadList.size == 1 && (targetComment.replyCount ?: 0) > 0) {
            currentParentItem?.showReplies()
        }
    }

    private suspend fun loadCommentThread(commentId: Int) {
        binding.commentsProgressBar.visibility = View.VISIBLE
        binding.commentsList.visibility = View.GONE
        section.clear()

        val targetComment = withContext(Dispatchers.IO) {
            CommentsAPI.getSingleComment(commentId)
        }
        if (targetComment == null) {
            loadAndDisplayComments()
            return
        }

        val threadList = resolveCommentChain(targetComment)

        withContext(Dispatchers.Main) {
            renderCommentChain(threadList, targetComment)
        }

        binding.commentsProgressBar.visibility = View.GONE
        binding.commentsList.visibility = View.VISIBLE
    }

    private fun sortComments(comments: List<Comment>?): List<Comment> {
        if (comments == null) return emptyList()
        return when (PrefManager.getVal(PrefName.CommentSortOrder, "newest")) {
            "newest" -> comments.sortedByDescending { CommentItem.timestampToMillis(it.timestamp) }
            "oldest" -> comments.sortedBy { CommentItem.timestampToMillis(it.timestamp) }
            "highest_rated" -> comments.sortedByDescending { it.upvotes - it.downvotes }
            "lowest_rated" -> comments.sortedBy { it.upvotes - it.downvotes }
            else -> comments
        }
    }

    /**
     * Resets the old state of the comment input
     * @return the old state
     */
    private fun resetOldState(): InteractionState {
        val oldState = interactionState
        interactionState = InteractionState.NONE
        return when (oldState) {
            InteractionState.EDIT -> {
                activity.binding.commentReplyToContainer.visibility = View.GONE
                activity.binding.commentInput.setText("")
                val imm = activity.getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                imm.hideSoftInputFromWindow(activity.binding.commentInput.windowToken, 0)
                commentWithInteraction?.editing(false)
                InteractionState.EDIT
            }

            InteractionState.REPLY -> {
                activity.binding.commentReplyToContainer.visibility = View.GONE
                activity.binding.commentInput.setText("")
                val imm = activity.getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                imm.hideSoftInputFromWindow(activity.binding.commentInput.windowToken, 0)
                commentWithInteraction?.replying(false)
                InteractionState.REPLY
            }

            else -> {
                InteractionState.NONE
            }
        }
    }

    /**
     * Callback from the comment item to edit the comment
     * Called every time the edit button is clicked
     * @param comment the comment to edit
     */
    fun editCallback(comment: CommentItem) {
        if (resetOldState() == InteractionState.EDIT) return
        commentWithInteraction = comment
        activity.binding.commentInput.setText(comment.comment.content)
        activity.binding.commentInput.requestFocus()
        activity.binding.commentInput.setSelection(activity.binding.commentInput.text.length)
        val imm = activity.getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(activity.binding.commentInput, InputMethodManager.SHOW_IMPLICIT)
        interactionState = InteractionState.EDIT
    }

    /**
     * Callback from the comment item to reply to the comment
     * Called every time the reply button is clicked
     * @param comment the comment to reply to
     */
    fun replyCallback(comment: CommentItem) {
        if (resetOldState() == InteractionState.REPLY) return
        commentWithInteraction = comment
        activity.binding.commentReplyToContainer.visibility = View.VISIBLE
        activity.binding.commentInput.requestFocus()
        activity.binding.commentInput.setSelection(activity.binding.commentInput.text.length)
        val imm = activity.getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(activity.binding.commentInput, InputMethodManager.SHOW_IMPLICIT)
        interactionState = InteractionState.REPLY

    }

    fun replyTo(comment: CommentItem, username: String) {
        if (comment.isReplying) {
            activity.binding.commentReplyToContainer.visibility = View.VISIBLE
            activity.binding.commentReplyTo.text = getString(R.string.replying_to, username)
            activity.binding.commentReplyToCancel.setOnClickListener {
                comment.replying(false)
                replyCallback(comment)
                activity.binding.commentReplyToContainer.visibility = View.GONE
            }
        } else {
            activity.binding.commentReplyToContainer.visibility = View.GONE
        }
    }

    /**
     * Callback from the comment item to view the replies to the comment
     * @param comment the comment to view the replies of
     */
    fun viewReplyCallback(comment: CommentItem) {
        lifecycleScope.launch {
            val replies = withContext(Dispatchers.IO) {
                CommentsAPI.getRepliesFromId(comment.comment.commentId)
            }

            replies?.comments?.forEach {
                val depth =
                    if (comment.commentDepth + 1 > comment.MAX_DEPTH) comment.commentDepth else comment.commentDepth + 1
                val section =
                    if (comment.commentDepth + 1 > comment.MAX_DEPTH) comment.parentSection else comment.repliesSection
                if (depth >= comment.MAX_DEPTH) comment.registerSubComment(it.commentId)
                val newCommentItem = CommentItem(
                    it,
                    buildMarkwon(activity, fragment = this@CommentsFragment),
                    section,
                    this@CommentsFragment,
                    backgroundColor,
                    depth
                )

                section.add(newCommentItem)
            }
        }
    }

    /**
     * Shows the comment rules dialog
     * Called when the user tries to comment for the first time
     */
    private fun showCommentRulesDialog() {
        activity.customAlertDialog().apply {
            setTitle("Commenting Rules")
                .setMessage(
                    "🚨 BREAK ANY RULE = YOU'RE GONE\n\n" +
                            "1. NO RACISM, DISCRIMINATION, OR HATE SPEECH\n" +
                            "2. NO SPAMMING OR SELF-PROMOTION\n" +
                            "3. ABSOLUTELY NO NSFW CONTENT\n" +
                            "4. ENGLISH ONLY – NO EXCEPTIONS\n" +
                            "5. NO IMPERSONATION, HARASSMENT, OR ABUSE\n" +
                            "6. NO ILLEGAL CONTENT OR EXTREME DISRESPECT TOWARDS ANY FANDOM\n" +
                            "7. DO NOT REQUEST OR SHARE REPOSITORIES/EXTENSIONS\n" +
                            "8. SPOILERS ALLOWED ONLY WITH SPOILER TAGS AND A WARNING\n" +
                            "9. NO SEXUALIZING OR INAPPROPRIATE COMMENTS ABOUT MINOR CHARACTERS\n" +
                            "10. IF IT'S WRONG, DON'T POST IT!\n\n"
                )
            setPosButton("I Understand") {
                PrefManager.setVal(PrefName.FirstComment, false)
                showTagDialogThenProcess()
            }
            setNegButton(R.string.cancel)
            show()
        }
    }

    private fun processComment() {
        var commentText = activity.binding.commentInput.text.toString()
        if (commentText.isEmpty()) {
            snackString("Comment cannot be empty")
            return
        }

        // Wrap in spoiler tags if spoiler mode is active
        if (isSpoilerMode) {
            commentText = "||$commentText||"
            // Reset spoiler mode after sending
            isSpoilerMode = false
            activity.binding.commentSpoiler.alpha = 0.5f
            activity.binding.commentSpoiler.setImageResource(R.drawable.ic_round_remove_red_eye_24)
        }

        activity.binding.commentInput.text.clear()
        val finalText = commentText
        lifecycleScope.launch {
            if (interactionState == InteractionState.EDIT) {
                handleEditComment(finalText)
            } else {
                handleNewComment(finalText)
                tag = null
                activity.binding.commentLabel.background = ResourcesCompat.getDrawable(
                    resources,
                    R.drawable.ic_label_off_24,
                    null
                )
            }
            resetOldState()
        }
    }

    private suspend fun handleEditComment(commentText: String) {
        val success = withContext(Dispatchers.IO) {
            CommentsAPI.editComment(
                commentWithInteraction?.comment?.commentId ?: return@withContext false, commentText
            )
        }
        if (success) {
            updateCommentInSection(commentText)
        }
    }

    private fun updateCommentInSection(commentText: String) {
        val groups = section.groups
        groups.forEach { item ->
            if (item is CommentItem && item.comment.commentId == commentWithInteraction?.comment?.commentId) {
                updateCommentItem(item, commentText)
                snackString("Comment edited")
            }
        }
    }

    private fun updateCommentItem(item: CommentItem, commentText: String) {
        item.comment.content = commentText
        val dateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.getDefault())
        dateFormat.timeZone = TimeZone.getTimeZone("UTC")
        item.comment.timestamp = dateFormat.format(System.currentTimeMillis())
        item.notifyChanged()
    }

    /**
     * Handles the new user-added comment
     * @param commentText the text of the comment
     */
    private suspend fun handleNewComment(commentText: String) {
        val success = withContext(Dispatchers.IO) {
            CommentsAPI.comment(
                mediaId,
                if (interactionState == InteractionState.REPLY) commentWithInteraction?.comment?.commentId else null,
                commentText,
                tag
            )
        }
        success?.let {
            if (interactionState == InteractionState.REPLY) {
                if (commentWithInteraction == null) return@let
                val section =
                    if (commentWithInteraction!!.commentDepth + 1 > commentWithInteraction!!.MAX_DEPTH) commentWithInteraction?.parentSection else commentWithInteraction?.repliesSection
                val depth =
                    if (commentWithInteraction!!.commentDepth + 1 > commentWithInteraction!!.MAX_DEPTH) commentWithInteraction!!.commentDepth else commentWithInteraction!!.commentDepth + 1
                if (depth >= commentWithInteraction!!.MAX_DEPTH) commentWithInteraction!!.registerSubComment(
                    it.commentId
                )
                section?.add(
                    if (commentWithInteraction!!.commentDepth + 1 > commentWithInteraction!!.MAX_DEPTH) 0 else section.itemCount,
                    CommentItem(
                        it,
                        buildMarkwon(activity, fragment = this@CommentsFragment),
                        section,
                        this@CommentsFragment,
                        backgroundColor,
                        depth
                    )
                )
            } else {
                section.add(
                    0,
                    CommentItem(
                        it,
                        buildMarkwon(activity, fragment = this@CommentsFragment),
                        section,
                        this@CommentsFragment,
                        backgroundColor,
                        0
                    )
                )
            }
        }
    }
}
