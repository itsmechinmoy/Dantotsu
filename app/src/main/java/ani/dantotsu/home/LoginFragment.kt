package ani.dantotsu.home

import ani.dantotsu.ui.theme.padding
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.documentfile.provider.DocumentFile
import androidx.fragment.app.Fragment
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.settings.saving.internal.PreferenceKeystore
import ani.dantotsu.settings.saving.internal.PreferencePackager
import ani.dantotsu.toast
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import ani.dantotsu.ui.tv.isTelevision
import ani.dantotsu.util.Logger
import ani.dantotsu.util.TextBoxState
import ani.dantotsu.util.customAlertDialog
import ani.dantotsu.util.textBoxView

class LoginFragment : Fragment() {

    private val openDocumentLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                try {
                    val jsonString =
                        requireActivity().contentResolver.openInputStream(uri)?.readBytes()
                            ?: throw Exception("Error reading file")
                    val name =
                        DocumentFile.fromSingleUri(requireActivity(), uri)?.name ?: "settings"
                    //.sani is encrypted, .ani is not
                    if (name.endsWith(".sani")) {
                        passwordAlertDialog { password ->
                            if (password != null) {
                                val salt = jsonString.copyOfRange(0, 16)
                                val encrypted = jsonString.copyOfRange(16, jsonString.size)
                                val decryptedJson = try {
                                    PreferenceKeystore.decryptWithPassword(password, encrypted, salt)
                                } catch (e: Exception) {
                                    toast("Incorrect password")
                                    return@passwordAlertDialog
                                }
                                if (PreferencePackager.unpack(decryptedJson))
                                    restartApp()
                            } else {
                                toast("Password cannot be empty")
                            }
                        }
                    } else if (name.endsWith(".ani")) {
                        val decryptedJson = jsonString.toString(Charsets.UTF_8)
                        if (PreferencePackager.unpack(decryptedJson))
                            restartApp()
                    } else {
                        toast("Invalid file type")
                    }
                } catch (e: Exception) {
                    Logger.log(e)
                    toast("Error importing settings")
                }
            }
        }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { DantotsuTheme { LoginScreen() } }
        }

    private fun login() {
        val activity = requireActivity()
        when (ani.dantotsu.connections.MediaServiceType.current()) {
            ani.dantotsu.connections.MediaServiceType.MAL -> ani.dantotsu.connections.mal.MAL.loginIntent(activity)
            ani.dantotsu.connections.MediaServiceType.MANGABAKA -> ani.dantotsu.connections.mangabaka.MangaBaka.loginIntent(activity)
            ani.dantotsu.connections.MediaServiceType.COMICK -> ani.dantotsu.connections.comick.Comick.loginIntent(activity)
            ani.dantotsu.connections.MediaServiceType.ANILIST -> Anilist.loginIntent(activity)
            ani.dantotsu.connections.MediaServiceType.EXTENSIONS -> activity.startActivity(android.content.Intent(activity, ani.dantotsu.settings.ExtensionsActivity::class.java))
        }
    }

    @Composable
    private fun LoginScreen() {
        if (!LocalContext.current.isTelevision()) {
            LoginColumn(Modifier.fillMaxSize())
            return
        }
        // a TV also offers signing in from a phone, beside the usual buttons
        Row(Modifier.fillMaxSize().padding(horizontal = 58.dp), verticalAlignment = Alignment.CenterVertically) {
            LoginColumn(Modifier.weight(1f).fillMaxHeight())
            TvPhoneSignIn()
        }
    }

    @Composable
    private fun LoginColumn(modifier: Modifier) {
        val icon = when (ani.dantotsu.connections.MediaServiceType.current()) {
            ani.dantotsu.connections.MediaServiceType.MAL -> R.drawable.ic_myanimelist
            ani.dantotsu.connections.MediaServiceType.MANGABAKA -> R.drawable.ic_mangabaka
            ani.dantotsu.connections.MediaServiceType.COMICK -> R.drawable.ic_comick
            ani.dantotsu.connections.MediaServiceType.ANILIST -> R.drawable.ic_anilist
            ani.dantotsu.connections.MediaServiceType.EXTENSIONS -> R.drawable.ic_extension
        }
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(
                stringResource(R.string.app_name), color = MaterialTheme.colorScheme.primary,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Thin, fontSize = 64.sp),
                modifier = Modifier.padding(top = 80.dp),
            )
            Text(
                stringResource(R.string.slogan), textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.width(250.dp),
            )
            Button(
                onClick = { login() },
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                // 64dp including the insets a MaterialButton keeps above and below
                modifier = Modifier.padding(top = 32.dp, bottom = 16.dp).size(width = 156.dp, height = 64.dp).padding(vertical = 6.dp),
            ) {
                Icon(painterResource(icon), null, modifier = Modifier.size(18.dp))
                Text(
                    stringResource(R.string.login), modifier = Modifier.padding(start = 8.dp),
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
                )
            }
            if (ani.dantotsu.connections.MediaServiceType.current() == ani.dantotsu.connections.MediaServiceType.ANILIST) {
                Text(
                    stringResource(R.string.login_token_use), color = MaterialTheme.colorScheme.primary,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp),
                    modifier = Modifier.padding(bottom = 8.dp).clickable { showTokenSheet() }.padding(8.dp),
                )
            }
            Row(Modifier.alpha(0.5f), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(R.drawable.ic_discord), null, tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.padding(MaterialTheme.padding.small).size(48.dp).clickable { openLinkInBrowser(getString(R.string.discord)) }.padding(6.dp),
                )
                Icon(
                    painterResource(R.drawable.ic_github), null, tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.padding(MaterialTheme.padding.small).size(48.dp).clickable { openLinkInBrowser(getString(R.string.github)) }.padding(6.dp),
                )
            }
            Text(
                stringResource(R.string.restore_settings_underline), color = MaterialTheme.colorScheme.outline,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 11.sp),
                modifier = Modifier.padding(8.dp).clickable { openDocumentLauncher.launch(arrayOf("*/*")) },
            )
        }
    }

    private fun showTokenSheet() {
        if (childFragmentManager.findFragmentByTag(TOKEN_SHEET) == null) {
            TokenLoginSheet().show(childFragmentManager, TOKEN_SHEET)
        }
    }

    private fun passwordAlertDialog(callback: (CharArray?) -> Unit) {
        val password = CharArray(16).apply { fill('0') }

        // Inflate the dialog layout
        val box = TextBoxState()
        val dialogView = requireContext().textBoxView(box, "Password", getString(R.string.enter_password_to_decrypt_file))

        requireActivity().customAlertDialog().apply {
            setTitle("Enter Password")
            setCustomView(dialogView)
            setPosButton(R.string.ok) {
                if (box.text.isNotBlank()) {
                    box.text.trim().toCharArray(password)
                    callback(password)
                } else {
                    toast("Password cannot be empty")
                }
            }
            setNegButton(R.string.cancel) {
                password.fill('0')
                callback(null)
            }
        }.show()


    }

    private fun restartApp() {
        val intent = Intent(requireActivity(), requireActivity().javaClass)
        requireActivity().finish()
        startActivity(intent)
    }

    private companion object {
        const val TOKEN_SHEET = "tokenLogin"
    }
}
