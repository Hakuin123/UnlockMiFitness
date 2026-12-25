package dev.hk256.unlockmifitness.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.hk256.unlockmifitness.common.DiagnosticsContract
import dev.hk256.unlockmifitness.common.PrefsContract
import dev.hk256.unlockmifitness.common.WearableDiagnosticsSnapshot
import dev.hk256.unlockmifitness.ui.effect.BgEffectBackground
import dev.hk256.unlockmifitness.ui.effect.ColorBlendToken
import dev.hk256.unlockmifitness.ui.effect.isOs3ShaderSupported
import kotlinx.coroutines.flow.onEach
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.blur.BlurColors
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Link
import top.yukonga.miuix.kmp.icon.symbol.Update
import top.yukonga.miuix.kmp.icon.symbol.XiaomiSmartBand
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

private const val GITHUB_REPO_URL = "https://github.com/Hakuin123/UnlockMiFitness"
private const val DEVELOPER_NAME = "白隐Hakuin"

internal enum class SettingsRoute {
    ENVIRONMENT,
    EXPERIMENTAL,
    THEME,
    ABOUT
}

@Composable
internal fun SettingsTabContent(
    contentPadding: PaddingValues,
    nestedScrollModifier: Modifier,
    connectionState: FrameworkConnectionState,
    targetAppInfo: TargetAppInfo?,
    moduleVersionDisplay: String,
    uiSettings: LocalUiSettings,
    isCheckingUpdate: Boolean,
    onCheckUpdateNow: () -> Unit,
    onCheckUpdateChange: (Boolean) -> Unit,
    onNavigate: (SettingsRoute) -> Unit
) {
    val envSummary = remember(connectionState, targetAppInfo) {
        val hostPart = targetAppInfo?.versionDisplay ?: "宿主未安装"
        val frameworkPart = when (connectionState) {
            FrameworkConnectionState.Checking -> "框架检测中"
            is FrameworkConnectionState.Connected -> connectionState.frameworkName
            FrameworkConnectionState.Disconnected -> "模块未激活"
        }
        "$hostPart · $frameworkPart"
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .scrollEndHaptic()
            .overScrollVertical()
            .then(nestedScrollModifier),
        contentPadding = PaddingValues(
            start = 12.dp,
            end = 12.dp,
            top = contentPadding.calculateTopPadding() + 12.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        overscrollEffect = null
    ) {
        item(key = "env_entry_card") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(0.dp)
            ) {
                ArrowPreference(
                    title = "运行环境",
                    summary = envSummary,
                    startAction = {
                        MiuixItemVectorIcon(Icons.Rounded.Smartphone)
                    },
                    onClick = { onNavigate(SettingsRoute.ENVIRONMENT) }
                )
            }
        }

        item(key = "experimental_card") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(0.dp)
            ) {
                ArrowPreference(
                    title = "实验性功能",
                    startAction = {
                        MiuixItemVectorIcon(Icons.Rounded.Science)
                    },
                    onClick = { onNavigate(SettingsRoute.EXPERIMENTAL) }
                )
            }
        }

        item(key = "theme_card") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(0.dp)
            ) {
                ArrowPreference(
                    title = "主题设置",
                    startAction = {
                        MiuixItemVectorIcon(Icons.Rounded.Palette)
                    },
                    onClick = { onNavigate(SettingsRoute.THEME) }
                )
            }
        }

        item(key = "check_update_card") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(0.dp)
            ) {
                ArrowPreference(
                    title = "检查更新",
                    summary = if (isCheckingUpdate) {
                        "正在通过 GitHub 检查新版本…"
                    } else {
                        "从 GitHub 获取最新 Release 版本"
                    },
                    startAction = {
                        MiuixItemSymbolIcon(
                            symbol = MiuixIcons.Symbol.Update,
                            enabled = !isCheckingUpdate
                        )
                    },
                    enabled = !isCheckingUpdate,
                    onClick = onCheckUpdateNow
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                SwitchPreference(
                    checked = uiSettings.checkUpdateEnabled,
                    onCheckedChange = onCheckUpdateChange,
                    title = "启动时自动检查更新",
                    summary = "每次启动模块时自动检查新版本",
                    startAction = {
                        MiuixItemVectorIcon(Icons.Rounded.SystemUpdate)
                    }
                )
            }
        }

        item(key = "about_entry_card") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(0.dp)
            ) {
                ArrowPreference(
                    title = "关于",
                    summary = "UnlockMiFitness $moduleVersionDisplay",
                    startAction = {
                        MiuixItemVectorIcon(Icons.Rounded.Info)
                    },
                    onClick = { onNavigate(SettingsRoute.ABOUT) }
                )
            }
        }
    }
}

@Composable
internal fun EnvironmentInfoScreen(
    connectionState: FrameworkConnectionState,
    targetAppInfo: TargetAppInfo?,
    moduleVersionDisplay: String,
    snackbarHostState: SnackbarHostState,
    onShowMessage: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scrollBehavior = MiuixScrollBehavior()
    val diagnosticsSnapshot by DiagnosticsStore.snapshot.collectAsState()
    var showFeaturesDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        DiagnosticsStore.ensureLoaded(context)
        DiagnosticsStore.requestHostRefresh(context)
    }

    val frameworkDisplay = when (connectionState) {
        FrameworkConnectionState.Checking -> "检测中"
        is FrameworkConnectionState.Connected ->
            "${connectionState.frameworkName} ${connectionState.frameworkVersion} (API ${connectionState.apiVersion})"
        FrameworkConnectionState.Disconnected -> "未激活"
    }
    val remotePrefsDisplay = when (connectionState) {
        FrameworkConnectionState.Checking -> "检测中"
        is FrameworkConnectionState.Connected ->
            if (connectionState.remotePrefs != null) "已启用" else "框架不支持"
        FrameworkConnectionState.Disconnected -> "不可用"
    }
    val hostVersionDisplay = targetAppInfo?.versionDisplay ?: "未安装"
    val hostTargetSdk = targetAppInfo?.targetSdk?.let { "API $it" } ?: "未知"
    val deviceDisplay = "${Build.BRAND} ${Build.MODEL}"
    val androidDisplay = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"

    val hostRows = listOf(
        "客户端包名" to PrefsContract.TARGET_PACKAGE,
        "客户端版本" to hostVersionDisplay,
        "Target SDK" to hostTargetSdk
    )
    val runtimeRows = listOf(
        "模块版本" to moduleVersionDisplay,
        "Xposed 框架" to frameworkDisplay,
        "远程配置通道" to remotePrefsDisplay,
        "当前设备" to deviceDisplay,
        "系统版本" to androidDisplay
    )

    val snapshot = diagnosticsSnapshot
    val hostSnapshotRows = remember(snapshot) {
        if (snapshot == null) {
            emptyList()
        } else {
            buildList {
                add("采集时间" to DiagnosticsContract.formatTimestamp(snapshot.capturedAtMs))
                add("上报进程" to snapshot.processName)
                add("RomUtils.isXiaomi" to formatTriState(snapshot.romIsXiaomi))
                add("原生 HyperOS 勿扰同步" to formatTriState(snapshot.nativeZenSyncRom))
                add("App 能力位" to DiagnosticsContract.formatIntHex(snapshot.appCapabilities))
                if (!snapshot.hasDevice) {
                    add("当前穿戴设备" to "未检测到已绑定设备")
                } else {
                    add("设备名称" to (snapshot.deviceName ?: snapshot.productName ?: "未知"))
                    if (!snapshot.deviceName.isNullOrBlank() &&
                        !snapshot.productName.isNullOrBlank() &&
                        snapshot.productName != snapshot.deviceName
                    ) {
                        add("产品名称" to snapshot.productName)
                    }
                    add("设备型号" to (snapshot.deviceModel ?: "未知"))
                    add("固件版本" to (snapshot.firmwareVersion ?: "未知"))
                    add("连接状态" to if (snapshot.deviceConnected) "已连接" else "未连接")
                    add("WearOS 设备" to formatTriState(snapshot.isWearOs))
                    add("设备 DID" to DiagnosticsContract.maskDid(snapshot.deviceDid))
                }
            }
        }
    }

    val capabilityRows = remember(snapshot) {
        if (snapshot == null || !snapshot.hasDevice) {
            emptyList()
        } else {
            listOf(
                "Cap V1" to DiagnosticsContract.formatIntHex(snapshot.capV1),
                "Cap V2" to DiagnosticsContract.formatIntHex(snapshot.capV2),
                "Cap V3" to DiagnosticsContract.formatLongHex(snapshot.capV3),
                "V3 bit4（勿扰规则同步）" to if (snapshot.supportsZenRuleSyncV3) "支持" else "不支持",
                "云端 quiet_mode 特征" to if (snapshot.supportsQuietModeFeature) "支持" else "不支持",
                "勿扰同步能力判定" to snapshot.zenSyncCapabilitySummary()
            )
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = "运行环境",
                navigationIcon = {
                    BackNavButton(onClick = onBack)
                },
                scrollBehavior = scrollBehavior
            )
        },
        snackbarHost = {
            SnackbarHost(state = snackbarHostState)
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .scrollEndHaptic()
                .overScrollVertical()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            overscrollEffect = null
        ) {
            item(key = "host_section") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SmallTitle(
                        text = "目标宿主",
                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    )
                    KeyValueListCard(rows = hostRows)
                }
            }

            item(key = "runtime_section") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SmallTitle(
                        text = "模块与系统环境",
                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    )
                    KeyValueListCard(rows = runtimeRows)
                }
            }

            item(key = "wearable_snapshot_section") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SmallTitle(
                        text = "宿主注入与穿戴设备",
                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    )
                    if (snapshot == null) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            insideMargin = PaddingValues(16.dp)
                        ) {
                            Text(
                                text = "尚未收到小米运动健康上报的设备快照。请确认模块已在 LSPosed 中勾选并生效，打开小米运动健康首页后再点击下方「刷新诊断数据」。",
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    } else {
                        KeyValueListCard(rows = hostSnapshotRows)
                    }
                }
            }

            if (snapshot != null && snapshot.hasDevice) {
                item(key = "wearable_capabilities_section") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        SmallTitle(
                            text = "穿戴设备能力位与云端特征",
                            insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        )
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            insideMargin = PaddingValues(0.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                            ) {
                                capabilityRows.forEachIndexed { index, (label, value) ->
                                    EnvironmentInfoRow(label = label, value = value)
                                    if (index < capabilityRows.lastIndex) {
                                        HorizontalDivider()
                                    }
                                }
                            }
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            ArrowPreference(
                                title = "云端下发特征列表",
                                summary = if (snapshot.features.isEmpty()) {
                                    "当前未获取到特征列表"
                                } else {
                                    "共 ${snapshot.features.size} 项，点击查看完整列表"
                                },
                                onClick = { showFeaturesDialog = true }
                            )
                        }
                    }
                }
            }

            item(key = "diagnostics_actions") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TextButton(
                        text = "刷新诊断数据",
                        onClick = {
                            DiagnosticsStore.reloadFromDisk(context)
                            DiagnosticsStore.requestHostRefresh(context)
                            onShowMessage("已请求刷新，如未更新请打开小米运动健康首页")
                        },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "复制诊断报告",
                        onClick = {
                            val report = buildEnvironmentReportText(
                                snapshot = snapshot,
                                moduleVersion = moduleVersionDisplay,
                                hostVersion = hostVersionDisplay,
                                frameworkDisplay = frameworkDisplay,
                                deviceDisplay = deviceDisplay,
                                androidDisplay = androidDisplay
                            )
                            copyTextToClipboard(context, "UnlockMiFitness 诊断报告", report)
                            onShowMessage("已复制运行环境诊断报告")
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary()
                    )
                }
            }
        }

        val features = snapshot?.features.orEmpty()
        OverlayDialog(
            show = showFeaturesDialog,
            title = "云端下发特征列表 (${features.size})",
            onDismissRequest = { showFeaturesDialog = false }
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MiuixTheme.colorScheme.surfaceContainer)
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp)
                ) {
                    Text(
                        text = if (features.isEmpty()) {
                            "未获取到云端特征列表"
                        } else {
                            features.joinToString("\n")
                        },
                        style = MiuixTheme.textStyles.body2.copy(fontFamily = FontFamily.Monospace),
                        color = MiuixTheme.colorScheme.onSurface
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TextButton(
                        text = "关闭",
                        onClick = { showFeaturesDialog = false },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "复制全部",
                        onClick = {
                            copyTextToClipboard(
                                context,
                                "云端下发特征列表",
                                features.joinToString(", ")
                            )
                            showFeaturesDialog = false
                            onShowMessage("已复制云端特征列表")
                        },
                        enabled = features.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary()
                    )
                }
            }
        }
    }
}

private fun formatTriState(value: Boolean?): String = when (value) {
    true -> "是"
    false -> "否"
    null -> "未知"
}

private fun buildEnvironmentReportText(
    snapshot: WearableDiagnosticsSnapshot?,
    moduleVersion: String,
    hostVersion: String,
    frameworkDisplay: String,
    deviceDisplay: String,
    androidDisplay: String
): String {
    if (snapshot != null) {
        return snapshot.buildReportText(
            moduleVersion = moduleVersion,
            hostVersion = hostVersion,
            frameworkDisplay = frameworkDisplay,
            deviceDisplay = deviceDisplay,
            androidDisplay = androidDisplay
        )
    }
    return buildString {
        appendLine("=== UnlockMiFitness 运行环境诊断报告 ===")
        appendLine("模块版本: $moduleVersion")
        appendLine("宿主版本: $hostVersion")
        appendLine("Xposed 框架: $frameworkDisplay")
        appendLine("手机设备: $deviceDisplay")
        appendLine("系统版本: $androidDisplay")
        appendLine()
        appendLine("宿主设备快照: 尚未收到上报数据")
    }.trimEnd()
}

private fun copyTextToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

@Composable
private fun KeyValueListCard(rows: List<Pair<String, String>>) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
    ) {
        rows.forEachIndexed { index, (label, value) ->
            EnvironmentInfoRow(label = label, value = value)
            if (index < rows.lastIndex) {
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun EnvironmentInfoRow(label: String, value: String) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(0.42f, fill = false),
            style = MiuixTheme.textStyles.body2,
            color = colors.onSurfaceVariantSummary
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            modifier = Modifier.weight(0.58f),
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.Medium,
            color = colors.onSurface,
            textAlign = TextAlign.End
        )
    }
}

private enum class PendingExperimentalConfirm {
    FORCE_GLOBAL_XIAOMI,
    PLACEHOLDER
}

@Composable
internal fun ExperimentalSettingsScreen(
    canEditRemotePrefs: Boolean,
    masterEnabled: Boolean,
    forceGlobalXiaomi: Boolean,
    placeholderEnabled: Boolean,
    snackbarHostState: SnackbarHostState,
    onForceGlobalXiaomiChange: (Boolean) -> Unit,
    onPlaceholderChange: (Boolean) -> Unit,
    onBack: () -> Unit
) {
    val scrollBehavior = MiuixScrollBehavior()
    var pendingConfirm by remember { mutableStateOf<PendingExperimentalConfirm?>(null) }
    val remoteSwitchEnabled = canEditRemotePrefs && masterEnabled

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = "实验性功能",
                navigationIcon = {
                    BackNavButton(onClick = onBack)
                },
                scrollBehavior = scrollBehavior
            )
        },
        snackbarHost = {
            SnackbarHost(state = snackbarHostState)
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .scrollEndHaptic()
                .overScrollVertical()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = innerPadding.calculateTopPadding() + 12.dp,
                bottom = innerPadding.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            overscrollEffect = null
        ) {
            item(key = "experimental_warning_card") {
                val colors = MiuixTheme.colorScheme
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.defaultColors(
                        color = colors.errorContainer,
                        contentColor = colors.onErrorContainer
                    ),
                    insideMargin = PaddingValues(16.dp)
                ) {
                    Text(
                        text = "实验性功能可能破坏宿主稳定性或导致部分功能异常，所有开关在开启前均需二次确认。",
                        style = MiuixTheme.textStyles.body2,
                        color = colors.onErrorContainer
                    )
                }
            }

            item(key = "force_global_xiaomi_card") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(0.dp)
                ) {
                    SwitchPreference(
                        checked = forceGlobalXiaomi,
                        onCheckedChange = { targetState ->
                            if (targetState) {
                                pendingConfirm = PendingExperimentalConfirm.FORCE_GLOBAL_XIAOMI
                            } else {
                                onForceGlobalXiaomiChange(false)
                            }
                        },
                        title = "强制全局篡改 RomUtils.isXiaomi()",
                        summary = if (remoteSwitchEnabled) {
                            "放开局部作用域限制，在小米运动健康全局返回 true"
                        } else {
                            "需先激活模块并开启总开关后方可修改"
                        },
                        startAction = {
                            MiuixItemVectorIcon(
                                imageVector = Icons.Rounded.Security,
                                enabled = remoteSwitchEnabled
                            )
                        },
                        enabled = remoteSwitchEnabled
                    )
                }
            }

            item(key = "experimental_placeholder_card") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(0.dp)
                ) {
                    SwitchPreference(
                        checked = placeholderEnabled,
                        onCheckedChange = { targetState ->
                            if (targetState) {
                                pendingConfirm = PendingExperimentalConfirm.PLACEHOLDER
                            } else {
                                onPlaceholderChange(false)
                            }
                        },
                        title = "占位",
                        summary = "预留实验性功能占位项",
                        startAction = {
                            MiuixItemVectorIcon(Icons.Rounded.Tune)
                        }
                    )
                }
            }
        }

        val currentConfirm = pendingConfirm
        OverlayDialog(
            show = currentConfirm != null,
            title = when (currentConfirm) {
                PendingExperimentalConfirm.FORCE_GLOBAL_XIAOMI -> "确认开启全局伪装？"
                PendingExperimentalConfirm.PLACEHOLDER -> "确认开启占位功能？"
                null -> null
            },
            summary = when (currentConfirm) {
                PendingExperimentalConfirm.FORCE_GLOBAL_XIAOMI ->
                    "强制全局篡改 RomUtils.isXiaomi() 会绕过模块原本的局部作用域保护，可能导致小米运动健康触发系统签名校验崩溃、MIUI 私有权限页跳转异常或系统日历读取失败。确定要开启吗？"
                PendingExperimentalConfirm.PLACEHOLDER ->
                    "此项为预留的实验性功能占位开关，开启后不会修改宿主行为。确定要开启吗？"
                null -> null
            },
            onDismissRequest = { pendingConfirm = null }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TextButton(
                    text = "取消",
                    onClick = { pendingConfirm = null },
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "确认开启",
                    onClick = {
                        when (currentConfirm) {
                            PendingExperimentalConfirm.FORCE_GLOBAL_XIAOMI -> onForceGlobalXiaomiChange(true)
                            PendingExperimentalConfirm.PLACEHOLDER -> onPlaceholderChange(true)
                            null -> Unit
                        }
                        pendingConfirm = null
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary()
                )
            }
        }
    }
}

@Composable
internal fun ThemeSettingsScreen(
    uiSettings: LocalUiSettings,
    snackbarHostState: SnackbarHostState,
    onThemeModeChange: (ThemeMode) -> Unit,
    onMonetChange: (Boolean) -> Unit,
    onBack: () -> Unit
) {
    val scrollBehavior = MiuixScrollBehavior()

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = "主题设置",
                navigationIcon = {
                    BackNavButton(onClick = onBack)
                },
                scrollBehavior = scrollBehavior
            )
        },
        snackbarHost = {
            SnackbarHost(state = snackbarHostState)
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .scrollEndHaptic()
                .overScrollVertical()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            overscrollEffect = null
        ) {
            item(key = "dark_mode_section") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SmallTitle(
                        text = "深色模式",
                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    )
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        insideMargin = PaddingValues(0.dp)
                    ) {
                        ThemeMode.entries.forEachIndexed { index, mode ->
                            RadioButtonPreference(
                                title = mode.label,
                                selected = uiSettings.themeMode == mode,
                                onClick = { onThemeModeChange(mode) }
                            )
                            if (index < ThemeMode.entries.lastIndex) {
                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            }
                        }
                    }
                }
            }

            item(key = "color_section") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SmallTitle(
                        text = "色彩风格",
                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    )
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        insideMargin = PaddingValues(0.dp)
                    ) {
                        SwitchPreference(
                            checked = uiSettings.monetEnabled,
                            onCheckedChange = onMonetChange,
                            title = "启用 Monet 颜色",
                            summary = "跟随系统壁纸动态取色（占位）",
                            startAction = {
                                MiuixItemVectorIcon(Icons.Rounded.AutoAwesome)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun AboutScreen(
    isDarkTheme: Boolean,
    moduleVersionDisplay: String,
    appIcon: ImageBitmap?,
    snackbarHostState: SnackbarHostState,
    onShowMessage: (String) -> Unit,
    onOpenLicenses: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = MiuixTheme.colorScheme
    val topAppBarScrollBehavior = MiuixScrollBehavior()
    val lazyListState = rememberLazyListState()
    var logoHeightPx by remember { mutableIntStateOf(0) }

    val scrollProgress by remember {
        derivedStateOf {
            if (logoHeightPx <= 0) {
                0f
            } else {
                val index = lazyListState.firstVisibleItemIndex
                val offset = lazyListState.firstVisibleItemScrollOffset
                if (index > 0) 1f else (offset.toFloat() / logoHeightPx).coerceIn(0f, 1f)
            }
        }
    }

    val barColor = if (scrollProgress == 1f) colorScheme.surface else Color.Transparent

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            SmallTopAppBar(
                title = "关于",
                scrollBehavior = topAppBarScrollBehavior,
                color = barColor,
                titleColor = colorScheme.onSurface.copy(
                    alpha = ((scrollProgress - 0.35f) / 0.65f).coerceIn(0f, 1f),
                ),
                navigationIcon = {
                    BackNavButton(onClick = onBack)
                },
            )
        },
        snackbarHost = {
            SnackbarHost(state = snackbarHostState)
        },
        contentWindowInsets = WindowInsets.systemBars
            .add(WindowInsets.displayCutout)
            .only(WindowInsetsSides.Horizontal),
    ) { innerPadding ->
        val layoutDirection = LocalLayoutDirection.current
        val density = LocalDensity.current
        val enableBlur = remember { isOs3ShaderSupported() }
        val backdrop = if (enableBlur) rememberLayerBackdrop() else null
        val blendColors = remember(isDarkTheme) {
            if (isDarkTheme) ColorBlendToken.Overlay_Thin_Light
            else ColorBlendToken.Pured_Regular_Light
        }

        // 三段式视差滚动进度：版本号 -> 应用名 -> 应用图标依次渐隐缩放
        var logoHeightDp by remember { mutableStateOf(240.dp) }
        var logoAreaY by remember { mutableFloatStateOf(0f) }
        var iconY by remember { mutableFloatStateOf(0f) }
        var projectNameY by remember { mutableFloatStateOf(0f) }
        var versionCodeY by remember { mutableFloatStateOf(0f) }

        var iconProgress by remember { mutableFloatStateOf(0f) }
        var projectNameProgress by remember { mutableFloatStateOf(0f) }
        var versionCodeProgress by remember { mutableFloatStateOf(0f) }
        var initialLogoAreaY by remember { mutableFloatStateOf(0f) }

        LaunchedEffect(lazyListState) {
            snapshotFlow { lazyListState.firstVisibleItemScrollOffset }
                .onEach { offset ->
                    if (lazyListState.firstVisibleItemIndex > 0) {
                        if (iconProgress != 1f) iconProgress = 1f
                        if (projectNameProgress != 1f) projectNameProgress = 1f
                        if (versionCodeProgress != 1f) versionCodeProgress = 1f
                        return@onEach
                    }

                    if (initialLogoAreaY == 0f && logoAreaY > 0f) {
                        initialLogoAreaY = logoAreaY
                    }
                    val refLogoAreaY = if (initialLogoAreaY > 0f) initialLogoAreaY else logoAreaY

                    val stage1TotalLength = refLogoAreaY - versionCodeY
                    val stage2TotalLength = versionCodeY - projectNameY
                    val stage3TotalLength = projectNameY - iconY

                    val versionCodeDelay = stage1TotalLength * 0.5f
                    versionCodeProgress = ((offset.toFloat() - versionCodeDelay) /
                        (stage1TotalLength - versionCodeDelay).coerceAtLeast(1f)).coerceIn(0f, 1f)
                    projectNameProgress = ((offset.toFloat() - stage1TotalLength) /
                        stage2TotalLength.coerceAtLeast(1f)).coerceIn(0f, 1f)
                    iconProgress = ((offset.toFloat() - stage1TotalLength - stage2TotalLength) /
                        stage3TotalLength.coerceAtLeast(1f)).coerceIn(0f, 1f)
                }
                .collect { }
        }

        val scrollPadding = PaddingValues(
            top = innerPadding.calculateTopPadding(),
            start = innerPadding.calculateStartPadding(layoutDirection),
            end = innerPadding.calculateEndPadding(layoutDirection),
        )
        val logoPadding = PaddingValues(
            top = innerPadding.calculateTopPadding() + 40.dp,
            start = innerPadding.calculateStartPadding(layoutDirection),
            end = innerPadding.calculateEndPadding(layoutDirection),
        )

        BgEffectBackground(
            isDarkTheme = isDarkTheme,
            dynamicBackground = enableBlur,
            modifier = Modifier.fillMaxSize(),
            bgModifier = if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier,
            isFullSize = true,
            effectBackground = enableBlur,
            alpha = { 1f - scrollProgress },
        ) {
            // 居中 Hero 区域
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        top = logoPadding.calculateTopPadding() + 52.dp,
                        start = logoPadding.calculateStartPadding(layoutDirection),
                        end = logoPadding.calculateEndPadding(layoutDirection),
                    )
                    .onSizeChanged { size ->
                        with(density) { logoHeightDp = size.height.toDp() }
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(96.dp)
                        .graphicsLayer {
                            alpha = 1f - iconProgress
                            scaleX = 1f - (iconProgress * 0.05f)
                            scaleY = 1f - (iconProgress * 0.05f)
                        }
                        .onGloballyPositioned { coordinates ->
                            if (iconY != 0f) return@onGloballyPositioned
                            iconY = coordinates.positionInWindow().y + coordinates.size.height
                        },
                ) {
                    if (appIcon != null) {
                        Image(
                            bitmap = appIcon,
                            contentDescription = "UnlockMiFitness 图标",
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(24.dp))
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(24.dp))
                                .background(colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.XiaomiSmartBand),
                                contentDescription = "UnlockMiFitness",
                                tint = colorScheme.primary,
                                modifier = Modifier.size(48.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    modifier = Modifier
                        .graphicsLayer {
                            alpha = 1f - projectNameProgress
                            scaleX = 1f - (projectNameProgress * 0.05f)
                            scaleY = 1f - (projectNameProgress * 0.05f)
                        }
                        .onGloballyPositioned { coordinates ->
                            if (projectNameY != 0f) return@onGloballyPositioned
                            projectNameY = coordinates.positionInWindow().y + coordinates.size.height
                        },
                    text = "UnlockMiFitness",
                    color = colorScheme.onBackground,
                    fontWeight = FontWeight.Bold,
                    fontSize = 35.sp,
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            alpha = 1f - versionCodeProgress
                            scaleX = 1f - (versionCodeProgress * 0.05f)
                            scaleY = 1f - (versionCodeProgress * 0.05f)
                        }
                        .onGloballyPositioned { coordinates ->
                            if (versionCodeY != 0f) return@onGloballyPositioned
                            versionCodeY = coordinates.positionInWindow().y + coordinates.size.height
                        },
                    color = colorScheme.onSurfaceVariantSummary,
                    text = moduleVersionDisplay,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                )
            }

            // 可滚动卡片区域
            LazyColumn(
                state = lazyListState,
                modifier = Modifier
                    .fillMaxSize()
                    .scrollEndHaptic()
                    .overScrollVertical()
                    .nestedScroll(topAppBarScrollBehavior.nestedScrollConnection),
                contentPadding = PaddingValues(
                    top = scrollPadding.calculateTopPadding(),
                    start = scrollPadding.calculateStartPadding(layoutDirection),
                    end = scrollPadding.calculateEndPadding(layoutDirection),
                ),
                overscrollEffect = null,
            ) {
                item(key = "logoSpacer") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(
                                logoHeightDp + 52.dp +
                                    logoPadding.calculateTopPadding() -
                                    scrollPadding.calculateTopPadding() + 96.dp
                            )
                            .onSizeChanged { size ->
                                logoHeightPx = size.height
                            }
                            .onGloballyPositioned { coordinates ->
                                logoAreaY = coordinates.positionInWindow().y + coordinates.size.height
                            },
                    )
                }

                item(key = "about_cards") {
                    Column(
                        modifier = Modifier
                            .fillParentMaxHeight()
                            .padding(
                                start = 12.dp,
                                end = 12.dp,
                                bottom = innerPadding.calculateBottomPadding() + 12.dp
                            ),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val blurModifier = if (backdrop != null) {
                            Modifier.textureBlur(
                                backdrop = backdrop,
                                shape = RoundedCornerShape(16.dp),
                                blurRadius = 60f,
                                colors = BlurColors(blendColors = blendColors),
                                enabled = true,
                            )
                        } else {
                            Modifier
                        }
                        val cardColors = CardDefaults.defaultColors(
                            color = if (enableBlur) Color.Transparent else colorScheme.surfaceContainer,
                            contentColor = colorScheme.onSurfaceContainer,
                        )

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(blurModifier),
                            colors = cardColors,
                            insideMargin = PaddingValues(0.dp),
                        ) {
                            BasicComponent(
                                title = "开发者",
                                summary = DEVELOPER_NAME,
                                startAction = {
                                    MiuixItemVectorIcon(Icons.Rounded.Person)
                                }
                            )
                        }

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(blurModifier),
                            colors = cardColors,
                            insideMargin = PaddingValues(0.dp),
                        ) {
                            ArrowPreference(
                                title = "在 GitHub 查看源码",
                                startAction = {
                                    MiuixItemSymbolIcon(MiuixIcons.Symbol.Link)
                                },
                                onClick = {
                                    if (!openExternalUrl(context, GITHUB_REPO_URL)) {
                                        onShowMessage("无法打开浏览器")
                                    }
                                }
                            )
                        }

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(blurModifier),
                            colors = cardColors,
                            insideMargin = PaddingValues(0.dp),
                        ) {
                            ArrowPreference(
                                title = "反馈问题",
                                startAction = {
                                    MiuixItemVectorIcon(Icons.Rounded.BugReport)
                                },
                                onClick = {
                                    if (!openExternalUrl(context, "$GITHUB_REPO_URL/issues")) {
                                        onShowMessage("无法打开浏览器")
                                    }
                                }
                            )
                        }

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(blurModifier),
                            colors = cardColors,
                            insideMargin = PaddingValues(0.dp),
                        ) {
                            ArrowPreference(
                                title = "第三方开源许可",
                                startAction = {
                                    MiuixItemVectorIcon(Icons.Rounded.Description)
                                },
                                onClick = onOpenLicenses
                            )
                        }

                        Spacer(
                            modifier = Modifier.height(
                                WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() +
                                    WindowInsets.captionBar.asPaddingValues().calculateBottomPadding()
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun BackNavButton(onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.padding(start = 8.dp)
    ) {
        Icon(
            painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
            contentDescription = "返回",
            tint = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.size(24.dp)
        )
    }
}

/**
 * 统一全应用（首页功能开关、设置页及子页面条目）的左侧单色图标尺寸与间距：
 * Miuix BasicComponent 内置 startAction 与正文的 8dp 间距，此处补充 6dp 右内边距
 */
@Composable
internal fun MiuixItemSymbolIcon(
    symbol: VariableSymbol,
    enabled: Boolean = true,
    contentDescription: String? = null
) {
    MiuixItemPainterIcon(
        painter = rememberSymbolPainter(symbol),
        enabled = enabled,
        contentDescription = contentDescription
    )
}

@Composable
internal fun MiuixItemVectorIcon(
    imageVector: ImageVector,
    enabled: Boolean = true,
    contentDescription: String? = null
) {
    MiuixItemPainterIcon(
        painter = rememberVectorPainter(imageVector),
        enabled = enabled,
        contentDescription = contentDescription
    )
}

@Composable
private fun MiuixItemPainterIcon(
    painter: Painter,
    enabled: Boolean,
    contentDescription: String?
) {
    val colors = MiuixTheme.colorScheme
    Icon(
        painter = painter,
        contentDescription = contentDescription,
        tint = if (enabled) colors.onBackground else colors.disabledOnSecondaryVariant,
        modifier = Modifier
            .padding(end = 6.dp)
            .size(24.dp)
    )
}

internal fun openExternalUrl(context: Context, url: String): Boolean {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return runCatching {
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}
