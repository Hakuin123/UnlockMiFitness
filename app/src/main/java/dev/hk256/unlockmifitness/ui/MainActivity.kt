package dev.hk256.unlockmifitness.ui

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Schedule as RoundedSchedule
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import dev.hk256.unlockmifitness.common.PrefsContract
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SnackbarDuration
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.BatteryNew100Charging
import top.yukonga.miuix.kmp.icon.symbol.Blocklist
import top.yukonga.miuix.kmp.icon.symbol.Hide
import top.yukonga.miuix.kmp.icon.symbol.HighRiskCall
import top.yukonga.miuix.kmp.icon.symbol.HomeScreen
import top.yukonga.miuix.kmp.icon.symbol.Link
import top.yukonga.miuix.kmp.icon.symbol.MarkAllAsRead
import top.yukonga.miuix.kmp.icon.symbol.NotificationMuted
import top.yukonga.miuix.kmp.icon.symbol.Schedule
import top.yukonga.miuix.kmp.icon.symbol.Settings as SettingsSymbol
import top.yukonga.miuix.kmp.icon.symbol.Sleep
import top.yukonga.miuix.kmp.icon.symbol.Videography
import top.yukonga.miuix.kmp.icon.symbol.XiaomiSmartBand
import top.yukonga.miuix.kmp.nav.core.NavController
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.navBackStackOf
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius
import top.yukonga.miuix.kmp.nav.transition.NavSwipeDirection
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle
import top.yukonga.miuix.kmp.utils.PagerGestureNestedScrollConnection
import top.yukonga.miuix.kmp.utils.PagerInterceptionMode
import top.yukonga.miuix.kmp.utils.PagerNavigationSpringSpec
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.pagerGestureOverride
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import top.yukonga.miuix.kmp.utils.springAnimateToPage

private const val LSPOSED_MANAGER_PACKAGE = "org.lsposed.manager"

internal data class TargetAppInfo(
    val packageName: String,
    val versionDisplay: String,
    val targetSdk: Int?,
    val appIcon: ImageBitmap?
)

private class MainPagerController(
    val pagerState: PagerState,
    private val coroutineScope: CoroutineScope
) {
    var selectedPage by mutableIntStateOf(pagerState.currentPage)
        private set

    var isNavigating by mutableStateOf(false)
        private set

    private var navJob: Job? = null

    fun animateToPage(targetIndex: Int) {
        if (targetIndex == selectedPage) return
        navJob?.cancel()
        selectedPage = targetIndex
        isNavigating = true

        navJob = coroutineScope.launch {
            val myJob = coroutineContext.job
            try {
                pagerState.springAnimateToPage(targetIndex)
            } finally {
                if (navJob == myJob) {
                    isNavigating = false
                    if (pagerState.currentPage != targetIndex) {
                        selectedPage = pagerState.currentPage
                    }
                }
            }
        }
    }

    fun syncPage() {
        if (!isNavigating && selectedPage != pagerState.currentPage) {
            selectedPage = pagerState.currentPage
        }
    }
}

private sealed interface AppRoute : NavKey {
    val routeId: String

    data object Main : AppRoute {
        override val routeId: String = "main"
    }

    data object Environment : AppRoute {
        override val routeId: String = "environment"
    }

    data object Experimental : AppRoute {
        override val routeId: String = "experimental"
    }

    data object Theme : AppRoute {
        override val routeId: String = "theme"
    }

    data object About : AppRoute {
        override val routeId: String = "about"
    }

    data object OpenSourceLicenses : AppRoute {
        override val routeId: String = "open_source_licenses"
    }

    companion object {
        fun fromRouteId(id: String): AppRoute = when (id) {
            Environment.routeId -> Environment
            Experimental.routeId -> Experimental
            Theme.routeId -> Theme
            About.routeId -> About
            OpenSourceLicenses.routeId -> OpenSourceLicenses
            else -> Main
        }
    }
}

/**
 * 避免调用 miuix-nav 的 rememberNavController（其内部强依赖 kotlinx.serialization 编译器插件），
 * 使用轻量的字符串列表 Saver 持久化路由栈并构建 NavController。
 */
@Composable
private fun rememberAppNavController(): NavController {
    val backStack = rememberSaveable(
        saver = Saver<SnapshotStateList<NavKey>, ArrayList<String>>(
            save = { list ->
                ArrayList(list.map { (it as? AppRoute)?.routeId ?: AppRoute.Main.routeId })
            },
            restore = { saved ->
                val routes = saved.map { AppRoute.fromRouteId(it) }.ifEmpty { listOf(AppRoute.Main) }
                navBackStackOf(*routes.toTypedArray())
            }
        )
    ) {
        navBackStackOf(AppRoute.Main)
    }
    return remember(backStack) { NavController(backStack) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            var uiSettings by remember { mutableStateOf(UiSettingsStore.load(context)) }
            val systemDark = isSystemInDarkTheme()
            val isDarkTheme = when (uiSettings.themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            // 手动切换浅色/深色模式时同步更新系统状态栏与导航栏图标反色
            LaunchedEffect(isDarkTheme) {
                val barStyle = if (isDarkTheme) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
            }

            UnlockMiFitnessTheme(
                isDarkTheme = isDarkTheme,
                themeMode = uiSettings.themeMode,
                monetEnabled = uiSettings.monetEnabled
            ) {
                UnlockMiFitnessApp(
                    isDarkTheme = isDarkTheme,
                    uiSettings = uiSettings,
                    onUiSettingsChange = { uiSettings = it }
                )
            }
        }
    }
}

@Composable
private fun UnlockMiFitnessTheme(
    isDarkTheme: Boolean,
    themeMode: ThemeMode,
    monetEnabled: Boolean,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val colorSchemeMode = if (monetEnabled) {
        when (themeMode) {
            ThemeMode.SYSTEM -> ColorSchemeMode.MonetSystem
            ThemeMode.LIGHT -> ColorSchemeMode.MonetLight
            ThemeMode.DARK -> ColorSchemeMode.MonetDark
        }
    } else {
        when (themeMode) {
            ThemeMode.SYSTEM -> ColorSchemeMode.System
            ThemeMode.LIGHT -> ColorSchemeMode.Light
            ThemeMode.DARK -> ColorSchemeMode.Dark
        }
    }
    // 参考 KernelSU 的 MiuixTheme 实现：显式读取系统动态主色作为 keyColor，
    // 避免 miuix 默认读取 Settings.Secure 中的 system_palette 导致部分 ROM 上取色偏差
    val keyColor = remember(context, configuration, monetEnabled, isDarkTheme) {
        if (monetEnabled) resolveDynamicSeedColor(context, isDarkTheme) else null
    }
    val controller = remember(colorSchemeMode, keyColor, isDarkTheme) {
        ThemeController(
            colorSchemeMode = colorSchemeMode,
            keyColor = keyColor,
            isDark = isDarkTheme,
            paletteStyle = ThemePaletteStyle.TonalSpot,
            colorSpec = ThemeColorSpec.Spec2025
        )
    }
    MiuixTheme(controller = controller, content = content)
}

/**
 * 读取与 Compose Material3 dynamicDarkColorScheme/dynamicLightColorScheme 主色一致的系统动态色，
 * 避免为单一取色逻辑引入完整的 material3 依赖。
 */
private fun resolveDynamicSeedColor(context: Context, isDarkTheme: Boolean): Color? {
    val resId = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
            if (isDarkTheme) android.R.color.system_primary_dark else android.R.color.system_primary_light
        }
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (isDarkTheme) android.R.color.system_accent1_200 else android.R.color.system_accent1_600
        }
        else -> return null
    }
    return Color(context.resources.getColor(resId, context.theme))
}

@Composable
private fun UnlockMiFitnessApp(
    isDarkTheme: Boolean,
    uiSettings: LocalUiSettings,
    onUiSettingsChange: (LocalUiSettings) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val connectionState by ModuleServiceRepository.connectionState.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    var snackbarJob by remember { mutableStateOf<Job?>(null) }

    // 取消前一条未结束的提示，避免连续切换多个开关时 Snackbar 排队延迟
    val showSnackbar: (String) -> Unit = { message ->
        snackbarJob?.cancel()
        snackbarJob = coroutineScope.launch {
            snackbarHostState.showSnackbar(
                message = message,
                duration = SnackbarDuration.Short
            )
        }
    }

    val navController = rememberAppNavController()
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })
    val mainPagerController = remember(pagerState, coroutineScope) {
        MainPagerController(pagerState, coroutineScope)
    }

    LaunchedEffect(pagerState.currentPage) {
        mainPagerController.syncPage()
    }

    // 在主界面处于「设置」页时按系统返回键或返回手势，平滑弹簧切回「主页」而非直接退出应用
    val isPagerBackEnabled by remember {
        derivedStateOf {
            navController.backStack.size == 1 && mainPagerController.selectedPage != 0
        }
    }
    val pagerBackEventState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = pagerBackEventState,
        isBackEnabled = isPagerBackEnabled,
        onBackCompleted = {
            mainPagerController.animateToPage(0)
        }
    )

    var targetAppInfo by remember { mutableStateOf(queryTargetAppInfo(context)) }
    val selfVersionInfo = remember(context) { querySelfVersionInfo(context) }
    val moduleVersionDisplay = selfVersionInfo.displayText
    val selfAppIcon = remember(context) { querySelfAppIcon(context) }
    var selectedFeature by remember { mutableStateOf<PrefsContract.FeatureToggleSpec?>(null) }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var availableUpdate by remember { mutableStateOf<ReleaseUpdateInfo?>(null) }
    // 仅在每次冷启动模块时自动检查一次，避免旋转屏幕或切换深色模式重复弹窗
    var hasAutoCheckedUpdate by rememberSaveable { mutableStateOf(false) }

    val triggerUpdateCheck: (Boolean) -> Unit = { manual ->
        if (!isCheckingUpdate) {
            isCheckingUpdate = true
            coroutineScope.launch {
                try {
                    when (val result = UpdateChecker.checkLatestRelease(
                        currentVersionCode = selfVersionInfo.versionCode,
                        currentVersionName = selfVersionInfo.versionName
                    )) {
                        is UpdateCheckResult.UpdateAvailable -> {
                            availableUpdate = result.release
                        }
                        UpdateCheckResult.UpToDate -> {
                            if (manual) showSnackbar("当前已是最新版本")
                        }
                        UpdateCheckResult.NoReleaseFound -> {
                            if (manual) showSnackbar("暂未发布任何版本")
                        }
                        is UpdateCheckResult.Error -> {
                            if (manual) showSnackbar("检查更新失败：${result.message}")
                        }
                    }
                } finally {
                    isCheckingUpdate = false
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        if (uiSettings.checkUpdateEnabled && !hasAutoCheckedUpdate) {
            hasAutoCheckedUpdate = true
            triggerUpdateCheck(false)
        }
    }

    // 从系统设置或外部返回模块界面时自动刷新小米运动健康的安装状态、版本与图标
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                targetAppInfo = queryTargetAppInfo(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val remotePrefs = (connectionState as? FrameworkConnectionState.Connected)?.remotePrefs
    val isActivated = connectionState is FrameworkConnectionState.Connected
    val canEditSwitches = isActivated && remotePrefs != null

    var masterEnabled by remember(remotePrefs) {
        mutableStateOf(remotePrefs?.getBoolean(PrefsContract.KEY_MASTER_ENABLE, true) ?: true)
    }
    var forceGlobalXiaomi by remember(remotePrefs) {
        mutableStateOf(remotePrefs?.getBoolean(PrefsContract.KEY_FORCE_GLOBAL_XIAOMI, false) ?: false)
    }
    val toggleMap = remember(remotePrefs) {
        mutableStateMapOf<String, Boolean>().apply {
            for (spec in PrefsContract.ALL_FEATURE_SPECS) {
                put(spec.key, remotePrefs?.getBoolean(spec.key, spec.defaultValue) ?: spec.defaultValue)
            }
        }
    }

    // 监听外部或框架同步带来的偏好变更，保持 UI 状态一致
    DisposableEffect(remotePrefs) {
        if (remotePrefs == null) {
            return@DisposableEffect onDispose {}
        }
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            when (key) {
                PrefsContract.KEY_MASTER_ENABLE -> {
                    masterEnabled = sp.getBoolean(PrefsContract.KEY_MASTER_ENABLE, true)
                }
                PrefsContract.KEY_FORCE_GLOBAL_XIAOMI -> {
                    forceGlobalXiaomi = sp.getBoolean(PrefsContract.KEY_FORCE_GLOBAL_XIAOMI, false)
                }
                in toggleMap -> {
                    if (key != null) {
                        toggleMap[key] = sp.getBoolean(key, true)
                    }
                }
            }
        }
        remotePrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { remotePrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val swipeDismiss = if (LocalLayoutDirection.current == LayoutDirection.Rtl) {
        NavSwipeDirection.RightToLeft
    } else {
        NavSwipeDirection.LeftToRight
    }

    // 通过 miuix-nav NavDisplay 提供 HyperOS 原生进出场动画、物理屏幕圆角裁切与系统预测性返回手势
    NavDisplay(
        navController = navController,
        modifier = Modifier.fillMaxSize(),
        effects = NavDisplayEffects(cornerClipRadius = rememberNavSystemCornerRadius())
    ) {
        entry<AppRoute.Main> {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                bottomBar = {
                    NavigationBar {
                        SymbolNavigationBarItem(
                            selected = mainPagerController.selectedPage == 0,
                            label = "主页",
                            symbol = MiuixIcons.Symbol.HomeScreen,
                            onClick = { mainPagerController.animateToPage(0) }
                        )
                        SymbolNavigationBarItem(
                            selected = mainPagerController.selectedPage == 1,
                            label = "设置",
                            symbol = MiuixIcons.Symbol.SettingsSymbol,
                            onClick = { mainPagerController.animateToPage(1) }
                        )
                    }
                },
                snackbarHost = {
                    SnackbarHost(state = snackbarHostState)
                }
            ) { outerPadding ->
                val bottomBarPadding: Dp = outerPadding.calculateBottomPadding()
                val flingBehavior = PagerDefaults.flingBehavior(
                    state = pagerState,
                    snapAnimationSpec = PagerNavigationSpringSpec
                )

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .fillMaxSize()
                        .pagerGestureOverride(
                            pagerState = pagerState,
                            flingBehavior = flingBehavior,
                            mode = PagerInterceptionMode.CrossAxis,
                            enabled = true
                        ),
                    beyondViewportPageCount = 1,
                    overscrollEffect = null,
                    userScrollEnabled = false,
                    pageNestedScrollConnection = PagerGestureNestedScrollConnection,
                    flingBehavior = flingBehavior
                ) { page ->
                    when (page) {
                        0 -> {
                            val homeScrollBehavior = MiuixScrollBehavior()
                            Scaffold(
                                modifier = Modifier.fillMaxSize(),
                                topBar = {
                                    TopAppBar(
                                        title = "UnlockMiFitness",
                                        scrollBehavior = homeScrollBehavior
                                    )
                                },
                                popupHost = {}
                            ) { pagePadding ->
                                HomeTabContent(
                                    contentPadding = PaddingValues(
                                        top = pagePadding.calculateTopPadding(),
                                        bottom = bottomBarPadding
                                    ),
                                    nestedScrollModifier = Modifier.nestedScroll(homeScrollBehavior.nestedScrollConnection),
                                    isDarkTheme = isDarkTheme,
                                    connectionState = connectionState,
                                    targetAppInfo = targetAppInfo,
                                    masterEnabled = masterEnabled,
                                    canEditSwitches = canEditSwitches,
                                    toggleMap = toggleMap,
                                    onMasterCheckedChange = { checked ->
                                        masterEnabled = checked
                                        remotePrefs?.edit()?.putBoolean(PrefsContract.KEY_MASTER_ENABLE, checked)?.apply()
                                        showSnackbar(PrefsContract.EffectTiming.RESTART_HOST.label)
                                    },
                                    onOpenLSPosed = {
                                        if (!openLSPosedManager(context)) {
                                            showSnackbar("未检测到独立版 LSPosed，请从通知栏或桌面快捷方式打开管理器")
                                        }
                                    },
                                    onOpenAppDetails = {
                                        if (!openTargetAppInfo(context)) {
                                            showSnackbar("无法打开应用信息页")
                                        }
                                    },
                                    onLaunchApp = {
                                        if (!launchTargetApp(context)) {
                                            showSnackbar("未找到小米运动健康启动入口")
                                        }
                                    },
                                    onFeatureRowClick = { spec -> selectedFeature = spec },
                                    onFeatureCheckedChange = { spec, newValue ->
                                        toggleMap[spec.key] = newValue
                                        remotePrefs?.edit()?.putBoolean(spec.key, newValue)?.apply()
                                        showSnackbar(spec.effectTiming.label)
                                    }
                                )
                            }
                        }

                        else -> {
                            val settingsScrollBehavior = MiuixScrollBehavior()
                            Scaffold(
                                modifier = Modifier.fillMaxSize(),
                                topBar = {
                                    TopAppBar(
                                        title = "设置",
                                        scrollBehavior = settingsScrollBehavior
                                    )
                                },
                                popupHost = {}
                            ) { pagePadding ->
                                SettingsTabContent(
                                    contentPadding = PaddingValues(
                                        top = pagePadding.calculateTopPadding(),
                                        bottom = bottomBarPadding
                                    ),
                                    nestedScrollModifier = Modifier.nestedScroll(settingsScrollBehavior.nestedScrollConnection),
                                    connectionState = connectionState,
                                    targetAppInfo = targetAppInfo,
                                    moduleVersionDisplay = moduleVersionDisplay,
                                    uiSettings = uiSettings,
                                    isCheckingUpdate = isCheckingUpdate,
                                    onCheckUpdateNow = { triggerUpdateCheck(true) },
                                    onCheckUpdateChange = { enabled ->
                                        UiSettingsStore.saveCheckUpdateEnabled(context, enabled)
                                        onUiSettingsChange(uiSettings.copy(checkUpdateEnabled = enabled))
                                    },
                                    onNavigate = { route ->
                                        val target = when (route) {
                                            SettingsRoute.ENVIRONMENT -> AppRoute.Environment
                                            SettingsRoute.EXPERIMENTAL -> AppRoute.Experimental
                                            SettingsRoute.THEME -> AppRoute.Theme
                                            SettingsRoute.ABOUT -> AppRoute.About
                                        }
                                        // 幂等入栈保护，防止连续快速双击压入重复 contentKey 引发崩溃
                                        if (target !in navController.backStack) {
                                            navController.push(target)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                FeatureDetailBottomSheet(
                    spec = selectedFeature,
                    onDismiss = { selectedFeature = null }
                )

                UpdateReleaseDialog(
                    release = availableUpdate,
                    currentVersionDisplay = moduleVersionDisplay,
                    onDismiss = { availableUpdate = null },
                    onDownload = { release ->
                        availableUpdate = null
                        if (!openExternalUrl(context, release.downloadUrl)) {
                            showSnackbar("无法打开浏览器下载更新")
                        }
                    }
                )
            }
        }

        entry<AppRoute.Environment>(swipeDismiss = swipeDismiss) {
            EnvironmentInfoScreen(
                connectionState = connectionState,
                targetAppInfo = targetAppInfo,
                moduleVersionDisplay = moduleVersionDisplay,
                snackbarHostState = snackbarHostState,
                onShowMessage = showSnackbar,
                onBack = { navController.pop() }
            )
        }

        entry<AppRoute.Experimental>(swipeDismiss = swipeDismiss) {
            ExperimentalSettingsScreen(
                canEditRemotePrefs = canEditSwitches,
                masterEnabled = masterEnabled,
                forceGlobalXiaomi = forceGlobalXiaomi,
                placeholderEnabled = uiSettings.experimentalPlaceholderEnabled,
                snackbarHostState = snackbarHostState,
                onForceGlobalXiaomiChange = { enabled ->
                    forceGlobalXiaomi = enabled
                    remotePrefs?.edit()?.putBoolean(PrefsContract.KEY_FORCE_GLOBAL_XIAOMI, enabled)?.apply()
                    showSnackbar(PrefsContract.EffectTiming.RESTART_HOST.label)
                },
                onPlaceholderChange = { enabled ->
                    UiSettingsStore.saveExperimentalPlaceholder(context, enabled)
                    onUiSettingsChange(uiSettings.copy(experimentalPlaceholderEnabled = enabled))
                    showSnackbar(if (enabled) "已开启占位实验性功能" else "已关闭占位实验性功能")
                },
                onBack = { navController.pop() }
            )
        }

        entry<AppRoute.Theme>(swipeDismiss = swipeDismiss) {
            ThemeSettingsScreen(
                uiSettings = uiSettings,
                snackbarHostState = snackbarHostState,
                onThemeModeChange = { mode ->
                    UiSettingsStore.saveThemeMode(context, mode)
                    onUiSettingsChange(uiSettings.copy(themeMode = mode))
                },
                onMonetChange = { enabled ->
                    UiSettingsStore.saveMonetEnabled(context, enabled)
                    onUiSettingsChange(uiSettings.copy(monetEnabled = enabled))
                },
                onBack = { navController.pop() }
            )
        }

        entry<AppRoute.About>(swipeDismiss = swipeDismiss) {
            AboutScreen(
                isDarkTheme = isDarkTheme,
                moduleVersionDisplay = moduleVersionDisplay,
                appIcon = selfAppIcon,
                snackbarHostState = snackbarHostState,
                onShowMessage = showSnackbar,
                onOpenLicenses = {
                    if (AppRoute.OpenSourceLicenses !in navController.backStack) {
                        navController.push(AppRoute.OpenSourceLicenses)
                    }
                },
                onBack = { navController.pop() }
            )
        }

        entry<AppRoute.OpenSourceLicenses>(swipeDismiss = swipeDismiss) {
            OpenSourceLicensesScreen(
                snackbarHostState = snackbarHostState,
                onShowMessage = showSnackbar,
                onBack = { navController.pop() }
            )
        }
    }
}

@Composable
private fun RowScope.SymbolNavigationBarItem(
    selected: Boolean,
    label: String,
    symbol: VariableSymbol,
    onClick: () -> Unit
) {
    val colors = MiuixTheme.colorScheme
    val tint by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.onSurfaceVariantSummary,
        animationSpec = tween(durationMillis = 220),
        label = "nav_item_tint"
    )
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.08f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "nav_item_scale"
    )
    val interactionSource = remember { MutableInteractionSource() }

    Column(
        modifier = Modifier
            .weight(1f)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            painter = rememberSymbolPainter(symbol),
            contentDescription = label,
            tint = tint,
            modifier = Modifier
                .size(24.dp)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                }
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote2,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = tint
        )
    }
}

@Composable
private fun HomeTabContent(
    contentPadding: PaddingValues,
    nestedScrollModifier: Modifier,
    isDarkTheme: Boolean,
    connectionState: FrameworkConnectionState,
    targetAppInfo: TargetAppInfo?,
    masterEnabled: Boolean,
    canEditSwitches: Boolean,
    toggleMap: Map<String, Boolean>,
    onMasterCheckedChange: (Boolean) -> Unit,
    onOpenLSPosed: () -> Unit,
    onOpenAppDetails: () -> Unit,
    onLaunchApp: () -> Unit,
    onFeatureRowClick: (PrefsContract.FeatureToggleSpec) -> Unit,
    onFeatureCheckedChange: (PrefsContract.FeatureToggleSpec, Boolean) -> Unit
) {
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
        item(key = "activation_status_card") {
            ActivationStatusCard(
                isDarkTheme = isDarkTheme,
                connectionState = connectionState,
                masterEnabled = masterEnabled,
                onOpenLSPosed = onOpenLSPosed
            )
        }

        item(key = "master_switch_card") {
            MasterSwitchCard(
                connectionState = connectionState,
                masterEnabled = masterEnabled,
                switchEnabled = canEditSwitches,
                onMasterCheckedChange = onMasterCheckedChange
            )
        }

        item(key = "mi_health_info_card") {
            TargetAppInfoCard(
                targetAppInfo = targetAppInfo,
                onOpenAppDetails = onOpenAppDetails,
                onLaunchApp = onLaunchApp
            )
        }

        item(key = "feature_list_header") {
            SmallTitle(
                text = "解除功能限制",
                insideMargin = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 0.dp)
            )
        }

        items(
            items = PrefsContract.FEATURE_SPECS,
            key = { it.key }
        ) { spec ->
            val featuresEnabled = canEditSwitches && masterEnabled
            val checked = toggleMap[spec.key] ?: spec.defaultValue
            Card(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(0.dp)
            ) {
                FeatureListRow(
                    spec = spec,
                    symbol = featureSymbolFor(spec.key),
                    checked = checked,
                    switchEnabled = featuresEnabled,
                    onRowClick = { onFeatureRowClick(spec) },
                    onCheckedChange = { newValue -> onFeatureCheckedChange(spec, newValue) }
                )
            }
        }

        item(key = "purify_list_header") {
            SmallTitle(
                text = "应用净化",
                insideMargin = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 0.dp)
            )
        }

        items(
            items = PrefsContract.PURIFY_SPECS,
            key = { it.key }
        ) { spec ->
            val featuresEnabled = canEditSwitches && masterEnabled
            val checked = toggleMap[spec.key] ?: spec.defaultValue
            Card(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(0.dp)
            ) {
                FeatureListRow(
                    spec = spec,
                    symbol = featureSymbolFor(spec.key),
                    checked = checked,
                    switchEnabled = featuresEnabled,
                    onRowClick = { onFeatureRowClick(spec) },
                    onCheckedChange = { newValue -> onFeatureCheckedChange(spec, newValue) }
                )
            }
        }
    }
}

@Composable
private fun ActivationStatusCard(
    isDarkTheme: Boolean,
    connectionState: FrameworkConnectionState,
    masterEnabled: Boolean,
    onOpenLSPosed: () -> Unit
) {
    val colors = MiuixTheme.colorScheme
    val colorAnimSpec = tween<Color>(durationMillis = 320)

    val bannerBgColor by animateColorAsState(
        targetValue = when (connectionState) {
            FrameworkConnectionState.Checking -> colors.secondaryContainer
            is FrameworkConnectionState.Connected ->
                if (isDarkTheme) Color(0xFF1A3825) else Color(0xFFDFFAE4)
            FrameworkConnectionState.Disconnected ->
                if (isDarkTheme) Color(0xFF3D1F1F) else Color(0xFFFDE7E7)
        },
        animationSpec = colorAnimSpec,
        label = "status_banner_bg"
    )
    val watermarkTint by animateColorAsState(
        targetValue = when (connectionState) {
            FrameworkConnectionState.Checking -> colors.onSurfaceVariantSummary.copy(alpha = 0.22f)
            is FrameworkConnectionState.Connected -> Color(0xFF36D167)
            FrameworkConnectionState.Disconnected ->
                if (isDarkTheme) Color(0xFFE05555).copy(alpha = 0.45f) else Color(0xFFE54D4D).copy(alpha = 0.36f)
        },
        animationSpec = colorAnimSpec,
        label = "status_banner_watermark"
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = tween(durationMillis = 300)),
        colors = CardDefaults.defaultColors(
            color = bannerBgColor,
            contentColor = colors.onSurface
        ),
        insideMargin = PaddingValues(0.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 110.dp)
                .clipToBounds()
        ) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .offset(27.dp, 31.dp),
                contentAlignment = Alignment.BottomEnd
            ) {
                AnimatedContent(
                    targetState = connectionState::class,
                    transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(180)) },
                    label = "status_watermark_icon"
                ) { stateClass ->
                    val watermarkVector = when (stateClass) {
                        FrameworkConnectionState.Connected::class -> Icons.Rounded.CheckCircleOutline
                        FrameworkConnectionState.Disconnected::class -> Icons.Rounded.ErrorOutline
                        else -> Icons.Rounded.RoundedSchedule
                    }
                    Icon(
                        imageVector = watermarkVector,
                        contentDescription = null,
                        tint = watermarkTint,
                        modifier = Modifier.size(110.dp)
                    )
                }
            }

            if (connectionState is FrameworkConnectionState.Connected) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    contentAlignment = Alignment.BottomStart
                ) {
                    Text(
                        text = if (connectionState.remotePrefs != null) "libxposed" else "只读模式",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onSurface
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                AnimatedContent(
                    targetState = Pair(connectionState, masterEnabled),
                    transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(180)) },
                    label = "status_banner_text"
                ) { (state, enabledMaster) ->
                    Column(modifier = Modifier.fillMaxWidth()) {
                        val titleText = when (state) {
                            FrameworkConnectionState.Checking -> "检测中"
                            is FrameworkConnectionState.Connected ->
                                if (enabledMaster || state.remotePrefs == null) "模块已激活" else "模块已激活 [已暂停]"
                            FrameworkConnectionState.Disconnected -> "模块未激活"
                        }
                        Text(
                            text = titleText,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface
                        )
                        Spacer(modifier = Modifier.height(1.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val subtitleText = when (state) {
                                FrameworkConnectionState.Checking -> "正在检测 Xposed 框架连接状态…"
                                is FrameworkConnectionState.Connected ->
                                    "${state.frameworkName} ${state.frameworkVersion}"
                                FrameworkConnectionState.Disconnected ->
                                    "请在 LSPosed 中启用模块并勾选小米运动健康"
                            }
                            Text(
                                text = subtitleText,
                                fontSize = 15.sp,
                                color = colors.onSurface.copy(alpha = 0.8f),
                                modifier = Modifier.weight(1f, fill = false),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (state is FrameworkConnectionState.Connected) {
                                Spacer(modifier = Modifier.width(8.dp))
                                StatusBadgeTag(
                                    label = "API ${state.apiVersion}",
                                    isDarkTheme = isDarkTheme
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = connectionState is FrameworkConnectionState.Disconnected,
                    enter = fadeIn(tween(240)) + expandVertically(tween(280)),
                    exit = fadeOut(tween(180)) + shrinkVertically(tween(220))
                ) {
                    Column {
                        Spacer(modifier = Modifier.height(14.dp))
                        TextButton(
                            text = "前往 LSPosed 激活",
                            onClick = onOpenLSPosed,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.textButtonColors(
                                color = colors.error,
                                textColor = colors.onError
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MasterSwitchCard(
    connectionState: FrameworkConnectionState,
    masterEnabled: Boolean,
    switchEnabled: Boolean,
    onMasterCheckedChange: (Boolean) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(0.dp)
    ) {
        SwitchPreference(
            checked = if (connectionState is FrameworkConnectionState.Connected) masterEnabled else false,
            onCheckedChange = onMasterCheckedChange,
            title = "模块总开关",
            summary = when (connectionState) {
                FrameworkConnectionState.Checking -> "正在等待框架服务响应…"
                is FrameworkConnectionState.Connected -> when {
                    connectionState.remotePrefs == null -> "当前框架未启用远程配置，默认开启全部功能"
                    masterEnabled -> "已开启，下方已启用的功能将作用于小米运动健康"
                    else -> "已关闭，暂停全部拦截并恢复宿主原始行为"
                }
                FrameworkConnectionState.Disconnected -> "激活模块后可在此一键控制所有功能"
            },
            startAction = {
                MiuixItemVectorIcon(
                    imageVector = Icons.Rounded.PowerSettingsNew,
                    enabled = switchEnabled,
                    contentDescription = "模块总开关"
                )
            },
            enabled = switchEnabled
        )
    }
}

@Composable
private fun StatusBadgeTag(
    label: String,
    isDarkTheme: Boolean
) {
    val bgColor = if (isDarkTheme) Color(0xFF315D3E) else Color(0xFFB8E8C5)
    val fgColor = if (isDarkTheme) Color(0xFFB8E8C5) else Color(0xFF164A29)
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = fgColor,
            maxLines = 1
        )
    }
}

@Composable
private fun TargetAppInfoCard(
    targetAppInfo: TargetAppInfo?,
    onOpenAppDetails: () -> Unit,
    onLaunchApp: () -> Unit
) {
    val colors = MiuixTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (targetAppInfo?.appIcon != null) {
                Image(
                    bitmap = targetAppInfo.appIcon,
                    contentDescription = "小米运动健康图标",
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.secondaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.XiaomiSmartBand),
                        contentDescription = "小米运动健康",
                        tint = colors.onSecondaryContainer,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "小米运动健康",
                    style = MiuixTheme.textStyles.headline1,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = targetAppInfo?.packageName ?: PrefsContract.TARGET_PACKAGE,
                    style = MiuixTheme.textStyles.footnote1,
                    color = colors.onSurfaceVariantSummary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = targetAppInfo?.versionDisplay ?: "未检测到已安装的小米运动健康",
                    style = MiuixTheme.textStyles.footnote1,
                    color = if (targetAppInfo != null) colors.onSurfaceVariantSummary else colors.error
                )
            }
        }

        if (targetAppInfo != null) {
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    text = "应用信息",
                    onClick = onOpenAppDetails,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "打开 APP",
                    onClick = onLaunchApp,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary()
                )
            }
        }
    }
}

/**
 * 复用与设置页 SwitchPreference / ArrowPreference 完全同源的 BasicComponent 骨架，
 * 确保图标左边缘（16dp）、图标至文字间距（14dp）及右侧开关对齐在全应用范围内 100% 一致；
 * 同时将整行点击绑定为展开技术详情 BottomSheet，右侧 Switch 独立响应开关切换。
 */
@Composable
private fun FeatureListRow(
    spec: PrefsContract.FeatureToggleSpec,
    symbol: VariableSymbol,
    checked: Boolean,
    switchEnabled: Boolean,
    onRowClick: () -> Unit,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = MiuixTheme.colorScheme
    BasicComponent(
        title = spec.title,
        titleColor = BasicComponentDefaults.titleColor(
            color = if (switchEnabled) colors.onBackground else colors.disabledOnSecondaryVariant
        ),
        summary = spec.summary,
        summaryColor = BasicComponentDefaults.summaryColor(
            color = if (switchEnabled) colors.onSurfaceVariantSummary else colors.disabledOnSecondaryVariant
        ),
        startAction = {
            MiuixItemSymbolIcon(
                symbol = symbol,
                enabled = switchEnabled,
                contentDescription = spec.title
            )
        },
        endActions = {
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                enabled = switchEnabled
            )
        },
        onClick = onRowClick
    )
}

@Composable
private fun FeatureDetailBottomSheet(
    spec: PrefsContract.FeatureToggleSpec?,
    onDismiss: () -> Unit
) {
    // 缓存最后一次选中的功能，避免退出动画期间内容瞬间消失导致闪烁
    var lastSpec by remember { mutableStateOf(spec) }
    if (spec != null) {
        lastSpec = spec
    }

    OverlayBottomSheet(
        show = spec != null,
        onDismissRequest = onDismiss
    ) {
        val current = lastSpec ?: return@OverlayBottomSheet
        val colors = MiuixTheme.colorScheme
        val isImmediate = current.effectTiming == PrefsContract.EffectTiming.IMMEDIATE
        val labelBg: Color = if (isImmediate) colors.primaryContainer else colors.secondaryContainer
        val labelFg: Color = if (isImmediate) colors.onPrimaryContainer else colors.onSecondaryContainer

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = rememberSymbolPainter(featureSymbolFor(current.key)),
                    contentDescription = current.title,
                    tint = colors.onBackground,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = current.title,
                    style = MiuixTheme.textStyles.title3,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = current.summary,
                style = MiuixTheme.textStyles.body1,
                color = colors.onSurface
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = current.technicalDetails,
                style = MiuixTheme.textStyles.body2,
                color = colors.onSurfaceVariantSummary
            )

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(labelBg)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = current.effectTiming.label,
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.Medium,
                        color = labelFg
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun UpdateReleaseDialog(
    release: ReleaseUpdateInfo?,
    currentVersionDisplay: String,
    onDismiss: () -> Unit,
    onDownload: (ReleaseUpdateInfo) -> Unit
) {
    val colors = MiuixTheme.colorScheme
    val versionLine = remember(release, currentVersionDisplay) {
        if (release == null) {
            null
        } else {
            val base = "当前版本 $currentVersionDisplay → ${release.tagName}"
            if (release.publishedDate != null) "$base · ${release.publishedDate}" else base
        }
    }

    OverlayDialog(
        show = release != null,
        title = release?.let { "发现新版本 ${it.title}" },
        summary = versionLine,
        onDismissRequest = onDismiss
    ) {
        val current = release ?: return@OverlayDialog
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 280.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.secondaryContainer)
                    .padding(14.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = current.releaseNotes,
                    style = MiuixTheme.textStyles.body2,
                    color = colors.onSecondaryContainer
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TextButton(
                    text = "稍后再说",
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "下载更新",
                    onClick = { onDownload(current) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary()
                )
            }
        }
    }
}

private fun featureSymbolFor(key: String): VariableSymbol {
    return when (key) {
        PrefsContract.KEY_SPORT_VLOG -> MiuixIcons.Symbol.Videography
        PrefsContract.KEY_STRANGE_CALL_FILTER -> MiuixIcons.Symbol.HighRiskCall
        PrefsContract.KEY_CALENDAR_SYNC -> MiuixIcons.Symbol.Schedule
        PrefsContract.KEY_BATTERY_FULL_NOTIFY -> MiuixIcons.Symbol.BatteryNew100Charging
        PrefsContract.KEY_SLEEP_SNORE -> MiuixIcons.Symbol.Sleep
        PrefsContract.KEY_ZEN_MODE_SYNC -> MiuixIcons.Symbol.NotificationMuted
        PrefsContract.KEY_HIDE_SPLASH_AD -> MiuixIcons.Symbol.Hide
        PrefsContract.KEY_HIDE_HOME_BANNER -> MiuixIcons.Symbol.Hide
        PrefsContract.KEY_HIDE_DEVICE_BANNER -> MiuixIcons.Symbol.Blocklist
        PrefsContract.KEY_HIDE_KEEP_ALIVE_RED_DOT -> MiuixIcons.Symbol.Link
        PrefsContract.KEY_HIDE_DIAL_MARKET_RED_DOT -> MiuixIcons.Symbol.MarkAllAsRead
        else -> MiuixIcons.Symbol.XiaomiSmartBand
    }
}

private fun queryTargetAppInfo(context: Context): TargetAppInfo? {
    return try {
        val pm = context.packageManager
        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(PrefsContract.TARGET_PACKAGE, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(PrefsContract.TARGET_PACKAGE, 0)
        }
        val versionCode = pkgInfo.longVersionCode
        val icon = runCatching {
            pm.getApplicationIcon(PrefsContract.TARGET_PACKAGE).toImageBitmap(144)
        }.getOrNull()
        TargetAppInfo(
            packageName = PrefsContract.TARGET_PACKAGE,
            versionDisplay = "v${pkgInfo.versionName ?: "未知"} ($versionCode)",
            targetSdk = pkgInfo.applicationInfo?.targetSdkVersion,
            appIcon = icon
        )
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }
}

private data class SelfVersionInfo(
    val versionCode: Long,
    val versionName: String,
    val displayText: String
)

private fun querySelfVersionInfo(context: Context): SelfVersionInfo {
    return runCatching {
        val pm = context.packageManager
        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, 0)
        }
        val versionName = pkgInfo.versionName ?: "0.0.0"
        val versionCode = pkgInfo.longVersionCode
        SelfVersionInfo(
            versionCode = versionCode,
            versionName = versionName,
            displayText = "v${pkgInfo.versionName ?: "未知"} ($versionCode)"
        )
    }.getOrDefault(
        SelfVersionInfo(
            versionCode = 0L,
            versionName = "0.0.0",
            displayText = "未知版本"
        )
    )
}

private fun querySelfAppIcon(context: Context): ImageBitmap? {
    return runCatching {
        context.packageManager.getApplicationIcon(context.packageName).toImageBitmap(192)
    }.getOrNull()
}

/**
 * 将 Android Drawable（含 AdaptiveIconDrawable）光栅化为指定尺寸的 ImageBitmap，
 * 避免额外引入图像加载库依赖。
 */
private fun Drawable.toImageBitmap(sizePx: Int): ImageBitmap {
    val width = if (intrinsicWidth > 0) intrinsicWidth else sizePx
    val height = if (intrinsicHeight > 0) intrinsicHeight else sizePx
    val targetW = width.coerceAtMost(sizePx)
    val targetH = height.coerceAtMost(sizePx)
    val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    setBounds(0, 0, canvas.width, canvas.height)
    draw(canvas)
    return bitmap.asImageBitmap()
}

private fun openLSPosedManager(context: Context): Boolean {
    val launchIntent = context.packageManager.getLaunchIntentForPackage(LSPOSED_MANAGER_PACKAGE)
        ?: return false
    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return runCatching {
        context.startActivity(launchIntent)
        true
    }.getOrDefault(false)
}

private fun openTargetAppInfo(context: Context): Boolean {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", PrefsContract.TARGET_PACKAGE, null)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return runCatching {
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}

private fun launchTargetApp(context: Context): Boolean {
    val launchIntent = context.packageManager.getLaunchIntentForPackage(PrefsContract.TARGET_PACKAGE)
        ?: return false
    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return runCatching {
        context.startActivity(launchIntent)
        true
    }.getOrDefault(false)
}
