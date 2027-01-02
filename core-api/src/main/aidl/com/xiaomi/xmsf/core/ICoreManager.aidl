package com.xiaomi.xmsf.core;

/**
 * Signature-protected IPC surface of the privileged core (com.xiaomi.xmsf) used by the
 * external MiPush Manager application (com.xiaomi.xmsf.manager). All complex payloads are
 * JSON strings to keep the AIDL surface small and backwards compatible.
 *
 * API v2 (1003003122+) adds forceRegisterAll, Zygisk list management, settings read/write,
 * XMPP server update, history/log cleanup and log text export. Clients must check
 * getApiVersion() before calling methods added after v1.
 */
interface ICoreManager {
    // ---- API v1 ----
    int getApiVersion();
    String getStatus();
    String listApps();
    String listEvents();
    String testNotify(String packageName, String title, String text);
    String forceRegister(String packageName);
    String setOngoingNotificationHidden(boolean hide);
    String repairAll();

    // ---- API v2 ----
    String forceRegisterAll();
    String listZygiskApps();
    String addZygiskApp(String packageName);
    String removeZygiskApp(String packageName);
    String getSettings();
    String setSetting(String key, String value);
    String setXmppServer(String server);
    String clearHistory();
    String clearLogs();
    String getLogText();

    // ---- API v3 ----
    String queryApps(String query);
    String getAppDetail(String packageName);
    String removeRegistration(String packageName);
    String retryForceRegister(String packageName);
    String setAppNotificationOnRegister(String packageName, boolean enabled);
    String queryEvents(long lastId, int size, String packageName, String query);
    String getEventContent(long eventId);
    String getXmppServerHint();
    String getConfigurationDirectory();
    String setConfigurationDirectory(String uri);
    String getCoreAbout();

    // ---- API v4 ----
    String getZygiskDeviceModel();
    String setZygiskDeviceModel(String model);
}
