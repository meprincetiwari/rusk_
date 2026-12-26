use rusk_core::{compute_sha256_streaming, RuskError};
use serde::{Deserialize, Serialize};
use std::fs::{self, File};
use std::io::{Read, Seek, SeekFrom, Write};
use std::path::Path;
use std::time::UNIX_EPOCH;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct LocalEntry {
    pub name: String,
    pub path: String,
    pub is_dir: bool,
    pub is_symlink: bool,
    pub size_bytes: u64,
    pub modified_epoch_ms: u64,
    pub is_hidden: bool,
}

/// Lists a local directory with pagination and without blocking on recursive size scans.
pub fn list_directory(
    path: &Path,
    show_hidden: bool,
    offset: usize,
    limit: usize,
) -> Result<Vec<LocalEntry>, RuskError> {
    let read_dir = fs::read_dir(path)?;
    let mut entries = Vec::new();
    for item in read_dir {
        let entry = item?;
        let name = entry.file_name().to_string_lossy().into_owned();
        let is_hidden = name.starts_with('.');
        if !show_hidden && is_hidden {
            continue;
        }
        let meta = entry.symlink_metadata()?;
        let modified_epoch_ms = meta
            .modified()
            .ok()
            .and_then(|t| t.duration_since(UNIX_EPOCH).ok())
            .map(|d| d.as_millis() as u64)
            .unwrap_or(0);
        entries.push(LocalEntry {
            name,
            path: entry.path().to_string_lossy().into_owned(),
            is_dir: meta.is_dir(),
            is_symlink: meta.file_type().is_symlink(),
            size_bytes: if meta.is_dir() { 0 } else { meta.len() },
            modified_epoch_ms,
            is_hidden,
        });
    }
    entries.sort_by(|a, b| match (a.is_dir, b.is_dir) {
        (true, false) => std::cmp::Ordering::Less,
        (false, true) => std::cmp::Ordering::Greater,
        _ => a.name.to_lowercase().cmp(&b.name.to_lowercase()),
    });
    let start = offset.min(entries.len());
    let end = start.saturating_add(limit).min(entries.len());
    Ok(entries[start..end].to_vec())
}

/// Computes SHA-256 of a local file using bounded streaming reads.
pub fn file_sha256(path: &Path) -> Result<String, RuskError> {
    let file = File::open(path)?;
    compute_sha256_streaming(file)
}

/// Computes a partial fingerprint (size + first/last 64 KiB) for fast duplicate pre-filtering.
pub fn partial_fingerprint(path: &Path) -> Result<String, RuskError> {
    let mut file = File::open(path)?;
    let len = file.metadata()?.len();
    let sample_size: usize = 64 * 1024;
    let mut buf = vec![0u8; sample_size];
    let head = file.read(&mut buf)?;
    let mut combined = Vec::with_capacity(head + sample_size + 8);
    combined.extend_from_slice(&len.to_le_bytes());
    combined.extend_from_slice(&buf[..head]);
    if len > sample_size as u64 {
        file.seek(SeekFrom::End(-(sample_size as i64)))?;
        let tail = file.read(&mut buf)?;
        combined.extend_from_slice(&buf[..tail]);
    }
    compute_sha256_streaming(std::io::Cursor::new(combined))
}

/// Writes to a sibling `.ruskpart` file and atomically renames upon sync_all().
pub fn atomic_write_copy(src: &Path, dst: &Path) -> Result<u64, RuskError> {
    let tmp = dst.with_extension("ruskpart");
    let mut reader = File::open(src)?;
    let mut writer = File::create(&tmp)?;
    let total = std::io::copy(&mut reader, &mut writer)?;
    writer.flush()?;
    writer.sync_all()?;
    drop(writer);
    fs::rename(&tmp, dst)?;
    Ok(total)
}
