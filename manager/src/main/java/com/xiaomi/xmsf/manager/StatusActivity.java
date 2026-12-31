package com.xiaomi.xmsf.manager;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.util.TypedValue;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.xiaomi.xmsf.core.ICoreManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.DateFormat;
import java.util.Date;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * External MiPush Manager (com.xiaomi.xmsf.manager). The privileged core stays in the
 * Magisk module as com.xiaomi.xmsf; this APK is independently installable/upgradable and
 * talks to it over the signature-protected ICoreManager AIDL interface.
 */
public class StatusActivity extends Activity {
    private static final String TAG = "MiPushManager";
    private static final String CORE_PKG = "com.xiaomi.xmsf";
    private static final String CORE_SERVICE = "com.xiaomi.xmsf.push.notification.CoreManagerService";

    private ICoreManager core;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private TextView statusView;
    private TextView appsTitle;
    private LinearLayout appsBox;
    private TextView eventsTitle;
    private LinearLayout eventsBox;
    private Button btnRefresh;
    private Button btnRepair;
    private Button btnHide;
    private Button btnTest;
    private Button btnListener;
    private boolean ongoingHidden;

    private final ServiceConnection conn = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            core = ICoreManager.Stub.asInterface(service);
            Log.i(TAG, "core service connected");
            refresh();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            core = null;
            main.post(new Runnable() {
                @Override
                public void run() {
                    statusView.setText("核心服务已断开，请确认 Magisk 模块 mipushframework_ours 已启用并更新。");
                }
            });
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("MiPush Manager");

        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);

        TextView title = new TextView(this);
        title.setText("MiPush Manager");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        root.addView(title);

        statusView = new TextView(this);
        statusView.setText("正在连接核心服务…");
        statusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        statusView.setPadding(0, dp(8), 0, dp(8));
        root.addView(statusView);

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        btnRefresh = makeButton("刷新");
        btnRepair = makeButton("一键修复");
        row1.addView(btnRefresh);
        row1.addView(btnRepair);
        root.addView(row1);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        btnHide = makeButton("隐藏常驻通知");
        btnTest = makeButton("测试米家通知");
        row2.addView(btnHide);
        row2.addView(btnTest);
        root.addView(row2);

        btnListener = makeButton("打开通知使用权设置");
        root.addView(btnListener);

        appsTitle = new TextView(this);
        appsTitle.setText("已注册应用");
        appsTitle.setPadding(0, dp(12), 0, dp(4));
        root.addView(appsTitle);

        appsBox = new LinearLayout(this);
        appsBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(appsBox);

        eventsTitle = new TextView(this);
        eventsTitle.setText("最近事件");
        eventsTitle.setPadding(0, dp(12), 0, dp(4));
        root.addView(eventsTitle);

        eventsBox = new LinearLayout(this);
        eventsBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(eventsBox);

        setContentView(scroll);
        wireButtons();

        Intent intent = new Intent().setClassName(CORE_PKG, CORE_SERVICE);
        boolean ok;
        try {
            ok = bindService(intent, conn, Context.BIND_AUTO_CREATE);
        } catch (Throwable t) {
            ok = false;
            Log.w(TAG, "bindService threw", t);
        }
        if (!ok) {
            statusView.setText("无法绑定核心服务。请确认 Magisk 模块 mipushframework_ours 已启用且核心为 1003003113 或更高版本。");
        }
    }

    private Button makeButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        return b;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void toast(final String text) {
        main.post(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(StatusActivity.this, text, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void wireButtons() {
        btnRefresh.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                refresh();
            }
        });
        btnRepair.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final ICoreManager c = core;
                if (c == null) {
                    toast("核心服务未连接");
                    return;
                }
                toast("正在修复权限与授权…");
                io.execute(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            String r = c.repairAll();
                            Log.i(TAG, "repairAll: " + r);
                            toast("修复完成: " + r);
                        } catch (Throwable t) {
                            toast("修复失败: " + t);
                        }
                        refresh();
                    }
                });
            }
        });
        btnHide.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final ICoreManager c = core;
                if (c == null) {
                    toast("核心服务未连接");
                    return;
                }
                final boolean target = !ongoingHidden;
                io.execute(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            String r = c.setOngoingNotificationHidden(target);
                            Log.i(TAG, "setOngoingNotificationHidden(" + target + "): " + r);
                            toast(r);
                        } catch (Throwable t) {
                            toast("操作失败: " + t);
                        }
                        refresh();
                    }
                });
            }
        });
        btnTest.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final ICoreManager c = core;
                if (c == null) {
                    toast("核心服务未连接");
                    return;
                }
                io.execute(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            String r = c.testNotify("com.xiaomi.smarthome", "测试通知", "来自 MiPush Manager 的测试通知");
                            Log.i(TAG, "testNotify: " + r);
                            toast("测试通知: " + r);
                        } catch (Throwable t) {
                            toast("测试失败: " + t);
                        }
                    }
                });
            }
        });
        btnListener.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                } catch (Throwable t) {
                    toast("无法打开设置: " + t);
                }
            }
        });
    }

    private void refresh() {
        final ICoreManager c = core;
        if (c == null) {
            statusView.setText("核心服务未连接。");
            return;
        }
        io.execute(new Runnable() {
            @Override
            public void run() {
                String st = null, apps = null, events = null;
                try {
                    st = c.getStatus();
                    apps = c.listApps();
                    events = c.listEvents();
                } catch (Throwable t) {
                    Log.w(TAG, "refresh failed", t);
                    final String msg = "读取核心状态失败: " + t;
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            statusView.setText(msg);
                        }
                    });
                    return;
                }
                final String fst = st, fapps = apps, fevents = events;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        render(fst, fapps, fevents);
                    }
                });
            }
        });
    }

    private void render(String statusJson, String appsJson, String eventsJson) {
        try {
            JSONObject s = new JSONObject(statusJson);
            ongoingHidden = s.optBoolean("ongoingHidden", false);
            StringBuilder b = new StringBuilder();
            b.append("核心版本: ").append(s.optString("versionName")).append(" (").append(s.optInt("versionCode")).append(")\n");
            b.append("API 版本: ").append(s.optInt("apiVersion")).append("\n");
            b.append("通知使用权: ").append(s.optBoolean("listenerGranted") ? "已授予" : "未授予")
                    .append("；监听服务: ").append(s.optBoolean("listenerConnected") ? "已连接" : "未连接").append("\n");
            b.append("Root: ").append(s.optBoolean("su") ? "可用" : "不可用").append("\n");
            b.append("Zygisk 模块: ").append(s.optBoolean("zygiskPresent") ? "已检测到" : "未检测到")
                    .append("；属性: ").append(s.optString("zygiskEnabledProp"))
                    .append("；伪装应用: ").append(s.optInt("zygiskPackageCount"))
                    .append("；profile: ").append(s.optString("zygiskProfile", "-")).append("\n");
            b.append("常驻通知: ").append(ongoingHidden ? "已隐藏" : "显示中").append("\n");
            b.append("已注册应用: ").append(s.optInt("registeredAppCount"));
            if (s.has("error")) b.append("\n错误: ").append(s.optString("error"));
            statusView.setText(b.toString());
            btnHide.setText(ongoingHidden ? "显示常驻通知" : "隐藏常驻通知");

            appsBox.removeAllViews();
            JSONArray apps = new JSONArray(appsJson);
            appsTitle.setText("已注册应用 (" + apps.length() + ")");
            for (int i = 0; i < apps.length(); i++) {
                final JSONObject a = apps.getJSONObject(i);
                final String pkg = a.optString("packageName", "");
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                TextView tv = new TextView(this);
                tv.setText(a.optString("appName", pkg) + "\n" + pkg
                        + (a.optBoolean("zygisk") ? "  [Zygisk]" : ""));
                tv.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                row.addView(tv);
                Button btn = makeButton("强制注册");
                btn.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        final ICoreManager c = core;
                        if (c == null) {
                            toast("核心服务未连接");
                            return;
                        }
                        io.execute(new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    String r = c.forceRegister(pkg);
                                    Log.i(TAG, "forceRegister(" + pkg + "): " + r);
                                    toast("强制注册 " + pkg + ": " + r);
                                } catch (Throwable t) {
                                    toast("强制注册失败: " + t);
                                }
                            }
                        });
                    }
                });
                row.addView(btn);
                appsBox.addView(row);
            }

            eventsBox.removeAllViews();
            JSONArray evs = new JSONArray(eventsJson);
            eventsTitle.setText("最近事件 (" + evs.length() + ")");
            DateFormat df = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT);
            int limit = Math.min(evs.length(), 15);
            for (int i = 0; i < limit; i++) {
                JSONObject e = evs.getJSONObject(i);
                TextView tv = new TextView(this);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                String time;
                try {
                    time = df.format(new Date(e.optLong("date")));
                } catch (Throwable t) {
                    time = "?";
                }
                tv.setText(time + "  " + e.optString("packageName") + "  type=" + e.optInt("type")
                        + " result=" + e.optInt("result") + "\n" + e.optString("info"));
                eventsBox.addView(tv);
            }
        } catch (Throwable t) {
            statusView.setText("解析状态失败: " + t + "\n" + statusJson);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try {
            if (core != null) unbindService(conn);
        } catch (Throwable ignored) {
        }
        io.shutdownNow();
    }
}
