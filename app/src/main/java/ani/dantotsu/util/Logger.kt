package ani.dantotsu.util

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.content.FileProvider
import androidx.webkit.WebViewCompat
import ani.dantotsu.App
import ani.dantotsu.BuildConfig
import ani.dantotsu.connections.crashlytics.CrashlyticsInterface
import ani.dantotsu.others.CrashActivity
import ani.dantotsu.parsers.novel.NovelExtensionManager
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.util.Logger.getDeviceAndAppInfo
import eu.kanade.tachiyomi.extension.anime.AnimeExtensionManager
import eu.kanade.tachiyomi.extension.manga.MangaExtensionManager
import eu.kanade.tachiyomi.extension.model.ExtensionLoadError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.Date
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

object Logger {
    var file: File? = null
    private val loggerExecutor = Executors.newSingleThreadExecutor()

    fun init(context: Context) {
        try {
            if (!PrefManager.getVal<Boolean>(PrefName.LogToFile) || file != null) return
            file = File(context.getExternalFilesDir(null), "log.txt")
            if (file?.exists() == true) {
                if (file!!.length() > 1024 * 1024 * 5) { // 5 MB
                    file?.delete()
                    file?.createNewFile()
                }
            } else {
                file?.createNewFile()
            }
            file?.appendText("log started\n")
            file?.appendText(getDeviceAndAppInfo(context))

        } catch (e: Exception) {
            Injekt.get<CrashlyticsInterface>().logException(e)
            file = null
        }
    }

    fun log(message: String) {
        val trace = Thread.currentThread().stackTrace[3]
        loggerExecutor.execute {
            if (file == null) Log.d("Internal Logger", message)
            else {
                val className = trace.className
                val methodName = trace.methodName
                val lineNumber = trace.lineNumber
                file?.appendText("date/time: ${Date()} | $className.$methodName($lineNumber)\n")
                file?.appendText("message: $message\n-\n")
            }
        }
    }

    fun log(level: Int, message: String, tag: String = "Internal Logger") {
        val trace = Thread.currentThread().stackTrace[3]
        loggerExecutor.execute {
            if (file == null) Log.println(level, tag, message)
            else {
                val className = trace.className
                val methodName = trace.methodName
                val lineNumber = trace.lineNumber
                file?.appendText("date/time: ${Date()} | $className.$methodName($lineNumber)\n")
                file?.appendText("message: $message\n-\n")
            }
        }
    }

    fun log(e: Exception) {
        loggerExecutor.execute {
            if (file == null) e.printStackTrace() else {
                file?.appendText("---------------------------Exception---------------------------\n")
                file?.appendText("date/time: ${Date()} |  ${e.message}\n")
                file?.appendText("trace: ${e.stackTraceToString()}\n")
            }
        }
    }

    fun log(e: Throwable) {
        loggerExecutor.execute {
            if (file == null) e.printStackTrace() else {
                file?.appendText("---------------------------Exception---------------------------\n")
                file?.appendText("date/time: ${Date()} |  ${e.message}\n")
                file?.appendText("trace: ${e.stackTraceToString()}\n")
            }
        }
    }

    fun uncaughtException(t: Thread, e: Throwable) {
        loggerExecutor.execute {
            if (file == null) e.printStackTrace() else {
                file?.appendText("---------------------------Uncaught Exception---------------------------\n")
                file?.appendText("thread: ${t.name}\n")
                file?.appendText("date/time: ${Date()} |  ${e.message}\n")
                file?.appendText("trace: ${e.stackTraceToString()}\n")
            }
        }
    }

    fun setFileLoggingEnabled(context: Context, enabled: Boolean) {
        if (enabled) {
            init(context.applicationContext)
        } else {
            clearLog()
        }
    }

    fun flush(timeoutMs: Long = 1500L) {
        val latch = CountDownLatch(1)
        try {
            loggerExecutor.execute { latch.countDown() }
            latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: Throwable) {
        }
    }

    fun shareLog(context: Context) {
        dumpCrashLogs(context)
    }

    fun dumpCrashLogs(context: Context) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val outFile = File(context.cacheDir, "dantotsu_crash_logs.txt")
                val dump = buildDiagnosticReport(context)
                outFile.writeText(dump)
                val uri = FileProvider.getUriForFile(
                    context,
                    "${BuildConfig.APPLICATION_ID}.provider",
                    outFile
                )
                withContext(Dispatchers.Main) {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_SUBJECT, "Dantotsu Debug & Crash Logs")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(shareIntent, "Share crash logs"))
                }
            } catch (e: Throwable) {
                withContext(Dispatchers.Main) {
                    snackString("Failed to export logs: ${e.message}")
                }
            }
        }
    }

    private fun buildDiagnosticReport(context: Context): String = buildString {
        append(getDeviceAndAppInfo(context))
        val problematic = collectProblematicExtensionsReport()
        if (!problematic.isNullOrBlank()) {
            appendLine()
            appendLine(problematic)
            appendLine("--------------------------------")
        }
        val logcat = readLogcat(maxLines = 800)
        if (logcat.isNotBlank()) {
            appendLine()
            appendLine("=== Process Logcat ===")
            appendLine(logcat)
        }
        val persistedLog = file ?: File(context.getExternalFilesDir(null), "log.txt")
        if (persistedLog.exists() && persistedLog.length() > 0L) {
            appendLine()
            appendLine("=== File Log Tail ===")
            val text = runCatching { persistedLog.readText() }.getOrNull().orEmpty()
            val maxTail = 131_072
            appendLine(if (text.length > maxTail) text.takeLast(maxTail) else text)
        }
    }

    private fun collectProblematicExtensionsReport(): String? {
        val failed = buildList {
            runCatching { addAll(Injekt.get<AnimeExtensionManager>().failedExtensionsFlow.value) }
            runCatching { addAll(Injekt.get<MangaExtensionManager>().failedExtensionsFlow.value) }
            runCatching { addAll(Injekt.get<NovelExtensionManager>().failedExtensionsFlow.value) }
        }
        if (failed.isEmpty()) return null
        return buildString {
            appendLine("Problematic extensions (${failed.size}):")
            failed.forEach { err ->
                append(formatExtensionFailure(err))
                appendLine()
            }
        }.trimEnd()
    }

    fun formatExtensionFailure(err: ExtensionLoadError): String = buildString {
        val ver = err.versionName.ifBlank { "?" }
        val lib = err.libVersion?.toString() ?: "?"
        appendLine("- [${err.mediaTypeLabel}] ${err.name} (${err.pkgName} v$ver, lib $lib)")
        appendLine("  Reason: ${err.reason.label} - ${err.message}")
        if (!err.stackTrace.isNullOrBlank()) {
            appendLine("  Stacktrace:")
            append(err.stackTrace.trimEnd().prependIndent("    "))
        }
    }.trimEnd()

    fun clearLog() {
        file?.delete()
        file = null
    }

    fun getDeviceAndAppInfo(context: Context): String {
        val pm = context.packageManager
        val pkgInfo = pm.getPackageInfo(context.packageName, 0)
        val versionName = pkgInfo.versionName
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.versionCode
        }

        return buildString {
            append("Date/time: ${Date()}\n")
            append("Device: ${Build.MODEL}\n")
            append("OS version: ${Build.VERSION.RELEASE}\n")
            append("App version: $versionName\n")
            append("App version code: $versionCode\n")
            append("SDK version: ${Build.VERSION.SDK_INT}\n")
            append("Manufacturer: ${Build.MANUFACTURER}\n")
            append("Brand: ${Build.BRAND}\n")
            append("Product: ${Build.PRODUCT}\n")
            append("Device: ${Build.DEVICE}\n")
            append("Hardware: ${Build.HARDWARE}\n")
            append("Host: ${Build.HOST}\n")
            append("ID: ${Build.ID}\n")
            append("Type: ${Build.TYPE}\n")
            append("User: ${Build.USER}\n")
            append("Tags: ${Build.TAGS}\n")
            append("Time: ${Build.TIME}\n")
            append("Radio: ${Build.getRadioVersion()}\n")
            append("Bootloader: ${Build.BOOTLOADER}\n")
            append("Board: ${Build.BOARD}\n")
            append("Fingerprint: ${Build.FINGERPRINT}\n")
            append("Supported ABIs: ${Build.SUPPORTED_ABIS.joinToString()}\n")
            append("Supported 32 bit ABIs: ${Build.SUPPORTED_32_BIT_ABIS.joinToString()}\n")
            append("Supported 64 bit ABIs: ${Build.SUPPORTED_64_BIT_ABIS.joinToString()}\n")
            append("Is emulator: ${Build.FINGERPRINT.contains("generic")}\n")
            val webViewPkg = runCatching { WebViewCompat.getCurrentWebViewPackage(context) }.getOrNull()
            if (webViewPkg != null) {
                append("WebView: ${webViewPkg.packageName} ${webViewPkg.versionName}\n")
            }
            append("--------------------------------\n")
        }
    }

    /**
     * Reads recent logcat output for the current process.
     * Capped at [maxLines] to avoid blowing past the Intent size limit.
     */
    fun readLogcat(maxLines: Int = 500): String {
        return try {
            val pid = android.os.Process.myPid()
            // -d  → dump and exit (non-blocking)
            // --pid → only lines from our process (API 24+, falls back gracefully on older)
            val process = Runtime.getRuntime().exec(
                arrayOf("logcat", "-d", "--pid=$pid", "-v", "time")
            )
            val reader = BufferedReader(InputStreamReader(process.inputStream))
            val lines = reader.readLines()
            reader.close()
            process.destroy()
            // Keep the tail so we get the lines closest to the crash
            lines.takeLast(maxLines).joinToString("\n")
        } catch (e: Exception) {
            "Failed to read logcat: ${e.message}"
        }
    }
}

class FinalExceptionHandler : Thread.UncaughtExceptionHandler {
    private val defaultUEH = Thread.getDefaultUncaughtExceptionHandler()
    private val MAX_STACK_TRACE_SIZE = 131071 //128 KB - 1

    override fun uncaughtException(t: Thread, e: Throwable) {
        val stackTraceString = Log.getStackTraceString(e)
        Injekt.get<CrashlyticsInterface>().logException(e)

        if (App.instance?.applicationContext != null) {
            App.instance?.applicationContext?.let { ctx ->
                val lastLoadedActivity = App.instance?.mFTActivityLifecycleCallbacks?.lastActivity

                // --- crash report (same as before) ---
                val report = StringBuilder()
                report.append(getDeviceAndAppInfo(ctx))
                report.append("Thread: ${t.name}\n")
                report.append("Activity: ${lastLoadedActivity}\n")
                report.append("Exception: ${e.message}\n")
                report.append("Stack trace:\n")
                report.append(stackTraceString)
                val reportString = report.toString()
                Logger.uncaughtException(t, Error(reportString))
                Logger.flush()

                // --- logcat snapshot taken at crash time ---
                val logcatString = Logger.readLogcat()

                val intent = Intent(ctx, CrashActivity::class.java)

                val trimmedReport = if (reportString.length > MAX_STACK_TRACE_SIZE)
                    reportString.substring(0, MAX_STACK_TRACE_SIZE)
                else reportString

                // Logcat gets its own size budget so it never crowds out the stack trace
                val trimmedLogcat = if (logcatString.length > MAX_STACK_TRACE_SIZE)
                    logcatString.substring(logcatString.length - MAX_STACK_TRACE_SIZE)
                else logcatString

                intent.putExtra("stackTrace", trimmedReport)
                intent.putExtra("logcat", trimmedLogcat)
                intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                ctx.startActivity(intent)
            }
        } else {
            Logger.log("App context is null")
            Logger.uncaughtException(t, e)
            Logger.flush()
        }

        defaultUEH?.uncaughtException(t, e)
        android.os.Process.killProcess(android.os.Process.myPid())
        exitProcess(10)
    }
}