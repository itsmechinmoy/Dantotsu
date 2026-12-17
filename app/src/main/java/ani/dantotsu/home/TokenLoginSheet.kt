package ani.dantotsu.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.AnilistTokenLogin
import ani.dantotsu.snackString
import ani.dantotsu.startMainActivity
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.theme.PoppinsFamily
import ani.dantotsu.ui.tv.rememberTvEditState
import ani.dantotsu.ui.tv.tvClickToEdit
import kotlinx.coroutines.launch

/**
 * Signing in to AniList by pasting a token: for TVs and other devices whose browser can't send
 * AniList's answer back to Dantotsu. The token is checked with AniList before it is saved.
 */
class TokenLoginSheet : ComposeBottomSheetFragment() {

    @Composable
    override fun Content() {
        var input by rememberSaveable { mutableStateOf("") }
        var checking by rememberSaveable { mutableStateOf(false) }
        // the message under the field, or 0 when there is none
        var error by rememberSaveable { mutableIntStateOf(0) }
        val scope = rememberCoroutineScope()
        val editState = rememberTvEditState()
        val submit: () -> Unit = {
            val token = AnilistTokenLogin.parse(input)
            if (token == null) {
                error = if (AnilistTokenLogin.isCutOff(input)) R.string.login_token_cut else R.string.login_token_invalid
            } else if (!checking) {
                checking = true
                scope.launch {
                    val name = AnilistTokenLogin.viewerName(token)
                    checking = false
                    error = if (name == null) R.string.login_token_invalid else 0
                    if (name != null) signIn(token, name)
                }
            }
        }
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.login_token_title), style = bold(18), color = MaterialTheme.colorScheme.onSurface)
            Text(stringResource(R.string.login_token_steps), color = MaterialTheme.colorScheme.onSurfaceVariant)
            SelectionContainer {
                Text(AnilistTokenLogin.AUTHORIZE_URL, style = bold(13), color = MaterialTheme.colorScheme.primary)
            }
            OutlinedButton(onClick = { Anilist.loginIntent(requireContext()) }, shape = RoundedCornerShape(50)) {
                Text(stringResource(R.string.login_token_open), style = bold(14))
            }
            OutlinedTextField(
                value = input,
                onValueChange = { input = it; error = 0 },
                readOnly = editState.readOnly,
                singleLine = true,
                label = { Text(stringResource(R.string.login_token_hint)) },
                isError = error != 0,
                supportingText = if (error != 0) {
                    { Text(stringResource(error)) }
                } else null,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().tvClickToEdit(editState),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Button(onClick = submit, enabled = !checking && input.isNotBlank(), shape = RoundedCornerShape(50)) {
                    Text(
                        stringResource(if (checking) R.string.login_token_checking else R.string.login_token_sign_in),
                        style = bold(14),
                    )
                }
            }
        }
    }

    // Saved like the browser sign-in in connections/anilist/Login, then the app starts again signed in.
    private fun signIn(token: String, name: String) {
        val activity = activity ?: return
        Anilist.saveToken(token)
        snackString(getString(R.string.login_token_welcome, name))
        dismissAllowingStateLoss()
        startMainActivity(activity)
    }

    private fun bold(size: Int) = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = size.sp)
}
