package com.originglass.blur.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.originglass.blur.BuildConfig
import com.originglass.blur.IShellService
import rikka.shizuku.Shizuku
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors

data class ShellResult(
    val exitCode: Int,
    val output: String
) {
    val isSuccess: Boolean get() = exitCode == 0
}

object ShizukuBridge {
    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    const val REQUEST_CODE = 4702

    enum class Status {
        NOT_INSTALLED,
        NOT_RUNNING,
        NEEDS_PERMISSION,
        BINDING,
        READY
    }

    private lateinit var appContext: Context
    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val listeners = CopyOnWriteArraySet<(Status) -> Unit>()

    @Volatile
    private var shellService: IShellService? = null

    @Volatile
    private var boundUid: Int = -1

    @Volatile
    private var bindingInProgress = false

    @Volatile
    var status: Status = Status.NOT_INSTALLED
        private set

    private val userServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(appContext.packageName, ShellService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("originglass_shell")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            bindingInProgress = false
            if (service != null && service.pingBinder()) {
                val iface = IShellService.Stub.asInterface(service)
                shellService = iface
                executor.execute {
                    boundUid = try { iface.uid } catch (_: Throwable) { -1 }
                    updateStatus(Status.READY)
                }
            } else {
                shellService = null
                updateStatus(computeStatus())
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            bindingInProgress = false
            shellService = null
            boundUid = -1
            updateStatus(computeStatus())
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshStatus(autoBind = true)
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        shellService = null
        boundUid = -1
        bindingInProgress = false
        refreshStatus(autoBind = false)
    }

    private val permissionListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == REQUEST_CODE) {
            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                bindServiceIfNeeded()
            } else {
                updateStatus(Status.NEEDS_PERMISSION)
            }
        }
    }

    fun init(context: Context) {
        if (::appContext.isInitialized) return
        appContext = context.applicationContext
        try {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionListener)
        } catch (_: Throwable) {
        }
        refreshStatus(autoBind = true)
    }

    fun addListener(listener: (Status) -> Unit) {
        listeners.add(listener)
        listener(status)
    }

    fun removeListener(listener: (Status) -> Unit) {
        listeners.remove(listener)
    }

    fun getBoundUid(): Int = boundUid

    fun isShizukuInstalled(): Boolean {
        return try {
            appContext.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun refreshStatus(autoBind: Boolean = true) {
        val next = computeStatus()
        updateStatus(next)
        if (autoBind && next == Status.BINDING) {
            bindServiceIfNeeded()
        }
    }

    private fun computeStatus(): Status {
        val binderAlive = try { Shizuku.pingBinder() } catch (_: Throwable) { false }
        if (!binderAlive) {
            return if (isShizukuInstalled()) Status.NOT_RUNNING else Status.NOT_INSTALLED
        }
        val granted = try {
            !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) {
            false
        }
        if (!granted) return Status.NEEDS_PERMISSION
        if (shellService != null && shellService!!.asBinder().pingBinder()) {
            return Status.READY
        }
        return Status.BINDING
    }

    fun requestPermission() {
        try {
            if (!Shizuku.pingBinder()) {
                refreshStatus(autoBind = false)
                return
            }
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                bindServiceIfNeeded()
                return
            }
            Shizuku.requestPermission(REQUEST_CODE)
        } catch (_: Throwable) {
            refreshStatus(autoBind = false)
        }
    }

    fun bindServiceIfNeeded() {
        if (bindingInProgress) return
        val alive = try { Shizuku.pingBinder() } catch (_: Throwable) { false }
        if (!alive) {
            updateStatus(if (isShizukuInstalled()) Status.NOT_RUNNING else Status.NOT_INSTALLED)
            return
        }
        val granted = try {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) {
            false
        }
        if (!granted) {
            updateStatus(Status.NEEDS_PERMISSION)
            return
        }
        if (shellService != null && shellService!!.asBinder().pingBinder()) {
            updateStatus(Status.READY)
            return
        }
        bindingInProgress = true
        updateStatus(Status.BINDING)
        try {
            Shizuku.bindUserService(userServiceArgs, serviceConnection)
        } catch (_: Throwable) {
            bindingInProgress = false
            updateStatus(computeStatus())
        }
    }

    private fun updateStatus(next: Status) {
        status = next
        mainHandler.post {
            listeners.forEach { it(next) }
        }
    }

    fun isReady(): Boolean = status == Status.READY && shellService?.asBinder()?.pingBinder() == true

    private fun parseRaw(raw: String): ShellResult {
        if (!raw.startsWith("EXIT=")) return ShellResult(-3, raw)
        val nl = raw.indexOf('\n')
        val codeStr = if (nl == -1) raw.removePrefix("EXIT=") else raw.substring(5, nl)
        val body = if (nl == -1) "" else raw.substring(nl + 1).trim()
        return ShellResult(codeStr.trim().toIntOrNull() ?: -3, body)
    }

    fun exec(command: String, callback: ((ShellResult) -> Unit)? = null) {
        executor.execute {
            val res = execBlocking(command)
            if (callback != null) {
                mainHandler.post { callback(res) }
            }
        }
    }

    fun execBlocking(command: String): ShellResult {
        val svc = shellService ?: return ShellResult(-10, "Shizuku not ready")
        return try {
            if (!svc.asBinder().pingBinder()) {
                ShellResult(-10, "Shizuku binder disconnected")
            } else {
                parseRaw(svc.exec(command) ?: "")
            }
        } catch (t: Throwable) {
            ShellResult(-11, t.message ?: t.javaClass.simpleName)
        }
    }

    /**
     * Reads a setting via `settings get`, falling back to `content query` for OEM keys
     * that OriginOS hides from `settings get`.
     */
    fun readSettingBlocking(namespace: String, key: String): String? {
        val res = execBlocking("settings get $namespace $key")
        val clean = res.output.trim()
        if (res.isSuccess && clean.isNotEmpty() && clean != "null") {
            return clean
        }
        val queryRes = execBlocking("content query --uri content://settings/$namespace --where \"name='$key'\"")
        if (queryRes.isSuccess && queryRes.output.contains("value=")) {
            val match = Regex("value=([^,\\n]+)").find(queryRes.output)
            val valStr = match?.groupValues?.getOrNull(1)?.trim()
            if (!valStr.isNullOrEmpty() && valStr != "null" && valStr != "NULL") {
                return valStr
            }
        }
        return null
    }

    fun readSetting(namespace: String, key: String, callback: (String?) -> Unit) {
        executor.execute {
            val v = readSettingBlocking(namespace, key)
            mainHandler.post { callback(v) }
        }
    }

    /**
     * Writes a setting using `content insert` (with exact typed binding) for OriginOS compatibility,
     * falling back to `settings put` if needed, and notifies observers when possible.
     */
    fun writeSettingBlocking(namespace: String, key: String, value: String, bindType: String = "s"): ShellResult {
        val safeVal = value.replace("'", "'\\''")
        val contentCmd = "content insert --uri content://settings/$namespace --bind name:s:$key --bind value:$bindType:'$safeVal'"
        val r1 = execBlocking(contentCmd)
        if (r1.isSuccess) {
            // Poke observer safely without failing if settings put rejects OEM key.
            execBlocking("settings put $namespace $key '$safeVal'")
            return r1
        }
        return execBlocking("settings put $namespace $key '$safeVal'")
    }

    fun deleteSettingBlocking(namespace: String, key: String): ShellResult {
        val r1 = execBlocking("settings delete $namespace $key")
        if (r1.isSuccess) return r1
        return execBlocking("content delete --uri content://settings/$namespace --where \"name='$key'\"")
    }

    fun scanDeviceBlurKeys(callback: (String) -> Unit) {
        executor.execute {
            val svc = shellService
            if (svc == null || !svc.asBinder().pingBinder()) {
                mainHandler.post { callback("Shizuku is not connected.") }
                return@execute
            }
            val sb = StringBuilder()
            try {
                sb.appendLine("== Active Target Keys ==")
                for ((ns, key) in listOf(
                    "system" to "realtime_blur_state",
                    "secure" to "launcher_widget_support_blur",
                    "global" to "disable_window_blurs",
                    "global" to "accessibility_reduce_transparency"
                )) {
                    sb.appendLine("$ns.$key = ${readSettingBlocking(ns, key) ?: "(absent)"}")
                }
                sb.appendLine()
                sb.appendLine("== Props ==")
                val props = svc.readPropsFiltered()
                sb.appendLine(if (props.isBlank()) "(no matching props)" else props)
                for (ns in listOf("system", "secure", "global")) {
                    sb.appendLine()
                    sb.appendLine("== settings $ns ==")
                    val dump = svc.readSettingsDump(ns)
                    sb.appendLine(if (dump.isBlank()) "(no matching keys)" else dump)
                }
            } catch (t: Throwable) {
                sb.appendLine("Scan failed: ${t.message}")
            }
            val result = sb.toString().trim()
            mainHandler.post { callback(result) }
        }
    }

    fun runAsync(work: () -> Unit) {
        executor.execute(work)
    }

    fun postMain(work: () -> Unit) {
        mainHandler.post(work)
    }
}
