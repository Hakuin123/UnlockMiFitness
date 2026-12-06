<div align="center">
  <img src="docs/icon_preview.png" width="120" alt="UnlockMiFitness Logo" />
  <h1>UnlockMiFitness</h1>
</div>

[![Release](https://img.shields.io/github/v/release/Hakuin123/UnlockMiFitness?style=for-the-badge&label=Release)](https://github.com/Hakuin123/UnlockMiFitness/releases)
[![Downloads](https://img.shields.io/github/downloads/Hakuin123/UnlockMiFitness/total?style=for-the-badge&label=Downloads)](https://github.com/Hakuin123/UnlockMiFitness/releases)
![Android](https://img.shields.io/badge/Android-9.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)
![LSPosed](https://img.shields.io/badge/LSPosed-API%20102-0078D4?style=for-the-badge)

UnlockMiFitness 是一款面向非小米手机用户的 Xposed / LSPosed 模块，用于解除「小米运动健康」对小米手环 10 Pro 及其他小米穿戴设备的部分软件限制，在任意品牌的 Android 设备上正常使用原本仅限小米手机开放的穿戴联动功能。

## 主要功能

所有功能均支持在模块内独立开关，点击对应条目即可查看功能说明与生效方式：

| 功能名称       | 介绍                                                                                                                                        |
| :------------- | :------------------------------------------------------------------------------------------------------------------------------------------ |
| 运动 Vlog      | 仅支持小米手环 10 Pro。在手环端开启运动后，手机端可自动弹出带有实时运动数据水印的录像界面。                                                 |
| 陌生来电不提醒 | 入口：`设备 -> 通知设置 -> 来电提醒 -> 陌生来电不提醒`。开启后，非通讯录联系人的陌生来电将不再推送至穿戴设备。                              |
| 同步手机日程   | 入口：`设备 -> 应用设置 -> 手机日程同步`。在任意品牌手机上将系统日历中的日程同步至穿戴设备。                                                |
| 充满电通知提醒 | 当穿戴设备电量充满时，手机端自动弹出系统通知提醒。                                                                                          |
| 鼾声与梦话监测 | 入口：`健康 -> 睡眠 -> 右上角三点 -> 睡眠设置 -> 鼾声与梦话监测`。解除非小米机型上的自启动与省电策略校验限制，并恢复睡眠页的鼾声波形显示。  |
| 勿扰模式同步   | 入口：`设备 -> 系统设置 -> 勿扰模式同步`。使用 Android 标准勿扰接口实现手机与穿戴设备的勿扰状态双向同步（需授予小米运动健康系统勿扰权限）。 |

## 使用要求

- 系统版本：Android 9.0 及以上
- 框架要求：支持 Xposed API 102
- 目标应用：已安装「小米运动健康」（`com.mi.health`）

## 安装与使用步骤

1. **下载安装**：前往本项目的 [Releases 页面](https://github.com/Hakuin123/UnlockMiFitness/releases) 下载最新版本的 APK 文件并安装。
2. **激活模块**：打开 LSPosed 管理器，进入「模块」列表，启用 **UnlockMiFitness**，并确认作用域已勾选 **小米运动健康**（模块已声明静态作用域）。
3. **重启目标应用**：在系统应用管理中强行停止「小米运动健康」，然后重新打开。
4. **配置功能开关**：打开 UnlockMiFitness，确认模块已激活，按需开启想要使用的功能。
5. **在小米运动健康中启用**：
   - 若修改了标注「重启小米运动健康后生效」的开关，请先彻底关闭并重启「小米运动健康」。
   - 按照上方功能表中的「使用入口」，在小米运动健康内打开对应的功能开关即可。

## 反馈与支持

请在 [GitHub Issues](https://github.com/Hakuin123/UnlockMiFitness/issues) 提交反馈。提交问题时，建议附上模块「设置 -> 运行环境」页面的截图或文字信息（包含手机型号、系统版本、小米运动健康版本和模块版本），以便更快定位问题。

## 许可证

本项目采用 [GNU General Public License v3.0](./LICENSE) 进行授权。

## 免责声明

- 本项目仅供个人学习与技术交流使用，与小米科技有限责任公司无任何关联。
- 请遵守相关法律法规及软件使用协议，使用本模块所产生的一切后果由使用者自行承担。
