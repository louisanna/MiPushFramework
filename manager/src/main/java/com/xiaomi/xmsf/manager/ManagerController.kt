package com.xiaomi.xmsf.manager

import android.content.Context
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.xiaomi.xmsf.core.ICoreManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "MiPushManager"

/**
 * Manager UI state + AIDL client. All data access goes through ICoreManager (v3);
 * the core owns XMPush/databases/preferences while the manager only renders and forwards
 * user actions. When the activity goes to background the binding is dropped and all
 * cached data is cleared so the process can be cached/reclaimed by the system.
 */
class ManagerController(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    var core: ICoreManager? = null
        private set
    var connected by mutableStateOf(false)
    var connecting by mutableStateOf(true)
    var bindError by mutableStateOf<String?>(null)
    var apiVersion by mutableStateOf(0)

    var status by mutableStateOf<JSONObject?>(null)
    var settings by mutableStateOf<JSONObject?>(null)
    var apps by mutableStateOf<JSONObject?>(null)
    var appsLoading by mutableStateOf(false)
    var appsQuery by mutableStateOf("")

    var events by mutableStateOf<List<JSONObject>>(emptyList())
    var eventsLoading by mutableStateOf(false)
    var eventsHasMore by mutableStateOf(false)
    var eventsLoaded by mutableStateOf(false)
    var eventsPkg by mutableStateOf("")
    var eventsQuery by mutableStateOf("")

    var zygiskPackages by mutableStateOf<List<String>>(emptyList())
    var zygiskUsable by mutableStateOf(false)
    var zygiskLoaded by mutableStateOf(false)
    var xmppHint by mutableStateOf("")
    var zygiskDeviceModel by mutableStateOf("")

    var busy by mutableStateOf(false)
        private set
    var busyLabel by mutableStateOf("")
        private set
    var errorText by mutableStateOf<String?>(null)

    private var appsSeq = 0
    private var appsJob: Job? = null
    private var eventsSeq = 0
    private var eventsJob: Job? = null
    private var zygiskJob: Job? = null

    private fun toast(message: String) {
        try {
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        } catch (t: Throwable) {
        }
    }

    fun onCoreConnected(c: ICoreManager) {
        core = c
        connected = true
        connecting = false
        bindError = null
        Log.i(TAG, "core service connected")
        scope.launch {
            try {
                val api = withContext(Dispatchers.IO) { c.getApiVersion() }
                apiVersion = api
                refreshCoreData(c)
            } catch (t: CancellationException) {
                throw t
            } catch (t: Throwable) {
                errorText = "读取核心状态失败: ${t.message ?: t}"
            }
        }
    }

    fun onCoreDisconnected(message: String? = null) {
        core = null
        connected = false
        connecting = false
        busy = false
        if (message != null) bindError = message
    }

    /** Called from ON_STOP: release core binding and drop cached data for cached-process state. */
    fun onBackground() {
        core = null
        connected = false
        connecting = true
        bindError = null
        appsSeq++
        eventsSeq++
        appsJob?.cancel()
        eventsJob?.cancel()
        zygiskJob?.cancel()
        apps = null
        appsLoading = false
        events = emptyList()
        eventsLoaded = false
        eventsLoading = false
        eventsHasMore = false
        zygiskPackages = emptyList()
        zygiskLoaded = false
        zygiskUsable = false
        status = null
        settings = null
        xmppHint = ""
        zygiskDeviceModel = ""
        errorText = null
        busy = false
        busyLabel = ""
        // Drop decoded launcher icons as well so the stopped process stays small.
        AppIconCache.clear()
        Log.i(TAG, "background: released core binding and cached data")
    }

    private suspend fun refreshCoreData(c: ICoreManager) {
        try {
            val data = withContext(Dispatchers.IO) {
                val st = JSONObject(c.getStatus())
                val api = st.optInt("apiVersion", c.getApiVersion())
                val se = if (api >= 2) {
                    try {
                        JSONObject(c.getSettings())
                    } catch (t: Throwable) {
                        JSONObject()
                    }
                } else {
                    JSONObject()
                }
                val hint = if (api >= 3) {
                    try {
                        JSONObject(c.getXmppServerHint()).optString("hint", "")
                    } catch (t: Throwable) {
                        ""
                    }
                } else {
                    ""
                }
                Triple(st, se, hint)
            }
            status = data.first
            settings = data.second
            xmppHint = data.third
            apiVersion = data.first.optInt("apiVersion", apiVersion)
            zygiskDeviceModel = if (apiVersion >= 4) {
                try {
                    withContext(Dispatchers.IO) {
                        JSONObject(c.getZygiskDeviceModel()).optString("model", "")
                    }
                } catch (t: Throwable) {
                    ""
                }
            } else {
                ""
            }
            errorText = null
        } catch (t: CancellationException) {
            throw t
        } catch (t: Throwable) {
            errorText = "读取核心状态失败: ${t.message ?: t}"
        }
    }

    fun reloadStatusSettings() {
        val c = core ?: return
        scope.launch { refreshCoreData(c) }
    }

    fun loadApps(query: String) {
        appsQuery = query
        val c = core ?: return
        if (apiVersion in 1..2) {
            errorText = "核心接口版本过旧（v$apiVersion）：应用管理需要 API v3，请更新核心模块。"
            return
        }
        if (apiVersion < 3) return
        appsJob?.cancel()
        val seq = ++appsSeq
        appsLoading = true
        appsJob = scope.launch {
            try {
                val raw = withContext(Dispatchers.IO) { c.queryApps(query) }
                val obj = try {
                    JSONObject(raw)
                } catch (t: Throwable) {
                    null
                }
                if (seq != appsSeq) return@launch
                if (obj != null && obj.optBoolean("ok", false)) {
                    apps = obj
                    errorText = null
                } else {
                    errorText = "查询应用失败: " + (obj?.optString("error") ?: raw)
                }
            } catch (t: CancellationException) {
                throw t
            } catch (t: Throwable) {
                if (seq == appsSeq) errorText = "查询应用失败: ${t.message ?: t}"
            } finally {
                if (seq == appsSeq) appsLoading = false
            }
        }
    }

    fun loadEvents(reset: Boolean, pkg: String = eventsPkg, query: String = eventsQuery) {
        eventsPkg = pkg
        eventsQuery = query
        val c = core ?: return
        if (apiVersion in 1..2) {
            errorText = "核心接口版本过旧（v$apiVersion）：记录查看需要 API v3，请更新核心模块。"
            return
        }
        if (apiVersion < 3) return
        if (eventsLoading && !reset) return
        eventsJob?.cancel()
        val seq = ++eventsSeq
        eventsLoading = true
        val lastId = if (reset) -1L else (events.lastOrNull()?.optLong("id", -1L) ?: -1L)
        val pageSize = 30
        eventsJob = scope.launch {
            try {
                val raw = withContext(Dispatchers.IO) { c.queryEvents(lastId, pageSize, pkg, query) }
                val obj = try {
                    JSONObject(raw)
                } catch (t: Throwable) {
                    null
                }
                if (seq != eventsSeq) return@launch
                if (obj != null && obj.optBoolean("ok", false)) {
                    val arr = obj.optJSONArray("events") ?: JSONArray()
                    val list = ArrayList<JSONObject>(arr.length())
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.let { list.add(it) }
                    }
                    events = if (reset) list else events + list
                    eventsHasMore = list.size >= obj.optInt("pageSize", pageSize)
                    eventsLoaded = true
                    errorText = null
                } else {
                    errorText = "查询记录失败: " + (obj?.optString("error") ?: raw)
                }
            } catch (t: CancellationException) {
                throw t
            } catch (t: Throwable) {
                if (seq == eventsSeq) errorText = "查询记录失败: ${t.message ?: t}"
            } finally {
                if (seq == eventsSeq) eventsLoading = false
            }
        }
    }

    fun loadMoreEvents() {
        val c = core ?: return
        if (!eventsHasMore || eventsLoading) return
        val lastId = events.lastOrNull()?.optLong("id", -1L) ?: -1L
        val seq = eventsSeq
        eventsLoading = true
        eventsJob = scope.launch {
            try {
                val raw = withContext(Dispatchers.IO) {
                    c.queryEvents(lastId, 30, eventsPkg, eventsQuery)
                }
                val obj = try {
                    JSONObject(raw)
                } catch (t: Throwable) {
                    null
                }
                if (seq != eventsSeq) return@launch
                if (obj != null && obj.optBoolean("ok", false)) {
                    val arr = obj.optJSONArray("events") ?: JSONArray()
                    val list = ArrayList<JSONObject>(arr.length())
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.let { list.add(it) }
                    }
                    events = events + list
                    eventsHasMore = list.size >= obj.optInt("pageSize", 30)
                } else {
                    errorText = "加载更多失败: " + (obj?.optString("error") ?: raw)
                }
            } catch (t: CancellationException) {
                throw t
            } catch (t: Throwable) {
                errorText = "加载更多失败: ${t.message ?: t}"
            } finally {
                if (seq == eventsSeq) eventsLoading = false
            }
        }
    }

    fun loadZygisk() {
        val c = core ?: return
        if (apiVersion < 2) {
            zygiskLoaded = true
            zygiskUsable = false
            return
        }
        zygiskJob?.cancel()
        zygiskJob = scope.launch {
            try {
                val raw = withContext(Dispatchers.IO) { c.listZygiskApps() }
                val obj = JSONObject(raw)
                if (obj.optBoolean("ok", false)) {
                    zygiskUsable = obj.optBoolean("usable", false)
                    val arr = obj.optJSONArray("packages") ?: JSONArray()
                    val list = ArrayList<String>(arr.length())
                    for (i in 0 until arr.length()) list.add(arr.optString(i))
                    zygiskPackages = list
                }
                zygiskLoaded = true
            } catch (t: CancellationException) {
                throw t
            } catch (t: Throwable) {
                zygiskLoaded = true
                errorText = "读取 Zygisk 列表失败: ${t.message ?: t}"
            }
        }
    }

    fun loadAppDetail(pkg: String, onLoaded: (JSONObject?) -> Unit) {
        val c = core ?: run {
            onLoaded(null)
            return
        }
        scope.launch {
            val obj = try {
                val raw = withContext(Dispatchers.IO) { c.getAppDetail(pkg) }
                val o = JSONObject(raw)
                if (o.optBoolean("ok", false)) o else {
                    errorText = "读取应用详情失败: " + o.optString("error", raw)
                    null
                }
            } catch (t: CancellationException) {
                throw t
            } catch (t: Throwable) {
                errorText = "读取应用详情失败: ${t.message ?: t}"
                null
            }
            onLoaded(obj)
        }
    }

    fun loadEventContent(eventId: Long, onLoaded: (JSONObject?) -> Unit) {
        val c = core ?: run {
            onLoaded(null)
            return
        }
        scope.launch {
            val obj = try {
                val raw = withContext(Dispatchers.IO) { c.getEventContent(eventId) }
                val o = JSONObject(raw)
                if (o.optBoolean("ok", false)) o else {
                    toast("读取事件详情失败: " + o.optString("error", raw))
                    null
                }
            } catch (t: CancellationException) {
                throw t
            } catch (t: Throwable) {
                toast("读取事件详情失败: ${t.message ?: t}")
                null
            }
            onLoaded(obj)
        }
    }

    fun runAction(
        label: String,
        block: (ICoreManager) -> String,
        onResult: ((JSONObject?) -> Unit)? = null
    ) {
        val c = core
        if (c == null) {
            toast("核心服务未连接")
            return
        }
        if (busy) return
        scope.launch {
            busy = true
            busyLabel = label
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
                val warn = obj?.optString("warning", "") ?: ""
                val msg = when {
                    ok && warn.isNotBlank() -> "$label 完成（$warn）"
                    ok -> "$label 完成"
                    err.isNotBlank() -> "$label 失败: $err"
                    else -> "$label 失败"
                }
                toast(msg)
                onResult?.invoke(obj)
                refreshCoreData(c)
                if (apps != null) loadApps(appsQuery)
                if (eventsLoaded) loadEvents(true)
                if (zygiskLoaded) loadZygisk()
            } catch (t: CancellationException) {
                throw t
            } catch (t: Throwable) {
                Log.w(TAG, "$label failed", t)
                toast("$label 失败: ${t.message ?: t}")
            } finally {
                busy = false
                busyLabel = ""
            }
        }
    }

    /**
     * Used by activity-result callbacks (e.g. SAF directory picker): returning from the
     * external picker restarts the activity and the core service may still be re-binding,
     * so wait until the connection is available before running the action.
     */
    fun waitForCoreAndRunAction(
        label: String,
        block: (ICoreManager) -> String,
        onResult: ((JSONObject?) -> Unit)? = null,
        timeoutMs: Long = 8000
    ) {
        if (core != null) {
            runAction(label, block, onResult)
            return
        }
        scope.launch {
            val deadline = System.currentTimeMillis() + timeoutMs
            while (core == null && System.currentTimeMillis() < deadline) {
                delay(120)
            }
            if (core == null) {
                toast("核心服务未连接，请重试")
                return@launch
            }
            runAction(label, block, onResult)
        }
    }
}
