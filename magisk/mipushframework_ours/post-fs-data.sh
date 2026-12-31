#!/system/bin/sh
# expose module presence without root: a world-readable property + config copy
CONFIG_DIR=/data/adb/mipush_zygisk
resetprop -n mipush.zygisk.enabled true 2>/dev/null || setprop mipush.zygisk.enabled true
if [ -f "$CONFIG_DIR/app.conf" ]; then
  cat "$CONFIG_DIR/app.conf" > /data/local/tmp/mipush_zygisk_app.conf
  chmod 644 /data/local/tmp/mipush_zygisk_app.conf
fi
