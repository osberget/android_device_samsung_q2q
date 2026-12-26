#!/system/bin/sh
MOD_DIR="/vendor/lib/modules/5.4-gki"
if [ ! -d "$MOD_DIR" ]; then
    MOD_DIR="/vendor/lib/modules"
fi

if [ -f "$MOD_DIR/modules.load" ]; then
    while read -r m; do
        [ -n "$m" ] && insmod "$MOD_DIR/$m" 2>/dev/null
    done < "$MOD_DIR/modules.load"
fi

for f in "$MOD_DIR"/*.ko; do
    [ -f "$f" ] && insmod "$f" 2>/dev/null
done

# Ensure Wi-Fi and RMNet modules load in dependency order when modules.load is empty
for m in \
    wlan_firmware_service_v01.ko \
    device_management_service_v01.ko \
    cnss_utils.ko \
    cnss_nl.ko \
    cnss_prealloc.ko \
    cnss2.ko \
    qca_cld3_wlan.ko \
    rmnet_ctl.ko \
    rmnet_core.ko \
    rmnet_offload.ko \
    rmnet_shs.ko; do
    [ -f "$MOD_DIR/$m" ] && insmod "$MOD_DIR/$m" 2>/dev/null
done

mkdir -p /data/media/0/Android/data /data/media/0/Android/media /data/media/0/Android/obb
chown -R 1023:1023 /data/media
chmod -R 0770 /data/media
restorecon -RF /data/media

setprop vendor.all.modules.ready 1
