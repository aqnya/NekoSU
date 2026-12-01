<!-- SPDX-License-Identifier: GPL-3.0-or-later -->

<div align="center">
  <h1>NekoSU</h1>

  <p><strong>Kernel-level root for Android.</strong><br>
  A Mochi-style Compose manager, a Rust userspace runtime, and a GKI kernel module.</p>

  <p>
    <a href="https://github.com/nksu-crew/NekoSU/actions/workflows/build.yml"><img src="https://github.com/nksu-crew/NekoSU/actions/workflows/build.yml/badge.svg" alt="Build"></a>
    <a href="https://github.com/nksu-crew/NekoSU/releases"><img src="https://img.shields.io/github/v/release/nksu-crew/NekoSU?style=flat-square&include_prereleases&label=release" alt="Release"></a>
    <img src="https://img.shields.io/badge/Android-12%2B-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 12+">
    <img src="https://img.shields.io/badge/Kotlin-2.4-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin">
    <img src="https://img.shields.io/badge/Rust-stable-000000?style=flat-square&logo=rust&logoColor=white" alt="Rust">
    <a href="LICENSE"><img src="https://img.shields.io/github/license/nksu-crew/NekoSU?style=flat-square" alt="License"></a>
  </p>

</div>

## Overview

NekoSU is a kernel-assisted root implementation for modern Android. It keeps
privileged work in a small GKI kernel module and moves policy, module
management and the manager-facing API into a Rust userspace runtime.

> [!NOTE]
> NekoSU is under active development.
> DON'T TRY TO USE CI BUILD
> Builds from action was unstable and may turn your phone brick
> try to get from release 

## Install

1. Download the latest manager APK from
   [Releases](https://github.com/nksu-crew/NekoSU/releases).
2. Open the manager → **Install NekoSU** and select the stock `init_boot.img` for
   your device. Only `init_boot` is supported; `vendor_boot` and the Android 12
   `boot` fallback are intentionally not exposed.
3. The manager patches the image (bundled `libinit.so` wrapper + the matching
   `nksu.ko` from the APK) and exports `nekosu_<id>_init_boot.img` to Download.
   Flash it and reboot:

   ```sh
   fastboot flash init_boot nekosu_<id>_init_boot.img
   ```

   If the device already has root, the same page can also write the current or
   inactive `init_boot` partition directly (with rollback on failure).
4. After booting, the kernel module bootstraps `/data/adb/ncore` from the
   manager APK automatically on debug kernels; release kernels only accept an
   ncore image signed with the release key.

The manager targets Android 12+ (`minSdk 31`) and `arm64-v8a`; the in-app
installer itself is restricted to `init_boot` (Android 13+ layout).

## Credits

NekoSU's userspace runtime is ported from [KernelSU](https://github.com/tiann/KernelSU)
(GPL-3.0-or-later). The manager UI follows the Mochi design explored in
[mochi-manager](https://github.com/aqnya/mochi-manager) and KernelSU PR #4005,
built on [`mochi-compose`](https://github.com/feice11/mochi-compose).
Third-party components under `neko/third_party/` and the generated Gradle
wrapper keep their original licenses.

## License

NekoSU is free software: you can redistribute it and/or modify it under the
terms of the GNU General Public License as published by the Free Software
Foundation, either version 3 of the License, or (at your option) any later
version.

See [LICENSE](LICENSE) for the full license text.
