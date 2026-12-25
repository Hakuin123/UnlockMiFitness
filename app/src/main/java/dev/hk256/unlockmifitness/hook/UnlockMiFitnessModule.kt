package dev.hk256.unlockmifitness.hook

import android.app.ActivityManager
import android.app.Application
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.View
import dev.hk256.unlockmifitness.common.DiagnosticsContract
import dev.hk256.unlockmifitness.common.PrefsContract
import dev.hk256.unlockmifitness.common.WearableDiagnosticsSnapshot
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import java.io.IOException
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 基于 libxposed API 102 的核心模块入口。
 *
 * 设计原则：
 * 1. 绝不全局篡改 RomUtils.isXiaomi() / AppUtil.supportMiuiFunction()，防止触发宿主系统签名校验崩溃、
 *    MIUI 私有权限跳转崩溃或日历私有扩展列读取异常；
 * 2. 采用直接返回值拦截 + ThreadLocal 调用栈局部作用域放行，使品牌伪装严格收敛在目标方法调用链内部；
 * 3. 对外层包裹方法执行 deoptimize，防止 Android ART AOT/JIT 内联导致基础守卫钩子被绕过。
 */
class UnlockMiFitnessModule() : XposedModule() {

    // 使用原生 ThreadLocal 并在归零时立即 remove()，避免残留引用阻碍 API 102 热重载回收旧 ClassLoader
    private val xiaomiScopeDepth = ThreadLocal<Int>()
    private val miuiFuncScopeDepth = ThreadLocal<Int>()
    private val suppressInitForegroundResetDepth = ThreadLocal<Int>()
    private val inGetDeviceZenRulesDepth = ThreadLocal<Int>()
    private val ignoreBatteryOptScopeDepth = ThreadLocal<Int>()
    private val bypassRomGuard = ThreadLocal<Boolean>()

    // B2 勿扰双向同步运行态：防重复注册、防手环与手机互相触发乒乓回环、以及热重载时干净释放资源
    private val zenListenerRegistered = AtomicBoolean(false)
    @Volatile
    private var zenRegisteredAppRef: WeakReference<Application>? = null
    @Volatile
    private var zenBroadcastReceiver: BroadcastReceiver? = null
    @Volatile
    private var zenContentObserver: ContentObserver? = null
    @Volatile
    private var zenSyncExecutor: ExecutorService? = null
    @Volatile
    private var lastKnownPhoneDndState: Boolean? = null
    @Volatile
    private var lastPhoneDndUpdateSec: Int = 0
    @Volatile
    private var suppressPhoneToBandUntilMs: Long = 0L
    @Volatile
    private var suppressedExpectedDndState: Boolean? = null
    @Volatile
    private var nativeZenSyncRomSupported: Boolean? = null

    @Volatile
    private var cachedRemotePrefs: SharedPreferences? = null

    // 运行环境诊断上报通道状态：仅在宿主主进程生效，热重载时统一释放
    private val diagnosticsLock = Any()
    private val diagnosticsReceiverRegistered = AtomicBoolean(false)
    @Volatile
    private var diagnosticsUnloaded: Boolean = false
    @Volatile
    private var diagnosticsRegisteredAppRef: WeakReference<Application>? = null
    @Volatile
    private var diagnosticsRefreshReceiver: BroadcastReceiver? = null
    @Volatile
    private var diagnosticsExecutor: ScheduledExecutorService? = null
    @Volatile
    private var lastDiagnosticsReportElapsedMs: Long = 0L
    @Volatile
    private var lastObservedAppCapabilities: Int? = null

    override fun onModuleLoaded(param: XposedModuleInterface.ModuleLoadedParam) {
        if (param.isSystemServer) {
            // 本模块仅需作用于小米运动健康应用进程，在 system_server 中主动脱离后续回调以节约开销
            detach()
            return
        }
        log(
            Log.INFO,
            TAG,
            "UnlockMiFitness 已注入进程 ${param.processName} (框架: $frameworkName $frameworkVersion, API $apiVersion)"
        )
    }

    override fun onPackageReady(param: XposedModuleInterface.PackageReadyParam) {
        if (param.packageName != PrefsContract.TARGET_PACKAGE) {
            return
        }
        // applicationInfo.processName 恒为清单声明的默认主进程名，需通过 Application.getProcessName() 获取真实子进程名
        val processName = Application.getProcessName()?.takeIf { it.isNotEmpty() } ?: param.packageName
        installAllHooks(param.classLoader, processName)
    }

    override fun onHotReloading(param: XposedModuleInterface.HotReloadingParam): Boolean {
        xiaomiScopeDepth.remove()
        miuiFuncScopeDepth.remove()
        suppressInitForegroundResetDepth.remove()
        inGetDeviceZenRulesDepth.remove()
        ignoreBatteryOptScopeDepth.remove()
        bypassRomGuard.remove()
        unregisterZenModeBridge()
        unregisterDiagnosticsBridge()
        nativeZenSyncRomSupported = null
        lastObservedAppCapabilities = null
        cachedRemotePrefs = null
        return true
    }

    override fun onHotReloaded(param: XposedModuleInterface.HotReloadedParam) {
        val oldHandles = param.oldHookHandles
        val targetClassLoader = oldHandles.firstOrNull()?.executable?.declaringClass?.classLoader
        oldHandles.forEach { it.unhook() }
        if (targetClassLoader != null) {
            log(Log.INFO, TAG, "模块触发热重载，正在进程 ${param.processName} 中重新挂载全部 Hook")
            installAllHooks(targetClassLoader, param.processName)
        }
    }

    private fun installAllHooks(classLoader: ClassLoader, processName: String) {
        installScopeGuards(classLoader)
        installSportVlogHook(classLoader, processName)
        installStrangeCallFilterHooks(classLoader)
        installCalendarSyncHook(classLoader)
        installBatteryFullNotifyHook(classLoader)
        installSleepSnoreHooks(classLoader)
        installZenModeSyncHooks(classLoader)
        installPurifyHooks(classLoader)
        installDiagnosticsHooks(classLoader, processName)
        log(Log.INFO, TAG, "进程 $processName 的解锁与净化钩子挂载完毕")
    }

    /**
     * 挂载基础局部守卫：平时完全透传原方法，仅当外层目标方法开启对应 ThreadLocal 作用域时才局部返回 true。
     */
    private fun installScopeGuards(classLoader: ClassLoader) {
        hookSafely("RomUtils.isXiaomi") {
            val romUtilsClass = Class.forName("com.xiaomi.fitness.common.utils.RomUtils", false, classLoader)
            val isXiaomiMethod = romUtilsClass.getDeclaredMethod("isXiaomi")
            hook(isXiaomiMethod)
                .setId("guard_rom_is_xiaomi")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (bypassRomGuard.get() == true) {
                        return@intercept chain.proceed()
                    }
                    if ((xiaomiScopeDepth.get() ?: 0) > 0 ||
                        isFeatureEnabled(PrefsContract.KEY_FORCE_GLOBAL_XIAOMI, defaultValue = false)
                    ) {
                        true
                    } else {
                        chain.proceed()
                    }
                }
        }

        hookSafely("AppUtil.supportMiuiFunction") {
            val appUtilClass = Class.forName("com.xiaomi.fitness.common.utils.AppUtil", false, classLoader)
            val supportMiuiMethod = appUtilClass.getDeclaredMethod("supportMiuiFunction")
            hook(supportMiuiMethod)
                .setId("guard_app_support_miui_function")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if ((miuiFuncScopeDepth.get() ?: 0) > 0) {
                        true
                    } else {
                        chain.proceed()
                    }
                }
        }
    }

    /**
     * A1：运动 Vlog（运动实时数据叠加录像）
     *
     * 除放行 Dagger 注入阶段的 provideSportCapture 外，还需解决两处真机实测阻断：
     * 1. 蓝牙握手认证（WearAuthV2）直接读取 SharedPreferences 中持久化的旧能力位缓存，未包含 65536 时手环不显示入口；
     * 2. 宿主 SportCaptureComponent.initAppLifeCycleTask 未限定主进程且在 IO 协程异步执行，导致 :device 等子进程启动时
     *    误将多进程 MMKV 中的 isAppForeground 覆盖为 false，使 SportProjectionHandler 误判后台并拒绝拉起录像界面。
     */
    private fun installSportVlogHook(classLoader: ClassLoader, processName: String) {
        runCatching {
            val daggerFactory = Class.forName(
                "com.xiaomi.fitness.sport_capture.manager.a",
                false,
                classLoader
            )
            deoptimize(daggerFactory.getDeclaredMethod("a"))
        }

        hookWithScope(
            label = "A1:SportCaptureManagerModule.provideSportCapture",
            hookId = "a1_provide_sport_capture",
            featureKey = PrefsContract.KEY_SPORT_VLOG,
            scopeDepth = xiaomiScopeDepth
        ) {
            val companionClass = Class.forName(
                "com.xiaomi.fitness.sport_capture.manager.SportCaptureManagerModule\$Companion",
                false,
                classLoader
            )
            companionClass.getDeclaredMethod("provideSportCapture")
        }

        // 实时修正业务层汇总的整数能力位掩码，保证 MainActivity.onResume 触发 updateCapabilities 时立即向手环同步最新开关状态
        hookSafely("A1:CapabilityManagerImpl.getCapabilitiesInt") {
            runCatching {
                val helperClass = Class.forName(
                    "com.xiaomi.fitness.devicesettings.DeviceSettingHelperImpl",
                    false,
                    classLoader
                )
                deoptimize(helperClass.getDeclaredMethod("updateCapabilities"))
            }
            val implClass = Class.forName(
                "com.mi.fitness.capability.CapabilityManagerImpl",
                false,
                classLoader
            )
            val method = implClass.getDeclaredMethod("getCapabilitiesInt")
            hook(method)
                .setId("a1_capability_manager_impl_int")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val raw = (chain.proceed() as? Int) ?: 0
                    applyCapabilityBits(raw)
                }
        }

        // 修正底层 BLE 认证握手直接读取的持久化能力位，消除历史配对缓存未含 65536 / 1048576 导致手环隐藏入口的问题
        hookSafely("A1:WearCoreCapabilityManager.getAppCapabilities") {
            runCatching {
                val wearApiCallClass = Class.forName(
                    "com.xiaomi.wearable.wear.api.WearApiCall",
                    false,
                    classLoader
                )
                deoptimize(wearApiCallClass.getDeclaredMethod("getAppCapability"))
            }
            val coreCapClass = Class.forName(
                "com.xiaomi.wearable.core.CapabilityManager",
                false,
                classLoader
            )
            val method = coreCapClass.getDeclaredMethod("getAppCapabilities")
            hook(method)
                .setId("a1_wear_core_get_app_capabilities")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val raw = (chain.proceed() as? Int) ?: 0
                    applyCapabilityBits(raw)
                }
        }

        // 修复宿主多进程及异步协程竞态把 isAppForeground 误覆盖为 false 的缺陷
        hookSafely("A1:SportCaptureForegroundStateFix") {
            val prefClass = Class.forName(
                "com.xiaomi.fitness.sport_capture.app_lifecycle.SportCapturePreference",
                false,
                classLoader
            )
            val setForegroundMethod = prefClass.getDeclaredMethod("setAppForeground", Boolean::class.javaPrimitiveType)
            val isForegroundMethod = prefClass.getDeclaredMethod("isAppForeground")

            runCatching {
                val handlerClass = Class.forName(
                    "com.xiaomi.fitness.sport_capture.SportProjectionHandler",
                    false,
                    classLoader
                )
                deoptimize(findMethodByNameAndArity(handlerClass, "handlePacket", 3))
            }
            runCatching {
                val lifeUtilsClass = Class.forName(
                    "com.xiaomi.fitness.sport_capture.utils.LifeCycleUtils",
                    false,
                    classLoader
                )
                deoptimize(lifeUtilsClass.getDeclaredMethod("isAppForeground"))
            }

            hook(setForegroundMethod)
                .setId("a1_sport_capture_set_foreground")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if ((suppressInitForegroundResetDepth.get() ?: 0) > 0) {
                        return@intercept null
                    }
                    chain.proceed()
                }

            hook(isForegroundMethod)
                .setId("a1_sport_capture_is_foreground")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val recorded = (chain.proceed() as? Boolean) ?: false
                    if (recorded || !isFeatureEnabled(PrefsContract.KEY_SPORT_VLOG)) {
                        recorded
                    } else {
                        // 当 MMKV 记录值因生命周期计数偏差为 false 时，兜底核验系统级进程前台状态，避免误拒手环拍摄请求
                        isHostAppInForeground(classLoader)
                    }
                }

            val initLambdaClass = Class.forName(
                "com.xiaomi.fitness.sport_capture.SportCaptureComponent\$initAppLifeCycleTask\$1",
                false,
                classLoader
            )
            val invokeSuspendMethod = initLambdaClass.getDeclaredMethod("invokeSuspend", Any::class.java)
            deoptimize(invokeSuspendMethod)
            hook(invokeSuspendMethod)
                .setId("a1_sport_capture_init_lifecycle_task")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (!isFeatureEnabled(PrefsContract.KEY_SPORT_VLOG)) {
                        return@intercept chain.proceed()
                    }
                    // 拦截初始化协程内的无条件 setAppForeground(false)，防止 :device 子进程晚启动时冲掉主进程的前台标记
                    enterScope(suppressInitForegroundResetDepth)
                    val result = try {
                        chain.proceed()
                    } finally {
                        exitScope(suppressInitForegroundResetDepth)
                    }
                    if (processName == PrefsContract.TARGET_PACKAGE) {
                        runCatching {
                            // 延后至生命周期协程实际执行时再读取 INSTANCE，避免在 onPackageReady 阶段过早触发宿主单例 <clinit>
                            val prefInstance = prefClass.getDeclaredField("INSTANCE").get(null)
                            setForegroundMethod.invoke(prefInstance, isHostAppInForeground(classLoader))
                        }
                    }
                    result
                }
        }
    }

    /**
     * A2：来电提醒「陌生来电不提醒」开关显隐与蓝牙来电过滤
     */
    private fun installStrangeCallFilterHooks(classLoader: ClassLoader) {
        hookWithScope(
            label = "A2:BaseCallNotifyFragment.onViewCreated",
            hookId = "a2_call_notify_fragment_view_created",
            featureKey = PrefsContract.KEY_STRANGE_CALL_FILTER,
            scopeDepth = xiaomiScopeDepth
        ) {
            val fragmentClass = Class.forName(
                "com.xiaomi.fitness.notify.callnotify.BaseCallNotifyFragment",
                false,
                classLoader
            )
            fragmentClass.getDeclaredMethod("onViewCreated", View::class.java, Bundle::class.java)
        }

        hookWithScope(
            label = "A2:BleNotifyModel.alertCall",
            hookId = "a2_ble_notify_alert_call",
            featureKey = PrefsContract.KEY_STRANGE_CALL_FILTER,
            scopeDepth = xiaomiScopeDepth
        ) {
            val bleNotifyClass = Class.forName(
                "com.xiaomi.fitness.notify.BleNotifyModel",
                false,
                classLoader
            )
            findMethodByNameAndArity(bleNotifyClass, "alertCall", 3)
        }
    }

    /**
     * A3：全品牌同步手机日历 / 日程
     * 仅令 isCalendarSyncAndroidVersion() 返回 true，不篡改 RomUtils.isXiaomi()，
     * 从而确保 CalendarUtils 继续使用标准 Android CalendarContract 而非小米私有扩展列。
     */
    private fun installCalendarSyncHook(classLoader: ClassLoader) {
        hookSafely("A3:DeviceSettingsSyncHelperImpl.isCalendarSyncAndroidVersion") {
            val helperClass = Class.forName(
                "com.xiaomi.fitness.devicesettings.di.DeviceSettingsSyncHelperImpl",
                false,
                classLoader
            )
            val method = helperClass.getDeclaredMethod("isCalendarSyncAndroidVersion")
            hook(method)
                .setId("a3_calendar_sync_android_version")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (isFeatureEnabled(PrefsContract.KEY_CALENDAR_SYNC)) {
                        true
                    } else {
                        chain.proceed()
                    }
                }
        }
    }

    /**
     * A4：手环充满电手机端通知提醒
     * 第三个参数 packet 为混淆类（如 vxu），按方法名 handlePacket 与参数个数 3 匹配以增强跨版本兼容性。
     */
    private fun installBatteryFullNotifyHook(classLoader: ClassLoader) {
        hookWithScope(
            label = "A4:DeviceSettingsComponent.batteryDataHandler.handlePacket",
            hookId = "a4_battery_full_handle_packet",
            featureKey = PrefsContract.KEY_BATTERY_FULL_NOTIFY,
            scopeDepth = xiaomiScopeDepth
        ) {
            val handlerClass = Class.forName(
                "com.xiaomi.fitness.devicesettings.DeviceSettingsComponent\$batteryDataHandler\$1",
                false,
                classLoader
            )
            findMethodByNameAndArity(handlerClass, "handlePacket", 3)
        }
    }

    /**
     * A5：睡眠鼾声/梦话监测与波形分析
     * 覆盖支持判定、:device 进程后台初始化、MIUI 自启动/省电精灵权限死锁放行、RN 波形提取与录音权限横幅。
     */
    private fun installSleepSnoreHooks(classLoader: ClassLoader) {
        hookSafely("A5:SleepTracerImpl.isSupport") {
            val tracerClass = Class.forName(
                "com.xiaomi.fitness.sleep.trace.SleepTracerImpl",
                false,
                classLoader
            )
            // 防止 ART 将短小的 isSupport() 内联进同类的 isEnable() / isDeepLightSleepDetectionEnable() 或 ViewModel 中
            runCatching { deoptimize(tracerClass.getDeclaredMethod("isEnable")) }
            runCatching { deoptimize(tracerClass.getDeclaredMethod("isDeepLightSleepDetectionEnable")) }
            runCatching {
                val loadConfigLambda = Class.forName(
                    "com.xiaomi.fitness.health.sleep.ui.setting.SleepSettingViewModel\$loadSleepSettingConfig\$1",
                    false,
                    classLoader
                )
                deoptimize(loadConfigLambda.getDeclaredMethod("invokeSuspend", Any::class.java))
            }

            val isSupportMethod = tracerClass.getDeclaredMethod("isSupport")
            hook(isSupportMethod)
                .setId("a5_sleep_tracer_is_support")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (isFeatureEnabled(PrefsContract.KEY_SLEEP_SNORE)) {
                        true
                    } else {
                        chain.proceed()
                    }
                }
        }

        // v3.62.0 睡眠设置页由 React Native 渲染，JS 侧依赖 CommonBridgeModule.getConstants() 中的 IsMiui / isXiaomi，
        // 以及 RNDeviceModule 的 brand / getSystemManufacturerSync()（供 isXiaomiPhone() 判断）展示鼾声监测入口
        hookSafely("A5:CommonBridgeModule.getConstants") {
            val bridgeClass = Class.forName(
                "com.xiaomi.wearable.yrn.modules.CommonBridgeModule",
                false,
                classLoader
            )
            val getConstantsMethod = bridgeClass.getDeclaredMethod("getConstants")
            hook(getConstantsMethod)
                .setId("a5_yrn_common_bridge_constants")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val result = chain.proceed()
                    if (isFeatureEnabled(PrefsContract.KEY_SLEEP_SNORE) && result is MutableMap<*, *>) {
                        @Suppress("UNCHECKED_CAST")
                        val map = result as MutableMap<String, Any?>
                        map["IsMiui"] = true
                        map["isXiaomi"] = true
                    }
                    result
                }
        }

        hookSafely("A5:RNDeviceModule.getConstants") {
            val rnDeviceClass = Class.forName(
                "com.learnium.RNDeviceInfo.RNDeviceModule",
                false,
                classLoader
            )
            val getConstantsMethod = rnDeviceClass.getDeclaredMethod("getConstants")
            hook(getConstantsMethod)
                .setId("a5_rn_device_constants")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val result = chain.proceed()
                    if (isFeatureEnabled(PrefsContract.KEY_SLEEP_SNORE) && result is MutableMap<*, *>) {
                        @Suppress("UNCHECKED_CAST")
                        val map = result as MutableMap<String, Any?>
                        val brand = map["brand"] as? String
                        if (brand == null || !brand.contains("xiaomi", ignoreCase = true)) {
                            map["brand"] = "Xiaomi"
                        }
                    }
                    result
                }
        }

        hookSafely("A5:RNDeviceModule.getSystemManufacturerSync") {
            val rnDeviceClass = Class.forName(
                "com.learnium.RNDeviceInfo.RNDeviceModule",
                false,
                classLoader
            )
            val getManufacturerMethod = rnDeviceClass.getDeclaredMethod("getSystemManufacturerSync")
            hook(getManufacturerMethod)
                .setId("a5_rn_device_manufacturer")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val manufacturer = chain.proceed() as? String
                    if (isFeatureEnabled(PrefsContract.KEY_SLEEP_SNORE) &&
                        (manufacturer == null || !manufacturer.contains("xiaomi", ignoreCase = true))
                    ) {
                        "Xiaomi"
                    } else {
                        manufacturer
                    }
                }
        }

        hookWithScope(
            label = "A5:MiuiFunctionComponent.initMiuiFun",
            hookId = "a5_miui_func_init_sleep_trace",
            featureKey = PrefsContract.KEY_SLEEP_SNORE,
            scopeDepth = miuiFuncScopeDepth
        ) {
            val componentClass = Class.forName(
                "com.xiaomi.fitness.MiuiFunctionComponent",
                false,
                classLoader
            )
            componentClass.getDeclaredMethod("initMiuiFun", Application::class.java)
        }

        // 非小米手机不存在 MIUI AppOps 自启动项（10008），原逻辑恒返回 false 会导致鼾声监测引导页按钮永久置灰
        hookSafely("A5:SleepAutoStartBypass") {
            runCatching {
                val vmClass = Class.forName(
                    "com.xiaomi.fitness.health.sleep.ui.setting.SleepSettingViewModel",
                    false,
                    classLoader
                )
                deoptimize(vmClass.getDeclaredMethod("updateAllPermissionStatus", Context::class.java))
            }
            runCatching {
                val sleepPermUtilClass = Class.forName(
                    "com.xiaomi.fitness.health.sleep.ui.setting.util.SleepPermissionSettingUtil",
                    false,
                    classLoader
                )
                deoptimize(sleepPermUtilClass.getDeclaredMethod("getAutoStartEnabled"))
            }
            runCatching {
                val rnAutoStartLambda = Class.forName(
                    "com.xiaomi.wearable.yrn.components.sleep.YRNSleepSnoreModule\$getAutoStartEnabled\$1",
                    false,
                    classLoader
                )
                deoptimize(rnAutoStartLambda.getDeclaredMethod("invokeSuspend", Any::class.java))
            }

            val autoStarterClass = Class.forName(
                "com.xiaomi.fitness.auto.start.AutoStarterImpl",
                false,
                classLoader
            )
            val canAutoStartMethod = autoStarterClass.getDeclaredMethod("canAutoStart", Context::class.java)
            hook(canAutoStartMethod)
                .setId("a5_auto_starter_can_auto_start")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val granted = (chain.proceed() as? Boolean) ?: false
                    if (granted || !isFeatureEnabled(PrefsContract.KEY_SLEEP_SNORE)) {
                        granted
                    } else {
                        true
                    }
                }
        }

        // 非小米手机不存在 content://com.miui.powerkeeper.configure，原查询返回 -1（LEVEL_INVALID）会阻断开启流程；
        // 仅当原结果为 -1 时修正为 0（LEVEL_NO_RESTRICT），不影响真实 MIUI 系统上的省电级别判断
        installPowerKeeperFallbackHook(
            classLoader = classLoader,
            className = "com.xiaomi.fitness.health.BackgroundRestrictionUtil",
            hookId = "a5_health_bg_restriction_level"
        )
        installPowerKeeperFallbackHook(
            classLoader = classLoader,
            className = "com.xiaomi.fitness.sleep.trace.util.BackgroundRestrictionUtil",
            hookId = "a5_trace_bg_restriction_level"
        )

        hookWithScope(
            label = "A5:YRNSleepSnoreModule.getWaveform",
            hookId = "a5_yrn_sleep_snore_get_waveform",
            featureKey = PrefsContract.KEY_SLEEP_SNORE,
            scopeDepth = xiaomiScopeDepth
        ) {
            val yrnSnoreClass = Class.forName(
                "com.xiaomi.wearable.yrn.components.sleep.YRNSleepSnoreModule",
                false,
                classLoader
            )
            findMethodByNameAndArity(yrnSnoreClass, "getWaveform", 3)
        }

        hookWithScope(
            label = "A5:SleepDayItemFragment.upDateSleepAudioInstruction",
            hookId = "a5_sleep_day_audio_instruction",
            featureKey = PrefsContract.KEY_SLEEP_SNORE,
            scopeDepth = xiaomiScopeDepth
        ) {
            val sleepDayClass = Class.forName(
                "com.xiaomi.fitness.health.sleep.ui.SleepDayItemFragment",
                false,
                classLoader
            )
            sleepDayClass.getDeclaredMethod("upDateSleepAudioInstruction")
        }
    }

    private fun installPowerKeeperFallbackHook(
        classLoader: ClassLoader,
        className: String,
        hookId: String
    ) {
        hookSafely("A5:$className.queryRestrictionLevel") {
            val utilClass = Class.forName(className, false, classLoader)
            runCatching {
                deoptimize(utilClass.getDeclaredMethod("isNoRestrictedLevel", Context::class.java, String::class.java))
            }
            runCatching {
                val rnQueryLambda = Class.forName(
                    "com.xiaomi.wearable.yrn.components.sleep.YRNSleepSnoreModule\$queryRestrictionLevel\$1",
                    false,
                    classLoader
                )
                deoptimize(rnQueryLambda.getDeclaredMethod("invokeSuspend", Any::class.java))
            }
            val queryMethod = utilClass.getDeclaredMethod(
                "queryRestrictionLevel",
                Context::class.java,
                String::class.java
            )
            hook(queryMethod)
                .setId(hookId)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val level = (chain.proceed() as? Int) ?: LEVEL_INVALID
                    if (level == LEVEL_INVALID && isFeatureEnabled(PrefsContract.KEY_SLEEP_SNORE)) {
                        LEVEL_NO_RESTRICT
                    } else {
                        level
                    }
                }
        }
    }

    /**
     * B2：勿扰模式双向同步
     *
     * 宿主新版规则级勿扰同步（ZenModeSyncHelper，能力位 1048576）原本通过反射 HyperOS 私有类
     * android.app.ExtraNotificationManager 与私有广播 miui.intent.action.ZEN_RULE_CHANGED 实现。
     * 此处用标准 Android NotificationManager + ACTION_INTERRUPTION_FILTER_CHANGED / Settings.Global("zen_mode")
     * 对齐其蓝牙协议（manual_zen_rule），从而在非小米手机上重建手机 <-> 手环双向实时同步。
     */
    private fun installZenModeSyncHooks(classLoader: ClassLoader) {
        val helperClass = runCatching {
            Class.forName(
                "com.xiaomi.fitness.devicesettings.common.zenmode.ZenModeSyncHelper",
                false,
                classLoader
            )
        }.getOrElse { t ->
            log(Log.WARN, TAG, "未找到 ZenModeSyncHelper，跳过 B2 挂载", t)
            return
        }

        // 1. 放行 ROM 支持检测，使 ZenRuleSyncModule 上报 1048576 且 FeatureItemModule 展示「勿扰模式」设置入口
        hookSafely("B2:ZenModeSyncHelper.isSupportZenSyncRom") {
            runCatching {
                val moduleClass = Class.forName(
                    "com.xiaomi.fitness.devicesettings.di.ZenRuleSyncModule",
                    false,
                    classLoader
                )
                deoptimize(moduleClass.getDeclaredMethod("provideZenRuleModule"))
            }
            runCatching {
                deoptimize(helperClass.getDeclaredMethod("isSupportZenRuleSync", Context::class.java))
            }
            runCatching {
                val componentClass = Class.forName(
                    "com.xiaomi.fitness.devicesettings.DeviceSettingsComponent",
                    false,
                    classLoader
                )
                deoptimize(componentClass.getDeclaredMethod("initDeviceDataHandler"))
            }
            val method = helperClass.getDeclaredMethod("isSupportZenSyncRom", Context::class.java)
            hook(method)
                .setId("b2_is_support_zen_sync_rom")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val nativeSupported = (chain.proceed() as? Boolean) ?: false
                    nativeZenSyncRomSupported = nativeSupported
                    nativeSupported || isFeatureEnabled(PrefsContract.KEY_ZEN_MODE_SYNC)
                }
        }

        // 2. 在非原生 HyperOS 设备上，宿主注册 MIUI 勿扰广播时挂载标准 Android 勿扰广播与 Settings.Global("zen_mode") 监听
        hookSafely("B2:ZenModeSyncHelper.registerZenModeListener") {
            val method = helperClass.getDeclaredMethod("registerZenModeListener")
            hook(method)
                .setId("b2_register_zen_mode_listener")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val result = chain.proceed()
                    if (isFeatureEnabled(PrefsContract.KEY_ZEN_MODE_SYNC) &&
                        !isNativeZenSyncRom(resolveHostApplication(classLoader))
                    ) {
                        registerStandardZenModeBridge(classLoader, helperClass)
                    }
                    result
                }
        }

        // 3. 手机 -> 手环（非原生 HyperOS 路径 B）：用标准 NotificationManager 替代 ExtraNotificationManager.isManualRuleActive()
        hookSafely("B2:ZenModeSyncHelper.isManualRuleActiveWithReflection") {
            runCatching {
                deoptimize(helperClass.getDeclaredMethod("setZenRule", Context::class.java))
            }
            val method = helperClass.getDeclaredMethod("isManualRuleActiveWithReflection")
            hook(method)
                .setId("b2_is_manual_rule_active")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val app = resolveHostApplication(classLoader)
                    if (!isFeatureEnabled(PrefsContract.KEY_ZEN_MODE_SYNC) || isNativeZenSyncRom(app)) {
                        return@intercept chain.proceed()
                    }
                    if (app == null) return@intercept false
                    val active = isPhoneDndActive(app)
                    lastKnownPhoneDndState = active
                    active
                }
        }

        // 4. 手机 -> 手环（非原生 HyperOS 路径 B）：屏蔽 ExtraNotificationManager.getMiuiAutomaticZenRules() 反射异常
        hookSafely("B2:ZenModeSyncHelper.getMiuiZenRules") {
            val method = helperClass.getDeclaredMethod("getMiuiZenRules", Context::class.java)
            hook(method)
                .setId("b2_get_miui_zen_rules")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val context = (chain.args.firstOrNull() as? Context) ?: resolveHostApplication(classLoader)
                    if (isFeatureEnabled(PrefsContract.KEY_ZEN_MODE_SYNC) && !isNativeZenSyncRom(context)) {
                        ArrayList<Any>()
                    } else {
                        chain.proceed()
                    }
                }
        }

        // 5. 手机 -> 手环（非原生 HyperOS 路径 B）：非小米系统缺少 manual_zen_mode_last_update_time，补全有效秒级时间戳
        hookSafely("B2:ZenModeSyncHelper.syncZenRule") {
            val method = findMethodByNameAndArity(helperClass, "syncZenRule", 1)
            hook(method)
                .setId("b2_sync_zen_rule_timestamp")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (isFeatureEnabled(PrefsContract.KEY_ZEN_MODE_SYNC) &&
                        !isNativeZenSyncRom(resolveHostApplication(classLoader))
                    ) {
                        val rules = chain.args.firstOrNull() as? List<*>
                        if (rules != null) {
                            patchManualRuleTimestamp(rules)
                        }
                    }
                    chain.proceed()
                }
        }

        // 6. 标记蓝牙重连/开启开关时的初始化拉取（getDeviceZenRules），以便区分“初始化拉取”与“手环端主动切换”
        hookSafely("B2:ZenModeSyncHelper.getDeviceZenRules.onSuccess") {
            val onSuccessClass = Class.forName(
                "com.xiaomi.fitness.devicesettings.common.zenmode.ZenModeSyncHelper\$getDeviceZenRules\$1\$onSuccess\$1",
                false,
                classLoader
            )
            val method = onSuccessClass.getDeclaredMethod("invokeSuspend", Any::class.java)
            deoptimize(method)
            hook(method)
                .setId("b2_get_device_zen_rules_scope")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    enterScope(inGetDeviceZenRulesDepth)
                    try {
                        chain.proceed()
                    } finally {
                        exitScope(inGetDeviceZenRulesDepth)
                    }
                }
        }

        // 7. 手环 -> 手机（非原生 HyperOS 路径 B）：解析手环上报的规则包（efs.a），调用标准 NotificationManager.setInterruptionFilter()
        hookSafely("B2:ZenModeSyncHelper.handleDeviceZenRule") {
            val method = findMethodByNameAndArity(helperClass, "handleDeviceZenRule", 2)
            hook(method)
                .setId("b2_handle_device_zen_rule")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val context = (chain.args.getOrNull(0) as? Context) ?: resolveHostApplication(classLoader)
                    if (!isFeatureEnabled(PrefsContract.KEY_ZEN_MODE_SYNC) || isNativeZenSyncRom(context)) {
                        return@intercept chain.proceed()
                    }
                    val ruleListPacket = chain.args.getOrNull(1)
                    if (context != null && ruleListPacket != null) {
                        applyBandZenRulesToPhone(context, ruleListPacket)
                    }
                    null
                }
        }

        // 8. 关闭「与手机同步」时（非原生 HyperOS 路径 B），拦截原方法对 ExtraNotificationManager.updateZenRules 的反射
        hookSafely("B2:ZenModeSyncHelper.removeDeviceZenRule") {
            val method = helperClass.getDeclaredMethod("removeDeviceZenRule", Context::class.java)
            hook(method)
                .setId("b2_remove_device_zen_rule")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val context = (chain.args.firstOrNull() as? Context) ?: resolveHostApplication(classLoader)
                    if (isFeatureEnabled(PrefsContract.KEY_ZEN_MODE_SYNC) && !isNativeZenSyncRom(context)) {
                        null
                    } else {
                        chain.proceed()
                    }
                }
        }

        // 9. 路径 A 回退（Android 15+ 且穿戴设备不支持规则同步能力位 capabilityV3 & 4，但支持 quiet_mode 2/23）：
        //    放行 ZenUtils.isSupportZenMode 以恢复设置入口、引导页开关、连接同步与 2/42 开关回调
        hookSafely("B2:ZenUtils.isSupportZenMode") {
            val zenUtilsClass = Class.forName(
                "com.xiaomi.fitness.devicesettings.utils.ZenUtils",
                false,
                classLoader
            )
            val wearableModelClass = Class.forName(
                "com.xiaomi.fitness.device.manager.export.WearableDeviceModel",
                false,
                classLoader
            )
            runCatching {
                deoptimize(findMethodByNameAndArity(zenUtilsClass, "isSupportZenMode\$default", 4))
            }
            runCatching {
                deoptimize(zenUtilsClass.getDeclaredMethod("postSetZenMode", Boolean::class.javaPrimitiveType))
            }
            runCatching {
                val featureModuleClass = Class.forName(
                    "com.xiaomi.fitness.devicesettings.di.FeatureItemModule",
                    false,
                    classLoader
                )
                deoptimize(
                    featureModuleClass.getDeclaredMethod("provideZenModeItem\$lambda\$102", wearableModelClass)
                )
            }
            val method = zenUtilsClass.getDeclaredMethod("isSupportZenMode", wearableModelClass)
            hook(method)
                .setId("b2_zen_utils_is_support_zen_mode")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val supported = (chain.proceed() as? Boolean) ?: false
                    if (supported || !isFeatureEnabled(PrefsContract.KEY_ZEN_MODE_SYNC)) {
                        supported
                    } else {
                        shouldUseZenPathAFallback(classLoader, chain.args.firstOrNull())
                    }
                }
        }

        // 10. 路径 A 手环 -> 手机（2/23）：原生 HyperOS 上改走 ExtraNotificationManager.updateZenRules 避免 SDK 35+ 隐式规则；
        //     非小米设备上继续走标准 setInterruptionFilter 并开启回环抑制窗口
        hookSafely("B2:ZenUtils.postSetZenMode") {
            val zenUtilsClass = Class.forName(
                "com.xiaomi.fitness.devicesettings.utils.ZenUtils",
                false,
                classLoader
            )
            val method = zenUtilsClass.getDeclaredMethod("postSetZenMode", Boolean::class.javaPrimitiveType)
            hook(method)
                .setId("b2_zen_utils_post_set_zen_mode")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (!isFeatureEnabled(PrefsContract.KEY_ZEN_MODE_SYNC) ||
                        !shouldUseZenPathAFallback(classLoader, null)
                    ) {
                        return@intercept chain.proceed()
                    }
                    val isOpen = (chain.args.firstOrNull() as? Boolean) ?: false
                    val app = resolveHostApplication(classLoader)
                    if (app != null && isNativeZenSyncRom(app)) {
                        setPhoneManualZenViaHyperOs(classLoader, app, isOpen)
                        null
                    } else {
                        suppressedExpectedDndState = isOpen
                        suppressPhoneToBandUntilMs = SystemClock.elapsedRealtime() + ZEN_LOOP_SUPPRESS_MS
                        lastKnownPhoneDndState = isOpen
                        chain.proceed()
                    }
                }
        }

        // 11. 路径 A 手机 -> 手环（原生 HyperOS）：路径 B 的 ZEN_RULE_CHANGED 广播到达时，驱动路径 A 的 contentObserver 发 2/23
        hookSafely("B2:ZenModeSyncReceiver.onReceive") {
            val receiverClass = Class.forName(
                "com.xiaomi.fitness.devicesettings.common.zenmode.ZenModeSyncHelper\$mZenModeSyncReceiver\$1",
                false,
                classLoader
            )
            val method = receiverClass.getDeclaredMethod("onReceive", Context::class.java, Intent::class.java)
            hook(method)
                .setId("b2_zen_rule_receiver_path_a_bridge")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val result = chain.proceed()
                    val context = (chain.args.getOrNull(0) as? Context) ?: resolveHostApplication(classLoader)
                    val intent = chain.args.getOrNull(1) as? Intent
                    if (isFeatureEnabled(PrefsContract.KEY_ZEN_MODE_SYNC) &&
                        isNativeZenSyncRom(context) &&
                        intent?.action == ACTION_MIUI_ZEN_RULE_CHANGED &&
                        isCurrentDeviceConnected(classLoader) &&
                        shouldUseZenPathAFallback(classLoader, null)
                    ) {
                        triggerZenUtilsObserver(classLoader)
                    }
                    result
                }
        }
    }

    /**
     * P0-P4：应用净化（开屏广告、首页底部广告、设备页广告、防断连保护红点、表盘市场红点）
     */
    private fun installPurifyHooks(classLoader: ClassLoader) {
        installSplashAdPurifyHooks(classLoader)
        installRnNetworkPurifyHook(classLoader)
        installNativeBannerPurifyHooks(classLoader)
        installKeepAliveRedDotPurifyHooks(classLoader)
        installDialMarketRedDotPurifyHooks(classLoader)
    }

    /**
     * 屏蔽启动开屏广告（SplashAdActivity）并跳过后台广告配置与素材预下载。
     * 在 SplashActivity 决定跳转目标前直接使 checkShowSplashAdEnable() 返回 false，
     * 既可零闪烁直达主界面，又完整保留 bindNew 等正常路由参数。
     */
    private fun installSplashAdPurifyHooks(classLoader: ClassLoader) {
        hookSafely("Purify:SplashAdPreference.checkShowSplashAdEnable") {
            runCatching {
                val startNextLambda = Class.forName(
                    "com.xiaomi.fitness.login.SplashActivity\$startNextActivity\$1",
                    false,
                    classLoader
                )
                deoptimize(startNextLambda.getDeclaredMethod("invokeSuspend", Any::class.java))
            }
            val prefClass = Class.forName(
                "com.xiaomi.fitness.login.ad.SplashAdPreference",
                false,
                classLoader
            )
            val checkShowMethod = prefClass.getDeclaredMethod("checkShowSplashAdEnable")
            hook(checkShowMethod)
                .setId("purify_splash_ad_check_show")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (isFeatureEnabled(PrefsContract.KEY_HIDE_SPLASH_AD)) {
                        false
                    } else {
                        chain.proceed()
                    }
                }
        }

        hookSafely("Purify:SplashAdImpl.checkRefreshSplashInfo") {
            runCatching {
                val init1Lambda = Class.forName(
                    "com.xiaomi.fitness.login.ad.SplashComponent\$initSplash\$1\$1",
                    false,
                    classLoader
                )
                deoptimize(init1Lambda.getDeclaredMethod("invokeSuspend", Any::class.java))
            }
            runCatching {
                val init2Lambda = Class.forName(
                    "com.xiaomi.fitness.login.ad.SplashComponent\$initSplash\$2\$1",
                    false,
                    classLoader
                )
                deoptimize(init2Lambda.getDeclaredMethod("invokeSuspend", Any::class.java))
            }
            val implClass = Class.forName(
                "com.xiaomi.fitness.login.ad.SplashAdImpl",
                false,
                classLoader
            )
            val checkRefreshMethod = implClass.getDeclaredMethod(
                "checkRefreshSplashInfo",
                Boolean::class.javaPrimitiveType
            )
            hook(checkRefreshMethod)
                .setId("purify_splash_ad_check_refresh")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (isFeatureEnabled(PrefsContract.KEY_HIDE_SPLASH_AD)) {
                        false
                    } else {
                        chain.proceed()
                    }
                }
        }
    }

    /**
     * 拦截 React Native 首页（HealthHome）的运营广告请求。
     *
     * NetworkingModule.sendRequest 对 sendRequestInternal 包裹了 try-catch 并回调 JS 网络失败事件，
     * 因此此处必须使用 ExceptionMode.PASSTHROUGH 透传受控 IOException，避免 PROTECTIVE 模式吞掉异常回退原方法；
     * 首页 OperationalBanner 捕获失败后返回空列表，无多余留白。
     */
    private fun installRnNetworkPurifyHook(classLoader: ClassLoader) {
        hookSafely("Purify:NetworkingModule.sendRequestInternal") {
            val networkingClass = Class.forName(
                "com.facebook.react.modules.network.NetworkingModule",
                false,
                classLoader
            )
            runCatching {
                deoptimize(findMethodByNameAndArity(networkingClass, "sendRequest", 9))
            }
            val sendInternalMethod = findMethodByNameAndArity(networkingClass, "sendRequestInternal", 9)
            hook(sendInternalMethod)
                .setId("purify_rn_networking_send_request")
                .setExceptionMode(XposedInterface.ExceptionMode.PASSTHROUGH)
                .intercept { chain ->
                    val shouldBlock = runCatching {
                        val url = chain.args.getOrNull(1) as? String ?: return@runCatching false
                        url.contains(RN_PATH_BANNER_LIST) &&
                            isFeatureEnabled(PrefsContract.KEY_HIDE_HOME_BANNER)
                    }.getOrDefault(false)

                    if (shouldBlock) {
                        throw IOException("Blocked by UnlockMiFitness")
                    }
                    chain.proceed()
                }
        }
    }

    /**
     * 拦截设备页原生广告 Banner 与首页旧版原生 OperationalBannerAdapter（兜底）。
     */
    private fun installNativeBannerPurifyHooks(classLoader: ClassLoader) {
        hookSafely("Purify:DeviceTabV4ViewModel.fillBannerList") {
            val vmClass = Class.forName(
                "com.xiaomi.fitness.device.manager.ui.tab.DeviceTabV4ViewModel",
                false,
                classLoader
            )
            runCatching { deoptimize(vmClass.getDeclaredMethod("addBannerItemWhenHasDevice")) }
            runCatching { deoptimize(vmClass.getDeclaredMethod("addBannerItemWhenNoDevice")) }
            val fillBannerMethod = findMethodByNameAndArity(vmClass, "fillBannerList", 3)
            hook(fillBannerMethod)
                .setId("purify_device_tab_fill_banner")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (isFeatureEnabled(PrefsContract.KEY_HIDE_DEVICE_BANNER)) {
                        null
                    } else {
                        chain.proceed()
                    }
                }
        }

        hookSafely("Purify:OperationalBannerAdapter.bindData") {
            val adapterClass = Class.forName(
                "com.xiaomi.fitness.homepage.banner.OperationalBannerAdapter",
                false,
                classLoader
            )
            val bindDataMethod = adapterClass.getDeclaredMethod("bindData", List::class.java)
            hook(bindDataMethod)
                .setId("purify_home_native_banner_bind")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (isFeatureEnabled(PrefsContract.KEY_HIDE_HOME_BANNER)) {
                        chain.proceed(arrayOf(emptyList<Any>()))
                    } else {
                        chain.proceed()
                    }
                }
        }
    }

    /**
     * 隐藏「设备 -> 系统设置 -> 手环防断连保护」红点，以及底部「设备」Tab 上由防断连引起的红点。
     * 仅屏蔽 TabContentItem type=9（系统设置入口）与 type=112（防断连保护），不影响固件更新红点与正常点击跳转。
     */
    private fun installKeepAliveRedDotPurifyHooks(classLoader: ClassLoader) {
        hookSafely("Purify:TabContentItem.getRightTextWithDot") {
            val itemClass = Class.forName(
                "com.xiaomi.fitness.device.manager.export.bean.TabContentItem",
                false,
                classLoader
            )
            val getTypeMethod = itemClass.getDeclaredMethod("getType")
            val getDotMethod = itemClass.getDeclaredMethod("getRightTextWithDot")
            hook(getDotMethod)
                .setId("purify_keep_alive_tab_item_dot")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val item = chain.thisObject
                    if (item != null && isFeatureEnabled(PrefsContract.KEY_HIDE_KEEP_ALIVE_RED_DOT)) {
                        val type = runCatching { getTypeMethod.invoke(item) as? Int }.getOrNull()
                        if (type == TAB_ITEM_TYPE_SYSTEM_SETTINGS || type == TAB_ITEM_TYPE_KEEP_ALIVE) {
                            return@intercept null
                        }
                    }
                    chain.proceed()
                }
        }

        // 在 MainActivity.refreshDeviceTabIcon 局部作用域内放行电池优化检测，
        // 避免直接 Hook 混淆工具类，且与表盘市场红点在底部设备 Tab 上保持独立控制
        hookSafely("Purify:PowerManager.isIgnoringBatteryOptimizations") {
            val method = PowerManager::class.java.getDeclaredMethod(
                "isIgnoringBatteryOptimizations",
                String::class.java
            )
            hook(method)
                .setId("purify_keep_alive_battery_opt_scope")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if ((ignoreBatteryOptScopeDepth.get() ?: 0) > 0) {
                        true
                    } else {
                        chain.proceed()
                    }
                }
        }

        hookWithScope(
            label = "Purify:MainActivity.refreshDeviceTabIcon",
            hookId = "purify_main_refresh_device_tab_icon",
            featureKey = PrefsContract.KEY_HIDE_KEEP_ALIVE_RED_DOT,
            scopeDepth = ignoreBatteryOptScopeDepth
        ) {
            val mainActivityClass = Class.forName(
                "com.xiaomi.fitness.main.MainActivity",
                false,
                classLoader
            )
            mainActivityClass.getDeclaredMethod("refreshDeviceTabIcon")
        }
    }

    /**
     * 隐藏设备页「表盘市场」卡片红点及底部「设备」Tab 上由表盘市场引起的红点，不影响点击进入表盘市场。
     */
    private fun installDialMarketRedDotPurifyHooks(classLoader: ClassLoader) {
        hookSafely("Purify:FacePreference.redPoint") {
            val prefClass = Class.forName(
                "com.xiaomi.fitness.watch.face.helper.FacePreference",
                false,
                classLoader
            )
            runCatching {
                val helperImplClass = Class.forName(
                    "com.xiaomi.fitness.watch.face.export.FaceHelperImpl",
                    false,
                    classLoader
                )
                deoptimize(helperImplClass.getDeclaredMethod("getFaceEntranceRedPoint", String::class.java))
                deoptimize(helperImplClass.getDeclaredMethod("getFaceEntranceOperationRedPoint", String::class.java))
            }

            val getRedPoint = prefClass.getDeclaredMethod("getFaceEntranceRedPoint", String::class.java)
            hook(getRedPoint)
                .setId("purify_face_entrance_red_point")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (isFeatureEnabled(PrefsContract.KEY_HIDE_DIAL_MARKET_RED_DOT)) {
                        false
                    } else {
                        chain.proceed()
                    }
                }

            val getOpRedPoint = prefClass.getDeclaredMethod("getFaceEntranceOperationRedPoint", String::class.java)
            hook(getOpRedPoint)
                .setId("purify_face_entrance_op_red_point")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (isFeatureEnabled(PrefsContract.KEY_HIDE_DIAL_MARKET_RED_DOT)) {
                        false
                    } else {
                        chain.proceed()
                    }
                }
        }

        hookSafely("Purify:DeviceFaceEntranceViewV4.showRedPoint") {
            val viewClass = Class.forName(
                "com.xiaomi.fitness.device.manager.ui.tab.DeviceFaceEntranceViewV4",
                false,
                classLoader
            )
            val showRedPointMethod = viewClass.getDeclaredMethod("showRedPoint", Boolean::class.javaPrimitiveType)
            hook(showRedPointMethod)
                .setId("purify_face_entrance_view_show_red_point")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (isFeatureEnabled(PrefsContract.KEY_HIDE_DIAL_MARKET_RED_DOT)) {
                        chain.proceed(arrayOf(false))
                    } else {
                        chain.proceed()
                    }
                }
        }
    }

    private fun registerStandardZenModeBridge(classLoader: ClassLoader, helperClass: Class<*>) {
        if (!zenListenerRegistered.compareAndSet(false, true)) {
            return
        }
        val app = resolveHostApplication(classLoader)
        if (app == null) {
            zenListenerRegistered.set(false)
            return
        }

        val executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "UnlockMiFitness-ZenSync").apply { isDaemon = true }
        }
        zenSyncExecutor = executor
        zenRegisteredAppRef = WeakReference(app)
        lastKnownPhoneDndState = isPhoneDndActive(app)

        val onPhoneZenChanged = { source: String ->
            // 热重载关闭线程池瞬间若恰有主线程广播/Observer 回调排队到达，捕获 RejectedExecutionException 防止宿主崩溃
            try {
                executor.execute {
                    handlePhoneDndChanged(classLoader, app, helperClass, source)
                }
            } catch (_: Throwable) {
            }
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED) {
                    onPhoneZenChanged("broadcast")
                }
            }
        }
        zenBroadcastReceiver = receiver
        val filter = IntentFilter(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                app.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                app.registerReceiver(receiver, filter)
            }
        }.onFailure { t ->
            log(Log.WARN, TAG, "B2 注册系统勿扰广播失败", t)
        }

        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                super.onChange(selfChange)
                onPhoneZenChanged("observer")
            }
        }
        zenContentObserver = observer
        runCatching {
            app.contentResolver.registerContentObserver(
                Settings.Global.getUriFor("zen_mode"),
                false,
                observer
            )
        }.onFailure { t ->
            log(Log.WARN, TAG, "B2 注册 zen_mode ContentObserver 失败", t)
        }

        log(Log.INFO, TAG, "B2 标准 Android 勿扰双向同步监听已启动")
    }

    private fun unregisterZenModeBridge() {
        val app = zenRegisteredAppRef?.get()
        zenBroadcastReceiver?.let { receiver ->
            runCatching { app?.unregisterReceiver(receiver) }
        }
        zenContentObserver?.let { observer ->
            runCatching { app?.contentResolver?.unregisterContentObserver(observer) }
        }
        zenSyncExecutor?.shutdownNow()
        zenBroadcastReceiver = null
        zenContentObserver = null
        zenSyncExecutor = null
        zenRegisteredAppRef = null
        zenListenerRegistered.set(false)
    }

    private fun handlePhoneDndChanged(
        classLoader: ClassLoader,
        app: Application,
        helperClass: Class<*>,
        source: String
    ) {
        if (!isFeatureEnabled(PrefsContract.KEY_ZEN_MODE_SYNC)) {
            return
        }
        val currentDnd = isPhoneDndActive(app)
        val nowMs = SystemClock.elapsedRealtime()

        // 刚由手环触发的手机勿扰切换会立刻引发系统广播，命中回环窗口时仅同步本地状态不再回发手环
        if (nowMs <= suppressPhoneToBandUntilMs && suppressedExpectedDndState == currentDnd) {
            lastKnownPhoneDndState = currentDnd
            return
        }

        // BroadcastReceiver 与 ContentObserver 会先后触发，状态未变时直接去重
        if (lastKnownPhoneDndState == currentDnd) {
            return
        }

        lastKnownPhoneDndState = currentDnd
        lastPhoneDndUpdateSec = (System.currentTimeMillis() / 1000L).toInt()

        runCatching {
            val helperInstance = helperClass.getDeclaredField("INSTANCE").get(null)
            val isSupportZenMode = helperClass.getDeclaredMethod("isSupportZenMode", Context::class.java)
            val pathBEnabled = (isSupportZenMode.invoke(helperInstance, app) as? Boolean) ?: false
            if (pathBEnabled) {
                val setZenRule = helperClass.getDeclaredMethod("setZenRule", Context::class.java).apply {
                    isAccessible = true
                }
                log(Log.INFO, TAG, "B2 检测到手机勿扰变化($source) -> $currentDnd，正在同步至手环(路径B)")
                setZenRule.invoke(helperInstance, app)
            } else if (isCurrentDeviceConnected(classLoader) && shouldUseZenPathAFallback(classLoader, null)) {
                log(Log.INFO, TAG, "B2 检测到手机勿扰变化($source) -> $currentDnd，正在同步至手环(路径A)")
                triggerZenUtilsObserver(classLoader)
            }
        }.onFailure { t ->
            log(Log.WARN, TAG, "B2 手机勿扰同步至手环失败", t)
        }
    }

    private fun isNativeZenSyncRom(context: Context?): Boolean {
        nativeZenSyncRomSupported?.let { return it }
        if (context == null) {
            return false
        }
        val supported = runCatching {
            val extraNmClass = Class.forName("android.app.ExtraNotificationManager")
            val method = extraNmClass.getDeclaredMethod("syncZenRulesSupported", Context::class.java).apply {
                isAccessible = true
            }
            (method.invoke(null, context) as? Boolean) ?: false
        }.getOrDefault(false)
        nativeZenSyncRomSupported = supported
        return supported
    }

    /**
     * 判断当前（或指定）穿戴设备是否应启用路径 A（ZenUtils 2/23）回退：
     * 仅当设备不支持规则级勿扰同步（capabilityV3 bit 4 == 0）且声明支持 quiet_mode 时返回 true。
     */
    private fun shouldUseZenPathAFallback(classLoader: ClassLoader, deviceModelArg: Any?): Boolean {
        return runCatching {
            val manager = resolveWearableDeviceManager(classLoader) ?: return@runCatching false
            val model = deviceModelArg ?: manager.javaClass.getMethod("getCurrentDeviceModel").invoke(manager)
                ?: return@runCatching false
            val did = model.javaClass.getMethod("getDid").invoke(model) as? String ?: return@runCatching false
            val capV3 = (manager.javaClass.getMethod("getDeviceCapabilityV3", String::class.java)
                .invoke(manager, did) as? Long) ?: 0L
            if ((capV3 and DEVICE_CAPABILITY_V3_ZEN_RULE_SYNC) != 0L) {
                return@runCatching false
            }
            val deviceModelClass = Class.forName(
                "com.xiaomi.fitness.device.manager.DeviceModel",
                false,
                classLoader
            )
            val extClass = Class.forName(
                "com.xiaomi.fitness.device.manager.DeviceModelExtKt",
                false,
                classLoader
            )
            val isSupportFeature = extClass.getDeclaredMethod(
                "isSupportFeature",
                deviceModelClass,
                String::class.java
            )
            (isSupportFeature.invoke(null, model, FEATURE_QUIET_MODE) as? Boolean) ?: false
        }.getOrDefault(false)
    }

    private fun isCurrentDeviceConnected(classLoader: ClassLoader): Boolean {
        return runCatching {
            val manager = resolveWearableDeviceManager(classLoader) ?: return@runCatching false
            (manager.javaClass.getMethod("isConnected").invoke(manager) as? Boolean) ?: false
        }.getOrDefault(false)
    }

    private fun resolveWearableDeviceManager(classLoader: ClassLoader): Any? {
        return runCatching {
            val managerClass = Class.forName(
                "com.xiaomi.fitness.device.manager.export.WearableDeviceManager",
                false,
                classLoader
            )
            val companionClass = Class.forName(
                "com.xiaomi.fitness.device.manager.export.WearableDeviceManager\$Companion",
                false,
                classLoader
            )
            val companion = managerClass.getDeclaredField("Companion").apply { isAccessible = true }.get(null)
            val extClass = Class.forName(
                "com.xiaomi.fitness.device.manager.export.DeviceManagerExtKt",
                false,
                classLoader
            )
            extClass.getDeclaredMethod("getInstance", companionClass).invoke(null, companion)
        }.getOrNull()
    }

    private fun triggerZenUtilsObserver(classLoader: ClassLoader) {
        runCatching {
            val zenUtilsClass = Class.forName(
                "com.xiaomi.fitness.devicesettings.utils.ZenUtils",
                true,
                classLoader
            )
            val observerField = zenUtilsClass.getDeclaredField("contentObserver").apply { isAccessible = true }
            val observer = observerField.get(null) as? ContentObserver ?: return
            observer.onChange(false)
        }.onFailure { t ->
            log(Log.WARN, TAG, "B2 触发路径 A ZenUtils.contentObserver 失败", t)
        }
    }

    private fun setPhoneManualZenViaHyperOs(classLoader: ClassLoader, app: Application, isOpen: Boolean) {
        runCatching {
            val zenUtilsClass = Class.forName(
                "com.xiaomi.fitness.devicesettings.utils.ZenUtils",
                true,
                classLoader
            )
            val preValueField = zenUtilsClass.getDeclaredField("preValue").apply { isAccessible = true }
            preValueField.setBoolean(null, isOpen)
            val nowSec = System.currentTimeMillis() / 1000L
            val extraNmClass = Class.forName("android.app.ExtraNotificationManager")
            val updateZenRules = extraNmClass.getDeclaredMethod(
                "updateZenRules",
                Context::class.java,
                Boolean::class.javaPrimitiveType,
                Long::class.javaPrimitiveType,
                List::class.java
            ).apply { isAccessible = true }
            updateZenRules.invoke(null, app, isOpen, nowSec, ArrayList<Any>())
            log(Log.INFO, TAG, "B2 路径 A 手环 -> 手机(HyperOS updateZenRules) -> $isOpen @$nowSec")
        }.onFailure { t ->
            log(Log.WARN, TAG, "B2 路径 A 调用 ExtraNotificationManager.updateZenRules 失败", t)
        }
    }

    private fun applyBandZenRulesToPhone(context: Context, ruleListPacket: Any) {
        val rulesArray = runCatching {
            val arrayField = ruleListPacket.javaClass.getDeclaredField("c").apply { isAccessible = true }
            arrayField.get(ruleListPacket) as? Array<*>
        }.getOrNull() ?: return

        if (rulesArray.isEmpty()) {
            return
        }

        var hasAnyRule = false
        var manualActive = false
        var manualTimestamp = 0
        var anyScheduledActive = false

        for (rule in rulesArray) {
            if (rule == null) continue
            val isManual = readBooleanField(rule, "c") ?: false
            // JADX 反编译会将名为 e 的字段重命名为 f9955e，真实 DEX 字段名优先按 "e" 查找
            val state = readIntField(rule, "e", "f9955e") ?: 0
            val lastTime = readIntField(rule, "g") ?: 0
            hasAnyRule = true
            if (isManual) {
                manualActive = (state == 1)
                manualTimestamp = lastTime
            } else if (state == 1) {
                anyScheduledActive = true
            }
        }

        if (!hasAnyRule) {
            return
        }

        val targetDnd = manualActive || anyScheduledActive
        val isInitialPull = (inGetDeviceZenRulesDepth.get() ?: 0) > 0
        if (isInitialPull) {
            // 蓝牙重连或刚开启「与手机同步」时以手机当前状态优先（随后宿主会紧接着调用 setZenRule 下发手机状态），
            // 仅当手环侧记录了更新的操作时间戳时才反向覆盖手机
            val phoneTs = lastPhoneDndUpdateSec
            if (phoneTs == 0 || manualTimestamp <= phoneTs) {
                log(Log.INFO, TAG, "B2 初始化拉取手环勿扰($targetDnd, ts=$manualTimestamp)，保持手机状态优先")
                return
            }
        }

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (!nm.isNotificationPolicyAccessGranted) {
            log(Log.WARN, TAG, "B2 未授予小米运动健康「勿扰权限」，无法同步手环勿扰至手机")
            return
        }

        val currentPhoneDnd = isPhoneDndActive(context)
        if (currentPhoneDnd == targetDnd) {
            lastKnownPhoneDndState = targetDnd
            if (manualTimestamp > lastPhoneDndUpdateSec) {
                lastPhoneDndUpdateSec = manualTimestamp
            }
            return
        }

        suppressedExpectedDndState = targetDnd
        suppressPhoneToBandUntilMs = SystemClock.elapsedRealtime() + ZEN_LOOP_SUPPRESS_MS
        lastKnownPhoneDndState = targetDnd
        val nowSec = (System.currentTimeMillis() / 1000L).toInt()
        lastPhoneDndUpdateSec = maxOf(manualTimestamp, nowSec)

        val targetFilter = if (targetDnd) {
            NotificationManager.INTERRUPTION_FILTER_PRIORITY
        } else {
            NotificationManager.INTERRUPTION_FILTER_ALL
        }
        runCatching {
            log(Log.INFO, TAG, "B2 收到手环勿扰状态 -> $targetDnd，正在更新手机勿扰(filter=$targetFilter)")
            nm.setInterruptionFilter(targetFilter)
        }.onFailure { t ->
            log(Log.WARN, TAG, "B2 更新手机系统勿扰失败", t)
        }
    }

    private fun patchManualRuleTimestamp(rules: List<*>) {
        val ts = lastPhoneDndUpdateSec.takeIf { it > 0 } ?: (System.currentTimeMillis() / 1000L).toInt()
        for (rule in rules) {
            if (rule == null) continue
            val isManual = readBooleanField(rule, "c") ?: false
            if (!isManual) continue
            val currentTs = readIntField(rule, "g") ?: 0
            if (currentTs == 0) {
                runCatching {
                    val gField = rule.javaClass.getDeclaredField("g").apply { isAccessible = true }
                    gField.setInt(rule, ts)
                }
            }
        }
    }

    private fun isPhoneDndActive(context: Context): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
        val filter = nm.currentInterruptionFilter
        return filter != NotificationManager.INTERRUPTION_FILTER_ALL &&
            filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
    }

    private fun resolveHostApplication(classLoader: ClassLoader): Application? {
        return runCatching {
            val appExtClass = Class.forName(
                "com.xiaomi.fitness.common.extensions.ApplicationExtKt",
                false,
                classLoader
            )
            appExtClass.getDeclaredMethod("getApplication").invoke(null) as? Application
        }.getOrNull()
    }

    private fun readBooleanField(target: Any, fieldName: String): Boolean? {
        return runCatching {
            val field: Field = target.javaClass.getDeclaredField(fieldName).apply { isAccessible = true }
            field.getBoolean(target)
        }.getOrNull()
    }

    private fun readIntField(target: Any, vararg fieldNames: String): Int? {
        for (name in fieldNames) {
            val value = runCatching {
                val field: Field = target.javaClass.getDeclaredField(name).apply { isAccessible = true }
                field.getInt(target)
            }.getOrNull()
            if (value != null) {
                return value
            }
        }
        return null
    }

    private fun applyCapabilityBits(rawBits: Int): Int {
        var bits = if (isFeatureEnabled(PrefsContract.KEY_SPORT_VLOG)) {
            rawBits or SPORT_CAPTURE_CAPABILITY_BIT
        } else {
            rawBits and SPORT_CAPTURE_CAPABILITY_BIT.inv()
        }
        bits = if (isFeatureEnabled(PrefsContract.KEY_ZEN_MODE_SYNC)) {
            bits or ZEN_RULE_SYNC_CAPABILITY_BIT
        } else {
            bits and ZEN_RULE_SYNC_CAPABILITY_BIT.inv()
        }
        lastObservedAppCapabilities = bits
        return bits
    }

    /**
     * 挂载穿戴设备能力与云端特征的只读诊断上报钩子（仅在宿主主进程生效）：
     * 1. 在 MainActivity.onResume 时节流触发后台采集；
     * 2. 注册刷新广播接收器，响应模块「运行环境」页面的手动刷新请求。
     */
    private fun installDiagnosticsHooks(classLoader: ClassLoader, processName: String) {
        if (processName != PrefsContract.TARGET_PACKAGE) {
            return
        }
        synchronized(diagnosticsLock) {
            diagnosticsUnloaded = false
        }

        hookSafely("Diag:MainActivity.onResume") {
            val mainActivityClass = Class.forName(
                "com.xiaomi.fitness.main.MainActivity",
                false,
                classLoader
            )
            val onResumeMethod = findMethodUpHierarchy(mainActivityClass, "onResume")
            hook(onResumeMethod)
                .setId("diag_main_on_resume")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val result = chain.proceed()
                    if (mainActivityClass.isInstance(chain.thisObject)) {
                        scheduleDiagnosticsReport(classLoader, processName, force = false)
                    }
                    result
                }
        }

        // 宿主后台保活进程未打开首页时，也延迟尝试注册刷新广播接收器并上报一次初始快照
        try {
            obtainDiagnosticsExecutor().schedule(
                {
                    try {
                        if (diagnosticsUnloaded) return@schedule
                        ensureDiagnosticsRefreshReceiver(classLoader, processName)
                        scheduleDiagnosticsReport(classLoader, processName, force = false)
                    } catch (t: Throwable) {
                        log(Log.WARN, TAG, "诊断初始化任务异常", t)
                    }
                },
                DIAG_INIT_DELAY_MS,
                TimeUnit.MILLISECONDS
            )
        } catch (t: Throwable) {
            log(Log.WARN, TAG, "调度诊断初始化任务失败", t)
        }
    }

    private fun obtainDiagnosticsExecutor(): ScheduledExecutorService {
        diagnosticsExecutor?.takeIf { !it.isShutdown }?.let { return it }
        synchronized(diagnosticsLock) {
            diagnosticsExecutor?.takeIf { !it.isShutdown }?.let { return it }
            return Executors.newSingleThreadScheduledExecutor { runnable ->
                Thread(runnable, "UnlockMiFitness-Diag").apply { isDaemon = true }
            }.also { diagnosticsExecutor = it }
        }
    }

    private fun ensureDiagnosticsRefreshReceiver(classLoader: ClassLoader, processName: String) {
        synchronized(diagnosticsLock) {
            if (diagnosticsUnloaded || diagnosticsReceiverRegistered.get()) {
                return
            }
            val app = resolveHostApplication(classLoader) ?: return
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    if (intent?.action != DiagnosticsContract.ACTION_REQUEST_REFRESH) {
                        return
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        if (sentFromPackage != DiagnosticsContract.MODULE_PACKAGE) {
                            return
                        }
                    }
                    scheduleDiagnosticsReport(classLoader, processName, force = true)
                }
            }
            val registered = runCatching {
                val filter = IntentFilter(DiagnosticsContract.ACTION_REQUEST_REFRESH)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    app.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
                } else {
                    @Suppress("UnspecifiedRegisterReceiverFlag")
                    app.registerReceiver(receiver, filter)
                }
                true
            }.getOrDefault(false)

            if (registered) {
                diagnosticsRegisteredAppRef = WeakReference(app)
                diagnosticsRefreshReceiver = receiver
                diagnosticsReceiverRegistered.set(true)
            }
        }
    }

    private fun unregisterDiagnosticsBridge() {
        synchronized(diagnosticsLock) {
            diagnosticsUnloaded = true
            diagnosticsExecutor?.shutdownNow()
            diagnosticsExecutor = null
            val app = diagnosticsRegisteredAppRef?.get()
            val receiver = diagnosticsRefreshReceiver
            if (app != null && receiver != null) {
                try {
                    app.unregisterReceiver(receiver)
                } catch (_: Throwable) {
                    // 热重载注销时忽略已注销异常
                }
            }
            diagnosticsRefreshReceiver = null
            diagnosticsRegisteredAppRef = null
            diagnosticsReceiverRegistered.set(false)
            lastDiagnosticsReportElapsedMs = 0L
        }
    }

    private fun scheduleDiagnosticsReport(
        classLoader: ClassLoader,
        processName: String,
        force: Boolean
    ) {
        if (diagnosticsUnloaded) return
        val now = SystemClock.elapsedRealtime()
        val minInterval = if (force) DIAG_FORCE_DEBOUNCE_MS else DIAG_REPORT_THROTTLE_MS
        if (lastDiagnosticsReportElapsedMs > 0L && (now - lastDiagnosticsReportElapsedMs) < minInterval) {
            return
        }
        val delayMs = if (force) 0L else DIAG_RESUME_DELAY_MS
        try {
            obtainDiagnosticsExecutor().schedule(
                {
                    try {
                        if (diagnosticsUnloaded) return@schedule
                        ensureDiagnosticsRefreshReceiver(classLoader, processName)
                        val execNow = SystemClock.elapsedRealtime()
                        if (lastDiagnosticsReportElapsedMs > 0L &&
                            (execNow - lastDiagnosticsReportElapsedMs) < minInterval
                        ) {
                            return@schedule
                        }
                        val app = resolveHostApplication(classLoader) ?: return@schedule
                        val snapshot = collectDiagnosticsSnapshot(classLoader, processName, app)
                        if (pushDiagnosticsSnapshot(app, snapshot)) {
                            lastDiagnosticsReportElapsedMs = SystemClock.elapsedRealtime()
                        }
                    } catch (t: Throwable) {
                        log(Log.WARN, TAG, "采集或上报穿戴设备诊断快照失败", t)
                    }
                },
                delayMs,
                TimeUnit.MILLISECONDS
            )
        } catch (t: Throwable) {
            log(Log.WARN, TAG, "调度穿戴设备诊断上报失败", t)
        }
    }

    private fun collectDiagnosticsSnapshot(
        classLoader: ClassLoader,
        processName: String,
        app: Application
    ): WearableDiagnosticsSnapshot {
        // 绕过本模块自身的 RomUtils.isXiaomi() 钩子，采集真实原生 ROM 判定结果
        val romIsXiaomi = runCatching {
            bypassRomGuard.set(true)
            try {
                val romUtilsClass = Class.forName(
                    "com.xiaomi.fitness.common.utils.RomUtils",
                    false,
                    classLoader
                )
                romUtilsClass.getDeclaredMethod("isXiaomi").apply { isAccessible = true }.invoke(null) as? Boolean
            } finally {
                bypassRomGuard.remove()
            }
        }.getOrNull()

        val nativeZenSyncRom = runCatching { isNativeZenSyncRom(app) }.getOrNull()

        val appCapabilities = runCatching {
            val coreCapClass = Class.forName(
                "com.xiaomi.wearable.core.CapabilityManager",
                false,
                classLoader
            )
            val method = coreCapClass.getDeclaredMethod("getAppCapabilities").apply { isAccessible = true }
            val instance = runCatching {
                coreCapClass.getDeclaredField("INSTANCE").apply { isAccessible = true }.get(null)
            }.getOrNull()
            method.invoke(instance) as? Int
        }.getOrNull() ?: lastObservedAppCapabilities

        val manager = resolveWearableDeviceManager(classLoader)
        val connected = runCatching {
            manager?.javaClass?.getMethod("isConnected")?.invoke(manager) as? Boolean
        }.getOrNull() ?: false

        val model = runCatching {
            manager?.javaClass?.getMethod("getCurrentDeviceModel")?.invoke(manager)
        }.getOrNull()

        if (model == null) {
            return WearableDiagnosticsSnapshot(
                capturedAtMs = System.currentTimeMillis(),
                processName = processName,
                romIsXiaomi = romIsXiaomi,
                nativeZenSyncRom = nativeZenSyncRom,
                appCapabilities = appCapabilities,
                hasDevice = false,
                deviceConnected = connected,
                deviceName = null,
                deviceModel = null,
                productName = null,
                firmwareVersion = null,
                deviceDid = null,
                isWearOs = null,
                capV1 = null,
                capV2 = null,
                capV3 = null,
                features = emptyList()
            )
        }

        val did = runCatching { model.javaClass.getMethod("getDid").invoke(model) as? String }.getOrNull()
        val deviceName = runCatching { model.javaClass.getMethod("getName").invoke(model) as? String }.getOrNull()
        val deviceModel = runCatching { model.javaClass.getMethod("getModel").invoke(model) as? String }.getOrNull()
        val product = runCatching { model.javaClass.getMethod("getProduct").invoke(model) }.getOrNull()
        val productName = runCatching {
            product?.javaClass?.getMethod("getProductName")?.invoke(product) as? String
        }.getOrNull()
        val firmwareVersion = runCatching {
            val extClass = Class.forName(
                "com.xiaomi.fitness.device.manager.DeviceModelExtKt",
                false,
                classLoader
            )
            val method = extClass.declaredMethods.firstOrNull {
                it.name == "getFirmwareVersion" &&
                    it.parameterCount == 1 &&
                    it.parameterTypes[0].isInstance(model)
            }?.apply { isAccessible = true }
            method?.invoke(null, model) as? String
        }.getOrNull()

        val isWearOs = runCatching {
            if (product == null) return@runCatching null
            val extClass = Class.forName(
                "com.xiaomi.fitness.device.manager.export.DeviceModelExtKt",
                false,
                classLoader
            )
            val method = extClass.declaredMethods.firstOrNull {
                it.name == "isWearOS" &&
                    it.parameterCount == 1 &&
                    it.parameterTypes[0].isInstance(product)
            }?.apply { isAccessible = true }
            method?.invoke(null, product) as? Boolean
        }.getOrNull()

        val capV1 = runCatching {
            model.javaClass.getMethod("getDeviceCapability").invoke(model) as? Int
        }.getOrNull() ?: runCatching {
            if (manager == null || did.isNullOrEmpty()) return@runCatching null
            manager.javaClass.getMethod("getDeviceCapability", String::class.java).invoke(manager, did) as? Int
        }.getOrNull()

        val capV2 = runCatching {
            model.javaClass.getMethod("getDeviceCapabilityV2").invoke(model) as? Int
        }.getOrNull() ?: runCatching {
            if (manager == null || did.isNullOrEmpty()) return@runCatching null
            manager.javaClass.getMethod("getDeviceCapabilityV2", String::class.java).invoke(manager, did) as? Int
        }.getOrNull()

        val capV3 = runCatching {
            model.javaClass.getMethod("getDeviceCapabilityV3").invoke(model) as? Long
        }.getOrNull() ?: runCatching {
            if (manager == null || did.isNullOrEmpty()) return@runCatching null
            manager.javaClass.getMethod("getDeviceCapabilityV3", String::class.java).invoke(manager, did) as? Long
        }.getOrNull()

        val features = runCatching {
            val rawList = product?.javaClass?.getMethod("getFeatures")?.invoke(product) as? Collection<*>
            rawList?.mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } }
                ?.distinct()
                ?: emptyList()
        }.getOrDefault(emptyList())

        return WearableDiagnosticsSnapshot(
            capturedAtMs = System.currentTimeMillis(),
            processName = processName,
            romIsXiaomi = romIsXiaomi,
            nativeZenSyncRom = nativeZenSyncRom,
            appCapabilities = appCapabilities,
            hasDevice = true,
            deviceConnected = connected,
            deviceName = deviceName,
            deviceModel = deviceModel,
            productName = productName,
            firmwareVersion = firmwareVersion,
            deviceDid = did,
            isWearOs = isWearOs,
            capV1 = capV1,
            capV2 = capV2,
            capV3 = capV3,
            features = features
        )
    }

    private fun pushDiagnosticsSnapshot(
        app: Application,
        snapshot: WearableDiagnosticsSnapshot
    ): Boolean {
        val payload = snapshot.toJson()
        val providerOk = runCatching {
            val extras = Bundle(1).apply {
                putString(DiagnosticsContract.EXTRA_PAYLOAD, payload)
            }
            val result = app.contentResolver.call(
                Uri.parse(DiagnosticsContract.PROVIDER_URI),
                DiagnosticsContract.METHOD_REPORT_SNAPSHOT,
                null,
                extras
            )
            result?.getBoolean(DiagnosticsContract.RESULT_OK, false) == true
        }.getOrDefault(false)

        if (providerOk) {
            return true
        }

        // Android 11+ 包可见性受限时，降级通过显式 ComponentName 广播送达模块端；
        // API 34+ 显式开启身份共享，确保模块端 BroadcastReceiver.getSentFromPackage() 可校验来源为 com.mi.health
        return runCatching {
            val intent = Intent(DiagnosticsContract.ACTION_REPORT_SNAPSHOT).apply {
                component = ComponentName(
                    DiagnosticsContract.MODULE_PACKAGE,
                    DiagnosticsContract.RECEIVER_CLASS_NAME
                )
                putExtra(DiagnosticsContract.EXTRA_PAYLOAD, payload)
                addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val options = android.app.BroadcastOptions.makeBasic()
                    .setShareIdentityEnabled(true)
                    .toBundle()
                app.sendBroadcast(intent, null, options)
            } else {
                app.sendBroadcast(intent)
            }
            true
        }.getOrDefault(false)
    }

    private fun findMethodUpHierarchy(clazz: Class<*>, methodName: String, vararg paramTypes: Class<*>): Method {
        var current: Class<*>? = clazz
        while (current != null) {
            val found = runCatching { current.getDeclaredMethod(methodName, *paramTypes) }.getOrNull()
            if (found != null) {
                return found
            }
            current = current.superclass
        }
        throw NoSuchMethodException("${clazz.name}#$methodName")
    }

    private fun isHostAppInForeground(classLoader: ClassLoader): Boolean {
        val osForeground = runCatching {
            val appExtClass = Class.forName(
                "com.xiaomi.fitness.common.extensions.ApplicationExtKt",
                false,
                classLoader
            )
            val app = appExtClass.getDeclaredMethod("getApplication").invoke(null) as? Application
            val am = app?.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val myUid = Process.myUid()
            am?.runningAppProcesses?.any { proc ->
                proc.uid == myUid &&
                    proc.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
            } ?: false
        }.getOrDefault(false)
        if (osForeground) {
            return true
        }
        return runCatching {
            val appManagerClass = Class.forName(
                "com.xiaomi.fitness.common.app.AppManager",
                false,
                classLoader
            )
            val companion = appManagerClass.getDeclaredField("INSTANCE").get(null)
            val manager = companion.javaClass.getDeclaredMethod("getInstance").invoke(companion)
            (appManagerClass.getDeclaredMethod("isAppForeground").invoke(manager) as? Boolean) ?: false
        }.getOrDefault(false)
    }

    private fun hookWithScope(
        label: String,
        hookId: String,
        featureKey: String,
        scopeDepth: ThreadLocal<Int>,
        methodProvider: () -> Method
    ) {
        hookSafely(label) {
            val targetMethod = methodProvider()
            // 强制取消目标方法内联优化，确保其内部调用的 RomUtils.isXiaomi / AppUtil.supportMiuiFunction 必走钩子链
            deoptimize(targetMethod)
            hook(targetMethod)
                .setId(hookId)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (!isFeatureEnabled(featureKey)) {
                        return@intercept chain.proceed()
                    }
                    enterScope(scopeDepth)
                    try {
                        chain.proceed()
                    } finally {
                        exitScope(scopeDepth)
                    }
                }
        }
    }

    private fun enterScope(scopeDepth: ThreadLocal<Int>) {
        scopeDepth.set((scopeDepth.get() ?: 0) + 1)
    }

    private fun exitScope(scopeDepth: ThreadLocal<Int>) {
        val next = (scopeDepth.get() ?: 0) - 1
        if (next <= 0) {
            scopeDepth.remove()
        } else {
            scopeDepth.set(next)
        }
    }

    private fun isFeatureEnabled(featureKey: String, defaultValue: Boolean = true): Boolean {
        val prefs = obtainRemotePreferences() ?: return defaultValue
        return try {
            val masterEnabled = prefs.getBoolean(PrefsContract.KEY_MASTER_ENABLE, true)
            masterEnabled && prefs.getBoolean(featureKey, defaultValue)
        } catch (t: Throwable) {
            log(Log.WARN, TAG, "读取远程配置 $featureKey 异常，已回退默认状态($defaultValue)", t)
            defaultValue
        }
    }

    private fun obtainRemotePreferences(): SharedPreferences? {
        cachedRemotePrefs?.let { return it }
        if ((frameworkProperties and XposedInterface.PROP_CAP_REMOTE) == 0L) {
            return null
        }
        return try {
            getRemotePreferences(PrefsContract.PREFS_GROUP).also {
                cachedRemotePrefs = it
            }
        } catch (t: Throwable) {
            log(Log.WARN, TAG, "当前框架不支持 RemotePreferences，将默认开启全部解锁项", t)
            null
        }
    }

    private fun findMethodByNameAndArity(clazz: Class<*>, methodName: String, arity: Int): Method {
        return clazz.declaredMethods.firstOrNull {
            it.name == methodName && it.parameterCount == arity
        } ?: throw NoSuchMethodException("${clazz.name}#$methodName(arity=$arity)")
    }

    private inline fun hookSafely(label: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            log(Log.WARN, TAG, "挂载 [$label] 失败，已跳过以避免影响宿主运行", t)
        }
    }

    companion object {
        private const val TAG = "UnlockMiFitness"
        private const val SPORT_CAPTURE_CAPABILITY_BIT = 65536
        private const val ZEN_RULE_SYNC_CAPABILITY_BIT = 1048576
        private const val DEVICE_CAPABILITY_V3_ZEN_RULE_SYNC = 4L
        private const val FEATURE_QUIET_MODE = "quiet_mode"
        private const val ACTION_MIUI_ZEN_RULE_CHANGED = "miui.intent.action.ZEN_RULE_CHANGED"
        private const val ZEN_LOOP_SUPPRESS_MS = 2000L
        private const val LEVEL_INVALID = -1
        private const val LEVEL_NO_RESTRICT = 0
        private const val RN_PATH_BANNER_LIST = "/ops/v1/resource/banner_list"
        private const val TAB_ITEM_TYPE_SYSTEM_SETTINGS = 9
        private const val TAB_ITEM_TYPE_KEEP_ALIVE = 112
        private const val DIAG_INIT_DELAY_MS = 3000L
        private const val DIAG_RESUME_DELAY_MS = 1200L
        private const val DIAG_REPORT_THROTTLE_MS = 15_000L
        private const val DIAG_FORCE_DEBOUNCE_MS = 1000L
    }
}
