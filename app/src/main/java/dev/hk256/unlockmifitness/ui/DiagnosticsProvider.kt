package dev.hk256.unlockmifitness.ui

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import dev.hk256.unlockmifitness.common.DiagnosticsContract
import dev.hk256.unlockmifitness.common.PrefsContract
import dev.hk256.unlockmifitness.common.WearableDiagnosticsSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 模块本地持久化与内存态管理：保存宿主进程通过 ContentProvider 上报的最近一次设备能力诊断快照。
 */
internal object DiagnosticsStore {
    private const val PREFS_NAME = "wearable_diagnostics_cache"
    private const val KEY_LAST_SNAPSHOT_JSON = "last_snapshot_json"

    private val _snapshot = MutableStateFlow<WearableDiagnosticsSnapshot?>(null)
    val snapshot: StateFlow<WearableDiagnosticsSnapshot?> = _snapshot.asStateFlow()

    @Volatile
    private var loadedFromDisk = false

    fun ensureLoaded(context: Context) {
        if (loadedFromDisk) return
        synchronized(this) {
            if (loadedFromDisk) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_LAST_SNAPSHOT_JSON, null)
            if (!raw.isNullOrBlank()) {
                _snapshot.value = WearableDiagnosticsSnapshot.fromJson(raw)
            }
            loadedFromDisk = true
        }
    }

    fun reloadFromDisk(context: Context) {
        synchronized(this) {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_LAST_SNAPSHOT_JSON, null)
            _snapshot.value = raw?.let { WearableDiagnosticsSnapshot.fromJson(it) }
            loadedFromDisk = true
        }
    }

    fun saveSnapshot(context: Context, rawJson: String, parsed: WearableDiagnosticsSnapshot) {
        synchronized(this) {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LAST_SNAPSHOT_JSON, rawJson)
                .apply()
            _snapshot.value = parsed
            loadedFromDisk = true
        }
    }

    /**
     * 向正在运行的小米运动健康进程发送显式包名广播，请求立即重新采集并上报一次快照。
     */
    fun requestHostRefresh(context: Context) {
        try {
            val intent = Intent(DiagnosticsContract.ACTION_REQUEST_REFRESH).apply {
                setPackage(PrefsContract.TARGET_PACKAGE)
            }
            val appCtx = context.applicationContext
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val options = android.app.BroadcastOptions.makeBasic()
                    .setShareIdentityEnabled(true)
                    .toBundle()
                appCtx.sendBroadcast(intent, null, options)
            } else {
                appCtx.sendBroadcast(intent)
            }
        } catch (_: Throwable) {
            // 宿主未安装或不可达时静默忽略
        }
    }
}

/**
 * 接收来自小米运动健康宿主进程上报的设备能力快照。
 * 仅允许调用方为 com.mi.health 的进程写入，拒绝其他应用伪造数据。
 */
class DiagnosticsProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (callingPackage != PrefsContract.TARGET_PACKAGE) {
            return null
        }
        if (method != DiagnosticsContract.METHOD_REPORT_SNAPSHOT) {
            return null
        }
        val ctx = context?.applicationContext ?: return null
        val payload = extras?.getString(DiagnosticsContract.EXTRA_PAYLOAD) ?: return null
        val parsed = WearableDiagnosticsSnapshot.fromJson(payload) ?: return null
        DiagnosticsStore.saveSnapshot(ctx, payload, parsed)
        return Bundle(1).apply {
            putBoolean(DiagnosticsContract.RESULT_OK, true)
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0
}

/**
 * 显式广播兜底接收器：当宿主因 Android 11+ 包可见性无法解析 ContentProvider 时，
 * 通过显式 ComponentName 广播将只读诊断快照送达模块端。
 */
class DiagnosticsReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != DiagnosticsContract.ACTION_REPORT_SNAPSHOT) {
            return
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            if (sentFromPackage != PrefsContract.TARGET_PACKAGE) {
                return
            }
        }
        val payload = intent.getStringExtra(DiagnosticsContract.EXTRA_PAYLOAD) ?: return
        val parsed = WearableDiagnosticsSnapshot.fromJson(payload) ?: return
        DiagnosticsStore.saveSnapshot(context, payload, parsed)
    }
}
