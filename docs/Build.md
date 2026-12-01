## Build

### Manager

```sh
cd manager
./gradlew assembleRelease
```

The wrapper must run from `manager/`; it is the Gradle root.

The Rust binaries are built for `aarch64-linux-android`. The `:neko` project
builds and signs `libncore.so`; the app's CMake step builds `libneko.so` and
`libstore.so` from the same workspace. The Android linker, `CC`/`AR`, bindgen
sysroot and `cargo` must already be configured in the environment; see
[neko/README.md](neko/README.md) for the expected variables.

To reuse a previously built ncore/libjni AAR and skip the Rust build:

```sh
cd manager
./gradlew :neko:assembleRelease
./gradlew :app:assembleRelease \
  -PnekoAar=neko/build/outputs/aar/neko-release.aar
```

The app still needs `cargo` for `libstore.so`, so the AAR shortcut only skips
the ncore cross-compile.

The `nekoAar` path is resolved from the repository root.

### Kernel module

```sh
make -C kernel
```

`KDIR` must point at a prepared kernel tree. CI builds the full KMI matrix with
prebuilt DDK images; see [.github/workflows/ko.yml](../.github/workflows/ko.yml).
