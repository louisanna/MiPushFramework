package top.trumeet.mipushframework.main.subpage

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.nihility.InternalMessenger
import com.topjohnwu.superuser.Shell
import com.xiaomi.push.service.XMPushServiceMessenger
import com.xiaomi.xmsf.R
import com.xiaomi.xmsf.SettingUtils
import com.xiaomi.xmsf.push.notification.MiPushNotificationListener
import com.xiaomi.xmsf.utils.ConfigCenter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.trumeet.common.utils.Utils
import top.trumeet.mipushframework.MainPageOperation
import top.trumeet.mipushframework.main.AdvancedSettingsPage
import top.trumeet.mipushframework.main.ZygiskDbPage
import top.trumeet.mipushframework.utils.ZygiskHelper
import top.trumeet.ui.theme.Theme

@Composable
fun Settings() {
    Theme {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            SettingsScreen()
        }
    }
}

@Composable
private fun SettingsScreen() {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item { SettingsHeader() }
        item { CoreStatusCard() }
        item { ServiceConfigurationBlock() }
        item { MiPushBlock() }
        item { DebugBlock() }
        item { AboutBlock() }
    }
}

@Composable
private fun SettingsHeader() {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, top = 4.dp)
    ) {
        Text(
            text = stringResource(R.string.settings_page_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = stringResource(R.string.settings_page_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private enum class StatusLevel { GOOD, WARN, BAD }

private data class CoreUiStatus(
    val versionName: String,
    val versionCode: Long,
    val listenerLevel: StatusLevel,
    val rootOk: Boolean,
    val zygiskOn: Boolean,
)

/** Reads the running core version and runtime state. Blocking: call from an IO dispatcher. */
private fun readCoreStatus(context: Context): CoreUiStatus {
    val pkg = context.packageManager.getPackageInfo(context.packageName, 0)
    val code = if (Build.VERSION.SDK_INT >= 28) pkg.longVersionCode else pkg.versionCode.toLong()
    val granted = android.provider.Settings.Secure.getString(
        context.contentResolver,
        "enabled_notification_listeners"
    )?.contains("MiPushNotificationListener") == true
    val connected = try {
        MiPushNotificationListener.isConnected()
    } catch (t: Throwable) {
        false
    }
    val level = when {
        connected -> StatusLevel.GOOD
        granted -> StatusLevel.WARN
        else -> StatusLevel.BAD
    }
    val rootOk = try {
        ZygiskHelper.hasRoot()
    } catch (t: Throwable) {
        false
    }
    val zygiskOn = try {
        Shell.cmd("getprop mipush.zygisk.enabled").exec().out.any { it.trim() == "true" }
    } catch (t: Throwable) {
        false
    }
    return CoreUiStatus(pkg.versionName ?: "-", code, level, rootOk, zygiskOn)
}

/**
 * Core version + runtime status card at the top of the Settings page.
 * Tapping it opens the external manager's detailed status & repair panel.
 */
@Composable
private fun CoreStatusCard() {
    val context = LocalContext.current
    var status by remember { mutableStateOf<CoreUiStatus?>(null) }
    var failed by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) reloadKey++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(reloadKey) {
        try {
            status = withContext(Dispatchers.IO) { readCoreStatus(context) }
            failed = false
        } catch (t: Throwable) {
            failed = true
        }
    }

    val dark = isSystemInDarkTheme()
    val goodColor = if (dark) Color(0xFF8FD99A) else Color(0xFF2E7D32)
    val warnColor = if (dark) Color(0xFFFFC857) else Color(0xFF9A6200)
    val badColor = if (dark) Color(0xFFFF8A80) else Color(0xFFC62828)
    val neutralColor = MaterialTheme.colorScheme.onSurfaceVariant
    val current = status

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                try {
                    context.startActivity(
                        Intent()
                            .setClassName(
                                "com.xiaomi.xmsf.manager",
                                "com.xiaomi.xmsf.manager.StatusActivity"
                            )
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                } catch (t: Throwable) {
                }
            },
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceColorAtElevation(1.dp)
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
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
                        text = stringResource(R.string.settings_core_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = when {
                            current != null -> stringResource(
                                R.string.settings_core_version,
                                current.versionName,
                                current.versionCode.toString()
                            )
                            failed -> stringResource(R.string.settings_core_read_failed)
                            else -> stringResource(R.string.settings_core_loading)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.settings_core_status_panel),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Icon(
                            imageVector = Icons.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Text(
                        text = stringResource(R.string.settings_core_status_panel_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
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
                    label = stringResource(R.string.settings_core_listener),
                    value = when (current?.listenerLevel) {
                        StatusLevel.GOOD -> stringResource(R.string.settings_core_connected)
                        StatusLevel.WARN -> stringResource(R.string.settings_core_granted)
                        StatusLevel.BAD -> stringResource(R.string.settings_core_not_granted)
                        null -> "…"
                    },
                    color = when (current?.listenerLevel) {
                        StatusLevel.GOOD -> goodColor
                        StatusLevel.WARN -> warnColor
                        StatusLevel.BAD -> badColor
                        null -> neutralColor
                    }
                )
                StatusCell(
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.settings_core_root),
                    value = when {
                        current == null -> "…"
                        current.rootOk -> stringResource(R.string.settings_core_available)
                        else -> stringResource(R.string.settings_core_unavailable)
                    },
                    color = when {
                        current == null -> neutralColor
                        current.rootOk -> goodColor
                        else -> badColor
                    }
                )
                StatusCell(
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.settings_core_zygisk),
                    value = when {
                        current == null -> "…"
                        current.zygiskOn -> stringResource(R.string.settings_core_enabled)
                        else -> stringResource(R.string.settings_core_disabled)
                    },
                    color = when {
                        current == null -> neutralColor
                        current.zygiskOn -> goodColor
                        else -> warnColor
                    }
                )
            }
        }
    }
}

@Composable
private fun StatusCell(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(6.dp)
                    .background(color, CircleShape)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 6.dp, bottom = 8.dp, top = 2.dp)
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceColorAtElevation(1.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                content = content
            )
        }
    }
}

@Composable
private fun SettingsDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant)
    )
}

@Composable
private fun SettingsRow(
    title: String,
    summary: String? = null,
    value: String? = null,
    showChevron: Boolean = true,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.38f)
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = 58.dp)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!summary.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (!value.isNullOrBlank()) {
            Spacer(Modifier.width(12.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (showChevron) {
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    summary: String? = null,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.38f)
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .heightIn(min = 58.dp)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!summary.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled
        )
    }
}

@Composable
private fun MiPushBlock() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val preferences = remember(context) { ConfigCenter.getSharedPreferences(context) }
    var dropUninstalled by remember {
        mutableStateOf(preferences.getBoolean("DropMessagesForUninstalledPackages", true))
    }
    var pullUpFramework by remember {
        mutableStateOf(preferences.getBoolean("PullUpFrameworkOnPush", false))
    }
    var snapshot by remember { mutableStateOf<ZygiskHelper.Snapshot?>(null) }
    var showProfileDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        snapshot = withContext(Dispatchers.IO) { ZygiskHelper.snapshot(true) }
    }

    val usable = snapshot?.usable == true
    val modulePresent = snapshot?.modulePresent == true

    SettingsSection(title = stringResource(R.string.settings_mipush)) {
        SettingsToggleRow(
            title = stringResource(R.string.settings_drop_uninstalled),
            summary = stringResource(R.string.settings_drop_uninstalled_summary),
            checked = dropUninstalled,
            onCheckedChange = { checked ->
                dropUninstalled = checked
                preferences.edit().putBoolean("DropMessagesForUninstalledPackages", checked).apply()
            }
        )
        SettingsDivider()
        SettingsToggleRow(
            title = stringResource(R.string.settings_pull_up_framework),
            summary = stringResource(R.string.settings_pull_up_framework_summary),
            checked = pullUpFramework,
            onCheckedChange = { checked ->
                pullUpFramework = checked
                preferences.edit().putBoolean("PullUpFrameworkOnPush", checked).apply()
            }
        )
        SettingsDivider()
        SettingsRow(
            title = stringResource(R.string.settings_zygisk),
            summary = when {
                snapshot == null -> "…"
                usable -> stringResource(R.string.settings_zygisk_summary_ready, snapshot!!.packages.size)
                modulePresent -> stringResource(R.string.settings_zygisk_summary_no_root)
                else -> stringResource(R.string.settings_zygisk_summary_unavailable)
            }
        ) {
            context.startActivity(Intent(context, ZygiskDbPage::class.java))
        }
        SettingsDivider()
        SettingsRow(
            title = stringResource(R.string.settings_spoof_profile),
            summary = stringResource(
                R.string.settings_spoof_profile_summary,
                snapshot?.profile ?: "-"
            )
        ) {
            if (usable) showProfileDialog = true
            else Toast.makeText(context, R.string.root_required, Toast.LENGTH_SHORT).show()
        }
    }

    if (showProfileDialog) {
        AlertDialog(
            onDismissRequest = { showProfileDialog = false },
            title = { Text(stringResource(R.string.settings_spoof_profile_dialog)) },
            text = {
                Column {
                    ZygiskHelper.PROFILES.forEach { profile ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            ZygiskHelper.setProfile(context, profile)
                                        }
                                        snapshot = withContext(Dispatchers.IO) {
                                            ZygiskHelper.snapshot(true)
                                        }
                                        showProfileDialog = false
                                    }
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = snapshot?.profile == profile,
                                onClick = null
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(profile)
                        }
                    }
                }
            },
            confirmButton = {}
        )
    }
}

@Composable
private fun ServiceConfigurationBlock() {
    val context = LocalContext.current

    SettingsSection(title = stringResource(R.string.settings_service_setting)) {
        SettingsRow(
            title = stringResource(R.string.settings_service_advance_setting),
            summary = stringResource(R.string.settings_summary_service_advance_setting)
        ) {
            context.startActivity(Intent(context, AdvancedSettingsPage::class.java))
        }
        SettingsDivider()
        SetConfigurationsDirectory()
        SettingsDivider()
        SetXMPPServer(context)
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun SetXMPPServer(context: Context) {
    var currentXMPPServer by remember { mutableStateOf("") }
    object : InternalMessenger(context) {
        init {
            register(IntentFilter(XMPushServiceMessenger.IntentSetConnectionStatus))
            addListener { intent: Intent ->
                val host = intent.getStringExtra("host")
                if (host.isNullOrEmpty()) {
                    return@addListener
                }
                currentXMPPServer = host
            }

            send(Intent(XMPushServiceMessenger.IntentGetConnectionStatus))
        }
    }
    var savedXmpp by remember { mutableStateOf(SettingUtils.getXMPPServer(context)) }
    var text by remember { mutableStateOf("") }
    var showDialog by remember { mutableStateOf(false) }

    SettingsRow(
        title = stringResource(R.string.settings_XMPP_server),
        summary = stringResource(R.string.settings_XMPP_server_summary),
        value = savedXmpp?.takeIf { it.isNotBlank() }
            ?: stringResource(R.string.settings_core_xmpp_default)
    ) {
        text = savedXmpp ?: ""
        showDialog = true
    }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(stringResource(R.string.settings_XMPP_server)) },
            text = {
                Column {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        placeholder = { Text(SettingUtils.getXMPPServerHint()) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(
                            R.string.settings_core_current_host,
                            currentXMPPServer.ifBlank { "-" }
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val newServer = text.trim()
                    SettingUtils.setXMPPServer(context, newServer)
                    SettingUtils.sendXMPPReconnectRequest(context)
                    currentXMPPServer = newServer
                    savedXmpp = newServer
                    showDialog = false
                }) {
                    Text(stringResource(android.R.string.ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun SetConfigurationsDirectory() {
    val context = LocalContext.current
    var selectedDirectoryUri by remember {
        mutableStateOf(SettingUtils.getConfigurationDirectory(context))
    }
    val openDocumentTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            selectedDirectoryUri = uri
            SettingUtils.setConfigurationDirectory(context, uri)
        }
    }
    SettingsRow(
        title = stringResource(R.string.settings_configuration_directory),
        summary = selectedDirectoryUri?.toString()
            ?: stringResource(R.string.settings_core_dir_default)
    ) {
        openDocumentTreeLauncher.launch(null)
    }
}

@Composable
private fun DebugBlock() {
    val context = LocalContext.current

    SettingsSection(title = stringResource(R.string.settings_debug)) {
        SettingsRow(
            title = stringResource(R.string.settings_get_log),
            summary = stringResource(R.string.settings_get_log_summary),
            showChevron = false
        ) {
            SettingUtils.shareLogs(context)
        }
        SettingsDivider()
        LogLevelItem()
        SettingsDivider()
        SettingsRow(
            title = stringResource(R.string.try_to_force_register_all_applications),
            showChevron = false
        ) {
            SettingUtils.tryForceRegisterAllApplications()
        }
    }
}

@Composable
private fun LogLevelItem() {
    val context = LocalContext.current
    val preferences = ConfigCenter.getSharedPreferences(context)
    val labels = listOf("ALL", "DEBUG", "INFO", "WARN", "ERROR", "NONE")
    var current by remember { mutableStateOf(preferences.getString("LogLevel", "0") ?: "0") }
    var showDialog by remember { mutableStateOf(false) }
    val currentIndex = current.toIntOrNull()?.coerceIn(0, labels.size - 1) ?: 0

    SettingsRow(
        title = stringResource(R.string.settings_log_level),
        summary = stringResource(R.string.settings_log_level_summary, labels[currentIndex])
    ) {
        showDialog = true
    }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(stringResource(R.string.settings_log_level)) },
            text = {
                Column {
                    labels.forEachIndexed { index, label ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    preferences.edit().putString("LogLevel", index.toString()).apply()
                                    current = index.toString()
                                    showDialog = false
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = index == currentIndex, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text(label)
                        }
                    }
                }
            },
            confirmButton = {}
        )
    }
}

@Composable
private fun AboutBlock() {
    val context = LocalContext.current
    val mainPageOperation = MainPageOperation(context)

    SettingsSection(title = stringResource(R.string.action_about)) {
        SettingsRow(
            title = stringResource(R.string.action_update)
        ) {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/louisanna/MiPushFramework/releases"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        SettingsDivider()
        SettingsRow(
            title = stringResource(R.string.action_about)
        ) {
            mainPageOperation.showAboutDialog()
        }
    }
}

@Preview(showBackground = true)
@Composable
fun SettingsPagePreview() {
    Utils.context = LocalContext.current
    Settings()
}
