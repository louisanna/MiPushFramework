package com.xiaomi.xmsf.push.notification;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationChannelGroup;
import android.app.NotificationManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Process;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Target-package notification bridge (ported from upstream XMSF 7.4.67-C / MiPushFramework v1.1.5).
 *
 * Uses the hidden INotificationManager package-scoped APIs through reflection so that
 * channels, groups and notifications belong to the target app instead of com.xiaomi.xmsf.
 * Every operation falls back to the local NotificationManagerEx when the ROM does not allow it.
 */
public final class NotificationTargetCompat {
    private static final String TAG = "TargetNotifyCompat";
    private static final String SLICE_CLASS = "android.content.pm.ParceledListSlice";

    private static volatile Context appContext;
    private static volatile Object service;
    private static volatile boolean available;
    private static volatile long lastProbeFail;

    private NotificationTargetCompat() {
    }

    public static void init(Context context) {
        if (context == null) return;
        appContext = context.getApplicationContext();
        ensureService();
    }

    private static synchronized void ensureService() {
        if (service != null) return;
        if (appContext == null) return;
        long now = System.currentTimeMillis();
        if (lastProbeFail > 0 && now - lastProbeFail < 30000L) return;
        try {
            NotificationManager nm = (NotificationManager) appContext
                    .getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) {
                lastProbeFail = now;
                return;
            }
            Method getService = findMethod(nm.getClass(), "getService", new Class<?>[0]);
            if (getService == null) {
                lastProbeFail = now;
                Log.w(TAG, "getService() not found on " + nm.getClass().getName());
                return;
            }
            getService.setAccessible(true);
            Object svc = getService.invoke(nm);
            if (svc != null) {
                service = svc;
                available = true;
                Log.i(TAG, "target notification service ready: " + svc.getClass().getName());
            } else {
                lastProbeFail = now;
            }
        } catch (Throwable t) {
            lastProbeFail = now;
            Log.w(TAG, "target notification service unavailable: " + detail(t));
        }
    }

    public static boolean isAvailable() {
        ensureService();
        return available && service != null;
    }

    private static Method findMethod(Class<?> clazz, String name, Class<?>[] params) {
        Class<?> c = clazz;
        while (c != null) {
            try {
                Method m = c.getDeclaredMethod(name, params);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
            } catch (Throwable t) {
                Log.w(TAG, "findMethod " + name + " on " + c.getName() + " failed: " + detail(t));
            }
            c = c.getSuperclass();
        }
        // Some framework services expose methods through an implemented interface.
        try {
            Class<?>[] interfaces = clazz.getInterfaces();
            if (interfaces != null) {
                for (Class<?> iface : interfaces) {
                    Method m = findMethod(iface, name, params);
                    if (m != null) return m;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static Object invokeService(String name, Class<?>[] params, Object... args) throws Exception {
        ensureService();
        if (service == null) throw new IllegalStateException("notification service unavailable");
        Method m = findMethod(service.getClass(), name, params);
        if (m == null) throw new NoSuchMethodException(name);
        m.setAccessible(true);
        return m.invoke(service, args);
    }

    private static Object newParceledListSlice(List<?> list) throws Exception {
        Class<?> slice = Class.forName(SLICE_CLASS);
        Object obj = slice.getConstructor(List.class).newInstance(list);
        if (obj == null) throw new IllegalStateException("ParceledListSlice construction failed");
        return obj;
    }

    private static List<?> getList(Object slice) {
        if (slice == null) return Collections.emptyList();
        if (slice instanceof List) return (List<?>) slice;
        try {
            Method m = slice.getClass().getMethod("getList");
            m.setAccessible(true);
            Object list = m.invoke(slice);
            if (list instanceof List) return (List<?>) list;
        } catch (Throwable t) {
            Log.w(TAG, "getList failed: " + detail(t));
        }
        return Collections.emptyList();
    }

    private static int getPackageUid(String packageName) {
        if (appContext == null) return -1;
        try {
            return appContext.getPackageManager().getPackageUid(packageName, 0);
        } catch (Throwable t) {
            return -1;
        }
    }

    private static int currentUserId() {
        try {
            return Process.myUserHandle().hashCode();
        } catch (Throwable t) {
            return 0;
        }
    }

    public static NotificationChannelGroup getNotificationChannelGroup(String packageName, String groupId) {
        if (!isAvailable() || appContext == null) return null;
        int uid = getPackageUid(packageName);
        if (uid == -1) return null;
        try {
            return (NotificationChannelGroup) invokeService(
                    "getNotificationChannelGroupForPackage",
                    new Class<?>[]{String.class, String.class, int.class},
                    groupId, packageName, uid);
        } catch (Throwable t) {
            Log.d(TAG, "getNotificationChannelGroup(" + packageName + "," + groupId + ") failed: " + detail(t));
            return null;
        }
    }

    public static List<NotificationChannel> getNotificationChannels(String packageName) {
        if (!isAvailable() || appContext == null) return null;
        int uid = getPackageUid(packageName);
        if (uid == -1) return null;
        try {
            Object slice;
            try {
                // Delegate-aware query: allowed because this package is the target's notification delegate.
                slice = invokeService(
                        "getNotificationChannels",
                        new Class<?>[]{String.class, String.class, int.class},
                        appContext.getPackageName(), packageName, currentUserId());
            } catch (Throwable delegateError) {
                slice = invokeService(
                        "getNotificationChannelsForPackage",
                        new Class<?>[]{String.class, int.class, boolean.class},
                        packageName, uid, false);
            }
            List<?> items = getList(slice);
            List<NotificationChannel> result = new ArrayList<>();
            for (Object item : items) {
                if (item instanceof NotificationChannel) result.add((NotificationChannel) item);
            }
            return result;
        } catch (Throwable t) {
            Log.d(TAG, "getNotificationChannels(" + packageName + ") failed: " + detail(t));
            return null;
        }
    }

    public static List<NotificationChannelGroup> getNotificationChannelGroups(String packageName) {
        if (!isAvailable() || appContext == null) return null;
        int uid = getPackageUid(packageName);
        if (uid == -1) return null;
        try {
            Object slice;
            try {
                slice = invokeService(
                        "getNotificationChannelGroupsForPackage",
                        new Class<?>[]{String.class, int.class, boolean.class},
                        packageName, uid, false);
            } catch (NoSuchMethodException e) {
                slice = invokeService(
                        "getNotificationChannelGroupsForPackage",
                        new Class<?>[]{String.class, int.class},
                        packageName, uid);
            }
            List<?> items = getList(slice);
            List<NotificationChannelGroup> result = new ArrayList<>();
            for (Object item : items) {
                if (item instanceof NotificationChannelGroup) result.add((NotificationChannelGroup) item);
            }
            return result;
        } catch (Throwable t) {
            Log.d(TAG, "getNotificationChannelGroups(" + packageName + ") failed: " + detail(t));
            return null;
        }
    }

    public static NotificationChannel getNotificationChannel(String packageName, String channelId) {
        if (channelId == null) return null;
        List<NotificationChannel> list = getNotificationChannels(packageName);
        if (list != null) {
            for (NotificationChannel channel : list) {
                if (channelId.equals(channel.getId())) return channel;
            }
        }
        return null;
    }

    public static boolean createNotificationChannelGroup(String packageName, NotificationChannelGroup group) {
        if (!isAvailable() || group == null) return false;
        int uid = getPackageUid(packageName);
        if (uid == -1) return false;
        try {
            invokeService("updateNotificationChannelGroupForPackage",
                    new Class<?>[]{String.class, int.class, NotificationChannelGroup.class},
                    packageName, uid, group);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "createNotificationChannelGroup(" + packageName + "," + group.getId() + ") failed: " + detail(t));
            return false;
        }
    }

    public static boolean createNotificationChannel(String packageName, NotificationChannel channel) {
        if (!isAvailable() || channel == null) return false;
        int uid = getPackageUid(packageName);
        if (uid == -1) return false;
        try {
            Object slice = newParceledListSlice(Collections.singletonList(channel));
            invokeService("createNotificationChannelsForPackage",
                    new Class<?>[]{String.class, int.class, slice.getClass()},
                    packageName, uid, slice);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "createNotificationChannel(" + packageName + "," + channel.getId() + ") failed: " + detail(t));
            return false;
        }
    }

    /**
     * Root-delegated channel provisioning for ROMs where the framework target APIs require
     * STATUS_BAR_SERVICE (signature|recents on Android 17, so not grantable via priv-app allowlist).
     * Runs ChannelHelper via Magisk su with the target app's UID and same-package binder APIs.
     */
    public static boolean provisionTargetChannelViaRoot(String packageName,
                                                        NotificationChannelGroup group,
                                                        NotificationChannel channel) {
        if (appContext == null || channel == null) return false;
        int uid = getPackageUid(packageName);
        if (uid == -1) return false;
        try {
            String groupId = group == null ? null : group.getId();
            String groupName = group == null || group.getName() == null ? null : group.getName().toString();
            String channelId = channel.getId();
            String channelName = channel.getName() == null ? null : channel.getName().toString();
            String description = channel.getDescription() == null ? null : channel.getDescription().toString();
            String sound = channel.getSound() == null ? null : channel.getSound().toString();
            String groupAssign = group == null ? null : groupId;
            String args = "provision " + packageName + ' '
                    + b64(groupId) + ' ' + b64(groupName) + ' '
                    + b64(channelId) + ' ' + b64(channelName) + ' '
                    + b64(description) + ' ' + b64(sound) + ' ' + b64(groupAssign);
            HelperResult r = runRootHelper(uid, args);
            if (r == null) {
                Log.w(TAG, "channel helper timed out pkg=" + packageName + " id=" + channelId);
                return false;
            }
            String text = r.output.trim();
            Log.i(TAG, "channel helper pkg=" + packageName + " id=" + channelId
                    + " exit=" + r.exit + " out=" + summarize(text));
            return r.exit == 0 && text.contains("CHANNEL_HELPER_OK");
        } catch (Throwable t) {
            Log.w(TAG, "channel helper error pkg=" + packageName + " id=" + channel.getId() + ": " + detail(t));
            return false;
        }
    }

    private static List<TargetNotificationInfo> getActiveInfoViaRoot(String packageName) {
        int uid = getPackageUid(packageName);
        if (uid == -1) return null;
        try {
            HelperResult r = runRootHelper(uid, "active " + packageName);
            if (r == null || r.exit != 0) return null;
            for (String line : r.output.split("\\r?\\n")) {
                if (line.startsWith("ACTIVE_JSON:")) {
                    JSONArray arr = new JSONArray(line.substring("ACTIVE_JSON:".length()));
                    List<TargetNotificationInfo> out = new ArrayList<>();
                    for (int k = 0; k < arr.length(); k++) {
                        JSONObject o = arr.getJSONObject(k);
                        TargetNotificationInfo info = new TargetNotificationInfo();
                        info.id = o.optInt("id");
                        info.tag = o.isNull("tag") ? null : o.optString("tag", null);
                        info.packageName = o.isNull("pkg") ? packageName : o.optString("pkg", packageName);
                        info.opPkg = o.isNull("opPkg") ? null : o.optString("opPkg", null);
                        info.group = o.isNull("group") ? null : o.optString("group", null);
                        info.channelId = o.isNull("channel") ? null : o.optString("channel", null);
                        info.flags = o.optInt("flags");
                        info.postTime = o.optLong("postTime");
                        out.add(info);
                    }
                    return out;
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "active helper failed pkg=" + packageName + ": " + detail(t));
        }
        return null;
    }

    private static final class HelperResult {
        final int exit;
        final String output;

        HelperResult(int exit, String output) {
            this.exit = exit;
            this.output = output;
        }
    }

    private static HelperResult runRootHelper(int uid, String helperArgs) {
        if (appContext == null) return null;
        String apkPath = null;
        try {
            apkPath = appContext.getPackageManager()
                    .getApplicationInfo(appContext.getPackageName(), 0).sourceDir;
        } catch (Throwable t) {
            Log.w(TAG, "resolve helper apk path failed: " + detail(t));
        }
        if (apkPath == null || apkPath.isEmpty()) {
            apkPath = "/product/priv-app/MiPushFramework/MiPushFramework.apk";
        }
        try {
            String inner = "CLASSPATH=" + apkPath
                    + " app_process /system/bin com.xiaomi.xmsf.push.notification.ChannelHelper "
                    + helperArgs;
            String cmd = "su " + uid + " -c '" + inner + "'";
            final java.lang.Process process = new ProcessBuilder("su", "-c", cmd)
                    .redirectErrorStream(true).start();
            final StringBuilder output = new StringBuilder();
            final InputStream is = process.getInputStream();
            Thread reader = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        byte[] buf = new byte[256];
                        int n;
                        while ((n = is.read(buf)) >= 0) {
                            synchronized (output) {
                                output.append(new String(buf, 0, n, "UTF-8"));
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }, "xmsf-helper-reader");
            reader.setDaemon(true);
            reader.start();
            boolean finished = false;
            long deadline = System.currentTimeMillis() + 20000L;
            while (System.currentTimeMillis() < deadline) {
                try {
                    process.exitValue();
                    finished = true;
                    break;
                } catch (IllegalThreadStateException stillRunning) {
                    try {
                        Thread.sleep(50L);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
            if (!finished) {
                process.destroy();
                return null;
            }
            try {
                reader.join(1000L);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
            String text;
            synchronized (output) {
                text = output.toString();
            }
            return new HelperResult(process.exitValue(), text);
        } catch (Throwable t) {
            Log.w(TAG, "helper error uid=" + uid + ": " + detail(t));
            return null;
        }
    }

    private static String summarize(String text) {
        if (text == null) return "";
        String oneLine = text.replace('\n', ' ').replace('\r', ' ');
        return oneLine.length() > 240 ? oneLine.substring(0, 240) + "..." : oneLine;
    }

    /** Lightweight description of an active notification belonging to a target app. */
    public static final class TargetNotificationInfo {
        public int id;
        public String tag;
        public String packageName;
        public String opPkg;
        public String group;
        public String channelId;
        public int flags;
        public long postTime;

        public boolean isGroupSummary() {
            return (flags & Notification.FLAG_GROUP_SUMMARY) != 0;
        }

        static TargetNotificationInfo fromSbn(StatusBarNotification sbn) {
            TargetNotificationInfo info = new TargetNotificationInfo();
            if (sbn == null) return info;
            Notification n = sbn.getNotification();
            info.id = sbn.getId();
            info.tag = sbn.getTag();
            info.packageName = sbn.getPackageName();
            info.opPkg = sbn.getOpPkg();
            info.postTime = sbn.getPostTime();
            if (n != null) {
                info.group = n.getGroup();
                info.channelId = n.getChannelId();
                info.flags = n.flags;
            }
            return info;
        }
    }

    private static String b64(String value) {
        if (value == null) return "-";
        return android.util.Base64.encodeToString(
                value.getBytes(java.nio.charset.Charset.forName("UTF-8")),
                android.util.Base64.NO_WRAP);
    }

    /** Ensure the notification delegate for a target package is set to xmsf (root helper). */
    public static boolean ensureDelegateViaRoot(String packageName) {
        if (appContext == null || packageName == null) return false;
        int uid = getPackageUid(packageName);
        if (uid == -1) return false;
        HelperResult r = runRootHelper(uid, "delegate " + packageName);
        return r != null && r.exit == 0 && r.output.contains("DELEGATE_HELPER_OK");
    }

    public static boolean notifyTarget(String packageName, String tag, int id, Notification notification) {
        if (!isAvailable() || appContext == null || notification == null) return false;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
                notification.extras.putString("xmsf_target_package", packageName);
            }
            NotificationManager nm = (NotificationManager) appContext
                    .getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Method m = findMethod(nm.getClass(), "notifyAsPackage",
                        new Class<?>[]{String.class, String.class, int.class, Notification.class});
                if (m != null) {
                    m.setAccessible(true);
                    m.invoke(nm, packageName, tag, id, notification);
                    Log.i(TAG, "notifyAsPackage ok pkg=" + packageName + " id=" + id
                            + " channel=" + notification.getChannelId());
                    return true;
                }
            }
            Log.w(TAG, "notifyAsPackage unavailable on SDK " + Build.VERSION.SDK_INT);
        } catch (Throwable t) {
            Log.w(TAG, "notifyTarget failed pkg=" + packageName + " id=" + id + ": " + detail(t));
        }
        return false;
    }

    public static boolean cancelTarget(String packageName, String tag, int id) {
        if (!isAvailable() || appContext == null) return false;
        int userId = currentUserId();
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                invokeService("cancelNotificationWithTag",
                        new Class<?>[]{String.class, String.class, String.class, int.class, int.class},
                        packageName, appContext.getPackageName(), tag, id, userId);
            } else {
                invokeService("cancelNotificationWithTag",
                        new Class<?>[]{String.class, String.class, int.class, int.class},
                        packageName, tag, id, userId);
            }
            return true;
        } catch (Throwable t) {
            Log.d(TAG, "cancelNotificationWithTag failed pkg=" + packageName + " id=" + id + ": " + detail(t));
        }
        try {
            NotificationManager nm = (NotificationManager) appContext
                    .getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                Method m = findMethod(nm.getClass(), "cancelAsPackage",
                        new Class<?>[]{String.class, String.class, int.class});
                if (m != null) {
                    m.setAccessible(true);
                    m.invoke(nm, packageName, tag, id);
                    return true;
                }
            }
        } catch (Throwable t) {
            Log.d(TAG, "cancelAsPackage failed: " + detail(t));
        }
        return false;
    }

    @SuppressWarnings("deprecation")
    public static StatusBarNotification[] getActiveNotifications(String packageName) {
        if (MiPushNotificationListener.isConnected()) {
            StatusBarNotification[] viaListener = MiPushNotificationListener.getActiveForPackage(packageName);
            if (viaListener != null) return viaListener;
        }
        if (isAvailable() && appContext != null) {
            try {
                Object slice = invokeService("getAppActiveNotifications",
                        new Class<?>[]{String.class, int.class},
                        packageName, currentUserId());
                List<?> items = getList(slice);
                List<StatusBarNotification> list = new ArrayList<>();
                for (Object item : items) {
                    if (item instanceof StatusBarNotification) list.add((StatusBarNotification) item);
                }
                return list.toArray(new StatusBarNotification[0]);
            } catch (Throwable t) {
                Log.d(TAG, "getAppActiveNotifications failed: " + detail(t));
            }
        }
        try {
            NotificationManager nm = (NotificationManager) appContext
                    .getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return new StatusBarNotification[0];
            StatusBarNotification[] all = nm.getActiveNotifications();
            if (all == null) return new StatusBarNotification[0];
            List<StatusBarNotification> filtered = new ArrayList<>();
            for (StatusBarNotification sbn : all) {
                if (sbn == null) continue;
                if (packageName.equals(sbn.getPackageName())) {
                    filtered.add(sbn);
                    continue;
                }
                Notification n = sbn.getNotification();
                if (n != null && n.extras != null
                        && packageName.equals(n.extras.getString("target_package"))) {
                    filtered.add(sbn);
                }
            }
            return filtered.toArray(new StatusBarNotification[0]);
        } catch (Throwable t) {
            return new StatusBarNotification[0];
        }
    }

    /**
     * Active notifications of a target package as lightweight records:
     * notification listener (fast, full objects) -> direct binder -> root helper (target UID) ->
     * local manager fallback.
     */
    public static List<TargetNotificationInfo> getActiveNotificationInfos(String packageName) {
        List<TargetNotificationInfo> out = new ArrayList<>();
        if (MiPushNotificationListener.isConnected()) {
            StatusBarNotification[] viaListener = MiPushNotificationListener.getActiveForPackage(packageName);
            if (viaListener != null) {
                for (StatusBarNotification sbn : viaListener) out.add(TargetNotificationInfo.fromSbn(sbn));
                return out;
            }
        }
        StatusBarNotification[] direct = null;
        if (isAvailable() && appContext != null) {
            try {
                Object slice = invokeService("getAppActiveNotifications",
                        new Class<?>[]{String.class, int.class}, packageName, currentUserId());
                List<?> items = getList(slice);
                List<StatusBarNotification> list = new ArrayList<>();
                for (Object item : items) {
                    if (item instanceof StatusBarNotification) list.add((StatusBarNotification) item);
                }
                direct = list.toArray(new StatusBarNotification[0]);
            } catch (Throwable t) {
                Log.d(TAG, "getAppActiveNotifications(direct) failed: " + detail(t));
            }
        }
        if (direct != null) {
            for (StatusBarNotification sbn : direct) out.add(TargetNotificationInfo.fromSbn(sbn));
            return out;
        }
        List<TargetNotificationInfo> viaRoot = getActiveInfoViaRoot(packageName);
        if (viaRoot != null) return viaRoot;
        try {
            NotificationManager nm = (NotificationManager) appContext
                    .getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                StatusBarNotification[] all = nm.getActiveNotifications();
                if (all != null) {
                    for (StatusBarNotification sbn : all) {
                        if (sbn == null) continue;
                        boolean match = packageName.equals(sbn.getPackageName());
                        if (!match) {
                            Notification n = sbn.getNotification();
                            match = n != null && n.extras != null
                                    && packageName.equals(n.extras.getString("target_package"));
                        }
                        if (match) out.add(TargetNotificationInfo.fromSbn(sbn));
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static String detail(Throwable t) {
        StringBuilder b = new StringBuilder(String.valueOf(t));
        Throwable c = t == null ? null : t.getCause();
        int depth = 0;
        while (c != null && depth < 4) {
            b.append(" <- ").append(c.getClass().getName()).append(": ").append(c.getMessage());
            c = c.getCause();
            depth++;
        }
        return b.toString();
    }


}
