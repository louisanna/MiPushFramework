package com.xiaomi.xmsf.manager

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.IBinder
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.xiaomi.xmsf.core.ICoreManager
import top.trumeet.ui.theme.Theme

private const val TAG = "MiPushManager"
private const val CORE_PKG = "com.xiaomi.xmsf"
private const val CORE_SERVICE = "com.xiaomi.xmsf.push.notification.CoreManagerService"

class MainActivity : ComponentActivity() {
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        Log.i(TAG, "onTrimMemory level=$level")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        setContent {
            Theme {
                val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
                val view = LocalView.current
                SideEffect {
                    val controller = WindowCompat.getInsetsController(window, view)
                    controller.isAppearanceLightStatusBars = !dark
                    controller.isAppearanceLightNavigationBars = !dark
                }
                ManagerRoot()
            }
        }
    }
}

@Composable
private fun ManagerRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ctrl = remember { ManagerController(context.applicationContext, scope) }
    var tab by remember { mutableStateOf(0) }
    var detailPkg by remember { mutableStateOf<String?>(null) }
    var showZygisk by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current

    val connection = remember {
        object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                ctrl.onCoreConnected(ICoreManager.Stub.asInterface(service))
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                ctrl.onCoreDisconnected("核心服务已断开，请确认模块已启用")
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        var isBound = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    if (!isBound) {
                        ctrl.connecting = true
                        ctrl.bindError = null
                        val ok = try {
                            context.bindService(
                                Intent().setClassName(CORE_PKG, CORE_SERVICE),
                                connection,
                                Context.BIND_AUTO_CREATE
                            )
                        } catch (t: Throwable) {
                            Log.w(TAG, "bindService threw", t)
                            false
                        }
                        isBound = ok
                        if (!ok) {
                            ctrl.connecting = false
                            ctrl.bindError = "无法绑定核心服务，请确认 Magisk 模块 mipushframework_ours 已启用并更新。"
                        }
                    }
                }

                Lifecycle.Event.ON_STOP -> {
                    if (isBound) {
                        try {
                            context.unbindService(connection)
                        } catch (t: Throwable) {
                        }
                        isBound = false
                    }
                    ctrl.onBackground()
                }

                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (isBound) {
                try {
                    context.unbindService(connection)
                } catch (t: Throwable) {
                }
            }
        }
    }

    BackHandler(enabled = detailPkg != null || showZygisk) {
        when {
            showZygisk -> showZygisk = false
            detailPkg != null -> detailPkg = null
        }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val wide = maxWidth >= 900.dp
        val showNav = detailPkg == null && !showZygisk
        if (wide) {
            Row(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                if (showNav) {
                    ManagerRail(tab) { selected ->
                        tab = selected
                        detailPkg = null
                        showZygisk = false
                    }
                }
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    ManagerPageContent(
                        ctrl = ctrl,
                        tab = tab,
                        detailPkg = detailPkg,
                        showZygisk = showZygisk,
                        setTab = { tab = it },
                        openDetail = { detailPkg = it },
                        closeDetail = { detailPkg = null },
                        openZygisk = { showZygisk = true },
                        closeZygisk = { showZygisk = false }
                    )
                }
            }
        } else {
            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    ManagerPageContent(
                        ctrl = ctrl,
                        tab = tab,
                        detailPkg = detailPkg,
                        showZygisk = showZygisk,
                        setTab = { tab = it },
                        openDetail = { detailPkg = it },
                        closeDetail = { detailPkg = null },
                        openZygisk = { showZygisk = true },
                        closeZygisk = { showZygisk = false }
                    )
                }
                if (showNav) {
                    ManagerBottomBar(tab) { selected ->
                        tab = selected
                        detailPkg = null
                        showZygisk = false
                    }
                }
            }
        }
    }
}

@Composable
private fun ManagerPageContent(
    ctrl: ManagerController,
    tab: Int,
    detailPkg: String?,
    showZygisk: Boolean,
    setTab: (Int) -> Unit,
    openDetail: (String) -> Unit,
    closeDetail: () -> Unit,
    openZygisk: () -> Unit,
    closeZygisk: () -> Unit
) {
    when {
        showZygisk -> ZygiskScreen(ctrl) { closeZygisk() }
        detailPkg != null -> AppDetailScreen(
            ctrl = ctrl,
            pkg = detailPkg,
            onBack = closeDetail,
            onOpenEvents = { pkg ->
                ctrl.eventsPkg = pkg
                ctrl.eventsLoaded = false
                closeDetail()
                setTab(1)
            }
        )
        tab == 0 -> AppsPage(ctrl) { openDetail(it) }
        tab == 1 -> EventsPage(ctrl) { pkg -> openDetail(pkg) }
        else -> SettingsPage(ctrl, onOpenZygisk = openZygisk)
    }
}
