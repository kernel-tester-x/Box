//! Pure-Rust Artefact Liquid Glass Settings screen (`settings_view.rs`).
//!
//! Mirrors Artefact's canonical Settings controls (Glass Look preset,
//! Wallpaper mode, Dark/Light theme, and 120 Hz FramePacer telemetry).

use crate::layout::{DrawCommand, FrameScene, HitBox, HitTarget, RectDp};
use crate::telemetry::FramePacer;
use crate::theme::StudioTheme;
use serde::{Deserialize, Serialize};

/// Artefact glass appearance presets matching `ArtefactGlassStyle`.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum PureGlassPreset {
    Crystal,
    Clear,
    Frosted,
    Lite,
}

impl PureGlassPreset {
    pub fn label(self) -> &'static str {
        match self {
            Self::Crystal => "Crystal",
            Self::Clear => "Clear",
            Self::Frosted => "Frosted",
            Self::Lite => "Lite",
        }
    }

    pub fn next(self) -> Self {
        match self {
            Self::Crystal => Self::Clear,
            Self::Clear => Self::Frosted,
            Self::Frosted => Self::Lite,
            Self::Lite => Self::Crystal,
        }
    }
}

/// Artefact wallpaper modes matching `Wallpaper` enum.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum PureWallpaper {
    Minimal,
    Aurora,
    Liquid,
}

impl PureWallpaper {
    pub fn label(self) -> &'static str {
        match self {
            Self::Minimal => "Minimal",
            Self::Aurora => "Aurora",
            Self::Liquid => "Liquid",
        }
    }

    pub fn next(self) -> Self {
        match self {
            Self::Minimal => Self::Aurora,
            Self::Aurora => Self::Liquid,
            Self::Liquid => Self::Minimal,
        }
    }
}

/// Computes the pure-Rust Liquid Glass Settings screen.
pub fn layout_settings_screen(
    viewport_w: f32,
    viewport_h: f32,
    theme: &StudioTheme,
    glass_preset: PureGlassPreset,
    wallpaper: PureWallpaper,
    pacer: &FramePacer,
) -> FrameScene {
    let mut commands = Vec::new();
    let mut hit_boxes = Vec::new();

    commands.push(DrawCommand::ClearCanvas { color: theme.canvas });

    let pad = 16.0;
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
        text: "Studio Settings".to_string(),
        size_dp: 18.0,
        color: theme.ink_primary,
        bold: true,
    });

    let card_w = viewport_w - pad * 2.0;
    let row_h = 74.0;
    let gap = 12.0;
    let rows = [
        ("Glass Look", glass_preset.label().to_string(), HitTarget::CycleGlassPreset),
        ("Wallpaper", wallpaper.label().to_string(), HitTarget::CycleWallpaper),
        ("Theme", if theme.dark_mode { "Obsidian Dark".to_string() } else { "Chalk Light".to_string() }, HitTarget::ThemeToggle),
    ];

    for (i, (title, value, target)) in rows.into_iter().enumerate() {
        let y = 104.0 + (i as f32) * (row_h + gap);
        let rect = RectDp { x: pad, y, w: card_w, h: row_h };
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
            y: rect.y + 30.0,
            text: title.to_string(),
            size_dp: 15.0,
            color: theme.ink_primary,
            bold: true,
        });
        commands.push(DrawCommand::TextRun {
            x: rect.x + 16.0,
            y: rect.y + 52.0,
            text: "Tap to cycle live".to_string(),
            size_dp: 11.0,
            color: theme.ink_secondary,
            bold: false,
        });
        let pill = RectDp { x: rect.x + rect.w - 116.0, y: rect.y + 22.0, w: 100.0, h: 30.0 };
        commands.push(DrawCommand::BadgePill { rect: pill, label: value, fill: theme.accent_terracotta, ink: theme.ink_primary });
        hit_boxes.push(HitBox { rect, target });
    }

    // Live 120 Hz FramePacer telemetry card
    let tel_y = 104.0 + 3.0 * (row_h + gap);
    let tel_rect = RectDp { x: pad, y: tel_y, w: card_w, h: 80.0 };
    commands.push(DrawCommand::LiquidGlassCard {
        rect: tel_rect,
        radius_dp: theme.outer_radius_dp,
        fill: theme.surface_elevated,
        rim: theme.hairline_rim,
        blur_dp: theme.blur_radius_dp,
        refraction: theme.refraction_index,
    });
    commands.push(DrawCommand::TextRun {
        x: tel_rect.x + 16.0,
        y: tel_rect.y + 30.0,
        text: "120 Hz Frame Pacer".to_string(),
        size_dp: 15.0,
        color: theme.ink_primary,
        bold: true,
    });
    commands.push(DrawCommand::TextRun {
        x: tel_rect.x + 16.0,
        y: tel_rect.y + 56.0,
        text: pacer.badge_label(),
        size_dp: 13.0,
        color: theme.accent_terracotta,
        bold: false,
    });

    let max_scroll_dp = (tel_y + 120.0 - viewport_h).max(0.0);
    FrameScene { commands, hit_boxes, max_scroll_dp }
}
