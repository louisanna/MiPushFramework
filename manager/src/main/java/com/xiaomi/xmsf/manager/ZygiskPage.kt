@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.xiaomi.xmsf.manager

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import top.trumeet.ui.components.SettingsDivider
import top.trumeet.ui.components.SettingsRow
import top.trumeet.ui.components.SettingsSection
import top.trumeet.ui.components.TrailingActionButton

private val ZYGISK_PACKAGE_REGEX =
    Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")

@Composable
fun ZygiskScreen(ctrl: ManagerController, onBack: () -> Unit) {
    val context = LocalContext.current
    var input by remember { mutableStateOf("") }

    LaunchedEffect(ctrl.connected, ctrl.apiVersion) {
        if (ctrl.connected && ctrl.apiVersion >= 2) ctrl.loadZygisk()
    }

    val canAct = ctrl.connected && !ctrl.busy && ctrl.apiVersion >= 2 && ctrl.zygiskUsable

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
                        text = "Zygisk 强制列表",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "对列表内第三方应用伪装小米设备属性",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        item {
            ManagerNoteCard(
                "",
                when {
                    !ctrl.connected -> if (ctrl.connecting) "正在连接核心服务…" else (ctrl.bindError ?: "核心服务未连接")
                    ctrl.apiVersion in 1..2 -> "核心接口版本过旧（v${ctrl.apiVersion}）：Zygisk 列表需要 API v2，请更新核心模块。"
                    ctrl.zygiskLoaded && !ctrl.zygiskUsable -> "未检测到 Zygisk 模块或缺少 Root 权限，无法管理列表。"
                    else -> "对列表内的第三方应用伪装小米设备属性，应用启动时由 Zygisk 生效；应用管理页的应用详情中也可逐个开关。"
                }
            )
        }
        item {
            SettingsSection("添加应用") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        placeholder = { Text("包名，如 com.example.app") },
                        singleLine = true,
                        enabled = canAct && !ctrl.busy,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(10.dp))
                    TrailingActionButton(
                        text = "添加",
                        enabled = canAct && !ctrl.busy && input.isNotBlank()
                    ) {
                        val pkg = input.trim()
                        if (!ZYGISK_PACKAGE_REGEX.matches(pkg)) {
                            Toast.makeText(context, "请输入合法的包名，如 com.example.app", Toast.LENGTH_SHORT).show()
                        } else {
                            ctrl.runAction("添加 $pkg", { it.addZygiskApp(pkg) }) { obj ->
                                if (obj?.optBoolean("ok", false) == true) input = ""
                            }
                        }
                    }
                }
            }
        }
        item {
            SettingsSection("已启用应用 (${ctrl.zygiskPackages.size})") {
                when {
                    !ctrl.zygiskLoaded -> Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp)
                    ) {
                        Text(
                            text = "读取中…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    ctrl.zygiskPackages.isEmpty() -> Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp)
                    ) {
                        Text(
                            text = "暂无强制注册应用",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    else -> ctrl.zygiskPackages.forEachIndexed { index, pkg ->
                        SettingsRow(
                            title = pkg,
                            summary = "属性伪装 · Zygisk 启动时生效",
                            showChevron = false,
                            enabled = canAct && !ctrl.busy,
                            trailing = {
                                TrailingActionButton("移除", enabled = canAct && !ctrl.busy) {
                                    ctrl.runAction("移除 $pkg", { it.removeZygiskApp(pkg) })
                                }
                            }
                        )
                        if (index < ctrl.zygiskPackages.lastIndex) SettingsDivider()
                    }
                }
            }
        }
    }
}
