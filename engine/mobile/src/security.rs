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

/// Validates that a download URL uses HTTPS only, has a non-empty host, and rejects credentials,
/// whitespace, or control characters (`file://`, `http://`, `javascript:`, CRLF tricks).
pub fn is_safe_download_url(url: &str) -> bool {
    let trimmed = url.trim();
    if trimmed.is_empty() || trimmed.chars().any(|c| c.is_control() || c.is_whitespace()) {
        return false;
    }
    let Some(rest) = trimmed.strip_prefix("https://") else {
        return false;
    };
    let authority = rest.split(['/', '?', '#']).next().unwrap_or("");
    if authority.is_empty() || authority.contains('@') {
        return false;
    }
    let host = if let Some(inner) = authority.strip_prefix('[') {
        let Some((v6, _)) = inner.split_once(']') else { return false };
        v6
    } else {
        authority.split(':').next().unwrap_or("")
    };
    !host.is_empty() && !host.starts_with('.') && !host.ends_with('.') && !host.contains("..")
}

/// Sanitizes an untrusted filename by stripping directories, traversal tokens, and control chars.
pub fn sanitize_filename(name: &str) -> String {
    let base = name.rsplit(['/', '\\']).next().unwrap_or("").trim();
    if base.is_empty() || base == "." || base == ".." {
        return "file".to_string();
    }
    let mut out = String::with_capacity(base.len());
    for ch in base.chars() {
        if ch.is_control() || matches!(ch, '/' | '\\' | ':' | '*' | '?' | '"' | '<' | '>' | '|') {
            out.push('_');
        } else {
            out.push(ch);
        }
    }
    let collapsed = out.replace("..", "_");
    let trimmed = collapsed.trim_matches(|c: char| c == '.' || c.is_whitespace());
    if trimmed.is_empty() || (trimmed == "_" && !base.contains('_')) {
        "file".to_string()
    } else {
        trimmed.to_string()
    }
}

/// Reads at most `max_bytes` from the end of a file without loading the entire file into memory.
/// Inspired by `kernel-tester-x/Mobile-Harness` `BoundedFileReads.readTailText`.
pub fn read_file_tail_utf8(path_str: &str, max_bytes: u32) -> Result<String, EngineError> {
    if max_bytes == 0 {
        return Ok(String::new());
    }
    let path = Path::new(path_str);
    if !path.is_file() {
        return Ok(String::new());
    }
    let mut file = OpenOptions::new().read(true).open(path).map_err(|e| EngineError::IoError { reason: e.to_string() })?;
    let len = file.metadata().map_err(|e| EngineError::IoError { reason: e.to_string() })?.len();
    let to_read = len.min(max_bytes as u64);
    let start = len - to_read;
    file.seek(SeekFrom::Start(start)).map_err(|e| EngineError::IoError { reason: e.to_string() })?;
    let mut buf = vec![0u8; to_read as usize];
    file.read_exact(&mut buf).map_err(|e| EngineError::IoError { reason: e.to_string() })?;

    // If we sliced into the middle of a multi-byte UTF-8 sequence, skip continuation bytes.
    let mut offset = 0usize;
    if start > 0 {
        while offset < buf.len() && (buf[offset] & 0b1100_0000) == 0b1000_0000 {
            offset += 1;
        }
    }
    Ok(String::from_utf8_lossy(&buf[offset..]).into_owned())
}

// Zero-dependency pure-Rust FIPS 180-4 SHA-256 for offline model and backup integrity verification.
const SHA256_K: [u32; 64] = [
    0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5, 0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3,
    0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174, 0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
    0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967, 0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13,
    0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85, 0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
    0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3, 0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208,
    0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2,
];

struct Sha256 {
    state: [u32; 8],
    buf: [u8; 64],
    buf_len: usize,
    total_len: u64,
}

impl Sha256 {
    fn new() -> Self {
        Self {
            state: [0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a, 0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19],
            buf: [0u8; 64],
            buf_len: 0,
            total_len: 0,
        }
    }

    fn compress(state: &mut [u32; 8], block: &[u8; 64]) {
        let mut w = [0u32; 64];
        for (i, chunk) in block.chunks_exact(4).enumerate() {
            w[i] = u32::from_be_bytes([chunk[0], chunk[1], chunk[2], chunk[3]]);
        }
        for i in 16..64 {
            let s0 = w[i - 15].rotate_right(7) ^ w[i - 15].rotate_right(18) ^ (w[i - 15] >> 3);
            let s1 = w[i - 2].rotate_right(17) ^ w[i - 2].rotate_right(19) ^ (w[i - 2] >> 10);
            w[i] = w[i - 16].wrapping_add(s0).wrapping_add(w[i - 7]).wrapping_add(s1);
        }
        let [mut a, mut b, mut c, mut d, mut e, mut f, mut g, mut h] = *state;
        for i in 0..64 {
            let s1 = e.rotate_right(6) ^ e.rotate_right(11) ^ e.rotate_right(25);
            let ch = (e & f) ^ ((!e) & g);
            let temp1 = h.wrapping_add(s1).wrapping_add(ch).wrapping_add(SHA256_K[i]).wrapping_add(w[i]);
            let s0 = a.rotate_right(2) ^ a.rotate_right(13) ^ a.rotate_right(22);
            let maj = (a & b) ^ (a & c) ^ (b & c);
            let temp2 = s0.wrapping_add(maj);
            h = g;
            g = f;
            f = e;
            e = d.wrapping_add(temp1);
            d = c;
            c = b;
            b = a;
            a = temp1.wrapping_add(temp2);
        }
        state[0] = state[0].wrapping_add(a);
        state[1] = state[1].wrapping_add(b);
        state[2] = state[2].wrapping_add(c);
        state[3] = state[3].wrapping_add(d);
        state[4] = state[4].wrapping_add(e);
        state[5] = state[5].wrapping_add(f);
        state[6] = state[6].wrapping_add(g);
        state[7] = state[7].wrapping_add(h);
    }

    fn update(&mut self, mut data: &[u8]) {
        self.total_len = self.total_len.wrapping_add(data.len() as u64);
        if self.buf_len > 0 {
            let take = (64 - self.buf_len).min(data.len());
            self.buf[self.buf_len..self.buf_len + take].copy_from_slice(&data[..take]);
            self.buf_len += take;
            data = &data[take..];
            if self.buf_len == 64 {
                Self::compress(&mut self.state, &self.buf);
                self.buf_len = 0;
            }
        }
        while data.len() >= 64 {
            let block: &[u8; 64] = data[..64].try_into().unwrap();
            Self::compress(&mut self.state, block);
            data = &data[64..];
        }
        if !data.is_empty() {
            self.buf[..data.len()].copy_from_slice(data);
            self.buf_len = data.len();
        }
    }

    fn finalize_hex(mut self) -> String {
        let bit_len = self.total_len.wrapping_mul(8);
        self.buf[self.buf_len] = 0x80;
        self.buf_len += 1;
        if self.buf_len > 56 {
            self.buf[self.buf_len..64].fill(0);
            Self::compress(&mut self.state, &self.buf);
            self.buf_len = 0;
        }
        self.buf[self.buf_len..56].fill(0);
        self.buf[56..64].copy_from_slice(&bit_len.to_be_bytes());
        Self::compress(&mut self.state, &self.buf);
        let mut hex = String::with_capacity(64);
        for word in self.state {
            for b in word.to_be_bytes() {
                use std::fmt::Write;
                let _ = write!(&mut hex, "{b:02x}");
            }
        }
        hex
    }
}

/// Computes lowercase hex SHA-256 of an in-memory byte slice.
pub fn sha256_hex(data: &[u8]) -> String {
    let mut hasher = Sha256::new();
    hasher.update(data);
    hasher.finalize_hex()
}

/// Streams a file through SHA-256 in 64 KiB chunks so multi-GB model files use constant memory.
pub fn sha256_file_hex(path_str: &str) -> Result<String, EngineError> {
    let mut file = OpenOptions::new().read(true).open(path_str).map_err(|e| EngineError::IoError { reason: e.to_string() })?;
    let mut hasher = Sha256::new();
    let mut buf = vec![0u8; 65536];
    loop {
        let n = file.read(&mut buf).map_err(|e| EngineError::IoError { reason: e.to_string() })?;
        if n == 0 {
            break;
        }
        hasher.update(&buf[..n]);
    }
    Ok(hasher.finalize_hex())
}
