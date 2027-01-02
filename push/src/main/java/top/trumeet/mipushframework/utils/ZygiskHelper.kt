package top.trumeet.mipushframework.utils

import android.content.Context
import com.elvishew.xlog.XLog
import com.topjohnwu.superuser.Shell

/**
 * MiPushZygisk 模块（/data/adb/mipush_zygisk）的读写封装。
 *
 * 模块只读取 SQLite 数据库 apps.db（旧 app.conf 已废弃），
 * 这里负责：读取状态/包列表、增删包。
 * 所有操作都需要 root（libsu），并且都是阻塞调用，必须放在 IO 线程。
 */
object ZygiskHelper {
    private const val TAG = "ZygiskHelper"
    const val CONFIG_DIR = "/data/adb/mipush_zygisk"

    @Volatile
    private var cache: Snapshot? = null

    data class Snapshot(
        val hasRoot: Boolean,
        val modulePresent: Boolean,
        val packages: Set<String>,
    ) {
        val usable: Boolean get() = hasRoot && modulePresent
    }

    fun hasRoot(): Boolean = try {
        Shell.isAppGrantedRoot() == true
    } catch (t: Throwable) {
        false
    }

    private fun shell(cmd: String): List<String> = try {
        val result = Shell.cmd(cmd).exec()
        if (result.isSuccess) result.out else emptyList()
    } catch (t: Throwable) {
        XLog.tag(TAG).e("shell failed: $cmd", t)
        emptyList()
    }

    fun snapshot(force: Boolean = false): Snapshot {
        cache?.let { if (!force) return it }
        val root = hasRoot()
        val present = root && shell("test -d $CONFIG_DIR && echo yes").isNotEmpty()
        val packages = LinkedHashSet<String>()
        if (present) {
            ZygiskDb.readDirect()?.let { packages.addAll(it) }
        }
        return Snapshot(root, present, packages).also { cache = it }
    }

    fun packages(context: Context): Set<String> {
        // context 目前只用于日志/缓存语义，保留参数方便以后扩展
        return snapshot().packages
    }

    fun addPackage(context: Context, pkg: String): Boolean = update(context) { packages ->
        packages.add(pkg)
        packages
    }

    fun removePackage(context: Context, pkg: String): Boolean = update(context) { packages ->
        packages.remove(pkg)
        packages
    }

    private fun update(
        context: Context,
        transform: (MutableSet<String>) -> Set<String>
    ): Boolean {
        if (!hasRoot()) return false
        val current = ZygiskDb.read(context) ?: return false
        val updated = transform(LinkedHashSet(current))
        val ok = ZygiskDb.export(context, updated)
        if (ok) cache = null
        return ok
    }

    private const val DEVICE_CONF = "/data/adb/mipush_zygisk/device.conf"
    const val DEVICE_MODEL_DEFAULT = "foldable"
    private val DEVICE_MODELS = setOf("foldable", "tablet", "phone")

    /** Reads `device=foldable|tablet|phone` from device.conf; falls back to foldable. */
    fun getDeviceModel(): String {
        if (!hasRoot()) return DEVICE_MODEL_DEFAULT
        val lines = shell("cat $DEVICE_CONF 2>/dev/null")
        for (raw in lines) {
            val line = raw.substringBefore('#').trim()
            if (line.isEmpty()) continue
            val idx = line.indexOf('=')
            if (idx <= 0) continue
            val key = line.substring(0, idx).trim()
            if (!key.equals("device", true) && !key.equals("profile", true) && !key.equals("model", true)) {
                continue
            }
            val value = line.substring(idx + 1).trim().lowercase()
            if (value in DEVICE_MODELS) return value
        }
        return DEVICE_MODEL_DEFAULT
    }

    /** Writes the selected global Zygisk device profile into device.conf via root. */
    fun setDeviceModel(model: String): Boolean {
        val value = model.trim().lowercase()
        if (value !in DEVICE_MODELS) return false
        if (!hasRoot()) return false
        if (shell("test -d $CONFIG_DIR && echo yes").isEmpty()) return false
        val result = Shell.cmd(
            "printf '%s\\n' '# MiPush Zygisk device spoof config' '# Options: foldable | tablet | phone (all HyperOS)' 'device=$value' > $DEVICE_CONF.tmp",
            "chown 0:0 $DEVICE_CONF.tmp",
            "chmod 600 $DEVICE_CONF.tmp",
            "mv -f $DEVICE_CONF.tmp $DEVICE_CONF",
            "restorecon $DEVICE_CONF 2>/dev/null || true"
        ).exec()
        return result.isSuccess
    }
}
