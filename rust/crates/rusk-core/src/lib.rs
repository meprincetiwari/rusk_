use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::io::{self, Read};
use std::path::{Component, Path, PathBuf};
use thiserror::Error;

pub const DEFAULT_STREAM_BUFFER_BYTES: usize = 64 * 1024;
pub const LARGE_STREAM_BUFFER_BYTES: usize = 256 * 1024;
pub const FAT32_MAX_FILE_BYTES: u64 = 4_294_967_295; // 4 GiB - 1

#[derive(Debug, Error)]
pub enum RuskError {
    #[error("permission denied: {0}")]
    PermissionDenied(String),
    #[error("not found: {0}")]
    NotFound(String),
    #[error("already exists: {0}")]
    AlreadyExists(String),
    #[error("path escapes base directory: {0}")]
    PathTraversal(String),
    #[error("storage full: required {required} bytes, available {available} bytes")]
    StorageFull { required: u64, available: u64 },
    #[error("destination filesystem limits file size to {limit} bytes")]
    FileSizeLimitExceeded { limit: u64 },
    #[error("io error: {0}")]
    Io(#[from] io::Error),
    #[error("invalid argument: {0}")]
    InvalidArgument(String),
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
pub enum TransferStatus {
    Queued,
    Connecting,
    Running,
    Paused,
    Reconnecting,
    Verifying,
    Completed,
    Failed,
    Cancelled,
    Interrupted,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ProviderCapabilities {
    pub supports_atomic_rename: bool,
    pub supports_resume: bool,
    pub supports_random_access: bool,
    pub supports_server_copy: bool,
    pub supports_trash: bool,
    pub supports_checksums: bool,
    pub is_encrypted: bool,
    pub max_file_size_bytes: Option<u64>,
}

/// Validates that `candidate` stays strictly within `base_dir` after lexical normalization,
/// blocking `..` traversal and absolute escape attempts (e.g., ZIP Slip).
pub fn resolve_confined_path(base_dir: &Path, candidate: &str) -> Result<PathBuf, RuskError> {
    let rel = Path::new(candidate);
    if rel.is_absolute() {
        return Err(RuskError::PathTraversal(candidate.to_string()));
    }
    let mut normalized = PathBuf::from(base_dir);
    for component in rel.components() {
        match component {
            Component::Normal(part) => normalized.push(part),
            Component::CurDir => {}
            Component::ParentDir | Component::RootDir | Component::Prefix(_) => {
                return Err(RuskError::PathTraversal(candidate.to_string()));
            }
        }
    }
    if !normalized.starts_with(base_dir) {
        return Err(RuskError::PathTraversal(candidate.to_string()));
    }
    Ok(normalized)
}

/// Computes a lowercase hex SHA-256 digest using a bounded streaming buffer.
pub fn compute_sha256_streaming<R: Read>(mut reader: R) -> Result<String, RuskError> {
    let mut hasher = Sha256::new();
    let mut buffer = vec![0u8; DEFAULT_STREAM_BUFFER_BYTES];
    loop {
        let read = reader.read(&mut buffer)?;
        if read == 0 {
            break;
        }
        hasher.update(&buffer[..read]);
    }
    let digest = hasher.finalize();
    Ok(digest.iter().map(|b| format!("{:02x}", b)).collect())
}

/// Selects an adaptive streaming buffer size without unbounded memory allocation.
pub fn adaptive_buffer_size(total_bytes: u64) -> usize {
    if total_bytes >= 64 * 1024 * 1024 {
        LARGE_STREAM_BUFFER_BYTES
    } else {
        DEFAULT_STREAM_BUFFER_BYTES
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Cursor;

    #[test]
    fn blocks_path_traversal() {
        let base = Path::new("/data/extract");
        assert!(resolve_confined_path(base, "../evil.txt").is_err());
        assert!(resolve_confined_path(base, "/etc/passwd").is_err());
        assert!(resolve_confined_path(base, "sub/../../evil.txt").is_err());
        assert_eq!(
            resolve_confined_path(base, "sub/ok.txt").unwrap(),
            PathBuf::from("/data/extract/sub/ok.txt")
        );
    }

    #[test]
    fn computes_known_sha256() {
        let digest = compute_sha256_streaming(Cursor::new(b"rusk")).unwrap();
        assert_eq!(
            digest,
            "0d2219c3617d79af7d844e882fa0453a86351458b03789c2c322a88132449076"
        );
    }
}
