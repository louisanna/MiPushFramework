#!/system/bin/sh
# MiPushFramework Ours: core priv-app + MiPush Zygisk (spoof only, apps.db)
ui_print "- MiPushFramework Ours: core + Zygisk (spoof only, apps.db)"
CONFIG_DIR=/data/adb/mipush_zygisk
mkdir -p "$CONFIG_DIR"
[ -f "$CONFIG_DIR/app.conf" ] || cp "$MODPATH/defaults/app.conf" "$CONFIG_DIR/app.conf"
[ -f "$CONFIG_DIR/device.conf" ] || cp "$MODPATH/defaults/device.conf" "$CONFIG_DIR/device.conf"
[ -f "$CONFIG_DIR/apps.db" ] || cp "$MODPATH/defaults/apps.db" "$CONFIG_DIR/apps.db"
chmod 600 "$CONFIG_DIR/app.conf" "$CONFIG_DIR/device.conf" "$CONFIG_DIR/apps.db" 2>/dev/null || true
# retire the old standalone MiPushZygisk module if present
[ -d /data/adb/modules/mipush_zygisk ] && touch /data/adb/modules/mipush_zygisk/remove 2>/dev/null || true
# never enable the official restore module together with ours
[ -d /data/adb/modules/mipushframework_restore ] && touch /data/adb/modules/mipushframework_restore/disable 2>/dev/null || true
set_perm_recursive "$MODPATH" 0 0 0755 0644
