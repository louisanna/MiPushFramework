package com.xiaomi.xmsf.core;

/**
 * Signature-protected IPC surface of the privileged core (com.xiaomi.xmsf) used by the
 * external MiPush Manager application (com.xiaomi.xmsf.manager). All complex payloads are
 * JSON strings to keep the AIDL surface small and backwards compatible.
 */
interface ICoreManager {
    int getApiVersion();
    String getStatus();
    String listApps();
    String listEvents();
    String testNotify(String packageName, String title, String text);
    String forceRegister(String packageName);
    String setOngoingNotificationHidden(boolean hide);
    String repairAll();
}
