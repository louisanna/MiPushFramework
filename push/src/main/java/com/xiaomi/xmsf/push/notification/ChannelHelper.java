package com.xiaomi.xmsf.push.notification;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationChannelGroup;
import android.app.NotificationManager;
import android.media.AudioAttributes;
import android.net.Uri;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;

/**
 * Root-delegated notification helper.
 *
 * <p>Started through Magisk su with a target app's UID so that framework APIs that require the
 * caller to be the same package (channel creation, active notification query, notification
 * delegate) accept the call. On Android 17 STATUS_BAR_SERVICE is signature|recents (not
 * privileged), so a priv-app allowlist cannot grant it; this helper performs the operations
 * under the target app identity instead.</p>
 *
 * <p>Actions:
 * <ul>
 *   <li>provision pkg groupId groupName channelId channelName description sound groupAssign
 *       (all strings base64 or "-" for null)</li>
 *   <li>active pkg</li>
 *   <li>delegate pkg</li>
 * </ul></p>
 */
public final class ChannelHelper {
    private static final String XMSF_PACKAGE = "com.xiaomi.xmsf";
    private static final String OK_MARK = "CHANNEL_HELPER_OK";

    private ChannelHelper() {
    }

    public static void main(String[] args) {
        try {
            run(args);
        } catch (Throwable t) {
            Throwable c = t;
            if (c instanceof java.lang.reflect.InvocationTargetException && c.getCause() != null) {
                c = c.getCause();
            }
            System.err.println("CHANNEL_HELPER_FAILED: " + c);
            c.printStackTrace();
            System.exit(1);
        }
    }

    private static String dec(String s) {
        if (s == null || "-".equals(s)) return null;
        return new String(Base64.decode(s, Base64.DEFAULT), StandardCharsets.UTF_8);
    }

    private static void exemptHiddenApi() {
        try {
            Class<?> vmClass = Class.forName("dalvik.system.VMRuntime");
            Method getRuntime = vmClass.getDeclaredMethod("getRuntime");
            Object vm = getRuntime.invoke(null);
            Method ex = vmClass.getDeclaredMethod("setHiddenApiExemptions", String[].class);
            ex.invoke(vm, (Object) new String[]{"L"});
        } catch (Throwable ignored) {
        }
    }

    private static Object notificationService() throws Exception {
        try {
            Method getService = NotificationManager.class.getDeclaredMethod("getService");
            getService.setAccessible(true);
            return getService.invoke(null);
        } catch (Throwable t) {
            Class<?> sm = Class.forName("android.os.ServiceManager");
            Method getService = sm.getDeclaredMethod("getService", String.class);
            Object binder = getService.invoke(null, "notification");
            Class<?> stub = Class.forName("android.app.INotificationManager$Stub");
            Method asInterface = stub.getDeclaredMethod("asInterface", Class.forName("android.os.IBinder"));
            return asInterface.invoke(null, binder);
        }
    }

    private static void setNotificationDelegate(Object service, String pkg) throws Exception {
        Method m = service.getClass().getMethod("setNotificationDelegate", String.class, String.class);
        m.setAccessible(true);
        m.invoke(service, pkg, XMSF_PACKAGE);
    }

    private static void run(String[] args) throws Exception {
        if (args.length < 1) {
            throw new IllegalArgumentException("expected an action");
        }
        exemptHiddenApi();
        Object service = notificationService();
        String action = args[0];
        if ("provision".equals(action)) {
            provision(service, args);
        } else if ("active".equals(action)) {
            active(service, args);
        } else if ("delegate".equals(action)) {
            if (args.length < 2) throw new IllegalArgumentException("delegate needs package");
            setNotificationDelegate(service, args[1]);
            System.out.println("DELEGATE_HELPER_OK pkg=" + args[1]);
        } else {
            throw new IllegalArgumentException("unknown action " + action);
        }
    }

    private static void provision(Object service, String[] args) throws Exception {
        if (args.length < 9) {
            throw new IllegalArgumentException("provision expects 9 arguments, got " + args.length);
        }
        String pkg = args[1];
        String groupId = dec(args[2]);
        String groupName = dec(args[3]);
        String channelId = dec(args[4]);
        String channelName = dec(args[5]);
        String description = dec(args[6]);
        String sound = dec(args[7]);
        String groupAssign = dec(args[8]);
        if (channelId == null || channelName == null) {
            throw new IllegalArgumentException("channel id/name required");
        }

        // Every provisioning run (re)establishes the notification delegate for the target app,
        // so clearing/reinstalling the target app or changing xmsf's UID self-heals here.
        try {
            setNotificationDelegate(service, pkg);
            System.out.println("delegate ok pkg=" + pkg);
        } catch (Throwable t) {
            System.err.println("delegate warning: " + t);
        }

        NotificationChannelGroup group = null;
        if (groupId != null) {
            group = new NotificationChannelGroup(groupId, groupName != null ? groupName : groupId);
        }
        NotificationChannel ch = new NotificationChannel(channelId, channelName, NotificationManager.IMPORTANCE_HIGH);
        if (description != null) ch.setDescription(description);
        String defaultUri = Settings.System.DEFAULT_NOTIFICATION_URI.toString();
        boolean customSound = sound != null && !defaultUri.equals(sound);
        AudioAttributes attr = new AudioAttributes.Builder()
                .setContentType(customSound ? AudioAttributes.CONTENT_TYPE_MUSIC : AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .build();
        if (sound != null) {
            ch.setSound(Uri.parse(sound), attr);
        } else {
            ch.setSound(Settings.System.DEFAULT_NOTIFICATION_URI, attr);
        }
        ch.enableVibration(true);
        if (groupAssign != null) ch.setGroup(groupAssign);

        Class<?> sliceClass = Class.forName("android.content.pm.ParceledListSlice");
        Constructor<?> sliceCtor = sliceClass.getConstructor(java.util.List.class);

        if (group != null) {
            Object groupSlice = sliceCtor.newInstance(Collections.singletonList(group));
            Method m = service.getClass().getMethod("createNotificationChannelGroups", String.class, sliceClass);
            m.setAccessible(true);
            m.invoke(service, pkg, groupSlice);
        }
        Object channelSlice = sliceCtor.newInstance(Collections.singletonList(ch));
        Method m2 = service.getClass().getMethod("createNotificationChannels", String.class, sliceClass);
        m2.setAccessible(true);
        m2.invoke(service, pkg, channelSlice);
        System.out.println(OK_MARK + " channel=" + channelId + " pkg=" + pkg + " uid=" + android.os.Process.myUid());
    }

    private static void active(Object service, String[] args) throws Exception {
        if (args.length < 2) throw new IllegalArgumentException("active needs package");
        String pkg = args[1];
        int uid = android.os.Process.myUid();
        int userId = uid / 100000;
        Method m = service.getClass().getMethod("getAppActiveNotifications", String.class, int.class);
        m.setAccessible(true);
        Object slice = m.invoke(service, pkg, userId);
        JSONArray arr = new JSONArray();
        if (slice != null) {
            Method getList = slice.getClass().getMethod("getList");
            getList.setAccessible(true);
            Object listObj = getList.invoke(slice);
            if (listObj instanceof List) {
                for (Object item : (List<?>) listObj) {
                    if (!(item instanceof StatusBarNotification)) continue;
                    StatusBarNotification sbn = (StatusBarNotification) item;
                    Notification n = sbn.getNotification();
                    JSONObject o = new JSONObject();
                    o.put("id", sbn.getId());
                    o.put("tag", sbn.getTag() == null ? JSONObject.NULL : sbn.getTag());
                    o.put("pkg", sbn.getPackageName() == null ? JSONObject.NULL : sbn.getPackageName());
                    o.put("opPkg", sbn.getOpPkg() == null ? JSONObject.NULL : sbn.getOpPkg());
                    o.put("group", (n != null && n.getGroup() != null) ? n.getGroup() : JSONObject.NULL);
                    o.put("channel", (n != null && n.getChannelId() != null) ? n.getChannelId() : JSONObject.NULL);
                    o.put("flags", n != null ? n.flags : 0);
                    o.put("postTime", sbn.getPostTime());
                    arr.put(o);
                }
            }
        }
        System.out.println("ACTIVE_JSON:" + arr.toString());
    }
}
