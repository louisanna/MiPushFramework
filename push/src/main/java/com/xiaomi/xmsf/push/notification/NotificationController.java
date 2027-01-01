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

import java.util.List;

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

    /** Android 16+ SystemUI has its own notification auto-grouping. Keeping the legacy
     * explicit group + custom summary on top of it causes the header to show the app name
     * twice ("App · App · time"). Let the platform own grouping there; older releases keep
     * the explicit stock-style group and summary lifecycle. */
    public static boolean useSystemAutoGroup() {
        return Build.VERSION.SDK_INT >= 36;
    }


    @TargetApi(Build.VERSION_CODES.N)
    private static void updateSummaryNotification(Context context, PushMetaInfo metaInfo, String packageName,
                                                  String groupId, int includeIfMissing, int excludeId) {
        if (groupId == null) {
            return;
        }
        NotificationTargetCompat.init(context);
        int count = getNotificationCountOfGroup(context, packageName, groupId, includeIfMissing, excludeId);
        logger.i("summary check pkg=" + packageName + " group=" + groupId + " count=" + count
                + " listener=" + MiPushNotificationListener.isConnected()
                + " include=" + includeIfMissing + " exclude=" + excludeId);
        if (count <= 1) {
            cancelTargetOrLocal(context, packageName, getNotificationTag(packageName), groupId.hashCode());
            return;
        }
        String channelId = getExistsChannelId(context, metaInfo == null ? new PushMetaInfo() : metaInfo, packageName);
        postSummary(context, packageName, groupId, channelId, metaInfo, count);
    }

    /**
     * Called by the notification listener when a target child notification is removed (user
     * dismissed it or the target app cancelled it): keep the summary only while at least two
     * child notifications remain in the group.
     */
    public static void onTargetNotificationRemoved(Context context, String packageName,
                                                   String groupId, String channelId, int removedId) {
        if (groupId == null) return;
        NotificationTargetCompat.init(context);
        // The listener snapshot may still contain the removed notification briefly.
        int count = getNotificationCountOfGroup(context, packageName, groupId, -1, removedId);
        logger.i("target notification removed pkg=" + packageName + " group=" + groupId
                + " removedId=" + removedId + " remaining=" + count);
        if (count > 1) {
            postSummary(context, packageName, groupId, channelId, null, count);
        } else {
            cancelTargetOrLocal(context, packageName, getNotificationTag(packageName), groupId.hashCode());
        }
    }

    private static void postSummary(Context context, String packageName, String groupId,
                                    @Nullable String channelId, @Nullable PushMetaInfo metaInfo, int count) {
        String effectiveChannel = channelId;
        if (TextUtils.isEmpty(effectiveChannel)) {
            effectiveChannel = getExistsChannelId(context,
                    metaInfo == null ? new PushMetaInfo() : metaInfo, packageName);
        }
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, effectiveChannel);
        builder.setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN);
        builder.setCategory(Notification.CATEGORY_EVENT)
                .setGroupSummary(true)
                .setGroup(groupId);
        if (count > 0) {
            // Give the summary a real title so the SystemUI group header shows
            // "App · N notifications · time" instead of falling back to the app/group name twice.
            builder.setContentTitle(context.getString(R.string.notification_summary_title, count));
        }
        logger.i("post summary pkg=" + packageName + " group=" + groupId
                + " id=" + groupId.hashCode() + " channel=" + effectiveChannel + " count=" + count);
        notify(context, groupId.hashCode(), packageName, builder, metaInfo);
    }

    @RequiresApi(api = Build.VERSION_CODES.M)
    private static boolean needGroupOfNotifications(Context context, String packageName, String groupId) {
        int notificationCntInGroup = getNotificationCountOfGroup(context, packageName, groupId);
        return notificationCntInGroup > 1;
    }

    @RequiresApi(api = Build.VERSION_CODES.M)
    private static int getNotificationCountOfGroup(Context context, String packageName, String groupId) {
        return getNotificationCountOfGroup(context, packageName, groupId, -1, -1);
    }

    /**
     * Counts non-summary children in the group. Active listener/binder snapshots can lag a few
     * milliseconds behind a just-posted or just-removed notification, so the caller can pass
     * includeIfMissing (the id just posted) and excludeId (the id just cancelled/removed).
     */
    @RequiresApi(api = Build.VERSION_CODES.M)
    private static int getNotificationCountOfGroup(Context context, String packageName, String groupId,
                                                   int includeIfMissing, int excludeId) {
        NotificationTargetCompat.init(context);
        List<NotificationTargetCompat.TargetNotificationInfo> active =
                NotificationTargetCompat.getActiveNotificationInfos(packageName);
        int count = 0;
        boolean includeSeen = false;
        if (active != null) {
            for (NotificationTargetCompat.TargetNotificationInfo info : active) {
                if (info == null) continue;
                // Never count the group summary itself, otherwise the summary would linger
                // after children drop to one notification.
                if (info.isGroupSummary()) continue;
                if (excludeId >= 0 && info.id == excludeId) continue;
                if (groupId.equals(info.group)) {
                    count++;
                    if (info.id == includeIfMissing) includeSeen = true;
                }
            }
        }
        if (includeIfMissing >= 0 && !includeSeen) count++;
        return count;
    }

    public static void publish(Context context, PushMetaInfo metaInfo, int notificationId, String packageName, NotificationCompat.Builder notificationBuilder) {
        String channelId = getExistsChannelId(context, metaInfo, packageName);
        notificationBuilder.setChannelId(channelId);

        notificationBuilder.setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN);

        //for VERSION < Oero
        notificationBuilder.setDefaults(Notification.DEFAULT_ALL);
        notificationBuilder.setPriority(Notification.PRIORITY_HIGH);

        Notification notification = notify(context, notificationId, packageName, notificationBuilder, metaInfo);

        if (!useSystemAutoGroup()) {
            updateSummaryNotification(context, metaInfo, packageName, notification.getGroup(), notificationId, -1);
        }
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
        // Reuse an existing managed target channel (delegate-aware query) so the root helper is
        // only spawned when a channel actually needs provisioning.
        String managedId = NotificationChannelManager.getChannelId(metaInfo, packageName);
        if (NotificationTargetCompat.isAvailable()
                && NotificationTargetCompat.getNotificationChannel(packageName, managedId) != null) {
            return managedId;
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

        CustomConfiguration configuration = metaInfo == null ? null : XMPushUtils.getConfiguration(metaInfo);
        if (configuration != null) {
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
        }
        attachTargetIdentityExtras(context, packageName, notificationBuilder);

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
            if (notificationGroup != null) {
                cancelTargetOrLocal(context, container.getPackageName(),
                        getNotificationTag(container), notificationGroup.hashCode());
            }
            return;
        }

        if (!useSystemAutoGroup() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (notificationGroup != null) {
                XmPushActionContainer copy = container.deepCopy();
                try {
                    Configurations.getInstance().handle(container.packageName, copy);
                } catch (Throwable e) {
                    e.printStackTrace();
                }
                updateSummaryNotification(context, copy.metaInfo, container.getPackageName(), notificationGroup,
                        -1, notificationId);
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

    private static void attachTargetIdentityExtras(Context context, String packageName, NotificationCompat.Builder builder) {
        try {
            Bundle extras = new Bundle();
            Bitmap appIcon = getApplicationIconBitmap(context, packageName);
            if (appIcon != null) {
                extras.putParcelable("miui.appIcon", android.graphics.drawable.Icon.createWithBitmap(appIcon));
            }
            extras.putString("miui.opPkg", context.getPackageName());
            if (Build.VERSION.SDK_INT >= 36 && !useSystemAutoGroup()) {
                extras.putBoolean("miui_skipForceGroup", true);
            }
            builder.addExtras(extras);
        } catch (Throwable t) {
            logger.w("attach target identity extras failed: " + t);
        }
    }

    public static void processIcon(Context context, String packageName, NotificationCompat.Builder notificationBuilder) {
        int appColor = getIconColor(context, packageName);
        notificationBuilder.setSmallIcon(R.drawable.ic_notifications_black_24dp);
        notificationBuilder.setColor(appColor);

        IconConfigurations.IconConfig iconConfig = null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            iconConfig = Global.IconConfigurations().get(packageName);
            // Explicit per-app overrides win over everything (existing fork setting).
            if (iconConfig != null && iconConfig.isEnabled && iconConfig.isEnabledAll) {
                Bitmap configured = iconConfig.bitmap();
                if (configured != null) {
                    notificationBuilder.setSmallIcon(IconCompat.createWithBitmap(configured));
                    notificationBuilder.setColor(iconConfig.color());
                    return;
                }
            }
        }

        // Target app specific MiPush icon resources (stock MiPush semantics).
        Context pkgContext = null;
        try {
            pkgContext = context.createPackageContext(packageName, Context.CONTEXT_IGNORE_SECURITY);
        } catch (PackageManager.NameNotFoundException ignored) {
        }
        int smallIconId = getIconId(context, packageName, NOTIFICATION_SMALL_ICON);
        int largeIconId = getIconId(context, packageName, NOTIFICATION_LARGE_ICON);
        if (pkgContext != null && smallIconId > 0) {
            notificationBuilder.setSmallIcon(IconCompat.createWithResource(pkgContext, smallIconId));
            return;
        }
        if (pkgContext != null && largeIconId > 0) {
            notificationBuilder.setSmallIcon(IconCompat.createWithResource(pkgContext, largeIconId));
            return;
        }

        if (iconConfig != null && iconConfig.isEnabled) {
            Bitmap iconBitmap = iconConfig.bitmap();
            if (iconBitmap != null) {
                notificationBuilder.setSmallIcon(IconCompat.createWithBitmap(iconBitmap));
                notificationBuilder.setColor(iconConfig.color());
                return;
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            IconCompat iconCache = Global.IconCache().getIconCache(context, packageName, (ctx, b) -> IconCompat.createWithBitmap(b));
            if (iconCache != null) {
                notificationBuilder.setSmallIcon(iconCache);
                return;
            }
        }

        // Fallback: target app icon. No longer forced to monochrome before app resources /
        // configured icons / cache have been consulted.
        Bitmap rawIcon = getApplicationIconBitmap(context, packageName);
        if (rawIcon != null) {
            notificationBuilder.setSmallIcon(IconCompat.createWithBitmap(rawIcon));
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

        // The core no longer ships any UI. Tapping the test notification opens the
        // standalone manager (the only UI); skip the content intent when it is absent.
        Intent notifyIntent = context.getPackageManager()
                .getLaunchIntentForPackage("com.xiaomi.xmsf.manager");
        if (notifyIntent != null) {
            notifyIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent notifyPendingIntent = PendingIntent.getActivity(
                    context, 0, notifyIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
            );
            localBuilder.setContentIntent(notifyPendingIntent);
        }

        NotificationController.publish(context, new PushMetaInfo(), id, packageName, localBuilder);
    }

}
