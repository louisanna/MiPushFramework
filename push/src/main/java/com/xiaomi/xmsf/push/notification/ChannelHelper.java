package com.xiaomi.xmsf.push.notification;

import android.app.NotificationChannel;
import android.app.NotificationChannelGroup;
import android.app.NotificationManager;
import android.media.AudioAttributes;
import android.net.Uri;
import android.provider.Settings;
import android.util.Base64;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Collections;

/**
 * Root-delegated channel provisioning helper.
 *
 * <p>Started through Magisk su with the target app's UID so that the framework's
 * same-package channel APIs accept the call. On Android 17 STATUS_BAR_SERVICE is
 * signature|recents (not privileged), so a priv-app allowlist cannot grant it; this helper
 * creates the stock channel/group under the target app identity instead.</p>
 *
 * <p>Arguments (all strings after the package are base64 or "-" for null):
 * packageName groupId groupName channelId channelName description sound groupAssign.</p>
 */
public final class ChannelHelper {
    private ChannelHelper() {
    }

    public static void main(String[] args) {
        try {
            run(args);
            System.out.println("CHANNEL_HELPER_OK");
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

    private static void run(String[] args) throws Exception {
        if (args.length < 8) {
            throw new IllegalArgumentException("expected 8 arguments, got " + args.length);
        }
        String pkg = args[0];
        String groupId = dec(args[1]);
        String groupName = dec(args[2]);
        String channelId = dec(args[3]);
        String channelName = dec(args[4]);
        String description = dec(args[5]);
        String sound = dec(args[6]);
        String groupAssign = dec(args[7]);
        if (channelId == null || channelName == null) {
            throw new IllegalArgumentException("channel id/name required");
        }

        try {
            Class<?> vmClass = Class.forName("dalvik.system.VMRuntime");
            Method getRuntime = vmClass.getDeclaredMethod("getRuntime");
            Object vm = getRuntime.invoke(null);
            Method ex = vmClass.getDeclaredMethod("setHiddenApiExemptions", String[].class);
            ex.invoke(vm, (Object) new String[]{"L"});
        } catch (Throwable ignored) {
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
        if (sound != null && !"-".equals(sound)) {
            ch.setSound(Uri.parse(sound), attr);
        } else {
            ch.setSound(Settings.System.DEFAULT_NOTIFICATION_URI, attr);
        }
        ch.enableVibration(true);
        if (groupAssign != null) ch.setGroup(groupAssign);

        Class<?> sliceClass = Class.forName("android.content.pm.ParceledListSlice");
        Constructor<?> sliceCtor = sliceClass.getConstructor(java.util.List.class);

        Object service;
        try {
            Method getService = NotificationManager.class.getDeclaredMethod("getService");
            getService.setAccessible(true);
            service = getService.invoke(null);
        } catch (Throwable t) {
            Class<?> sm = Class.forName("android.os.ServiceManager");
            Method getService = sm.getDeclaredMethod("getService", String.class);
            Object binder = getService.invoke(null, "notification");
            Class<?> stub = Class.forName("android.app.INotificationManager$Stub");
            Method asInterface = stub.getDeclaredMethod("asInterface", Class.forName("android.os.IBinder"));
            service = asInterface.invoke(null, binder);
        }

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
        System.out.println("CHANNEL_HELPER channel=" + channelId + " pkg=" + pkg + " uid=" + android.os.Process.myUid());
    }
}
