package ani.dantotsu.ui.components

import android.app.Activity
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog as ComposeAlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.settings.saving.internal.PreferencePackager
import ani.dantotsu.util.composeDialogView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class BackupProgressState(
    val processed: Int = 0,
    val total: Int = 0,
    val stage: String = "",
)

@Composable
fun BackupProgressContent(state: BackupProgressState) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (state.stage.isNotBlank()) {
            Text(
                text = state.stage,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (state.total > 0) {
            val fraction = (state.processed.toFloat() / state.total.toFloat()).coerceIn(0f, 1f)
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "${state.processed} / ${state.total}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "${(fraction * 100f).toInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun BackupProgressAlert(
    title: String,
    state: BackupProgressState,
) {
    ComposeAlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        title = { Text(text = title) },
        text = { BackupProgressContent(state = state) },
        confirmButton = {},
    )
}

fun Activity.showBackupProgressDialog(
    title: String,
    state: State<BackupProgressState>,
): AlertDialog {
    val view = composeDialogView { BackupProgressContent(state = state.value) }
    val dialog = AlertDialog.Builder(this, ani.dantotsu.R.style.MyPopup)
        .setTitle(title)
        .setView(view)
        .setCancelable(false)
        .create()
    dialog.setCanceledOnTouchOutside(false)
    dialog.show()
    return dialog
}

fun AppCompatActivity.restoreUnpackedJsonWithProgress(
    title: String,
    decryptedJson: String,
    onSuccess: () -> Unit,
) {
    val progress = mutableStateOf(BackupProgressState(stage = "Restoring backup..."))
    val dialog = showBackupProgressDialog(title, progress)
    lifecycleScope.launch {
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                PreferencePackager.unpack(decryptedJson) { done, total, stage ->
                    runOnUiThread { progress.value = BackupProgressState(done, total, stage) }
                }
            }.getOrDefault(false)
        }
        if (!isFinishing && !isDestroyed && dialog.isShowing) {
            dialog.dismiss()
        }
        if (ok) onSuccess()
    }
}
