//! Pure-Rust Local Model Catalog & Hardware Fit View (`models_view.rs`).
//!
//! Queries `box-engine` directly to compute real RAM headroom and sustained
//! tokens/sec estimates for curated offline GGUF / LiteRT-LM models on the
//! current device profile (e.g., Moto G45 5G / Snapdragon 6s Gen 3).

use crate::layout::{DrawCommand, FrameScene, HitBox, HitTarget, RectDp};
use crate::theme::StudioTheme;
use box_engine::{hardware_compute_memory_budget, DeviceHardwareProfile};

/// Curated offline model entry evaluated against live device hardware.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ModelFitCard {
    pub name: &'static str,
    pub quant: &'static str,
    pub size_mb: u32,
    pub params_b_x10: u32,
    pub fits_comfortably: bool,
    pub toks_lo_x10: u32,
    pub toks_hi_x10: u32,
}

fn estimate_q4_tok_s_x10(total_ram_mb: u32, params_b_x10: u32) -> (u32, u32) {
    let bw_gb_s = if total_ram_mb >= 12288 {
        42.0
    } else if total_ram_mb >= 7680 {
        17.0
    } else {
        12.0
    };
    let model_gb = ((params_b_x10.max(5) as f32 / 10.0) * 0.56).max(0.25);
    let theoretical = bw_gb_s / model_gb;
    let lo = (theoretical * 0.42).clamp(1.0, 95.0);
    let hi = (theoretical * 0.68).clamp(lo + 0.5, 130.0);
    ((lo * 10.0).round() as u32, (hi * 10.0).round() as u32)
}

/// Evaluates Box's curated local models against `profile` using `box-engine`.
pub fn evaluate_curated_models(profile: &DeviceHardwareProfile) -> Vec<ModelFitCard> {
    let catalog = [
        ("Gemma 3 1B", "Q4_K_M", 780, 10),
        ("Qwen 2.5 3B", "Q4_K_M", 1980, 30),
        ("Llama 3.2 3B", "Q4_K_M", 2050, 32),
        ("Gemma 2 9B", "Q4_K_M", 5800, 90),
    ];

    catalog
        .into_iter()
        .map(|(name, quant, size_mb, params_b_x10)| {
            let budget = hardware_compute_memory_budget(profile.clone(), size_mb, 4096);
            let (toks_lo_x10, toks_hi_x10) = estimate_q4_tok_s_x10(profile.total_ram_mb, params_b_x10);
            ModelFitCard { name, quant, size_mb, params_b_x10, fits_comfortably: budget.fits_comfortably, toks_lo_x10, toks_hi_x10 }
        })
        .collect()
}

/// Computes the pure-Rust Liquid Glass Local Models screen.
pub fn layout_models_screen(
    viewport_w: f32,
    viewport_h: f32,
    theme: &StudioTheme,
    profile: &DeviceHardwareProfile,
    scroll_y_dp: f32,
) -> FrameScene {
    let mut commands = Vec::new();
    let mut hit_boxes = Vec::new();

    commands.push(DrawCommand::ClearCanvas { color: theme.canvas });

    let pad = 16.0;
    let card_w = viewport_w - pad * 2.0;
    let card_h = 96.0;
    let gap = 12.0;
    let cards = evaluate_curated_models(profile);

    for (i, m) in cards.iter().enumerate() {
        let y = 104.0 + (i as f32) * (card_h + gap) - scroll_y_dp;
        if y + card_h < 0.0 || y > viewport_h {
            continue;
        }
        let rect = RectDp { x: pad, y, w: card_w, h: card_h };
        commands.push(DrawCommand::LiquidGlassCard {
            rect,
            radius_dp: theme.outer_radius_dp,
            fill: theme.surface_glass,
            rim: theme.hairline_rim,
            blur_dp: theme.blur_radius_dp,
            refraction: theme.refraction_index,
        });
        commands.push(DrawCommand::TextRun {
            x: rect.x + 16.0,
            y: rect.y + 32.0,
            text: format!("{} ({})", m.name, m.quant),
            size_dp: 15.0,
            color: theme.ink_primary,
            bold: true,
        });
        commands.push(DrawCommand::TextRun {
            x: rect.x + 16.0,
            y: rect.y + 56.0,
            text: format!("{} MB · {:.1}-{:.1} tok/s", m.size_mb, m.toks_lo_x10 as f32 / 10.0, m.toks_hi_x10 as f32 / 10.0),
            size_dp: 12.0,
            color: theme.ink_secondary,
            bold: false,
        });
        let badge_rect = RectDp { x: rect.x + rect.w - 94.0, y: rect.y + 18.0, w: 78.0, h: 24.0 };
        commands.push(DrawCommand::BadgePill {
            rect: badge_rect,
            label: if m.fits_comfortably { "Fits".to_string() } else { "Tight".to_string() },
            fill: if m.fits_comfortably { theme.accent_terracotta } else { theme.surface_elevated },
            ink: theme.ink_primary,
        });
    }

    let back_rect = RectDp { x: pad, y: 40.0, w: 72.0, h: 38.0 };
    commands.push(DrawCommand::LiquidGlassCard {
        rect: back_rect,
        radius_dp: 19.0,
        fill: theme.surface_elevated,
        rim: theme.hairline_rim,
        blur_dp: theme.blur_radius_dp,
        refraction: theme.refraction_index,
    });
    commands.push(DrawCommand::TextRun {
        x: back_rect.x + 16.0,
        y: back_rect.y + 24.0,
        text: "Back".to_string(),
        size_dp: 13.0,
        color: theme.ink_primary,
        bold: true,
    });
    hit_boxes.push(HitBox { rect: back_rect, target: HitTarget::BackButton });

    commands.push(DrawCommand::TextRun {
        x: pad + 86.0,
        y: 65.0,
        text: "Offline Models".to_string(),
        size_dp: 18.0,
        color: theme.ink_primary,
        bold: true,
    });

    let content_bottom = 104.0 + (cards.len() as f32) * (card_h + gap) + 48.0;
    let max_scroll_dp = (content_bottom - viewport_h).max(0.0);
    FrameScene { commands, hit_boxes, max_scroll_dp }
}
