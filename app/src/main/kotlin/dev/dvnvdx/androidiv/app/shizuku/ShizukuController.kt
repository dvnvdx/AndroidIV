package dev.dvnvdx.androidiv.app.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import dev.dvnvdx.androidiv.app.BuildConfig
import dev.dvnvdx.androidiv.ipc.IPrivilegedFileService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import rikka.shizuku.Shizuku

sealed interface ShizukuState {
    data object Checking : ShizukuState
    data object NotAvailable : ShizukuState
    data object Unsupported : ShizukuState
    data object PermissionRequired : ShizukuState
    data object StartingService : ShizukuState

    data class Ready(val uid: Int) : ShizukuState

    data class Failed(val message: String) : ShizukuState
}

/**
 * Owns the Shizuku permission and the privileged user service connection. The service runs as
 * shell/root, which is what lets AndroidIV read and write paths such as `Android/data`.
 */
class ShizukuController(private val context: Context) {
    private val _state = MutableStateFlow<ShizukuState>(ShizukuState.Checking)
    val state: StateFlow<ShizukuState> = _state.asStateFlow()

    @Volatile
    var service: IPrivilegedFileService? = null
        private set

    private var binding = false
    private val requestCode = 42137

    private val permissionListener =
        Shizuku.OnRequestPermissionResultListener { code, _ ->
            if (code == requestCode) refresh()
        }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener { refresh() }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        service = null
        binding = false
        refresh()
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            binding = false
            if (binder == null) {
                _state.value = ShizukuState.Failed("Shizuku returned an empty service binder.")
                return
            }
            service = IPrivilegedFileService.Stub.asInterface(binder)
            val uid = runCatching { Shizuku.getUid() }.getOrDefault(-1)
            _state.value = ShizukuState.Ready(uid)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            binding = false
            refresh()
        }
    }

    init {
        runCatching {
            Shizuku.addRequestPermissionResultListener(permissionListener)
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
        }
        refresh()
    }

    private fun args(): Shizuku.UserServiceArgs =
        Shizuku.UserServiceArgs(
            ComponentName(context.packageName, PrivilegedFileService::class.java.name),
        )
            .processNameSuffix("privileged")
            .tag("androidiv-privileged")
            .daemon(false)
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)

    fun refresh() {
        if (service != null) {
            _state.value = ShizukuState.Ready(runCatching { Shizuku.getUid() }.getOrDefault(-1))
            return
        }

        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!binderAlive) {
            binding = false
            _state.value = ShizukuState.NotAvailable
            return
        }
        if (runCatching { Shizuku.isPreV11() }.getOrDefault(true)) {
            _state.value = ShizukuState.Unsupported
            return
        }

        val granted = runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        if (!granted) {
            _state.value = ShizukuState.PermissionRequired
            return
        }

        if (binding) {
            _state.value = ShizukuState.StartingService
            return
        }
        bind()
    }

    fun requestPermission(): Boolean = try {
        if (Shizuku.pingBinder() &&
            !Shizuku.isPreV11() &&
            Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED
        ) {
            Shizuku.requestPermission(requestCode)
            true
        } else {
            refresh()
            false
        }
    } catch (t: Throwable) {
        _state.value = ShizukuState.Failed(t.message ?: "Shizuku permission request failed.")
        false
    }

    private fun bind() {
        binding = true
        _state.value = ShizukuState.StartingService
        try {
            Shizuku.bindUserService(args(), connection)
        } catch (t: Throwable) {
            binding = false
            _state.value = ShizukuState.Failed(
                t.message ?: "Could not start the Shizuku privileged service.",
            )
        }
    }

    fun shutdown() {
        runCatching { Shizuku.unbindUserService(args(), connection, true) }
        runCatching {
            Shizuku.removeRequestPermissionResultListener(permissionListener)
            Shizuku.removeBinderReceivedListener(binderReceivedListener)
            Shizuku.removeBinderDeadListener(binderDeadListener)
        }
        service = null
    }
}
