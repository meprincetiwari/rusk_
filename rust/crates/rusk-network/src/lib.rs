use serde::{Deserialize, Serialize};
use std::time::Duration;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct RetryPolicy {
    pub max_attempts: u32,
    pub base_delay_ms: u64,
    pub max_delay_ms: u64,
}

impl Default for RetryPolicy {
    fn default() -> Self {
        Self {
            max_attempts: 4,
            base_delay_ms: 400,
            max_delay_ms: 8_000,
        }
    }
}

impl RetryPolicy {
    /// Computes bounded exponential backoff delay for retry attempt `attempt` (1-indexed).
    pub fn delay_for_attempt(&self, attempt: u32) -> Duration {
        let exp = attempt.saturating_sub(1).min(10);
        let raw = self.base_delay_ms.saturating_mul(1u64 << exp);
        Duration::from_millis(raw.min(self.max_delay_ms))
    }

    /// Destructive/non-idempotent operations must never be retried blindly.
    pub fn can_retry(&self, attempt: u32, is_idempotent: bool, is_cancelled: bool) -> bool {
        !is_cancelled && is_idempotent && attempt < self.max_attempts
    }
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
pub enum NetworkProtocol {
    Smb23,
    Sftp,
    WebDavHttp,
    WebDavHttps,
    Ftp,
    Ftps,
}

impl NetworkProtocol {
    pub fn is_encrypted(&self) -> bool {
        matches!(
            self,
            Self::Smb23 | Self::Sftp | Self::WebDavHttps | Self::Ftps
        )
    }

    pub fn default_port(&self) -> u16 {
        match self {
            Self::Smb23 => 445,
            Self::Sftp => 22,
            Self::WebDavHttp => 80,
            Self::WebDavHttps => 443,
            Self::Ftp | Self::Ftps => 21,
        }
    }
}
