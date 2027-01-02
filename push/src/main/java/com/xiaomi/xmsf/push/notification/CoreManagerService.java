package com.xiaomi.xmsf.push.notification;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;

import com.nihility.utils.RegistrationHelper;
import com.nihility.Global;
import com.topjohnwu.superuser.Shell;
import com.xiaomi.xmsf.SettingUtils;
import com.xiaomi.xmsf.core.ICoreManager;
import com.xiaomi.xmsf.utils.ConfigCenter;
import com.xiaomi.xmsf.utils.LogUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.Set;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.regex.Pattern;

import top.trumeet.mipush.provider.db.EventDb;
import top.trumeet.mipush.provider.db.RegisteredApplicationDb;
import top.trumeet.mipush.provider.entities.Event;
import top.trumeet.mipush.provider.entities.RegisteredApplication;
import top.trumeet.mipushframework.utils.ZygiskHelper;

/**
 * Privileged core IPC service for the external MiPush Manager APK. Protected by the
 * signature-level permission com.xiaomi.xmsf.permission.MANAGER.
 */
public class CoreManagerService extends Service {
    private static final String TAG = "CoreManagerService";
    public static final int API_VERSION = 4;
    private static final String LISTENER_COMPONENT =
            "com.xiaomi.xmsf/com.xiaomi.xmsf.push.notification.MiPushNotificationListener";
    private static final String[] FGS_CHANNELS = {"fgs_compat", "connector_status", "status"};
    private static final Pattern PACKAGE_NAME = Pattern.compile(
            "^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$");
    private static final int LOG_TEXT_LIMIT = 60000;

    private final ICoreManager.Stub binder = new ICoreManager.Stub() {
        @Override
        public int getApiVersion() {
            return API_VERSION;
        }

        @Override
        public String getStatus() {
            return buildStatus();
        }

        @Override
        public String listApps() {
            return buildApps();
        }

        @Override
        public String listEvents() {
            return buildEvents();
        }

        @Override
        public String testNotify(String packageName, String title, String text) {
            return doTestNotify(packageName, title, text);
        }

        @Override
        public String forceRegister(String packageName) {
            return doForceRegister(packageName);
        }

        @Override
        public String setOngoingNotificationHidden(boolean hide) {
            return doSetOngoingHidden(hide);
        }

        @Override
        public String repairAll() {
            return doRepairAll();
        }

        @Override
        public String forceRegisterAll() {
            return doForceRegisterAll();
        }

        @Override
        public String listZygiskApps() {
            return doListZygiskApps();
        }

        @Override
        public String addZygiskApp(String packageName) {
            return doAddZygiskApp(packageName);
        }

        @Override
        public String removeZygiskApp(String packageName) {
            return doRemoveZygiskApp(packageName);
        }

        @Override
        public String getSettings() {
            return doGetSettings();
        }

        @Override
        public String setSetting(String key, String value) {
            return doSetSetting(key, value);
        }

        @Override
        public String setXmppServer(String server) {
            return doSetXmppServer(server);
        }

        @Override
        public String clearHistory() {
            return doClearHistory();
        }

        @Override
        public String clearLogs() {
            return doClearLogs();
        }

        @Override
        public String getLogText() {
            return doGetLogText();
        }

        @Override
        public String queryApps(String query) {
            return top.trumeet.mipushframework.main.subpage.CoreAppQuery.queryApps(CoreManagerService.this, query);
        }

        @Override
        public String getAppDetail(String packageName) {
            return top.trumeet.mipushframework.main.subpage.CoreAppQuery.getAppDetail(CoreManagerService.this, packageName);
        }

        @Override
        public String removeRegistration(String packageName) {
            return top.trumeet.mipushframework.main.subpage.CoreAppQuery.removeRegistration(CoreManagerService.this, packageName);
        }

        @Override
        public String retryForceRegister(String packageName) {
            return top.trumeet.mipushframework.main.subpage.CoreAppQuery.retryForceRegister(CoreManagerService.this, packageName);
        }

        @Override
        public String setAppNotificationOnRegister(String packageName, boolean enabled) {
            return top.trumeet.mipushframework.main.subpage.CoreAppQuery.setAppNotificationOnRegister(
                    CoreManagerService.this, packageName, enabled);
        }

        @Override
        public String queryEvents(long lastId, int size, String packageName, String query) {
            return top.trumeet.mipushframework.main.subpage.CoreEventQuery.queryEvents(
                    CoreManagerService.this, lastId, size, packageName, query);
        }

        @Override
        public String getEventContent(long eventId) {
            return top.trumeet.mipushframework.main.subpage.CoreEventQuery.getEventContent(CoreManagerService.this, eventId);
        }

        @Override
        public String getXmppServerHint() {
            return doGetXmppServerHint();
        }

        @Override
        public String getConfigurationDirectory() {
            return doGetConfigurationDirectory();
        }

        @Override
        public String setConfigurationDirectory(String uri) {
            return doSetConfigurationDirectory(uri);
        }

        @Override
        public String getCoreAbout() {
            return doGetCoreAbout();
        }

        @Override
        public String getZygiskDeviceModel() {
            return doGetZygiskDeviceModel();
        }

        @Override
        public String setZygiskDeviceModel(String model) {
            return doSetZygiskDeviceModel(model);
        }
    };

    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    private boolean hasRoot() {
        try {
            Boolean granted = Shell.isAppGrantedRoot();
            return granted != null && granted;
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean isListenerGranted() {
        try {
            String enabled = Settings.Secure.getString(getContentResolver(),
                    "enabled_notification_listeners");
            return enabled != null && enabled.contains("com.xiaomi.xmsf/com.xiaomi.xmsf.push.notification.MiPushNotificationListener");
        } catch (Throwable t) {
            return false;
        }
    }

    /** Ongoing notification is considered hidden only when every existing FGS channel is NONE. */
    private boolean areOngoingChannelsHidden() {
        try {
            return Settings.Global.getInt(getContentResolver(), "mipush_hide_ongoing", 0) == 1;
        } catch (Throwable t) {
            return false;
        }
    }

    private String getProp(String key) {
        try {
            Shell.Result r = Shell.cmd("getprop " + key).exec();
            List<String> out = r.getOut();
            return out.isEmpty() ? "" : out.get(0).trim();
        } catch (Throwable t) {
            return "";
        }
    }

    private String buildStatus() {
        JSONObject o = new JSONObject();
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            o.put("apiVersion", API_VERSION);
            o.put("corePackage", getPackageName());
            o.put("versionName", pi.versionName);
            o.put("versionCode", pi.versionCode);
            o.put("listenerGranted", isListenerGranted());
            o.put("listenerConnected", MiPushNotificationListener.isConnected());
            o.put("su", hasRoot());
            o.put("zygiskEnabledProp", getProp("mipush.zygisk.enabled"));
            boolean present = false;
            boolean usable = false;
            int zygiskCount = 0;
            try {
                ZygiskHelper.Snapshot snap = ZygiskHelper.INSTANCE.snapshot(true);
                present = snap.getModulePresent();
                usable = snap.getUsable();
                zygiskCount = snap.getPackages() == null ? 0 : snap.getPackages().size();
            } catch (Throwable t) {
                Log.w(TAG, "zygisk snapshot failed", t);
            }
            o.put("zygiskPresent", present);
            o.put("zygiskUsable", usable);
            o.put("zygiskPackageCount", zygiskCount);
            // 伪装版本（profile）从未被 Zygisk 模块实现，固定返回 null 保持旧管理器兼容。
            o.put("zygiskProfile", JSONObject.NULL);
            o.put("zygiskDeviceModel", ZygiskHelper.INSTANCE.getDeviceModel());
            o.put("ongoingHidden", areOngoingChannelsHidden());
            // 与旧「应用」页的统计口径保持一致：只统计「已安装且已注册」的应用；
            // 数据库里可能还有未注册/已卸载的展示记录，单独放入 appRecordCount。
            List<RegisteredApplication> recordList = RegisteredApplicationDb.getList(null);
            int registeredCount = 0;
            int recordCount = 0;
            if (recordList != null) {
                recordCount = recordList.size();
                for (RegisteredApplication app : recordList) {
                    if (app != null
                            && app.getRegisteredType() == RegisteredApplication.RegisteredType.Registered
                            && top.trumeet.common.utils.Utils.isAppInstalled(app.getPackageName())) {
                        registeredCount++;
                    }
                }
            }
            o.put("registeredAppCount", registeredCount);
            o.put("appRecordCount", recordCount);
        } catch (Throwable t) {
            try {
                o.put("error", t.toString());
            } catch (Throwable ignored) {
            }
        }
        return o.toString();
    }

    private String buildApps() {
        JSONArray arr = new JSONArray();
        try {
            Set<String> zygiskPackages = null;
            try {
                zygiskPackages = ZygiskHelper.INSTANCE.snapshot(false).getPackages();
            } catch (Throwable ignored) {
            }
            List<RegisteredApplication> apps = RegisteredApplicationDb.getList(null);
            if (apps != null) {
                for (RegisteredApplication app : apps) {
                    if (app == null) continue;
                    JSONObject o = new JSONObject();
                    o.put("packageName", app.getPackageName() == null ? JSONObject.NULL : app.getPackageName());
                    o.put("appName", app.getAppName() == null ? JSONObject.NULL : app.getAppName());
                    o.put("registeredType", app.getRegisteredType());
                    o.put("type", app.getType());
                    boolean inZygisk = zygiskPackages != null && app.getPackageName() != null
                            && zygiskPackages.contains(app.getPackageName());
                    o.put("zygisk", inZygisk);
                    arr.put(o);
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "listApps failed", t);
        }
        return arr.toString();
    }

    private String buildEvents() {
        JSONArray arr = new JSONArray();
        try {
            List<Event> events = EventDb.query(0, 40, null, null, null);
            if (events != null) {
                for (Event e : events) {
                    if (e == null) continue;
                    JSONObject o = new JSONObject();
                    o.put("packageName", e.getPkg() == null ? JSONObject.NULL : e.getPkg());
                    o.put("type", e.getType());
                    o.put("date", e.getDate());
                    o.put("result", e.getResult());
                    String info = e.getInfo();
                    if (info != null && info.length() > 200) info = info.substring(0, 200);
                    o.put("info", info == null ? JSONObject.NULL : info);
                    arr.put(o);
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "listEvents failed", t);
        }
        return arr.toString();
    }

    private String doTestNotify(String packageName, String title, String text) {
        try {
            NotificationController.test(this, packageName,
                    title == null ? "测试通知" : title,
                    text == null ? "来自 MiPush Manager 的测试通知" : text);
            JSONObject o = new JSONObject();
            o.put("ok", true);
            return o.toString();
        } catch (Throwable t) {
            return errorJson(t);
        }
    }

    private String doForceRegister(String packageName) {
        try {
            RegistrationHelper.tryForceRegister(packageName);
            JSONObject o = new JSONObject();
            o.put("ok", true);
            return o.toString();
        } catch (Throwable t) {
            return errorJson(t);
        }
    }

    private String doSetOngoingHidden(boolean hide) {
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                JSONObject o = new JSONObject();
                o.put("ok", false);
                o.put("error", "Android 8+ required");
                return o.toString();
            }
            // New foreground notifications pick a dedicated channel pair:
            //   <base>_visible (IMPORTANCE_MIN) vs <base>_hidden (IMPORTANCE_NONE).
            // Existing channels are never deleted (Android refuses that while an FGS uses them).
            boolean changed = Shell.cmd("settings put global mipush_hide_ongoing " + (hide ? "1" : "0"))
                    .exec().isSuccess();
            // Best effort: clear currently displayed FGS notifications so hiding is immediate
            // even before the services next restart their foreground state.
            if (hide) {
                try {
                    NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                    if (nm != null) {
                        for (int id : new int[]{1, 2, 3}) {
                            try {
                                nm.cancel(id);
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
            JSONObject o = new JSONObject();
            o.put("ok", changed);
            o.put("hidden", hide);
            o.put("note", "foreground notification channel switches on next service start");
            return o.toString();
        } catch (Throwable t) {
            return errorJson(t);
        }
    }

    private String doRepairAll() {
        JSONObject result = new JSONObject();
        JSONArray steps = new JSONArray();
        try {
            if (!hasRoot()) {
                JSONObject o = new JSONObject();
                o.put("ok", false);
                o.put("error", "root unavailable");
                return o.toString();
            }
            String[] cmds = {
                    "cmd notification allow_listener " + LISTENER_COMPONENT,
                    "cmd appops set com.xiaomi.xmsf GET_USAGE_STATS allow",
                    "cmd appops set com.xiaomi.xmsf SYSTEM_ALERT_WINDOW allow",
                    "cmd deviceidle whitelist +com.xiaomi.xmsf",
                    "pm grant com.xiaomi.xmsf android.permission.POST_NOTIFICATIONS"
            };
            boolean allOk = true;
            for (String cmd : cmds) {
                boolean ok = false;
                try {
                    ok = Shell.cmd(cmd).exec().isSuccess();
                } catch (Throwable t) {
                    Log.w(TAG, "repair cmd failed: " + cmd, t);
                }
                if (!ok) allOk = false;
                steps.put(cmd + " => " + ok);
            }
            int uid = getApplicationInfo().uid;
            boolean policyOk = false;
            try {
                String sql = "INSERT OR REPLACE INTO policies (uid, policy, until, logging, notification) VALUES ("
                        + uid + ", 2, 0, 1, 1);";
                Shell.Result r = Shell.cmd("magisk --sqlite \"" + sql + "\"").exec();
                policyOk = r.isSuccess();
            } catch (Throwable t) {
                Log.w(TAG, "policy update failed", t);
            }
            steps.put("magisk policy uid=" + uid + " => " + policyOk);
            if (!policyOk) allOk = false;
            int delegates = 0;
            try {
                List<RegisteredApplication> apps = RegisteredApplicationDb.getList(null);
                if (apps != null) {
                    for (RegisteredApplication app : apps) {
                        String pkg = app == null ? null : app.getPackageName();
                        if (pkg == null || pkg.equals(getPackageName())) continue;
                        try {
                            if (NotificationTargetCompat.ensureDelegateViaRoot(pkg)) delegates++;
                        } catch (Throwable ignored) {
                        }
                    }
                }
            } catch (Throwable t) {
                Log.w(TAG, "delegate repair failed", t);
            }
            steps.put("delegate repaired/apps=" + delegates);
            result.put("ok", allOk);
            result.put("uid", uid);
            result.put("delegates", delegates);
            result.put("steps", steps);
        } catch (Throwable t) {
            try {
                result.put("ok", false);
                result.put("error", t.toString());
                result.put("steps", steps);
            } catch (Throwable ignored) {
            }
        }
        return result.toString();
    }

    private static String errorJson(Throwable t) {
        try {
            JSONObject o = new JSONObject();
            o.put("ok", false);
            o.put("error", String.valueOf(t));
            return o.toString();
        } catch (Throwable ignored) {
            return "{\"ok\":false}";
        }
    }

    // ---------------- API v2 implementations ----------------

    private String doForceRegisterAll() {
        try {
            SettingUtils.tryForceRegisterAllApplications();
            JSONObject o = new JSONObject();
            o.put("ok", true);
            return o.toString();
        } catch (Throwable t) {
            return errorJson(t);
        }
    }

    private String doListZygiskApps() {
        try {
            ZygiskHelper.Snapshot snap = ZygiskHelper.INSTANCE.snapshot(true);
            JSONObject o = new JSONObject();
            o.put("ok", true);
            o.put("usable", snap.getUsable());
            o.put("modulePresent", snap.getModulePresent());
            JSONArray arr = new JSONArray();
            Set<String> packages = snap.getPackages();
            if (packages != null) {
                List<String> sorted = new ArrayList<>(packages);
                Collections.sort(sorted);
                for (String p : sorted) arr.put(p);
            }
            o.put("packages", arr);
            return o.toString();
        } catch (Throwable t) {
            return errorJson(t);
        }
    }

    private String doAddZygiskApp(String packageName) {
        try {
            if (packageName == null || !PACKAGE_NAME.matcher(packageName.trim()).matches()) {
                JSONObject o = new JSONObject();
                o.put("ok", false);
                o.put("error", "invalid package name");
                return o.toString();
            }
            String pkg = packageName.trim();
            boolean ok = ZygiskHelper.INSTANCE.addPackage(this, pkg);
            JSONObject o = new JSONObject();
            o.put("ok", ok);
            o.put("packageName", pkg);
            if (!ok) o.put("error", "write failed (root unavailable or module missing)");
            return o.toString();
        } catch (Throwable t) {
            return errorJson(t);
        }
    }

    private String doRemoveZygiskApp(String packageName) {
        try {
            if (packageName == null || !PACKAGE_NAME.matcher(packageName.trim()).matches()) {
                JSONObject o = new JSONObject();
                o.put("ok", false);
                o.put("error", "invalid package name");
                return o.toString();
            }
            String pkg = packageName.trim();
            boolean ok = ZygiskHelper.INSTANCE.removePackage(this, pkg);
            JSONObject o = new JSONObject();
            o.put("ok", ok);
            o.put("packageName", pkg);
            if (!ok) o.put("error", "write failed (root unavailable or module missing)");
            return o.toString();
        } catch (Throwable t) {
            return errorJson(t);
        }
    }

    private String doGetSettings() {
        try {
            SharedPreferences prefs = ConfigCenter.getSharedPreferences(this);
            JSONObject o = new JSONObject();
            o.put("ok", true);
            o.put("DropMessagesForUninstalledPackages",
                    prefs.getBoolean("DropMessagesForUninstalledPackages", true));
            o.put("PullUpFrameworkOnPush",
                    prefs.getBoolean("PullUpFrameworkOnPush", false));
            o.put("LogLevel", prefs.getString("LogLevel", "0"));
            o.put("NotificationOnRegister",
                    prefs.getBoolean("NotificationOnRegister", false));
            o.put("ShowConfigurationListOnLoaded",
                    prefs.getBoolean("ShowConfigurationListOnLoaded", false));
            o.put("DebugMode", prefs.getBoolean("DebugMode", false));
            o.put("ShowAllEvents", prefs.getBoolean("ShowAllEvents", false));
            o.put("AccessMode", prefs.getString("AccessMode", "0"));
            String host = SettingUtils.getXMPPServer(this);
            o.put("XmppServer", host == null ? "" : host);
            Uri dir = SettingUtils.getConfigurationDirectory(this);
            o.put("ConfigurationDirectory", dir == null ? "" : dir.toString());
            return o.toString();
        } catch (Throwable t) {
            return errorJson(t);
        }
    }

    private String doSetSetting(String key, String value) {
        try {
            if (key == null) {
                JSONObject o = new JSONObject();
                o.put("ok", false);
                o.put("error", "key is null");
                return o.toString();
            }
            String k = key.trim();
            String v = value == null ? "" : value.trim();
            SharedPreferences.Editor editor = ConfigCenter.getSharedPreferences(this).edit();
            switch (k) {
                case "DropMessagesForUninstalledPackages":
                case "PullUpFrameworkOnPush":
                case "NotificationOnRegister":
                case "ShowConfigurationListOnLoaded":
                case "DebugMode":
                case "ShowAllEvents":
                    if (!"true".equalsIgnoreCase(v) && !"false".equalsIgnoreCase(v)) {
                        JSONObject o = new JSONObject();
                        o.put("ok", false);
                        o.put("error", "boolean value required");
                        return o.toString();
                    }
                    editor.putBoolean(k, Boolean.parseBoolean(v));
                    break;
                case "LogLevel":
                    if (!v.matches("[0-5]")) {
                        JSONObject o = new JSONObject();
                        o.put("ok", false);
                        o.put("error", "LogLevel must be 0..5");
                        return o.toString();
                    }
                    editor.putString(k, v);
                    break;
                case "AccessMode":
                    if (!"0".equals(v) && !"1".equals(v)) {
                        JSONObject o = new JSONObject();
                        o.put("ok", false);
                        o.put("error", "AccessMode must be 0 or 1");
                        return o.toString();
                    }
                    editor.putString(k, v);
                    break;
                default:
                    JSONObject o = new JSONObject();
                    o.put("ok", false);
                    o.put("error", "setting not allowed: " + k);
                    return o.toString();
            }
            boolean ok = editor.commit();
            JSONObject o = new JSONObject();
            o.put("ok", ok);
            o.put("key", k);
            o.put("value", v);
            return o.toString();
        } catch (Throwable t) {
            return errorJson(t);
        }
    }

    private String doSetXmppServer(String server) {
        try {
            String host = server == null ? "" : server.trim();
            SettingUtils.setXMPPServer(this, host);
            SettingUtils.sendXMPPReconnectRequest(this);
            JSONObject o = new JSONObject();
            o.put("ok", true);
            o.put("XmppServer", host);
            return o.toString();
        } catch (Throwable t) {
            return errorJson(t);
        }
    }

    private String doClearHistory() {
        try {
            EventDb.deleteHistory();
            JSONObject o = new JSONObject();
            o.put("ok", true);
            return o.toString();
        } catch (Throwable t) {
            return errorJson(t);
        }
    }

    private String doClearLogs() {
        try {
            int deleted = 0;
            File dir = new File(LogUtils.getLogFolder(this));
            if (dir.isDirectory()) {
                File[] files = dir.listFiles();
                if (files != null) {
                    for (File f : files) {
                        if (f.isFile() && f.delete()) deleted++;
                    }
                }
            }
            JSONObject o = new JSONObject();
            o.put("ok", true);
            o.put("deleted", deleted);
            return o.toString();
        } catch (Throwable t) {
            return errorJson(t);
        }
    }

    private String doGetLogText() {
        try {
            StringBuilder sb = new StringBuilder();
            File dir = new File(LogUtils.getLogFolder(this));
            if (dir.isDirectory()) {
                File[] files = dir.listFiles();
                if (files != null) {
                    List<File> list = new ArrayList<>();
                    for (File f : files) {
                        if (f.isFile()) list.add(f);
                    }
                    Collections.sort(list, new Comparator<File>() {
                        @Override
                        public int compare(File a, File b) {
                            return Long.compare(a.lastModified(), b.lastModified());
                        }
                    });
                    for (File f : list) {
                        if (sb.length() >= LOG_TEXT_LIMIT) break;
                        try (BufferedReader reader = new BufferedReader(new FileReader(f))) {
                            String line;
                            while ((line = reader.readLine()) != null) {
                                sb.append(line).append('\n');
                                if (sb.length() >= LOG_TEXT_LIMIT * 2) break;
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
            String text = sb.toString();
            if (text.length() > LOG_TEXT_LIMIT) {
                text = text.substring(text.length() - LOG_TEXT_LIMIT);
            }
            JSONObject o = new JSONObject();
            o.put("ok", true);
            o.put("text", text);
            return o.toString();
        } catch (Throwable t) {
            return errorJson(t);
        }
    }

    // ---------------- API v3 implementations ----------------

    private String doGetXmppServerHint() {
        try {
            JSONObject o = new JSONObject();
            o.put("ok", true);
            o.put("hint", SettingUtils.getXMPPServerHint());
            return o.toString();
        } catch (Throwable t) {
            return errorJson(t);
        }
    }

    private String doGetConfigurationDirectory() {
        try {
            Uri dir = SettingUtils.getConfigurationDirectory(this);
            JSONObject o = new JSONObject();
            o.put("ok", true);
            o.put("uri", dir == null ? "" : dir.toString());
            return o.toString();
        } catch (Throwable t) {
            return errorJson(t);
        }
    }

    private String doSetConfigurationDirectory(String uriString) {
        JSONObject o = new JSONObject();
        try {
            if (uriString == null || uriString.trim().isEmpty()) {
                boolean ok = ConfigCenter.getSharedPreferences(this).edit()
                        .remove("ConfigurationDirectory").commit();
                o.put("ok", ok);
                o.put("uri", "");
                return o.toString();
            }
            Uri uri = Uri.parse(uriString.trim());
            boolean ok;
            String warning = null;
            try {
                SettingUtils.setConfigurationDirectory(this, uri);
                ok = true;
            } catch (Throwable t) {
                // SAF persistable permission belongs to the manager UID; keep the preference
                // and try to reload anyway (the core may still be able to read via other means).
                warning = "核心进程无法持久化该目录授权（管理器与核心 UID 不同），已保存路径并尝试重新加载：" + t;
                ok = ConfigCenter.getSharedPreferences(this).edit()
                        .putString("ConfigurationDirectory", uri.toString()).commit();
                try {
                    Global.ConfigCenter().loadConfigurations(this);
                } catch (Throwable t2) {
                    warning = warning + "；重新加载失败：" + t2;
                }
            }
            o.put("ok", ok);
            o.put("uri", uri.toString());
            if (warning != null) o.put("warning", warning);
            return o.toString();
        } catch (Throwable t) {
            return errorJson(t);
        }
    }

    private String doGetCoreAbout() {
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            JSONObject o = new JSONObject();
            o.put("ok", true);
            o.put("versionName", pi.versionName);
            o.put("versionCode", pi.versionCode);
            o.put("apiVersion", API_VERSION);
            o.put("flavor", com.xiaomi.xmsf.Config.FLAVOR);
            o.put("buildType", com.xiaomi.xmsf.Config.BUILD_TYPE);
            return o.toString();
        } catch (Throwable t) {
            return errorJson(t);
        }
    }

    private String doGetZygiskDeviceModel() {
        try {
            JSONObject o = new JSONObject();
            o.put("ok", true);
            o.put("model", ZygiskHelper.INSTANCE.getDeviceModel());
            return o.toString();
        } catch (Throwable t) {
            return errorJson(t);
        }
    }

    private String doSetZygiskDeviceModel(String model) {
        try {
            String value = model == null ? "" : model.trim().toLowerCase(java.util.Locale.ROOT);
            boolean ok = ZygiskHelper.INSTANCE.setDeviceModel(value);
            JSONObject o = new JSONObject();
            o.put("ok", ok);
            if (ok) {
                o.put("model", value);
            } else {
                o.put("error", "invalid model or root/Zygisk module unavailable");
            }
            return o.toString();
        } catch (Throwable t) {
            return errorJson(t);
        }
    }
}
