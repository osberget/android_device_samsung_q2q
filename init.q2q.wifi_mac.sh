#!/system/bin/sh
# Generate /vendor/firmware/wlan/qca_cld/wlan_mac.bin from the device's factory
# MAC in /mnt/vendor/efs/wifi/.mac.info without modifying /vendor or /spu.

MAC_SRC="/mnt/vendor/efs/wifi/.mac.info"
STAGE_DIR="/odm/etc/wlan/qca_cld"
FW_DIR="/vendor/firmware/wlan/qca_cld"

[ -r "$MAC_SRC" ] || exit 0
[ -d "$FW_DIR" ] || exit 0

RAW_MAC="$(tr -d ':\r\n ' < "$MAC_SRC" | tr 'a-f' 'A-F')"
case "$RAW_MAC" in
    [0-9A-F][0-9A-F][0-9A-F][0-9A-F][0-9A-F][0-9A-F][0-9A-F][0-9A-F][0-9A-F][0-9A-F][0-9A-F][0-9A-F])
        ;;
    *)
        exit 0
        ;;
esac

# Derive unique MACs for concurrent interfaces (wlan1, p2p0, aware) using LAA bit (0x02)
FIRST_BYTE_HEX="${RAW_MAC%??????????}"
MID_MAC="${RAW_MAC#??}"
MID_MAC="${MID_MAC%??}"
LAST_BYTE_HEX="${RAW_MAC#??????????}"
LAA_FIRST=$(( (0x$FIRST_BYTE_HEX) ^ 0x02 ))
INTF1_MAC="$(printf '%02X%s%02X' "$LAA_FIRST" "$MID_MAC" "$(( ((0x$LAST_BYTE_HEX) + 1) & 0xFF ))")"
INTF2_MAC="$(printf '%02X%s%02X' "$LAA_FIRST" "$MID_MAC" "$(( ((0x$LAST_BYTE_HEX) + 2) & 0xFF ))")"
INTF3_MAC="$(printf '%02X%s%02X' "$LAA_FIRST" "$MID_MAC" "$(( ((0x$LAST_BYTE_HEX) + 3) & 0xFF ))")"

mkdir -p "$STAGE_DIR"
[ -f "$FW_DIR/WCNSS_qcom_cfg.ini" ] && cp "$FW_DIR/WCNSS_qcom_cfg.ini" "$STAGE_DIR/WCNSS_qcom_cfg.ini"

printf 'Intf0MacAddress=%s\nIntf1MacAddress=%s\nIntf2MacAddress=%s\nIntf3MacAddress=%s\nEND\n' \
    "$RAW_MAC" "$INTF1_MAC" "$INTF2_MAC" "$INTF3_MAC" > "$STAGE_DIR/wlan_mac.bin"

chmod 0755 /odm/etc /odm/etc/wlan "$STAGE_DIR"
chmod 0644 "$STAGE_DIR/wlan_mac.bin"
[ -f "$STAGE_DIR/WCNSS_qcom_cfg.ini" ] && chmod 0644 "$STAGE_DIR/WCNSS_qcom_cfg.ini"
chcon -R u:object_r:vendor_file:s0 "$STAGE_DIR" 2>/dev/null || true

mount -o bind "$STAGE_DIR" "$FW_DIR"
