// SPDX-License-Identifier: GPL-3.0-or-later

    .section .rodata

    .global kAssetBusyboxZstd
    .type kAssetBusyboxZstd, @object
kAssetBusyboxZstd:
    .incbin "manager/app/src/main/cpp/ncore/bin/aarch64/busybox.zst"
kAssetBusyboxZstdEnd:
    .size kAssetBusyboxZstd, kAssetBusyboxZstdEnd - kAssetBusyboxZstd

    .balign 4
    .global kAssetBusyboxZstdLen
    .type kAssetBusyboxZstdLen, @object
    .size kAssetBusyboxZstdLen, 4
kAssetBusyboxZstdLen:
    .word kAssetBusyboxZstdEnd - kAssetBusyboxZstd

    .global kAssetInstaller
    .type kAssetInstaller, @object
kAssetInstaller:
    .incbin "manager/app/src/main/cpp/ncore/assets/installer.sh"
    .byte 0

    .global kAssetBanner
    .type kAssetBanner, @object
kAssetBanner:
    .incbin "manager/app/src/main/cpp/ncore/assets/banner"
    .byte 0
