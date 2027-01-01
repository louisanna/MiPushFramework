@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.xiaomi.xmsf.manager.demo

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import top.trumeet.ui.components.SettingsDivider
import top.trumeet.ui.components.SettingsInfoCard
import top.trumeet.ui.components.SettingsRow
import top.trumeet.ui.components.SettingsSection
import top.trumeet.ui.components.SettingsToggleRow
import top.trumeet.ui.components.StatusCell
import top.trumeet.ui.components.TrailingActionButton
import top.trumeet.ui.components.rememberStatusPalette

private val DEMO_LOG_LEVELS = listOf("ALL", "DEBUG", "INFO", "WARN", "ERROR", "NONE")
private val DEMO_PACKAGE_REGEX = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")

@Composable
private fun DemoCoreStatusCard(palette: top.trumeet.ui.components.StatusPalette) {
    SettingsInfoCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(42.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Notifications,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "MiPush 核心",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "版本 0.3.0-dev · 构建 1003003125",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = "API v3",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Spacer(Modifier.height(14.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(MaterialTheme.colorScheme.outlineVariant)
        )
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth()) {
            StatusCell(
                modifier = Modifier.weight(1f),
                label = "通知监听",
                value = "已连接",
                color = palette.good
            )
            StatusCell(
                modifier = Modifier.weight(1f),
                label = "Root",
                value = "可用",
                color = palette.good
            )
            StatusCell(
                modifier = Modifier.weight(1f),
                label = "Zygisk",
                value = "已启用",
                color = palette.good
            )
        }
        Spacer(Modifier.height(14.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(MaterialTheme.colorScheme.outlineVariant)
        )
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth()) {
            StatusCell(
                modifier = Modifier.weight(1f),
                label = "常驻通知",
                value = "显示中",
                color = palette.neutral
            )
            StatusCell(
                modifier = Modifier.weight(1f),
                label = "已注册应用",
                value = "7 个",
                color = palette.neutral
            )
            StatusCell(
                modifier = Modifier.weight(1f),
                label = "强制列表",
                value = "3 个应用",
                color = palette.neutral
            )
        }
    }
}

@Composable
fun SettingsDemoScreen() {
    val context = LocalContext.current
    val palette = rememberStatusPalette()

    var hideOngoing by remember { mutableStateOf(false) }
    var dropUninstalled by remember { mutableStateOf(true) }
    var pullUp by remember { mutableStateOf(false) }
    var notifyOnRegister by remember { mutableStateOf(false) }
    var showLoadedConfig by remember { mutableStateOf(false) }
    var showAllEvents by remember { mutableStateOf(false) }
    var debugMode by remember { mutableStateOf(false) }
    var accessMode by remember { mutableStateOf("使用情况访问") }
    var logLevel by remember { mutableStateOf("ALL") }
    var zygiskList by remember { mutableStateOf(DEMO_ZYGISK_DEFAULT) }
    var zygiskInput by remember { mutableStateOf("") }

    var showZygisk by remember { mutableStateOf(false) }
    var showLogLevel by remember { mutableStateOf(false) }
    var showAccessMode by remember { mutableStateOf(false) }
    var showLogText by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    var confirmClearLogs by remember { mutableStateOf(false) }
    var confirmClearHistory by remember { mutableStateOf(false) }

    DemoContentColumn {
        item { DemoScreenHeader("设置", "核心状态、行为配置与维护——全部集中在这里") }
        item { DemoCoreStatusCard(palette) }

        item {
            SettingsSection("快捷操作") {
                SettingsRow(
                    title = "一键修复",
                    summary = "重新授予通知监听、使用情况访问、悬浮窗、电池白名单与 su 策略，并为已注册应用补 delegate"
                ) { demoToast(context, "一键修复") }
                SettingsDivider()
                SettingsRow(
                    title = "打开通知使用权设置",
                    summary = "在系统设置中管理通知监听器授权"
                ) { demoToast(context, "打开通知使用权设置") }
                SettingsDivider()
                SettingsRow(
                    title = "测试米家通知",
                    summary = "向米家发送一条测试通知确认推送链路",
                    showChevron = false
                ) { demoToast(context, "测试米家通知") }
                SettingsDivider()
                SettingsRow(
                    title = "查看核心日志",
                    summary = "读取最近日志文本（最多约 60 KB）",
                    showChevron = false
                ) { showLogText = true }
            }
        }

        item {
            SettingsSection("通知") {
                SettingsToggleRow(
                    title = "隐藏常驻通知",
                    summary = "开启后使用隐藏渠道并取消当前常驻通知；系统可能短暂重发，最迟约 30 秒消失",
                    checked = hideOngoing
                ) { checked ->
                    hideOngoing = checked
                    demoToast(context, if (checked) "已隐藏常驻通知" else "已显示常驻通知")
                }
            }
        }

        item {
            SettingsSection("MiPush 行为配置") {
                SettingsToggleRow(
                    title = "卸载后丢弃推送",
                    summary = "应用被卸载后，不再显示它残留的推送通知",
                    checked = dropUninstalled
                ) { dropUninstalled = it }
                SettingsDivider()
                SettingsToggleRow(
                    title = "收到推送时拉起框架",
                    summary = "需要授予「显示在其他应用上层」权限，否则 Android 会拦截后台启动",
                    checked = pullUp
                ) { pullUp = it }
                SettingsDivider()
                SettingsToggleRow(
                    title = "应用注册时显示通知",
                    summary = "应用成功注册 MiPush 时提示（应用级开关与此项取 AND）",
                    checked = notifyOnRegister
                ) { notifyOnRegister = it }
                SettingsDivider()
                SettingsToggleRow(
                    title = "配置加载完成后显示配置文件列表",
                    summary = "加载本地配置后提示已加载的文件",
                    checked = showLoadedConfig
                ) { showLoadedConfig = it }
                SettingsDivider()
                SettingsToggleRow(
                    title = "事件列表中展示所有事件",
                    summary = "记录页显示全部类型的事件（调试/排查时开启）",
                    checked = showAllEvents
                ) { showAllEvents = it }
                SettingsDivider()
                SettingsToggleRow(
                    title = "启用调试模式",
                    summary = "通知中展示调试按钮，打印完整日志",
                    checked = debugMode
                ) { debugMode = it }
                SettingsDivider()
                SettingsRow(
                    title = "前台应用检测模式",
                    summary = "点击通知时检测应用是否在前台的方式",
                    value = accessMode
                ) { showAccessMode = true }
            }
        }

        item {
            SettingsSection("Zygisk 强制注册") {
                SettingsRow(
                    title = "管理强制注册列表",
                    summary = "已启用 ${zygiskList.size} 个应用 · 对列表内第三方应用伪装小米设备属性"
                ) { showZygisk = true }
            }
        }

        item {
            SettingsSection("服务配置") {
                SettingsRow(
                    title = "配置目录",
                    summary = "默认"
                ) { demoToast(context, "选择配置目录（SAF）") }
                SettingsDivider()
                SettingsRow(
                    title = "设置 XMPP 服务器",
                    summary = "设置发送/接收消息的服务器",
                    value = "默认"
                ) { demoToast(context, "编辑 XMPP 服务器") }
            }
        }

        item {
            SettingsSection("调试与数据") {
                SettingsRow(
                    title = "日志级别",
                    summary = "当前：$logLevel（重启后生效）"
                ) { showLogLevel = true }
                SettingsDivider()
                SettingsRow(
                    title = "清空日志",
                    summary = "删除核心日志文件",
                    showChevron = false
                ) { confirmClearLogs = true }
                SettingsDivider()
                SettingsRow(
                    title = "清理记录",
                    summary = "清理超过 7 天的消息记录",
                    showChevron = false
                ) { confirmClearHistory = true }
            }
        }

        item {
            SettingsSection("关于") {
                SettingsRow(
                    title = "核心版本",
                    value = "0.3.0-dev (1003003125)",
                    showChevron = false
                )
                SettingsDivider()
                SettingsRow(
                    title = "管理器版本",
                    value = "0.3.0-demo",
                    showChevron = false
                )
                SettingsDivider()
                SettingsRow(
                    title = "核心 API 版本",
                    value = "v3（规划）",
                    showChevron = false
                )
                SettingsDivider()
                SettingsRow(
                    title = "检查更新",
                    summary = "打开 GitHub Releases"
                ) { demoToast(context, "打开检查更新") }
                SettingsDivider()
                SettingsRow(
                    title = "关于",
                    summary = "MiPush 管理器演示界面 · 示例数据"
                ) { showAbout = true }
            }
        }

        item {
            DemoNoteCard(
                "关于这个 Demo",
                "这是新的管理器三栏界面演示：宽屏使用左侧导航栏 + 内容限宽居中，窄屏使用底部导航；设置页深度融合核心状态与全部设置/操作，不再有独立的核心管理入口。所有数据与操作均为示例。"
            )
        }
    }

    if (showZygisk) {
        AlertDialog(
            onDismissRequest = { showZygisk = false },
            title = { Text("Zygisk 强制列表", fontWeight = FontWeight.SemiBold) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = zygiskInput,
                            onValueChange = { zygiskInput = it },
                            placeholder = { Text("包名，如 com.example.app") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        TrailingActionButton(
                            text = "添加",
                            enabled = zygiskInput.isNotBlank()
                        ) {
                            val pkg = zygiskInput.trim()
                            if (DEMO_PACKAGE_REGEX.matches(pkg)) {
                                if (zygiskList.contains(pkg)) {
                                    demoToast(context, "该包名已在列表中")
                                } else {
                                    zygiskList = zygiskList + pkg
                                    zygiskInput = ""
                                    demoToast(context, "已添加到强制列表")
                                }
                            } else {
                                demoToast(context, "请输入合法的包名")
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    if (zygiskList.isEmpty()) {
                        Text(
                            text = "暂无强制注册应用",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        zygiskList.forEachIndexed { index, pkg ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = pkg,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "属性伪装 · Zygisk 启动时生效",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                TrailingActionButton("移除") {
                                    zygiskList = zygiskList - pkg
                                    demoToast(context, "已移除 $pkg")
                                }
                            }
                            if (index < zygiskList.lastIndex) SettingsDivider()
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showZygisk = false }) { Text("关闭") }
            }
        )
    }

    if (showLogLevel) {
        AlertDialog(
            onDismissRequest = { showLogLevel = false },
            title = { Text("日志级别", fontWeight = FontWeight.SemiBold) },
            text = {
                Column {
                    DEMO_LOG_LEVELS.forEach { level ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    logLevel = level
                                    showLogLevel = false
                                    demoToast(context, "日志级别设为 $level（重启后生效）")
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = logLevel == level, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text(level)
                        }
                    }
                }
            },
            confirmButton = {}
        )
    }

    if (showAccessMode) {
        AlertDialog(
            onDismissRequest = { showAccessMode = false },
            title = { Text("前台应用检测模式", fontWeight = FontWeight.SemiBold) },
            text = {
                Column {
                    listOf("使用情况访问", "无障碍").forEach { mode ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    accessMode = mode
                                    showAccessMode = false
                                    demoToast(context, "前台应用检测模式切换为 $mode")
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = accessMode == mode, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text(mode)
                        }
                    }
                }
            },
            confirmButton = {}
        )
    }

    if (showLogText) {
        val sample = "[19:08:20] I PushCore: connection established\n" +
            "[19:08:21] I MiPushNotificationListener: onNotificationPosted pkg=com.xiaomi.smarthome\n" +
            "[19:08:22] I NotificationController: notify delivered (demo data)"
        AlertDialog(
            onDismissRequest = { showLogText = false },
            title = { Text("核心日志", fontWeight = FontWeight.SemiBold) },
            text = {
                Column {
                    Text(
                        text = sample,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "以上为演示日志；正式版本通过 AIDL getLogText() 读取真实日志。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    try {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("MiPush log", sample))
                        demoToast(context, "已复制日志")
                    } catch (t: Throwable) {
                        demoToast(context, "复制失败: ${t.message}")
                    }
                }) { Text("复制") }
            },
            dismissButton = {
                TextButton(onClick = { showLogText = false }) { Text("关闭") }
            }
        )
    }

    if (showAbout) {
        AlertDialog(
            onDismissRequest = { showAbout = false },
            title = { Text("关于", fontWeight = FontWeight.SemiBold) },
            text = {
                Column {
                    Text(
                        text = "MiPush 管理器 Demo 0.1.0-demo",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "界面演示，数据为示例。正式版本将全部通过 ICoreManager v3 AIDL 读写真实数据。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showAbout = false }) { Text("关闭") }
            }
        )
    }

    if (confirmClearLogs) {
        AlertDialog(
            onDismissRequest = { confirmClearLogs = false },
            title = { Text("清空日志", fontWeight = FontWeight.SemiBold) },
            text = { Text("确定删除核心的日志文件吗？此操作不可撤销。（演示）") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearLogs = false
                    demoToast(context, "已清空日志")
                }) { Text("清空") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearLogs = false }) { Text("取消") }
            }
        )
    }

    if (confirmClearHistory) {
        AlertDialog(
            onDismissRequest = { confirmClearHistory = false },
            title = { Text("清理记录", fontWeight = FontWeight.SemiBold) },
            text = { Text("确定清理超过 7 天的消息记录吗？此操作不可撤销。（演示）") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearHistory = false
                    demoToast(context, "已清理旧记录")
                }) { Text("清理") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearHistory = false }) { Text("取消") }
            }
        )
    }
}
