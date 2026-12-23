# neko

NekoSU's userspace runtime.

- `ncore/` — ported from [KernelSU](https://github.com/tiann/KernelSU) (GPL-3.0-or-later).
  The KernelSU kernel interface is replaced by the NekoSU adapter in `kzcall/`.
  Its source is grouped by responsibility:
  - `boot/` — anti-brick bookkeeping and `post-fs-data` / `service` / boot-complete events
  - `manager/` — manager package discovery and ABX/packages.xml scanning
  - `module/` — module lifecycle, scripts, configs, hot install and metamodules
  - `selinux/` — sepolicy parsing/patching and file-context restoration
  - `system/` — `resetprop` (delegates to the C++ executable under `manager/app/src/main/cpp/resetprop`) and filesystem/process/property helpers; `su` is built separately from `manager/app/src/main/cpp/su` as a C++ executable
  - `assets.rs`, `cli.rs`, `defs.rs` — embedded runtime assets, CLI dispatch and constants
- `boot/` — the `init_boot` patcher, built as its own cdylib
  (`libboot.so`). It owns the `bootparse` dependency and exports a small C ABI
  (`nksu_boot_patch_init_boot` / `nksu_boot_free_string`) declared by
  `boot/include/boot.h` and called from the C++ JNI bridge. Building it as a
  shared object lets the patcher evolve independently of the JNI layer.
- `bootparse` (Git dependency) — the boot/vendor_boot image library the patcher
  is built on: AOSP headers via bindgen, block extraction with compression
  detection, a newc `cpio` reader/writer and the vendor_boot repacker.

The manager's C++ JNI bridge lives in `manager/app/src/main/cpp/jni/` and is
built as `libneko.so` by the Bazel target `//manager/app/src/main/cpp:libneko.so`.
It owns the control-channel ioctl calls, root file reads and the call into
`libboot.so` for init_boot patching; profile/feature persistence lives in the
kernel. Its sources are grouped by responsibility:

- `include/` — public headers (`control.hpp`, `root_file.hpp`, `boot.hpp`,
  `jni_util.hpp`, `process.hpp`, `logging.hpp`)
- `src/` — implementations and the JNI entry points in `neko_jni.cpp`

`ncore` and `boot` are built in the root Bazel workspace through the targets
`//neko:libncore` and `//neko:libboot`; the manager targets depend on them
directly, so the manager build produces `libncore.so` (signed) and
`libboot.so` together with the APK. The standalone C++ su executable
(`libsu.so`) is built under `manager/app/src/main/cpp/su` and signed by its
Bazel target. The kernel's boot-time ncore bootstrap installs the verified
`libncore.so` as `/data/adb/ncore` and `libsu.so` as `/data/adb/su`, then runs
`ncore install` to finish the runtime setup. The manager's bootstrap installer
runs the same `install` command. The kernel redirects `/system/bin/su` there
directly. The manager's `libneko.so`, the init wrapper (`libinit.so`),
`libsu.so` and `libresetprop.so` are built by the app's Bazel C++ targets;
`libneko.so` links `libboot.so`. `libresetprop.so` is installed as
`/data/adb/nksu/bin/resetprop` by `ncore install`.

Local manager builds need the Android NDK (`ANDROID_NDK_HOME`), a Rust
toolchain with the `aarch64-linux-android` target, and `libclang` for bindgen.
The Rust targets can also be built standalone with
`ANDROID_NDK_HOME=... bazel build //neko:libncore //neko:libboot`.

Most Rust dependencies come from crates.io. The patcher's `bootparse`
dependency is pinned to a Git revision in `Cargo.lock`.
