package com.xiaomi.xmsf.push.notification;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Binder;
import android.os.Build;
import android.os.Process;
import android.text.TextUtils;
import android.util.Log;

import androidx.core.app.NotificationCompat;

import com.xiaomi.xmpush.thrift.PushMetaInfo;

/**
 * Developer-only test entry: posts a notification through the real publish pipeline for an
 * arbitrary target package. Only adb shell/root (DUMP permission) can trigger it.
 *
 * adb shell am broadcast -a com.xiaomi.xmsf.action.TEST_NOTIFICATION \
 *   --es package com.xiaomi.smarthome --es title "测试一" --es text "内容" --ei id 9001
 */
public class NotificationTestReceiver extends BroadcastReceiver {
    public static final String ACTION = "com.xiaomi.xmsf.action.TEST_NOTIFICATION";
    private static final String TAG = "XmsfTestReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !ACTION.equals(intent.getAction())) return;
        // Broadcast receivers run with the app's own identity; getSentFromUid() returns the sender.
        int callingUid = Build.VERSION.SDK_INT >= 34 ? getSentFromUid() : Binder.getCallingUid();
        if (callingUid != -1 && callingUid != Process.SHELL_UID && callingUid != 0
                && context.checkCallingOrSelfPermission("android.permission.DUMP")
                != PackageManager.PERMISSION_GRANTED) {
            Log.w(TAG, "ignored broadcast from uid " + callingUid);
            return;
        }
        final String pkg = intent.getStringExtra("package");
        if (TextUtils.isEmpty(pkg)) return;
        final String title = intent.getStringExtra("title");
        final String text = intent.getStringExtra("text");
        final int id = intent.getIntExtra("id", (int) (System.currentTimeMillis() / 1000L));
        final boolean grouped = intent.getBooleanExtra("group", true);
        final Context app = context.getApplicationContext();
        final PendingResult result = goAsync();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    NotificationCompat.Builder b = new NotificationCompat.Builder(app)
                            .setContentTitle(title != null ? title : "Test")
                            .setContentText(text != null ? text : "Test notification");
                    if (grouped) b.setGroup(pkg);
                    PushMetaInfo meta = new PushMetaInfo();
                    NotificationController.publish(app, meta, id, pkg, b);
                } catch (Throwable t) {
                    Log.w(TAG, "publish failed: " + t);
                } finally {
                    result.finish();
                }
            }
        }, "xmsf-test-notify").start();
    }
}
