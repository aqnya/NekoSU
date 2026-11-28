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
- `jni/` — the JNI bridge the Compose manager loads as `libjni.so`. It also
  contains the boot-image patchers (`jni/src/patch/`):
  - the v3/v4 `vendor_boot` patcher installs the LKM in `lib/modules/nksu.ko`,
    updates `modules.load` / `modules.dep` and preserves the ramdisk compression
    and v4 vendor ramdisk table. Before patching it reads the `.nksu_ksymtab`
    symbol table embedded in the LKM and verifies the required kallsyms entries
    against the kernel in the supplied boot image;
  - the `boot`/`init_boot` patcher keeps the original first-stage init as
    `/init.real`, installs the manager's init wrapper as `/init` and places the
    LKM at `/nksu.ko`. The wrapper loads the module and hands over to the
    original init.
- `store/` — the unified profile/feature store backed by
  `/data/adb/nksu/profile`. It is an rlib for `ncore` and `libjni.so` and is
  also built as `libstore.so`, a standalone C ABI library declared in
  `store/include/nksu_store.h`. The C ABI exchanges the `nksu_profile_entry`
  and `nksu_feature_entry` structs; the protobuf encoding remains internal to
  the Rust/JNI path.
- `bootparse` (Git dependency) — the boot/vendor_boot image library the patcher
  is built on: AOSP headers via bindgen, block extraction with compression
  detection, a newc `cpio` reader/writer and the vendor_boot repacker.

`ncore`, `libjni.so` and `libstore.so` are cross-compiled by Gradle with
`cargo build --target aarch64-linux-android`, then shipped as `libncore.so`,
`libjni.so` and `libstore.so`. The Android linker, `CC`/`AR` and bindgen
sysroot must be configured in the build environment first; CI exports them from
the NDK.

The `:neko` module also packages the libraries into
`neko/build/outputs/aar/neko-release.aar`. To reuse that AAR and skip the
Rust/native build:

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
