# 小米运动健康 App 对小米手环 10 Pro（`p67`）的小米设备专属功能逆向分析

## 逆向样本与硬件基准

- **目标 APK**：`小米运动健康.apk`（包名 `com.mi.health`，版本 `v3.62.0`，`versionCode = 362000`，国内官方渠道包）
  - **应用多进程架构**：除主进程 `com.mi.health`（负责常规 UI 与 React Native 页面）外，蓝牙连接管理、能力位上报、来电/电量数据包处理及后台睡眠追踪初始化均运行在独立的 `:device` 子进程（另有 `:camera`、`:pushservice`、`:widgetProvider` 等子进程，见 [`AndroidManifest.xml`](jadx_out/resources/AndroidManifest.xml#L354) 与 [`DeviceSettingsComponent.java`](jadx_out/sources/com/xiaomi/fitness/devicesettings/DeviceSettingsComponent.java#L1191-L1195)）。因此补丁或 Xposed Hook 必须同时覆盖主进程与 `:device` 子进程，并做好跨进程配置同步。
- **目标穿戴设备**：小米手环 10 Pro
  - **内部研发代号**：`p67`（见 [`SecondaryDisplayDataUtils.java`](jadx_out/sources/com/xiaomi/fitness/sport/utils/SecondaryDisplayDataUtils.java#L391)）
  - **通信协议类型**：小米 Vela / BLE Proto 协议（代码中对应 `DeviceModelExtKt.isBluetooth(deviceModel) == true`，区别于旧款华米协议 `isHuaMi` 与旗舰手表 `isWearOS`）
  - **手环硬件边界**：配备 1.74 英寸 AMOLED 屏幕、独立五星 GNSS 定位、线性马达、多功能 NFC（NFC 版），但**无内置麦克风、扬声器与 Wi-Fi 模块**。因此代码中虽存在蓝牙通话、小爱同学语音唤醒（`BindVoiceAssistUtil`）、手环录音自动同步至澎湃录音机（`RecordSyncUtils`）、Wi-Fi 密码自动下发（`WifiDataHandler`）等小米专属逻辑，但在小米手环 10 Pro 上属于硬件不支持，不计入手机品牌限制。

---

## 一、 App 判定“小米设备 / HyperOS”的四层机制

小米运动健康并非仅通过单一品牌判断控制功能，而是由以下四套机制共同决定功能显隐与腕端入口：

1. **品牌与系统属性判定**（[`RomUtils.java`](jadx_out/sources/com/xiaomi/fitness/common/utils/RomUtils.java#L832-L865)）：
   - `RomUtils.isXiaomi()`：检测 `Build.BRAND` 或 `Build.MANUFACTURER` 是否包含 `"xiaomi"`（涵盖小米、Redmi、POCO）。
   - `RomUtils.isMiui()`：`isXiaomi()` 为真，且存在系统属性 `ro.miui.ui.version.name`（或反射 `miui.os.Build` 成功）。
   - `RomUtils.isMIUIRom(context)`：检测系统是否安装小米云服务 `com.miui.cloudservice`。
   - `RomUtils.isHyperOS(context)` / `isAtLeastHyperOS2` / `isAtLeastHyperOS3`：在 `isMIUIRom` 基础上反射读取 `ro.mi.os.version.name` 与 `ro.mi.os.version.code`。
2. **手机端能力位掩码协商（`CapabilityModel`）**：
   - 手机与手环建立连接时，App 会汇总手机侧支持的能力位（Bitmask）上报给手环固件（例如 `65536` 运动投屏、`1048576` 勿扰同步、`2097152` 查找设备、`4194304` 游戏模式），手环据此在腕端展示或隐藏对应功能。
3. **小米专有系统包名与 AIDL 服务绑定**：
   - 部分功能不经过 `RomUtils.isXiaomi()`，直接查询或绑定 `com.xiaomi.bluetooth`、`com.xiaomi.joyose`、`com.miui.notes`、`com.milink.service`、`com.xiaomi.taiyi` / `com.xiaomi.aicr` 等系统组件。
4. **HyperOS 私有 API 与 ContentProvider**：
   - 如反射调用 `android.app.ExtraNotificationManager.syncZenRulesSupported`，或访问 `content://miui.statusbar.notification.public`、`content://com.miui.todo.provider` 等私有接口。

---

## 二、 仅限小米设备（或 HyperOS）可用的功能清单

按底层技术原因分为两类：**A 类为纯软件人为拦截**（功能本身基于通用 Android API，可通过修改 APK 或 Xposed/LSPosed Hook 直接解锁）；**B 类为依赖小米底层系统组件或框架接口**（非小米手机因缺少对应系统服务而不可用或降级）。

### A 类：纯软件判断拦截（共 5 项，可直接通过补丁/Hook 解锁）

| 序号 | 功能名称 | 触发限制条件 | 逆向细节与非小米手机表现 | 关键源码路径 |
| :--- | :--- | :--- | :--- | :--- |
| **A1** | **运动 Vlog（运动实时数据叠加录像）** | `RomUtils.isXiaomi()` + 持久化能力位缓存 + 多进程 `isAppForeground` 竞态 | 手环 10 Pro 主打新特性之一（**在手机端保持运动健康处于前台，从手环运动界面打开「运动录制」开关**，协同拉起 `:device` 进程 `SVideoActivity` / `VideoFragment` 实时叠加心率、配速、距离等动态水印录像，手机侧 `SportCaptureManager.launchCapture` 为空实现，无独立发起按钮）。实测解锁需同时打通三处链路：<br>1. `SportCaptureManagerModule.provideSportCapture()` 硬编码判断 `isXiaomi()` 返回 `65536` 或 `0`；<br>2. 蓝牙重连认证（`WearAuthV2` -> `WearApiCall.getAppCapability()`）直接读取 `com.xiaomi.wearable.core.CapabilityManager` 持久化在 `SharedPreferences` 中的 `key_app_capability`，需同步修正 `CapabilityManagerImpl.getCapabilitiesInt()` 与 `CapabilityManager.getAppCapabilities()` 返回值；<br>3. `SportCaptureComponent.initAppLifeCycleTask()` 未限定 `processName` 且在 `Dispatchers.IO` 异步执行 `SportCapturePreference.INSTANCE.setAppForeground(false)`，导致 `:device` 等子进程启动时将多进程 MMKV 前台标记冲掉为 `false`，使 `SportProjectionHandler` 误判后台并返回 `respAppBackground()` 拒绝拉起相机界面。 | [`SportCaptureManagerModule.java`](../jadx_out/sources/com/xiaomi/fitness/sport_capture/manager/SportCaptureManagerModule.java#L28-L35)<br>[`CapabilityManagerImpl.java`](../jadx_out/sources/com/xiaomi/fitness/capability/CapabilityManagerImpl.java#L41-L48)<br>[`CapabilityManager.java`](../jadx_out/sources/com/xiaomi/wearable/core/CapabilityManager.java#L24-L26)<br>[`SportCaptureComponent.java`](../jadx_out/sources/com/xiaomi/fitness/sport_capture/SportCaptureComponent.java#L61-L93)<br>[`SportProjectionHandler.java`](../jadx_out/sources/com/xiaomi/fitness/sport_capture/SportProjectionHandler.java#L36-L83) |
| **A2** | **来电提醒「陌生来电不提醒」开关** | `RomUtils.isXiaomi()` | 在来电提醒设置页中，`btnStrangeNoNotify`（陌生号码来电不推送至手环）被硬编码 `setVisibility(RomUtils.isXiaomi() ? 0 : 8)` 隐藏，且蓝牙来电过滤处同样判断 `isXiaomi()`。其底层仅依赖标准通讯录联系人姓名匹配。 | [`BaseCallNotifyFragment.java`](jadx_out/sources/com/xiaomi/fitness/notify/callnotify/BaseCallNotifyFragment.java#L1562)<br>[`BleNotifyModel.java`](jadx_out/sources/com/xiaomi/fitness/notify/BleNotifyModel.java#L225-L227) |
| **A3** | **同步手机日历 / 日程**（非白名单品牌被隐藏） | `RomUtils.isXiaomi()` 或云端 `vivo`/`oppo`/`honor` 白名单 | 小米手机无条件显示「同步手机日程」；vivo、OPPO、荣耀需 Android 13+ 且云端配置 `IS_CALENDAR_SYNC_LIST` 开启才显示；**三星、Pixel、一加、魅族、索尼等其他品牌**即使具备标准 Android 日历数据库，入口与后台同步引擎（`SyncEngine`）也会被直接拦截。注意：`CalendarUtils` 在 `isXiaomi() == true` 时会强行查询小米日历私有扩展列（`cursor.getInt(21)` 与 `ExtendedProperties`），因此解锁时应仅令 `DeviceSettingsSyncHelperImpl.isCalendarSyncAndroidVersion()` 返回 `true`，以自动走标准 Android `CalendarContract` 查询分支。 | [`FeatureItemModule.java`](jadx_out/sources/com/xiaomi/fitness/devicesettings/di/FeatureItemModule.java#L586-L594)<br>[`DeviceSettingsSyncHelperImpl.java`](jadx_out/sources/com/xiaomi/fitness/devicesettings/di/DeviceSettingsSyncHelperImpl.java#L107-L125)<br>[`SyncEngine.java`](jadx_out/sources/com/xiaomi/fitness/sync/SyncEngine.java#L637)<br>[`CalendarUtils.java`](jadx_out/sources/com/xiaomi/fitness/sync/util/CalendarUtils.java#L196-L202) |
| **A4** | **手环充满电手机端通知提醒** | `RomUtils.isXiaomi()` | 手环蓝牙上报充满电数据包（`packet.f == 97`，第三参数 `packet` 类型为混淆后的 Protobuf 类 `vxu`）时，App 检查 `if (!RomUtils.isXiaomi())` 直接跳过 `showBatteryFullNotification()`，非小米手机收不到手环充满电通知。 | [`DeviceSettingsComponent.java`](jadx_out/sources/com/xiaomi/fitness/devicesettings/DeviceSettingsComponent.java#L472-L479) |
| **A5** | **睡眠鼾声/梦话监测与波形分析** | `RomUtils.isMiui()`、`RomUtils.isXiaomi()`、`AppUtil.supportMiuiFunction()`、MIUI 自启动 AppOps & `com.miui.powerkeeper` | 手环 10 Pro 无麦克风，睡眠鼾声与梦话记录由手机麦克风配合手环入睡状态完成，完整链路存在六处拦截：<br>1. `SleepTracerImpl.isSupport()` 强制要求 `isMiui()`；<br>2. `:device` 进程 `MiuiFunctionComponent.initMiuiFun()` 前置校验 `AppUtil.INSTANCE.supportMiuiFunction()`，非小米手机直接返回，导致 `SleepTracer.initSleepTrace()`、睡眠报告回调及 `userAge`（供 `BehaviorReportGenerator` 计算报告，未初始化会抛异常）未初始化；<br>3. **MIUI 自启动校验死锁**：原生 `SleepSettingViewModel`（经 `SleepPermissionSettingUtil.getAutoStartEnabled()`）与 RN `YRNSleepSnoreModule.getAutoStartEnabled` 均调用 `AutoStarterImpl.canAutoStart()` 检测 MIUI 私有 AppOps `10008`，非小米手机恒为 `false`；<br>4. **MIUI 省电精灵校验死锁**：`BackgroundRestrictionUtil`（位于 `health` 与 `sleep.trace.util` 两包中）查询 `content://com.miui.powerkeeper.configure/userTable`，非小米手机因不存在该 Provider 返回 `-1`（`LEVEL_INVALID`），导致 `isNoRestrictedLevel` 返回 `null`（`!= true`），使引导页 `SleepSnoreDetectionPermissionSettingsActivity` 下一步按钮永久 `setEnabled(false)` 无法开启；<br>5. **RN 睡眠页入口判定**：v3.62.0 睡眠与睡眠设置页由 React Native 渲染，JS 侧读取 `CommonBridgeModule.getConstants()` 中的 `"IsMiui"`（校验 `Build.MANUFACTURER == "Xiaomi"`）与 `"isXiaomi"`（`RomUtils.isXiaomi()`）决定是否展示手机睡眠与鼾声梦话监测入口；<br>6. RN 鼾声波形模块 `YRNSleepSnoreModule.getWaveform` 对非小米手机直接报错 `"getWaveform only supported on Xiaomi ROM"`；<br>7. 睡眠详情页 `SleepDayItemFragment.upDateSleepAudioInstruction()` 依赖 `isXiaomi()` 展示麦克风录音权限提醒横幅（同页 `updateSleepPermissionSettingInstruction()` 会触发 MIUI 专属权限弹窗，不应放行）。 | [`SleepTracerImpl.java`](../jadx_out/sources/com/xiaomi/fitness/sleep/trace/SleepTracerImpl.java#L304-L306)<br>[`MiuiFunctionComponent.java`](../jadx_out/sources/com/xiaomi/fitness/MiuiFunctionComponent.java#L234-L245)<br>[`CommonBridgeModule.java`](../jadx_out/sources/com/xiaomi/wearable/yrn/modules/CommonBridgeModule.java#L1063-L1131)<br>[`AutoStarterImpl.java`](../jadx_out/sources/com/xiaomi/fitness/auto/start/AutoStarterImpl.java#L107-L112)<br>[`BackgroundRestrictionUtil.java`](../jadx_out/sources/com/xiaomi/fitness/health/BackgroundRestrictionUtil.java#L62-L116)<br>[`SleepSnoreDetectionPermissionSettingsActivity.java`](../jadx_out/sources/com/xiaomi/fitness/health/sleep/ui/SleepSnoreDetectionPermissionSettingsActivity.java#L56-L122)<br>[`YRNSleepSnoreModule.java`](../jadx_out/sources/com/xiaomi/wearable/yrn/components/sleep/YRNSleepSnoreModule.java#L979-L981)<br>[`SleepDayItemFragment.java`](../jadx_out/sources/com/xiaomi/fitness/health/sleep/ui/SleepDayItemFragment.java#L893-L908) |

---

### B 类：依赖小米 / HyperOS 专有系统服务与私有接口（共 11 项）

| 序号 | 功能名称 | 依赖系统版本 / 组件 | 逆向细节与非小米手机表现 | 关键源码路径 |
| :--- | :--- | :--- | :--- | :--- |
| **B1** | **焦点通知同步**（外卖/打车/快递/航旅实时进度卡片）及**运动焦点通知** | HyperOS + `miui.focus.param` + `content://miui.statusbar.notification.public` | 手环端实时进度卡片需解析通知 `extras` 中的 HyperOS 专有字段 `miui.focus.param`（涵盖外卖、打车、快递、高铁航班、验证码、米家告警等模板）。非小米手机通知不含该扩展字段，手环仅接收普通文本通知；手机端发起运动时也无法展示系统焦点通知。 | [`NotificationFocusManager.java`](jadx_out/sources/com/xiaomi/fitness/notify/focus/NotificationFocusManager.java#L94-L105)<br>[`SendFocusNotification.java`](jadx_out/sources/com/xiaomi/fitness/sport_manager/focus/SendFocusNotification.java#L238-L252) |
| **B2** | **勿扰模式双向同步** | `isXiaomi()` + 反射 `ExtraNotificationManager.syncZenRulesSupported` + `miui.intent.action.ZEN_RULE_CHANGED` | 宿主内置两套同步机制：旧版 `ZenUtils`（标准 `NotificationManager` + `Settings.Global("zen_mode")`）在 Android 15+（`SDK_INT >= 35`）被硬编码禁用；新版规则级同步 `ZenModeSyncHelper`（能力位 `1048576` + 设备 V3 能力位 `& 4`，协议 `vxu(2, 109/110)`）通过反射 `android.app.ExtraNotificationManager` 读写规则。在非小米手机上可通过 Hook `ZenModeSyncHelper` 并桥接标准 `NotificationManager.getCurrentInterruptionFilter()` / `setInterruptionFilter()` 与 `ACTION_INTERRUPTION_FILTER_CHANGED` 广播（需授予「勿扰权限」）重建双向实时同步。 | [`ZenRuleSyncModule.java`](../jadx_out/sources/com/xiaomi/fitness/devicesettings/di/ZenRuleSyncModule.java#L18-L25)<br>[`ZenModeSyncHelper.java`](../jadx_out/sources/com/xiaomi/fitness/devicesettings/common/zenmode/ZenModeSyncHelper.java#L361-L548)<br>[`ZenUtils.java`](../jadx_out/sources/com/xiaomi/fitness/devicesettings/utils/ZenUtils.java#L242-L278) |
| **B3** | **手机系统时钟闹钟同步 & 睡眠作息联动** | `isXiaomi()` + `com.android.deskclock`（`versionCode >= 13010901`） | 通过 `AlarmConsoleService` 与 `content://com.android.deskclock.additionProvider/bedtime` 同步小米系统时钟闹钟、法定节假日及作息时间。非小米手机只能在运动健康 App 内独立管理手环闹钟，手机自带闹钟响铃时无法在手环联动提醒或关闭。 | [`FeatureItemModule.java`](jadx_out/sources/com/xiaomi/fitness/devicesettings/di/FeatureItemModule.java#L810-L829)<br>[`AlarmConsoleService.java`](jadx_out/sources/com/xiaomi/fitness/devicesettings/common/alarm/AlarmConsoleService.java#L300-L307)<br>[`SleepModelManager.java`](jadx_out/sources/com/xiaomi/fitness/devicesettings/bluttooth/sleepmodel/SleepModelManager.java#L77) |
| **B4** | **手环蓝牙解锁手机**（含解锁距离档位） | `isXiaomi()` + `com.xiaomi.bluetooth`（`BluetoothUnlockService`） | 绑定小米蓝牙系统组件中的 `miui.bluetooth.mible.BluetoothUnlockService` 与 `MiuiSecurityBluetoothSettings`。非小米手机完全隐藏「解锁手机」设置项。 | [`DeviceModelExtKt.java`](jadx_out/sources/com/xiaomi/fitness/devicesettings/common/extensions/DeviceModelExtKt.java#L612-L627)<br>[`DeviceManagerComponent.java`](jadx_out/sources/com/xiaomi/fitness/device/manager/DeviceManagerComponent.java#L1134-L1145) |
| **B5** | **同步手机系统待办**（小米笔记双向同步） | `com.miui.notes`（`versionCode >= 583`）+ `content://com.miui.todo.provider` | 检测到小米笔记满足版本时显示「同步手机待办」，支持手环与手机系统待办双向同步与打勾完成；**非小米手机自动降级**为 App 内置独立待办页面（`TodoRemindFragment`），只能在运动健康 App 内手动新建待办。 | [`TodoExtKt.java`](jadx_out/sources/com/xiaomi/fitness/devicesettings/bluttooth/todo/TodoExtKt.java#L95-L106)<br>[`MiuiTodoSettingHelper.java`](jadx_out/sources/com/xiaomi/fitness/devicesettings/bluttooth/todo/miui/MiuiTodoSettingHelper.java#L28-L41) |
| **B6** | **人像景深相册表盘**（人物主体抠图遮挡时间） | 小米太乙 AI `com.xiaomi.taiyi` 或澎湃视觉服务 `com.xiaomi.aicr` | 相册表盘的景深分层抠图依赖绑定系统级 AI 图像分割服务（`SegmentAbility` / `IImageSegmentService`）。非小米手机 `FaceEditPhotoCropManager.isSupport()` 返回 `false`，仅可使用普通平面裁剪照片表盘，无时间置于人物背后的层次效果。 | [`FaceEditPhotoCropManager.java`](jadx_out/sources/com/xiaomi/fitness/watch/face/edit/photo/crop/FaceEditPhotoCropManager.java#L138-L163)<br>[`r1f.java`](jadx_out/sources/defpackage/r1f.java#L21-L89) |
| **B7** | **游戏模式联动**（游戏状态显示、防打扰、复活倒计时提醒） | `com.xiaomi.joyose`（小米游戏加速服务）+ `com.xiaomi.joyose.forground_game` 广播 | 手环 10 Pro 新增的游戏模式需检测系统内置 `com.xiaomi.joyose` 达标才上报能力位 `4194304` 并开放设置项；非小米手机隐藏该入口。 | [`FeatureItemModule.java`](jadx_out/sources/com/xiaomi/fitness/devicesettings/di/FeatureItemModule.java#L1271-L1274)<br>[`GameModeExternalImp.java`](jadx_out/sources/com/xiaomi/fitness/devicesettings/common/gamemode/GameModeExternalImp.java#L734-L752) |
| **B8** | **小米查找设备网络 / 离线查找定位** | `isAtLeastHyperOS3()` + `com.xiaomi.finddevice`（Lyra 离线查找网络） | 接入小米全球查找网络实现断连离线定位需 HyperOS 3 及以上系统支持（上报能力位 `2097152`）。非小米手机仅支持蓝牙连接范围内的常规「查找手环（振动响铃）」。 | [`IWearableExternalImp.java`](jadx_out/sources/com/xiaomi/fitness/devicesettings/IWearableExternalImp.java#L909-L929)<br>[`MiFindDeviceFragment.java`](jadx_out/sources/com/xiaomi/fitness/devicesettings/di/MiFindDeviceFragment.java#L143-L245) |
| **B9** | **双持手机通知同步 & 小米妙享中心 / 电视健身投屏** | HyperOS（双持要求 HyperOS 3+）+ `com.milink.service` + `com.xiaomi.mi_connect_service` | 同时接收两台手机（如小米 + iPhone）通知转发、妙享中心音频控制流转及小米电视健身课程投屏均依赖 `com.milink.service`（且 `MainComponet` 会校验运动健康与 `mi_connect_service` 的系统签名一致性）。 | [`PackageUtil.java`](jadx_out/sources/com/xiaomi/fitness/milink/util/PackageUtil.java#L17-L62)<br>[`MilinkHelper.java`](jadx_out/sources/com/xiaomi/fitness/milink/util/MilinkHelper.java#L1051-L1057)<br>[`MainComponet.java`](jadx_out/sources/com/xiaomi/fitness/main/register/MainComponet.java#L31-L36) |
| **B10** | **MIUI 系统级紧急 SOS 联动** | `isXiaomi()` + `Settings.Secure("key_miui_sos_enable")` + `miui.intent.action.LAUNCH_SOS` | 非小米手机仍可使用手环紧急联系人蓝牙直拨，但无法联动小米手机系统的 SOS 位置短信群发与锁屏医疗急救卡自动弹出。 | [`EmergencyContactViewModel.java`](jadx_out/sources/com/xiaomi/fitness/devicesettings/bluttooth/emergencycontact/EmergencyContactViewModel.java#L230-L237)<br>[`EmergencyContactHelper.java`](jadx_out/sources/com/xiaomi/fitness/devicesettings/bluttooth/emergencycontact/EmergencyContactHelper.java#L89-L135) |
| **B11** | **生态外设解锁与部分数字车钥匙限制** | 小米笔记本（PC 端） / 小米钱包 `mi_wallet`（部分车钥匙） | 1. **解锁笔记本**：App 手机端本身不限制手机品牌，但被解锁电脑须为运行小米智能互联/MIUI+ 的小米/Redmi 笔记本；<br>2. **NFC 车钥匙**：比亚迪（`byd_car_keys`）等通过车企 App 写卡不受手机品牌限制，但通过 `source_channel=mi_wallet` 开通的部分数字车钥匙依赖小米钱包组件。 | [`AuthorizeUnlockFragment.java`](jadx_out/sources/com/xiaomi/fitness/devicesettings/base/unlock/laptop/AuthorizeUnlockFragment.java#L57-L65)<br>[`NfcManagerImpl.java`](jadx_out/sources/com/xiaomi/fitness/nfc/export/NfcManagerImpl.java#L281-L289) |

---

### 附：仅影响手机端自身体验（与手环硬件无关）的小米限制项

- **手机屏下指纹测心率（及旧版原生心率页测心率入口）**：[`FingerprintDetectManager.java`](jadx_out/sources/com/xiaomi/fitness/heartrate/finger/FingerprintDetectManager.java#L163-L179) 依赖 MIUI 私有指纹硬件接口与系统属性；旧版原生心率页 [`HrmDayWeekMonthFragment.java`](jadx_out/sources/com/xiaomi/fitness/health/hrm/HrmDayWeekMonthFragment.java#L1225) 调用 [`HeartrateMeasurerImpl.isEnableDetect()`](jadx_out/sources/com/xiaomi/fitness/heartrate/HeartrateMeasurerImpl.java#L135-L140) 仍要求 `RomUtils.INSTANCE.isMiui()`（当前默认运行的 RN 心率页已放开摄像头测心率，见下文第三节）。
- **手机传感器协处理器计步、步态分析与 AI 运动场景感知**：[`PhoneStepsProviderImpl.java`](jadx_out/sources/com/xiaomi/fitness/steps/PhoneStepsProviderImpl.java#L40)、[`PhoneGaitProviderImpl.java`](jadx_out/sources/com/xiaomi/fitness/gait/PhoneGaitProviderImpl.java#L37)、[`MotionRecognizerImpl.java`](jadx_out/sources/com/xiaomi/fitness/motion/recognition/MotionRecognizerImpl.java#L56-L58)。
- **户外跑步配速联动小米音乐（BPM 歌单）**：[`SportMusicManager.java`](jadx_out/sources/com/xiaomi/fitness/sport_manager/music/SportMusicManager.java#L346-L349)（要求 `isXiaomi()` 且安装 `com.miui.player`）。
- **环境音识别无障碍推送（婴儿哭声 / 门铃告警上腕）**：[`NotificationManagerImpl.java`](jadx_out/sources/com/xiaomi/fitness/notify/notification/NotificationManagerImpl.java#L157-L166)（依赖小米无障碍 `com.miui.accessibility`）。

---

## 三、 澄清：常被误传“仅限小米手机”，但源码证实非小米 Android 手机【完全可用】的功能

| 功能名称 | 源码核验结论 | 源码依据 |
| :--- | :--- | :--- |
| **蓝牙遥控拍照** | **非小米 Android 手机可用**。采用标准蓝牙 HID 协议模拟快门输入，无任何 `isXiaomi()` 拦截。 | [`PhotoSetViewModel.java`](jadx_out/sources/com/xiaomi/fitness/devicesettings/huami/photo/PhotoSetViewModel.java#L403-L420) |
| **手环找手机（含静音强制响铃）** | **非小米 Android 手机可用**。通过标准 `AudioManager` 拉高音量播放内置音频，只需允许 App 后台运行。 | [`FindPhoneHelperImpl.java`](jadx_out/sources/com/xiaomi/fitness/devicesettings/common/findPhone/FindPhoneHelperImpl.java#L9-L65) |
| **手环截屏自动保存至手机相册** | **非小米 Android 手机可用**。`WatchScreenshotModule` 无条件上报能力位 `16777216`。 | [`WatchScreenshotModule.java`](jadx_out/sources/com/xiaomi/fitness/devicesettings/di/WatchScreenshotModule.java#L16-L19) |
| **NFC 公交卡与门禁卡模拟** | **非小米 Android 手机可用**。开卡、充值与门禁模拟均内置于 App 的 `tsmclient` 模块中，不依赖小米钱包系统服务。 | [`NfcModule.java`](jadx_out/sources/com/xiaomi/fitness/nfc/di/NfcModule.java#L24) |
| **早晚简报通知** | **非小米 Android 手机可用**。仅校验手环固件 `DEVICE_CAPABILITY_SUPPORT_BRIEFING_NOTIFICATION` 能力位。 | [`FeatureItemModule.java`](jadx_out/sources/com/xiaomi/fitness/devicesettings/di/FeatureItemModule.java#L1081-L1084) |
| **健康监测（含睡眠 HRV）与独立 GNSS 运动** | **全平台可用**。全部健康传感器、心率广播、150+ 运动模式、常规表盘市场均无手机品牌限制。 | [`FeatureItemModule.java`](jadx_out/sources/com/xiaomi/fitness/devicesettings/di/FeatureItemModule.java#L1336-L1581) |
| **手机摄像头测心率** | **非小米 Android 手机可用（国内地区）**。v3.62.0 默认运行的 RN 心率页（`assets/builtin_bundles_skytree/health.zip` 中的 `PhoneMeasureCard`）仅校验 Android 平台与 `REGION_CN`，点击后经 `heart_rate_detection` 路由直接拉起 `CameraDetectActivity`，跳过 `HeartrateMeasurerImpl.isEnableDetect()` 的 `isMiui()` 校验。 | [`IntentHelper.java`](jadx_out/sources/com/mi/health/router/business/IntentHelper.java#L202-L214)<br>[`CameraDetectActivity.java`](jadx_out/sources/com/xiaomi/fitness/heartrate/ui/CameraDetectActivity.java) |

---

## 四、 后续修改 / 去限制改造建议

1. **低成本高收益解锁（优先推荐）**：针对 **A1（运动 Vlog）**、**A2（陌生来电不提醒）**、**A3（全品牌日历同步）**、**A4（充满电通知）**、**A5（睡眠鼾声监测与波形）**，仅需对这 5 项涉及的目标方法做局部精准补丁/Hook，切勿全局粗暴修改 `RomUtils.isXiaomi() = true` 或 `AppUtil.supportMiuiFunction() = true`（否则会误触发 `MainComponet` 签名校验、MIUI 专属权限跳转 Intent 崩溃、日历私有扩展列查询异常或手机协处理器计步空转）。Xposed 实现时建议：
   - 使用 `ThreadLocal` 调用栈作用域在目标方法执行期间局部放行 `RomUtils.isXiaomi()` / `AppUtil.supportMiuiFunction()`；
   - 运动 Vlog 需同步修正 `CapabilityManagerImpl.getCapabilitiesInt()` 与 `com.xiaomi.wearable.core.CapabilityManager.getAppCapabilities()` 中的 `65536` 能力位，并拦截子进程 `SportCaptureComponent.initAppLifeCycleTask` 对多进程 MMKV `isAppForeground` 的误覆盖；
   - 日历同步仅拦截 `DeviceSettingsSyncHelperImpl.isCalendarSyncAndroidVersion()` 返回 `true`；
   - 睡眠鼾声监测除放行支持判定与 `:device` 初始化外，还需为非小米系统绕过 `AutoStarterImpl.canAutoStart()`，并在 `BackgroundRestrictionUtil.queryRestrictionLevel()` 返回 `-1`（缺少 `com.miui.powerkeeper`）时回退返回 `0`（无限制）；
   - 对含混淆参数类型的方法（如 `batteryDataHandler.handlePacket(String, int, vxu)`）按方法名与参数数量匹配，并对易被 ART AOT 内联的外层调用方执行 `deoptimize`；
   - 确保 Hook 同时在 `com.mi.health` 主进程与 `:device` 子进程生效。
2. **进阶替代实现（按需评估）**：
   - **B2（勿扰双向同步）**：可借助 Android 标准 `NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED` 广播替换 `ExtraNotificationManager` 反射与 `ZEN_RULE_CHANGED`，在非小米手机上重建勿扰同步。
   - **B6（人像景深表盘）**：可在 `FaceEditPhotoCropManager` 中接入 Google ML Kit Subject Segmentation 替代 `com.xiaomi.taiyi` 分割接口，使非小米手机也能生成景深遮挡表盘。
