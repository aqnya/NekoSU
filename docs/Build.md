## Build

### Manager

```sh
cd manager
./gradlew assembleRelease
```

The wrapper must run from `manager/`; it is the Gradle root.

The Rust userspace binaries (`libncore.so`, `libboot.so`, `libjni.so`,
`libstore.so`) are built by the standalone [neko.yml](../.github/workflows/neko.yml)
workflow for `aarch64-linux-android` / `arm64-v8a`. CI stages those `.so`
artifacts into `manager/app/src/main/jniLibs/arm64-v8a` before Gradle runs.
The standalone C++ su executable (`libsu.so`) is built by the app's CMake step.
The kernel's boot-time ncore bootstrap only installs the verified
`libncore.so` as `/data/adb/ncore`, then runs `ncore install` to copy
`libsu.so` from the native library directory of the package authenticated by
the manager certificate to `/data/adb/su` with mode 0755. The manager's
bootstrap installer runs the same ncore `install` command; the kernel
redirects `/system/bin/su` directly there.

For a local build, download the `neko-arm64` artifact from a neko.yml run (or
run that workflow manually). Place all four `.so` files in
`manager/app/src/main/jniLibs/arm64-v8a`. Then:

```sh
cd manager
./gradlew assembleRelease
```

Gradle no longer builds an AAR or invokes cargo; the app's CMake step builds
`libneko.so`, `libinit.so` and `libsu.so` and links the staged `libstore.so`.
`libjni.so`
records a `DT_NEEDED` entry for `libboot.so`, so both must be staged together
in `jniLibs/arm64-v8a`. The Android linker, NDK and CMake must be available as
usual.

### Kernel module

```sh
make -C kernel
```

`KDIR` must point at a prepared kernel tree. CI builds the full KMI matrix with
prebuilt DDK images; see [.github/workflows/ko.yml](../.github/workflows/ko.yml).
