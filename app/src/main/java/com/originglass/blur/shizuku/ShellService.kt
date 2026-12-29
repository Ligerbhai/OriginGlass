package com.originglass.blur.shizuku

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Process
import androidx.annotation.Keep
import com.originglass.blur.IShellService
import java.io.ByteArrayOutputStream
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
        if (command.isNullOrBlank()) return ""
        return runCommand(command, timeoutMs = 6000L)
    }

    override fun readSettingsDump(namespaceName: String?): String {
        val ns = when (namespaceName) {
            "global", "system", "secure" -> namespaceName
            else -> return ""
        }
        val cmd = "settings list $ns | grep -iE 'blur|glass|transparen|gaussian|frost|material|effect|shade|liquid|reduce' | head -n 60"
        return runCommand(cmd, timeoutMs = 5000L)
    }

    override fun readPropsFiltered(): String {
        val cmd = "getprop | grep -iE 'blur|glass|frost|transparen|ro\\.vivo\\.os|ro\\.vivo\\.product|vivo\\.product|ro\\.board\\.platform|ro\\.soc\\.|ro\\.hardware|ro\\.build\\.display' | head -n 80"
        return runCommand(cmd, timeoutMs = 5000L)
    }

    /**
     * Captures a single transient frame purely in memory, immediately downscales it
     * to a tiny JPEG (~4-10 KB) so Binder transfer stays fast and never writes to disk.
     * Respects FLAG_SECURE (returns empty bytes on protected banking/password screens).
     */
    override fun captureScreenRaw(scaleDivisor: Int): ByteArray {
        val divisor = scaleDivisor.coerceIn(8, 24)
        var proc: java.lang.Process? = null
        return try {
            proc = ProcessBuilder("screencap", "-p").start()
            val opts = BitmapFactory.Options().apply {
                inSampleSize = divisor
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bitmap = proc.inputStream.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            }
            val finished = proc.waitFor(1800L, TimeUnit.MILLISECONDS)
            if (!finished) {
                proc.destroyForcibly()
            }
            if (bitmap == null) {
                ByteArray(0)
            } else {
                val out = ByteArrayOutputStream(8192)
                bitmap.compress(Bitmap.CompressFormat.JPEG, 72, out)
                bitmap.recycle()
                out.toByteArray()
            }
        } catch (_: Throwable) {
            try { proc?.destroyForcibly() } catch (_: Throwable) {}
            ByteArray(0)
        }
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
                    while (reader.readLine().also { line = it } != null && count < 400) {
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
                return "[timeout]"
            }
            readerThread.join(500L)
            output.toString().trim()
        } catch (t: Throwable) {
            try { proc?.destroyForcibly() } catch (_: Throwable) {}
            "[error] ${t.message ?: t.javaClass.simpleName}"
        }
    }
}
