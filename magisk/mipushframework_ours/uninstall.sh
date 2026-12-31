#!/system/bin/sh
# remove Zygisk config data; the standalone restore module is kept as rollback
rm -rf /data/adb/mipush_zygisk 2>/dev/null
exit 0
