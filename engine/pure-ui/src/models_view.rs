//! Pure-Rust Local Model Catalog & Hardware Fit View (`models_view.rs`).
//!
//! Queries `box-engine` directly to compute real RAM headroom and sustained
//! tokens/sec estimates for Box's 8 curated offline GGUF / LiteRT-LM models
//! plus any user-imported local `.gguf` files on the current device profile.

use crate::layout::{DrawCommand, FrameScene, HitBox, HitTarget, RectDp};
use crate::theme::StudioTheme;
use box_engine::{hardware_compute_memory_budget, DeviceHardwareProfile};
use serde::{Deserialize, Serialize};

/// A user-imported local `.gguf` or `.litertlm` model on device storage.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct LocalModelEntry {
    pub id: String,
    pub name: String,
    pub file_path: String,
    pub size_mb: u32,
}

/// Curated offline model entry evaluated against live device hardware.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ModelFitCard {
    pub id: &'static str,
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

/// Evaluates Box's 8 curated local LLM models against `profile` using `box-engine`.
pub fn evaluate_curated_models(profile: &DeviceHardwareProfile) -> Vec<ModelFitCard> {
    let catalog = [
        ("gemma-4-e2b", "Gemma-4-E2B-it", "Q4_K_M", 1850, 26),
        ("gemma-4-e4b", "Gemma-4-E4B-it", "Q4_K_M", 3100, 45),
        ("gemma-3n-e2b", "Gemma-3n-E2B-it", "Q4_K_M", 1920, 20),
        ("gemma-3n-e4b", "Gemma-3n-E4B-it", "Q4_K_M", 3250, 40),
        ("phi-4-mini", "Phi-4-mini-instruct", "Q4_K_M", 2400, 38),
        ("gemma-3-1b", "Gemma3-1B-IT", "Q4_K_M", 780, 10),
        ("qwen-2.5-1.5b", "Qwen2.5-1.5B-Instruct", "Q4_K_M", 1050, 15),
        ("deepseek-r1-1.5b", "DeepSeek-R1-Distill-Qwen-1.5B", "Q4_K_M", 1120, 15),
    ];

    catalog
        .into_iter()
        .map(|(id, name, quant, size_mb, params_b_x10)| {
            let budget = hardware_compute_memory_budget(profile.clone(), size_mb, 4096);
            let (toks_lo_x10, toks_hi_x10) = estimate_q4_tok_s_x10(profile.total_ram_mb, params_b_x10);
            ModelFitCard { id, name, quant, size_mb, params_b_x10, fits_comfortably: budget.fits_comfortably, toks_lo_x10, toks_hi_x10 }
        })
        .collect()
}

/// Computes the pure-Rust Liquid Glass Local Models screen (imported `.gguf` + 8 curated models).
pub fn layout_models_screen(
    viewport_w: f32,
    viewport_h: f32,
    theme: &StudioTheme,
    profile: &DeviceHardwareProfile,
    local_models: &[LocalModelEntry],
    selected_model_id: &str,
    scroll_y_dp: f32,
) -> FrameScene {
    let mut commands = Vec::new();
    let mut hit_boxes = Vec::new();

    commands.push(DrawCommand::ClearCanvas { color: theme.canvas });

    let pad = 16.0;
    let card_w = viewport_w - pad * 2.0;
    let card_h = 92.0;
    let gap = 12.0;
    let cards = evaluate_curated_models(profile);

    let mut row_idx = 0usize;

    // User-imported local .gguf models first
    for lm in local_models {
        let y = 104.0 + (row_idx as f32) * (card_h + gap) - scroll_y_dp;
        row_idx += 1;
        if y + card_h < 0.0 || y > viewport_h {
            continue;
        }
        let is_selected = lm.id == selected_model_id;
        let rect = RectDp { x: pad, y, w: card_w, h: card_h };
        commands.push(DrawCommand::LiquidGlassCard {
            rect,
            radius_dp: theme.outer_radius_dp,
            fill: if is_selected { theme.surface_elevated } else { theme.surface_glass },
            rim: if is_selected { theme.accent_terracotta } else { theme.hairline_rim },
            blur_dp: theme.blur_radius_dp,
            refraction: theme.refraction_index,
        });
        commands.push(DrawCommand::TextRun {
            x: rect.x + 16.0,
            y: rect.y + 30.0,
            text: lm.name.clone(),
            size_dp: 15.0,
            color: theme.ink_primary,
            bold: true,
        });
        commands.push(DrawCommand::TextRun {
            x: rect.x + 16.0,
            y: rect.y + 54.0,
            text: format!("{} MB · Local GGUF", lm.size_mb),
            size_dp: 12.0,
            color: theme.ink_secondary,
            bold: false,
        });
        let badge_rect = RectDp { x: rect.x + rect.w - 94.0, y: rect.y + 18.0, w: 78.0, h: 24.0 };
        commands.push(DrawCommand::BadgePill {
            rect: badge_rect,
            label: if is_selected { "Active".to_string() } else { "Local".to_string() },
            fill: if is_selected { theme.accent_terracotta } else { theme.surface_elevated },
            ink: theme.ink_primary,
        });
        hit_boxes.push(HitBox { rect, target: HitTarget::SelectModel(lm.id.clone()) });
    }

    // 8 curated LLM models
    for m in &cards {
        let y = 104.0 + (row_idx as f32) * (card_h + gap) - scroll_y_dp;
        row_idx += 1;
        if y + card_h < 0.0 || y > viewport_h {
            continue;
        }
        let is_selected = m.id == selected_model_id;
        let rect = RectDp { x: pad, y, w: card_w, h: card_h };
        commands.push(DrawCommand::LiquidGlassCard {
            rect,
            radius_dp: theme.outer_radius_dp,
            fill: if is_selected { theme.surface_elevated } else { theme.surface_glass },
            rim: if is_selected { theme.accent_terracotta } else { theme.hairline_rim },
            blur_dp: theme.blur_radius_dp,
            refraction: theme.refraction_index,
        });
        commands.push(DrawCommand::TextRun {
            x: rect.x + 16.0,
            y: rect.y + 30.0,
            text: format!("{} ({})", m.name, m.quant),
            size_dp: 14.0,
            color: theme.ink_primary,
            bold: true,
        });
        commands.push(DrawCommand::TextRun {
            x: rect.x + 16.0,
            y: rect.y + 54.0,
            text: format!("{} MB · {:.1}-{:.1} tok/s", m.size_mb, m.toks_lo_x10 as f32 / 10.0, m.toks_hi_x10 as f32 / 10.0),
            size_dp: 12.0,
            color: theme.ink_secondary,
            bold: false,
        });
        let badge_rect = RectDp { x: rect.x + rect.w - 94.0, y: rect.y + 18.0, w: 78.0, h: 24.0 };
        let badge_label = if is_selected {
            "Active"
        } else if m.fits_comfortably {
            "Fits"
        } else {
            "Tight"
        };
        commands.push(DrawCommand::BadgePill {
            rect: badge_rect,
            label: badge_label.to_string(),
            fill: if is_selected || m.fits_comfortably { theme.accent_terracotta } else { theme.surface_elevated },
            ink: theme.ink_primary,
        });
        hit_boxes.push(HitBox { rect, target: HitTarget::SelectModel(m.id.to_string()) });
    }

    // Header: Back pill + Title + "+ Import" pill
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

    commands.push(DrawCommand::TextRun { x: pad + 84.0, y: 65.0, text: "Models".to_string(), size_dp: 18.0, color: theme.ink_primary, bold: true });

    let import_rect = RectDp { x: viewport_w - pad - 108.0, y: 40.0, w: 108.0, h: 38.0 };
    commands.push(DrawCommand::BadgePill { rect: import_rect, label: "+ Import".to_string(), fill: theme.accent_terracotta, ink: theme.ink_primary });
    hit_boxes.push(HitBox { rect: import_rect, target: HitTarget::ImportLocalModel });

    let total_cards = local_models.len() + cards.len();
    let content_bottom = 104.0 + (total_cards as f32) * (card_h + gap) + 48.0;
    let max_scroll_dp = (content_bottom - viewport_h).max(0.0);
    FrameScene { commands, hit_boxes, max_scroll_dp }
}
