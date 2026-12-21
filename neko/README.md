# neko

NekoSU's userspace runtime.

- `ncore/` — ported from [KernelSU](https://github.com/tiann/KernelSU) (GPL-3.0-or-later).
  The KernelSU kernel interface is replaced by the NekoSU adapter in `kzcall/`.
  Its source is grouped by responsibility:
  - `boot/` — anti-brick bookkeeping and `post-fs-data` / `service` / boot-complete events
  - `manager/` — manager package discovery and ABX/packages.xml scanning
  - `module/` — module lifecycle, scripts, configs, hot install and metamodules
  - `selinux/` — sepolicy parsing/patching and file-context restoration
  - `system/` — `resetprop` and filesystem/process/property helpers; `su` is built separately from `manager/app/src/main/cpp/su` as a C++ executable
  - `assets.rs`, `cli.rs`, `defs.rs` — embedded runtime assets, CLI dispatch and constants
- `boot/` — the `init_boot` patcher, built as its own cdylib
  (`libboot.so`). It owns the `bootparse` dependency and exports a small C ABI
  (`nksu_boot_patch_init_boot` / `nksu_boot_free_string`) declared by
  `boot/include/boot.h` and called from the C++ JNI bridge. Building it as a
  shared object lets the patcher evolve independently of the JNI layer.
- `store/` — the unified profile/feature store backed by
  `/data/adb/nksu/profile`. It is an rlib for `ncore` and is also built as
  `libstore.so`, a standalone C ABI library declared in
  `store/include/nksu_store.h`. The C ABI exchanges the `nksu_profile_entry`
  and `nksu_feature_entry` structs; the protobuf encoding remains internal to
  the Rust path. `neko.yml` builds the cdylib; Bazel links the staged
  `libstore.so` into `libneko.so`; `store/build.rs` supplies the SONAME so the
  device linker finds it at runtime.
- `bootparse` (Git dependency) — the boot/vendor_boot image library the patcher
  is built on: AOSP headers via bindgen, block extraction with compression
  detection, a newc `cpio` reader/writer and the vendor_boot repacker.

The manager's C++ JNI bridge lives in `manager/app/src/main/cpp/jni/` and is
built as `libneko.so` by the Bazel target `//manager/app/src/main/cpp:libneko.so`.
It owns the control-channel ioctl calls, profile/feature persistence through
`libstore.so`, root file reads and the call into `libboot.so` for init_boot
patching. Its sources are grouped by responsibility:

- `include/` — public headers (`control.hpp`, `store.hpp`, `root_file.hpp`,
  `boot.hpp`, `jni_util.hpp`, `process.hpp`, `logging.hpp`)
- `src/` — implementations and the JNI entry points in `neko_jni.cpp`

`ncore`, `boot` and `store` are built through the root Bazel workspace by
the standalone [neko.yml](../.github/workflows/neko.yml) workflow
(`bazel build //neko:libncore //neko:libboot //neko:libstore`). Its `neko-arm64`
artifact contains `libncore.so` (signed), `libboot.so` and `libstore.so`;
`build.yml` stages them into `manager/app/src/main/jniLibs/arm64-v8a`.
The standalone C++ su executable (`libsu.so`) is built under
`manager/app/src/main/cpp/su`. The kernel's boot-time ncore
bootstrap only installs the verified `libncore.so` as `/data/adb/ncore`, then
runs `ncore install` to copy `libsu.so` from the native library directory of
the package authenticated by the manager certificate to `/data/adb/su` with
mode 0755; the manager's bootstrap installer runs the same `install` command.
The kernel redirects `/system/bin/su` there directly. The manager's
`libneko.so`, the init wrapper (`libinit.so`) and `libsu.so` are built by the
app's Bazel C++ targets; `libneko.so` links the staged `libstore.so` and
`libboot.so`, so all three must be present in `jniLibs`.
Rust userspace libraries are produced by the Bazel targets
`//neko:libncore`, `//neko:libboot` and `//neko:libstore`.

Local manager builds need the Rust `.so` files in
`manager/app/src/main/jniLibs/arm64-v8a`; build them with
`ANDROID_NDK_HOME=... bazel build //neko:libncore //neko:libboot //neko:libstore`
or download the artifact from a neko.yml run.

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
