package dev.hk256.unlockmifitness.common

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 宿主进程与模块 UI 之间传输穿戴设备能力与云端特征诊断快照的协议契约。
 */
object DiagnosticsContract {
    const val MODULE_PACKAGE = "dev.hk256.unlockmifitness"
    const val PROVIDER_AUTHORITY = "dev.hk256.unlockmifitness.diagnostics"
    const val PROVIDER_URI = "content://$PROVIDER_AUTHORITY"
    const val METHOD_REPORT_SNAPSHOT = "report_snapshot"
    const val EXTRA_PAYLOAD = "payload"
    const val RESULT_OK = "ok"
    const val ACTION_REQUEST_REFRESH = "dev.hk256.unlockmifitness.action.REFRESH_DIAGNOSTICS"
    const val ACTION_REPORT_SNAPSHOT = "dev.hk256.unlockmifitness.action.REPORT_DIAGNOSTICS"
    const val RECEIVER_CLASS_NAME = "dev.hk256.unlockmifitness.ui.DiagnosticsReceiver"

    const val MAX_PAYLOAD_LENGTH = 128 * 1024

    // 关键能力位掩码常量，用于 UI 与报告中的解码展示
    const val APP_CAP_SPORT_CAPTURE_BIT = 65536
    const val APP_CAP_ZEN_RULE_SYNC_BIT = 1048576
    const val DEVICE_CAP_V3_ZEN_RULE_SYNC_BIT = 4L
    const val FEATURE_QUIET_MODE = "quiet_mode"

    fun formatIntHex(value: Int?): String {
        if (value == null) return "未获取"
        return String.format(Locale.US, "0x%08X (%d)", value, value)
    }

    fun formatLongHex(value: Long?): String {
        if (value == null) return "未获取"
        return String.format(Locale.US, "0x%X (%d)", value, value)
    }

    fun maskDid(did: String?): String {
        val raw = did?.trim().orEmpty()
        if (raw.isEmpty()) return "未知"
        if (raw.length <= 4) return "****"
        if (raw.length <= 6) return "${raw.take(1)}****${raw.takeLast(2)}"
        return "${raw.take(2)}****${raw.takeLast(4)}"
    }

    fun formatTimestamp(timestampMs: Long): String {
        if (timestampMs <= 0L) return "未知"
        return SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(timestampMs))
    }
}

/**
 * 由宿主进程采集的穿戴设备能力位、云端下发特征与 ROM 环境快照。
 */
data class WearableDiagnosticsSnapshot(
    val capturedAtMs: Long,
    val processName: String,
    val romIsXiaomi: Boolean?,
    val nativeZenSyncRom: Boolean?,
    val appCapabilities: Int?,
    val hasDevice: Boolean,
    val deviceConnected: Boolean,
    val deviceName: String?,
    val deviceModel: String?,
    val productName: String?,
    val firmwareVersion: String?,
    val deviceDid: String?,
    val isWearOs: Boolean?,
    val capV1: Int?,
    val capV2: Int?,
    val capV3: Long?,
    val features: List<String>
) {
    val supportsZenRuleSyncV3: Boolean
        get() = capV3 != null && (capV3 and DiagnosticsContract.DEVICE_CAP_V3_ZEN_RULE_SYNC_BIT) != 0L

    val supportsQuietModeFeature: Boolean
        get() = features.contains(DiagnosticsContract.FEATURE_QUIET_MODE)

    val appHasSportCaptureBit: Boolean?
        get() = appCapabilities?.let { (it and DiagnosticsContract.APP_CAP_SPORT_CAPTURE_BIT) != 0 }

    val appHasZenRuleSyncBit: Boolean?
        get() = appCapabilities?.let { (it and DiagnosticsContract.APP_CAP_ZEN_RULE_SYNC_BIT) != 0 }

    /**
     * 综合判定当前穿戴设备在勿扰模式同步上的硬件/云端能力结论。
     */
    fun zenSyncCapabilitySummary(): String {
        if (!hasDevice) return "未检测到已绑定设备"
        if (isWearOs == true) return "WearOS 设备（由系统接管）"
        return when {
            supportsZenRuleSyncV3 -> "支持新版勿扰规则同步（V3 bit4）"
            supportsQuietModeFeature -> "支持旧版勿扰同步（quiet_mode）"
            else -> "设备不支持勿扰同步（V3 bit4 与 quiet_mode 均缺失）"
        }
    }

    fun toJson(): String {
        val obj = JSONObject()
        obj.put("capturedAtMs", capturedAtMs)
        obj.put("processName", processName)
        if (romIsXiaomi != null) obj.put("romIsXiaomi", romIsXiaomi)
        if (nativeZenSyncRom != null) obj.put("nativeZenSyncRom", nativeZenSyncRom)
        if (appCapabilities != null) obj.put("appCapabilities", appCapabilities)
        obj.put("hasDevice", hasDevice)
        obj.put("deviceConnected", deviceConnected)
        if (!deviceName.isNullOrBlank()) obj.put("deviceName", deviceName)
        if (!deviceModel.isNullOrBlank()) obj.put("deviceModel", deviceModel)
        if (!productName.isNullOrBlank()) obj.put("productName", productName)
        if (!firmwareVersion.isNullOrBlank()) obj.put("firmwareVersion", firmwareVersion)
        if (!deviceDid.isNullOrBlank()) obj.put("deviceDid", deviceDid)
        if (isWearOs != null) obj.put("isWearOs", isWearOs)
        if (capV1 != null) obj.put("capV1", capV1)
        if (capV2 != null) obj.put("capV2", capV2)
        if (capV3 != null) obj.put("capV3", capV3)
        val featuresArray = JSONArray()
        features.forEach { featuresArray.put(it) }
        obj.put("features", featuresArray)
        return obj.toString()
    }

    fun buildReportText(
        moduleVersion: String,
        hostVersion: String,
        frameworkDisplay: String,
        deviceDisplay: String,
        androidDisplay: String
    ): String = buildString {
        appendLine("=== UnlockMiFitness 运行环境诊断报告 ===")
        appendLine("模块版本: $moduleVersion")
        appendLine("宿主版本: $hostVersion")
        appendLine("Xposed 框架: $frameworkDisplay")
        appendLine("手机设备: $deviceDisplay")
        appendLine("系统版本: $androidDisplay")
        appendLine()
        appendLine("--- 宿主注入与 ROM 状态 ---")
        appendLine("采集时间: ${DiagnosticsContract.formatTimestamp(capturedAtMs)}")
        appendLine("上报进程: $processName")
        appendLine("RomUtils.isXiaomi: ${romIsXiaomi?.toString() ?: "未知"}")
        appendLine("原生 HyperOS 勿扰同步: ${nativeZenSyncRom?.toString() ?: "未知"}")
        appendLine("App 能力位: ${DiagnosticsContract.formatIntHex(appCapabilities)}")
        appendLine("  - 运动投屏位 (65536): ${appHasSportCaptureBit?.toString() ?: "未知"}")
        appendLine("  - 勿扰同步位 (1048576): ${appHasZenRuleSyncBit?.toString() ?: "未知"}")
        appendLine()
        appendLine("--- 穿戴设备信息 ---")
        if (!hasDevice) {
            appendLine("当前设备: 未检测到已绑定设备")
        } else {
            appendLine("设备名称: ${deviceName ?: productName ?: "未知"}")
            appendLine("产品名称: ${productName ?: "未知"}")
            appendLine("设备型号: ${deviceModel ?: "未知"}")
            appendLine("固件版本: ${firmwareVersion ?: "未知"}")
            appendLine("连接状态: ${if (deviceConnected) "已连接" else "未连接"}")
            appendLine("WearOS 设备: ${isWearOs?.toString() ?: "未知"}")
            appendLine("设备 DID: ${DiagnosticsContract.maskDid(deviceDid)}")
            appendLine()
            appendLine("--- 穿戴设备能力位 ---")
            appendLine("Cap V1: ${DiagnosticsContract.formatIntHex(capV1)}")
            appendLine("Cap V2: ${DiagnosticsContract.formatIntHex(capV2)}")
            appendLine("Cap V3: ${DiagnosticsContract.formatLongHex(capV3)}")
            appendLine("  - V3 bit4 (勿扰规则同步): $supportsZenRuleSyncV3")
            appendLine("  - 云端特征 quiet_mode: $supportsQuietModeFeature")
            appendLine("勿扰同步判定: ${zenSyncCapabilitySummary()}")
            appendLine()
            appendLine("--- 云端下发特征列表 (${features.size}) ---")
            if (features.isEmpty()) {
                appendLine("(空)")
            } else {
                appendLine(features.joinToString(", "))
            }
        }
    }.trimEnd()

    companion object {
        private fun optNonEmptyString(obj: JSONObject, key: String): String? {
            if (obj.isNull(key)) return null
            return obj.optString(key, "").trim().takeIf { it.isNotEmpty() }
        }

        fun fromJson(raw: String): WearableDiagnosticsSnapshot? {
            if (raw.isBlank() || raw.length > DiagnosticsContract.MAX_PAYLOAD_LENGTH) {
                return null
            }
            return runCatching {
                val obj = JSONObject(raw)
                val featuresList = mutableListOf<String>()
                val arr = obj.optJSONArray("features")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        if (!arr.isNull(i)) {
                            val item = arr.optString(i, "").trim()
                            if (item.isNotEmpty()) {
                                featuresList.add(item)
                            }
                        }
                    }
                }
                WearableDiagnosticsSnapshot(
                    capturedAtMs = if (obj.isNull("capturedAtMs")) 0L else obj.optLong("capturedAtMs", 0L),
                    processName = optNonEmptyString(obj, "processName") ?: "未知",
                    romIsXiaomi = if (obj.isNull("romIsXiaomi")) null else obj.optBoolean("romIsXiaomi"),
                    nativeZenSyncRom = if (obj.isNull("nativeZenSyncRom")) null else obj.optBoolean("nativeZenSyncRom"),
                    appCapabilities = if (obj.isNull("appCapabilities")) null else obj.optInt("appCapabilities"),
                    hasDevice = !obj.isNull("hasDevice") && obj.optBoolean("hasDevice", false),
                    deviceConnected = !obj.isNull("deviceConnected") && obj.optBoolean("deviceConnected", false),
                    deviceName = optNonEmptyString(obj, "deviceName"),
                    deviceModel = optNonEmptyString(obj, "deviceModel"),
                    productName = optNonEmptyString(obj, "productName"),
                    firmwareVersion = optNonEmptyString(obj, "firmwareVersion"),
                    deviceDid = optNonEmptyString(obj, "deviceDid"),
                    isWearOs = if (obj.isNull("isWearOs")) null else obj.optBoolean("isWearOs"),
                    capV1 = if (obj.isNull("capV1")) null else obj.optInt("capV1"),
                    capV2 = if (obj.isNull("capV2")) null else obj.optInt("capV2"),
                    capV3 = if (obj.isNull("capV3")) null else obj.optLong("capV3"),
                    features = featuresList
                )
            }.getOrNull()
        }
    }
}
