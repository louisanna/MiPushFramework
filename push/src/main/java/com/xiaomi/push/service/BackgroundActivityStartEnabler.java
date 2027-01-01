package com.xiaomi.push.service;

import static android.app.Notification.GROUP_ALERT_SUMMARY;
import static android.app.NotificationManager.IMPORTANCE_LOW;
import static com.nihility.service.ForegroundHelper.CHANNEL_STATUS;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.os.Handler;
import android.os.Parcel;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import com.xiaomi.xmsf.R;

import java.util.Objects;

@RequiresApi(29/* Q */)
public class BackgroundActivityStartEnabler {

    public static @Nullable PendingIntent clonePendingIntentForBackgroundActivityStart(final PendingIntent pi) {
        final Notification whitelistedN = sWhitelistedNotification;
        if (whitelistedN == null) return null;
        whitelistedN.contentIntent = pi;
        final Parcel parcel = Parcel.obtain();
        try {
            whitelistedN.writeToParcel(parcel, 0);
            parcel.setDataPosition(0);
            final Notification n = Notification.CREATOR.createFromParcel(parcel);
            final PendingIntent whitelisted = n.contentIntent;
            n.contentIntent = null;
            return whitelisted;
        } finally {
            parcel.recycle();
            whitelistedN.contentIntent = null;
        }
    }

    public static void initialize(final Context context) {
        final NotificationManager nm = Objects.requireNonNull(context.getSystemService(NotificationManager.class));
        String channelId = tryGetValidPushStatusChannelId(context, nm);
        if (channelId == null) return;
        notifyPushStatusInitializing(context, channelId, nm);
        scheduleCapture(nm, 5);
    }

    private static void notifyPushStatusInitializing(Context context, String channelId, NotificationManager nm) {
        final Notification n = new Notification.Builder(context, channelId).setTimeoutAfter(5_000)  // Must be long enough for all retries.
                .setContentTitle("Initializing...").setOngoing(true)        // To avoid being cancelled before capture
                .setGroup(TAG).setGroupAlertBehavior(GROUP_ALERT_SUMMARY)   // Effectively mute this notification
                .setSmallIcon(android.R.drawable.stat_notify_sync_noanim).build();
        nm.notify(TAG, 0, n);
    }

    private static @Nullable String tryGetValidPushStatusChannelId(Context context, NotificationManager nm) {
        // Never touch the base "status" channel here; only temporary channels status1..status16.
        String channelId = CHANNEL_STATUS + "1";
        for (int channelPostfix = 1; ; ) {
            @Nullable NotificationChannel channel = nm.getNotificationChannel(channelId);
            if (channel == null) {
                channel = new NotificationChannel(channelId, context.getString(R.string.notification_category_alive), IMPORTANCE_LOW);
                nm.createNotificationChannel(channel);
                break;
            } else {
                if (channel.getImportance() > NotificationManager.IMPORTANCE_NONE) break;
                if (channelPostfix == 16) {
                    Log.e(TAG, "Failed to obtain available notification channel.");
                    return null;
                }
                channelId = CHANNEL_STATUS + (++channelPostfix);   // If channel is disabled, try another temporary channel ID.
            }
        }
        return channelId;
    }

    private static void scheduleCapture(final NotificationManager nm, final int retries) {
        new Handler().postDelayed(() -> {
            final StatusBarNotification[] ns = nm.getActiveNotifications();
            findPushStatusInitializingNotification(nm, ns);
            if (pushStatusInitializingNotificationExists()) {
                deleteTemporaryChannel(nm);
            } else if (retries == 0) {
                Log.e(TAG, "Failed to capture active notification.");
                nm.cancel(TAG, 0);      // In case it's there but unable to be captured.
                deleteAllTemporaryChannels(nm);
            } else {
                Log.i(TAG, "Wait to capture active notification.");
                scheduleCapture(nm, retries - 1);
            }
        }, 500);
    }

    private static void deleteTemporaryChannel(NotificationManager nm) {
        final String channelId = sWhitelistedNotification.getChannelId();
        if (!CHANNEL_STATUS.equals(channelId))
            nm.deleteNotificationChannel(channelId);        // Delete channel if it is temporary
    }

    private static void deleteAllTemporaryChannels(NotificationManager nm) {
        for (int i = 1; i <= 16; i++) {
            try {
                nm.deleteNotificationChannel(CHANNEL_STATUS + i);
            } catch (Throwable ignored) {
            }
        }
    }

    private static boolean pushStatusInitializingNotificationExists() {
        return sWhitelistedNotification != null;
    }

    private static void findPushStatusInitializingNotification(NotificationManager nm, StatusBarNotification[] ns) {
        for (final StatusBarNotification n : ns)
            if (n.getId() == 0 && TAG.equals(n.getTag())) {
                sWhitelistedNotification = n.getNotification(); // Borrow mWhitelistToken from our foreground notification.
                nm.cancel(TAG, 0);
                break;
            }
    }

    private static @Nullable Notification sWhitelistedNotification;

    private static final String TAG = "MPF.BAFE";
}
