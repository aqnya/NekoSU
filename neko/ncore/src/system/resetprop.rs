// SPDX-License-Identifier: GPL-3.0-or-later
use anyhow::{Context, Result, bail};
use std::path::Path;
use std::process::Command;

use crate::defs;

/// Run the standalone C++ resetprop executable.
///
/// `args` includes argv[0] (the program name), matching the previous in-process
/// multicall entry point.
pub fn resetprop_main(args: &[String]) -> ! {
    let mut command = Command::new(defs::RESETPROP_PATH);
    if args.len() > 1 {
        command.args(&args[1..]);
    }
    match command.status() {
        Ok(status) => std::process::exit(status.code().unwrap_or(1)),
        Err(err) => {
            eprintln!("resetprop: failed to exec {}: {err}", defs::RESETPROP_PATH);
            std::process::exit(1);
        }
    }
}

/// Load a system.prop file through the standalone resetprop binary.
///
/// Equivalent to `resetprop -n --file <path>`.
pub fn load_system_prop_file(path: &Path) -> Result<()> {
    let output = Command::new(defs::RESETPROP_PATH)
        .arg("-n")
        .arg("--file")
        .arg(path)
        .output()
        .with_context(|| format!("Failed to run {}", defs::RESETPROP_PATH))?;

    let stderr = String::from_utf8_lossy(&output.stderr);
    if !output.status.success() {
        let message = stderr.trim();
        if message.is_empty() {
            bail!(
                "Failed to load properties from {}: exit status {}",
                path.display(),
                output.status
            );
        }
        bail!(
            "Failed to load properties from {}: {message}",
            path.display()
        );
    }
    if stderr.contains("rebuild is needed") {
        log::warn!(
            "warning: after loaded prop file from {}, rebuild is needed!",
            path.display()
        );
    } else if !stderr.trim().is_empty() {
        log::warn!("{}", stderr.trim());
    }

    log::info!("Loaded system.prop from {}", path.display());
    Ok(())
}
