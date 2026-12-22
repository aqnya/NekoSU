## Build

### Manager

The manager is built with Bazel (Bzlmod). The Bazel workspace root is the
repository root, and the manager targets live under `//manager/app`.

```sh
bazel build //manager/app:nekosu
```

The production target enables R8 and resource shrinking; CI builds it in the
optimized configuration:

```sh
bazel build -c opt //manager/app:nekosu_release
```

On non-release channels (`VERSION_CHANNEL` other than `release`, i.e. canary)
R8 keeps shrinking but disables obfuscation and optimization (`-dontobfuscate`
and `-dontoptimize` are generated into the R8 rules from the workspace status).

The APKs are written to `bazel-bin/manager/app/` (`nekosu.apk`,
`nekosu_release.apk`, and the corresponding `_unsigned.apk` outputs). Bazel
debug-signs the `.apk` files with `tools/signing/debug.keystore`; CI signs the
unsigned release APK with the release keystore when it is available.

Version metadata comes from `.bazelrc`'s workspace status command
(`tools/workspace_status.sh`), matching the previous Gradle contract:

| Environment variable | Meaning |
| --- | --- |
| `VERSION_CHANNEL` | `canary` (default), `beta`, or `release` |
| `VERSION_NAME` | Optional explicit `versionName` (used for release tags) |
| `MANAGER_ID` | Optional application ID override (default `me.aqnya.nekosu`) |

The manifest template is stamped by `//manager/app:generated_manifest` with
the resulting `versionCode`, `versionName` and application ID. The Kotlin
namespace (`me.aqnya.nekosu` for `R` and source imports) stays fixed so the
manager can still be authenticated by signing certificate and shared UID.

The Rust userspace binaries (`libncore.so`, `libboot.so`) are
built by the [neko.yml](../.github/workflows/neko.yml) workflow through the
Bazel targets `//neko:libncore` and `//neko:libboot` for
`aarch64-linux-android` / `arm64-v8a`. CI stages those `.so` artifacts into
`manager/app/src/main/jniLibs/arm64-v8a` before the manager build runs.
Bazel builds the JNI bridge (`libneko.so`), the init wrapper (`libinit.so`), the
standalone `su` executable (`libsu.so`) and the standalone `resetprop`
executable (`libresetprop.so`) with the Android NDK toolchain via
`rules_android_ndk`, then packages all native libraries from `jniLibs` and the
C++ targets. `libneko.so` links against the staged `libboot.so` and records it
as `DT_NEEDED`, so it must be present.

The kernel's boot-time ncore bootstrap walks `/data/app` for the signed
`libncore.so` and `libsu.so` extracted from the manager APK, verifies both
signatures and installs them as `/data/adb/ncore` and `/data/adb/su`, then runs
`ncore install` to finish the runtime setup. The manager's bootstrap installer
runs the same ncore `install` command for app updates; the kernel redirects
`/system/bin/su` directly there. `ncore install` also installs the C++
`libresetprop.so` payload from the manager package as
`/data/adb/nksu/bin/resetprop`.

For a local build, build the Rust libraries with Bazel (requires the Android
NDK `r29`, a Rust toolchain with the `aarch64-linux-android` target and
`libclang`):

```sh
ANDROID_NDK_HOME=/path/to/ndk bazel build //neko:libncore //neko:libboot
```

Place `libncore.so` and `libboot.so` in
`manager/app/src/main/jniLibs/arm64-v8a`; `libncore.so` must be signed by the
same key as the kernel's ncore signature. The `//neko:libncore` and
`//manager/app/src/main/cpp:libsu.so` Bazel targets append the RSA-4096
signature themselves when `tools/signing/signing_key.pem` and `SIGNING_PASSWORD` are
available. Then run Bazel from the repository
root as shown above. The manager build requires:

- Bazel 9.4.0 (pinned in `.bazelversion`),
- Android SDK with platform 37 installed (`ANDROID_HOME`),
- Android NDK r29 (`ANDROID_NDK_HOME`).

CI also stages the kernel modules into `manager/app/src/main/assets/ko/`; when
present they are packaged into `assets/ko/` for the init_boot installer.

### Kernel module

The LKM is built through the same Bazel workspace. `//kernel:nksu` is a thin
wrapper around Linux Kbuild because each KMI needs its matching kernel headers,
modpost and vermagic; Bazel still provides the unified build entry point.

```sh
KDIR=/path/to/prepared/kernel/tree bazel build //kernel:nksu
```

The module is written to `bazel-bin/kernel/nksu.ko`. Set `NKSU_DEBUG_FLAG=n`
to build without debug mode. `KDIR` and the compiler environment (`CC`,
`HOSTCC`, `HOSTCXX`) are forwarded to Kbuild through `.bazelrc`.

CI builds the full KMI matrix with prebuilt DDK images published from
[`nksu-crew/ddk`](https://github.com/nksu-crew/ddk) and the same Bazel
target; see [.github/workflows/ko.yml](../.github/workflows/ko.yml).
