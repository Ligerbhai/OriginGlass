package com.originglass.blur.shizuku

import android.os.Process
import androidx.annotation.Keep
import com.originglass.blur.IShellService
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Runs inside Shizuku's privileged shell process (uid 2000, no root required).
 */
@Keep
class ShellService : IShellService.Stub() {

    override fun destroy() {
        exitProcess(0)
    }

    override fun getUid(): Int = Process.myUid()

    override fun exec(command: String?): String {
        if (command.isNullOrBlank()) return "EXIT=0\n"
        return runCommand(command, timeoutMs = 8000L)
    }

    override fun readSettingsDump(namespaceName: String?): String {
        val ns = when (namespaceName) {
            "global", "system", "secure" -> namespaceName
            else -> return ""
        }
        val cmd = "settings list $ns | grep -iE 'blur|glass|glow|realtime|transparen|gaussian|frost|material|effect|shade|liquid|reduce|lock_screen_theme_id_os' | head -n 80"
        return runCommandRaw(cmd, timeoutMs = 6000L)
    }

    override fun readPropsFiltered(): String {
        val cmd = "getprop | grep -iE 'blur|glass|glow|frost|transparen|liquid|ro\\.vivo\\.os|ro\\.vivo\\.product|vivo\\.product|ro\\.board\\.platform|ro\\.soc\\.|ro\\.hardware|ro\\.build\\.display|surfaceflinger.*blur' | head -n 90"
        return runCommandRaw(cmd, timeoutMs = 6000L)
    }

    private fun runCommandRaw(command: String, timeoutMs: Long): String {
        val res = runCommand(command, timeoutMs)
        return res.substringAfter('\n', "")
    }

    private fun runCommand(command: String, timeoutMs: Long): String {
        var proc: java.lang.Process? = null
        return try {
            proc = ProcessBuilder("sh", "-c", command)
                .redirectErrorStream(true)
                .start()
            val output = StringBuilder()
            val reader = BufferedReader(InputStreamReader(proc.inputStream))
            val readerThread = Thread {
                try {
                    var line: String?
                    var count = 0
                    while (reader.readLine().also { line = it } != null && count < 450) {
                        if (output.isNotEmpty()) output.append('\n')
                        output.append(line)
                        count++
                    }
                } catch (_: Throwable) {
                } finally {
                    try { reader.close() } catch (_: Throwable) {}
                }
            }
            readerThread.start()
            val completed = proc.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
            if (!completed) {
                proc.destroyForcibly()
                readerThread.join(300L)
                return "EXIT=-1\n[timeout]"
            }
            readerThread.join(500L)
            val code = proc.exitValue()
            "EXIT=$code\n${output.toString().trim()}"
        } catch (t: Throwable) {
            try { proc?.destroyForcibly() } catch (_: Throwable) {}
            "EXIT=-2\n[error] ${t.message ?: t.javaClass.simpleName}"
        }
    }
}
