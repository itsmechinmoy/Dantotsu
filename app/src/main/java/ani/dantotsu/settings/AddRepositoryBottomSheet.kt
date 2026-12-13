package ani.dantotsu.settings

import androidx.compose.runtime.saveable.rememberSaveable
import ani.dantotsu.ui.theme.padding
import android.content.Context
import android.view.HapticFeedbackConstants
import android.widget.ImageView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.R
import ani.dantotsu.copyToClipboard
import ani.dantotsu.media.MediaType
import ani.dantotsu.parsers.ExtensionRepoMetaHelper
import ani.dantotsu.parsers.novel.NovelExtensionManager
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.settings.saving.PrivateExtensionInstall
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.components.LabeledField
import ani.dantotsu.ui.components.SheetSurface
import ani.dantotsu.ui.theme.PoppinsFamily
import ani.dantotsu.util.customAlertDialog
import eu.kanade.tachiyomi.extension.anime.AnimeExtensionManager
import eu.kanade.tachiyomi.extension.manga.MangaExtensionManager
import eu.kanade.tachiyomi.util.system.openInBrowser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** One repository: icon, name and address (both open the repo page), link shortcuts, copy and remove. */
@Composable
internal fun RepoRow(url: String, onRemove: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    var meta by remember(url) { mutableStateOf(ExtensionRepoMetaHelper.getCachedMeta(url)) }
    LaunchedEffect(url) { meta = withContext(Dispatchers.IO) { ExtensionRepoMetaHelper.getMeta(url) } }

    val cleanUrl = ExtensionRepoMetaHelper.cleanShownUrl(url)
    val name = meta?.name?.takeIf { it.isNotBlank() } ?: meta?.shortName?.takeIf { it.isNotBlank() } ?: cleanUrl
    val repoPageUrl = ExtensionRepoMetaHelper.getRepoPageUrl(url, meta)
    val displayUrl = repoPageUrl?.removePrefix("https://")?.removePrefix("http://") ?: cleanUrl
    val openTarget = repoPageUrl ?: meta?.website?.takeIf { it.isNotBlank() }
    val websiteUrl = meta?.website?.takeIf { it.isNotBlank() }
        ?.takeIf { it != repoPageUrl && it != "$repoPageUrl/" }
    val discordUrl = meta?.discord?.takeIf { it.isNotBlank() }

    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AndroidView(
            factory = { ctx -> ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP } },
            update = { ExtensionRepoMetaHelper.bindRepoIcon(it, url, meta) },
            modifier = Modifier.padding(end = 12.dp).size(36.dp).clip(RoundedCornerShape(8.dp)),
        )
        Column(
            Modifier
                .weight(1f)
                .padding(end = 6.dp)
                .clickable(enabled = openTarget != null) { openTarget?.let(context::openInBrowser) },
        ) {
            Text(
                name,
                color = MaterialTheme.colorScheme.onBackground,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                displayUrl,
                color = MaterialTheme.colorScheme.primary,
                style = TextStyle(fontFamily = PoppinsFamily, fontSize = 12.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.alpha(0.7f),
            )
        }
        discordUrl?.let { RepoAction(R.drawable.ic_discord) { context.openInBrowser(it) } }
        websiteUrl?.let { RepoAction(R.drawable.ic_globe_24) { context.openInBrowser(it) } }
        repoPageUrl?.let { RepoAction(R.drawable.ic_github) { context.openInBrowser(it) } }
        RepoAction(R.drawable.format_link_24) {
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            copyToClipboard(url, true)
        }
        RepoAction(R.drawable.ic_delete, onClick = onRemove)
    }
}

@Composable
private fun RepoAction(icon: Int, onClick: () -> Unit) {
    Icon(
        painterResource(icon),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier
            .padding(start = 2.dp)
            .size(38.dp)
            .clickable(onClick = onClick)
            // the ImageView stretched its icon to 38dp and was then drawn at 0.8 scale
            .padding(4.dp),
    )
}

class AddRepositoryBottomSheet : ComposeBottomSheetFragment() {
    private var mediaType: MediaType = MediaType.ANIME
    private var onRepositoryAdded: ((String, MediaType) -> Unit)? = null
    private var repositories: MutableList<String> = mutableListOf()
    private var onRepositoryRemoved: ((String, MediaType) -> Unit)? = null

    @Composable
    override fun Content() {
        val repos = remember { mutableStateListOf<String>().apply { addAll(repositories) } }
        var input by rememberSaveable { mutableStateOf("") }
        var error by remember { mutableStateOf<String?>(null) }
        fun submit() {
            if (input.isBlank()) return
            val problem = isValidUrl(input)
            if (problem == null) acceptUrl(input) else error = problem
        }

        SheetSurface {
            Column(Modifier.fillMaxWidth().padding(MaterialTheme.padding.medium).verticalScroll(rememberScrollState())) {
                Text(
                    stringResource(R.string.add_repository),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp),
                    modifier = Modifier.padding(bottom = 16.dp),
                )
                Text(
                    stringResource(R.string.add_repository_desc),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = TextStyle(fontFamily = PoppinsFamily, fontSize = 16.sp),
                    modifier = Modifier.padding(bottom = 16.dp),
                )
                LabeledField(
                    value = input,
                    onValueChange = { input = it; error = null },
                    label = stringResource(
                        when (mediaType) {
                            MediaType.ANIME -> R.string.anime_add_repository
                            MediaType.MANGA -> R.string.manga_add_repository
                            MediaType.NOVEL -> R.string.novel_add_repository
                        }
                    ),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                    keyboardType = KeyboardType.Uri,
                    error = error,
                    imeAction = ImeAction.Done,
                    onImeAction = ::submit,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { dismiss() }) { Text(stringResource(R.string.cancel)) }
                    Button(onClick = ::submit) { Text(stringResource(R.string.ok)) }
                }
                if (mediaType == MediaType.ANIME || mediaType == MediaType.MANGA) PrivateInstallRow()
                Text(
                    stringResource(R.string.current_repositories),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp),
                    // no space above under the buttons; the private-install row needs some
                    modifier = Modifier.padding(top = if (mediaType == MediaType.NOVEL) 0.dp else 16.dp, bottom = 16.dp),
                )
                repos.toList().forEach { repo ->
                    key(repo) {
                        RepoRow(repo) {
                            onRepositoryRemoved?.invoke(repo, mediaType)
                            repositories.remove(repo)
                            repos.remove(repo)
                        }
                    }
                }
            }
        }
    }

    /** Anime and manga only: choose private (in-app) or Android Package Manager installation. */
    @Composable
    private fun PrivateInstallRow() {
        val manga = mediaType == MediaType.MANGA
        var enabled by remember { mutableStateOf(PrivateExtensionInstall.isEnabled(mediaType)) }
        val toggle = {
            enabled = !enabled
            PrivateExtensionInstall.setEnabled(mediaType, enabled)
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 16.dp, bottom = 0.dp)
                .clickable(onClick = toggle)
                .heightIn(min = 36.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painterResource(R.drawable.ic_round_new_releases_24),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(end = 16.dp).size(24.dp),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(
                        if (manga) R.string.install_manga_extensions_private else R.string.install_anime_extensions_private
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
                )
                Text(
                    stringResource(
                        if (manga) R.string.install_manga_extensions_private_desc
                        else R.string.install_anime_extensions_private_desc
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = TextStyle(fontFamily = PoppinsFamily, fontSize = 14.sp),
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Switch(checked = enabled, onCheckedChange = null, modifier = Modifier.padding(start = 16.dp))
        }
    }

    private fun acceptUrl(url: String) {
        val finalUrl = getRepoUrl(url)
        context?.let { context ->
            addRepoWarning(context) {
                onRepositoryAdded?.invoke(finalUrl, mediaType)
                dismiss()
            }
        }
    }

    private fun isValidUrl(input: String): String? {
        if (input.startsWith("http://") || input.startsWith("https://")) {
            if (input.indexOf("://") != input.lastIndexOf("://")) {
                return "This looks like two links joined together. Enter one link"
            }
            if (mediaType == MediaType.NOVEL) {
                // LNReader plugin lists use any .json name; APK stores may also be index.pb
                val clean = input.removeSuffix("/")
                if (!clean.endsWith(".json") && !clean.endsWith(".pb")) {
                    return "URL must end with .json (plugin list or APK store) or index.pb (APK store)"
                }
            } else {
                val clean = input.removeSuffix("/")
                if (!clean.endsWith("index.min.json") && !clean.endsWith("repo.json") && !clean.endsWith("index.json") && !clean.endsWith("index.pb")) {
                    return "URL must end with repo.json or index.json or index.min.json or index.pb"
                }
            }
            return null
        }

        val parts = input.split("/")
        if (parts.size !in 2..3) {
            return "Must be a full URL or in format: username/repo[/branch]"
        }

        val username = parts[0]
        val repo = parts[1]
        val branch = if (parts.size == 3) parts[2] else "repo"

        if (username.isBlank() || repo.isBlank()) {
            return "Username and repository name cannot be empty"
        }
        if (parts.size == 3 && branch.isBlank()) {
            return "Branch name cannot be empty"
        }

        return null
    }

    private fun getRepoUrl(input: String): String {
        if (input.startsWith("http://") || input.startsWith("https://")) {
            return input
        }

        val parts = input.split("/")
        val username = parts[0]
        val repo = parts[1]
        val branch = if (parts.size == 3) parts[2] else "repo"

        return "https://raw.githubusercontent.com/$username/$repo/$branch/repo.json"
    }

    companion object {
        fun addRepoWarning(context: Context, onRepositoryAdded: () -> Unit) {
            context.customAlertDialog()
                .setTitle(R.string.warning)
                .setMessage(R.string.add_repository_warning)
                .setPosButton(R.string.ok) {
                    onRepositoryAdded.invoke()
                }
                .setNegButton(R.string.cancel) { }
                .show()
        }

        fun addRepo(input: String, mediaType: MediaType) {
            val validLink = if (input.contains("github.com") && input.contains("blob")) {
                input.replace("github.com", "raw.githubusercontent.com")
                    .replace("/blob/", "/")
            } else input

            when (mediaType) {
                MediaType.ANIME -> {
                    val anime =
                        PrefManager.getVal<Set<String>>(PrefName.AnimeExtensionRepos)
                            .plus(validLink)
                    PrefManager.setVal(PrefName.AnimeExtensionRepos, anime)
                    CoroutineScope(Dispatchers.IO).launch {
                        ExtensionRepoMetaHelper.getMeta(validLink)
                        Injekt.get<AnimeExtensionManager>().findAvailableExtensions()
                    }
                }

                MediaType.MANGA -> {
                    val manga =
                        PrefManager.getVal<Set<String>>(PrefName.MangaExtensionRepos)
                            .plus(validLink)
                    PrefManager.setVal(PrefName.MangaExtensionRepos, manga)
                    CoroutineScope(Dispatchers.IO).launch {
                        ExtensionRepoMetaHelper.getMeta(validLink)
                        Injekt.get<MangaExtensionManager>().findAvailableExtensions()
                    }
                }

                MediaType.NOVEL -> {
                    val novel =
                        PrefManager.getVal<Set<String>>(PrefName.NovelExtensionRepos)
                            .plus(validLink)
                    PrefManager.setVal(PrefName.NovelExtensionRepos, novel)
                    CoroutineScope(Dispatchers.IO).launch {
                        ExtensionRepoMetaHelper.getMeta(validLink)
                        Injekt.get<NovelExtensionManager>().findAvailableExtensions()
                    }
                }
            }
        }

        fun removeRepo(input: String, mediaType: MediaType) {
            when (mediaType) {
                MediaType.ANIME -> {
                    val anime =
                        PrefManager.getVal<Set<String>>(PrefName.AnimeExtensionRepos)
                            .minus(input)
                    PrefManager.setVal(PrefName.AnimeExtensionRepos, anime)
                    CoroutineScope(Dispatchers.IO).launch {
                        Injekt.get<AnimeExtensionManager>().findAvailableExtensions()
                    }
                }

                MediaType.MANGA -> {
                    val manga =
                        PrefManager.getVal<Set<String>>(PrefName.MangaExtensionRepos)
                            .minus(input)
                    PrefManager.setVal(PrefName.MangaExtensionRepos, manga)
                    CoroutineScope(Dispatchers.IO).launch {
                        Injekt.get<MangaExtensionManager>().findAvailableExtensions()
                    }
                }

                MediaType.NOVEL -> {
                    val novel =
                        PrefManager.getVal<Set<String>>(PrefName.NovelExtensionRepos)
                            .minus(input)
                    PrefManager.setVal(PrefName.NovelExtensionRepos, novel)
                    CoroutineScope(Dispatchers.IO).launch {
                        Injekt.get<NovelExtensionManager>().findAvailableExtensions()
                    }
                }
            }
        }

        fun newInstance(
            mediaType: MediaType,
            repositories: List<String>,
            onRepositoryAdded: (String, MediaType) -> Unit,
            onRepositoryRemoved: (String, MediaType) -> Unit
        ): AddRepositoryBottomSheet {
            return AddRepositoryBottomSheet().apply {
                this.mediaType = mediaType
                this.repositories.addAll(repositories)
                this.onRepositoryAdded = onRepositoryAdded
                this.onRepositoryRemoved = onRepositoryRemoved
            }
        }
    }
}
