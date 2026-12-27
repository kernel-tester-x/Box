//! Zero-network local inference telemetry, rolling percentile calculator,
//! and device benchmark diagnostics for Box.

use serde::{Deserialize, Serialize};

/// A single local generation measurement.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize, uniffi::Record)]
pub struct GenerationSample {
    pub model_name: String,
    pub backend: String,
    pub prompt_tokens: u32,
    pub generated_tokens: u32,
    pub ttft_ms: u32,
    pub total_ms: u32,
    pub peak_ram_mb: u32,
}

/// Aggregated local performance metrics across a set of samples.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize, uniffi::Record)]
pub struct BenchmarkSummary {
    pub sample_count: u32,
    pub avg_ttft_ms: u32,
    pub p50_tok_per_sec: f32,
    pub p95_tok_per_sec: f32,
    pub peak_ram_mb: u32,
    pub total_tokens_generated: u64,
}

/// Computes tokens/sec for a single generation sample.
pub fn sample_tokens_per_sec(sample: &GenerationSample) -> f32 {
    if sample.generated_tokens == 0 {
        return 0.0;
    }
    let decode_ms = sample.total_ms.saturating_sub(sample.ttft_ms).max(1);
    (sample.generated_tokens as f32) * 1000.0 / (decode_ms as f32)
}

fn percentile_sorted(sorted: &[f32], p: f32) -> f32 {
    if sorted.is_empty() {
        return 0.0;
    }
    if sorted.len() == 1 {
        return sorted[0];
    }
    let idx_f = p.clamp(0.0, 1.0) * ((sorted.len() - 1) as f32);
    let lo = idx_f.floor() as usize;
    let hi = idx_f.ceil() as usize;
    let frac = idx_f - (lo as f32);
    sorted[lo] * (1.0 - frac) + sorted[hi] * frac
}

/// Aggregates TTFT, p50/p95 decode speed, and peak RAM across local samples.
pub fn summarize_benchmarks(samples: &[GenerationSample]) -> BenchmarkSummary {
    if samples.is_empty() {
        return BenchmarkSummary {
            sample_count: 0,
            avg_ttft_ms: 0,
            p50_tok_per_sec: 0.0,
            p95_tok_per_sec: 0.0,
            peak_ram_mb: 0,
            total_tokens_generated: 0,
        };
    }

    let mut speeds: Vec<f32> = samples.iter().map(sample_tokens_per_sec).collect();
    speeds.sort_by(|a, b| a.total_cmp(b));

    let ttft_sum: u64 = samples.iter().map(|s| s.ttft_ms as u64).sum();
    let peak_ram_mb = samples.iter().map(|s| s.peak_ram_mb).max().unwrap_or(0);
    let total_tokens_generated: u64 = samples.iter().map(|s| s.generated_tokens as u64).sum();

    BenchmarkSummary {
        sample_count: samples.len() as u32,
        avg_ttft_ms: (ttft_sum / (samples.len() as u64)) as u32,
        p50_tok_per_sec: (percentile_sorted(&speeds, 0.50) * 10.0).round() / 10.0,
        p95_tok_per_sec: (percentile_sorted(&speeds, 0.95) * 10.0).round() / 10.0,
        peak_ram_mb,
        total_tokens_generated,
    }
}

/// Formats a compact single-block local diagnostic report suitable for sharing
/// in GitHub bug reports (contains zero private chat text or paths).
pub fn format_diagnostic_report(device_name: &str, app_version: &str, summary: &BenchmarkSummary) -> String {
    format!(
        "Box v{} Local Benchmark ({})\n- Runs: {} ({} tokens generated)\n- Avg TTFT: {} ms\n- Decode speed: p50 {:.1} tok/s | p95 {:.1} tok/s\n- Peak RAM: {} MB",
        app_version,
        device_name,
        summary.sample_count,
        summary.total_tokens_generated,
        summary.avg_ttft_ms,
        summary.p50_tok_per_sec,
        summary.p95_tok_per_sec,
        summary.peak_ram_mb
    )
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn computes_percentiles_and_report() {
        let samples = vec![
            GenerationSample {
                model_name: "qwen-2.5-3b".into(),
                backend: "llama.cpp".into(),
                prompt_tokens: 120,
                generated_tokens: 100,
                ttft_ms: 400,
                total_ms: 10400,
                peak_ram_mb: 2650,
            },
            GenerationSample {
                model_name: "qwen-2.5-3b".into(),
                backend: "llama.cpp".into(),
                prompt_tokens: 80,
                generated_tokens: 120,
                ttft_ms: 300,
                total_ms: 8300,
                peak_ram_mb: 2710,
            },
        ];
        let summary = summarize_benchmarks(&samples);
        assert_eq!(summary.sample_count, 2);
        assert_eq!(summary.avg_ttft_ms, 350);
        assert_eq!(summary.peak_ram_mb, 2710);
        assert_eq!(summary.total_tokens_generated, 220);
        assert!(summary.p50_tok_per_sec >= 12.0 && summary.p50_tok_per_sec <= 13.0);

        let report = format_diagnostic_report("Moto G45 5G", "1.1.0", &summary);
        assert!(report.contains("Box v1.1.0"));
        assert!(report.contains("Moto G45 5G"));
    }
}
