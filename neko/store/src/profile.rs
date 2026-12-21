// Legacy local profile-table helpers kept for C ABI compatibility.  The live
// kernel profile table is persisted as a snapshot by kernel/privilege/profile_store.c
// and no longer depends on this userspace file.

use proto::{ProfileEntry, ProfileStore};
use std::io;

use crate::db;

pub fn save(entry: &ProfileEntry) -> io::Result<()> {
    match db::save_profile(entry)? {
        Some(total) => log::info!(
            "profile saved: uid={} domain={:?}, total={total}",
            entry.uid,
            entry.domain,
        ),
        None => log::debug!("profile save: no changes (uid={})", entry.uid),
    }
    Ok(())
}

pub fn del(uid: u32) -> io::Result<()> {
    match db::del_profile(uid)? {
        Some(total) => log::info!("profile deleted: uid={uid}, total={total}"),
        None => log::debug!("profile del: uid={uid} not found"),
    }
    Ok(())
}

pub fn load() -> io::Result<()> {
    let store = db::read()?;
    crate::feature::load_entries(&store.features)
}

pub fn read_profile_store() -> io::Result<ProfileStore> {
    let store = db::read()?;
    let total = u32::try_from(store.profiles.len()).map_err(|_| {
        io::Error::new(
            io::ErrorKind::InvalidInput,
            format!("too many profile entries: {}", store.profiles.len()),
        )
    })?;
    Ok(ProfileStore {
        entries: store.profiles,
        total,
    })
}

pub fn write_profile_store(store: &ProfileStore) -> io::Result<()> {
    if store.total as usize != store.entries.len() {
        log::warn!(
            "profile write: count mismatch: entries={} total={}",
            store.entries.len(),
            store.total,
        );
    }
    db::replace_profiles(store.entries.clone())
}
