package top.trumeet.mipushframework.main.subpage;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.provider.Settings;

import com.nihility.utils.RegistrationHelper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashSet;
import java.util.Set;

import top.trumeet.common.utils.Utils;
import top.trumeet.mipush.provider.db.EventDb;
import top.trumeet.mipush.provider.db.RegisteredApplicationDb;
import top.trumeet.mipush.provider.entities.RegisteredApplication;
import top.trumeet.mipushframework.utils.ZygiskHelper;

/**
 * UI-independent implementations of the legacy 应用 tab data/operations, exposed to the
 * external manager through ICoreManager (API v3). It reuses the same logic as the old UI
 * so lists, statistics and side effects stay identical.
 */
public final class CoreAppQuery {

    private CoreAppQuery() {
    }

    private static String error(Throwable t) {
        try {
            JSONObject o = new JSONObject();
            o.put("ok", false);
            o.put("error", String.valueOf(t));
            return o.toString();
        } catch (Throwable ignored) {
            return "{\"ok\":false}";
        }
    }

    private static Set<String> zygiskPackages() {
        Set<String> out = new HashSet<>();
        try {
            Set<String> pkgs = ZygiskHelper.INSTANCE.snapshot(false).getPackages();
            if (pkgs != null) out.addAll(pkgs);
        } catch (Throwable ignored) {
        }
        return out;
    }

    public static String queryApps(Context context, String query) {
        try {
            String q = query == null ? "" : query.trim().toLowerCase();
            ApplicationPageOperation.MiPushApplications apps =
                    ApplicationPageOperation.getMiPushApplicationsThatQueryMatched(q);
            ApplicationPageOperation.updateRegisteredApplicationDb(context, apps.res);
            Set<String> zygisk = zygiskPackages();
            JSONArray arr = new JSONArray();
            int registered = 0;
            int uninstalled = 0;
            int installedCount = 0;
            for (RegisteredApplication a : apps.res) {
                JSONObject o = new JSONObject();
                o.put("packageName", a.getPackageName());
                o.put("appName", a.getAppName() == null ? "" : a.getAppName());
                o.put("appNamePinYin", a.appNamePinYin == null ? "" : a.appNamePinYin);
                o.put("registeredType", a.getRegisteredType());
                o.put("installed", a.installed);
                o.put("existServices", a.existServices);
                o.put("notificationOnRegister", a.isNotificationOnRegister());
                o.put("lastReceiveTime", a.lastReceiveTime == null ? 0L : a.lastReceiveTime.getTime());
                o.put("zygisk", zygisk.contains(a.getPackageName()));
                o.put("id", a.getId() == null ? JSONObject.NULL : a.getId());
                arr.put(o);
                if (a.installed) {
                    installedCount++;
                    if (a.getRegisteredType() == RegisteredApplication.RegisteredType.Registered) registered++;
                } else {
                    uninstalled++;
                }
            }
            JSONObject stats = new JSONObject();
            stats.put("registered", registered);
            stats.put("notRegistered", Math.max(0, installedCount - registered));
            stats.put("uninstalled", uninstalled);
            JSONObject out = new JSONObject();
            out.put("ok", true);
            out.put("stats", stats);
            out.put("totalPkg", apps.totalPkg);
            out.put("ignoredCount", Math.max(0, apps.totalPkg - apps.res.size()));
            out.put("apps", arr);
            return out.toString();
        } catch (Throwable t) {
            return error(t);
        }
    }

    public static String getAppDetail(Context context, String pkg) {
        try {
            if (pkg == null || pkg.trim().isEmpty()) {
                JSONObject o = new JSONObject();
                o.put("ok", false);
                o.put("error", "package name is empty");
                return o.toString();
            }
            String name = pkg.trim();
            RegisteredApplication app = RegisteredApplicationDb.getRegisteredApplication(name);
            boolean inDb = app != null;
            if (app == null) {
                app = new RegisteredApplication();
                app.setPackageName(name);
                app.setRegisteredType(RegisteredApplication.RegisteredType.NotRegistered);
                app.appName = "";
            }
            boolean installed = Utils.isAppInstalled(name);
            app.installed = installed;
            if (app.getAppName() == null || app.getAppName().isEmpty()) {
                String label = name;
                try {
                    PackageManager pm = context.getPackageManager();
                    ApplicationInfo ai = pm.getApplicationInfo(name, 0);
                    CharSequence cs = pm.getApplicationLabel(ai);
                    if (cs != null) label = cs.toString();
                } catch (Throwable ignored) {
                }
                app.appName = label;
            }
            long last = 0L;
            try {
                last = EventDb.getLastReceiveTime(name);
            } catch (Throwable ignored) {
            }
            boolean systemApp = false;
            try {
                ApplicationInfo ai = context.getPackageManager().getApplicationInfo(name, 0);
                systemApp = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
            } catch (Throwable ignored) {
            }
            JSONObject o = new JSONObject();
            o.put("ok", true);
            o.put("packageName", name);
            o.put("appName", app.getAppName() == null ? name : app.getAppName());
            o.put("registeredType", app.getRegisteredType());
            o.put("installed", installed);
            o.put("inDb", inDb);
            o.put("notificationOnRegister", app.isNotificationOnRegister());
            o.put("lastReceiveTime", last);
            o.put("zygisk", zygiskPackages().contains(name));
            o.put("systemApp", systemApp);
            o.put("registered", app.getRegisteredType() == RegisteredApplication.RegisteredType.Registered);
            return o.toString();
        } catch (Throwable t) {
            return error(t);
        }
    }

    /** Delete local records of an uninstalled-but-still-registered app (legacy 删除注册记录). */
    public static String removeRegistration(Context context, String pkg) {
        try {
            if (pkg == null || pkg.trim().isEmpty()) {
                JSONObject o = new JSONObject();
                o.put("ok", false);
                o.put("error", "package name is empty");
                return o.toString();
            }
            String name = pkg.trim();
            RegisteredApplicationDb.delete(name);
            EventDb.deleteByPackage(name);
            Utils.setRegSec(name, "");
            Utils.setLastReceiveTime(name, 0L);
            JSONObject o = new JSONObject();
            o.put("ok", true);
            o.put("packageName", name);
            return o.toString();
        } catch (Throwable t) {
            return error(t);
        }
    }

    /** Legacy header-icon action: delete registration info and retry force registration. */
    public static String retryForceRegister(Context context, String pkg) {
        try {
            if (pkg == null || pkg.trim().isEmpty()) {
                JSONObject o = new JSONObject();
                o.put("ok", false);
                o.put("error", "package name is empty");
                return o.toString();
            }
            String name = pkg.trim();
            new RegistrationHelper(context, name).deleteRegistrationInfoAndRetryForceRegister();
            JSONObject o = new JSONObject();
            o.put("ok", true);
            o.put("packageName", name);
            return o.toString();
        } catch (Throwable t) {
            return error(t);
        }
    }

    public static String setAppNotificationOnRegister(Context context, String pkg, boolean enabled) {
        try {
            if (pkg == null || pkg.trim().isEmpty()) {
                JSONObject o = new JSONObject();
                o.put("ok", false);
                o.put("error", "package name is empty");
                return o.toString();
            }
            String name = pkg.trim();
            RegisteredApplication app = RegisteredApplicationDb.getRegisteredApplication(name);
            if (app == null) app = RegisteredApplicationDb.registerApplication(name);
            app.setNotificationOnRegister(enabled);
            RegisteredApplicationDb.update(app);
            JSONObject o = new JSONObject();
            o.put("ok", true);
            o.put("packageName", name);
            o.put("notificationOnRegister", enabled);
            return o.toString();
        } catch (Throwable t) {
            return error(t);
        }
    }
}
