@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.xiaomi.xmsf.manager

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import org.json.JSONObject
import top.trumeet.ui.components.SettingsDivider
import top.trumeet.ui.components.SettingsInfoCard
import top.trumeet.ui.components.SettingsRow
import top.trumeet.ui.components.StatusPalette
import top.trumeet.ui.components.rememberStatusPalette

@Composable
fun EventsPage(ctrl: ManagerController, onOpenApp: (String) -> Unit) {
    val palette = rememberStatusPalette()
    var query by remember { mutableStateOf(ctrl.eventsQuery) }
    var detailEvent by remember { mutableStateOf<JSONObject?>(null) }

    LaunchedEffect(ctrl.connected, ctrl.apiVersion, ctrl.eventsPkg, query) {
        if (ctrl.connected && ctrl.apiVersion >= 3) {
            delay(280)
            ctrl.loadEvents(true, ctrl.eventsPkg, query)
        }
    }

    val events = ctrl.events

    ManagerContentColumn {
        item {
            PageHeader(
                title = "记录",
                subtitle = "推送 · 注册 · 设备消息时间线",
                onRefresh = { ctrl.loadEvents(true, ctrl.eventsPkg, query) },
                refreshing = ctrl.eventsLoading
            )
        }
        item {
            ManagerSearchField(query, { query = it }, "搜索应用、类型或摘要")
        }
        if (ctrl.eventsPkg.isNotBlank()) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ManagerChip("仅应用：${ctrl.eventsPkg} ✕", true) {
                        ctrl.eventsPkg = ""
                        ctrl.eventsLoaded = false
                    }
                    Text(
                        text = "点击清除筛选",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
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
                    "核心接口版本过旧（v${ctrl.apiVersion}）：记录查看需要 API v3，请更新核心模块。"
                )
            }
        }
        if (ctrl.errorText != null) {
            item { ManagerNoteCard("", ctrl.errorText ?: "") }
        }
        val grouped = events.groupBy { formatEventDay(it.optLong("date", 0L)) }
        grouped.forEach { (day, dayEvents) ->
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
                        dayEvents.forEachIndexed { index, ev ->
                            EventRow(ev, palette) { detailEvent = ev }
                            if (index < dayEvents.lastIndex) SettingsDivider()
                        }
                    }
                }
            }
        }
        if (!ctrl.eventsLoading && events.isEmpty()) {
            item {
                SettingsInfoCard {
                    Text(
                        text = when {
                            !ctrl.connected -> "核心服务未连接"
                            ctrl.apiVersion in 1..2 -> "需要更新核心模块"
                            ctrl.eventsLoaded -> "暂无记录"
                            else -> "正在读取记录…"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (ctrl.eventsLoading) {
            item {
                SettingsInfoCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "加载中…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        if (ctrl.eventsHasMore && !ctrl.eventsLoading) {
            item {
                SettingsRow(
                    title = "加载更多",
                    summary = "继续加载更早的记录",
                    showChevron = false
                ) { ctrl.loadMoreEvents() }
            }
        }
        if (ctrl.eventsLoaded) {
            item {
                Text(
                    text = "已加载 ${events.size} 条记录" + if (ctrl.eventsHasMore) "（还有更多）" else "（已全部加载）",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    }

    detailEvent?.let { ev ->
        EventDetailDialog(
            ctrl = ctrl,
            ev = ev,
            palette = palette,
            onDismiss = { detailEvent = null },
            onOpenApp = onOpenApp
        )
    }
}

@Composable
private fun EventRow(ev: JSONObject, palette: StatusPalette, onClick: () -> Unit) {
    val date = ev.optLong("date", 0L)
    val title = ev.optString("title", "").ifBlank { "事件" }
    val content = ev.optString("content", "").ifBlank { ev.optString("summary", "") }
    val channel = ev.optString("channel", "")
    val disabled = ev.optBoolean("disabled", false)
    val result = ev.optInt("result", 0)
    val (resultText, resultColor) = when {
        disabled -> "已禁用" to palette.warn
        result == 0 -> "成功" to palette.good
        else -> "未送达" to palette.warn
    }
    Row(
        Modifier
            .fillMaxWidth()
            .alpha(if (disabled) 0.55f else 1f)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(Modifier.width(42.dp)) {
            Text(
                text = formatEventTime(date),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (channel.isNotBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = channel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (content.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = content,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        ManagerPill(resultText, resultColor)
    }
}

@Composable
private fun EventDetailDialog(
    ctrl: ManagerController,
    ev: JSONObject,
    palette: StatusPalette,
    onDismiss: () -> Unit,
    onOpenApp: (String) -> Unit
) {
    val context = LocalContext.current
    val eventId = ev.optLong("id", 0L)
    val pkg = ev.optString("packageName", "")
    var mode by remember { mutableStateOf(0) }
    var defaultJson by remember { mutableStateOf<String?>(null) }
    var configuredJson by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(eventId) {
        ctrl.loadEventContent(eventId) { obj ->
            defaultJson = obj?.optString("defaultJson", "")
            configuredJson = obj?.optString("configuredJson", "")
        }
    }

    val current = if (mode == 0) defaultJson else configuredJson
    val maxHeight = minOf(LocalConfiguration.current.screenHeightDp * 0.8f, 680f).dp
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp),
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 760.dp)
                .height(maxHeight)
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(
                    text = ev.optString("title", "").ifBlank { "事件详情" },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${ev.optString("packageName", "")} · ${formatEventDay(ev.optLong("date", 0L))} ${formatEventTime(ev.optLong("date", 0L))} · ${ev.optString("channel", "")}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val content = ev.optString("content", "")
                if (content.isNotBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = content,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ManagerChip("原始 JSON", mode == 0) { mode = 0 }
                    ManagerChip("配置后 JSON", mode == 1) { mode = 1 }
                }
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .heightIn(min = 140.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp)
                ) {
                    Text(
                        text = current ?: "正在读取事件详情…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) { Text("关闭") }
                    TextButton(onClick = {
                        try {
                            val text = current ?: ""
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("MiPush event", text))
                        android.widget.Toast.makeText(context, "已复制事件详情", android.widget.Toast.LENGTH_SHORT).show()
                    } catch (t: Throwable) {
                        android.widget.Toast.makeText(context, "复制失败: ${t.message}", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }) { Text("复制") }
                if (pkg.isNotBlank()) {
                    TextButton(onClick = {
                        onDismiss()
                        onOpenApp(pkg)
                    }) { Text("应用信息") }
                }
                }
            }
        }
    }
}
