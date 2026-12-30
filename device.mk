# Copyright (C) 2026 The q2q Device Tree Authors
# SPDX-License-Identifier: Apache-2.0
# NOTE: This device uses prebuilt stock vendor.img. All custom properties must be placed under PRODUCT_SYSTEM_PROPERTIES.

LOCAL_PATH := device/samsung/q2q

$(call inherit-product, device/samsung/sm8350-common/common.mk)

# Device Overlays
PRODUCT_PACKAGE_OVERLAYS += $(LOCAL_PATH)/overlay

PRODUCT_DEXPREOPT_SPEED_APPS += \
    Launcher3QuickStep

# Open-source Phh/Floss IMS service replaces the unavailable Samsung IMS app.
PRODUCT_PACKAGES += PhhIms

# The stock q2q layout uses dynamic logical partitions inside super.
PRODUCT_USE_DYNAMIC_PARTITIONS := true
PRODUCT_BUILD_PRODUCT_IMAGE := true
PRODUCT_BUILD_ODM_IMAGE := true
PRODUCT_OTA_ENFORCE_VINTF_KERNEL_REQUIREMENTS := false
# Samsung stock vendor_boot image must remain untouched to avoid ABL Download Mode loop (wb_reason=0xE03)
PRODUCT_BUILD_VENDOR_BOOT_IMAGE := false
PRODUCT_BUILD_VBMETA_IMAGE := true

# Set LCD density and SurfaceFlinger properties for Q2Q displays
PRODUCT_PROPERTY_OVERRIDES += \
    ro.sf.lcd_density=420

PRODUCT_SYSTEM_PROPERTIES += \
    persist.vendor.camera.disableCVPDriver=TRUE \
    persist.sys.disable_rescue=true \
    ro.treble.enabled=true \
    ro.surface_flinger.max_frame_buffer_acquired_buffers=3 \
    debug.renderengine.backend=skiaglthreaded \
    debug.sf.disable_backpressure=1 \
    debug.sf.latch_unsignaled=1 \
    ro.hardware.egl=adreno \
    ro.hardware.vulkan=adreno \
    ro.board.platform=lahaina \
    dalvik.vm.usejit=true \
    dalvik.vm.usejitprofiles=true \
    ro.sys.fw.dex2oat_thread_count=4 \
    dalvik.vm.dex2oat-threads=4 \
    dalvik.vm.boot-dex2oat-threads=4 \
    ro.kernel.ebpf.supported=false \
    ro.net.bpf.supported=false \
    persist.sys.fflag.override.settings_enable_bpf=false \
    persist.sys.fuse=true \
    ro.sys.sdcardfs=false \
    persist.radio.multisim.config=dsds \
    ro.multisim.simslotcount=2 \
    ro.telephony.default_network=26,26 \
    persist.vendor.camera.disableCVPDriver=TRUE \
    disableCVPDriver=TRUE \
    persist.vendor.audio.spkr_prot.enable=true \
    persist.vendor.audio.speaker.prot.enable=true \
    persist.bluetooth.a2dp_offload.disabled=true \
    bluetooth.profile.a2dp.source.enabled=true \
    bluetooth.profile.avrcp.target.enabled=true \
    bluetooth.profile.hfp.ag.enabled=true \
    bluetooth.profile.hid.host.enabled=true \
    bluetooth.profile.pan.nap.enabled=true \
    bluetooth.profile.pan.panu.enabled=true \
    ro.audio.bt.g_sco_samplerate=true

# VaultKeeper & SPU properties
# Note: ro.crypto.state / ro.crypto.type must NOT be hardcoded in vendor/build.prop
# (they are read-only properties set by init/vold when mounting /data).
# Note: Do NOT disable SPU (vendor.gatekeeper.disable_spu=true / vendor.disable_spu=1 removed;
# SPU/StrongBox is required by hwvault for fingerprint enrollment).
PRODUCT_VENDOR_PROPERTIES += \
    ro.security.vaultkeeper.native=0

PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/prebuilt/bluetooth_audio/system_ext/android.hardware.bluetooth.audio-impl.so:$(TARGET_COPY_OUT_SYSTEM_EXT)/lib64/android.hardware.bluetooth.audio-impl.so \
    $(LOCAL_PATH)/prebuilt/bluetooth_audio/system_ext/android.hardware.bluetooth.audio-impl.so:$(TARGET_COPY_OUT_SYSTEM_EXT)/lib64/hw/android.hardware.bluetooth.audio-impl.so \
    $(LOCAL_PATH)/prebuilt/bluetooth_audio/system_ext/libbluetooth_audio_session_aidl.so:$(TARGET_COPY_OUT_SYSTEM_EXT)/lib64/libbluetooth_audio_session_aidl.so \
    $(LOCAL_PATH)/prebuilt/bluetooth_audio/system_ext/android.hardware.bluetooth.audio-V6-ndk.so:$(TARGET_COPY_OUT_SYSTEM_EXT)/lib64/android.hardware.bluetooth.audio-V6-ndk.so \
    $(LOCAL_PATH)/prebuilt/bluetooth_audio/system_ext/android.hardware.bluetooth.audio@2.0.so:$(TARGET_COPY_OUT_SYSTEM_EXT)/lib64/android.hardware.bluetooth.audio@2.0.so \
    $(LOCAL_PATH)/prebuilt/bluetooth_audio/system_ext/android.hardware.bluetooth.audio@2.1.so:$(TARGET_COPY_OUT_SYSTEM_EXT)/lib64/android.hardware.bluetooth.audio@2.1.so \
    $(LOCAL_PATH)/prebuilt/bluetooth_audio/system_ext/libflatbuffers-cpp.so:$(TARGET_COPY_OUT_SYSTEM_EXT)/lib64/libflatbuffers-cpp.so \
    $(LOCAL_PATH)/prebuilt/bluetooth_audio/system_ext/android.hardware.audio.common@5.0.so:$(TARGET_COPY_OUT_SYSTEM_EXT)/lib64/android.hardware.audio.common@5.0.so \
    $(LOCAL_PATH)/prebuilt/bluetooth_audio/vendor/audio.bluetooth.default.so:system/etc/q2q_bt_libs/hw/audio.bluetooth.default.so \
    $(LOCAL_PATH)/prebuilt/bluetooth_audio/vendor/libbluetooth_audio_session_aidl.so:system/etc/q2q_bt_libs/libbluetooth_audio_session_aidl.so \
    $(LOCAL_PATH)/prebuilt/bluetooth_audio/vendor/android.hardware.bluetooth.audio-V6-ndk.so:system/etc/q2q_bt_libs/android.hardware.bluetooth.audio-V6-ndk.so \
    $(LOCAL_PATH)/prebuilt/bluetooth_audio/vendor/android.hardware.audio.common-V5-ndk.so:system/etc/q2q_bt_libs/android.hardware.audio.common-V5-ndk.so \
    $(LOCAL_PATH)/prebuilt/bluetooth_audio/vendor/android.hardware.bluetooth.audio@2.0.so:system/etc/q2q_bt_libs/android.hardware.bluetooth.audio@2.0.so \
    $(LOCAL_PATH)/prebuilt/bluetooth_audio/vendor/android.hardware.bluetooth.audio@2.1.so:system/etc/q2q_bt_libs/android.hardware.bluetooth.audio@2.1.so \
    $(LOCAL_PATH)/prebuilt/bluetooth_audio/vendor/libbluetooth_audio_session.so:system/etc/q2q_bt_libs/libbluetooth_audio_session.so \
    $(LOCAL_PATH)/prebuilt/bluetooth_audio/vendor/libflatbuffers-cpp.so:system/etc/q2q_bt_libs/libflatbuffers-cpp.so \
    $(LOCAL_PATH)/prebuilt/bluetooth_audio/vendor/android.hardware.audio.common@5.0.so:system/etc/q2q_bt_libs/android.hardware.audio.common@5.0.so \
    $(LOCAL_PATH)/prebuilt/bluetooth_audio/vendor/q2q_bt_audio_service_vendor:system/etc/q2q_bt_libs/q2q_bt_audio_service_vendor \
    $(foreach f,$(wildcard $(LOCAL_PATH)/prebuilt/bluetooth_audio/vendor32/*.so),$(f):system/etc/q2q_bt_libs32/$(notdir $(f))) \
    $(foreach f,$(wildcard $(LOCAL_PATH)/prebuilt/bluetooth_audio/vendor32/hw/*.so),$(f):system/etc/q2q_bt_libs32/hw/$(notdir $(f))) \
    $(LOCAL_PATH)/bluetooth_audio/bluetooth_audio.xml:system/etc/q2q_bluetooth_audio.xml \
    $(LOCAL_PATH)/bluetooth_audio/bt_audio_manifest.xml:system/etc/q2q_bt_audio_manifest.xml \
    $(LOCAL_PATH)/configs/audio/audio_effects.xml:system/etc/q2q_audio_effects.xml \
    $(LOCAL_PATH)/dtbo.img:dtbo.img \
    $(LOCAL_PATH)/configs/apns-conf.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/apns-conf.xml \
    $(LOCAL_PATH)/configs/vintf/empty_manifest.xml:system/etc/empty_manifest.xml \
    $(LOCAL_PATH)/configs/media/media_codecs.xml:system/etc/media_codecs.xml \
    $(LOCAL_PATH)/configs/audio/audio_policy_configuration.xml:system/etc/audio_policy_configuration.xml \
    $(LOCAL_PATH)/configs/permissions/privapp-permissions-me.phh.ims.xml:$(TARGET_COPY_OUT_SYSTEM)/etc/permissions/privapp-permissions-me.phh.ims.xml \
    $(LOCAL_PATH)/configs/permissions/default-permissions-me.phh.ims.xml:$(TARGET_COPY_OUT_SYSTEM)/etc/default-permissions/default-permissions-me.phh.ims.xml \
    frameworks/native/data/etc/android.hardware.fingerprint.xml:$(TARGET_COPY_OUT_SYSTEM)/etc/permissions/android.hardware.fingerprint.xml \
    $(LOCAL_PATH)/configs/camera/camxoverridesettings.txt:system/etc/q2q_camera/camxoverridesettings.txt \
    $(LOCAL_PATH)/configs/camera/camxoverridesettings.txt:$(TARGET_COPY_OUT_VENDOR)/etc/camera/camxoverridesettings.txt \
    $(LOCAL_PATH)/prebuilt/camera/q2q_cam_provider_wrapper:system/etc/q2q_camera/q2q_cam_provider_wrapper \
    $(LOCAL_PATH)/prebuilt/camera/vendor.samsung.hardware.camera.provider@4.0-legacy.so:system/etc/q2q_camera/vendor.samsung.hardware.camera.provider@4.0-legacy.so \
    $(LOCAL_PATH)/seccomp/samsung.software.media.c2@1.0-policy:system/etc/seccomp_policy/samsung.software.media.c2@1.0-policy \
    $(LOCAL_PATH)/init.q2q.system.rc:system/etc/init/init.q2q.system.rc \
    $(LOCAL_PATH)/init.q2q.override.rc:system/etc/init/init.q2q.override.rc \
    $(LOCAL_PATH)/init.q2q.storage.sh:system/bin/init.q2q.storage.sh \
    $(LOCAL_PATH)/init.q2q.usb.sh:system/bin/init.q2q.usb.sh \
    $(LOCAL_PATH)/init.q2q.modules.sh:system/bin/init.q2q.modules.sh \
    $(LOCAL_PATH)/init.q2q.vendor_rw.sh:system/bin/init.q2q.vendor_rw.sh \
    $(LOCAL_PATH)/init.q2q.ims.sh:system/bin/init.q2q.ims.sh \
    $(LOCAL_PATH)/init.q2q.wifi.sh:system/bin/init.q2q.wifi.sh \
    $(LOCAL_PATH)/init.q2q.wifi_mac.sh:system/bin/init.q2q.wifi_mac.sh \
    $(LOCAL_PATH)/sepolicy/30.0.cil:$(TARGET_COPY_OUT_SYSTEM)/etc/selinux/mapping/30.0.cil \
    $(LOCAL_PATH)/sepolicy/30.0.compat.cil:$(TARGET_COPY_OUT_SYSTEM)/etc/selinux/mapping/30.0.compat.cil \
    $(LOCAL_PATH)/cgroups.json:$(TARGET_COPY_OUT_VENDOR)/etc/cgroups.json \
    $(LOCAL_PATH)/cgroups.json:system/etc/cgroups.json \
    $(LOCAL_PATH)/configs/device_state_configuration.xml:system/etc/devicestate/device_state_configuration.xml \
    $(LOCAL_PATH)/configs/display_layout_configuration.xml:system/etc/displayconfig/display_layout_configuration.xml \
    $(LOCAL_PATH)/configs/display/display_id_4630947232161729154.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/displayconfig/display_id_4630947232161729154.xml \
    $(LOCAL_PATH)/configs/display/display_id_4630947232161729155.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/displayconfig/display_id_4630947232161729155.xml \
    $(LOCAL_PATH)/configs/idc/sec_e-pen.idc:$(TARGET_COPY_OUT_PRODUCT)/usr/idc/sec_e-pen.idc \
    $(LOCAL_PATH)/configs/idc/sec_touchscreen.idc:$(TARGET_COPY_OUT_PRODUCT)/usr/idc/sec_touchscreen.idc \
    $(LOCAL_PATH)/configs/idc/sec_touchscreen2.idc:$(TARGET_COPY_OUT_PRODUCT)/usr/idc/sec_touchscreen2.idc \
    $(LOCAL_PATH)/configs/nfc/libnfc-nxp.conf:$(TARGET_COPY_OUT_VENDOR)/etc/libnfc-nxp.conf \
    $(LOCAL_PATH)/configs/nfc/libnfc-nxp_RF.conf:$(TARGET_COPY_OUT_VENDOR)/etc/nfc/libnfc-nxp_RF.conf \
    $(LOCAL_PATH)/configs/vendor_file_contexts:system/etc/q2q_vendor_file_contexts \
    system/core/rootdir/etc/ld.config.txt:system/etc/ld.config.txt \
    $(foreach f,$(wildcard $(LOCAL_PATH)/vndk-30/lib64/*.so),$(f):system/lib64/vndk-30/$(notdir $(f))) \
    $(foreach f,$(wildcard $(LOCAL_PATH)/vndk-30/lib/*.so),$(f):system/lib/vndk-30/$(notdir $(f)))

# Extra VNDK versions for Android 15 vendor binary library compatibility
PRODUCT_EXTRA_VNDK_VERSIONS := 33 34

# Security, HIDL & AIDL compatibility shims & libraries for Android 15 vendor on Android 17 framework
PRODUCT_PACKAGES += \
    q2q_bt_audio_service \
    q2q_powershare \
    audio.bluetooth.default \
    libaudiohal@6.0 \
    audio.primary.lahaina \
    android.hardware.audio@6.0 \
    android.hardware.audio.common@6.0 \
    android.hardware.audio.effect@6.0 \
    android.hardware.boot-service.qti \
    android.hardware.camera.provider@2.4 \
    android.hardware.cas@1.0 \
    android.hardware.drm@1.0 \
    android.hardware.gatekeeper@1.0 \
    android.hardware.gnss@1.0 \
    android.hardware.graphics.allocator@2.0 \
    android.hardware.graphics.allocator@3.0 \
    android.hardware.graphics.allocator@4.0 \
    android.hardware.graphics.composer@2.4 \
    android.hardware.graphics.mapper@2.0 \
    android.hardware.graphics.mapper@3.0 \
    android.hardware.graphics.mapper@4.0 \
    android.hardware.health@2.1-impl \
    android.hardware.health@2.1-service \
    android.hardware.keymaster@4.0 \
    android.hardware.media.omx@1.0 \
    android.hardware.nfc-service.nxp \
    android.hardware.nfc@1.0 \
    android.hardware.radio@1.0 \
    android.hardware.secure_element@1.0 \
    android.hardware.sensors@2.0 \
    android.hardware.sensors@2.1 \
    android.hardware.thermal@2.0 \
    android.hardware.wifi@1.0 \
    android.hardware.wifi.hostapd@1.0 \
    android.hardware.wifi.supplicant@1.0 \
    android.hidl.allocator@1.0 \
    android.hidl.allocator@1.0-service \
    android.hidl.memory@1.0 \
    android.hidl.memory.block@1.0 \
    android.hidl.memory.token@1.0 \
    hwservicemanager \
    libbinder_ndk \
    libhidlbase \
    libhidltransport \
    libhwbinder \
    vndservicemanager

PRODUCT_SOONG_NAMESPACES += \
    $(LOCAL_PATH)

# Generated after proprietary blobs are extracted into vendor/samsung/q2q.
$(call inherit-product-if-exists, vendor/samsung/q2q/q2q-vendor.mk)

# Prevent recovery init script from leaking into system root ramdisk (placed at bottom to execute after common.mk inheritance)
PRODUCT_COPY_FILES := $(filter-out device/samsung/sm8350-common/recovery/root/init.recovery.qcom.rc:root/init.recovery.qcom.rc,$(PRODUCT_COPY_FILES))

# Stock SM8350 vendor blobs are 4KB-aligned; q2q runs a 4KB kernel (5.4).
PRODUCT_CHECK_PREBUILT_MAX_PAGE_SIZE := false

# q2q launched with Android 11 (API 30)
PRODUCT_SHIPPING_API_LEVEL := 30

# Sensors multihal HAL built from source (links cleanly against Android 17 libbase)
PRODUCT_PACKAGES += \
    android.hardware.sensors@2.1-service.multihal

# Audio ACDB calibration files expected by libacdbloader.so at /vendor/etc/audconf/OPEN/
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/configs/audconf/OPEN/Bluetooth_cal.acdb:$(TARGET_COPY_OUT_VENDOR)/etc/audconf/OPEN/Bluetooth_cal.acdb \
    $(LOCAL_PATH)/configs/audconf/OPEN/General_cal.acdb:$(TARGET_COPY_OUT_VENDOR)/etc/audconf/OPEN/General_cal.acdb \
    $(LOCAL_PATH)/configs/audconf/OPEN/Global_cal.acdb:$(TARGET_COPY_OUT_VENDOR)/etc/audconf/OPEN/Global_cal.acdb \
    $(LOCAL_PATH)/configs/audconf/OPEN/Handset_cal.acdb:$(TARGET_COPY_OUT_VENDOR)/etc/audconf/OPEN/Handset_cal.acdb \
    $(LOCAL_PATH)/configs/audconf/OPEN/Hdmi_cal.acdb:$(TARGET_COPY_OUT_VENDOR)/etc/audconf/OPEN/Hdmi_cal.acdb \
    $(LOCAL_PATH)/configs/audconf/OPEN/Headset_cal.acdb:$(TARGET_COPY_OUT_VENDOR)/etc/audconf/OPEN/Headset_cal.acdb \
    $(LOCAL_PATH)/configs/audconf/OPEN/Speaker_cal.acdb:$(TARGET_COPY_OUT_VENDOR)/etc/audconf/OPEN/Speaker_cal.acdb \
    $(LOCAL_PATH)/configs/audconf/OPEN/workspaceFile.qwsp:$(TARGET_COPY_OUT_VENDOR)/etc/audconf/OPEN/workspaceFile.qwsp
