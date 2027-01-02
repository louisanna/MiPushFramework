@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.xiaomi.xmsf.manager

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import org.json.JSONObject
import top.trumeet.ui.components.SettingsDivider
import top.trumeet.ui.components.SettingsInfoCard
import top.trumeet.ui.components.SettingsRow
import top.trumeet.ui.components.SettingsSection
import top.trumeet.ui.components.SettingsToggleRow
import top.trumeet.ui.components.StatusCell
import top.trumeet.ui.components.StatusPalette
import top.trumeet.ui.components.rememberStatusPalette

private val SETTINGS_LOG_LEVELS = listOf("ALL", "DEBUG", "INFO", "WARN", "ERROR", "NONE")
private val SETTINGS_ACCESS_MODES = listOf("使用情况访问" to "0", "无障碍" to "1")
private val ZYGISK_DEVICE_MODELS = listOf(
    Triple("foldable", "折叠屏", "小米 MIX Fold 4 · HyperOS"),
    Triple("tablet", "平板", "小米平板 8 · HyperOS"),
    Triple("phone", "手机", "Redmi K30 5G · HyperOS"),
)

@Composable
private fun CoreStatusCardReal(st: JSONObject, api: Int, palette: StatusPalette) {
    val listenerConnected = st.optBoolean("listenerConnected", false)
    val listenerGranted = st.optBoolean("listenerGranted", false)
    val su = st.optBoolean("su", false)
    val zygiskOn = st.optString("zygiskEnabledProp", "") == "true"
    val ongoingHidden = st.optBoolean("ongoingHidden", false)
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
                    text = "版本 ${st.optString("versionName")} · 构建 ${st.optInt("versionCode")}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = "API v$api",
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
                value = when {
                    listenerConnected -> "已连接"
                    listenerGranted -> "已授权"
                    else -> "未授权"
                },
                color = when {
                    listenerConnected -> palette.good
                    listenerGranted -> palette.warn
                    else -> palette.bad
                }
            )
            StatusCell(
                modifier = Modifier.weight(1f),
                label = "Root",
                value = if (su) "可用" else "不可用",
                color = if (su) palette.good else palette.bad
            )
            StatusCell(
                modifier = Modifier.weight(1f),
                label = "Zygisk",
                value = if (zygiskOn) "已启用" else "未启用",
                color = if (zygiskOn) palette.good else palette.warn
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
                value = if (ongoingHidden) "已隐藏" else "显示中",
                color = palette.neutral
            )
            StatusCell(
                modifier = Modifier.weight(1f),
                label = "已注册应用",
                value = "${st.optInt("registeredAppCount", 0)} 个",
                color = palette.neutral
            )
            StatusCell(
                modifier = Modifier.weight(1f),
                label = "强制列表",
                value = "${st.optInt("zygiskPackageCount", 0)} 个应用",
                color = palette.neutral
            )
        }
    }
}

@Composable
fun SettingsPage(ctrl: ManagerController, onOpenZygisk: () -> Unit) {
    val context = LocalContext.current
    val palette = rememberStatusPalette()
    var showLogLevel by remember { mutableStateOf(false) }
    var showAccessMode by remember { mutableStateOf(false) }
    var showXmpp by remember { mutableStateOf(false) }
    var xmppText by remember { mutableStateOf("") }
    var showLogText by remember { mutableStateOf(false) }
    var logText by remember { mutableStateOf("") }
    var showAbout by remember { mutableStateOf(false) }
    var confirmClearLogs by remember { mutableStateOf(false) }
    var confirmClearHistory by remember { mutableStateOf(false) }
    var showZygiskModel by remember { mutableStateOf(false) }

    LaunchedEffect(ctrl.connected, ctrl.apiVersion) {
        if (ctrl.connected) ctrl.reloadStatusSettings()
    }

    val openTree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (t: Throwable) {
            }
            ctrl.waitForCoreAndRunAction("设置配置目录", { it.setConfigurationDirectory(uri.toString()) })
        }
    }

    val st = ctrl.status
    val se = ctrl.settings
    val api = ctrl.apiVersion
    val canAct = ctrl.connected && !ctrl.busy
    val packageInfo = remember {
        try {
            context.packageManager.getPackageInfo(context.packageName, 0)
        } catch (t: Throwable) {
            null
        }
    }
    val ongoingHidden = st?.optBoolean("ongoingHidden", false) ?: false
    val zygiskPresent = st?.optBoolean("zygiskPresent", false) ?: false
    val zygiskCount = st?.optInt("zygiskPackageCount", 0) ?: 0
    val logLevelIndex = (se?.optString("LogLevel", "0") ?: "0")
        .toIntOrNull()?.coerceIn(0, SETTINGS_LOG_LEVELS.size - 1) ?: 0
    val accessMode = se?.optString("AccessMode", "0") ?: "0"
    val accessModeLabel = SETTINGS_ACCESS_MODES.firstOrNull { it.second == accessMode }?.first ?: "使用情况访问"
    val xmppSaved = se?.optString("XmppServer", "") ?: ""
    val configDir = se?.optString("ConfigurationDirectory", "") ?: ""
    val zygiskModel = ctrl.zygiskDeviceModel.ifBlank { "foldable" }
    val zygiskModelEntry = ZYGISK_DEVICE_MODELS.firstOrNull { it.first == zygiskModel }

    ManagerContentColumn {
        item {
            PageHeader(
                title = "设置",
                subtitle = "核心状态、行为配置与维护——全部集中在这里",
                onRefresh = { ctrl.reloadStatusSettings() },
                refreshing = ctrl.busy
            )
        }
        item {
            when {
                !ctrl.connected -> SettingsInfoCard {
                    Text(
                        text = if (ctrl.connecting) "正在连接核心服务…" else "核心服务未连接",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = ctrl.bindError ?: "请确认 Magisk 模块 mipushframework_ours 已启用并更新。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                st == null -> ManagerNoteCard("", ctrl.errorText ?: "正在读取核心状态…")
                else -> CoreStatusCardReal(st, api, palette)
            }
        }
        if (ctrl.errorText != null) item { ManagerNoteCard("", ctrl.errorText ?: "") }
        if (api in 1..2) {
            item { ManagerNoteCard("", "核心接口版本过旧（v$api）：应用/记录管理与部分设置不可用，请更新核心模块。") }
        }
        item {
            SettingsSection("快捷操作") {
                SettingsRow(
                    title = "一键修复",
                    summary = "重新授予通知监听、使用情况访问、悬浮窗、电池白名单与 su 策略，并为已注册应用补 delegate",
                    enabled = canAct
                ) { ctrl.runAction("一键修复", { it.repairAll() }) }
                SettingsDivider()
                SettingsRow(
                    title = "打开通知使用权设置",
                    summary = "在系统设置中管理通知监听器授权"
                ) {
                    try {
                        context.startActivity(
                            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    } catch (t: Throwable) {
                        Toast.makeText(context, "无法打开设置: ${t.message}", Toast.LENGTH_SHORT).show()
                    }
                }
                SettingsDivider()
                SettingsRow(
                    title = "测试米家通知",
                    summary = "向米家发送一条测试通知确认推送链路",
                    showChevron = false,
                    enabled = canAct
                ) {
                    ctrl.runAction("测试米家通知", {
                        it.testNotify("com.xiaomi.smarthome", "测试通知", "来自 MiPush Manager 的测试通知")
                    })
                }
                SettingsDivider()
                SettingsRow(
                    title = "查看核心日志",
                    summary = "读取最近日志文本（最多约 60 KB）",
                    showChevron = false,
                    enabled = canAct
                ) {
                    ctrl.runAction("读取核心日志", { it.getLogText() }) { obj ->
                        logText = obj?.optString("text", "") ?: ""
                        showLogText = true
                    }
                }
            }
        }
        item {
            SettingsSection("通知") {
                SettingsToggleRow(
                    title = "隐藏常驻通知",
                    summary = "开启后使用隐藏渠道并取消当前常驻通知；系统可能短暂重发，最迟约 30 秒消失",
                    checked = ongoingHidden,
                    enabled = canAct
                ) { hide ->
                    ctrl.runAction(
                        if (hide) "隐藏常驻通知" else "显示常驻通知",
                        { it.setOngoingNotificationHidden(hide) }
                    )
                }
            }
        }
        item {
            SettingsSection("MiPush 行为配置") {
                SettingsToggleRow(
                    title = "卸载后丢弃推送",
                    summary = "应用被卸载后，不再显示它残留的推送通知",
                    checked = se?.optBoolean("DropMessagesForUninstalledPackages", true) ?: true,
                    enabled = canAct && api >= 2
                ) { checked ->
                    ctrl.runAction("设置卸载后丢弃推送", { it.setSetting("DropMessagesForUninstalledPackages", checked.toString()) })
                }
                SettingsDivider()
                SettingsToggleRow(
                    title = "收到推送时拉起框架",
                    summary = "需要授予「显示在其他应用上层」权限，否则 Android 会拦截后台启动",
                    checked = se?.optBoolean("PullUpFrameworkOnPush", false) ?: false,
                    enabled = canAct && api >= 2
                ) { checked ->
                    ctrl.runAction("设置收到推送时拉起框架", { it.setSetting("PullUpFrameworkOnPush", checked.toString()) })
                }
                SettingsDivider()
                SettingsToggleRow(
                    title = "应用注册时显示通知",
                    summary = "应用成功注册 MiPush 时提示（应用级开关与此项取 AND）",
                    checked = se?.optBoolean("NotificationOnRegister", false) ?: false,
                    enabled = canAct && api >= 2
                ) { checked ->
                    ctrl.runAction("设置应用注册时显示通知", { it.setSetting("NotificationOnRegister", checked.toString()) })
                }
                SettingsDivider()
                SettingsToggleRow(
                    title = "配置加载完成后显示配置文件列表",
                    summary = "加载本地配置后提示已加载的文件",
                    checked = se?.optBoolean("ShowConfigurationListOnLoaded", false) ?: false,
                    enabled = canAct && api >= 2
                ) { checked ->
                    ctrl.runAction("设置配置加载完成提示", { it.setSetting("ShowConfigurationListOnLoaded", checked.toString()) })
                }
                SettingsDivider()
                SettingsToggleRow(
                    title = "事件列表中展示所有事件",
                    summary = "记录页显示全部类型的事件（调试/排查时开启）",
                    checked = se?.optBoolean("ShowAllEvents", false) ?: false,
                    enabled = canAct && api >= 2
                ) { checked ->
                    ctrl.runAction("设置展示所有事件", { it.setSetting("ShowAllEvents", checked.toString()) })
                }
                SettingsDivider()
                SettingsToggleRow(
                    title = "启用调试模式",
                    summary = "通知中展示调试按钮，打印完整日志",
                    checked = se?.optBoolean("DebugMode", false) ?: false,
                    enabled = canAct && api >= 2
                ) { checked ->
                    ctrl.runAction("设置调试模式", { it.setSetting("DebugMode", checked.toString()) })
                }
                SettingsDivider()
                SettingsRow(
                    title = "前台应用检测模式",
                    summary = "点击通知时检测应用是否在前台的方式",
                    value = accessModeLabel,
                    enabled = canAct && api >= 2
                ) { showAccessMode = true }
            }
        }
        item {
            SettingsSection("应用注册") {
                SettingsRow(
                    title = "全部强制注册",
                    summary = "重新注册全部已注册应用",
                    showChevron = false,
                    enabled = canAct && api >= 2
                ) { ctrl.runAction("全部强制注册", { it.forceRegisterAll() }) }
            }
        }
        item {
            SettingsSection("Zygisk 强制注册") {
                SettingsRow(
                    title = "管理强制注册列表",
                    summary = when {
                        api < 2 -> "需要核心 API v2"
                        !zygiskPresent -> "未检测到 Zygisk 模块"
                        else -> "已启用 $zygiskCount 个应用 · 对列表内第三方应用伪装小米设备属性"
                    },
                    showChevron = api >= 2,
                    enabled = api >= 2
                ) { onOpenZygisk() }
                SettingsDivider()
                SettingsRow(
                    title = "强制注册机型",
                    summary = when {
                        api < 4 -> "需要核心 API v4（请先更新核心）"
                        !zygiskPresent -> "未检测到 Zygisk 模块"
                        else -> zygiskModelEntry?.let { "${it.second}（${it.third}）" } ?: zygiskModel
                    },
                    showChevron = api >= 4 && zygiskPresent,
                    enabled = canAct && api >= 4 && zygiskPresent
                ) { showZygiskModel = true }
            }
        }
        item {
            SettingsSection("服务配置") {
                SettingsRow(
                    title = "配置目录",
                    summary = configDir.ifBlank { "默认" },
                    enabled = canAct && api >= 3
                ) {
                    try {
                        openTree.launch(null)
                    } catch (t: Throwable) {
                        Toast.makeText(context, "无法打开目录选择器: ${t.message}", Toast.LENGTH_SHORT).show()
                    }
                }
                SettingsDivider()
                SettingsRow(
                    title = "设置 XMPP 服务器",
                    summary = "设置发送/接收消息的服务器",
                    value = xmppSaved.ifBlank { "默认" },
                    enabled = canAct
                ) {
                    xmppText = xmppSaved
                    showXmpp = true
                }
            }
        }
        item {
            SettingsSection("调试与数据") {
                SettingsRow(
                    title = "日志级别",
                    summary = "当前：${SETTINGS_LOG_LEVELS[logLevelIndex]}（重启后生效）",
                    enabled = canAct && api >= 2
                ) { showLogLevel = true }
                SettingsDivider()
                SettingsRow(
                    title = "清空日志",
                    summary = "删除核心日志文件",
                    showChevron = false,
                    enabled = canAct && api >= 2
                ) { confirmClearLogs = true }
                SettingsDivider()
                SettingsRow(
                    title = "清理记录",
                    summary = "清理超过 7 天的消息记录",
                    showChevron = false,
                    enabled = canAct && api >= 2
                ) { confirmClearHistory = true }
            }
        }
        item {
            SettingsSection("关于") {
                SettingsRow(
                    title = "核心版本",
                    value = if (st != null) "${st.optString("versionName")} (${st.optInt("versionCode")})" else "-",
                    showChevron = false
                )
                SettingsDivider()
                SettingsRow(
                    title = "管理器版本",
                    value = packageInfo?.versionName ?: "-",
                    showChevron = false
                )
                SettingsDivider()
                SettingsRow(
                    title = "核心 API 版本",
                    value = "v$api",
                    showChevron = false
                )
                SettingsDivider()
                SettingsRow(
                    title = "检查更新",
                    summary = "打开 GitHub Releases"
                ) {
                    try {
                        context.startActivity(
                            Intent(
                                Intent.ACTION_VIEW,
                                android.net.Uri.parse("https://github.com/louisanna/MiPushFramework/releases")
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    } catch (t: Throwable) {
                        Toast.makeText(context, "无法打开链接: ${t.message}", Toast.LENGTH_SHORT).show()
                    }
                }
                SettingsDivider()
                SettingsRow(
                    title = "关于",
                    summary = "MiPush 管理器"
                ) { showAbout = true }
            }
        }
    }

    if (showLogLevel) {
        AlertDialog(
            onDismissRequest = { showLogLevel = false },
            title = { Text("日志级别", fontWeight = FontWeight.SemiBold) },
            text = {
                Column {
                    SETTINGS_LOG_LEVELS.forEachIndexed { index, label ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showLogLevel = false
                                    ctrl.runAction("设置日志级别 $label", {
                                        it.setSetting("LogLevel", index.toString())
                                    })
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = logLevelIndex == index, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text(label)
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
                    SETTINGS_ACCESS_MODES.forEach { (label, value) ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showAccessMode = false
                                    ctrl.runAction("设置前台应用检测模式", {
                                        it.setSetting("AccessMode", value)
                                    })
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = accessMode == value, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(label)
                                if (value == "0") {
                                    Text(
                                        text = "推荐，性能好",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    Text(
                                        text = "兼容性更好",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {}
        )
    }

    if (showXmpp) {
        AlertDialog(
            onDismissRequest = { showXmpp = false },
            title = { Text("设置 XMPP 服务器", fontWeight = FontWeight.SemiBold) },
            text = {
                Column {
                    OutlinedTextField(
                        value = xmppText,
                        onValueChange = { xmppText = it },
                        placeholder = {
                            Text(ctrl.xmppHint.ifBlank { "默认服务器 host:port" })
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "当前设置：${xmppSaved.ifBlank { "默认" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "保存后将写入核心设置并触发重连；留空恢复默认。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showXmpp = false
                    val value = xmppText.trim()
                    ctrl.runAction("设置 XMPP 服务器", { it.setXmppServer(value) })
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { showXmpp = false }) { Text("取消") }
            }
        )
    }

    if (showLogText) {
        AlertDialog(
            onDismissRequest = { showLogText = false },
            title = { Text("核心日志", fontWeight = FontWeight.SemiBold) },
            text = {
                Box(
                    Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = logText.ifBlank { "暂无日志" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    try {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("MiPush log", logText))
                        Toast.makeText(context, "已复制日志", Toast.LENGTH_SHORT).show()
                    } catch (t: Throwable) {
                        Toast.makeText(context, "复制失败: ${t.message}", Toast.LENGTH_SHORT).show()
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
                        text = "MiPush 管理器 ${packageInfo?.versionName ?: "-"}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "核心 ${st?.optString("versionName") ?: "-"} (${st?.optInt("versionCode", 0) ?: 0}) · API v$api",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "管理器与核心通过 ICoreManager AIDL（签名级权限）通信；核心仅保留无 UI 后台服务。",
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
            text = { Text("确定删除核心的日志文件吗？此操作不可撤销。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearLogs = false
                    ctrl.runAction("清空日志", { it.clearLogs() })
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
            text = { Text("确定清理超过 7 天的消息记录吗？此操作不可撤销。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearHistory = false
                    ctrl.runAction("清理记录", { it.clearHistory() })
                }) { Text("清理") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearHistory = false }) { Text("取消") }
            }
        )
    }

    if (showZygiskModel) {
        AlertDialog(
            onDismissRequest = { showZygiskModel = false },
            title = { Text("Zygisk 强制注册机型", fontWeight = FontWeight.SemiBold) },
            text = {
                Column {
                    Text(
                        "所有在强制注册列表内的第三方应用将伪装成所选机型，系统均为 HyperOS。更改后重启目标应用生效。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    ZYGISK_DEVICE_MODELS.forEach { (code, label, desc) ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable(enabled = ctrl.connected && !ctrl.busy && api >= 4) {
                                    showZygiskModel = false
                                    ctrl.runAction("设置 Zygisk 机型", { it.setZygiskDeviceModel(code) })
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = zygiskModel == code, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(label, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    desc,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showZygiskModel = false }) { Text("取消") }
            }
        )
    }
}
