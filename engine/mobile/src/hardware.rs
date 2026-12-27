//! On-device Android hardware profiler and inference tuning engine.
//!
//! Computes optimal thread counts, context window clamps, mmap/mlock flags,
//! KV-cache memory budgets, and 120 Hz UI token-coalescing cadence for
//! heterogeneous ARM big.LITTLE SoCs (such as Snapdragon 6s Gen 3 on Moto G45 5G).

use serde::{Deserialize, Serialize};

/// Thermal headroom state reported by Android `PowerManager` / thermal API.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, uniffi::Enum)]
pub enum ThermalState {
    Nominal,
    Light,
    Moderate,
    Severe,
    Critical,
}

/// Target inference runtime backend.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, uniffi::Enum)]
pub enum RuntimeBackend {
    LiteRtLm,
    LlamaCppGguf,
    WhisperCpp,
    StableDiffusion,
    PureRust,
}

/// Hardware capabilities of the host Android device.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct DeviceHardwareProfile {
    pub soc_name: String,
    pub total_ram_mb: u32,
    pub available_ram_mb: u32,
    pub total_cores: u32,
    pub performance_cores: u32,
    pub display_refresh_hz: u32,
    pub has_adreno_opencl: bool,
    pub supports_16kb_pages: bool,
}

/// Computed execution plan for smooth, thermally safe local inference.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct InferenceTuningPlan {
    pub cpu_threads: u32,
    pub batch_size: u32,
    pub context_length: u32,
    pub use_mmap: bool,
    pub use_mlock: bool,
    pub enable_gpu_cache: bool,
    pub token_coalesce_ms: u32,
    pub init_poll_interval_ms: u32,
    pub max_model_bytes_mb: u32,
    pub recommended_quant: String,
    pub advisory: String,
}

/// Memory budget breakdown for a single active model + KV cache.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct MemoryBudget {
    pub total_ram_mb: u32,
    pub os_reserve_mb: u32,
    pub ui_and_runtime_mb: u32,
    pub kv_cache_budget_mb: u32,
    pub max_weights_mb: u32,
    pub fits_comfortably: bool,
}

/// Detects whether the SoC string corresponds to a known mid-range Qualcomm
/// big.LITTLE chip (such as Snapdragon 6s Gen 3 / SM6375 / Moto G45 5G).
pub fn is_midrange_snapdragon(soc_name: &str) -> bool {
    let lower = soc_name.to_ascii_lowercase();
    lower.contains("6s gen 3")
        || lower.contains("sm6375")
        || lower.contains("695")
        || lower.contains("6 gen 1")
        || lower.contains("7s gen 2")
        || lower.contains("moto g45")
        || lower.contains("adreno 619")
}

/// Returns the preset profile for the Motorola Moto G45 5G (8 GB RAM, 120 Hz).
pub fn moto_g45_profile() -> DeviceHardwareProfile {
    DeviceHardwareProfile {
        soc_name: "Snapdragon 6s Gen 3 (SM6375 / Adreno 619)".to_string(),
        total_ram_mb: 8192,
        available_ram_mb: 4400,
        total_cores: 8,
        performance_cores: 2,
        display_refresh_hz: 120,
        has_adreno_opencl: true,
        supports_16kb_pages: true,
    }
}

/// Calculates optimal CPU thread count for big.LITTLE ARM topologies.
///
/// Over-subscribing all 8 cores on 2+6 mobile SoCs increases cache thrashing,
/// thermal throttling, and UI jank on 120 Hz displays. Capping threads near
/// `performance_cores + 2` keeps memory bandwidth saturated without starving
/// Android's RenderThread.
pub fn optimal_thread_count(profile: &DeviceHardwareProfile, thermal: ThermalState) -> u32 {
    let base = if is_midrange_snapdragon(&profile.soc_name) && profile.total_cores == 8 {
        4
    } else if profile.performance_cores > 0 {
        (profile.performance_cores + 2).min(profile.total_cores.saturating_sub(2).max(1))
    } else {
        (profile.total_cores / 2).clamp(2, 6)
    };

    let scaled = match thermal {
        ThermalState::Nominal => base,
        ThermalState::Light => base.min(4),
        ThermalState::Moderate => base.saturating_sub(1).max(2),
        ThermalState::Severe => 2,
        ThermalState::Critical => 1,
    };

    scaled.clamp(1, profile.total_cores.max(1))
}

/// Computes the safe context window length clamped to `[1024, 8192]` based on
/// total RAM, available RAM, and thermal state.
pub fn optimal_context_length(profile: &DeviceHardwareProfile, thermal: ThermalState, requested: u32) -> u32 {
    let ceiling = if profile.total_ram_mb >= 12288 {
        8192
    } else if profile.total_ram_mb >= 7680 {
        if profile.available_ram_mb >= 3500 {
            4096
        } else {
            2048
        }
    } else if profile.total_ram_mb >= 5632 {
        2048
    } else {
        1024
    };

    let thermal_cap = match thermal {
        ThermalState::Nominal | ThermalState::Light => ceiling,
        ThermalState::Moderate => ceiling.min(2048),
        ThermalState::Severe | ThermalState::Critical => 1024,
    };

    let target = if requested == 0 { thermal_cap } else { requested.min(thermal_cap) };
    target.clamp(1024, 8192)
}

/// Computes the UI token-stream coalescing window in milliseconds so Compose
/// recompositions align smoothly with the display refresh rate without dropping
/// frames during high-speed token generation.
pub fn optimal_token_coalesce_ms(display_refresh_hz: u32, thermal: ThermalState) -> u32 {
    let base = if display_refresh_hz >= 120 {
        28
    } else if display_refresh_hz >= 90 {
        33
    } else {
        48
    };

    match thermal {
        ThermalState::Nominal | ThermalState::Light => base,
        ThermalState::Moderate => base + 12,
        ThermalState::Severe | ThermalState::Critical => base + 24,
    }
}

/// Calculates a detailed RAM budget for a candidate model size and context.
pub fn compute_memory_budget(profile: &DeviceHardwareProfile, model_size_mb: u32, context_length: u32) -> MemoryBudget {
    let os_reserve_mb = (profile.total_ram_mb / 4).clamp(1200, 2600);
    let ui_and_runtime_mb = if profile.display_refresh_hz >= 120 { 480 } else { 380 };
    // Approximate KV cache footprint: ~96 MB per 4096 tokens for 3B-4B models.
    let kv_cache_budget_mb = ((context_length as u64 * 96) / 4096).max(32) as u32;
    let usable_total = profile.total_ram_mb.saturating_sub(os_reserve_mb + ui_and_runtime_mb);
    let effective_available = profile.available_ram_mb.min(usable_total);
    let max_weights_mb = effective_available.saturating_sub(kv_cache_budget_mb);
    let fits_comfortably = model_size_mb <= max_weights_mb;

    MemoryBudget { total_ram_mb: profile.total_ram_mb, os_reserve_mb, ui_and_runtime_mb, kv_cache_budget_mb, max_weights_mb, fits_comfortably }
}

/// Builds a complete inference tuning plan for a host device, backend, and
/// current thermal condition.
pub fn build_tuning_plan(
    profile: &DeviceHardwareProfile,
    backend: RuntimeBackend,
    thermal: ThermalState,
    requested_context: u32,
) -> InferenceTuningPlan {
    let cpu_threads = optimal_thread_count(profile, thermal);
    let context_length = optimal_context_length(profile, thermal, requested_context);
    let token_coalesce_ms = optimal_token_coalesce_ms(profile.display_refresh_hz, thermal);
    let budget = compute_memory_budget(profile, 0, context_length);

    let batch_size = match backend {
        RuntimeBackend::LlamaCppGguf => match thermal {
            ThermalState::Nominal => {
                if profile.total_ram_mb >= 7680 {
                    256
                } else {
                    128
                }
            }
            ThermalState::Light => 128,
            ThermalState::Moderate => 64,
            ThermalState::Severe | ThermalState::Critical => 32,
        },
        RuntimeBackend::LiteRtLm => 128,
        RuntimeBackend::WhisperCpp => 64,
        RuntimeBackend::StableDiffusion => 1,
        RuntimeBackend::PureRust => 16,
    };

    let use_mmap = matches!(backend, RuntimeBackend::LlamaCppGguf | RuntimeBackend::WhisperCpp);
    // Avoid mlock on Android to prevent LMKD from killing the process under pressure.
    let use_mlock = false;
    let enable_gpu_cache = profile.has_adreno_opencl && matches!(backend, RuntimeBackend::LiteRtLm);

    let recommended_quant = if budget.max_weights_mb >= 4500 {
        "Q4_K_M / Q6_K (up to 7B)".to_string()
    } else if budget.max_weights_mb >= 2400 {
        "Q4_K_M / INT4 (2B–4B optimal)".to_string()
    } else if budget.max_weights_mb >= 1200 {
        "Q4_0 / Q4_K_S (1B–2B optimal)".to_string()
    } else {
        "Q4_0 / INT4 (<= 1B compact)".to_string()
    };

    let advisory = match thermal {
        ThermalState::Nominal => {
            format!("{} threads, {} ctx, {} ms 120Hz-safe stream coalescing, mmap={}", cpu_threads, context_length, token_coalesce_ms, use_mmap)
        }
        ThermalState::Light => "Light thermal load: capping threads to preserve steady token speed.".to_string(),
        ThermalState::Moderate => "Moderate heat: reduced batch size and context to avoid sudden throttling.".to_string(),
        ThermalState::Severe | ThermalState::Critical => {
            "High device temperature: throttled to minimum threads and 1024 context for safety.".to_string()
        }
    };

    InferenceTuningPlan {
        cpu_threads,
        batch_size,
        context_length,
        use_mmap,
        use_mlock,
        enable_gpu_cache,
        token_coalesce_ms,
        init_poll_interval_ms: 25,
        max_model_bytes_mb: budget.max_weights_mb,
        recommended_quant,
        advisory,
    }
}

/// Estimates sustained tokens/second range (min, max) for a parameter count
/// (in billions, scaled by 10, e.g. 27 = 2.7B) on the given hardware profile.
pub fn estimate_toks_per_sec_x10(profile: &DeviceHardwareProfile, params_b_x10: u32, is_q4: bool) -> (u32, u32) {
    let params = params_b_x10.max(5) as f32 / 10.0;
    // Rough effective memory bandwidth in GB/s for mobile LPDDR4X / LPDDR5.
    let bw_gb_s = if profile.total_ram_mb >= 12288 {
        42.0
    } else if is_midrange_snapdragon(&profile.soc_name) {
        17.0
    } else if profile.total_ram_mb >= 7680 {
        22.0
    } else {
        12.0
    };
    let bytes_per_param = if is_q4 { 0.56 } else { 1.05 };
    let model_gb = (params * bytes_per_param).max(0.25);
    let theoretical = bw_gb_s / model_gb;
    let low = (theoretical * 0.42).clamp(1.0, 95.0);
    let high = (theoretical * 0.68).clamp(low + 0.5, 130.0);
    ((low * 10.0).round() as u32, (high * 10.0).round() as u32)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn moto_g45_tuning_matches_release_defaults() {
        let profile = moto_g45_profile();
        let plan = build_tuning_plan(&profile, RuntimeBackend::LlamaCppGguf, ThermalState::Nominal, 0);
        assert_eq!(plan.cpu_threads, 4);
        assert_eq!(plan.context_length, 4096);
        assert_eq!(plan.token_coalesce_ms, 28);
        assert_eq!(plan.init_poll_interval_ms, 25);
        assert!(plan.use_mmap);
        assert!(!plan.use_mlock);
        assert!(!plan.enable_gpu_cache);
    }

    #[test]
    fn litert_enables_adreno_opencl_cache() {
        let profile = moto_g45_profile();
        let plan = build_tuning_plan(&profile, RuntimeBackend::LiteRtLm, ThermalState::Nominal, 4096);
        assert!(plan.enable_gpu_cache);
        assert!(!plan.use_mmap);
    }

    #[test]
    fn severe_thermal_throttles_threads_and_context() {
        let profile = moto_g45_profile();
        let plan = build_tuning_plan(&profile, RuntimeBackend::LlamaCppGguf, ThermalState::Severe, 8192);
        assert_eq!(plan.cpu_threads, 2);
        assert_eq!(plan.context_length, 1024);
        assert!(plan.token_coalesce_ms > 28);
    }

    #[test]
    fn memory_budget_flags_oversized_models() {
        let profile = moto_g45_profile();
        let ok = compute_memory_budget(&profile, 2200, 4096);
        let too_big = compute_memory_budget(&profile, 6500, 4096);
        assert!(ok.fits_comfortably);
        assert!(!too_big.fits_comfortably);
    }

    #[test]
    fn tok_s_estimator_scales_inversely_with_model_size() {
        let profile = moto_g45_profile();
        let (small_lo, small_hi) = estimate_toks_per_sec_x10(&profile, 15, true);
        let (large_lo, large_hi) = estimate_toks_per_sec_x10(&profile, 70, true);
        assert!(small_lo > large_lo);
        assert!(small_hi > large_hi);
    }
}
