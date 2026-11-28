fn main() -> Result<(), Box<dyn std::error::Error>> {
    // Never rely on a system protobuf installation: this crate is built on CI
    // runners, inside containers and on developer machines (including Windows)
    // that may not have `protoc` on PATH.  The vendored binary is selected per
    // host platform, so every build uses the same protoc version regardless of
    // where the cross-compilation runs.  An explicit PROTOC still wins, which
    // keeps packagers free to pin their own copy.
    let mut config = prost_build::Config::new();
    if std::env::var_os("PROTOC").is_none() {
        config.protoc_executable(protoc_bin_vendored::protoc_bin_path()?);
    }
    config.compile_protos(&["proto/profile.proto", "proto/feature.proto"], &["proto"])?;
    Ok(())
}
