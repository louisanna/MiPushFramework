package com.xiaomi.xmsf.manager;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

/**
 * External manager entry. Opens the legacy full management UI hosted by the privileged core
 * (com.xiaomi.xmsf MainPage, protected by the signature-level MANAGER permission). The old
 * MainPage shows the core version/status header and links back to StatusActivity (this app)
 * for the repair/status panel.
 */
public class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            Intent intent = new Intent().setClassName("com.xiaomi.xmsf",
                    "top.trumeet.mipushframework.main.MainPage");
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Throwable t) {
            Toast.makeText(this, "无法打开管理界面，请更新核心模块: " + t, Toast.LENGTH_LONG).show();
            try {
                startActivity(new Intent(this, StatusActivity.class));
            } catch (Throwable ignored) {
            }
        }
        finish();
    }
}
