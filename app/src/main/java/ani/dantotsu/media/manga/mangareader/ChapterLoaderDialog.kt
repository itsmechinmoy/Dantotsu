package ani.dantotsu.media.manga.mangareader

import androidx.compose.foundation.layout.size

import androidx.compose.foundation.layout.height

import androidx.compose.foundation.layout.Box

import ani.dantotsu.ui.theme.padding
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Button
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.os.bundleOf
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.currActivity
import ani.dantotsu.getThemeColor
import ani.dantotsu.media.MediaDetailsViewModel
import ani.dantotsu.media.MediaSingleton
import ani.dantotsu.media.manga.MangaChapter
import ani.dantotsu.others.getSerialized
import ani.dantotsu.tryWith
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.components.SheetSurface
import ani.dantotsu.ui.theme.PoppinsFamily
import java.io.Serializable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ChapterLoaderDialog : ComposeBottomSheetFragment() {

    override val opensOverImmersiveScreen = true
    private var chapterTitle by mutableStateOf<String?>(null)

    val model: MediaDetailsViewModel by activityViewModels()

    private val launch: Boolean by lazy { arguments?.getBoolean("launch", false) ?: false }
    private val chp: MangaChapter by lazy { arguments?.getSerialized("next")!! }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        var loaded = false

        model.getMedia().observe(viewLifecycleOwner) { m ->
            if (m != null && !loaded) {
                val selected = m.selected ?: model.loadSelected(m).also { m.selected = it }
                loaded = true
                chapterTitle = chp.title
                lifecycleScope.launch(Dispatchers.IO) {
                    val success = model.loadMangaChapterImages(
                        chp,
                        selected
                    )
                    val activity = currActivity()
                    activity?.runOnUiThread {
                        if (!isAdded || activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                        tryWith { dismiss() }
                        if (success) {
                            if (launch) {
                                MediaSingleton.media = m
                                val intent = Intent(
                                    activity,
                                    MangaReaderActivity::class.java
                                )
                                activity.startActivity(intent)
                            }
                        } else {
                            ani.dantotsu.snackString(activity.getString(R.string.error_loading_data, chp.title ?: chp.number))
                        }
                    }
                }
            }
        }
    }

    @Composable
    override fun Content() {
        SheetSurface(handle = false) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    getString(R.string.loading_chap_number, chp.number).uppercase(),
                    color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp),
                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                )
                // the platform ProgressBar: 48dp, centred in a 50dp row with 10dp margins
                Box(Modifier.fillMaxWidth().padding(10.dp).height(50.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(48.dp))
                }
                Text(
                    (chapterTitle ?: "").uppercase(),
                    color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                )
                // the old cancel was a filled button with 16dp corners
                Button(
                    onClick = { dismiss() },
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp),
                    modifier = Modifier.align(Alignment.End).padding(MaterialTheme.padding.medium),
                ) {
                    Text(getString(android.R.string.cancel), style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp))
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val window = dialog?.window
        window?.statusBarColor = Color.TRANSPARENT
        window?.navigationBarColor =
            requireContext().getThemeColor(com.google.android.material.R.attr.colorSurface)
    }

    companion object {
        fun newInstance(next: MangaChapter, launch: Boolean = false) = ChapterLoaderDialog().apply {
            arguments = bundleOf("next" to next as Serializable, "launch" to launch)
        }
    }
}
