package ani.dantotsu.home

import ani.dantotsu.ui.theme.padding
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import ani.dantotsu.R
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.components.SheetSurface
import ani.dantotsu.ui.theme.PoppinsFamily
import ani.dantotsu.connections.anilist.AnilistSearch.SearchType
import ani.dantotsu.connections.anilist.AnilistSearch.SearchType.Companion.toAnilistString
import ani.dantotsu.media.SearchActivity

/** Pick what to search: anime, manga, users, characters, staff or studios (titles only where a service has nothing else). */
class SearchBottomSheet : ComposeBottomSheetFragment() {

    @Composable
    override fun Content() {
        val context = androidx.compose.ui.platform.LocalContext.current
        // MangaBaka and Comick have no user, character, staff or studio search.
        val titlesOnly = ani.dantotsu.connections.MediaServiceType.current().let {
            it == ani.dantotsu.connections.MediaServiceType.MANGABAKA || it == ani.dantotsu.connections.MediaServiceType.COMICK
        }
        val entries = listOf(
            R.string.anime to SearchType.ANIME,
            R.string.manga to SearchType.MANGA,
        ) + if (titlesOnly) emptyList() else listOf(
            R.string.users to SearchType.USER,
            R.string.characters to SearchType.CHARACTER,
            R.string.staff to SearchType.STAFF,
            R.string.studios to SearchType.STUDIO,
        )
        SheetSurface(handle = false) {
            Column(Modifier.fillMaxWidth().padding(MaterialTheme.padding.medium)) {
                Text(
                    stringResource(R.string.search),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 17.sp),
                    modifier = Modifier.fillMaxWidth(),
                )
                entries.forEach { (label, type) ->
                    TextButton(
                        onClick = {
                            startActivity(context, type)
                            dismiss()
                        },
                        shape = RectangleShape,
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 32.dp),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp).height(48.dp),
                    ) {
                        Text(
                            stringResource(label),
                            color = MaterialTheme.colorScheme.onBackground,
                            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 17.sp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }

    private fun startActivity(context: Context, type: SearchType) {
        ContextCompat.startActivity(
            context,
            Intent(context, SearchActivity::class.java).putExtra("type", type.toAnilistString()),
            null
        )
    }

    companion object {
        fun newInstance() = SearchBottomSheet()
    }
}
