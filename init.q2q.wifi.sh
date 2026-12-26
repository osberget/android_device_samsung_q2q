#!/system/bin/sh
# Wait for wlan0 interface to come up after cnss-daemon loads qca_cld3_wlan.ko,
# then re-enable Wi-Fi if it was enabled before reboot.
for i in 1 2 3 4 5 6 7 8 9 10; do
    ip link show wlan0 >/dev/null 2>&1 && break
    sleep 1
done

if [ "$(settings get global wifi_on 2>/dev/null)" = "1" ]; then
    svc wifi enable
fi
