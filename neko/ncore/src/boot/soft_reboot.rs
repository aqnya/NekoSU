// SPDX-License-Identifier: GPL-3.0-or-later
use std::{
    fs::OpenOptions,
    io,
    os::fd::AsRawFd,
    path::Path,
    process::Command,
    time::{Duration, Instant},
};

use anyhow::{Context, Result, bail};
use log::{info, warn};

use crate::{boot::init_event, defs, module::ScriptWait, system::utils};

fn set_prop(name: &str, value: &str) -> Result<()> {
    let resetprop = Path::new(defs::RESETPROP_PATH);
    let status = if resetprop.is_file() {
        Command::new(defs::RESETPROP_PATH)
            .args(["-n", name, value])
            .status()
            .with_context(|| format!("failed to run {}", defs::RESETPROP_PATH))?
    } else {
        Command::new("setprop")
            .args([name, value])
            .status()
            .context("failed to run setprop")?
    };
    if !status.success() {
        bail!("setting property {name}={value} exited with {status}");
    }
    Ok(())
}

fn reset_boot_completed() -> Result<()> {
    info!("reset boot complete prop to 0");
    set_prop("sys.boot_completed", "0")?;
    if let Err(e) = set_prop("crashrecovery.rescue_boot_count", "0") {
        warn!("reset rescue boot count failed: {e:#}");
    }
    Ok(())
}

fn wait_for_boot_completed() -> Result<()> {
    let resetprop = Path::new(defs::RESETPROP_PATH);
    if resetprop.is_file() {
        let timeout = defs::SOFT_REBOOT_BOOT_TIMEOUT.as_secs().to_string();
        info!("waiting for boot complete");
        let status = Command::new(defs::RESETPROP_PATH)
            .args(["-w", "--timeout", &timeout, "sys.boot_completed", "0"])
            .status()
            .with_context(|| format!("failed to run {}", defs::RESETPROP_PATH))?;
        if !status.success() {
            bail!("resetprop wait for sys.boot_completed failed: {status}");
        }
        return Ok(());
    }

    let deadline = Instant::now() + defs::SOFT_REBOOT_BOOT_TIMEOUT;
    loop {
        if utils::getprop("sys.boot_completed").as_deref() != Some("0") {
            return Ok(());
        }
        if Instant::now() >= deadline {
            bail!("timed out waiting for sys.boot_completed");
        }
        std::thread::sleep(Duration::from_millis(100));
    }
}

/// `stop` sets ctl.stop for netd/surfaceflinger/audioserver/zygote (and
/// zygote_secondary when present).  Init acknowledges each stop synchronously
/// and moves init.svc.<name> to stopping, then to stopped when the process is
/// reaped.  Wait for all of them to reach stopped so framework processes and
/// zygote have exited before post-fs-data runs.
fn wait_for_services_stopped() -> Result<()> {
    let mut services = vec!["netd", "surfaceflinger", "audioserver", "zygote"];
    let zygote_cfg = utils::getprop("ro.zygote").unwrap_or_default();
    if zygote_cfg != "zygote32" && zygote_cfg != "zygote64" {
        services.push("zygote_secondary");
    }

    let deadline = Instant::now() + defs::SOFT_REBOOT_STOP_TIMEOUT;
    loop {
        let mut pending = Vec::new();
        for name in &services {
            let prop = format!("init.svc.{name}");
            match utils::getprop(&prop) {
                Some(state) if !state.is_empty() && state != "stopped" => {
                    pending.push(format!("{name}={state}"));
                }
                _ => {}
            }
        }
        if pending.is_empty() {
            info!("all default services stopped");
            return Ok(());
        }
        if Instant::now() >= deadline {
            bail!(
                "timed out waiting for services to stop: {}",
                pending.join(", ")
            );
        }
        std::thread::sleep(Duration::from_millis(100));
    }
}

/// Detach from the caller and run in init's mount namespace.  Returns false
/// in the parent so `ncore soft-reboot` returns immediately to the manager.
fn daemonize() -> Result<bool> {
    utils::detach_process_group(true);
    utils::switch_mnt_ns(1).context("failed to switch to init mount namespace")?;
    std::env::set_current_dir("/").context("failed to chdir to /")?;

    // SAFETY: ncore is single-threaded here and the child only uses async-signal-safe
    // cleanup paths before returning into the normal control flow.
    let pid = unsafe { libc::fork() };
    if pid < 0 {
        bail!("fork failed: {}", io::Error::last_os_error());
    }
    if pid > 0 {
        return Ok(false);
    }

    let devnull = OpenOptions::new()
        .read(true)
        .write(true)
        .open("/dev/null")
        .context("failed to open /dev/null")?;
    for fd in [libc::STDIN_FILENO, libc::STDOUT_FILENO, libc::STDERR_FILENO] {
        // SAFETY: devnull is a valid open descriptor.
        if unsafe { libc::dup2(devnull.as_raw_fd(), fd) } < 0 {
            bail!("dup2 /dev/null failed: {}", io::Error::last_os_error());
        }
    }
    Ok(true)
}

pub fn soft_reboot() -> Result<()> {
    if !daemonize()? {
        return Ok(());
    }

    info!("emulating soft_reboot!");
    if let Err(e) = reset_boot_completed() {
        warn!("reset boot completed failed: {e:#}");
    }

    init_event::run_stage(
        "emulated-soft-reboot",
        ScriptWait::Until(Instant::now() + defs::EMULATED_SOFT_REBOOT_TIMEOUT),
    );

    info!("stop");
    let status = Command::new("stop").status().context("stop failed")?;
    if !status.success() {
        warn!("stop exited with status: {status}");
    }
    if let Err(e) = wait_for_services_stopped() {
        warn!("wait for services to stop failed: {e:#}");
    }

    info!("post-fs-data");
    init_event::on_post_fs_data()?;
    info!("start");
    let status = Command::new("start").status().context("start failed")?;
    if !status.success() {
        warn!("start exited with status: {status}");
    }
    info!("services");
    init_event::on_services();
    if let Err(e) = wait_for_boot_completed() {
        warn!("wait for boot completed failed: {e:#}");
    }
    init_event::on_boot_completed();
    Ok(())
}
