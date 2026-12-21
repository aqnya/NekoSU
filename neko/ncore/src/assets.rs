// SPDX-License-Identifier: GPL-3.0-or-later
#[cfg(target_os = "android")]
use rust_embed::RustEmbed;

#[cfg(target_os = "android")]
mod android {
    use crate::assets::Asset;
    use crate::defs::BINARY_DIR;
    use crate::system::utils::ensure_binary;
    use const_format::concatcp;

    pub const BUSYBOX_PATH: &str = concatcp!(BINARY_DIR, "busybox");

    pub fn ensure_binaries(ignore_if_exist: bool) -> anyhow::Result<()> {
        for file in Asset::iter() {
            if file.ends_with(".ko") {
                continue;
            }
            let path = format!("{BINARY_DIR}{file}");
            if ignore_if_exist && std::path::Path::new(&path).exists() {
                continue;
            }
            let asset =
                Asset::get(&file).ok_or_else(|| anyhow::anyhow!("asset not found: {file}"))?;
            ensure_binary(path, &asset.data, ignore_if_exist)?;
        }

        Ok(())
    }
}

#[cfg(target_os = "android")]
pub use android::*;

#[cfg(all(target_arch = "aarch64", target_os = "android"))]
#[derive(RustEmbed)]
#[folder = "bin/aarch64"]
struct Asset;
