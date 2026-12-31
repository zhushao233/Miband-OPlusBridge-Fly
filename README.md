# 米系穿戴桥接·飞跃版

[![Release](https://img.shields.io/github/v/release/zhushao233/Miband-OPlusBridge-Fly?style=flat-square&label=release)](https://github.com/zhushao233/Miband-OPlusBridge-Fly/releases)
[![License](https://img.shields.io/badge/license-AGPL--3.0--or--later-blue?style=flat-square)](LICENSE)
[![Android](https://img.shields.io/badge/Android-16%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](#安装)
[![LSPosed](https://img.shields.io/badge/LSPosed-API%20102-FF6B6B?style=flat-square)](https://github.com/JingMatrix/Vector)
[![QQ Group](https://img.shields.io/badge/QQ%20group-338231878-12B7F5?style=flat-square&logo=tencentqq&logoColor=white)](https://qm.qq.com/q/gCWCvDEYZW)

<img src="icon.png" width="96" alt="米系穿戴桥接·飞跃版">

**Miband-OPlusBridge-Fly** 是 [Miband-OPlusBridge](https://github.com/MiaM1ku/Miband-OPlusBridge) 的独立分支，包名为
`io.github.zhushao233.mibandoplusbridge.fly`。

LSP仓库: https://github.com/Xposed-Modules-Repo/io.github.zhushao233.mibandoplusbridge.fly

把小米运动健康能用 **SPP** 连上的手环接到 ColorOS **设备空间** 和 **OPPO 健康**。

在设备空间里管理手环、查看连接与电量，并把步数、心率、静息心率、步行平均心率、睡眠与手表测量的心电写入 OPPO 健康。
手机通知和来电转到手环，当前播放走 OPPO 健康自己的音乐控制。支持小米手环 8 及之后的型号。

手环上开启「仅锁屏时通知」后，手机亮屏使用时的通知会留在手机上，与 OPPO 健康的亮屏推送开关同时生效。


完整兼容范围与验证状态见 [设备支持列表](DEVICE_SUPPORT.md)。

**声明**：本仓库主要部分均为 AIGC，可能有缺陷，欢迎审查和 PR。

## 社区

 **Telegram 频道:**
 [OplusBridge_Fly_Channel](https://t.me/OplusBridge_Fly_Channel)
 
**Telegram 交流群:**
 [OPlusBridge_Fly](https://t.me/OPlusBridge_Fly)

**QQ 群:**
[点击加入群聊](https://qm.qq.com/q/gCWCvDEYZW) (群号:338231878)


## 功能

- **设备空间**：绑定、连接状态、电量、上次同步，以及设备详情和「同步剩余项目」。
- **健康写入**：步数、心率、静息心率、步行平均心率、睡眠；支持历史日汇总核对与校正。
- **手表心电**：用户在手表上主动测量后，手表会把心电发送给已连接的手机端；桥接时由主模块自动接收并写入 OPPO 健康，与步数、心率等健康数据一样无需单独设置。
- **通知与来电**：手机通知、来电、查找手机、免打扰同步；连接断开后由前台服务重连。
- **融合设备中心**：在「工具 → 融合设备中心」二级页面按需开启后，手环侧显示「我的手机」和耳机播放目标，同步媒体信息，支持播放控制、播放设备切换和媒体音量调节。默认关闭，Debug 与 Release 均可使用；当前稳定范围仅包含手机与耳机路由目标。
- **常驻通知样式**：在「设置 → 通知 → 常驻通知」中即时切换简洁通知与高级通知，或用九种变量编辑
  手环连接卡片的标题与正文；变量可点按或拖入输入框，倒计时可选秒级胶囊、分钟级正文变量或隐藏。
- **工具**：天气同步、入睡后暂停音乐、闹钟、协议测试、设备日志导出。
- **辅助功能**：在「设置 → 辅助功能」中打开 AstroBox；打开前先断手环连接，回到桥接后自动恢复连接。
- **更新检查**：关于页支持自动与手动检查更新，可配置本地 GitHub Token 以缓解 GitHub API
  速率限制；检查结果与速率限制提示直接在关于页内显示。
- **Health Connect 中枢**：在工具页底部的「拓展」中开启后，把本机健康记录单向镜像到
  系统 Health Connect，覆盖步数、心率、静息心率、血氧与睡眠阶段。
- **语音助手**：接管手环原生语音页，把手环上传的 Opus 音频转写后交给所配置的模型，
  支持 OpenAI、DeepSeek、Kimi、通义千问、OpenRouter 和自定义 OpenAI 兼容接口。
  对话与转写已稳定支持；闹钟、音乐、查找手机等手环指令仍为实验功能。
- **界面**：ColorOS 17「凝光视效」底栏与模糊顶栏、大标题随滚动折叠、越界回弹；
  可在 Miuix / Material 主题间切换，跟随系统深色模式；界面字体可在系统默认与
  Jost Light 之间切换。
- **运动 GPS 中继（实验）**：手环发起健走、跑步等运动时，把手机定位按秒发送给手环，
  恢复实时配速、距离和轨迹。

## 工作原理

<img src="docs/images/workflow.png" width="900" alt="米系穿戴桥接工作原理">

小米手环通过 **SPP / BLE** 与桥接模块保持连接。模块在系统层完成协议转换和事件路由：
把步数、心率、静息心率、睡眠与心电写入 OPPO 健康，向设备空间提供绑定、连接状态与设备卡片，
并把手机通知和来电转发到手环。小米运动健康只在首次导入绑定时参与。

## GPS 中继

非独立 GPS 手环通过手机定位获得运动中的配速和距离。工具页的「运动与定位」卡片
提供「GPS 中继」开关，默认关闭。

- 需要「精确位置」权限；只给大致位置时手环收不到定位。
- 手环进入运动就绪页时即开始定位，GNSS 指示与 GO 变色依赖持续发送的定位帧；
  暂停时按官方行为继续定位，结束或断连后停止。
- 已在小米手环 9 NFC 健走实测：就绪页 GNSS、GO 变色、运动距离与步频正常；
  暂停界面下定位帧仍持续，与官方 App 抓包一致；运动结束后 OPPO 健康可显示地图轨迹。
- 定位以 GPS 为主，同时借助融合定位和网络定位加快首次定位；精度超过 50 米时先不发送。
- 室内或遮挡严重时可能长时间没有可用定位，请到开阔处等待 GNSS 就绪。
- 定位期间耗电会增加，实测范围因机型和信号而异。
- 锁屏或深后台场景受 ColorOS 定位策略影响；若手环运动中配速一直为零，请把本应用的
  位置权限设为「始终允许」，并在运动前打开一次应用。
- 与小米运动健康同时连接会争用 SPP，使用时请保持官方 App 暂停。

## Health Connect 中枢

工具页底部「拓展」中的「Health Connect 中枢」把桥接层已经保存的健康记录单向写入系统
Health Connect，不改变 OPPO 健康原有的写入链路，也不依赖新的第三方库。

- 覆盖步数日汇总、连续心率、静息心率、血氧读数和带阶段的睡眠会话。
- 首次开启会回填最近 90 天；之后在健康记录就绪或打开应用时按增量同步，
  自动同步有 30 分钟冷却。
- 同步使用稳定的客户端记录 ID 与来源版本，重复同步会更新同一条记录，避免重复堆叠。
- 开启时需要授予 Health Connect 的步数、心率、静息心率、血氧和睡眠写入权限；权限页中的
  隐私说明入口由应用内的「Health Connect 隐私说明」提供。
- 「立即同步到 Health Connect」可手动重试；关闭开关只停止后续镜像，
  已写入 Health Connect 的记录仍由系统保留。
- OPPO 健康 6.11.11 及以上已自带 Health Connect 集成，本模块默认停止自动镜像；
  已写入记录保留，旧版本仍按用户开关工作。

## 手表心电同步

心电不是自动测量的：用户在手表上发起并完成测量后，手表会把这次心电主动发送给当前连接的
手机端。正常配对时接收方是小米运动健康；桥接连接时接收方是主模块。

- 主模块在桥接会话中接收手表发来的 dailyType 11 心电文件，解析后写入 OPPO 健康；不读取
  小米运动健康的数据库或文件。
- 心电记录按来源文件去重；OPPO 健康中已有的同一时间段或相同 ID 的记录不会被重复写入。
- OPPO 健康未运行时，心电记录先保存在本机队列，打开 OPPO 健康后继续写入；OPPO 健康的
  同步服务可能把记录带到云端。
- 心电同步随桥接连接和健康导入自动进行，没有单独的开关或工具页卡片；停用模块后停止后续接收，
  已经写入 OPPO 健康的记录由 OPPO 健康保留。
- 需要在手表上测量一次；主模块不能替用户发起测量，也不能从小米运动健康补录历史心电。
- 仅适用于本身具备心电测量功能的手表；小米手环 9 等没有心电测量的手环不会产生 dailyType 11
  文件，因此不会导入心电记录。模块按实际收到的文件处理，不维护型号白名单。

## 安装

1. 安装支持 libxposed API 102 的框架（Zygisk），例如 [Vector](https://github.com/JingMatrix/Vector)。
2. 安装本模块 APK，在 LSPosed 中启用，作用域勾选：
   - `com.heytap.mydevices`（设备空间）
   - `com.heytap.health`（OPPO 健康）
   - `com.mi.health`（导入绑定时需要）
   - `com.coloros.alarmclock`（时钟）
3. 在 KernelSU 中为「米系穿戴桥接·飞跃版」授权。拿到 root 后，应用会为自身和 OPPO 健康打开
   ColorOS 的「自启动」与「关联启动」。
4. 打开应用，依次完成 Root 检查、导入绑定和添加到健康。
5. 首次安装或更新模块后，若宿主仍加载旧代码，强停「设备空间」和「OPPO 健康」再打开。

系统要求：Android 16（API 36）及以上，ColorOS 16 / 17。

## 项目来源

本项目的代码来源链如下：

1. **原始上游**：[MiaM1ku/Miband-OPlusBridge](https://github.com/MiaM1ku/Miband-OPlusBridge)
   —— 原始桥接实现，作者 MiaM1ku 及原项目贡献者。
2. **旧 fork**：[zhushao233/Miband-OPlusBridge](https://github.com/zhushao233/Miband-OPlusBridge)
   —— 在原始上游基础上加入语音助手、COUI 界面翻新等二次开发。
3. **本仓库**：`Miband-OPlusBridge-Fly` —— 从旧 fork 的 `1.14.0`（`138-1.14.0`）基线独立，
   使用新包名和新发布通道，后续在此单独维护。

原始项目及旧 fork 的版权归其各自作者所有。本仓库保留 `LICENSE`、`NOTICE` 及全部第三方许可声明；
详见 [版权](#版权) 与 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

## 二次开发内容

相对原始上游，本仓库包含以下已经合入的二次开发：

- **独立发行**：新的 `applicationId`、启动器名称「米系穿戴桥接」（关于页显示全名
  「米系穿戴桥接·飞跃版」）、版本号 `1.17`，更新检查指向本仓库 Releases。
- **COUI 界面翻新**（原 fork PR #12，随 1.13.0 合入）：ColorOS 17 风格底栏、模糊顶栏、
  大标题折叠、短页面折叠、越界回弹与跟手位移；`coui/` 为 COUI-Kit 的本地源码 fork。
- **手环语音助手**（原 fork PR #11，随 1.14.0 合入）：AIVS 指令编解码、Opus 解码与本地语音活动检测、
  增量转写、对话历史、手环端闹钟/音乐/查找手机等指令。
- **工程整理**：包名与源码目录迁移、构建脚本和兼容性清单同步、README 与许可说明重写。

## 与旧版的关系

| 项目 | 旧版 | 本版本 |
| --- | --- | --- |
| 包名 | `io.github.miam1ku.mibandoplusbridge` | `io.github.zhushao233.mibandoplusbridge.fly` |
| 应用名 | 米系穿戴桥接 | 米系穿戴桥接·飞跃版 |
| 版本号 | 上游版本号 | `1.17`（Fly 独立编号，与上游版本不可直接比较） |
| 数据 | 旧包独立保存 | 新包独立保存，需要重新导入绑定 |

两个包名不同，技术上可以同时安装，但同一时间通常只能有一个模块实例运行。
请只保留一个版本，避免重复接管宿主、通知和健康写入。

从旧版切换到本版本时，请先卸载旧版（或在 LSPosed 中停用旧模块），
再启用「米系穿戴桥接·飞跃版」，并在应用内重新执行「检查 Root → 导入绑定 → 添加到健康」。

## 构建

需要 JDK 21、Android SDK（`compileSdk 37`、`buildTools 37.0.0`）。

```bash
git submodule update --init --recursive
./gradlew :app:assembleDebug
```

单元测试：

```bash
./gradlew :app:testDebugUnitTest :coui:testDebugUnitTest
```

限时公测 Debug 构建可传入到期时间戳（Unix 毫秒）。到期后主页、引导页和连接服务会停止：

```bash
./gradlew :app:assembleDebug -PbetaExpiresAtMs=1796513400000
```

不传该参数时 `BETA_EXPIRES_AT_MS=0`，构建不受时限控制。

正式构建使用 `signing.properties` 或环境变量提供签名：

```text
OPLUSBAND_KEYSTORE
OPLUSBAND_STORE_PASSWORD
OPLUSBAND_KEY_ALIAS
OPLUSBAND_KEY_PASSWORD
```

`signing.properties` 可填写 `storeFile`、`storePassword`、`keyAlias`、`keyPassword`。

- 无签名配置：`assembleDebug` 仍可构建，APK 使用 Android 默认调试签名。
- 无签名配置：`assembleRelease` 会失败，并在报错中提示配置方式。
- 有签名配置：Debug 与 Release 都可构建。

## 发布

推送 `{versionCode}-{versionName}` 或 `v*` 格式的 tag 后，GitHub Actions 会运行测试、构建
Debug 与 Release APK，并把两者发布到本仓库的 Releases：

```bash
git tag -a 151-1.17 -m "1.17（151）"
git push origin 151-1.17
```

仓库 Secrets 需要配置：

- `OPLUSBAND_KEYSTORE_BASE64`
- `OPLUSBAND_STORE_PASSWORD`
- `OPLUSBAND_KEY_ALIAS`
- `OPLUSBAND_KEY_PASSWORD`

发布时会同时构建 `app-debug.apk` 与 `app-release.apk`，两者都会附加到本仓库 Releases；
签名版 Release 同时同步到 LSPosed Modules Repo。

## 许可证与第三方

本项目沿用原始项目的 **GNU Affero General Public License v3.0 or later**（AGPL-3.0-or-later）。
完整许可见 [LICENSE](LICENSE)，原始来源与改编说明见 [NOTICE](NOTICE)。

主要第三方组件：

- [HiMiuix](https://github.com/HChenX/HiMiuix)（HChenX，LGPL-2.1）：Miuix 风格组件。
- [COUI-Kit](https://github.com/ItosEO/COUI-Kit)（ItosEO，MPL-2.0）：ColorOS 17 视觉效果；
  本仓库的 `coui/` 为源码 fork，许可见 `coui/COUI-LICENSE`、`coui/COUI-NOTICE`。
- Concentus / Opus（BSD 风格）：见 `app/libs/LICENSE-concentus.txt`。
- protobuf-javalite（BSD-3-Clause）、Bouncy Castle（MIT）、Apache Commons Compress（Apache-2.0）、
  AndroidX AppCompat（Apache-2.0）、Material Components（Apache-2.0）、libxposed API（Apache-2.0）。
- [Gadgetbridge](https://codeberg.org/Freeyourgadget/Gadgetbridge)（AGPL-3.0-or-later）：
  协议对照与部分改编代码，固定版本和文件哈希见 `compat/upstream.json`。

逐项许可与声明位置见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
ColorOS 引导页影音素材的版权与分发说明见
[THIRD_PARTY_NOTICES.md 的对应小节](THIRD_PARTY_NOTICES.md#coloros-引导页资源)。
厂商 APK、反编译源码和原生库仅作为研究输入，不随本仓库或 APK 分发。

## 版权

- 原始项目及 1.14.0 之前的代码：Copyright (C) 2025 MiaM1ku 及 Miband-OPlusBridge 贡献者。
- 旧 fork 的二次开发：Copyright (C) 2025–2026 zhushao233 及 Miband-OPlusBridge 贡献者。
- 本独立仓库的修改与新增：Copyright (C) 2026 Miband-OPlusBridge-Fly 贡献者。

本项目不是小米、OPPO / ColorOS 或其关联公司的官方项目，与相关厂商无隶属或背书关系。
「小米」「OPPO」「ColorOS」等名称和标识归其各自权利人所有。

## 反馈

请在本仓库的 [Issues](https://github.com/zhushao233/Miband-OPlusBridge-Fly/issues) 反馈问题，
并注明手环型号、ColorOS 版本、模块版本和复现步骤。涉及日志时请先移除个人信息。
