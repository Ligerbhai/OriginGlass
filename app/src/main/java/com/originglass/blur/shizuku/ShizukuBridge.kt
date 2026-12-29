package com.originglass.blur.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.originglass.blur.BuildConfig
import com.originglass.blur.IShellService
import com.originglass.blur.glass.StackBlur
import rikka.shizuku.Shizuku
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors

object ShizukuBridge {
    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    const val REQUEST_CODE = 4701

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
        val binderAlive = try {
            Shizuku.pingBinder()
        } catch (_: Throwable) {
            false
        }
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

    fun exec(command: String, callback: ((String) -> Unit)? = null) {
        executor.execute {
            val svc = shellService
            val result = if (svc != null && svc.asBinder().pingBinder()) {
                try {
                    svc.exec(command) ?: ""
                } catch (t: Throwable) {
                    "[error] ${t.message}"
                }
            } else {
                "[shizuku-not-ready]"
            }
            if (callback != null) {
                mainHandler.post { callback(result) }
            }
        }
    }

    fun execBlocking(command: String): String {
        val svc = shellService ?: return "[shizuku-not-ready]"
        return try {
            if (!svc.asBinder().pingBinder()) "[shizuku-not-ready]" else (svc.exec(command) ?: "")
        } catch (t: Throwable) {
            "[error] ${t.message}"
        }
    }

    fun readSetting(namespace: String, key: String, callback: (String?) -> Unit) {
        exec("settings get $namespace $key") { raw ->
            val clean = raw.trim()
            val value = if (clean.isEmpty() || clean == "null" || clean.startsWith("[")) null else clean
            callback(value)
        }
    }

    fun putSetting(namespace: String, key: String, value: String, callback: ((Boolean, String) -> Unit)? = null) {
        exec("settings put $namespace $key $value") { raw ->
            val ok = !raw.startsWith("[error]") && !raw.startsWith("[timeout]") && !raw.startsWith("[shizuku-not-ready]")
            callback?.invoke(ok, raw)
        }
    }

    fun deleteSetting(namespace: String, key: String, callback: ((Boolean, String) -> Unit)? = null) {
        exec("settings delete $namespace $key") { raw ->
            val ok = !raw.startsWith("[error]") && !raw.startsWith("[timeout]") && !raw.startsWith("[shizuku-not-ready]")
            callback?.invoke(ok, raw)
        }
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
                sb.appendLine("== Props ==")
                val props = svc.readPropsFiltered()
                sb.appendLine(if (props.isBlank()) "(no matching props)" else props)
                for (ns in listOf("global", "system", "secure")) {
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

    /**
     * Captures a single transient frame in RAM via Shizuku and applies fast StackBlur.
     * Used as fallback on budget OriginOS 6 phones where SurfaceFlinger blocks FLAG_BLUR_BEHIND.
     */
    fun captureBlurredBackdrop(blurRadius: Int, callback: (Bitmap?) -> Unit) {
        executor.execute {
            val svc = shellService
            if (svc == null || !svc.asBinder().pingBinder()) {
                mainHandler.post { callback(null) }
                return@execute
            }
            val bmp = try {
                val bytes = svc.captureScreenRaw(14)
                if (bytes == null || bytes.isEmpty()) {
                    null
                } else {
                    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    if (decoded == null) {
                        null
                    } else {
                        val mutable = decoded.copy(Bitmap.Config.ARGB_8888, true)
                        decoded.recycle()
                        val effectiveRadius = (blurRadius.coerceIn(4, 30))
                        StackBlur.blurInPlace(mutable, effectiveRadius)
                        mutable
                    }
                }
            } catch (_: Throwable) {
                null
            }
            mainHandler.post { callback(bmp) }
        }
    }

    fun isReady(): Boolean = status == Status.READY && shellService?.asBinder()?.pingBinder() == true
}
