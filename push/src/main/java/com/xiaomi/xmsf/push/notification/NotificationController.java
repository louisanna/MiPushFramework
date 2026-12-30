package com.xiaomi.xmsf.push.notification;

import static com.xiaomi.push.service.MyMIPushNotificationHelper.getNotificationTag;
import static com.xiaomi.push.service.MyNotificationIconHelper.KiB;

import android.annotation.TargetApi;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.core.app.NotificationCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.drawable.IconCompat;

import com.elvishew.xlog.Logger;
import com.elvishew.xlog.XLog;
import com.nihility.Global;
import com.nihility.XMPushUtils;
import com.nihility.notification.NotificationManagerEx;
import com.xiaomi.push.service.MyNotificationIconHelper;
import com.xiaomi.xmpush.thrift.PushMetaInfo;
import com.xiaomi.xmpush.thrift.XmPushActionContainer;
import com.xiaomi.xmsf.R;
import com.xiaomi.xmsf.push.utils.Configurations;
import com.xiaomi.xmsf.push.utils.IconConfigurations;
import com.xiaomi.xmsf.utils.ColorUtil;

import top.trumeet.common.utils.CustomConfiguration;
import top.trumeet.common.utils.ImgUtils;
import top.trumeet.mipushframework.main.AdvancedSettingsPage;

/**
 * @author Trumeet
 * @date 2018/1/25
 */

public class NotificationController {
    private static final Logger logger = XLog.tag("NotificationController").build();

    private static final String NOTIFICATION_LARGE_ICON = "mipush_notification";
    private static final String NOTIFICATION_SMALL_ICON = "mipush_small_notification";

    public static final String CHANNEL_WARN = "warn";

    public static NotificationManagerEx getNotificationManagerEx() {
        return NotificationManagerEx.INSTANCE;
    }


    @TargetApi(Build.VERSION_CODES.N)
    private static void updateSummaryNotification(Context context, PushMetaInfo metaInfo, String packageName, String groupId) {
        if (groupId == null) {
            return;
        }
        NotificationTargetCompat.init(context);
        if (!needGroupOfNotifications(context, packageName, groupId)) {
            cancelTargetOrLocal(context, packageName, getNotificationTag(packageName), groupId.hashCode());
            return;
        }

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context,
                getExistsChannelId(context, metaInfo, packageName));
        builder.setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN);

        builder.setCategory(Notification.CATEGORY_EVENT)
                .setGroupSummary(true)
                .setGroup(groupId);
        notify(context, groupId.hashCode(), packageName, builder, metaInfo);
    }

    @RequiresApi(api = Build.VERSION_CODES.M)
    private static boolean needGroupOfNotifications(Context context, String packageName, String groupId) {
        int notificationCntInGroup = getNotificationCountOfGroup(context, packageName, groupId);
        return notificationCntInGroup > 1;
    }

    @RequiresApi(api = Build.VERSION_CODES.M)
    private static int getNotificationCountOfGroup(Context context, String packageName, String groupId) {
        NotificationTargetCompat.init(context);
        StatusBarNotification[] activeNotifications =
                NotificationTargetCompat.getActiveNotifications(packageName);
        if (activeNotifications == null) {
            activeNotifications = getNotificationManagerEx().getActiveNotifications(packageName);
        }
        int notificationCntInGroup = 0;
        if (activeNotifications != null) {
            for (StatusBarNotification statusBarNotification : activeNotifications) {
                if (statusBarNotification != null && statusBarNotification.getNotification() != null
                        && groupId.equals(statusBarNotification.getNotification().getGroup())) {
                    notificationCntInGroup++;
                }
            }
        }
        return notificationCntInGroup;
    }

    public static void publish(Context context, PushMetaInfo metaInfo, int notificationId, String packageName, NotificationCompat.Builder notificationBuilder) {
        String channelId = getExistsChannelId(context, metaInfo, packageName);
        notificationBuilder.setChannelId(channelId);

        notificationBuilder.setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN);

        //for VERSION < Oero
        notificationBuilder.setDefaults(Notification.DEFAULT_ALL);
        notificationBuilder.setPriority(Notification.PRIORITY_HIGH);

        Notification notification = notify(context, notificationId, packageName, notificationBuilder, metaInfo);

        updateSummaryNotification(context, metaInfo, packageName, notification.getGroup());
    }

    @NonNull
    public static String getExistsChannelId(Context context, PushMetaInfo metaInfo, String packageName) {
        NotificationTargetCompat.init(context);
        CustomConfiguration custom = XMPushUtils.getConfiguration(metaInfo);
        String channelId = custom.borrowChannelId(null);
        if (!TextUtils.isEmpty(channelId)) {
            NotificationChannel existing = null;
            if (NotificationTargetCompat.isAvailable()) {
                existing = NotificationTargetCompat.getNotificationChannel(packageName, channelId);
            }
            if (existing == null) {
                existing = getNotificationManagerEx().getNotificationChannel(packageName, channelId);
            }
            if (existing != null) {
                return channelId;
            }
        }
        // Provision (or reuse) the managed channel for this target package.
        NotificationChannelManager.registerChannelIfNeeded(context, metaInfo, packageName);
        return NotificationChannelManager.getChannelId(metaInfo, packageName);
    }

    private static Notification notify(
            Context context, int notificationId, String packageName,
            NotificationCompat.Builder notificationBuilder, PushMetaInfo metaInfo) {
        // Make the behavior consistent with official MIUI
        NotificationTargetCompat.init(context);
        Bundle extras = new Bundle();
        extras.putString("target_package", packageName);
        if (metaInfo != null && !TextUtils.isEmpty(metaInfo.getId())) {
            extras.putString("message_id", metaInfo.getId());
        }
        extras.putString("eventMessageType", "1");
        notificationBuilder.addExtras(extras);

        // Set small icon
        processIcon(context, packageName, notificationBuilder);

        CustomConfiguration configuration = XMPushUtils.getConfiguration(metaInfo);
        String iconUri = configuration.notificationLargeIconUri(null);
        // 按需求：不显示右侧大图标


        String subText = configuration.subText(null);
        buildExtraSubText(context, packageName, notificationBuilder, subText);

        String focusParam = configuration.focusParam(null);
        if (focusParam != null) {
            Bundle focusBundle = new Bundle();
            focusBundle.putString("miui.focus.param", focusParam);

            Bundle picsBundle = new Bundle();
            for (String key : configuration.keys()) {
                if (key.startsWith("miui.focus.pic_")) {
                    String url = configuration.get(key, null);
                    focusBundle.putString(key, url);
                    picsBundle.putParcelable(key,
                            getBitmapFromUri(context, iconUri, 200 * KiB));
                }
            }
            if (!picsBundle.isEmpty()) {
                focusBundle.putBundle("miui.focus.pics", picsBundle);
            }
            notificationBuilder.addExtras(focusBundle);
        }

        notificationBuilder.setAutoCancel(true);
        Notification notification = notificationBuilder.build();
        boolean postedAsTarget = NotificationTargetCompat.notifyTarget(
                packageName, getNotificationTag(packageName), notificationId, notification);
        if (!postedAsTarget) {
            getNotificationManagerEx().notify(
                    packageName, getNotificationTag(packageName), notificationId, notification);
            logger.w("local fallback notify pkg=" + packageName + " id=" + notificationId);
        }
        return notification;
    }

    @Nullable
    public static Bitmap getLargeIcon(Context context, PushMetaInfo metaInfo, String iconUri) {
        Bitmap largeIcon = Global.IconCache().getBitmap(context, iconUri,
                (context1, iconUri1) -> getBitmapFromUri(context1, iconUri1, 200 * KiB));
        if (largeIcon != null) {
            largeIcon = roundLargeIconIfConfigured(metaInfo, largeIcon);
        }
        return largeIcon;
    }

    public static Bitmap roundLargeIconIfConfigured(PushMetaInfo metaInfo, Bitmap largeIcon) {
        CustomConfiguration custom = XMPushUtils.getConfiguration(metaInfo);
        if (custom.roundLargeIcon(false)) {
            largeIcon = ImgUtils.trimImgToCircle(largeIcon, Color.TRANSPARENT);
        }
        return largeIcon;
    }

    @Nullable
    public static Bitmap getBitmapFromUri(Context context, String iconUri, int maxDownloadBytes) {
        Bitmap bitmap = null;
        if (iconUri != null) {
            if (iconUri.startsWith("http")) {
                MyNotificationIconHelper.GetIconResult result =
                        MyNotificationIconHelper.getIconFromUrl(context, iconUri, maxDownloadBytes);
                if (result != null) {
                    bitmap = result.bitmap;
                }
            } else {
                bitmap = MyNotificationIconHelper.getIconFromUri(context, iconUri);
            }
        }
        return bitmap;
    }

    public static void cancel(Context context, XmPushActionContainer container,
                              int notificationId, String notificationGroup, boolean clearGroup) {
        NotificationTargetCompat.init(context);
        cancelTargetOrLocal(context, container.getPackageName(),
                getNotificationTag(container), notificationId);

        if (clearGroup) {
            cancelTargetOrLocal(context, container.getPackageName(),
                    getNotificationTag(container), notificationGroup.hashCode());
            return;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (notificationGroup != null) {
                XmPushActionContainer copy = container.deepCopy();
                try {
                    Configurations.getInstance().handle(container.packageName, copy);
                } catch (Throwable e) {
                    e.printStackTrace();
                }
                updateSummaryNotification(context, copy.metaInfo, container.getPackageName(), notificationGroup);
            }
        }
    }


    private static void cancelTargetOrLocal(Context context, String packageName, String tag, int id) {
        NotificationTargetCompat.init(context);
        if (NotificationTargetCompat.isAvailable()
                && NotificationTargetCompat.cancelTarget(packageName, tag, id)) {
            return;
        }
        getNotificationManagerEx().cancel(packageName, tag, id);
    }

    /**
     * @param ctx context
     * @param pkg packageName
     * @return 0 if not processed
     */
    public static int getIconColor(final Context ctx, final String pkg) {
        return Global.IconCache().getAppColor(ctx, pkg, (ctx1, iconBitmap) -> {
            if (iconBitmap == null) {
                return Notification.COLOR_DEFAULT;
            }
            int color = ColorUtil.getIconColor(iconBitmap);
            if (color != Notification.COLOR_DEFAULT) {
                final float[] hsl = new float[3];
                ColorUtils.colorToHSL(color, hsl);
                hsl[1] = 0.94f;
                hsl[2] = Math.min(hsl[2] * 0.6f, 0.31f);
                return ColorUtils.HSLToColor(hsl);
            } else {
                return Notification.COLOR_DEFAULT;
            }
        });
    }



    private static Bitmap getApplicationIconBitmap(Context context, String packageName) {
        try {
            android.graphics.drawable.Drawable drawable =
                    context.getPackageManager().getApplicationIcon(packageName);
            int size = (int) (48 * context.getResources().getDisplayMetrics().density);
            Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            android.graphics.Canvas canvas = new android.graphics.Canvas(bitmap);
            drawable.setBounds(0, 0, size, size);
            drawable.draw(canvas);
            return bitmap;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Bitmap getMonochromeAppIcon(Context context, String packageName) {
        try {
            android.graphics.drawable.Drawable drawable =
                    context.getPackageManager().getApplicationIcon(packageName);
            android.graphics.drawable.Drawable src = drawable;
            if (drawable instanceof android.graphics.drawable.AdaptiveIconDrawable) {
                src = ((android.graphics.drawable.AdaptiveIconDrawable) drawable).getForeground();
            }
            int size = (int) (48 * context.getResources().getDisplayMetrics().density);
            Bitmap raw = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            android.graphics.Canvas canvas = new android.graphics.Canvas(raw);
            src.setBounds(0, 0, size, size);
            src.draw(canvas);

            Bitmap mono = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            boolean opaque = true;
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    int c = raw.getPixel(x, y);
                    int a = android.graphics.Color.alpha(c);
                    if (a < 250) {
                        opaque = false;
                    }
                    int lum = (android.graphics.Color.red(c) * 299
                            + android.graphics.Color.green(c) * 587
                            + android.graphics.Color.blue(c) * 114) / 1000;
                    int alpha = a < 8 ? 0 : (opaque ? (255 - lum) : a);
                    mono.setPixel(x, y, android.graphics.Color.argb(alpha, 255, 255, 255));
                }
            }
            return mono;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static void processIcon(Context context, String packageName, NotificationCompat.Builder notificationBuilder) {
        // 需求：通知小图标固定使用目标应用图标的单色版本
        Bitmap forcedIcon = getMonochromeAppIcon(context, packageName);
        if (forcedIcon != null) {
            notificationBuilder.setSmallIcon(IconCompat.createWithBitmap(forcedIcon));
            notificationBuilder.setColor(getIconColor(context, packageName));
            return;
        }
        notificationBuilder.setSmallIcon(R.drawable.ic_notifications_black_24dp);

        // refer: https://dev.mi.com/console/doc/detail?pId=2625#_5_0
        Context pkgContext = null;
        try {
            pkgContext = context.createPackageContext(packageName, Context.CONTEXT_INCLUDE_CODE | Context.CONTEXT_IGNORE_SECURITY);
        } catch (PackageManager.NameNotFoundException e) {
            return;
        }
        int largeIconId = getIconId(context, packageName, NOTIFICATION_LARGE_ICON);
        int smallIconId = getIconId(context, packageName, NOTIFICATION_SMALL_ICON);

        if (largeIconId > 0) {
            // 按需求：右侧不再显示大图标
        }

        notificationBuilder.setColor(getIconColor(context, packageName));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            IconConfigurations.IconConfig iconConfig = Global.IconConfigurations().get(packageName);
            if (iconConfig != null && iconConfig.isEnabled && iconConfig.isEnabledAll) {
                Bitmap iconBitmap = iconConfig.bitmap();
                if (iconBitmap != null) {
                    notificationBuilder.setSmallIcon(IconCompat.createWithBitmap(iconBitmap));
                    notificationBuilder.setColor(iconConfig.color());
                    return;
                }
            }

            if (smallIconId > 0) {
                notificationBuilder.setSmallIcon(IconCompat.createWithResource(pkgContext, smallIconId));
                return;
            }
            if (largeIconId > 0) {
                notificationBuilder.setSmallIcon(IconCompat.createWithResource(pkgContext, largeIconId));
                return;
            }

            Bitmap iconBitmap = iconConfig == null ? null : iconConfig.bitmap();
            if (iconBitmap != null && iconConfig.isEnabled) {
                notificationBuilder.setSmallIcon(IconCompat.createWithBitmap(iconBitmap));
                notificationBuilder.setColor(iconConfig.color());
                return;
            }

            IconCompat iconCache = Global.IconCache().getIconCache(context, packageName, (ctx, b) -> IconCompat.createWithBitmap(b));
            if (iconCache != null) {
                notificationBuilder.setSmallIcon(iconCache);
                return;
            }

            // 最后的兜底：目标应用图标转单色，作为小图标
            Bitmap monoIcon = getMonochromeAppIcon(context, packageName);
            if (monoIcon != null) {
                notificationBuilder.setSmallIcon(IconCompat.createWithBitmap(monoIcon));
            }
        }
    }

    public static void buildExtraSubText(Context context, String packageName, NotificationCompat.Builder localBuilder, CharSequence text) {
        if ("".equals(text)) {
            localBuilder.setSubText(null);
            return;
        }
        if (text == null) {
            text = Global.ApplicationNameCache().getAppName(context, packageName);
        }
        int color = localBuilder.getColor();
        if (color == Notification.COLOR_DEFAULT) {
            localBuilder.setSubText(text);
            return;
        }
        CharSequence subText = ColorUtil.createColorSubtext(text, color);
        localBuilder.setSubText(subText);
    }

    private static int getIconId(Context context, String packageName, String resourceName) {
        return context.getResources().getIdentifier(resourceName, "drawable", packageName);
    }


    public static void test(Context context, String packageName, String title, String description) {
        NotificationChannelManager.registerChannelIfNeeded(context, new PushMetaInfo(), packageName);

        int id = (int) (System.currentTimeMillis() / 1000L);

        NotificationCompat.Builder localBuilder = new NotificationCompat.Builder(context);

        NotificationCompat.BigTextStyle style = new NotificationCompat.BigTextStyle();
        style.bigText(description);
        style.setBigContentTitle(title);
        style.setSummaryText(description);
        localBuilder.setStyle(style);
        localBuilder.setWhen(System.currentTimeMillis());
        localBuilder.setShowWhen(true);

        Intent notifyIntent = new Intent(context, AdvancedSettingsPage.class);
        // Set the Activity to start in a new, empty task
        notifyIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        // Create the PendingIntent
        PendingIntent notifyPendingIntent = PendingIntent.getActivity(
                context, 0, notifyIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_IMMUTABLE
        );

        localBuilder.setContentIntent(notifyPendingIntent);

        NotificationController.publish(context, new PushMetaInfo(), id, packageName, localBuilder);
    }

}
