# MiPushFramework Ours — 合并 Magisk 模块 + 外部管理器

本目录是 `mipushframework_ours` 单模块的打包源文件（核心 APK、Zygisk `.so`、apps.db 等二进制在构建时填入）。

## 模块内容（运行时）

```
system/product/priv-app/MiPushFramework/MiPushFramework.apk        核心（com.xiaomi.xmsf，1003003122，无 launcher，ICoreManager API v2）
system/product/etc/permissions/privapp-permissions-mipush.xml      privapp 白名单
system/product/etc/sysconfig/mipush.xml                            sysconfig
zygisk/arm64-v8a.so, armeabi-v7a.so                                MiPush Zygisk spoof-only（排除 xmsf 伪装，仅作属性伪装/强制注册，不含 MiPushCut，16KB 页）
defaults/app.conf, device.conf, apps.db                            Zygisk 默认配置/数据库（表 packages(package, enabled, profile, updated_at)）
customize.sh                                                      安装：创建 /data/adb/mipush_zygisk 并复制默认配置；尝试移除旧独立 mipush_zygisk；保持 restore 模块禁用
post-fs-data.sh                                                   设置 mipush.zygisk.enabled=true 并导出只读配置副本
service.sh                                                        开机等待 boot_completed 后自动修复授权（通知监听、appops、电池白名单、POST_NOTIFICATIONS、Magisk su 策略 pid）
uninstall.sh                                                      清理 /data/adb/mipush_zygisk
```

配置目录保持 `/data/adb/mipush_zygisk`。

## 核心接口 `ICoreManager`（AIDL，签名级权限 `com.xiaomi.xmsf.permission.MANAGER`）

所有能力通过核心服务 `com.xiaomi.xmsf.push.notification.CoreManagerService` 暴露；管理器只做 UI 与交互。所有复杂返回值为 JSON 字符串。

API v1（旧，保留兼容）：
```
int getApiVersion(); String getStatus(); String listApps(); String listEvents();
String testNotify(pkg,title,text); String forceRegister(pkg);
String setOngoingNotificationHidden(hide); String repairAll();
```

API v2（核心 1003003122+，`getApiVersion()` 返回 2）新增：
```
String forceRegisterAll();                       // 批量重新注册
String listZygiskApps();                         // {ok, usable, modulePresent, packages:[...]}
String addZygiskApp(packageName);                // 校验包名并写入 apps.db
String removeZygiskApp(packageName);
String getSettings();                            // 白名单配置当前值（布尔开关/LogLevel/AccessMode/XMPP）
String setSetting(key, value);                   // 白名单键校验后写入
String setXmppServer(server);                    // 保存 XMPP 并重连
String clearHistory();                           // 清理超过 7 天的消息记录
String clearLogs();                              // 删除核心日志文件
String getLogText();                             // 最近日志文本（约 60KB 上限）
```

管理器启动时先读 `getApiVersion()`：旧核心（v1）下状态页仍可用，管理页显示“核心接口版本过旧”并禁用 Zygisk 列表/设置/日志等 v2 项；不会调用不存在的方法。

## 外部管理器 `com.xiaomi.xmsf.manager` 0.2.0-dev

- 入口/图标：使用拆分前旧版 `ic_app` 图标；入口 `MainActivity` 启动核心导出的旧管理界面 `top.trumeet.mipushframework.main.MainPage`（应用 / 记录 / 设置三栏）
- 设置页顶部「MiPush 核心」卡片：显示核心版本、通知监听、Root、Zygisk 状态；点击打开管理器的 **核心管理**（`StatusActivity`，Compose，`singleTask`）
- **核心管理面板**（与设置页共用 `:ui-common` HyperOS 风格设计系统）：
  - `状态` Tab：纯只读——核心版本/构建、API 版本、通知监听、Root、Zygisk、常驻通知、已注册应用数、Zygisk 强制列表数；顶部刷新图标/下拉式自动刷新（ON_RESUME）
  - `管理` Tab：
    - 快捷操作：一键修复、打开通知使用权设置、测试米家通知
    - 通知：隐藏/显示常驻通知（整行 Switch，写 `Settings.Global.mipush_hide_ongoing`，FGS 使用 `*_hidden` / `*_visible` 双通道）
    - 应用注册：全部强制注册（v2）、已注册应用列表 + 每项「强制注册」胶囊按钮
    - Zygisk 强制列表：进入独立子页，通过 AIDL v2 增删 `apps.db` 条目（核心旧 `ZygiskDbPage` 已移除；核心设置页「Zygisk 强制注册」通过 `open=zygisk` extra 直接打开此子页）
    - 日志与记录：日志级别（弹窗选择，重启后生效）、查看核心日志（弹窗＋复制）、清空日志（二次确认）、清理记录（二次确认）
    - 关于：核心版本、管理器版本、核心 API 版本
  - 旧 Java 原生 View 操作页（按钮行、应用列表、事件列表）已整体删除；事件完整列表留在核心旧界面「记录」Tab，不在状态页重复。
  - `singleTask` + `onNewIntent` 处理 `open=zygisk|manage|status` extra；Zygisk 子页返回一次回管理 Tab，再返回回核心设置页。

## 共享 UI 模块 `:ui-common`

- 迁移原 `push` 的 `top.trumeet.ui.theme`（Color/Theme/Type：HyperOS 深/浅色主题）到 `ui-common`，push 与管理器共用
- `top.trumeet.ui.components.SettingsKit`：`SettingsSection`（分组标题＋圆角卡片）、`SettingsRow`（标题/摘要/右值/chevron/可选 trailing，可只读或点击）、`SettingsToggleRow`、`StatusCell`、`rememberStatusPalette()`、`TrailingActionButton`、`SettingsInfoCard`、`SettingsDivider`
- 设置页（`SettingsPage.kt`）改为引用共享组件，视觉保持不变；管理面板完全使用同一套组件

## Zygisk 说明

- `.so` 的 `server.rs` 只查 `packages(package, enabled)`；`hook.rs` 使用固定一组属性（MIUI 13 / V130 / K30 5G 风格），不存在“伪装版本”profile 实现
- 设置页与 apps.db 页均不提供“伪装版本”；`apps.db.profile` 列仅为旧库结构兼容保留（写 NULL），模块不读取

## 设置项实际作用（均被核心读取）

| 设置 | 作用 / 读取处 |
|---|---|
| 卸载后丢弃推送 `DropMessagesForUninstalledPackages` | 卸载应用的残留推送不再显示（MyMIPushNotificationHelper） |
| 收到推送时拉起框架 `PullUpFrameworkOnPush` | 收到推送时把框架拉到前台（需悬浮窗权限） |
| Zygisk 强制注册（apps.db） | 对列表内的第三方应用伪装小米设备属性（Zygisk .so 读取） |
| 应用注册时显示通知 `NotificationOnRegister` | 应用注册成功时提示（RegisterRecorder） |
| 在配置加载完成后显示加载成功的配置文件 `ShowConfigurationListOnLoaded` | 配置加载后显示加载文件列表（ConfigurationsLoader） |
| 启用调试模式 `DebugMode` | 通知中加调试按钮并打印完整日志 |
| 事件列表中展示所有事件 `ShowAllEvents` | 记录页是否展示全部事件 |
| 前台应用检测模式 `AccessMode` | UsageStats（推荐）/ 无障碍（TopActivityFactory） |
| 日志级别 `LogLevel` | 日志过滤级别（重启后生效） |
| 隐藏/显示常驻通知 `mipush_hide_ongoing` | FGS 渠道与监听器取消策略（管理器「通知」组管理） |

已废弃：`ZygiskForceRegister`（旧空开关）、`StartForegroundService`（被常驻通知开关取代，ForegroundHelper 不再读取）、伪装的 profile 配置。

## 安装/升级

1. Magisk 中开启 Zygisk（若未开启需重启）。
2. 将合并模块 zip 刷入（或解压到 `/data/adb/modules/mipushframework_ours`）并重启。
3. `adb install -r MiPush-Manager-0.2.0-dev.apk`。
4. 首次打开管理器进入「设置」查看顶部核心状态卡片；点击卡片打开「核心管理」面板（状态 / 管理）。
5. 若更新了核心但管理器仍是旧版本，请同时安装新的管理器 APK（v2 管理接口需要核心 1003003122+ 与管理器 0.2.0+）。

## 回滚

旧版仅核心模块备份位于 Backups 目录的 `mipushframework_ours-premerge.tgz`；各次更新前的核心/管理器 APK 备份见对应的 `*-mipush-pre-*` 目录（本次为 `*-mipush-pre-corepanel`：核心 1003003121 + 管理器 0.1.2-dev）。
