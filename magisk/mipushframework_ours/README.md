# MiPushFramework Ours — 合并 Magisk 模块 + 外部管理器

本目录是 `mipushframework_ours` 单模块的打包源文件（核心 APK、Zygisk `.so`、apps.db 等二进制在构建时填入）。

## 模块内容（运行时）

```
system/product/priv-app/MiPushFramework/MiPushFramework.apk        核心（com.xiaomi.xmsf，1003003120，无 launcher）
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

## 外部管理器

独立 APK `com.xiaomi.xmsf.manager`（同签名密钥，与核心通过签名级 `com.xiaomi.xmsf.permission.MANAGER` + AIDL `ICoreManager` 通信）：

- 入口/图标：使用拆分前旧版 `ic_app` 图标；点击图标后由管理器入口启动核心导出的旧版管理界面 `top.trumeet.mipushframework.main.MainPage`（需要 `com.xiaomi.xmsf.permission.MANAGER` 签名级权限）
- 旧版管理界面：应用 / 记录 / 设置 三栏完整保留；主界面顶部不再显示核心状态条
- **核心版本与状态**集中在「设置」页顶部的「MiPush 核心」卡片：显示核心版本号 + build、通知监听（已连接/已授权/未授权）、Root（可用/不可用）、Zygisk（已启用/未启用）；点击卡片进入详细状态面板
- **设置页重构**：页面标题+副标题；琥珀色分组标题（服务配置 / MiPush / 调试 / 关于）；统一圆角卡片、分隔线、58dp 行高、统一 chevron；XMPP 服务器弹窗显示当前连接；Zygisk 强制注册由空开关改为进入 apps.db 管理页面；所有原有设置项与存储键保持兼容
- 状态面板（`StatusActivity`）：核心版本、API 版本、通知使用权/监听器、Root、Zygisk 模块/属性/伪装应用数、常驻通知、已注册应用数
- 一键修复：通知监听授权、GET_USAGE_STATS / SYSTEM_ALERT_WINDOW appop、电池白名单、POST_NOTIFICATIONS、Magisk su 策略、为已注册应用补 delegate
- 隐藏/显示常驻通知：写 `Settings.Global.mipush_hide_ongoing`，FGS 三个服务改用 `*_hidden` / `*_visible` 双通道；隐藏时取消当前 FGS 通知（系统会短暂重发，最迟 30s 内消失）
- 已注册应用列表 + 强制注册
- 最近事件列表
- 测试米家通知、打开系统通知使用权设置

## 安装/升级

1. Magisk 中开启 Zygisk（若未开启需重启）。
2. 将合并模块 zip 刷入（或解压到 `/data/adb/modules/mipushframework_ours`）并重启。
3. `adb install -r MiPush-Manager-0.1.1-dev.apk`。
4. 首次打开管理器，进入「设置」页查看顶部核心状态卡片；如状态有未完成项点击卡片进入状态面板后点“一键修复”。

## 回滚

旧版仅核心模块备份位于 Backups 目录的 `mipushframework_ours-premerge.tgz`：解压回 `/data/adb/modules/` 后重启；官方恢复模块保持禁用。各次 UI 更新前的核心/管理器 APK 备份见对应的 `*-mipush-pre-*` 目录。
