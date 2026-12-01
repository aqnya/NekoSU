# neko

NekoSU's userspace runtime.

- `ncore/` — ported from [KernelSU](https://github.com/tiann/KernelSU) (GPL-3.0-or-later).
  The KernelSU kernel interface is replaced by the NekoSU adapter in `kzcall/`.
  Its source is grouped by responsibility:
  - `boot/` — anti-brick bookkeeping and `post-fs-data` / `service` / boot-complete events
  - `manager/` — manager package discovery and ABX/packages.xml scanning
  - `module/` — module lifecycle, scripts, configs, hot install and metamodules
  - `selinux/` — sepolicy parsing/patching and file-context restoration
  - `system/` — `su`, `resetprop` and filesystem/process/property helpers
  - `assets.rs`, `cli.rs`, `defs.rs` — embedded runtime assets, CLI dispatch and constants
- `jni/` — the Rust JNI bridge (`libjni.so`) and its boot-image patchers
  (`jni/src/patch/`). The manager loads it only from the init_boot installer;
  the runtime control channel still uses `manager/app/src/main/cpp/neko_jni.cpp`
  (libneko.so). Only the `init_boot` patcher is exposed by the current UI; the
  `vendor_boot` patcher is kept but not reachable from the app.
- `store/` — the unified profile/feature store backed by
  `/data/adb/nksu/profile`. It is an rlib for `ncore` and is also built as
  `libstore.so`, a standalone C ABI library declared in
  `store/include/nksu_store.h`. The C ABI exchanges the `nksu_profile_entry`
  and `nksu_feature_entry` structs; the protobuf encoding remains internal to
  the Rust path. The manager's CMake step builds the cdylib and links it into
  `libneko.so`; `store/build.rs` supplies the SONAME so the device linker finds
  it at runtime.
- `bootparse` (Git dependency) — the boot/vendor_boot image library the patcher
  is built on: AOSP headers via bindgen, block extraction with compression
  detection, a newc `cpio` reader/writer and the vendor_boot repacker.

`ncore` and `jni` are cross-compiled by Gradle (`cargo build --target
aarch64-linux-android`) and shipped as `libncore.so` and `libjni.so` in
`neko/build/outputs/aar/neko-release.aar`. `libstore.so`, the manager's
`libneko.so` and the init wrapper (`libinit.so`) are built by the app's CMake
step from the same workspace. The Android linker, `CC`/`AR` and bindgen sysroot
must be configured in the build environment first; CI exports them from the NDK.

To reuse that AAR and skip the Rust build:

```sh
cd manager
./gradlew :app:assembleRelease \
  -PnekoAar=neko/build/outputs/aar/neko-release.aar
```

The `nekoAar` path is resolved from the repository root.

### Store C ABI

`libstore.so` exposes the profile/feature store through
`store/include/nksu_store.h`. The header is self-contained and uses plain
structs (`nksu_profile_entry`, `nksu_feature_entry`); `*_list` returns one
malloc-owned block that the caller releases with `nksu_store_free`. Build and
link it with:

```sh
cd neko
cargo build -p store --release
cc client.c -I store/include -L target/release -lstore
```

A minimal client:

```c
nksu_profile_entry entry = {
    .uid = 1000,
    .root_uid = 0,
    .caps = 0,
    .ns = 0,
    .domain = "u:r:su:s0",
};
nksu_store_profile_save(&entry);

nksu_profile_entry *profiles = NULL;
size_t count = 0;
if (nksu_store_profile_list(&profiles, &count) == NKSU_STORE_OK) {
    for (size_t i = 0; i < count; i++) {
        /* profiles[i].uid, profiles[i].domain, ... */
    }
    nksu_store_free(profiles);
}
```

Writes require root and update `/data/adb/nksu/profile`; `*_list` results are
released with `nksu_store_free`.

Most Rust dependencies come from crates.io or are vendored under `third_party/`
(`prop-rs`/`prop-rs-android`). The patcher's `bootparse` dependency is pinned to
a Git revision in `Cargo.lock`.
