// SPDX-License-Identifier: GPL-3.0-or-later

    .section .rodata

    .global kAssetBusybox
    .type kAssetBusybox, @object
kAssetBusybox:
    .incbin "neko/ncore/bin/aarch64/busybox"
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
    .incbin "neko/ncore/assets/installer.sh"
    .byte 0

    .global kAssetBanner
    .type kAssetBanner, @object
kAssetBanner:
    .incbin "neko/ncore/assets/banner"
    .byte 0
