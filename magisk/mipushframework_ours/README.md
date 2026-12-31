# MiPushFramework Ours — 合并 Magisk 模块 + 外部管理器

本目录是 `mipushframework_ours` 单模块的打包源文件（核心 APK、Zygisk `.so`、apps.db 等二进制在构建时填入）。

## 模块内容（运行时）

```
system/product/priv-app/MiPushFramework/MiPushFramework.apk        核心（com.xiaomi.xmsf，1003003121，无 launcher）
system/product/etc/permissions/privapp-permissions-mipush.xml      privapp 白名单
system/product/etc/sysconfig/mipush.xml                            sysconfig
zygisk/arm64-v8a.so, armeabi-v7a.so                                MiPush Zygisk spoof-only（排除 xmsf 伪装，仅作属性伪装/强制注册，不含 MiPushCut，16KB 页）
defaults/app.conf, device.conf, apps.db                            Zygisk 默认配置/数据库（表 packages(package, enabled, profile, updated_at)）
customize.sh                                                      安装：创建 /data/adb/mipush_zygisk 并复制默认配置；尝试移除旧独立 mipush_zygisk；保持 restore 模块禁用
post-fs-data.sh                                                   设置 mipush.zygisk.enabled=true 并导出只读配置副本
service.sh                                                        开机等待 boot_completed 后自动修复授权（通知监听、appops、电池白名单、POST_NOTIFICATIONS、Magisk su 策略 pid）
uninstall.sh                                                      清理 /data/adb/mipush_zygisk
```

配置目录保持 `/data/adb/mipush_zygisk`（Zygisk `.so` 与 `ZygiskHelper` 读取该路径）。

## Zygisk 模块说明（重要）

- `server.rs` 只查询 `packages(package, enabled)` 决定是否 hook；`hook.rs` 使用**固定一组**伪装属性（MIUI 13 / V130 / Redmi K30 5G 风格）。
- 实际 `.so` 中不存在 `miui14` / `os4` 等 profile 字符串，**“伪装版本”从未被 native 实现**，因此本版已移除设置页与 apps.db 页面中的伪装版本 UI 及读写代码。
- `apps.db` 的 `profile` 列仅为兼容旧库结构保留（导出时写 NULL），模块不读取它。
- 已启用（`enabled=1`）的包在启动时会被属性伪装；设置页「Zygisk 强制注册」即管理该列表。

## 外部管理器

独立 APK `com.xiaomi.xmsf.manager` 0.1.2-dev（同签名密钥，与核心通过签名级 `com.xiaomi.xmsf.permission.MANAGER` + AIDL `ICoreManager` 通信）：

- 入口/图标：使用拆分前旧版 `ic_app` 图标；点击图标后由管理器入口启动核心导出的旧版管理界面 `top.trumeet.mipushframework.main.MainPage`（需要 `com.xiaomi.xmsf.permission.MANAGER` 签名级权限）
- 旧版管理界面：应用 / 记录 / 设置 三栏完整保留；主界面顶部不再显示核心状态条
- **核心版本与状态**集中在「设置」页顶部的「MiPush 核心」卡片：显示核心版本号 + build、通知监听（已连接/已授权/未授权）、Root（可用/不可用）、Zygisk（已启用/未启用）；点击卡片进入详细状态面板
- **设置页重构**：页面标题+副标题；琥珀色分组标题（服务配置 / MiPush / 调试 / 关于）；统一圆角卡片、分隔线、58dp 行高、统一 chevron；XMPP 服务器弹窗显示当前连接
- **去重与精简**（本版）：
  - 设置页与 apps.db 页面不再提供无效的「伪装版本」。
  - 高级设置页移除与其它入口重复的三项：「编辑 apps.db」（由设置页「Zygisk 强制注册」进入）、「模拟通知消息」（由状态面板「测试米家通知」提供）、「推送服务保活」（旧 StartForegroundService，由「隐藏/显示常驻通知」开关统一）。
  - 高级设置仅保留：清理记录 / 清空日志，以及配置：应用注册时显示通知、在配置加载完成后显示加载成功的配置文件、启用调试模式、事件列表中展示所有事件、前台应用检测模式。
  - 管理器状态面板不再显示 `profile`，并将 Zygisk 列表计数文案改为「强制列表: N 个应用」。
- 状态面板（`StatusActivity`）：核心版本、API 版本、通知使用权/监听器、Root、Zygisk 模块/属性/强制列表数、常驻通知、已注册应用数
- 一键修复：通知监听授权、GET_USAGE_STATS / SYSTEM_ALERT_WINDOW appop、电池白名单、POST_NOTIFICATIONS、Magisk su 策略、为已注册应用补 delegate
- 隐藏/显示常驻通知：写 `Settings.Global.mipush_hide_ongoing`，FGS 三个服务改用 `*_hidden` / `*_visible` 双通道；隐藏时取消当前 FGS 通知（系统会短暂重发，最迟 30s 内消失）
- 已注册应用列表 + 强制注册、最近事件列表、测试米家通知、打开系统通知使用权设置

### 保留设置项的实际作用（均被核心读取）

| 设置 | 作用 / 读取处 |
|---|---|
| 卸载后丢弃推送 `DropMessagesForUninstalledPackages` | 卸载应用的残留推送不再显示（MyMIPushNotificationHelper） |
| 收到推送时拉起框架 `PullUpFrameworkOnPush` | 收到推送时把框架拉到前台（需悬浮窗权限） |
| Zygisk 强制注册（apps.db） | 对列表内的第三方应用伪装小米设备属性（Zygisk .so 读取） |
| 应用注册时显示通知 `NotificationOnRegister` | 应用注册成功时提示（RegisterRecorder，与应用级开关取 AND） |
| 在配置加载完成后显示加载成功的配置文件 `ShowConfigurationListOnLoaded` | 配置加载后显示加载的文件列表（ConfigurationsLoader） |
| 启用调试模式 `DebugMode` | 通知中加调试按钮并打印完整日志（LogDebugAspect / MyMIPushNotificationHelper） |
| 事件列表中展示所有事件 `ShowAllEvents` | 记录页是否展示全部事件（EventListPageUtils） |
| 前台应用检测模式 `AccessMode` | 点击通知时检测前台应用的方式：UsageStats（推荐）/ 无障碍（TopActivityFactory） |
| 日志级别 `LogLevel` | 日志过滤级别（重启后生效，LogUtils） |
| 隐藏/显示常驻通知 `mipush_hide_ongoing` | FGS 渠道 `*_hidden` / `*_visible` 与监听器取消策略 |

已废弃、不再被任何界面提供或逻辑消费的旧键：`ZygiskForceRegister`（旧空开关）、`StartForegroundService`（被常驻通知开关取代，ForegroundHelper 已不再读取）。

## 安装/升级

1. Magisk 中开启 Zygisk（若未开启需重启）。
2. 将合并模块 zip 刷入（或解压到 `/data/adb/modules/mipushframework_ours`）并重启。
3. `adb install -r MiPush-Manager-0.1.2-dev.apk`。
4. 首次打开管理器，进入「设置」页查看顶部核心状态卡片；如状态有未完成项点击卡片进入状态面板后点“一键修复”。

## 回滚

旧版仅核心模块备份位于 Backups 目录的 `mipushframework_ours-premerge.tgz`：解压回 `/data/adb/modules/` 后重启；官方恢复模块保持禁用。各次 UI 更新前的核心/管理器 APK 备份见对应的 `*-mipush-pre-*` 目录。
