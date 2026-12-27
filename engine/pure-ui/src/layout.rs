//! Pixel-accurate layout engine and GPU draw-command list for Box's identical
//! 3-tab Minimal Studio Liquid Glass interface (Core / Image / Sound).

use crate::theme::{RgbaColor, StudioTheme};
use box_engine::{StudioTab, WorkspaceDescriptor};
use serde::{Deserialize, Serialize};

/// Axis-aligned rectangle in logical density-independent pixels (dp).
#[derive(Debug, Clone, Copy, PartialEq, Serialize, Deserialize)]
pub struct RectDp {
    pub x: f32,
    pub y: f32,
    pub w: f32,
    pub h: f32,
}

impl RectDp {
    pub fn contains(&self, px: f32, py: f32) -> bool {
        px >= self.x && px <= self.x + self.w && py >= self.y && py <= self.y + self.h
    }
}

/// Low-level GPU draw command emitted each 120 Hz frame for `wgpu` / Skia /
/// Android `ANativeWindow` backends.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub enum DrawCommand {
    ClearCanvas { color: RgbaColor },
    LiquidGlassCard { rect: RectDp, radius_dp: f32, fill: RgbaColor, rim: RgbaColor, blur_dp: f32, refraction: f32 },
    FloatingDockPill { rect: RectDp, radius_dp: f32, fill: RgbaColor, rim: RgbaColor, active_tab_index: f32 },
    TextRun { x: f32, y: f32, text: String, size_dp: f32, color: RgbaColor, bold: bool },
    BadgePill { rect: RectDp, label: String, fill: RgbaColor, ink: RgbaColor },
}

/// Interactive hit target computed during layout.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub enum HitTarget {
    Tab(StudioTab),
    Workspace(String),
    BackButton,
    ThemeToggle,
}

/// Bound hit-box + action pair for touch dispatch.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct HitBox {
    pub rect: RectDp,
    pub target: HitTarget,
}

/// Computed single-frame layout output.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct FrameScene {
    pub commands: Vec<DrawCommand>,
    pub hit_boxes: Vec<HitBox>,
}

/// Computes the 2-column studio grid + floating 3-tab Liquid Glass dock for a
/// given viewport (e.g., 412×915 dp on Moto G45 5G 1080×2400 @ 2.625x density).
pub fn layout_studio_home(
    viewport_w: f32,
    viewport_h: f32,
    theme: &StudioTheme,
    active_tab: StudioTab,
    dock_indicator_x: f32,
    workspaces: &[WorkspaceDescriptor],
) -> FrameScene {
    let mut commands = Vec::new();
    let mut hit_boxes = Vec::new();

    commands.push(DrawCommand::ClearCanvas { color: theme.canvas });

    let pad = 16.0;
    commands.push(DrawCommand::TextRun {
        x: pad,
        y: 52.0,
        text: "Box".to_string(),
        size_dp: 28.0,
        color: theme.ink_primary,
        bold: true,
    });
    commands.push(DrawCommand::TextRun {
        x: pad,
        y: 78.0,
        text: "Pure-Rust Liquid Glass Preview · 100% Offline".to_string(),
        size_dp: 12.0,
        color: theme.ink_secondary,
        bold: false,
    });

    let toggle_rect = RectDp { x: viewport_w - pad - 44.0, y: 40.0, w: 44.0, h: 44.0 };
    commands.push(DrawCommand::LiquidGlassCard {
        rect: toggle_rect,
        radius_dp: 22.0,
        fill: theme.surface_glass,
        rim: theme.hairline_rim,
        blur_dp: theme.blur_radius_dp,
        refraction: theme.refraction_index,
    });
    hit_boxes.push(HitBox { rect: toggle_rect, target: HitTarget::ThemeToggle });

    let cols = if viewport_w >= 640.0 { 3 } else { 2 };
    let gap = 12.0;
    let card_w = ((viewport_w - pad * 2.0) - gap * ((cols - 1) as f32)) / (cols as f32);
    let card_h = 132.0;
    let grid_top = 104.0;

    for (idx, ws) in workspaces.iter().enumerate() {
        let col = idx % cols;
        let row = idx / cols;
        let x = pad + (col as f32) * (card_w + gap);
        let y = grid_top + (row as f32) * (card_h + gap);
        let rect = RectDp { x, y, w: card_w, h: card_h };

        commands.push(DrawCommand::LiquidGlassCard {
            rect,
            radius_dp: theme.outer_radius_dp,
            fill: theme.surface_glass,
            rim: theme.hairline_rim,
            blur_dp: theme.blur_radius_dp,
            refraction: theme.refraction_index,
        });

        let badge_label = if ws.requires_model_download { "AI Model" } else { "Rust" };
        let badge_rect = RectDp { x: x + theme.card_padding_dp, y: y + theme.card_padding_dp, w: 68.0, h: 22.0 };
        commands.push(DrawCommand::BadgePill {
            rect: badge_rect,
            label: badge_label.to_string(),
            fill: if ws.requires_model_download { theme.surface_elevated } else { theme.accent_terracotta },
            ink: theme.ink_primary,
        });

        commands.push(DrawCommand::TextRun {
            x: x + theme.card_padding_dp,
            y: y + 60.0,
            text: ws.title.clone(),
            size_dp: 16.0,
            color: theme.ink_primary,
            bold: true,
        });
        commands.push(DrawCommand::TextRun {
            x: x + theme.card_padding_dp,
            y: y + 82.0,
            text: ws.subtitle.clone(),
            size_dp: 11.0,
            color: theme.ink_secondary,
            bold: false,
        });

        hit_boxes.push(HitBox { rect, target: HitTarget::Workspace(ws.id.clone()) });
    }

    let dock_w = (viewport_w - 48.0).clamp(240.0, 360.0);
    let dock_h = 62.0;
    let dock_rect = RectDp { x: (viewport_w - dock_w) * 0.5, y: viewport_h - dock_h - 24.0, w: dock_w, h: dock_h };

    commands.push(DrawCommand::FloatingDockPill {
        rect: dock_rect,
        radius_dp: 31.0,
        fill: theme.surface_elevated,
        rim: theme.hairline_rim,
        active_tab_index: dock_indicator_x,
    });

    let tab_w = dock_w / 3.0;
    for (i, (tab, label)) in [(StudioTab::Core, "Core"), (StudioTab::Image, "Image"), (StudioTab::Sound, "Sound")].iter().enumerate() {
        let tx = dock_rect.x + (i as f32) * tab_w;
        let trect = RectDp { x: tx, y: dock_rect.y, w: tab_w, h: dock_h };
        let is_active = *tab == active_tab;
        commands.push(DrawCommand::TextRun {
            x: tx + tab_w * 0.32,
            y: dock_rect.y + 36.0,
            text: (*label).to_string(),
            size_dp: 14.0,
            color: if is_active { theme.accent_terracotta } else { theme.ink_secondary },
            bold: is_active,
        });
        hit_boxes.push(HitBox { rect: trect, target: HitTarget::Tab(*tab) });
    }

    FrameScene { commands, hit_boxes }
}
