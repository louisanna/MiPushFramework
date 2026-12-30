package com.xiaomi.xmsf.push.notification;

import static top.trumeet.common.utils.NotificationUtils.getChannelIdByPkg;
import static top.trumeet.common.utils.NotificationUtils.getGroupIdByPkg;

import android.annotation.TargetApi;
import android.app.NotificationChannel;
import android.app.NotificationChannelGroup;
import android.app.NotificationManager;
import android.content.Context;
import android.media.AudioAttributes;
import android.net.Uri;
import android.os.Build;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import com.elvishew.xlog.XLog;
import com.nihility.Global;
import com.nihility.XMPushUtils;
import com.nihility.notification.NotificationManagerEx;
import com.xiaomi.xmpush.thrift.PushMetaInfo;

import java.util.Arrays;

import top.trumeet.common.utils.CustomConfiguration;

public class NotificationChannelManager {

    public static NotificationManagerEx getNotificationManagerEx() {
        return NotificationManagerEx.INSTANCE;
    }

    @TargetApi(26)
    private static NotificationChannelGroup createGroupWithPackage(@NonNull String packageName,
                                                                   @NonNull CharSequence appName) {
        return new NotificationChannelGroup(getGroupIdByPkg(packageName), appName);
    }

    /** Stock-compatible channel id: mipush|<targetPackage>|<sourceChannelId>. */
    public static String getStockChannelId(@NonNull PushMetaInfo metaInfo,
                                           @NonNull String packageName) {
        CustomConfiguration configuration = XMPushUtils.getConfiguration(metaInfo);
        String source = configuration.channelId(null);
        if (TextUtils.isEmpty(source)) {
            source = "default";
        }
        return "mipush|" + packageName + "|" + source;
    }

    /** Legacy xmsf-local channel id (ch_<pkg>_<source>); retained for read/migration and fallback. */
    public static String getLegacyChannelId(@NonNull PushMetaInfo metaInfo,
                                           @NonNull String packageName) {
        CustomConfiguration configuration = XMPushUtils.getConfiguration(metaInfo);
        return getChannelIdByPkg(packageName) + "_" + configuration.channelId("");
    }

    private static NotificationChannel createChannelWithPackage(@NonNull Context context,
                                                                @NonNull PushMetaInfo metaInfo,
                                                                @NonNull String packageName) {
        CustomConfiguration configuration = XMPushUtils.getConfiguration(metaInfo);
        String channelName = configuration.channelName("未分类");
        String channelDescription = configuration.channelDescription(null);
        String sound = configuration.soundUrl(null);

        NotificationChannel channel = null;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            channel = new NotificationChannel(getChannelId(metaInfo, packageName), channelName, NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription(channelDescription);
            AudioAttributes attr = new AudioAttributes.Builder()
                    .setContentType(sound != null ? AudioAttributes.CONTENT_TYPE_MUSIC : AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .build();
            if (sound != null) {
                channel.setSound(Uri.parse(sound), attr);
            } else {
                // 没有自定义铃声时给默认提示音 + 振动，否则很多 ROM 不会弹横幅
                channel.setSound(android.provider.Settings.System.DEFAULT_NOTIFICATION_URI, attr);
            }
            channel.enableVibration(true);
        }
        return channel;
    }

    public static String getChannelId(@NonNull PushMetaInfo metaInfo,
                                      @NonNull String packageName) {
        if (NotificationTargetCompat.isAvailable()) {
            return getStockChannelId(metaInfo, packageName);
        }
        // Legacy/local fallback path (ROM without framework target identity support).
        String base = getLegacyChannelId(metaInfo, packageName);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                NotificationChannel existing = getNotificationManagerEx()
                        .getNotificationChannel(packageName, base);
                if (existing != null
                        && existing.getImportance() != NotificationManager.IMPORTANCE_NONE
                        && existing.getImportance() < NotificationManager.IMPORTANCE_HIGH) {
                    return goodOrNewChannel(base);
                }
            } catch (Throwable ignored) {
            }
        }
        return base;
    }

    private static String goodOrNewChannel(String base) {
        for (String suffix : new String[]{"_hu", "_hu2", "_hu3"}) {
            try {
                NotificationChannel channel = getNotificationManagerEx()
                        .getNotificationChannel("", base + suffix);
                if (channel != null
                        && channel.getImportance() >= NotificationManager.IMPORTANCE_HIGH
                        && channel.getSound() != null) {
                    return base + suffix;
                }
            } catch (Throwable ignored) {
            }
        }
        return base + "_hu3";
    }

    @RequiresApi(api = Build.VERSION_CODES.O)
    public static boolean isNotificationChannelEnabled(@Nullable NotificationChannel channel){
        return channel != null && channel.getImportance() != NotificationManager.IMPORTANCE_NONE;
    }
    public static boolean isNotificationChannelEnabled(@NonNull String packageName, @Nullable String channelId){
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if(!TextUtils.isEmpty(channelId)) {
                NotificationChannel channel = null;
                if (NotificationTargetCompat.isAvailable()) {
                    channel = NotificationTargetCompat.getNotificationChannel(packageName, channelId);
                }
                if (channel == null) {
                    channel = NotificationManagerEx.INSTANCE.getNotificationChannel(packageName, channelId);
                }
                return isNotificationChannelEnabled(channel);
            }
            return false;
        } else {
            return NotificationManagerEx.INSTANCE.areNotificationsEnabled(packageName);
        }
    }

    public static NotificationChannel registerChannelIfNeeded(Context context, PushMetaInfo metaInfo, String packageName) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return null;
        }
        NotificationTargetCompat.init(context);
        CharSequence appName = Global.ApplicationNameCache().getAppName(context, packageName);
        if (appName == null) {
            return null;
        }
        return createNotificationChannel(context, metaInfo, packageName, appName);
    }

    private static NotificationChannel createNotificationChannel(Context context, PushMetaInfo metaInfo, String packageName, CharSequence appName) {
        NotificationChannelGroup notificationChannelGroup = createGroupWithPackage(packageName, appName);

        if (NotificationTargetCompat.isAvailable()) {
            boolean groupCreated = NotificationTargetCompat.createNotificationChannelGroup(
                    packageName, notificationChannelGroup);
            NotificationChannelGroup provisionedGroup = groupCreated
                    ? NotificationTargetCompat.getNotificationChannelGroup(packageName, notificationChannelGroup.getId())
                    : null;
            NotificationChannel channel = createChannelWithPackage(context, metaInfo, packageName);
            if (channel != null) {
                if (provisionedGroup != null) {
                    channel.setGroup(notificationChannelGroup.getId());
                } else {
                    XLog.w("NotificationChannelManager", "target group unavailable, publishing group-less pkg="
                            + packageName + " group=" + notificationChannelGroup.getId());
                }
                if (NotificationTargetCompat.createNotificationChannel(packageName, channel)) {
                    NotificationChannel verified = NotificationTargetCompat.getNotificationChannel(
                            packageName, channel.getId());
                    if (verified != null) {
                        XLog.i("NotificationChannelManager", "target channel provisioned pkg=" + packageName
                                + " id=" + channel.getId() + " group=" + (provisionedGroup != null));
                        return channel;
                    }
                    XLog.w("NotificationChannelManager", "framework channel create not verifiable pkg=" + packageName);
                }
                // ROMs where only system/SystemUI may provision target channels (e.g. Android 17
                // STATUS_BAR_SERVICE is signature|recents): use the root-delegated helper that
                // runs with the target app's UID.
                channel.setGroup(notificationChannelGroup.getId());
                if (NotificationTargetCompat.provisionTargetChannelViaRoot(
                        packageName, notificationChannelGroup, channel)) {
                    XLog.i("NotificationChannelManager", "target channel provisioned via root pkg=" + packageName
                            + " id=" + channel.getId() + " group=" + notificationChannelGroup.getId());
                    return channel;
                }
            }
            XLog.w("NotificationChannelManager", "target channel provisioning failed, falling back local pkg=" + packageName);
        }

        // Legacy/local fallback path.
        getNotificationManagerEx().createNotificationChannelGroups(
                packageName, Arrays.asList(notificationChannelGroup));

        NotificationChannel notificationChannel = createChannelWithPackage(context, metaInfo, packageName);
        if (notificationChannel != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notificationChannel.setGroup(notificationChannelGroup.getId());
        }

        getNotificationManagerEx().createNotificationChannels(
                packageName, Arrays.asList(notificationChannel));
        return notificationChannel;
    }

}
