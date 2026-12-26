use crate::ValueSeriesStats;

/// Mirrors Box `Model.kt`'s `NORMALIZE_NAME_REGEX = Regex("[^a-zA-Z0-9]")`.
pub fn normalize_model_name(name: &str) -> String {
    name.chars().map(|c| if c.is_ascii_alphanumeric() { c } else { '_' }).collect()
}

/// Builds a HuggingFace resolve download URL, rejecting path traversal or control characters.
pub fn build_hf_download_url(model_id: &str, commit_hash: &str, model_file: &str) -> Option<String> {
    let mid = model_id.trim().trim_matches('/');
    let hash = commit_hash.trim().trim_matches('/');
    let file = model_file.trim().trim_start_matches('/');
    if mid.is_empty() || hash.is_empty() || file.is_empty() {
        return None;
    }
    let bad = |s: &str| s.contains("..") || s.chars().any(|c| c.is_control() || c.is_whitespace() || c == '\\');
    if bad(mid) || bad(hash) || bad(file) || hash.contains('/') {
        return None;
    }
    Some(format!("https://huggingface.co/{mid}/resolve/{hash}/{file}?download=true"))
}

/// Remaps an allowlist description for Pixel 10 branding (`NPU` -> `TPU`, word-boundary safe).
pub fn remap_description_for_device(description: &str, is_pixel_10: bool) -> String {
    if !is_pixel_10 {
        return description.to_string();
    }
    replace_word_exact(description, "NPU", "TPU")
}

/// Remaps comma-separated accelerator labels (`cpu,gpu,npu`) for Pixel 10 (`npu`->`tpu`, drops `gpu`).
pub fn remap_accelerators_for_device(accelerators_csv: &str, is_pixel_10: bool) -> Vec<String> {
    let mut out = Vec::new();
    for raw in accelerators_csv.split(',') {
        let mut item = raw.trim().to_ascii_lowercase();
        if is_pixel_10 && item == "npu" {
            item = "tpu".to_string();
        }
        if is_pixel_10 && item == "gpu" {
            continue;
        }
        if matches!(item.as_str(), "cpu" | "gpu" | "npu" | "tpu") && !out.contains(&item) {
            out.push(item);
        }
    }
    out
}

fn replace_word_exact(input: &str, target: &str, replacement: &str) -> String {
    let mut out = String::with_capacity(input.len());
    let bytes = input.as_bytes();
    let tbytes = target.as_bytes();
    let mut i = 0;
    while i < bytes.len() {
        if i + tbytes.len() <= bytes.len() && &bytes[i..i + tbytes.len()] == tbytes {
            let prev_is_word = input[..i].chars().next_back().is_some_and(|c| c.is_alphanumeric() || c == '_');
            let next_is_word = input[i + tbytes.len()..].chars().next().is_some_and(|c| c.is_alphanumeric() || c == '_');
            if !prev_is_word && !next_is_word {
                out.push_str(replacement);
                i += tbytes.len();
                continue;
            }
        }
        if let Some(ch) = input[i..].chars().next() {
            out.push(ch);
            i += ch.len_utf8();
        } else {
            break;
        }
    }
    out
}

fn extract_generation(haystack: &str, prefix: &str) -> u32 {
    let mut rest = haystack;
    while let Some(idx) = rest.find(prefix) {
        let after = &rest[idx + prefix.len()..];
        let mut chars = after.chars().peekable();
        // Require at least one whitespace separator (e.g., "pixel 9", "tensor g4").
        let mut saw_space = false;
        while matches!(chars.peek(), Some(c) if c.is_whitespace()) {
            saw_space = true;
            chars.next();
        }
        if saw_space {
            if prefix == "tensor" && matches!(chars.peek(), Some('g')) {
                chars.next();
            }
            let digits: String = chars.take_while(|c| c.is_ascii_digit()).collect();
            if let Ok(gen) = digits.parse::<u32>() {
                return gen;
            }
        }
        rest = &rest[idx + prefix.len()..];
    }
    0
}

/// Ported from `kernel-tester-x/gallery` `HardwareUtils.isOldMaliGpu`.
pub fn is_old_mali_gpu(hardware: &str, board: &str, soc_model: &str, model: &str) -> bool {
    let lower_model = model.to_ascii_lowercase();
    let lower_soc = soc_model.to_ascii_lowercase();
    if extract_generation(&lower_model, "pixel") >= 9 || extract_generation(&lower_soc, "tensor") >= 4 {
        return false;
    }
    let combined = format!("{} {} {}", hardware.to_ascii_lowercase(), board.to_ascii_lowercase(), lower_soc);
    combined.contains("exynos") || combined.contains("mali")
}

/// Ported from `kernel-tester-x/gallery` `HardwareUtils.isTensorG3OrHigher`.
pub fn is_tensor_g3_or_higher(soc_model: &str, model: &str) -> bool {
    let lower_model = model.to_ascii_lowercase();
    let lower_soc = soc_model.to_ascii_lowercase();
    extract_generation(&lower_model, "pixel") >= 8 || extract_generation(&lower_soc, "tensor") >= 3
}

/// Mirrors Box `ui/common/Utils.kt` `Long.humanReadableSize`.
pub fn format_bytes_human(bytes: u64, si: bool, extra_decimal_for_gb_and_above: bool) -> String {
    let unit: f64 = if si { 1000.0 } else { 1024.0 };
    if (bytes as f64) < unit {
        return format!("{bytes} B");
    }
    let exp = ((bytes as f64).ln() / unit.ln()).floor() as usize;
    let prefixes = if si { "kMGTPE" } else { "KMGTPE" };
    let idx = exp.saturating_sub(1).min(prefixes.len() - 1);
    let prefix = prefixes.as_bytes()[idx] as char;
    let value = (bytes as f64) / unit.powi((idx + 1) as i32);
    let decimals = if extra_decimal_for_gb_and_above && prefix != 'k' && prefix != 'K' && prefix != 'M' { 2 } else { 1 };
    let unit_suffix = if si { format!("{prefix}B") } else { format!("{prefix}iB") };
    format!("{value:.decimals$} {unit_suffix}")
}

/// Mirrors Box `ui/common/Utils.kt` `Float.humanReadableDuration`.
pub fn format_duration_human(ms: f32) -> String {
    if !ms.is_finite() || ms < 0.0 {
        return "0.0 s".to_string();
    }
    if ms < 1000.0 {
        return format!("{ms} ms");
    }
    let secs = ms / 1000.0;
    if secs < 60.0 {
        return format!("{secs:.1} s");
    }
    let mins = secs / 60.0;
    if mins < 60.0 {
        return format!("{mins:.1} min");
    }
    let hours = mins / 60.0;
    format!("{hours:.1} h")
}

/// Mirrors Box `ui/common/Utils.kt` `Long.formatToHourMinSecond`.
pub fn format_hms(ms: i64) -> String {
    if ms < 0 {
        return "-".to_string();
    }
    let seconds = ms / 1000;
    let hours = seconds / 3600;
    let minutes = (seconds % 3600) / 60;
    let rem_sec = seconds % 60;
    let mut parts = Vec::new();
    if hours > 0 {
        parts.push(format!("{hours} h"));
    }
    if minutes > 0 {
        parts.push(format!("{minutes} min"));
    }
    if rem_sec > 0 || parts.is_empty() {
        parts.push(format!("{rem_sec} sec"));
    }
    parts.join(" ")
}

/// Computes benchmark statistics (mirrors `BenchmarkViewModel.calculateValueSeries` plus p95).
pub fn compute_value_series(values: &[f64]) -> ValueSeriesStats {
    let finite: Vec<f64> = values.iter().copied().filter(|v| v.is_finite()).collect();
    if finite.is_empty() {
        return ValueSeriesStats { count: 0, min: 0.0, max: 0.0, avg: 0.0, median: 0.0, pct25: 0.0, pct75: 0.0, pct95: 0.0 };
    }
    let mut sorted = finite.clone();
    sorted.sort_by(|a, b| a.partial_cmp(b).unwrap_or(std::cmp::Ordering::Equal));
    let min = sorted[0];
    let max = sorted[sorted.len() - 1];
    let avg = finite.iter().sum::<f64>() / finite.len() as f64;
    let pct = |p: f64| -> f64 {
        if sorted.len() == 1 {
            return sorted[0];
        }
        let idx = p * (sorted.len() - 1) as f64;
        let lo = idx.floor() as usize;
        let hi = idx.ceil() as usize;
        if lo == hi {
            sorted[lo]
        } else {
            let w = idx - lo as f64;
            sorted[lo] * (1.0 - w) + sorted[hi] * w
        }
    };
    ValueSeriesStats { count: sorted.len() as u32, min, max, avg, median: pct(0.5), pct25: pct(0.25), pct75: pct(0.75), pct95: pct(0.95) }
}
