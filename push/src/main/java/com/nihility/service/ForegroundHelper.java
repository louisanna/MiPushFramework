package com.nihility.service;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.os.Build;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import androidx.core.app.NotificationChannelCompat;
import androidx.core.app.NotificationChannelGroupCompat;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.app.ServiceCompat;

import com.xiaomi.xmsf.R;

import java.util.HashSet;
import java.util.Set;

public class ForegroundHelper {
    public static final String CHANNEL_STATUS = "status";
    public static final int NOTIFICATION_ALIVE_ID = 1;
    private static final String TAG = "ForegroundHelper";
    private final Service service;

    public ForegroundHelper(Service service) {
        this.service = service;
    }

    public void startForeground() {
        createNotificationGroupForPushStatus();
        try {
            showForegroundNotificationToKeepAlive();
        } catch (Throwable ignored) {
            // Android 14+ 某些 FGS 类型/配额耗尽时启动会失败，不能让它拖垮服务创建
        }
        // 旧的 StartForegroundService（推送服务保活）偏好已废弃：前台服务只需满足
        // 系统最短前台时间，30 秒后移除通知（立即 stop 会触发 Stop FGS timeout）。
        // 隐藏/显示常驻通知由 mipush_hide_ongoing 的通道策略控制。
        new android.os.Handler(android.os.Looper.getMainLooper())
                .postDelayed(this::stopForegroundNotification, 30_000);
    }

    public void stopForegroundNotification() {
        ServiceCompat.stopForeground(service, ServiceCompat.STOP_FOREGROUND_REMOVE);
    }

    void showForegroundNotificationToKeepAlive() {
        //if (ConfigCenter.getInstance().foregroundNotification || Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        {
            String channelId = CHANNEL_STATUS;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                boolean hide = Settings.Global.getInt(service.getContentResolver(),
                        "mipush_hide_ongoing", 0) == 1;
                channelId = hide ? CHANNEL_STATUS + "_hidden" : CHANNEL_STATUS + "_visible";
                NotificationManagerCompat manager = NotificationManagerCompat.from(service.getApplicationContext());
                NotificationChannelCompat.Builder channel = new NotificationChannelCompat.Builder(
                        channelId, hide ? NotificationManager.IMPORTANCE_NONE : NotificationManager.IMPORTANCE_MIN)
                        .setName(service.getString(R.string.notification_category_alive)).setGroup("status_group");
                manager.createNotificationChannel(channel.build());
            }
            Notification notification = new NotificationCompat.Builder(service,
                    channelId)
                    .setContentTitle(service.getString(R.string.notification_alive))
                    .setSmallIcon(R.drawable.ic_notifications_black_24dp)
                    .setPriority(NotificationCompat.PRIORITY_MIN)
                    .setOngoing(true)
                    .setShowWhen(true)
                    .build();

            service.startForeground(NOTIFICATION_ALIVE_ID, notification);
        }
    }

    void createNotificationGroupForPushStatus() {
        NotificationManagerCompat manager = NotificationManagerCompat.from(service.getApplicationContext());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            String groupId = "status_group";
            NotificationChannelGroupCompat.Builder group =
                    new NotificationChannelGroupCompat.Builder(groupId)
                            .setName(CHANNEL_STATUS);
            manager.createNotificationChannelGroup(group.build());
        }
    }

    /**
     * Removes legacy push-status channels that are no longer used after the visible/hidden
     * dual-channel scheme, plus orphaned temporary channels (status1..status16) created by
     * BackgroundActivityStartEnabler. Channels that currently carry an active notification
     * are skipped.
     */
    public static void cleanupLegacyChannels(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        try {
            NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) {
                Log.w(TAG, "cleanupLegacyChannels: NotificationManager is null");
                return;
            }
            Set<String> activeChannels = new HashSet<>();
            try {
                StatusBarNotification[] active = nm.getActiveNotifications();
                if (active != null) {
                    for (StatusBarNotification sbn : active) {
                        Notification n = sbn == null ? null : sbn.getNotification();
                        if (n != null && n.getChannelId() != null) activeChannels.add(n.getChannelId());
                    }
                }
            } catch (Throwable t) {
                Log.w(TAG, "cleanupLegacyChannels: getActiveNotifications failed", t);
            }
            int deleted = 0;
            int failed = 0;
            for (String legacy : new String[]{"status", "fgs_compat", "connector_status"}) {
                if (!activeChannels.contains(legacy)) {
                    try {
                        nm.deleteNotificationChannel(legacy);
                        deleted++;
                    } catch (Throwable t) {
                        failed++;
                        Log.w(TAG, "delete legacy channel " + legacy + " failed", t);
                    }
                }
            }
            for (int i = 1; i <= 16; i++) {
                String temp = CHANNEL_STATUS + i;
                if (!activeChannels.contains(temp)) {
                    try {
                        nm.deleteNotificationChannel(temp);
                        deleted++;
                    } catch (Throwable t) {
                        failed++;
                        Log.w(TAG, "delete temp channel " + temp + " failed", t);
                    }
                }
            }
            Log.i(TAG, "cleanupLegacyChannels: deleteRequests=" + deleted + " failed=" + failed
                    + " active=" + activeChannels);
            final Context appContext = context.getApplicationContext();
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                try {
                    NotificationManager n2 = (NotificationManager) appContext.getSystemService(Context.NOTIFICATION_SERVICE);
                    if (n2 == null) return;
                    StringBuilder sb = new StringBuilder("cleanup verify:");
                    for (String id : new String[]{"status", "status1", "fgs_compat", "connector_status"}) {
                        sb.append(' ').append(id).append('=').append(n2.getNotificationChannel(id) != null);
                    }
                    Log.i(TAG, sb.toString());
                } catch (Throwable t) {
                    Log.w(TAG, "cleanup verify failed", t);
                }
            }, 2500);
        } catch (Throwable t) {
            Log.w(TAG, "cleanupLegacyChannels failed", t);
        }
    }
}
