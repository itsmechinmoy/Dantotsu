package ani.dantotsu.others.calc

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import ani.dantotsu.MainActivity
import ani.dantotsu.R
import ani.dantotsu.initActivity
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.util.NumberConverter.Companion.toBinary
import ani.dantotsu.util.NumberConverter.Companion.toHex
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class CalcActivity : AppCompatActivity() {
    private lateinit var code: String
    private val stack = CalcStack()
    private var display by mutableStateOf(AnnotatedString("0"))
    private var binary by mutableStateOf("")
    private var hex by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        code = intent.getStringExtra("code") ?: "0"
        val overridePassword: Boolean = PrefManager.getVal(PrefName.OverridePassword, false)

        setContent {
            DantotsuTheme {
                val scope = rememberCoroutineScope()
                val secondary = MaterialTheme.colorScheme.secondary
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text(
                            display, color = MaterialTheme.colorScheme.onBackground,
                            style = TextStyle(fontFamily = PoppinsFamily, fontSize = 48.sp),
                        )
                        Text(binary, color = MaterialTheme.colorScheme.onBackground, style = TextStyle(fontFamily = PoppinsFamily, fontSize = 28.sp))
                        Text(hex, color = MaterialTheme.colorScheme.onBackground, style = TextStyle(fontFamily = PoppinsFamily, fontSize = 28.sp))
                    }
                    Column(Modifier.weight(1f)) {}
                    Column(Modifier.fillMaxWidth().padding(8.dp)) {
                        KeyRow("7", "8", "9", "÷") { press(it, secondary) }
                        KeyRow("4", "5", "6", "×") { press(it, secondary) }
                        KeyRow("1", "2", "3", "−") { press(it, secondary) }
                        KeyRow("0", ".", "⌫", "+") { press(it, secondary) }
                        Row(Modifier.fillMaxWidth()) {
                            Button(
                                onClick = {},
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier.weight(1f).height(64.dp).padding(4.dp).pointerInput(overridePassword) {
                                    detectTapGestures(
                                        onPress = {
                                            val job = if (overridePassword) scope.launch { delay(10000); success() } else null
                                            tryAwaitRelease()
                                            job?.cancel()
                                        },
                                        onTap = { press("C", secondary) },
                                    )
                                },
                            ) { KeyLabel("C") }
                            Button(
                                onClick = { press("=", secondary) },
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier.weight(1f).height(64.dp).padding(4.dp),
                            ) { KeyLabel("=") }
                        }
                    }
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun KeyLabel(text: String) {
        Text(text, style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Medium, fontSize = 20.sp))
    }

    @androidx.compose.runtime.Composable
    private fun KeyRow(a: String, b: String, c: String, d: String, onKey: (String) -> Unit) {
        Row(Modifier.fillMaxWidth()) {
            listOf(a, b, c, d).forEach { key ->
                Button(
                    onClick = { onKey(key) },
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.weight(1f).height(64.dp).padding(4.dp),
                ) { KeyLabel(key) }
            }
        }
    }

    private fun press(key: String, operatorColor: androidx.compose.ui.graphics.Color) {
        when (key) {
            "C" -> {
                stack.clear()
                binary = ""
                hex = ""
                display = AnnotatedString("0")
            }
            "=" -> try {
                val ans = stack.evaluate()
                updateDisplay(operatorColor)
                binary = ans.toBinary()
                hex = ans.toHex()
            } catch (e: Exception) {
                display = AnnotatedString(getString(R.string.error))
            }
            "⌫" -> {
                stack.remove()
                updateDisplay(operatorColor)
            }
            else -> {
                stack.add(
                    when (key) {
                        "÷" -> '/'
                        "×" -> '*'
                        "−" -> '-'
                        else -> key[0]
                    }
                )
                updateDisplay(operatorColor)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (hasPermission) {
            success()
        }
        if (PrefManager.getVal(PrefName.BiometricToken, "").isNotEmpty()) {
            val bioMetricPrompt = BiometricPromptUtils.createBiometricPrompt(this) {
                success()
            }
            val promptInfo = BiometricPromptUtils.createPromptInfo(this)
            bioMetricPrompt.authenticate(promptInfo)
        }
    }

    private fun success() {
        hasPermission = true
        ContextCompat.startActivity(
            this,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK),
            null
        )
    }

    private fun updateDisplay(operatorColor: androidx.compose.ui.graphics.Color) {
        if (stack.getExpression().isEmpty()) {
            display = AnnotatedString("0")
            return
        }
        val expression = stack.getExpression().replace("*", "×").replace("/", "÷")
        val operators = arrayOf('+', '-', '×', '÷')
        display = buildAnnotatedString {
            expression.forEach { char ->
                if (char in operators) withStyle(SpanStyle(color = operatorColor)) { append(char) } else append(char)
            }
        }
        if (expression == code) {
            success()
        }
    }

    companion object {
        var hasPermission = false
    }
}
