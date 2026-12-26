use std::fs::{self, OpenOptions};
use std::io::{Read, Seek, SeekFrom, Write};
use std::path::{Component, Path, PathBuf};

use crate::EngineError;

/// Mirrors Box's `SecurityUtils.sanitizePrompt`: strips null bytes and ASCII control
/// characters (`0x00..=0x08`, `0x0B`, `0x0C`, `0x0E..=0x1F`), enforces a max Unicode
/// scalar count, and trims leading/trailing whitespace.
pub fn sanitize_prompt(input: &str, max_length: u32) -> String {
    let limit = max_length as usize;
    let mut out = String::with_capacity(input.len().min(limit));
    for ch in input.chars().take(limit) {
        let code = ch as u32;
        let is_forbidden_ctrl = code <= 0x08 || code == 0x0B || code == 0x0C || (0x0E..=0x1F).contains(&code);
        if !is_forbidden_ctrl {
            out.push(ch);
        }
    }
    out.trim().to_string()
}

/// Redacts sensitive text for logs (`abc***xyz` or `[REDACTED]` for short values).
pub fn redact_for_log(content: &str) -> String {
    let count = content.chars().count();
    if count <= 6 {
        return "[REDACTED]".to_string();
    }
    let prefix: String = content.chars().take(3).collect();
    let suffix: String = content.chars().skip(count - 3).collect();
    format!("{prefix}***{suffix}")
}

/// Normalizes a path lexically without requiring it to exist on disk.
fn normalize_lexical(path: &Path) -> PathBuf {
    let mut out = PathBuf::new();
    for comp in path.components() {
        match comp {
            Component::Prefix(p) => out.push(p.as_os_str()),
            Component::RootDir => out.push(comp.as_os_str()),
            Component::CurDir => {}
            Component::ParentDir => {
                if !out.pop() {
                    out.push("..");
                }
            }
            Component::Normal(s) => out.push(s),
        }
    }
    out
}

/// Component-safe check that `candidate` stays inside `sandbox_dir`.
/// Fixes the classic string-prefix bug where `/data/ws_evil/x` matched `/data/ws`.
pub fn is_path_sandboxed(candidate: &str, sandbox_dir: &str) -> bool {
    let base_raw = Path::new(sandbox_dir.trim());
    let cand_raw = Path::new(candidate.trim());
    if base_raw.as_os_str().is_empty() || cand_raw.as_os_str().is_empty() {
        return false;
    }
    let base = fs::canonicalize(base_raw).unwrap_or_else(|_| normalize_lexical(base_raw));
    let cand = fs::canonicalize(cand_raw).unwrap_or_else(|_| normalize_lexical(cand_raw));
    cand.starts_with(&base)
}

/// Resolves a relative path strictly inside `root`, rejecting absolute paths and `..` escapes.
pub fn validate_sandbox_path(root: &str, relative: &str) -> Result<String, EngineError> {
    let rel = Path::new(relative.trim());
    if rel.is_absolute() {
        return Err(EngineError::InvalidPath { reason: "Absolute paths are not allowed".to_string() });
    }
    let mut clean = PathBuf::from(root.trim());
    for comp in rel.components() {
        match comp {
            Component::Normal(seg) => clean.push(seg),
            Component::CurDir => {}
            Component::ParentDir | Component::RootDir | Component::Prefix(_) => {
                return Err(EngineError::InvalidPath { reason: "Path escapes sandbox root".to_string() });
            }
        }
    }
    Ok(clean.to_string_lossy().to_string())
}

/// Best-effort random bytes for file overwrite (uses `/dev/urandom` on Unix/Android,
/// deterministic PRNG fallback elsewhere so unit tests always pass offline).
fn fill_wipe_random(buf: &mut [u8], seed: &mut u64) {
    #[cfg(unix)]
    {
        if let Ok(mut f) = OpenOptions::new().read(true).open("/dev/urandom") {
            if f.read_exact(buf).is_ok() {
                return;
            }
        }
    }
    for byte in buf.iter_mut() {
        *seed = seed.wrapping_mul(6364136223846793005).wrapping_add(1442695040888963407);
        *byte = (*seed >> 32) as u8;
    }
}

/// Overwrites a file in 3 passes (random, zeros, random), syncs, and unlinks it.
/// Mirrors `SecurityUtils.secureDelete`.
pub fn secure_wipe_file(path_str: &str) -> Result<(), EngineError> {
    let path = Path::new(path_str);
    if !path.exists() {
        return Ok(());
    }
    let meta = fs::metadata(path).map_err(|e| EngineError::IoError { reason: e.to_string() })?;
    let length = meta.len();
    let mut file = OpenOptions::new().write(true).open(path).map_err(|e| EngineError::IoError { reason: e.to_string() })?;

    let mut buf = vec![0u8; 8192];
    let zeros = vec![0u8; 8192];
    let mut seed = length ^ 0x9E37_79B9_7F4A_7C15;

    for pass in 0..3 {
        file.seek(SeekFrom::Start(0)).map_err(|e| EngineError::IoError { reason: e.to_string() })?;
        let mut remaining = length;
        while remaining > 0 {
            let chunk = remaining.min(buf.len() as u64) as usize;
            if pass == 1 {
                file.write_all(&zeros[..chunk]).map_err(|e| EngineError::IoError { reason: e.to_string() })?;
            } else {
                fill_wipe_random(&mut buf[..chunk], &mut seed);
                file.write_all(&buf[..chunk]).map_err(|e| EngineError::IoError { reason: e.to_string() })?;
            }
            remaining -= chunk as u64;
        }
        file.flush().map_err(|e| EngineError::IoError { reason: e.to_string() })?;
        file.sync_all().map_err(|e| EngineError::IoError { reason: e.to_string() })?;
    }
    drop(file);
    fs::remove_file(path).map_err(|e| EngineError::IoError { reason: e.to_string() })
}

/// Formats one audit log line while stripping CR/LF/control chars to prevent log injection.
pub fn format_audit_entry(timestamp_iso: &str, event: &str) -> String {
    let clean_ts: String = timestamp_iso.chars().filter(|c| !c.is_control()).collect();
    let clean_ev: String = event.chars().filter(|c| !c.is_control()).collect();
    format!("{} | {}\n", clean_ts.trim(), clean_ev.trim())
}
