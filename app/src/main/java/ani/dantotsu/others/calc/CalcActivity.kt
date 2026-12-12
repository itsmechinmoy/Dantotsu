package ani.dantotsu.others.calc

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.runtime.Composable
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import android.content.res.Configuration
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
                val operatorColor = MaterialTheme.colorScheme.secondary
                val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
                val screen = Modifier.fillMaxSize().background(colorResource(R.color.bg)).statusBarsPadding().navigationBarsPadding()
                if (landscape) {
                    Row(screen, verticalAlignment = Alignment.CenterVertically) {
                        Displays(Modifier.weight(1f).align(Alignment.Top).padding(top = 16.dp), margin = 16.dp, mainLines = 2)
                        Keypad(overridePassword, operatorColor)
                    }
                } else {
                    Column(screen.padding(top = 64.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                        Displays(Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = 32.dp), margin = 32.dp, mainLines = 1)
                        Box(Modifier.weight(1f))
                        Box(Modifier.padding(bottom = 32.dp)) { Keypad(overridePassword, operatorColor) }
                    }
                }
            }
        }
    }

    /** The old display, binary and hex read-outs: one surfaceVariant block rounded at both ends. */
    @Composable
    private fun Displays(modifier: Modifier, margin: Dp, mainLines: Int) {
        Column(modifier) {
            Readout(display, 48, mainLines, margin, RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
            Box(Modifier.height(2.dp))
            Readout(AnnotatedString(binary), 28, 2, margin, RectangleShape)
            Box(Modifier.height(2.dp))
            Readout(AnnotatedString(hex), 28, 2, margin, RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp))
        }
    }

    @Composable
    private fun Readout(text: AnnotatedString, size: Int, lines: Int, margin: Dp, shape: Shape) {
        BasicText(
            text,
            modifier = Modifier.fillMaxWidth().padding(horizontal = margin).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant),
            style = TextStyle(fontFamily = PoppinsFamily, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End),
            maxLines = lines,
            autoSize = TextAutoSize.StepBased(10.sp, size.sp, 2.sp),
        )
    }

    /** Four 70x64dp keys a row, 16dp apart, then C and a full-width equals key. */
    @Composable
    private fun Keypad(overridePassword: Boolean, operatorColor: Color) {
        val scope = rememberCoroutineScope()
        Column(Modifier.width(328.dp)) {
            listOf(listOf("7", "8", "9", "\u00f7"), listOf("4", "5", "6", "\u00d7"), listOf("1", "2", "3", "\u2212"), listOf("0", ".", "\u232b", "+")).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    row.forEachIndexed { index, key ->
                        Key(key, operator = index == 3, modifier = Modifier.width(70.dp).clickable { press(key, operatorColor) })
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 32.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Key(
                    "C", operator = true,
                    modifier = Modifier.width(70.dp).pointerInput(overridePassword) {
                        detectTapGestures(
                            onPress = {
                                val job = if (overridePassword) scope.launch { delay(10000); success() } else null
                                tryAwaitRelease()
                                job?.cancel()
                            },
                            onTap = { press("C", operatorColor) },
                        )
                    },
                )
                Key("=", operator = true, modifier = Modifier.weight(1f).clickable { press("=", operatorColor) })
            }
        }
    }

    /** A MaterialButton as styled before: 6dp insets, 16dp corners and the label bottom-end. */
    @Composable
    private fun Key(label: String, operator: Boolean, modifier: Modifier) {
        val colors = MaterialTheme.colorScheme
        Box(
            Modifier.height(64.dp).padding(vertical = 6.dp).clip(RoundedCornerShape(16.dp))
                .background(if (operator) colors.primary else colors.surfaceVariant).then(modifier).height(52.dp),
            contentAlignment = Alignment.BottomEnd,
        ) {
            Text(
                label, color = if (operator) colors.onPrimary else colors.onSurfaceVariant,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp),
                modifier = Modifier.padding(end = 24.dp, bottom = 8.dp),
            )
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
