#!/system/bin/sh
# MiPushFramework Ours: auto-configure grants after boot (run as root by Magisk).
(
  i=0
  while [ "$i" -lt 60 ]; do
    [ "$(getprop sys.boot_completed)" = "1" ] && break
    sleep 2
    i=$((i + 1))
  done
  cmd notification allow_listener com.xiaomi.xmsf/com.xiaomi.xmsf.push.notification.MiPushNotificationListener
  cmd appops set com.xiaomi.xmsf GET_USAGE_STATS allow
  cmd appops set com.xiaomi.xmsf SYSTEM_ALERT_WINDOW allow
  cmd deviceidle whitelist +com.xiaomi.xmsf
  pm grant com.xiaomi.xmsf android.permission.POST_NOTIFICATIONS
  uid=$(pm list packages -U 2>/dev/null | sed -n 's/^package:com\.xiaomi\.xmsf uid:\([0-9]*\).*/\1/p' | head -n 1)
  if [ -n "$uid" ]; then
    magisk --sqlite "INSERT OR REPLACE INTO policies (uid, policy, until, logging, notification) VALUES ($uid, 2, 0, 1, 1);"
  fi
) &
exit 0
