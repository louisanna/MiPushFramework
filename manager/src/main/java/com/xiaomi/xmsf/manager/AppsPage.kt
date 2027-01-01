@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.xiaomi.xmsf.manager

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.surfaceColorAtElevation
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.json.JSONObject
import top.trumeet.ui.components.SettingsDivider
import top.trumeet.ui.components.SettingsInfoCard
import top.trumeet.ui.components.SettingsRow
import top.trumeet.ui.components.SettingsSection
import top.trumeet.ui.components.SettingsToggleRow
import top.trumeet.ui.components.StatusPalette
import top.trumeet.ui.components.rememberStatusPalette

@Composable
private fun ManagerEmptyRow(text: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 16.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun AppsPage(ctrl: ManagerController, onOpenDetail: (String) -> Unit) {
    val palette = rememberStatusPalette()
    var filter by remember { mutableStateOf("全部") }
    var pendingDelete by remember { mutableStateOf<JSONObject?>(null) }

    LaunchedEffect(ctrl.connected, ctrl.apiVersion, ctrl.appsQuery) {
        if (ctrl.connected && ctrl.apiVersion in 1..2) {
            // apiVersion is already set; loadApps sets the "too old" error once.
        }
        if (ctrl.connected && ctrl.apiVersion >= 3) {
            delay(220)
            ctrl.loadApps(ctrl.appsQuery)
        }
    }

    val appsObj = ctrl.apps
    val allApps = remember(appsObj) {
        val out = ArrayList<JSONObject>()
        appsObj?.optJSONArray("apps")?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { out.add(it) }
            }
        }
        out
    }
    val filtered = remember(allApps, filter) {
        allApps.filter { app ->
            val installed = app.optBoolean("installed", true)
            val rt = app.optInt("registeredType", 0)
            when (filter) {
                "已注册" -> installed && rt == 1
                "未注册" -> installed && rt != 1
                "已卸载" -> !installed
                else -> true
            }
        }
    }
    val stats = appsObj?.optJSONObject("stats")
    val registered = stats?.optInt("registered", 0) ?: 0
    val notRegistered = stats?.optInt("notRegistered", 0) ?: 0
    val uninstalled = stats?.optInt("uninstalled", 0) ?: 0
    val ignored = appsObj?.optInt("ignoredCount", 0) ?: 0
    val zygiskCount = allApps.count { it.optBoolean("zygisk", false) }

    ManagerContentColumn {
        item {
            PageHeader(
                title = "应用",
                subtitle = "推送注册 · 应用状态 · Zygisk 强制伪装",
                onRefresh = { ctrl.loadApps(ctrl.appsQuery) },
                refreshing = ctrl.appsLoading
            )
        }
        item {
            ManagerSearchField(ctrl.appsQuery, { ctrl.appsQuery = it }, "搜索应用名称或包名")
        }
        if (!ctrl.connected) {
            item {
                ManagerNoteCard(
                    "",
                    if (ctrl.connecting) "正在连接核心服务…" else (ctrl.bindError ?: "核心服务未连接")
                )
            }
        }
        if (ctrl.connected && ctrl.apiVersion in 1..2) {
            item {
                ManagerNoteCard(
                    "",
                    "核心接口版本过旧（v${ctrl.apiVersion}）：应用管理需要 API v3，请更新核心模块。"
                )
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ManagerStatCard("已注册", registered.toString(), palette.good, Modifier.weight(1f))
                ManagerStatCard("未注册", notRegistered.toString(), palette.warn, Modifier.weight(1f))
                ManagerStatCard("已卸载", uninstalled.toString(), palette.bad, Modifier.weight(1f))
                ManagerStatCard("强制伪装", zygiskCount.toString(), MaterialTheme.colorScheme.primary, Modifier.weight(1f))
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("全部", "已注册", "未注册", "已卸载").forEach { label ->
                        ManagerChip(label, filter == label) { filter = label }
                    }
                }
                Text(
                    text = "已忽略 $ignored 个未使用系统推送的应用",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
        }
        if (ctrl.errorText != null) {
            item { ManagerNoteCard("", ctrl.errorText ?: "") }
        }
        item {
            SettingsSection(title = "应用列表 (${filtered.size})") {
                when {
                    !ctrl.connected -> ManagerEmptyRow("核心服务未连接")
                    ctrl.appsLoading && appsObj == null -> ManagerEmptyRow("正在读取应用列表…")
                    appsObj == null -> ManagerEmptyRow(ctrl.errorText ?: "暂无数据")
                    filtered.isEmpty() -> ManagerEmptyRow("没有匹配的应用")
                    else -> filtered.forEachIndexed { index, app ->
                        AppRow(app, palette) { appObj ->
                            if (appObj.optBoolean("installed", true)) {
                                onOpenDetail(appObj.optString("packageName"))
                            } else {
                                pendingDelete = appObj
                            }
                        }
                        if (index < filtered.lastIndex) SettingsDivider()
                    }
                }
            }
        }
    }

    val pd = pendingDelete
    if (pd != null) {
        val pkg = pd.optString("packageName")
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(pd.optString("appName", pkg), fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    "应用已卸载但仍保留注册记录。\n删除本地注册记录、事件历史与注册密钥后，框架不再为它保留信息（服务器侧 regId 无法从这里注销）。\n\n$pkg"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    ctrl.runAction("删除注册记录", { it.removeRegistration(pkg) }) {
                        ctrl.loadApps(ctrl.appsQuery)
                    }
                }) { Text("删除记录") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun AppRow(app: JSONObject, palette: StatusPalette, onClick: (JSONObject) -> Unit) {
    val installed = app.optBoolean("installed", true)
    val rt = app.optInt("registeredType", 0)
    val zygisk = app.optBoolean("zygisk", false)
    val name = app.optString("appName", "").ifBlank { app.optString("packageName") }
    val pkg = app.optString("packageName")
    val last = app.optLong("lastReceiveTime", 0L)
    val color = when {
        !installed -> palette.bad
        rt == 1 -> palette.good
        else -> palette.warn
    }
    val status = when {
        !installed -> "已卸载"
        rt == 1 -> "已注册"
        else -> "未注册"
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onClick(app) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(42.dp)
                .background(color.copy(alpha = 0.16f), RoundedCornerShape(13.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = name.take(1),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = color
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (zygisk) {
                    Spacer(Modifier.width(6.dp))
                    ManagerPill("Zygisk", MaterialTheme.colorScheme.primary)
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = pkg,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (installed && last > 0L) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "最近推送：" + formatRelativeTime(last),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else if (!installed) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "已卸载 · 仍保留注册记录",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        ManagerPill(status, color)
    }
}

private fun openAppNotificationSettings(context: Context, pkg: String) {
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } else {
            openAppSystemSettings(context, pkg)
        }
    } catch (t: Throwable) {
        Toast.makeText(context, "无法打开通知设置: ${t.message}", Toast.LENGTH_SHORT).show()
    }
}

private fun openAppSystemSettings(context: Context, pkg: String) {
    try {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(Uri.fromParts("package", pkg, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    } catch (t: Throwable) {
        Toast.makeText(context, "无法打开应用信息: ${t.message}", Toast.LENGTH_SHORT).show()
    }
}

@Composable
fun AppDetailScreen(
    ctrl: ManagerController,
    pkg: String,
    onBack: () -> Unit,
    onOpenEvents: (String) -> Unit
) {
    val context = LocalContext.current
    val palette = rememberStatusPalette()
    var detail by remember { mutableStateOf<JSONObject?>(null) }
    var reloadKey by remember { mutableStateOf(0) }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(ctrl.connected, ctrl.apiVersion, pkg, reloadKey) {
        if (ctrl.connected) {
            ctrl.loadAppDetail(pkg) { detail = it }
        }
    }
    LaunchedEffect(ctrl.connected, ctrl.apiVersion) {
        if (ctrl.connected && ctrl.apiVersion >= 2 && !ctrl.zygiskLoaded) ctrl.loadZygisk()
    }

    val d = detail
    val installed = d?.optBoolean("installed", true) ?: true
    val rt = d?.optInt("registeredType", 0) ?: 0
    val appName = d?.optString("appName", "").orEmpty().ifBlank { pkg }
    val color = when {
        !installed -> palette.bad
        rt == 1 -> palette.good
        else -> palette.warn
    }
    val status = when {
        !installed -> "已卸载"
        rt == 1 -> "已注册"
        else -> "未注册"
    }
    val inZygisk = ctrl.zygiskPackages.contains(pkg) || (d?.optBoolean("zygisk", false) == true)

    ManagerContentColumn {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(42.dp)
                        .background(
                            MaterialTheme.colorScheme.surfaceColorAtElevation(1.dp),
                            RoundedCornerShape(14.dp)
                        )
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.ArrowBack,
                        contentDescription = "返回",
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = appName,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = pkg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                ManagerPill(status, color)
            }
        }
        if (!ctrl.connected) {
            item {
                ManagerNoteCard("", if (ctrl.connecting) "正在连接核心服务…" else (ctrl.bindError ?: "核心服务未连接"))
            }
        }
        if (ctrl.errorText != null) {
            item { ManagerNoteCard("", ctrl.errorText ?: "") }
        }
        if (d == null) {
            item { ManagerNoteCard("", if (!ctrl.connected) "核心服务未连接" else "正在读取应用详情…") }
        } else {
            item {
                SettingsInfoCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(48.dp)
                                .background(color.copy(alpha = 0.16f), RoundedCornerShape(15.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = appName.take(1),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = color
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "注册状态",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "$status · " + when {
                                    rt == 1 -> "推送服务可正常送达"
                                    !installed -> "应用已卸载，仅保留注册记录"
                                    else -> "尚未完成 MiPush 注册"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            val last = d.optLong("lastReceiveTime", 0L)
                            if (last > 0L) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "最近推送：" + formatRelativeTime(last),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    if (installed && rt != 1) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = if (rt == 2) {
                                "上次注册失败或被拒绝。可尝试「重试注册」或「强制注册」。"
                            } else {
                                "未检测到该应用的 MiPush 注册记录。可检查应用是否支持 MiPush，或尝试 Zygisk 强制注册 / 重试注册。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            item {
                SettingsSection("操作") {
                    SettingsRow(
                        title = "重试注册",
                        summary = "删除注册信息并重新触发强制注册（等同旧版点击应用图标）",
                        enabled = ctrl.connected && !ctrl.busy
                    ) {
                        ctrl.runAction("重试注册", { it.retryForceRegister(pkg) }) { reloadKey++ }
                    }
                    SettingsDivider()
                    SettingsRow(
                        title = "强制注册",
                        summary = "立即向框架请求一次强制注册",
                        showChevron = false,
                        enabled = ctrl.connected && !ctrl.busy
                    ) {
                        ctrl.runAction("强制注册 $pkg", { it.forceRegister(pkg) }) { reloadKey++ }
                    }
                    SettingsDivider()
                    SettingsRow(
                        title = "最近事件",
                        summary = "打开记录页并按该应用筛选",
                        enabled = true
                    ) { onOpenEvents(pkg) }
                    SettingsDivider()
                    SettingsRow(
                        title = "系统通知设置",
                        summary = "打开系统对该应用的通知管理页面",
                        enabled = true
                    ) { openAppNotificationSettings(context, pkg) }
                    SettingsDivider()
                    SettingsRow(
                        title = "系统应用信息",
                        summary = "打开系统应用详情页面（权限、存储等）",
                        showChevron = false,
                        enabled = true
                    ) { openAppSystemSettings(context, pkg) }
                    if (!installed) {
                        SettingsDivider()
                        SettingsRow(
                            title = "删除注册记录",
                            summary = "清理已卸载应用的本地注册记录、事件历史与注册密钥",
                            showChevron = false,
                            enabled = ctrl.connected && !ctrl.busy
                        ) { confirmDelete = true }
                    }
                }
            }
            item {
                SettingsSection("开关") {
                    SettingsToggleRow(
                        title = "应用注册时显示通知",
                        summary = "应用成功注册 MiPush 时提示（与全局同名开关取 AND）",
                        checked = d.optBoolean("notificationOnRegister", false),
                        enabled = ctrl.connected && !ctrl.busy && ctrl.apiVersion >= 3 && installed
                    ) { checked ->
                        ctrl.runAction("设置应用通知开关", {
                            it.setAppNotificationOnRegister(pkg, checked)
                        }) { reloadKey++ }
                    }
                    SettingsDivider()
                    val zygiskSummary = when {
                        ctrl.apiVersion < 2 -> "需要核心 API v2"
                        !ctrl.zygiskLoaded -> "读取 Zygisk 模块状态…"
                        !ctrl.zygiskUsable -> "未检测到 Zygisk 模块或缺少 Root，无法修改"
                        inZygisk -> "已加入强制列表 · 应用启动时伪装小米设备属性"
                        else -> "未加入强制列表 · 开启后伪装小米设备属性"
                    }
                    SettingsToggleRow(
                        title = "Zygisk 强制注册",
                        summary = zygiskSummary,
                        checked = inZygisk,
                        enabled = ctrl.connected && !ctrl.busy && ctrl.apiVersion >= 2 && ctrl.zygiskUsable
                    ) { checked ->
                        ctrl.runAction(
                            if (checked) "Zygisk 强制注册" else "取消 Zygisk 强制注册",
                            { if (checked) it.addZygiskApp(pkg) else it.removeZygiskApp(pkg) }
                        ) { reloadKey++ }
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除注册记录", fontWeight = FontWeight.SemiBold) },
            text = { Text("确定删除 $pkg 的本地注册记录、事件历史与注册密钥吗？此操作不可撤销。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    ctrl.runAction("删除注册记录", { it.removeRegistration(pkg) }) {
                        ctrl.loadApps(ctrl.appsQuery)
                        onBack()
                    }
                }) { Text("删除记录") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("取消") }
            }
        )
    }
}
