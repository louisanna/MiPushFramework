package com.xiaomi.xmsf.push.notification;

import android.app.Notification;
import android.os.Build;
import android.service.notification.NotificationListenerService;
import android.service.notification.NotificationListenerService.RankingMap;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;

/**
 * Notification access listener used for active-notification counting (group summaries),
 * conversation history seeding, and reacting to user dismissals of target notifications.
 *
 * <p>Grant notification access with:
 * {@code cmd notification allow_listener com.xiaomi.xmsf/com.xiaomi.xmsf.push.notification.MiPushNotificationListener}
 * via adb shell/root. Without the grant, helpers fall back to the target-UID root helper.</p>
 */
public class MiPushNotificationListener extends NotificationListenerService {
    private static final String TAG = "XmsfNotifyListener";
    private static volatile MiPushNotificationListener instance;

    @Override
    public void onListenerConnected() {
        instance = this;
        Log.i(TAG, "notification listener connected pkg=" + getPackageName());
    }

    @Override
    public void onListenerDisconnected() {
        if (instance == this) instance = null;
        Log.i(TAG, "notification listener disconnected");
    }

    public static boolean isConnected() {
        return instance != null;
    }

    /**
     * @return active notifications owned by {@code packageName}, or null when the listener
     * is not connected/accessible so callers can try another source.
     */
    public static StatusBarNotification[] getActiveForPackage(String packageName) {
        MiPushNotificationListener svc = instance;
        if (svc == null || packageName == null) return null;
        try {
            StatusBarNotification[] all = svc.getActiveNotifications();
            if (all == null) return new StatusBarNotification[0];
            List<StatusBarNotification> out = new ArrayList<>();
            for (StatusBarNotification sbn : all) {
                if (sbn != null && packageName.equals(sbn.getPackageName())) out.add(sbn);
            }
            return out.toArray(new StatusBarNotification[0]);
        } catch (Throwable t) {
            Log.w(TAG, "getActiveForPackage failed pkg=" + packageName + ": " + t);
            return null;
        }
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn, RankingMap rankingMap) {
        handleRemoved(sbn);
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn, RankingMap rankingMap, int removalReason) {
        handleRemoved(sbn);
    }

    private void handleRemoved(StatusBarNotification sbn) {
        try {
            if (sbn == null) return;
            Notification n = sbn.getNotification();
            if (n == null) return;
            String pkg = sbn.getPackageName();
            if (pkg == null || pkg.equals(getPackageName())) return;
            // Only our mipush-posted target notifications.
            String tag = sbn.getTag();
            if (tag == null || !tag.startsWith("mipush_")) return;
            String target = n.extras != null ? n.extras.getString("target_package") : null;
            if (!pkg.equals(target)) return;
            if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
            String group = n.getGroup();
            if (group == null) return;
            Log.i(TAG, "target child removed pkg=" + pkg + " id=" + sbn.getId() + " group=" + group);
            NotificationController.onTargetNotificationRemoved(this, pkg, group, n.getChannelId(), sbn.getId());
        } catch (Throwable t) {
            Log.w(TAG, "handleRemoved failed: " + t);
        }
    }
}
