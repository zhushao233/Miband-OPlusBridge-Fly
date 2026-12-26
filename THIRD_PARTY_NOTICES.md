# 第三方组件与许可声明

本仓库沿用原始项目 **Miband-OPlusBridge** 的 AGPL-3.0-or-later 许可。
本文件汇总随源码或 APK 分发的第三方组件及其许可位置；各组件的版权归其原作者所有。

## 项目自身

| 内容 | 许可 | 声明位置 |
| --- | --- | --- |
| Miband-OPlusBridge-Fly 自有代码 | AGPL-3.0-or-later | `LICENSE`、`NOTICE` |

## 随仓库分发的源码组件

| 组件 | 来源 | 许可 | 声明位置 |
| --- | --- | --- | --- |
| HiMiuix | https://github.com/HChenX/HiMiuix | LGPL-2.1 | `HiMiuix/LICENSE` |
| COUI-Kit（本地源码 fork） | https://github.com/ItosEO/COUI-Kit | MPL-2.0 | `coui/COUI-LICENSE`、`coui/COUI-NOTICE` |
| Skia 几何代码（随 COUI） | Google / Skia | BSD-3-Clause | `coui/src/main/resources/META-INF/coui-skia-LICENSE` |
| AndroidX Material Icons（Search） | The Android Open Source Project | Apache-2.0 | `coui/src/main/resources/META-INF/coui-androidx-LICENSE` |
| Jost 可变字体 | https://github.com/google/fonts/tree/main/ofl/jost | SIL OFL 1.1 | `app/src/main/assets/licenses/Jost-OFL.txt` |
| Concentus 1.0（Opus 解码） | https://github.com/lostromb/concentus | Opus BSD 风格 | `app/libs/LICENSE-concentus.txt`、`app/libs/README.txt` |
| Gadgetbridge 参考与改编代码 | https://codeberg.org/Freeyourgadget/Gadgetbridge | AGPL-3.0-or-later | `NOTICE`、`compat/upstream.json` |

Gadgetbridge 的固定提交为 `75f923904f8504b03fabdee0987fd1c269a92278`；
具体文件、用途和 SHA-256 见 `compat/upstream.json`。

## 构建依赖

| 组件 | 版本 | 许可 |
| --- | --- | --- |
| protobuf-javalite | 4.32.0 | BSD-3-Clause |
| Bouncy Castle（bcprov-jdk18on） | 1.81 | MIT |
| Apache Commons Compress | 1.27.1 | Apache-2.0 |
| DexKit | 2.3.1 | LGPL-3.0 / Apache-2.0 |
| FlatBuffers Java | 23.5.26 | Apache-2.0 |
| Rikka libcxx Prefab | 1.2.0 | Apache-2.0 |
| Kotlin Standard Library（实际解析版本） | 2.4.20 | Apache-2.0 |
| AndroidX AppCompat | 1.7.0 | Apache-2.0 |
| Material Components for Android | 1.14.0 | Apache-2.0 |
| libxposed API | 102.0.0 | Apache-2.0 |
| JUnit（仅测试） | 4.13.2 | Eclipse Public License 1.0 |
| org.json（仅测试） | 20250517 | Public Domain |

上述依赖通过 Gradle 解析，其许可证随构件元数据提供，不在本仓库重复收录全文。

### DexKit 与原生定位库

DexKit 2.3.1 来自 [LuckyPray/DexKit](https://github.com/LuckyPray/DexKit)，坐标为
`org.luckypray:dexkit:2.3.1`。Maven POM 标注 LGPL-3.0 与 Apache-2.0；
对应许可文本见 [LGPL-3.0](https://www.gnu.org/licenses/lgpl-3.0.html) 与
[Apache-2.0](https://www.apache.org/licenses/LICENSE-2.0.txt)，对应源码构件为
`org.luckypray:dexkit:2.3.1:sources`。本项目仅在宿主进程内以只读方式分析已安装的
OPPO 健康 APK，不修改宿主 APK，也不限制用户替换该原生库。

该库的运行时传递依赖为 FlatBuffers Java 23.5.26
（[google/flatbuffers](https://github.com/google/flatbuffers)，Apache-2.0）、
Rikka libcxx Prefab 1.2.0
（[RikkaW/libcxx-prefab](https://github.com/RikkaW/libcxx-prefab)，Apache-2.0），
以及由项目统一解析为 2.4.20 的 Kotlin 标准库
（[JetBrains/kotlin](https://github.com/JetBrains/kotlin)，Apache-2.0）。
DexKit 的原生库随 APK 的对应 ABI 分发；宿主进程仅在直接加载不可用时，从模块已签名
APK 中提取该库到应用私有代码缓存目录后加载。

## ColorOS 引导页资源

`guide_page_image_background*.webp`、`complete_page_fireworks*.mp4`、
`guide_page_content_animation*.mp4` 为 ColorOS 系统「使用引导」页的原始资源副本，
版权归 OPPO / ColorOS 权利人所有，未获授权分发。

本项目仅在本地演示场景中使用，不主张任何权利；如需分发或商用，
请替换为你自己的素材。若权利人提出异议，将立即移除上述文件。

## Jost 字体

`app/src/main/res/font/jost.ttf` 来自 Google Fonts 的
[`google/fonts/ofl/jost`](https://github.com/google/fonts/tree/main/ofl/jost)，
版权归 The Jost Project Authors 所有，以 SIL Open Font License 1.1 授权。
许可全文随 APK 放在 `app/src/main/assets/licenses/Jost-OFL.txt`。

## 第三方资源与商标

- ColorOS 系统图标、开关加载图等资源来自用户提供的系统材料，原厂权利保留，
  不因本项目许可而改变；来源说明见 `coui/COUI-NOTICE`。
- 赞赏页的爱发电图标来自 [Simple Icons](https://simpleicons.org/)（CC0-1.0）；
  爱发电名称与标识归其权利人所有。
- 「小米」「OPPO」「ColorOS」等名称和标识归其各自权利人所有。本项目不是相关厂商的官方项目。
- 厂商 APK、DEX、原生库和反编译源码仅作为研究输入，不得随本仓库、APK 或 KernelSU ZIP 分发。

如发现遗漏或署名错误，请在本仓库提交 Issue，我们会补充或更正。
