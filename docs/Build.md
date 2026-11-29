## Build

### Manager

```sh
cd manager
./gradlew assembleRelease
```

The wrapper must run from `manager/`; it is the Gradle root.

The Rust binaries are built for `aarch64-linux-android`. The Android linker,
`CC`/`AR` and bindgen sysroot must already be configured in the environment;
see [neko/README.md](neko/README.md) for the expected variables and the
reusable AAR flow.

To reuse a previously built native AAR and skip the Rust build:

```sh
cd manager
./gradlew :neko:assembleRelease
./gradlew :app:assembleRelease \
  -PnekoAar=neko/build/outputs/aar/neko-release.aar
```

The `nekoAar` path is resolved from the repository root.

### Kernel module

```sh
make -C kernel
```

`KDIR` must point at a prepared kernel tree. CI builds the full KMI matrix with
prebuilt DDK images; see [.github/workflows/ko.yml](../.github/workflows/ko.yml).
