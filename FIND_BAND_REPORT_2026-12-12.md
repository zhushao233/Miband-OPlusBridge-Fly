# 查找手环适配报告（2026-12-12）

本阶段不发布、不升版本、不打 tag。

## 代码结果

- `HostMap` 新增只读角色 `findRow`，角色总数从 24 增至 25。
- 旧锚点 `MenuFindDeviceItem#itemClick` 与 `wearable.f0#J` 保持优先。
- 6.11.11 路径按 wearable 行名或唯一点击方法动态解析；多候选保持 `AMBIGUOUS`。
- 行 Hook 全部未安装时抛出 `FIND_ROW_UNAVAILABLE`，入口记录
  `OHEALTH_FIND_PHONE_HOOK_UNAVAILABLE`；HostMap 扫描完成后会自动重试。
- 反向「手环找手机」广播接收器在行 Hook 之前独立安装，行 Hook 结果不影响它。
- 设备详情页新增「查找手环」，直接发送 `BandSystemCommand.findWatch(start)`，
  第二次点击或 60 秒超时后发送 stop。

## 静态与真机验证

- 6.9.37 本地 APK 确认存在
  `com.heytap.health.device.tab.itemview.wearable.MenuFindDeviceItem`，并带 `itemClick`。
- JVM 单元测试覆盖旧锚点、唯一 Find 行、多候选、无候选、`findRow` 的读/写 gate。
- 6.11.11 已在真机确认动态锚点命中，设备页与「更多功能」入口均可打开官方查找页面。

## 真机结果

| 宿主版本 | OPPO 健康设备页 | 模块兜底入口 | 手环找手机 |
| --- | --- | --- | --- |
| 6.9.37 | 待连接设备验证 | 待连接设备验证 | 待连接设备验证 |
| 6.11.7 | 待连接设备验证 | 待连接设备验证 | 待连接设备验证 |
| 6.11.11 | 已连接，设备卡片正常 | 「更多功能 → 查找手环」官方页通过 | 本轮未复测 |

6.11.11 真机（`HMRWN7K7VOBIFIDU`）已逐项检查：

```text
FIND_WATCH row=MoreSettings
FIND_WATCH official
FIND_WATCH start
FIND_WATCH stop reason=official
FIND_WATCH start
FIND_WATCH stop reason=timeout
FIND_WATCH start
FIND_WATCH stop reason=activity-close
```

「开始」后按钮切换为「停止」，状态显示「设备振动中」；再次点击可停止，
60 秒后自动停止并恢复「开始」，返回键关闭官方页面也会立即停止。

## 更多功能原生入口（2026-12-13）

OPPO 手表原版的查找入口位于「设备 → 更多功能」二级菜单。模块在 6.11.11 上补齐了同一路径：

- 目标页面：`com.heytap.health.settings.band.settings.MoreSettingsActivity`。
- 列表 Bean：`com.heytap.health.settings.band.settings.g`，自定义类型 `34`。
- `onCreate` 后比较页面 `settingsDeviceMac` 与已登记手环 MAC，匹配时在
  「取消配对」（类型 17）之前插入自定义行，并按类型去重。
- `MoreSettingsAdapter.onBindViewHolder` 为类型 34 设置标题「查找手环」、
  `settings_ic_find_device` 图标和右侧箭头，隐藏副标题与红点/告警。
- `MoreSettingsActivity.onItemClick` 命中类型 34 时拦截原生分支，启动官方
  `FindWatchActivity`，不会进入 Preference、天气或关于页面。
- 安装结果记录 `OHEALTH_FIND_SETTINGS_INSTALLED` / `OHEALTH_FIND_SETTINGS_UNAVAILABLE`；
  行注入记录 `OHEALTH_FIND_SETTINGS_ROW`。

真机（6.11.11，小米手环 9 NFC）验证日志：

```text
OHEALTH_FIND_SETTINGS_INSTALLED
OHEALTH_FIND_SETTINGS_ROW
FIND_WATCH row=MoreSettings
FIND_WATCH official
FIND_WATCH start
FIND_WATCH stop reason=official
```

设备页 `wearable.f0#J` 行 Hook 与「工具 → 设备详情 → 查找手环」兜底入口保持可用。

## 复用官方查找页面（2026-12-13）

设备页与「更多功能」的查找入口不再使用自绘界面，改为直接启动 OPPO 健康自带的：

```text
com.heytap.wearable.watch.findwatch.FindWatchActivity
```

启动参数使用官方页面要求的 `settingsDeviceMac`。页面标题、手环名称、连接状态、
查找图标、圈动画、提示文字和开始/停止按钮全部由官方 Activity 与官方资源渲染。

模块只接管三个行为：

- `onBellClick` 改为发送桥接侧的 `findWatch(true/false)`，不再依赖 OPPO 手表的链路消息。
- 强制显示官方内容页，避免 OPPO 健康因设备类型判断把页面切到“不支持”错误页。
- `onDestroy` 关闭页面时发送 stop，原有 60 秒超时也会同步恢复官方 UI。

`OHealthFindBandPanel` 仅保留为官方 Activity 缺失或启动失败时的兼容兜底，
正常安装的 6.11.11 不会使用自绘界面。

2026-12-13 真机复测通过：官方页正确显示「小米手环 9 NFC」「已连接」、
绿色查找图标和“开始”按钮；点击后进入官方“设备振动中”状态并发送
`FIND_WATCH start`，再次点击、60 秒超时和返回键关闭均发送 stop。
单元测试与 Debug 构建已通过。
