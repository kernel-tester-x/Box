//! Pure-Rust GGUF binary header validator, quantization/RAM advisor, and
//! FIPS 180-4 SHA-256 model integrity verifier (zero external crypto crates).

use serde::{Deserialize, Serialize};
use std::fs::File;
use std::io::Read;
use std::path::Path;

/// Parsed GGUF v2/v3 file header summary.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct GgufHeaderInfo {
    pub valid: bool,
    pub version: u32,
    pub tensor_count: u64,
    pub metadata_kv_count: u64,
    pub error: String,
}

/// Compatibility assessment for a candidate local model file.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct ModelCompatibility {
    pub quantization: String,
    pub estimated_ram_mb: u32,
    pub fits_device: bool,
    pub tier: String,
    pub recommendation: String,
}

/// Parses the 24-byte GGUF magic/version/count header from raw bytes.
pub fn parse_gguf_header_bytes(bytes: &[u8]) -> GgufHeaderInfo {
    if bytes.len() < 24 {
        return GgufHeaderInfo {
            valid: false,
            version: 0,
            tensor_count: 0,
            metadata_kv_count: 0,
            error: "File is shorter than 24-byte GGUF header".to_string(),
        };
    }

    if &bytes[0..4] != b"GGUF" {
        return GgufHeaderInfo { valid: false, version: 0, tensor_count: 0, metadata_kv_count: 0, error: "Missing GGUF magic header".to_string() };
    }

    let version = u32::from_le_bytes([bytes[4], bytes[5], bytes[6], bytes[7]]);
    if !(2..=3).contains(&version) {
        return GgufHeaderInfo {
            valid: false,
            version,
            tensor_count: 0,
            metadata_kv_count: 0,
            error: format!("Unsupported GGUF version {}", version),
        };
    }

    let tensor_count = u64::from_le_bytes([bytes[8], bytes[9], bytes[10], bytes[11], bytes[12], bytes[13], bytes[14], bytes[15]]);
    let metadata_kv_count = u64::from_le_bytes([bytes[16], bytes[17], bytes[18], bytes[19], bytes[20], bytes[21], bytes[22], bytes[23]]);

    GgufHeaderInfo {
        valid: tensor_count > 0,
        version,
        tensor_count,
        metadata_kv_count,
        error: if tensor_count == 0 { "GGUF header declares zero tensors".to_string() } else { String::new() },
    }
}

/// Inspects a GGUF file on disk by reading only its first 24 bytes.
pub fn inspect_gguf_file(path: &Path) -> GgufHeaderInfo {
    let mut file = match File::open(path) {
        Ok(f) => f,
        Err(err) => {
            return GgufHeaderInfo {
                valid: false,
                version: 0,
                tensor_count: 0,
                metadata_kv_count: 0,
                error: format!("Unable to open GGUF file: {}", err),
            };
        }
    };
    let mut header = [0u8; 24];
    if let Err(err) = file.read_exact(&mut header) {
        return GgufHeaderInfo {
            valid: false,
            version: 0,
            tensor_count: 0,
            metadata_kv_count: 0,
            error: format!("Unable to read GGUF header: {}", err),
        };
    }
    parse_gguf_header_bytes(&header)
}

/// Detects the quantization tag embedded in a GGUF or LiteRT model filename.
pub fn detect_quantization_tag(filename: &str) -> String {
    let upper = filename.to_ascii_uppercase();
    for tag in [
        "Q2_K", "Q3_K_S", "Q3_K_M", "Q3_K_L", "Q4_0", "Q4_K_S", "Q4_K_M", "Q5_0", "Q5_K_S", "Q5_K_M", "Q6_K", "Q8_0", "IQ4_XS", "INT4", "INT8",
        "FP16", "F16",
    ] {
        if upper.contains(tag) {
            return tag.to_string();
        }
    }
    "UNKNOWN".to_string()
}

/// Evaluates whether a model of `file_size_mb` will run smoothly on a device
/// with `total_ram_mb` total RAM at the requested `context_length`.
pub fn evaluate_model_compatibility(filename: &str, file_size_mb: u32, total_ram_mb: u32, context_length: u32) -> ModelCompatibility {
    let quantization = detect_quantization_tag(filename);
    // Account for mmap working set + KV cache + runtime scratch overhead.
    let kv_mb = ((context_length as u64 * 96) / 4096).max(48) as u32;
    let runtime_overhead_mb = 420u32;
    let estimated_ram_mb = file_size_mb.saturating_add(kv_mb).saturating_add(runtime_overhead_mb);
    let safe_limit_mb = ((total_ram_mb as f32) * 0.62) as u32;
    let fits_device = estimated_ram_mb <= safe_limit_mb;

    let (tier, recommendation) = if estimated_ram_mb <= ((total_ram_mb as f32) * 0.42) as u32 {
        ("Fast", "Fits with wide RAM headroom for 120 Hz UI responsiveness.")
    } else if fits_device {
        ("Balanced", "Fits comfortably with mmap enabled; avoid locking weights in RAM.")
    } else if estimated_ram_mb <= ((total_ram_mb as f32) * 0.78) as u32 {
        ("Tight", "May trigger Android LMKD under multitasking; prefer Q4_K_M or smaller context.")
    } else {
        ("Too Large", "Exceeds safe Android memory budget; choose a smaller parameter count or Q4 quant.")
    };

    ModelCompatibility { quantization, estimated_ram_mb, fits_device, tier: tier.to_string(), recommendation: recommendation.to_string() }
}

// ============================================================================
// Pure-Rust FIPS 180-4 SHA-256 (zero external dependencies)
// ============================================================================

const SHA256_K: [u32; 64] = [
    0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5, 0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3,
    0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174, 0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
    0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967, 0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13,
    0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85, 0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
    0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3, 0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208,
    0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2,
];

/// Streaming pure-Rust SHA-256 hasher.
pub struct Sha256 {
    state: [u32; 8],
    buffer: [u8; 64],
    buf_len: usize,
    total_bits: u64,
}

impl Sha256 {
    pub fn new() -> Self {
        Self {
            state: [0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a, 0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19],
            buffer: [0u8; 64],
            buf_len: 0,
            total_bits: 0,
        }
    }

    pub fn update(&mut self, mut data: &[u8]) {
        self.total_bits = self.total_bits.wrapping_add((data.len() as u64).wrapping_mul(8));
        if self.buf_len > 0 {
            let need = 64 - self.buf_len;
            if data.len() < need {
                self.buffer[self.buf_len..self.buf_len + data.len()].copy_from_slice(data);
                self.buf_len += data.len();
                return;
            }
            self.buffer[self.buf_len..64].copy_from_slice(&data[..need]);
            let block = self.buffer;
            self.compress(&block);
            self.buf_len = 0;
            data = &data[need..];
        }
        while data.len() >= 64 {
            let mut block = [0u8; 64];
            block.copy_from_slice(&data[..64]);
            self.compress(&block);
            data = &data[64..];
        }
        if !data.is_empty() {
            self.buffer[..data.len()].copy_from_slice(data);
            self.buf_len = data.len();
        }
    }

    pub fn finalize(mut self) -> [u8; 32] {
        self.buffer[self.buf_len] = 0x80;
        self.buf_len += 1;
        if self.buf_len > 56 {
            for b in &mut self.buffer[self.buf_len..64] {
                *b = 0;
            }
            let block = self.buffer;
            self.compress(&block);
            self.buf_len = 0;
        }
        for b in &mut self.buffer[self.buf_len..56] {
            *b = 0;
        }
        self.buffer[56..64].copy_from_slice(&self.total_bits.to_be_bytes());
        let block = self.buffer;
        self.compress(&block);

        let mut out = [0u8; 32];
        for (i, word) in self.state.iter().enumerate() {
            out[i * 4..i * 4 + 4].copy_from_slice(&word.to_be_bytes());
        }
        out
    }

    fn compress(&mut self, block: &[u8; 64]) {
        let mut w = [0u32; 64];
        for i in 0..16 {
            w[i] = u32::from_be_bytes([block[i * 4], block[i * 4 + 1], block[i * 4 + 2], block[i * 4 + 3]]);
        }
        for i in 16..64 {
            let s0 = w[i - 15].rotate_right(7) ^ w[i - 15].rotate_right(18) ^ (w[i - 15] >> 3);
            let s1 = w[i - 2].rotate_right(17) ^ w[i - 2].rotate_right(19) ^ (w[i - 2] >> 10);
            w[i] = w[i - 16].wrapping_add(s0).wrapping_add(w[i - 7]).wrapping_add(s1);
        }

        let [mut a, mut b, mut c, mut d, mut e, mut f, mut g, mut h] = self.state;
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

        self.state[0] = self.state[0].wrapping_add(a);
        self.state[1] = self.state[1].wrapping_add(b);
        self.state[2] = self.state[2].wrapping_add(c);
        self.state[3] = self.state[3].wrapping_add(d);
        self.state[4] = self.state[4].wrapping_add(e);
        self.state[5] = self.state[5].wrapping_add(f);
        self.state[6] = self.state[6].wrapping_add(g);
        self.state[7] = self.state[7].wrapping_add(h);
    }
}

/// Computes lowercase hex SHA-256 digest of a byte slice.
pub fn sha256_hex(data: &[u8]) -> String {
    let mut hasher = Sha256::new();
    hasher.update(data);
    let digest = hasher.finalize();
    let mut hex = String::with_capacity(64);
    for byte in digest {
        use std::fmt::Write;
        let _ = write!(&mut hex, "{:02x}", byte);
    }
    hex
}

/// Streams a file in 64 KiB chunks to compute its SHA-256 hex digest.
pub fn sha256_file_hex(path: &Path) -> Result<String, std::io::Error> {
    let mut file = File::open(path)?;
    let mut hasher = Sha256::new();
    let mut buf = [0u8; 65536];
    loop {
        let n = file.read(&mut buf)?;
        if n == 0 {
            break;
        }
        hasher.update(&buf[..n]);
    }
    let digest = hasher.finalize();
    let mut hex = String::with_capacity(64);
    for byte in digest {
        use std::fmt::Write;
        let _ = write!(&mut hex, "{:02x}", byte);
    }
    Ok(hex)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn sha256_matches_nist_vectors() {
        assert_eq!(sha256_hex(b""), "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
        assert_eq!(sha256_hex(b"abc"), "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        assert_eq!(
            sha256_hex(b"abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq"),
            "248d6a61d20638b8e5c026930c3e6039a33ce45964ff2167f6ecedd419db06c1"
        );
    }

    #[test]
    fn parses_valid_gguf_v3_header() {
        let mut header = Vec::new();
        header.extend_from_slice(b"GGUF");
        header.extend_from_slice(&3u32.to_le_bytes());
        header.extend_from_slice(&291u64.to_le_bytes());
        header.extend_from_slice(&34u64.to_le_bytes());

        let info = parse_gguf_header_bytes(&header);
        assert!(info.valid);
        assert_eq!(info.version, 3);
        assert_eq!(info.tensor_count, 291);
        assert_eq!(info.metadata_kv_count, 34);
    }

    #[test]
    fn rejects_invalid_gguf_magic() {
        let bad = [0u8; 24];
        let info = parse_gguf_header_bytes(&bad);
        assert!(!info.valid);
        assert!(info.error.contains("magic"));
    }

    #[test]
    fn evaluates_8gb_model_compatibility() {
        let ok = evaluate_model_compatibility("Qwen2.5-3B-Instruct-Q4_K_M.gguf", 1950, 8192, 4096);
        assert_eq!(ok.quantization, "Q4_K_M");
        assert!(ok.fits_device);
        assert_eq!(ok.tier, "Fast");

        let big = evaluate_model_compatibility("Llama-3-13B-Q8_0.gguf", 12500, 8192, 4096);
        assert!(!big.fits_device);
        assert_eq!(big.tier, "Too Large");
    }
}
