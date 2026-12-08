# Copyright (C) 2026 The q2q Device Tree Authors
# SPDX-License-Identifier: Apache-2.0

$(call inherit-product, $(SRC_TARGET_DIR)/product/core_64_bit.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/full_base.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/non_ab_device.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/full_base_telephony.mk)

RR_MAINTAINER := Osberget
WITH_DUCK_RKP := true

$(call inherit-product, device/samsung/q2q/device.mk)
$(call inherit-product, vendor/rr/config/common_full_phone.mk)

PRODUCT_PACKAGES += \
    rr-rkp-v1 \
    init.rr-rkp-v1.rc

PRODUCT_NAME := rr_q2q
PRODUCT_DEVICE := q2q
PRODUCT_BRAND := samsung
PRODUCT_MODEL := SM-F926B
PRODUCT_MANUFACTURER := samsung

WITH_GMS := true
TARGET_SCREEN_WIDTH := 1768
TARGET_SCREEN_HEIGHT := 2208
