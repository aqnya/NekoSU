pub mod cabi;
pub mod feature;
pub mod profile;

mod db;
mod root;

#[cfg(target_os = "android")]
pub fn load() -> std::io::Result<()> {
    let store = db::read()?;
    // Profiles are persisted and restored by the kernel when /data is ready;
    // userspace only replays feature toggles.
    feature::load_entries(&store.features)
}

#[cfg(not(target_os = "android"))]
pub fn load() -> std::io::Result<()> {
    Err(std::io::Error::new(
        std::io::ErrorKind::Unsupported,
        "applying the store requires the NekoSU kernel interface on Android",
    ))
}
