//! Pure-Rust application settings, Minimal Studio Liquid Glass design tokens,
//! and clamped inference configuration shared across Android and pure-Rust UIs.

use serde::{Deserialize, Serialize};

/// Visual theme mode for Minimal Studio Liquid Glass.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, uniffi::Enum)]
pub enum ThemeMode {
    DarkObsidian,
    LightChalk,
    SystemAdaptive,
}

/// Authoritative Minimal Studio Liquid Glass color and geometry tokens.
///
/// Colors are encoded as `0xAARRGGBB` unsigned 32-bit integers so both
/// Jetpack Compose (`Color(argb)`) and pure-Rust GPU renderers consume the
/// exact same palette without drift.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize, uniffi::Record)]
pub struct LiquidGlassTokens {
    pub canvas_argb: u32,
    pub surface_glass_argb: u32,
    pub surface_elevated_argb: u32,
    pub hairline_rim_argb: u32,
    pub ink_primary_argb: u32,
    pub ink_secondary_argb: u32,
    pub accent_terracotta_argb: u32,
    pub outer_radius_dp: f32,
    pub card_padding_dp: f32,
    pub inner_radius_dp: f32,
    pub glass_blur_dp: f32,
    pub refraction_index: f32,
}

/// Persisted Box application settings validated and clamped in Rust.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize, uniffi::Record)]
pub struct AppSettings {
    pub theme_mode: ThemeMode,
    pub lock_120hz: bool,
    pub reduce_transparency: bool,
    pub biometric_lock_enabled: bool,
    pub flag_secure_enabled: bool,
    pub cpu_threads: u32,
    pub context_length: u32,
    pub temperature: f32,
    pub top_p: f32,
    pub token_coalesce_ms: u32,
    pub enable_gpu_shader_cache: bool,
    pub use_mmap: bool,
}

/// Returns the default Box v1.2 settings tuned for 8 GB / 120 Hz Android phones.
pub fn default_app_settings() -> AppSettings {
    AppSettings {
        theme_mode: ThemeMode::DarkObsidian,
        lock_120hz: true,
        reduce_transparency: false,
        biometric_lock_enabled: false,
        flag_secure_enabled: true,
        cpu_threads: 4,
        context_length: 4096,
        temperature: 0.7,
        top_p: 0.92,
        token_coalesce_ms: 28,
        enable_gpu_shader_cache: true,
        use_mmap: true,
    }
}

/// Clamps every numeric setting into safe runtime bounds.
pub fn sanitize_settings(mut settings: AppSettings) -> AppSettings {
    settings.cpu_threads = settings.cpu_threads.clamp(1, 8);
    settings.context_length = settings.context_length.clamp(1024, 8192);
    settings.temperature = settings.temperature.clamp(0.0, 2.0);
    settings.top_p = settings.top_p.clamp(0.1, 1.0);
    settings.token_coalesce_ms = settings.token_coalesce_ms.clamp(16, 80);
    settings
}

/// Serializes validated settings into compact JSON for local persistence.
pub fn settings_to_json(settings: AppSettings) -> String {
    let clean = sanitize_settings(settings);
    serde_json::to_string_pretty(&clean).unwrap_or_else(|_| "{}".to_string())
}

/// Parses settings JSON and safely falls back to defaults on corruption.
pub fn settings_from_json(raw_json: &str) -> AppSettings {
    match serde_json::from_str::<AppSettings>(raw_json) {
        Ok(parsed) => sanitize_settings(parsed),
        Err(_) => default_app_settings(),
    }
}

/// Computes the exact concentric inner border radius (`outer - padding`, floored at 4 dp).
pub fn concentric_inner_radius(outer_radius_dp: f32, padding_dp: f32) -> f32 {
    (outer_radius_dp - padding_dp).max(4.0)
}

/// Returns the authoritative Artefact Liquid Glass design tokens for dark or
/// light mode (matching `#100E0D` obsidian / `#1A1715` glass / `#E5D8D3` chalk /
/// `#C48A6A` terracotta).
pub fn liquid_glass_tokens(dark_mode: bool, reduce_transparency: bool) -> LiquidGlassTokens {
    let outer_radius_dp = 24.0;
    let card_padding_dp = 12.0;
    let inner_radius_dp = concentric_inner_radius(outer_radius_dp, card_padding_dp);

    if dark_mode {
        LiquidGlassTokens {
            canvas_argb: 0xFF100E0D,
            surface_glass_argb: if reduce_transparency { 0xFF1A1715 } else { 0xD91A1715 },
            surface_elevated_argb: if reduce_transparency { 0xFF25201D } else { 0xE625201D },
            hairline_rim_argb: 0x2EE5D8D3,
            ink_primary_argb: 0xFFE5D8D3,
            ink_secondary_argb: 0xFFA89C96,
            accent_terracotta_argb: 0xFFC48A6A,
            outer_radius_dp,
            card_padding_dp,
            inner_radius_dp,
            glass_blur_dp: if reduce_transparency { 0.0 } else { 18.0 },
            refraction_index: if reduce_transparency { 1.0 } else { 1.18 },
        }
    } else {
        LiquidGlassTokens {
            canvas_argb: 0xFFF7F4F1,
            surface_glass_argb: if reduce_transparency { 0xFFFFFFFF } else { 0xDCFFFFFF },
            surface_elevated_argb: if reduce_transparency { 0xFFEFEAE5 } else { 0xE8EFEAE5 },
            hairline_rim_argb: 0x241A1715,
            ink_primary_argb: 0xFF1A1715,
            ink_secondary_argb: 0xFF6B625C,
            accent_terracotta_argb: 0xFFB07252,
            outer_radius_dp,
            card_padding_dp,
            inner_radius_dp,
            glass_blur_dp: if reduce_transparency { 0.0 } else { 16.0 },
            refraction_index: if reduce_transparency { 1.0 } else { 1.14 },
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn sanitizes_out_of_range_settings_and_roundtrips_json() {
        let mut s = default_app_settings();
        s.cpu_threads = 99;
        s.context_length = 64;
        s.temperature = 9.5;
        let json = settings_to_json(s);
        let loaded = settings_from_json(&json);
        assert_eq!(loaded.cpu_threads, 8);
        assert_eq!(loaded.context_length, 1024);
        assert_eq!(loaded.temperature, 2.0);
    }

    #[test]
    fn invalid_json_falls_back_to_moto_g45_defaults() {
        let fallback = settings_from_json("{corrupt");
        assert_eq!(fallback.cpu_threads, 4);
        assert_eq!(fallback.token_coalesce_ms, 28);
        assert!(fallback.lock_120hz);
    }

    #[test]
    fn liquid_glass_tokens_preserve_concentric_geometry_and_palette() {
        let dark = liquid_glass_tokens(true, false);
        assert_eq!(dark.canvas_argb, 0xFF100E0D);
        assert_eq!(dark.accent_terracotta_argb, 0xFFC48A6A);
        assert_eq!(dark.inner_radius_dp, dark.outer_radius_dp - dark.card_padding_dp);

        let solid = liquid_glass_tokens(true, true);
        assert_eq!(solid.glass_blur_dp, 0.0);
        assert_eq!(solid.refraction_index, 1.0);
    }
}
