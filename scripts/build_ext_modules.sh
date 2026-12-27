#!/bin/bash
# Build q2q out-of-tree kernel modules (datarmnet + qca_cld3_wlan with MODNAME=wlan)
# Usage: ./device/samsung/q2q/scripts/build_ext_modules.sh [KERNEL_OUT_DIR] [STAGE_OUT_DIR]
set -euo pipefail

TOP="$(cd "$(dirname "$0")/../../../.." && pwd)"
KSRC="$TOP/kernel/samsung/q2q"
KOUT="${1:-$TOP/out/target/product/q2q/obj/KERNEL_OBJ}"
STAGE="${2:-$TOP/out/target/product/q2q/vendor/lib/modules}"
CLANG_BIN="$TOP/prebuilts/clang/host/linux-x86/clang-r547379/bin"
WLAN="$TOP/vendor/qcom/opensource/wlan"
RMNET="$TOP/vendor/qcom/opensource"

export PATH="$CLANG_BIN:$PATH"
mkdir -p "$STAGE"

COMMON_FLAGS=(
    ARCH=arm64
    CC=clang
    LLVM=1
    LLVM_IAS=1
    CROSS_COMPILE=aarch64-linux-gnu-
)

echo "=== Building datarmnet modules ==="
for mod_dir in datarmnet/core datarmnet-ext/offload datarmnet-ext/shs; do
    make -j"$(nproc)" -C "$KSRC" O="$KOUT" M="$RMNET/$mod_dir" \
        "${COMMON_FLAGS[@]}" \
        KCFLAGS="-Wno-strict-prototypes -Wno-deprecated-non-prototype -Wno-implicit-int" \
        modules
done

echo "=== Building qca_cld3_wlan.ko (MODNAME=wlan) ==="
make -j"$(nproc)" -C "$KSRC" O="$KOUT" M="$WLAN/qcacld-3.0" \
    WLAN_ROOT="$WLAN/qcacld-3.0" \
    WLAN_COMMON_ROOT=../qca-wifi-host-cmn \
    WLAN_COMMON_INC="$WLAN/qca-wifi-host-cmn" \
    WLAN_FW_API="$WLAN/fw-api" \
    MODNAME=wlan \
    KERNEL_BUILD=0 \
    CONFIG_QCA_CLD_WLAN=m \
    CONFIG_QCA_CLD_WLAN_PROFILE=default \
    CONFIG_QCA_WIFI_ISOC=0 \
    CONFIG_QCA_WIFI_2_0=1 \
    CONFIG_CNSS_OUT_OF_TREE=y \
    WLAN_OPEN_SOURCE=1 \
    "${COMMON_FLAGS[@]}" \
    KCFLAGS="-Wno-strict-prototypes -Wno-deprecated-non-prototype -Wno-implicit-int -Wno-error -DWLAN_OPEN_SOURCE" \
    modules

echo "=== Staging and stripping modules to $STAGE ==="
for ko in \
    "$RMNET/datarmnet/core/rmnet_core.ko" \
    "$RMNET/datarmnet/core/rmnet_ctl.ko" \
    "$RMNET/datarmnet-ext/offload/rmnet_offload.ko" \
    "$RMNET/datarmnet-ext/shs/rmnet_shs.ko"; do
    cp "$ko" "$STAGE/$(basename "$ko")"
    "$CLANG_BIN/llvm-strip" --strip-debug "$STAGE/$(basename "$ko")"
done

cp "$WLAN/qcacld-3.0/wlan.ko" "$STAGE/qca_cld3_wlan.ko"
"$CLANG_BIN/llvm-strip" --strip-debug "$STAGE/qca_cld3_wlan.ko"

echo "Done! Built and staged external modules in $STAGE"
