//! Minimal Studio Liquid Glass theme, concentric geometry, and 120 Hz spring
//! physics solver for the pure-Rust UI engine.

use box_engine::{theme_liquid_glass_tokens, LiquidGlassTokens};
use serde::{Deserialize, Serialize};

/// Normalized RGBA color (`0.0..=1.0`) ready for `wgpu` / Vulkan / Skia shaders.
#[derive(Debug, Clone, Copy, PartialEq, Serialize, Deserialize)]
pub struct RgbaColor {
    pub r: f32,
    pub g: f32,
    pub b: f32,
    pub a: f32,
}

impl RgbaColor {
    pub fn from_argb(argb: u32) -> Self {
        let a = ((argb >> 24) & 0xFF) as f32 / 255.0;
        let r = ((argb >> 16) & 0xFF) as f32 / 255.0;
        let g = ((argb >> 8) & 0xFF) as f32 / 255.0;
        let b = (argb & 0xFF) as f32 / 255.0;
        Self { r, g, b, a }
    }
}

/// GPU-ready Minimal Studio Liquid Glass palette derived directly from `box_engine`.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct StudioTheme {
    pub dark_mode: bool,
    pub reduce_transparency: bool,
    pub canvas: RgbaColor,
    pub surface_glass: RgbaColor,
    pub surface_elevated: RgbaColor,
    pub hairline_rim: RgbaColor,
    pub ink_primary: RgbaColor,
    pub ink_secondary: RgbaColor,
    pub accent_terracotta: RgbaColor,
    pub outer_radius_dp: f32,
    pub card_padding_dp: f32,
    pub inner_radius_dp: f32,
    pub blur_radius_dp: f32,
    pub refraction_index: f32,
}

impl StudioTheme {
    pub fn from_tokens(tokens: &LiquidGlassTokens, dark_mode: bool, reduce_transparency: bool) -> Self {
        Self {
            dark_mode,
            reduce_transparency,
            canvas: RgbaColor::from_argb(tokens.canvas_argb),
            surface_glass: RgbaColor::from_argb(tokens.surface_glass_argb),
            surface_elevated: RgbaColor::from_argb(tokens.surface_elevated_argb),
            hairline_rim: RgbaColor::from_argb(tokens.hairline_rim_argb),
            ink_primary: RgbaColor::from_argb(tokens.ink_primary_argb),
            ink_secondary: RgbaColor::from_argb(tokens.ink_secondary_argb),
            accent_terracotta: RgbaColor::from_argb(tokens.accent_terracotta_argb),
            outer_radius_dp: tokens.outer_radius_dp,
            card_padding_dp: tokens.card_padding_dp,
            inner_radius_dp: tokens.inner_radius_dp,
            blur_radius_dp: tokens.glass_blur_dp,
            refraction_index: tokens.refraction_index,
        }
    }

    pub fn dark_obsidian() -> Self {
        let tokens = theme_liquid_glass_tokens(true, false);
        Self::from_tokens(&tokens, true, false)
    }

    pub fn light_chalk() -> Self {
        let tokens = theme_liquid_glass_tokens(false, false);
        Self::from_tokens(&tokens, false, false)
    }
}

/// Critically damped 1D spring integrator tuned for 120 Hz (`dt = 1/120 s`)
/// Artefact tactile motion (dock indicator pill, press scale, sheet elevation).
#[derive(Debug, Clone, Copy, PartialEq, Serialize, Deserialize)]
pub struct Spring1D {
    pub value: f32,
    pub velocity: f32,
    pub target: f32,
    pub stiffness: f32,
    pub damping: f32,
}

impl Spring1D {
    pub fn tactile(initial: f32) -> Self {
        Self { value: initial, velocity: 0.0, target: initial, stiffness: 420.0, damping: 32.0 }
    }

    pub fn set_target(&mut self, target: f32) {
        self.target = target;
    }

    pub fn step(&mut self, dt_sec: f32) {
        let dt = dt_sec.clamp(0.001, 0.033);
        let displacement = self.value - self.target;
        let accel = -self.stiffness * displacement - self.damping * self.velocity;
        self.velocity += accel * dt;
        self.value += self.velocity * dt;
        if (self.value - self.target).abs() < 0.0005 && self.velocity.abs() < 0.001 {
            self.value = self.target;
            self.velocity = 0.0;
        }
    }

    pub fn is_settled(&self) -> bool {
        (self.value - self.target).abs() < 0.0005 && self.velocity.abs() < 0.001
    }
}
