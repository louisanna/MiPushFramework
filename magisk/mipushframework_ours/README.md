# MiPushFramework Ours — 合并 Magisk 模块 + 外部管理器

本目录是 `mipushframework_ours` 单模块的打包源文件（核心 APK、Zygisk `.so`、apps.db 等二进制在构建时填入）。

## 模块内容（运行时）

```
system/product/priv-app/MiPushFramework/MiPushFramework.apk        核心（com.xiaomi.xmsf，1003003128 / 0.3.0-dev，无任何 Activity、无 launcher、无 Compose，ICoreManager API v4）
system/product/etc/permissions/privapp-permissions-mipush.xml      privapp 白名单
system/product/etc/sysconfig/mipush.xml                            sysconfig
zygisk/arm64-v8a.so, armeabi-v7a.so                                MiPush Zygisk spoof-only（HyperOS 三机型 profile；排除 xmsf 重伪装，不含 MiPushCut，16KB 页）
defaults/app.conf, device.conf, apps.db                            Zygisk 默认配置/数据库；device.conf 的 `device=foldable|tablet|phone` 选择全局机型；apps.db 表 packages(package, enabled, profile, updated_at)
customize.sh                                                      安装：创建 /data/adb/mipush_zygisk 并复制默认配置；尝试移除旧独立 mipush_zygisk；保持 restore 模块禁用
post-fs-data.sh                                                   设置 mipush.zygisk.enabled=true 并导出只读配置副本
service.sh                                                        开机等待 boot_completed 后自动修复授权（通知监听、appops、电池白名单、POST_NOTIFICATIONS、Magisk su 策略 pid）
uninstall.sh                                                      清理 /data/adb/mipush_zygisk
```

配置目录保持 `/data/adb/mipush_zygisk`。管理器 APK 单独安装（`MiPush-Manager-0.3.3-dev.apk`，不随 Magisk 模块刷入）。

## 架构：核心无 UI + 管理器唯一 UI

- **核心 `com.xiaomi.xmsf`（无 UI）**：只保留 XMPush 服务（`:connector`）、通知监听、Zygisk 配置读写、数据库/偏好与 `CoreManagerService`（`ICoreManager` AIDL v4，签名级权限 `com.xiaomi.xmsf.permission.MANAGER`）。已移除全部旧 UI：
  - Activity：`MainPage`、`AdvancedSettingsPage`、`ApplicationInfoPage`、`HelpPage`、`RecentEventListPage`、`WelcomeActivity`、`RequestPermissionPage`、`ShareLogActivity`、`RemoveDozeActivity`（Manifest 中核心不再声明任何 `<activity>`，`resolve-activity MAIN/LAUNCHER` 无结果）
  - 页面/组件源码：`ApplicationListPage`、`EventListPage`、`SettingsPage`、`BaseListPage`、`component/*`、`wizard/*`、`MainPageOperation`、`MainPageUtils`、`AppConfigurationUtils`、`ApplicationIconCache`、`RegistrationStateStyle`、`ParseUtils`
  - `push` 模块移除 `org.jetbrains.kotlin.plugin.compose`、Compose UI/Material3/Foundation/Navigation/Accompanist/Markdown、`ui-common` 依赖；APK 内不含 `androidx.compose` 类，dex 体积 22.4MB → 11.1MB，核心 APK 约 9.52 MB → 5.62 MB。
  - 保留的数据/逻辑 helper：`ApplicationPageOperation`、`EventListPageUtils`、`CoreAppQuery`、`CoreEventQuery`、`MiPushManifestChecker`、`ZygiskHelper/ZygiskDb`、数据库/偏好/通知渠道/前台服务逻辑。
  - 核心内原本指向旧 UI 的入口已改为管理器（或安全跳过）：测试通知点击、收到推送时拉起框架、电池白名单提醒通知均指向 `com.xiaomi.xmsf.manager`，管理器未安装时无操作。
- **管理器 `com.xiaomi.xmsf.manager`（唯一 UI）**：`MainActivity` 直接进入旧三栏界面（应用 / 记录 / 设置）。宽屏（≥900dp）左侧导航 + 内容约 940dp 限宽居中；窄屏底部导航。全部数据与操作经 `ICoreManager` AIDL，管理器不直接读核心 DB/偏好。不再有独立「核心管理」面板（`StatusActivity` 已删除），也没有「旧版管理界面」跳转。

## 核心接口 `ICoreManager`（AIDL，签名级权限 `com.xiaomi.xmsf.permission.MANAGER`）

所有能力通过 `com.xiaomi.xmsf.push.notification.CoreManagerService` 暴露；复杂返回值为 JSON 字符串。

API v1（保留兼容）：
```
int getApiVersion(); String getStatus(); String listApps(); String listEvents();
String testNotify(pkg,title,text); String forceRegister(pkg);
String setOngoingNotificationHidden(hide); String repairAll();
```

API v2（核心 1003003122+）：
```
String forceRegisterAll();                       // 批量重新注册
String listZygiskApps();                         // {ok, usable, modulePresent, packages:[...]}
String addZygiskApp(packageName);                // 校验包名并写入 apps.db
String removeZygiskApp(packageName);
String getSettings();                            // 白名单配置当前值（布尔开关/LogLevel/AccessMode/XMPP/ConfigurationDirectory）
String setSetting(key, value);                   // 白名单键校验后写入
String setXmppServer(server);                    // 保存 XMPP 并重连
String clearHistory();                           // 清理超过 7 天的消息记录
String clearLogs();                              // 删除核心日志文件
String getLogText();                             // 最近日志文本（约 60KB 上限）
```

API v3（核心 1003003126+）新增：
```
String queryApps(String query);
    // {ok, stats:{registered, notRegistered, uninstalled}, totalPkg, ignoredCount,
    //  apps:[{packageName, appName, appNamePinYin, registeredType, installed, existServices,
    //         notificationOnRegister, lastReceiveTime, zygisk, id}]}
String getAppDetail(String packageName);
    // {ok, packageName, appName, registeredType, installed, inDb, notificationOnRegister,
    //  lastReceiveTime, zygisk, systemApp, registered}
String removeRegistration(String packageName);   // 删除已卸载应用的注册记录（DB + regSec + lastReceive + 事件）
String retryForceRegister(String packageName);   // 删除注册信息并重新触发强制注册
String setAppNotificationOnRegister(String packageName, boolean enabled);
String queryEvents(long lastId, int size, String packageName, String query);
    // {ok, pageSize, events:[{id, packageName, title, summary, content, configOptions, disabled,
    //                         channel, date, result, type, info}]}
String getEventContent(long eventId);            // {ok, defaultJson, configuredJson}
String getXmppServerHint();                      // {ok, hint}
String getConfigurationDirectory();              // {ok, uri}
String setConfigurationDirectory(String uri);    // 保存并尝试重新加载配置
String getCoreAbout();                           // {ok, packageName, versionName, versionCode, apiVersion, flavor, buildType}
```

API v4（核心 1003003128+，`getApiVersion()` 返回 4）新增：
```
String getZygiskDeviceModel();                   // {ok, model:"foldable"|"tablet"|"phone"}，读 device.conf
String setZygiskDeviceModel(String model);       // 校验 foldable/tablet/phone 后写入 /data/adb/mipush_zygisk/device.conf
```

补充说明：
- `getStatus()` 中 `registeredAppCount` 统计口径已与旧「应用」页一致（只统计已安装且 `registeredType == Registered` 的应用）；另返回 `appRecordCount`（数据库记录总数）。
- `setSetting` 白名单：`DropMessagesForUninstalledPackages`、`PullUpFrameworkOnPush`、`NotificationOnRegister`、`ShowConfigurationListOnLoaded`、`DebugMode`、`ShowAllEvents`（布尔字符串）、`LogLevel`（0..5）、`AccessMode`（0/1）。
- 管理器按 `getApiVersion()` 门控：旧核心（<v3）时应用/记录页提示核心接口过旧并禁用 v3 功能；旧核心（<v4）时禁用「Zygisk 强制注册机型」选择，不崩溃。
- 配置目录（SAF DocumentTree Uri）的跨 UID 读取可能失败：`setConfigurationDirectory` 保存 prefs 并尝试 `ConfigCenter().loadConfigurations(this)`；失败时返回 `warning`，管理器 Toast 提示，不会静默报错。

## 外部管理器 `com.xiaomi.xmsf.manager` 0.3.3-dev（1003000009）

- 唯一界面：`MainActivity` → 应用 / 记录 / 设置。
- **应用 Tab**：统计卡片（已注册 / 未注册 / 已卸载 / 强制伪装）、搜索（名称/包名）、状态筛选、应用列表（**真实应用图标**、状态色、Zygisk 标签、最近推送）、提示忽略数。点按进入 `AppDetailScreen`：
  - 应用列表与详情顶部使用系统真实应用图标：后台线程通过 `PackageManager.getApplicationIcon(pkg)` 加载并转换为 Bitmap，`LruCache`（64 项）缓存；加载中、已卸载或取图失败时回退到状态色首字头像。管理器 Manifest 声明 `android.permission.QUERY_ALL_PACKAGES` 以读取所有应用图标。
  - 真实 `getAppDetail` 数据：注册状态、最近推送
  - 操作：重试注册、强制注册、最近事件（跳记录页并按 pkg 筛选）、系统通知设置（应用通知管理页）、系统应用信息（应用详情页）、已卸载应用删除注册记录（确认）
  - 开关：应用注册时显示通知（`setAppNotificationOnRegister`）、Zygisk 强制注册（`addZygiskApp/removeZygiskApp`）
- **记录 Tab**：真实 `queryEvents` 分页（每次 30 条）+「加载更多」、搜索、按应用筛选 chip（清除）、日期分组；点击事件打开详情弹窗：摘要 +「原始 JSON / 配置后 JSON」切换 + 复制 + 应用信息跳转 + 关闭；JSON 区可滚动并占弹窗主要高度。
- **设置 Tab（一页深度融合，不再有独立核心管理页）**：
  1. 核心状态卡：版本/构建、API、通知监听、Root、Zygisk、常驻通知、已注册应用数、强制列表数
  2. 快捷操作：一键修复、打开通知使用权设置、测试米家通知、查看核心日志（弹窗 + 复制）
  3. 通知：隐藏常驻通知（写 `Settings.Global.mipush_hide_ongoing`）
  4. MiPush 行为配置：卸载后丢弃推送、收到推送时拉起框架、应用注册时显示通知、配置加载完成后显示配置文件列表、事件列表中展示所有事件、启用调试模式（6 个开关）、前台应用检测模式（使用情况访问 / 无障碍单选）
  5. 应用注册：全部强制注册
  6. Zygisk 强制注册：管理强制注册列表子页（包名输入校验 + 添加 + 列表 + 移除；空态；API v2+）；**强制注册机型**（折叠屏 / 平板 / 手机，写入 `device.conf`，对列表内所有应用生效；需 API v4+）
  7. 服务配置：配置目录（SAF 选择器）、设置 XMPP 服务器（显示当前值与默认 hint）
  8. 调试与数据：日志级别（ALL/DEBUG/INFO/WARN/ERROR/NONE，重启后生效）、清空日志（二次确认）、清理超过 7 天的消息记录（二次确认）
  9. 关于：核心版本、管理器版本、核心 API 版本、检查更新（GitHub Releases）、关于弹窗

### 管理器的后台缓存状态

- 生命周期：`ON_START` 时 `bindService(CoreManagerService)`；`ON_STOP` 时 `unbindService` 并 `ManagerController.onBackground()`：
  - 将 `core` 置空、`connected=false`
  - 取消应用/事件/Zygisk 加载 Job，递增防竞态序号
  - 清空 `apps`、`events`、`zygiskPackages`、`status`、`settings`、`xmppHint`、`zygiskDeviceModel`、错误/忙碌状态
  - 清空 `AppIconCache`（已解码的应用图标）
  - `Log.i("MiPushManager", "background: released core binding and cached data")`
- `MainActivity.onTrimMemory` 记录系统内存回调级别（实测 Home 后收到 `level=20`，即 `TRIM_MEMORY_UI_HIDDEN`）。
- 实测（Android 17 平板 2560×1600）：
  - 前台（设置页）：`TOTAL PSS 149,860 KB`，`Graphics 66,220 KB`，`Java Heap 24,336 KB`；`dumpsys activity services com.xiaomi.xmsf` 含 `CoreManagerService c:com.xiaomi.xmsf.manager` 与 `Client AppBindRecord`。
  - 按 Home 后：`TOTAL PSS 63,833 KB`，`Graphics 1,164 KB`，`Java Heap 5,536 KB`；日志 `onTrimMemory level=20` → `background: released core binding and cached data`；核心 `CoreManagerService` 的服务记录/客户端绑定消失。
  - 进程状态：`curProcState=15`（`PROCESS_STATE_CACHED_ACTIVITY`），`dumpsys activity oom`：`curRaw=700`、`mPreviousProcess=com.xiaomi.xmsf.manager`，LRU 标记 `prev LAST`（可被系统回收的缓存进程）。
  - 再次打开管理器：日志 `core service connected`，服务绑定恢复，页面数据重新加载。

## 通知聚合（Android 16+ / SDK 36+）

- `NotificationController.useSystemAutoGroup()` 对 `SDK_INT >= 36` 返回 true：真实 MiPush 通知不再设置显式 `setGroup` / 自建 summary，交给系统自动分组；`MyMIPushNotificationHelper` 同样跳过 `setGroup`，避免与系统自动分组叠加导致标题重复。
- 实测（设备 Android 17 / SDK 37）：对同一应用发送 3 条不显式分组通知（模拟真实 MiPush 路径），系统自动生成 `id=0, flags=GROUP_SUMMARY|AUTOGROUP_SUMMARY, tag=…g:Aggregate_AlertingSection` 的聚合摘要；通知栏显示「应用 · N」分组并可展开子通知；状态栏单条时只显示该应用图标，多条时显示应用图标 + 叠层聚合指示图标。这属于 Android 16+/17 SystemUI 自动分组行为，**正常**，不是 MiPush 异常，也不是重复 summary。

## 通知渠道 / 令牌清理（核心 1003003125 起保留）

- 不再创建旧基础渠道 `status`；`BackgroundActivityStartEnabler` 改用独立临时渠道 `status1..status16` 并在失败/超时时清理；
- `ForegroundHelper.cleanupLegacyChannels()` 启动时删除旧基础渠道 `status`、`fgs_compat`、`connector_status` 及遗留 `status1..status16`（跳过仍承载活动通知的渠道）；实测 `deleteRequests=19 failed=0`，2.5s 后 `getNotificationChannel()` 对四个旧 ID 均返回 null（`dumpsys notification` 的墓碑记录不代表仍生效）；
- 保留双通道渠道族 `status_visible/status_hidden`、`fgs_compat_visible/fgs_compat_hidden`、`connector_status_visible/connector_status_hidden`；MiPush SDK 的 `mipush|...` 渠道由 SDK 管理；
- 通知监听令牌只有一个 `MiPushNotificationListener` 组件 + 通知 delegate，不会累积。

## 共享 UI 模块 `:ui-common`

- 仅管理器（与独立 Demo 模块）使用；核心 `push` 不再依赖它。
- 包含 `top.trumeet.ui.theme`（Color/Theme/Type：HyperOS 深/浅色）与 `top.trumeet.ui.components.SettingsKit`（`SettingsSection`、`SettingsRow`、`SettingsToggleRow`、`StatusCell`、`rememberStatusPalette()`、`TrailingActionButton`、`SettingsInfoCard`、`SettingsDivider`）。

## Zygisk 说明（HyperOS 机型 profile）

- 两个 `.so`（arm64-v8a / armeabi-v7a）为带 profile 的版本，本地交叉编译（Rust GNU 工具链 + NDK r30），ELF LOAD 对齐 `0x4000`（16KB 页）。`server.rs` 查询 `packages(package, enabled)` 决定是否 hook，并读取 `/data/adb/mipush_zygisk/device.conf` 的 `device=foldable|tablet|phone` 返回 profile 码给客户端；`lib.rs` 按 profile 选择属性集注入；`hook.rs` 继续 hook `android.os.Build` 字段与 `SystemProperties` native getter；`com.xiaomi.xmsf` 仅注入 `mipush.zygisk.enabled=true`，不改变身份。
- 机型 profile（系统属性统一为 HyperOS：`ro.miui.ui.version.name=V816`、`ro.miui.ui.version.code=816`，并注入 `ro.mi.os.version.code/name/incremental`）：

| profile | 机型 | 型号 / 代号 | HyperOS 版本 | Android 基础 |
|---|---|---|---|---|
| `foldable`（默认） | 小米 MIX Fold 4 | `24072PX77C` / `goku` | `OS3.0.309.0.WNVCNXM` | 16（`BP2A.250605.031.A3`） |
| `tablet` | 小米平板 8 | `25097RP43C` / `yupei` | `OS4.0.12.0.XPZCNXM`（指纹增量 `17OS4.0.261026.234932407.QCPDCN.S`） | 17（`CP2A.260605.016`） |
| `phone` | Redmi K30 5G | `Redmi K30 5G` / `picasso` | `OS1.0.5.0.TKXCNXM`（K30 5G 的 HyperOS 适配参考版本） | 13（`TKQ1.221114.001`） |

- 每个 profile 注入一致的身份/指纹/构建/HyperOS 属性与 `Build` 字段；**不修改**屏幕尺寸、DPI、Configuration，`ro.build.characteristics=tablet` 等真实平板特征保持原样（未覆盖）。
- 管理器「设置 → Zygisk 强制注册 → 强制注册机型」选择折叠屏/平板/手机，经 API v4 写入 `device.conf`；无需重启设备，**重启目标应用后生效**（新进程由 Zygisk 读取当前 profile）。旧 `device.conf` 无 `device=` 时默认 `foldable`。
- 管理器应用详情与 Zygisk 子页仍通过 AIDL `listZygiskApps/addZygiskApp/removeZygiskApp` 读写 `apps.db`；`apps.db.profile` 列未使用（全局机型由 `device.conf` 决定）。
- 说明：Redmi K30 5G 没有官方 HyperOS 稳定包，`phone` profile 采用公开的 K30 5G HyperOS 适配版本命名以统一满足「系统均为 HyperOS」的伪装需要；tablet/foldable 的型号、代号、指纹与 HyperOS 4.0.12.0 / 3.0.309.0 取自公开真机信息。

## 设置项实际作用（均被核心读取）

| 设置 | 作用 / 读取处 |
|---|---|
| 卸载后丢弃推送 `DropMessagesForUninstalledPackages` | 卸载应用的残留推送不再显示（MyMIPushNotificationHelper） |
| 收到推送时拉起框架 `PullUpFrameworkOnPush` | 收到推送时把管理器拉到前台（需悬浮窗权限；管理器是唯一 UI） |
| Zygisk 强制注册列表（apps.db） | 决定哪些第三方应用进程被 Zygisk 注入伪装 |
| Zygisk 强制注册机型（device.conf） | `foldable` / `tablet` / `phone` 全局选择伪装的 HyperOS 机型（Zygisk .so 读取） |
| 应用注册时显示通知 `NotificationOnRegister` | 应用注册成功时提示（RegisterRecorder；应用详情中另有应用级开关，二者取 AND） |
| 在配置加载完成后显示加载成功的配置文件 `ShowConfigurationListOnLoaded` | 配置加载后显示加载文件列表（ConfigurationsLoader） |
| 启用调试模式 `DebugMode` | 通知中加调试按钮并打印完整日志 |
| 事件列表中展示所有事件 `ShowAllEvents` | 记录页是否展示全部事件 |
| 前台应用检测模式 `AccessMode` | UsageStats（推荐）/ 无障碍（TopActivityFactory） |
| 日志级别 `LogLevel` | 日志过滤级别（重启后生效；管理器设置 Tab） |
| 隐藏/显示常驻通知 `mipush_hide_ongoing` | FGS 渠道与监听器取消策略（管理器设置 Tab） |
| 应用级通知开关 `notification_on_register` | 应用详情「应用注册时显示通知」 |

已废弃：`ZygiskForceRegister`、`StartForegroundService`。

## 安装/升级

1. Magisk 中开启 Zygisk（若未开启需重启）。
2. 刷入合并模块 zip（或解压到 `/data/adb/modules/mipushframework_ours`）并重启；核心为无 UI 后台服务。
3. `adb install -r MiPush-Manager-0.3.3-dev.apk`（与核心同签名，签名级 `MANAGER` 权限）。
4. 桌面「MiPush 管理器」图标直接进入应用 / 记录 / 设置三栏界面；核心没有启动器和管理界面。

## 回滚

- 本轮部署前备份：`Backups/20270102-221332-mipush-pre-profiles/`（核心 1003003127 `MiPushFramework.apk` + 管理器 0.3.2-dev `MiPush-Manager.apk` + `arm64-v8a.so` + `armeabi-v7a.so` + `device.conf` + `apps.db` + `module.prop`）。
- 更早备份：`Backups/20270101-195220-mipush-pre-v3/`（核心 1003003125 + 管理器 0.2.1-dev + `module.prop`）。
- 上一轮备份：`Backups/20270101-190430-mipush-pre-round3/`（核心 1003003122 + 管理器 0.2.0-dev）。
- 更早的拆分前备份：`Backups/mipushframework_ours-premerge.tgz`。
- **核心已无 UI，旧管理器与旧核心必须成对恢复**：恢复备份的旧核心 APK 到模块路径（chmod 644）与旧管理器 APK（`adb install -r`），同步旧 `module.prop` 后重启；或禁用模块后再卸载管理器。
