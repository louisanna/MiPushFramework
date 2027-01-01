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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.trumeet.ui.components.SettingsDivider
import top.trumeet.ui.components.SettingsInfoCard
import top.trumeet.ui.components.SettingsSection
import top.trumeet.ui.components.StatusPalette
import top.trumeet.ui.components.rememberStatusPalette

@Composable
private fun DemoStatCard(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceColorAtElevation(1.dp)
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = color
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun DemoAppItem.statusColor(palette: StatusPalette): Color = when (status) {
    DemoAppStatus.REGISTERED -> palette.good
    DemoAppStatus.UNREGISTERED -> palette.warn
    DemoAppStatus.UNINSTALLED -> palette.bad
}

private fun DemoAppItem.statusLabel(): String = when (status) {
    DemoAppStatus.REGISTERED -> "已注册"
    DemoAppStatus.UNREGISTERED -> "未注册"
    DemoAppStatus.UNINSTALLED -> "已卸载"
}

@Composable
fun AppsDemoScreen() {
    val palette = rememberStatusPalette()
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("全部") }
    var detailApp by remember { mutableStateOf<DemoAppItem?>(null) }

    val filtered = remember(query, filter) {
        DEMO_APPS.filter { app ->
            val matchQuery = query.isBlank() ||
                app.name.contains(query, ignoreCase = true) ||
                app.pkg.contains(query, ignoreCase = true)
            val matchFilter = when (filter) {
                "已注册" -> app.status == DemoAppStatus.REGISTERED
                "未注册" -> app.status == DemoAppStatus.UNREGISTERED
                "已卸载" -> app.status == DemoAppStatus.UNINSTALLED
                else -> true
            }
            matchQuery && matchFilter
        }
    }
    val registered = DEMO_APPS.count { it.status == DemoAppStatus.REGISTERED }
    val unregistered = DEMO_APPS.count { it.status == DemoAppStatus.UNREGISTERED }
    val uninstalled = DEMO_APPS.count { it.status == DemoAppStatus.UNINSTALLED }
    val zygiskCount = DEMO_APPS.count { it.zygisk }

    DemoContentColumn {
        item { DemoScreenHeader("应用", "推送注册 · 应用状态 · Zygisk 强制伪装") }
        item { DemoSearchField(query, { query = it }, "搜索应用名称或包名") }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DemoStatCard("已注册", registered.toString(), palette.good, Modifier.weight(1f))
                DemoStatCard("未注册", unregistered.toString(), palette.warn, Modifier.weight(1f))
                DemoStatCard("已卸载", uninstalled.toString(), palette.bad, Modifier.weight(1f))
                DemoStatCard("强制伪装", zygiskCount.toString(), MaterialTheme.colorScheme.primary, Modifier.weight(1f))
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("全部", "已注册", "未注册", "已卸载").forEach { label ->
                        DemoChip(label, filter == label) { filter = label }
                    }
                }
                Text(
                    text = "已忽略 269 个未使用系统推送的应用（示例）",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
        }
        item {
            SettingsSection(title = "应用列表 (${filtered.size})") {
                if (filtered.isEmpty()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 18.dp)
                    ) {
                        Text(
                            text = "没有匹配的应用",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    filtered.forEachIndexed { index, app ->
                        DemoAppRow(app, palette) { detailApp = app }
                        if (index < filtered.lastIndex) SettingsDivider()
                    }
                }
            }
        }
        item {
            DemoNoteCard(
                "布局说明",
                "应用页：搜索栏 + 概览统计 + 状态筛选 + 圆角列表卡片。点按应用可打开详情（应用级通知开关、Zygisk 开关、强制注册/注销）。Demo 中为模拟数据与操作。"
            )
        }
    }

    detailApp?.let { app ->
        DemoAppDetailDialog(app, palette) { detailApp = null }
    }
}

@Composable
private fun DemoAppRow(app: DemoAppItem, palette: StatusPalette, onClick: () -> Unit) {
    val statusColor = app.statusColor(palette)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(42.dp)
                .background(statusColor.copy(alpha = 0.16f), RoundedCornerShape(13.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = app.name.take(1),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = statusColor
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = app.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (app.zygisk) {
                    Spacer(Modifier.width(6.dp))
                    DemoPill("Zygisk", MaterialTheme.colorScheme.primary)
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = app.pkg,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (app.lastPush != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = app.lastPush,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        DemoPill(app.statusLabel(), statusColor)
    }
}

@Composable
private fun DemoAppDetailDialog(app: DemoAppItem, palette: StatusPalette, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val statusColor = app.statusColor(palette)
    var notifyOnRegister by remember(app) { mutableStateOf(app.status == DemoAppStatus.REGISTERED) }
    var zygisk by remember(app) { mutableStateOf(app.zygisk) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = app.name,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DemoPill(app.statusLabel(), statusColor)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = app.pkg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "最近推送：${app.lastPush ?: "暂无"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { notifyOnRegister = !notifyOnRegister }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "应用注册时显示通知",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "与全局同名开关取 AND",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(checked = notifyOnRegister, onCheckedChange = null)
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { zygisk = !zygisk }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Zygisk 强制注册",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "让应用以小米设备属性注册/运行",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(checked = zygisk, onCheckedChange = null)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                demoToast(context, "已请求强制注册 ${app.pkg}")
            }) { Text("强制注册") }
        },
        dismissButton = {
            Row {
                if (app.status != DemoAppStatus.UNREGISTERED) {
                    TextButton(onClick = {
                        demoToast(context, "已注销 ${app.name}")
                    }) { Text("注销") }
                }
                TextButton(onClick = onDismiss) { Text("关闭") }
            }
        }
    )
}

@Composable
fun EventsDemoScreen() {
    val palette = rememberStatusPalette()
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("全部") }
    var detail by remember { mutableStateOf<DemoEventItem?>(null) }

    val filtered = remember(query, filter) {
        DEMO_EVENTS.filter { e ->
            val matchQuery = query.isBlank() ||
                e.app.contains(query, ignoreCase = true) ||
                e.summary.contains(query, ignoreCase = true) ||
                e.type.contains(query, ignoreCase = true)
            val matchFilter = filter == "全部" || e.type == filter
            matchQuery && matchFilter
        }
    }

    DemoContentColumn {
        item { DemoScreenHeader("记录", "推送 · 注册 · 设备消息时间线") }
        item { DemoSearchField(query, { query = it }, "搜索应用、类型或摘要") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("全部", "设备消息", "推送", "注册").forEach { label ->
                    DemoChip(label, filter == label) { filter = label }
                }
            }
        }
        val grouped = filtered.groupBy { it.day }
        grouped.forEach { (day, events) ->
            item(key = "day-$day") {
                Column {
                    Text(
                        text = day,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 6.dp, bottom = 8.dp, top = 2.dp)
                    )
                    SettingsInfoCard {
                        events.forEachIndexed { index, e ->
                            DemoEventRow(e, palette) { detail = e }
                            if (index < events.lastIndex) SettingsDivider()
                        }
                    }
                }
            }
        }
        if (filtered.isEmpty()) {
            item {
                SettingsInfoCard {
                    Text(
                        text = "没有匹配的记录",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        item {
            Text(
                text = "记录页：按日期分组 + 类型筛选 + 搜索结果；点按单条查看/复制详情。正式实现时由核心 AIDL 分页提供真实事件。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }

    detail?.let { e -> DemoEventDetailDialog(e, palette) { detail = null } }
}

@Composable
private fun DemoEventRow(e: DemoEventItem, palette: StatusPalette, onClick: () -> Unit) {
    val resultColor = when (e.resultKind) {
        0 -> palette.good
        1 -> palette.warn
        else -> palette.bad
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(Modifier.width(42.dp)) {
            Text(
                text = e.time,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = e.app,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = e.type,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = e.summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(10.dp))
        DemoPill(e.result, resultColor)
    }
}

@Composable
private fun DemoEventDetailDialog(e: DemoEventItem, palette: StatusPalette, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "${e.app} · ${e.type}",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column {
                Text(
                    text = "${e.day} ${e.time} · ${e.result}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = e.summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
                        .padding(10.dp)
                ) {
                    Text(
                        text = e.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                try {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("MiPush event", e.detail))
                    demoToast(context, "已复制事件详情")
                } catch (t: Throwable) {
                    demoToast(context, "复制失败: ${t.message}")
                }
            }) { Text("复制") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}

@Composable
fun DemoNoteCard(title: String, text: String) {
    SettingsInfoCard {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
