@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.xiaomi.xmsf.manager

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.xiaomi.xmsf.core.ICoreManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import top.trumeet.ui.components.SettingsDivider
import top.trumeet.ui.components.SettingsInfoCard
import top.trumeet.ui.components.SettingsRow
import top.trumeet.ui.components.SettingsSection
import top.trumeet.ui.components.SettingsToggleRow
import top.trumeet.ui.components.StatusCell
import top.trumeet.ui.components.StatusPalette
import top.trumeet.ui.components.TrailingActionButton
import top.trumeet.ui.components.rememberStatusPalette
import top.trumeet.ui.theme.Theme

private const val TAG = "MiPushManager"
private const val CORE_PKG = "com.xiaomi.xmsf"
private const val CORE_SERVICE = "com.xiaomi.xmsf.push.notification.CoreManagerService"
private val LOG_LEVEL_LABELS = listOf("ALL", "DEBUG", "INFO", "WARN", "ERROR", "NONE")

/**
 * External MiPush Manager panel (com.xiaomi.xmsf.manager). The privileged core stays in the
 * Magisk module as com.xiaomi.xmsf; this Activity talks to it over the signature-protected
 * ICoreManager AIDL interface and renders the whole UI with the shared HyperOS-style kit.
 */
class StatusActivity : ComponentActivity() {
    private val openRequest = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        openRequest.value = intent?.getStringExtra("open")
        Log.i(TAG, "onCreate open=" + openRequest.value)
        setContent {
            Theme {
                val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
                val view = LocalView.current
                SideEffect {
                    val controller = WindowCompat.getInsetsController(window, view)
                    controller.isAppearanceLightStatusBars = !dark
                    controller.isAppearanceLightNavigationBars = !dark
                }
                ManagerPanel(
                    openRequest = openRequest.value,
                    onOpenConsumed = { openRequest.value = null },
                    onClose = { finish() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        Log.i(TAG, "onNewIntent open=" + intent.getStringExtra("open"))
        openRequest.value = intent.getStringExtra("open")
    }
}

private data class LoadedSnapshot(
    val api: Int,
    val status: JSONObject,
    val apps: List<JSONObject>,
    val settings: JSONObject?,
)

private fun fetchSnapshot(core: ICoreManager): LoadedSnapshot {
    val api = core.getApiVersion()
    val status = JSONObject(core.getStatus())
    val appsArr = JSONArray(core.listApps())
    val apps = ArrayList<JSONObject>(appsArr.length())
    for (i in 0 until appsArr.length()) {
        appsArr.optJSONObject(i)?.let { apps.add(it) }
    }
    val settings = if (api >= 2) JSONObject(core.getSettings()) else null
    return LoadedSnapshot(api, status, apps, settings)
}

private fun toast(context: Context, message: String) {
    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
}

@Composable
private fun ManagerPanel(
    openRequest: String?,
    onOpenConsumed: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var core by remember { mutableStateOf<ICoreManager?>(null) }
    var connected by remember { mutableStateOf(false) }
    var connecting by remember { mutableStateOf(true) }
    var bindError by remember { mutableStateOf<String?>(null) }
    var bindKey by remember { mutableStateOf(0) }

    var snapshot by remember { mutableStateOf<LoadedSnapshot?>(null) }
    var apiVersion by remember { mutableStateOf(0) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableStateOf(0) }

    var tab by remember { mutableStateOf(0) }
    var showZygisk by remember { mutableStateOf(false) }
    var zygiskPackages by remember { mutableStateOf<List<String>>(emptyList()) }
    var zygiskUsable by remember { mutableStateOf(false) }
    var zygiskLoaded by remember { mutableStateOf(false) }
    var zygiskInput by remember { mutableStateOf("") }

    var showLogDialog by remember { mutableStateOf(false) }
    var showClearLogConfirm by remember { mutableStateOf(false) }
    var showClearHistoryConfirm by remember { mutableStateOf(false) }
    var logTextDialog by remember { mutableStateOf<String?>(null) }

    val packageInfo = remember {
        try {
            context.packageManager.getPackageInfo(context.packageName, 0)
        } catch (t: Throwable) {
            null
        }
    }

    val connection = remember {
        object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                core = ICoreManager.Stub.asInterface(service)
                connected = true
                connecting = false
                bindError = null
                Log.i(TAG, "core service connected")
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                core = null
                connected = false
                toast(context, "核心服务已断开，请确认模块已启用")
            }
        }
    }

    LaunchedEffect(openRequest) {
        when (openRequest) {
            "zygisk" -> {
                tab = 1
                showZygisk = true
            }
            "manage" -> {
                tab = 1
                showZygisk = false
            }
            "status" -> {
                tab = 0
                showZygisk = false
            }
            null -> {
            }
        }
        if (openRequest != null) onOpenConsumed()
    }

    DisposableEffect(bindKey) {
        connecting = true
        bindError = null
        val intent = Intent().setClassName(CORE_PKG, CORE_SERVICE)
        val ok = try {
            context.bindService(intent, connection, Context.BIND_AUTO_CREATE)
        } catch (t: Throwable) {
            Log.w(TAG, "bindService threw", t)
            false
        }
        if (!ok) {
            connecting = false
            bindError = "无法绑定核心服务，请确认 Magisk 模块 mipushframework_ours 已启用并更新。"
        }
        onDispose {
            try {
                context.unbindService(connection)
            } catch (t: Throwable) {
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshKey++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(core, refreshKey) {
        val c = core ?: return@LaunchedEffect
        loading = true
        errorText = null
        try {
            val loaded = withContext(Dispatchers.IO) { fetchSnapshot(c) }
            snapshot = loaded
            apiVersion = loaded.api
            errorText = null
        } catch (t: CancellationException) {
            throw t
        } catch (t: Throwable) {
            errorText = "读取核心状态失败: ${t.message ?: t}"
        } finally {
            loading = false
        }
    }

    LaunchedEffect(core, refreshKey, showZygisk, apiVersion) {
        val c = core ?: return@LaunchedEffect
        if (!showZygisk || apiVersion < 2) return@LaunchedEffect
        try {
            val fetched = withContext(Dispatchers.IO) {
                val o = JSONObject(c.listZygiskApps())
                val arr = o.optJSONArray("packages") ?: JSONArray()
                val list = ArrayList<String>(arr.length())
                for (i in 0 until arr.length()) list.add(arr.optString(i))
                Pair(list, o.optBoolean("usable", false))
            }
            zygiskPackages = fetched.first
            zygiskUsable = fetched.second
            zygiskLoaded = true
        } catch (t: CancellationException) {
            throw t
        } catch (t: Throwable) {
            toast(context, "读取 Zygisk 列表失败: ${t.message ?: t}")
        }
    }

    fun runAction(
        label: String,
        block: (ICoreManager) -> String,
        onResult: ((JSONObject?) -> Unit)? = null
    ) {
        val c = core
        if (c == null) {
            toast(context, "核心服务未连接")
            return
        }
        if (busy) return
        scope.launch {
            busy = true
            try {
                val raw = withContext(Dispatchers.IO) { block(c) }
                Log.i(TAG, "$label: $raw")
                val obj = try {
                    JSONObject(raw)
                } catch (t: Throwable) {
                    null
                }
                val ok = obj?.optBoolean("ok", false) ?: false
                val err = obj?.optString("error", "") ?: ""
                val msg = when {
                    ok -> "$label 完成"
                    err.isNotBlank() -> "$label 失败: $err"
                    else -> "$label 失败"
                }
                toast(context, msg)
                onResult?.invoke(obj)
                refreshKey++
            } catch (t: CancellationException) {
                throw t
            } catch (t: Throwable) {
                Log.w(TAG, "$label failed", t)
                toast(context, "$label 失败: ${t.message ?: t}")
            } finally {
                busy = false
            }
        }
    }

    val onBack: () -> Unit = {
        if (showZygisk) showZygisk = false else onClose()
    }
    BackHandler(enabled = showZygisk) { showZygisk = false }

    val palette = rememberStatusPalette()
    val st = snapshot?.status
    val canAct = connected && !busy
    val api = snapshot?.api ?: apiVersion

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        HeaderBar(
            title = if (showZygisk) "Zygisk 强制列表" else "核心管理",
            onBack = onBack,
            onRefresh = {
                if (!connected) bindKey++ else refreshKey++
            }
        )

        if (!showZygisk) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TabPill("状态", selected = tab == 0, modifier = Modifier.weight(1f)) { tab = 0 }
                TabPill("管理", selected = tab == 1, modifier = Modifier.weight(1f)) { tab = 1 }
            }
            Spacer(Modifier.height(6.dp))
        }

        if (loading || busy) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
            )
        } else {
            Spacer(Modifier.height(2.dp))
        }

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            when {
                showZygisk -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        if (!connected) {
                            item {
                                SettingsInfoCard {
                                    Text(
                                        text = if (connecting) "正在连接核心服务…" else "核心服务未连接",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = bindError ?: "请确认 Magisk 模块 mipushframework_ours 已启用并更新。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        if (api in 1 until 2) {
                            item {
                                SettingsInfoCard {
                                    Text(
                                        text = "核心接口版本过旧（v$api），Zygisk 列表管理需要 API v2，请更新核心模块。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                        item {
                            SettingsInfoCard {
                                Text(
                                    text = "Zygisk 强制注册应用",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = when {
                                        api < 2 -> "当前核心不支持通过管理器管理"
                                        zygiskLoaded && !zygiskUsable -> "未检测到模块或缺少 Root 权限"
                                        else -> "对列表内的第三方应用伪装小米设备属性，应用启动时由 Zygisk 生效"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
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
                                        value = zygiskInput,
                                        onValueChange = { zygiskInput = it },
                                        placeholder = { Text("包名，如 com.example.app") },
                                        singleLine = true,
                                        enabled = canAct && api >= 2,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    TrailingActionButton(
                                        text = "添加",
                                        enabled = canAct && api >= 2 && zygiskInput.isNotBlank()
                                    ) {
                                        val pkg = zygiskInput.trim()
                                        runAction("添加 $pkg", { it.addZygiskApp(pkg) }) { obj ->
                                            if (obj?.optBoolean("ok", false) == true) zygiskInput = ""
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            SettingsSection("已启用应用 (${zygiskPackages.size})") {
                                if (!zygiskLoaded) {
                                    Row(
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
                                } else if (zygiskPackages.isEmpty()) {
                                    Row(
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
                                } else {
                                    zygiskPackages.forEachIndexed { index, pkg ->
                                        SettingsRow(
                                            title = pkg,
                                            summary = "属性伪装 · Zygisk 启动时生效",
                                            showChevron = false,
                                            enabled = canAct,
                                            trailing = {
                                                TrailingActionButton(
                                                    text = "移除",
                                                    enabled = canAct
                                                ) {
                                                    runAction("移除 $pkg", { it.removeZygiskApp(pkg) })
                                                }
                                            }
                                        )
                                        if (index < zygiskPackages.lastIndex) SettingsDivider()
                                    }
                                }
                            }
                        }
                    }
                }

                tab == 0 -> {
                    // ---------------- 状态（只读） ----------------
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        item {
                            when {
                                !connected -> {
                                    SettingsInfoCard {
                                        Text(
                                            text = if (connecting) "正在连接核心服务…" else "核心服务未连接",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = bindError
                                                ?: "请确认 Magisk 模块 mipushframework_ours 已启用并更新。",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(Modifier.height(12.dp))
                                        TrailingActionButton("重试连接") { bindKey++ }
                                    }
                                }
                                st == null -> {
                                    SettingsInfoCard {
                                        Text(
                                            text = errorText ?: "正在读取核心状态…",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (errorText != null) {
                                                MaterialTheme.colorScheme.error
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                }
                                else -> CoreStatusCard(st, api, palette)
                            }
                        }
                        if (connected && st != null) {
                            item {
                                SettingsInfoCard {
                                    Text(
                                        text = "状态只读",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "此页仅展示核心运行状态；修复、开关与列表管理请切换到「管理」标签页。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (errorText != null) {
                                item {
                                    SettingsInfoCard {
                                        Text(
                                            text = errorText ?: "",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                else -> {
                    // ---------------- 管理（操作） ----------------
                    val apps = snapshot?.apps ?: emptyList()
                    val ongoingHidden = st?.optBoolean("ongoingHidden", false) ?: false
                    val logIndex = (snapshot?.settings?.optString("LogLevel", "0") ?: "0")
                        .toIntOrNull()?.coerceIn(0, LOG_LEVEL_LABELS.size - 1) ?: 0
                    val zygiskPresent = st?.optBoolean("zygiskPresent", false) ?: false
                    val zygiskCount = st?.optInt("zygiskPackageCount", 0) ?: 0

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        if (!connected) {
                            item {
                                SettingsInfoCard {
                                    Text(
                                        text = if (connecting) "正在连接核心服务…" else "核心服务未连接，操作暂不可用",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        if (api in 1 until 2) {
                            item {
                                SettingsInfoCard {
                                    Text(
                                        text = "核心接口版本过旧（v$api）：Zygisk 列表、设置与日志管理不可用，请更新核心模块。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                        item {
                            SettingsSection("快捷操作") {
                                SettingsRow(
                                    title = "一键修复",
                                    summary = "重新授予通知监听、使用情况访问、悬浮窗、电池白名单与 su 策略，并为已注册应用补 delegate",
                                    enabled = canAct
                                ) {
                                    runAction("一键修复", { it.repairAll() })
                                }
                                SettingsDivider()
                                SettingsRow(
                                    title = "打开通知使用权设置",
                                    summary = "在系统设置中管理通知监听器授权",
                                    enabled = true
                                ) {
                                    try {
                                        context.startActivity(
                                            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    } catch (t: Throwable) {
                                        toast(context, "无法打开设置: ${t.message ?: t}")
                                    }
                                }
                                SettingsDivider()
                                SettingsRow(
                                    title = "测试米家通知",
                                    summary = "向米家发送一条测试通知确认推送链路",
                                    showChevron = false,
                                    enabled = canAct
                                ) {
                                    runAction("测试米家通知", {
                                        it.testNotify(
                                            "com.xiaomi.smarthome",
                                            "测试通知",
                                            "来自 MiPush Manager 的测试通知"
                                        )
                                    })
                                }
                                SettingsDivider()
                                SettingsRow(
                                    title = "旧版管理界面",
                                    summary = "应用 / 记录 / 配置（原三栏界面）",
                                    enabled = true
                                ) {
                                    try {
                                        context.startActivity(
                                            Intent()
                                                .setClassName(
                                                    "com.xiaomi.xmsf",
                                                    "top.trumeet.mipushframework.main.MainPage"
                                                )
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    } catch (t: Throwable) {
                                        toast(context, "无法打开旧版界面: ${t.message ?: t}")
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
                                    runAction(
                                        if (hide) "隐藏常驻通知" else "显示常驻通知",
                                        { it.setOngoingNotificationHidden(hide) }
                                    )
                                }
                            }
                        }
                        item {
                            SettingsSection("应用注册 (${apps.size})") {
                                if (api >= 2) {
                                    SettingsRow(
                                        title = "全部强制注册",
                                        summary = "重新注册全部已注册应用",
                                        showChevron = false,
                                        enabled = canAct
                                    ) {
                                        runAction("全部强制注册", { it.forceRegisterAll() })
                                    }
                                    SettingsDivider()
                                }
                                if (apps.isEmpty()) {
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 18.dp, vertical = 16.dp)
                                    ) {
                                        Text(
                                            text = "暂无已注册应用",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                } else {
                                    apps.forEachIndexed { index, app ->
                                        val pkg = app.optString("packageName", "")
                                        val appName = app.optString("appName", pkg)
                                        SettingsRow(
                                            title = appName,
                                            summary = if (app.optBoolean("zygisk", false)) {
                                                "$pkg · 已在 Zygisk 强制列表"
                                            } else {
                                                pkg
                                            },
                                            showChevron = false,
                                            enabled = canAct,
                                            trailing = {
                                                TrailingActionButton(
                                                    text = "强制注册",
                                                    enabled = canAct
                                                ) {
                                                    runAction("强制注册 $pkg", {
                                                        it.forceRegister(pkg)
                                                    })
                                                }
                                            }
                                        )
                                        if (index < apps.lastIndex) SettingsDivider()
                                    }
                                }
                            }
                        }
                        item {
                            SettingsSection("Zygisk 强制列表") {
                                SettingsRow(
                                    title = if (api >= 2) "管理强制注册应用" else "需要更新核心模块",
                                    summary = when {
                                        api < 2 -> "当前核心不支持通过管理器管理（需要 API v2）"
                                        !zygiskPresent -> "未检测到 Zygisk 模块"
                                        else -> "已启用 $zygiskCount 个应用 · 对列表内第三方应用伪装小米设备属性"
                                    },
                                    showChevron = api >= 2,
                                    enabled = api >= 2
                                ) {
                                    showZygisk = true
                                }
                            }
                        }
                        item {
                            SettingsSection("日志与记录") {
                                SettingsRow(
                                    title = "日志级别",
                                    summary = "当前：${LOG_LEVEL_LABELS[logIndex]}（重启后生效）",
                                    enabled = api >= 2 && canAct
                                ) {
                                    showLogDialog = true
                                }
                                SettingsDivider()
                                SettingsRow(
                                    title = "查看核心日志",
                                    summary = "读取最近日志文本（最多约 60 KB）",
                                    showChevron = false,
                                    enabled = api >= 2 && canAct
                                ) {
                                    runAction("读取核心日志", { it.getLogText() }) { obj ->
                                        logTextDialog = obj?.optString("text", "") ?: ""
                                    }
                                }
                                SettingsDivider()
                                SettingsRow(
                                    title = "清空日志",
                                    summary = "删除核心日志文件",
                                    showChevron = false,
                                    enabled = api >= 2 && canAct
                                ) {
                                    showClearLogConfirm = true
                                }
                                SettingsDivider()
                                SettingsRow(
                                    title = "清理记录",
                                    summary = "清理超过 7 天的消息记录",
                                    showChevron = false,
                                    enabled = api >= 2 && canAct
                                ) {
                                    showClearHistoryConfirm = true
                                }
                            }
                        }
                        item {
                            SettingsSection("关于") {
                                SettingsRow(
                                    title = "核心版本",
                                    value = if (st != null) {
                                        "${st.optString("versionName")} (${st.optInt("versionCode")})"
                                    } else {
                                        "-"
                                    },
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
                            }
                        }
                    }
                }
            }
        }
    }

    // ---------------- Dialogs ----------------
    if (showLogDialog) {
        val currentIdx = (snapshot?.settings?.optString("LogLevel", "0") ?: "0")
            .toIntOrNull()?.coerceIn(0, LOG_LEVEL_LABELS.size - 1) ?: 0
        AlertDialog(
            onDismissRequest = { showLogDialog = false },
            title = { Text("日志级别") },
            text = {
                Column {
                    LOG_LEVEL_LABELS.forEachIndexed { index, label ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showLogDialog = false
                                    runAction("设置日志级别 $label", {
                                        it.setSetting("LogLevel", index.toString())
                                    })
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = index == currentIdx, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text(label)
                        }
                    }
                }
            },
            confirmButton = {}
        )
    }

    if (showClearLogConfirm) {
        AlertDialog(
            onDismissRequest = { showClearLogConfirm = false },
            title = { Text("清空日志") },
            text = { Text("确定删除核心的日志文件吗？此操作不可撤销。") },
            confirmButton = {
                TextButton(onClick = {
                    showClearLogConfirm = false
                    runAction("清空日志", { it.clearLogs() })
                }) { Text("清空") }
            },
            dismissButton = {
                TextButton(onClick = { showClearLogConfirm = false }) { Text("取消") }
            }
        )
    }

    if (showClearHistoryConfirm) {
        AlertDialog(
            onDismissRequest = { showClearHistoryConfirm = false },
            title = { Text("清理记录") },
            text = { Text("确定清理超过 7 天的消息记录吗？此操作不可撤销。") },
            confirmButton = {
                TextButton(onClick = {
                    showClearHistoryConfirm = false
                    runAction("清理记录", { it.clearHistory() })
                }) { Text("清理") }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryConfirm = false }) { Text("取消") }
            }
        )
    }

    val logText = logTextDialog
    if (logText != null) {
        AlertDialog(
            onDismissRequest = { logTextDialog = null },
            title = { Text("核心日志") },
            text = {
                Box(
                    Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = if (logText.isBlank()) "暂无日志" else logText,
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
                        toast(context, "已复制日志")
                    } catch (t: Throwable) {
                        toast(context, "复制失败: ${t.message ?: t}")
                    }
                }) { Text("复制") }
            },
            dismissButton = {
                TextButton(onClick = { logTextDialog = null }) { Text("关闭") }
            }
        )
    }
}

@Composable
private fun HeaderBar(title: String, onBack: () -> Unit, onRefresh: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(44.dp)
                .clickable(onClick = onBack),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.ArrowBack,
                contentDescription = "返回",
                tint = MaterialTheme.colorScheme.onBackground
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier
                .weight(1f)
                .padding(start = 4.dp)
        )
        Box(
            Modifier
                .size(44.dp)
                .clickable(onClick = onRefresh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.Refresh,
                contentDescription = "刷新",
                tint = MaterialTheme.colorScheme.onBackground
            )
        }
    }
}

@Composable
private fun TabPill(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceColorAtElevation(1.dp)
                },
                RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
        )
    }
}

@Composable
private fun CoreStatusCard(status: JSONObject, api: Int, palette: StatusPalette) {
    val listenerConnected = status.optBoolean("listenerConnected", false)
    val listenerGranted = status.optBoolean("listenerGranted", false)
    val rootOk = status.optBoolean("su", false)
    val zygiskOn = status.optString("zygiskEnabledProp") == "true"
    val ongoingHidden = status.optBoolean("ongoingHidden", false)

    SettingsInfoCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(42.dp)
                    .background(
                        MaterialTheme.colorScheme.primaryContainer,
                        RoundedCornerShape(14.dp)
                    ),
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
                    text = "版本 ${status.optString("versionName")} · 构建 ${status.optInt("versionCode")}",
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
        SettingsInfoInnerDivider()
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
                value = if (rootOk) "可用" else "不可用",
                color = if (rootOk) palette.good else palette.bad
            )
            StatusCell(
                modifier = Modifier.weight(1f),
                label = "Zygisk",
                value = if (zygiskOn) "已启用" else "未启用",
                color = if (zygiskOn) palette.good else palette.warn
            )
        }
        Spacer(Modifier.height(14.dp))
        SettingsInfoInnerDivider()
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
                value = "${status.optInt("registeredAppCount")} 个",
                color = palette.neutral
            )
            StatusCell(
                modifier = Modifier.weight(1f),
                label = "强制列表",
                value = "${status.optInt("zygiskPackageCount")} 个应用",
                color = palette.neutral
            )
        }
    }
}

@Composable
private fun SettingsInfoInnerDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant)
    )
}
