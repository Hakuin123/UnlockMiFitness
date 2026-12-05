package dev.hk256.unlockmifitness.ui

import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import dev.hk256.unlockmifitness.common.PrefsContract
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface FrameworkConnectionState {
    /** 启动初期等待 Xposed 框架异步 Binder 回调，避免界面瞬间闪烁「未激活」 */
    data object Checking : FrameworkConnectionState

    data object Disconnected : FrameworkConnectionState

    data class Connected(
        val frameworkName: String,
        val frameworkVersion: String,
        val apiVersion: Int,
        val remotePrefs: SharedPreferences?
    ) : FrameworkConnectionState
}

/**
 * 进程级单例维护与 Xposed 框架管理端的 Binder 连接，
 * 避免 Activity 重建（如深浅色切换或旋转屏幕）时重复注册监听器。
 */
object ModuleServiceRepository {
    private const val CHECK_TIMEOUT_MS = 800L

    private val mainHandler = Handler(Looper.getMainLooper())
    private val _connectionState = MutableStateFlow<FrameworkConnectionState>(
        FrameworkConnectionState.Checking
    )
    val connectionState: StateFlow<FrameworkConnectionState> = _connectionState.asStateFlow()

    private val timeoutRunnable = Runnable {
        if (_connectionState.value is FrameworkConnectionState.Checking) {
            _connectionState.value = FrameworkConnectionState.Disconnected
        }
    }

    init {
        mainHandler.postDelayed(timeoutRunnable, CHECK_TIMEOUT_MS)

        XposedServiceHelper.registerListener(object : XposedServiceHelper.OnServiceListener {
            override fun onServiceBind(service: XposedService) {
                mainHandler.removeCallbacks(timeoutRunnable)

                val prefs = runCatching {
                    if ((service.frameworkProperties and XposedService.PROP_CAP_REMOTE) != 0L) {
                        service.getRemotePreferences(PrefsContract.PREFS_GROUP)
                    } else {
                        null
                    }
                }.getOrNull()

                // 首次连接时写入默认键值，使管理器侧远程配置目录立即生成完整快照
                if (prefs != null && !prefs.contains(PrefsContract.KEY_MASTER_ENABLE)) {
                    val editor = prefs.edit().putBoolean(PrefsContract.KEY_MASTER_ENABLE, true)
                    for (spec in PrefsContract.FEATURE_SPECS) {
                        if (!prefs.contains(spec.key)) {
                            editor.putBoolean(spec.key, spec.defaultValue)
                        }
                    }
                    editor.apply()
                }

                _connectionState.value = FrameworkConnectionState.Connected(
                    frameworkName = service.frameworkName,
                    frameworkVersion = service.frameworkVersion,
                    apiVersion = service.apiVersion,
                    remotePrefs = prefs
                )
            }

            override fun onServiceDied(service: XposedService) {
                mainHandler.removeCallbacks(timeoutRunnable)
                _connectionState.value = FrameworkConnectionState.Disconnected
            }
        })
    }
}
