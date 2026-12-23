// SPDX-License-Identifier: GPL-3.0-or-later

    .section .rodata

    .global kAssetBusybox
    .type kAssetBusybox, @object
kAssetBusybox:
    .incbin "manager/app/src/main/cpp/ncore/bin/aarch64/busybox"
kAssetBusyboxEnd:
    .size kAssetBusybox, kAssetBusyboxEnd - kAssetBusybox

    .balign 4
    .global kAssetBusyboxLen
    .type kAssetBusyboxLen, @object
    .size kAssetBusyboxLen, 4
kAssetBusyboxLen:
    .word kAssetBusyboxEnd - kAssetBusybox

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
