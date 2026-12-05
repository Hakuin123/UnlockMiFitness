package dev.hk256.unlockmifitness.common

/**
 * 统一维护模块 UI 端与被 Hook 宿主进程之间的 RemotePreferences 键名及默认配置，
 * 避免跨进程读写时因硬编码字符串不一致导致开关失效。
 */
object PrefsContract {
    const val TARGET_PACKAGE = "com.mi.health"
    const val PREFS_GROUP = "unlock_mi_fitness"

    const val KEY_MASTER_ENABLE = "enable_master"
    const val KEY_SPORT_VLOG = "enable_sport_vlog"
    const val KEY_STRANGE_CALL_FILTER = "enable_strange_call_filter"
    const val KEY_CALENDAR_SYNC = "enable_calendar_sync"
    const val KEY_BATTERY_FULL_NOTIFY = "enable_battery_full_notify"
    const val KEY_SLEEP_SNORE = "enable_sleep_snore"
    const val KEY_ZEN_MODE_SYNC = "enable_zen_mode_sync"

    // 实验性功能默认关闭，不纳入主页常规功能列表，仅在设置 -> 实验性功能中经二次确认后开启
    const val KEY_FORCE_GLOBAL_XIAOMI = "enable_force_global_xiaomi"

    /**
     * 功能开关变更后的生效时机，统一用于 Snackbar 提示与 BottomSheet 底部标签。
     */
    enum class EffectTiming(val label: String) {
        IMMEDIATE("已即时生效"),
        RESTART_HOST("重启小米运动健康 APP 后生效")
    }

    data class FeatureToggleSpec(
        val key: String,
        val title: String,
        val summary: String,
        val technicalDetails: String,
        val effectTiming: EffectTiming,
        val defaultValue: Boolean = true
    )

    val FEATURE_SPECS: List<FeatureToggleSpec> = listOf(
        FeatureToggleSpec(
            key = KEY_SPORT_VLOG,
            title = "运动 Vlog",
            summary = "*仅小米手环10 Pro\n穿戴设备开启运动后，可在手机端自动弹出带运动数据水印的录像界面",
            technicalDetails = "向穿戴设备实时与持久化层（CapabilityManagerImpl / WearApiCall）同步上报运动投屏能力位（65536），拦截 SportCaptureComponent 与 LifeCycleUtils，修复 :device 子进程覆盖前台状态导致拒绝唤起相机的问题。",
            effectTiming = EffectTiming.RESTART_HOST
        ),
        FeatureToggleSpec(
            key = KEY_STRANGE_CALL_FILTER,
            title = "陌生来电不提醒",
            summary = "设备-通知设置-来电提醒-陌生来电不提醒",
            technicalDetails = "拦截 BaseCallNotifyFragment 恢复显示设置项，并在 BleNotifyModel 蓝牙来电推送链路中放行非通讯录联系人的陌生号码过滤判断。",
            effectTiming = EffectTiming.IMMEDIATE
        ),
        FeatureToggleSpec(
            key = KEY_CALENDAR_SYNC,
            title = "同步手机日程",
            summary = "设备-应用设置-手机日程同步\n在任意品牌手机上将系统日历日程同步至穿戴设备",
            technicalDetails = "拦截 DeviceSettingsSyncHelperImpl 品牌白名单校验，为非小米机型解锁日程同步开关与后台同步引擎，并保持标准 Android 日历表查询。",
            effectTiming = EffectTiming.IMMEDIATE
        ),
        FeatureToggleSpec(
            key = KEY_BATTERY_FULL_NOTIFY,
            title = "充满电通知提醒",
            summary = "穿戴设备充满电时，在手机端弹出系统通知提醒",
            technicalDetails = "拦截 DeviceSettingsComponent.batteryDataHandler.handlePacket，当穿戴设备蓝牙上报电量充满状态包（packet.f == 97）时放行手机端系统通知提醒。",
            effectTiming = EffectTiming.IMMEDIATE
        ),
        FeatureToggleSpec(
            key = KEY_SLEEP_SNORE,
            title = "鼾声与梦话监测（实验性）",
            summary = "健康-睡眠-右上角三点-睡眠设置-鼾声与梦话监测",
            technicalDetails = "打通 SleepTracerImpl 后台追踪初始化、MiuiFunctionComponent 及 AutoStarterImpl / BackgroundRestrictionUtil 的 MIUI 自启动与省电策略死锁校验，并放行 YRNSleepSnoreModule 与 SleepDayItemFragment 的鼾声波形渲染限制。",
            effectTiming = EffectTiming.RESTART_HOST
        ),
        FeatureToggleSpec(
            key = KEY_ZEN_MODE_SYNC,
            title = "勿扰模式同步",
            summary = "设备-系统设置-勿扰模式同步",
            technicalDetails = "向 ZenRuleSyncModule 上报勿扰同步能力位（1048576），以标准 Android NotificationManager 与系统勿扰广播替代 ZenModeSyncHelper 中的 HyperOS 私有接口，实现双向状态联动（需授予系统勿扰权限）。",
            effectTiming = EffectTiming.RESTART_HOST
        )
    )
}
