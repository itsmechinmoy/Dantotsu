package ani.dantotsu.settings

import androidx.compose.runtime.Composable
import ani.dantotsu.R
import ani.dantotsu.ui.components.ComposeBottomSheetFragment

/** Projects this app is related to. */
class ForksDialogFragment : ComposeBottomSheetFragment() {

    @Composable
    override fun Content() {
        PeopleSheet(R.string.forks, forks, loading = false)
    }

    private companion object {
        val forks = listOf(
            Developer(
                "Awery",
                "https://avatars.githubusercontent.com/u/92123190?v=4",
                "MrBoomDeveloper",
                "https://github.com/MrBoomDeveloper/Awery"
            ),
            Developer(
                "Dartotsu",
                "https://avatars.githubusercontent.com/u/99584765?s=48&v=4",
                "aayush262",
                "https://github.com/aayush2622/Dartotsu"
            )
        )
    }
}
