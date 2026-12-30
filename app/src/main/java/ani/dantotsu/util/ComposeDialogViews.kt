package ani.dantotsu.util

import android.content.Context
import android.content.ContextWrapper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily

/** The text a [textBoxView] edits; read it from the dialog's button callbacks. */
class TextBoxState(initial: String = "") {
    var text by mutableStateOf(initial)
}

private tailrec fun Context.findComponentActivity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.findComponentActivity()
    else -> null
}

/**
 * A Compose view for use as a plain AlertDialog's custom view (which has no lifecycle owner of its
 * own, so the host activity's owners are attached to the view directly).
 */
fun Context.composeDialogView(content: @androidx.compose.runtime.Composable () -> Unit): View {
    val host = findComponentActivity()
    return ComposeView(this).apply {
        host?.let {
            setViewTreeLifecycleOwner(it)
            setViewTreeSavedStateRegistryOwner(it)
        }
        setContent { DantotsuTheme { content() } }
    }
}

/** The plain EditText look: no box, just the line under the text. */
@androidx.compose.runtime.Composable
fun underlineFieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = Color.Transparent,
    unfocusedContainerColor = Color.Transparent,
    disabledContainerColor = Color.Transparent,
)

/** A single text box dialog body: optional explanatory subtitle plus an underlined field. */
fun Context.textBoxView(
    state: TextBoxState,
    hint: String,
    subtitle: String? = null,
    singleLine: Boolean = false,
    password: Boolean = false,
    numberMaxLength: Int? = null,
    autoFocus: Boolean = false,
    onDone: (() -> Unit)? = null,
): View = composeDialogView {
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    if (autoFocus) {
        LaunchedEffect(Unit) {
            focusRequester.requestFocus()
            keyboardController?.show()
        }
    }
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        if (subtitle != null) {
            Text(
                subtitle,
                color = MaterialTheme.colorScheme.onSurface,
                style = TextStyle(fontFamily = PoppinsFamily, fontSize = 18.sp),
            )
        }
        // a TextInputEditText with no TextInputLayout: an underlined EditText showing its hint
        TextField(
            value = state.text,
            onValueChange = { v ->
                if (numberMaxLength == null || (v.length <= numberMaxLength && v.all { it.isDigit() })) state.text = v
            },
            placeholder = { Text(hint) },
            colors = underlineFieldColors(),
            singleLine = singleLine,
            visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                imeAction = ImeAction.Done,
                keyboardType = if (numberMaxLength != null) androidx.compose.ui.text.input.KeyboardType.Number else androidx.compose.ui.text.input.KeyboardType.Text,
            ),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { onDone?.invoke() }),
            // dialog_edittext (the number box) had no margin; dialog_user_agent kept 8dp above its box
            modifier = Modifier.fillMaxWidth().padding(top = if (numberMaxLength != null) 0.dp else 8.dp)
                .then(if (autoFocus) Modifier.focusRequester(focusRequester) else Modifier),
        )
    }
}
