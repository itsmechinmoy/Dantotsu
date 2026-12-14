package ani.dantotsu.parsers

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import android.os.Bundle
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.LinearLayoutManager
import ani.dantotsu.R
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.px
import ani.dantotsu.ui.components.ScreenTopBar
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import ani.dantotsu.initActivity
import ani.dantotsu.navBarHeight
import ani.dantotsu.statusBarHeight
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.toast
import com.xwray.groupie.GroupieAdapter

class ParserTestActivity : AppCompatActivity() {
    val adapter = GroupieAdapter()
    val extensionsToTest: MutableList<ExtensionTestItem> = mutableListOf()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        setContent {
            DantotsuTheme {
                // the old page was one NestedScrollView: the title and options scroll away with the results
                Column(
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).navigationBarsPadding()
                        .verticalScroll(rememberScrollState())
                ) {
                    ScreenTopBar(getString(R.string.extension_test), onBack = { onBackPressedDispatcher.onBackPressed() })
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            ExtensionTestSettingsBottomDialog.newInstance()
                                .show(supportFragmentManager, "extension_test_settings")
                        }.padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(painterResource(R.drawable.ic_round_filter_24), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                        Text(
                            getString(R.string.view_options),
                            color = MaterialTheme.colorScheme.onSurface,
                            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
                            modifier = Modifier.padding(start = 24.dp),
                        )
                    }
                    Button(
                        onClick = { startTests() },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 16.dp).height(50.dp).padding(vertical = 6.dp),
                    ) {
                        Text(getString(R.string.start_test), style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold))
                    }
                    AndroidView(
                        factory = { ctx ->
                            RecyclerView(ctx).apply {
                                layoutManager = LinearLayoutManager(ctx, LinearLayoutManager.VERTICAL, false)
                                clipToPadding = false
                                setPadding(16f.px, 0, 16f.px, 16f.px)
                                adapter = this@ParserTestActivity.adapter
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }

    private fun startTests() {
            if (ExtensionTestSettingsBottomDialog.extensionsToTest.isEmpty()) {
                toast(R.string.no_extensions_selected)
                return
            }
            extensionsToTest.forEach {
                it.cancelJob()
            }
            extensionsToTest.clear()
            adapter.clear()
            when (ExtensionTestSettingsBottomDialog.extensionType) {
                "anime" -> {
                    ExtensionTestSettingsBottomDialog.extensionsToTest.forEach { name ->
                        val extension =
                            AnimeSources.list.find { source -> source.name == name }?.get?.value
                        extension?.let {
                            extensionsToTest.add(
                                ExtensionTestItem(
                                    "anime",
                                    ExtensionTestSettingsBottomDialog.testType,
                                    it,
                                    ExtensionTestSettingsBottomDialog.searchQuery
                                )
                            )
                        }
                    }
                }

                "manga" -> {
                    ExtensionTestSettingsBottomDialog.extensionsToTest.forEach { name ->
                        val extension =
                            MangaSources.list.find { source -> source.name == name }?.get?.value
                        extension?.let {
                            extensionsToTest.add(
                                ExtensionTestItem(
                                    "manga",
                                    ExtensionTestSettingsBottomDialog.testType,
                                    it,
                                    ExtensionTestSettingsBottomDialog.searchQuery
                                )
                            )
                        }
                    }
                }

                "novel" -> {
                    ExtensionTestSettingsBottomDialog.extensionsToTest.forEach { name ->
                        val extension =
                            NovelSources.list.find { source -> source.name == name }?.get?.value
                        extension?.let {
                            extensionsToTest.add(
                                ExtensionTestItem(
                                    "novel",
                                    ExtensionTestSettingsBottomDialog.testType,
                                    it,
                                    ExtensionTestSettingsBottomDialog.searchQuery
                                )
                            )
                        }
                    }
                }
            }
            extensionsToTest.forEach {
                adapter.add(it)
                it.startTest()
            }
    }
}
