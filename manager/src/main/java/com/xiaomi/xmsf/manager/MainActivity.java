package com.xiaomi.xmsf.manager;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

/**
 * External manager entry. Opens the manager's own Compose core-management panel directly
 * (StatusActivity: read-only status tab + unified management tab). The legacy three-tab UI
 * is still reachable from the panel's "旧版管理界面" entry (core MainPage, protected by the
 * signature-level MANAGER permission).
 */
public class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            startActivity(new Intent(this, StatusActivity.class));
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
