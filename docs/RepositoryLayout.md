# Repository layout

The repository is a single Bazel workspace. Top-level directories group source
code by component and keep shared build support out of the component trees.

```text
.
├── kernel/      GKI kernel module (Kbuild + C sources)
├── uapi/        Headers shared by the kernel, neko and the manager JNI bridge
├── neko/        Rust userspace workspace (ncore, boot, kzcall, uapi crate)
├── manager/     Android manager (Compose UI + JNI libs under app/)
├── tools/       Shared build tooling, signing material and external patches
│   ├── patches/ Bazel external repository patches
│   └── signing/ Keystores, signing key location and signing rules
├── docs/        Build and architecture documentation
└── .github/     CI workflows
```

## Directory responsibilities

- `kernel/` contains the out-of-tree `nksu` module. `//kernel:nksu` wraps
  Kbuild so every KMI builds through the same Bazel target. Its
  `.clang-format` lives next to the C sources it formats.
- `uapi/` is the single source of truth for the kernel/userspace ABI
  (`ioctl.h`, `selinux.h`, `version.h`). `kernel/`, `neko/` and `manager/`
  consume it through `//:uapi_headers` or the workspace-relative paths in
  `neko/uapi/build.rs`.
- `neko/` is a Cargo workspace whose crates produce `libncore.so` and
  `libboot.so` via `//neko:libncore` and `//neko:libboot`. `neko/uapi` is the
  Rust bindgen wrapper around the top-level `uapi/` headers.
- `manager/` contains the Android manager application. Its previews and
  modules are described in `docs/ManagerArchitecture.md`;
  `manager/.editorconfig` scopes the Kotlin formatting rules to the manager
  sources.
- `tools/` holds repository-wide build support:
  - `workspace_status.sh` feeds version metadata to Bazel.
  - `version_manifest.bzl` stamps the generated Android manifests.
  - `signing/` holds `debug.keystore`, `sign.bzl` and the ignored locations
    for `signing_key.pem` / `release.keystore`.
  - `patches/` holds patches applied to Bazel module dependencies.

See [docs/Build.md](Build.md) for build instructions.
