//! Pixel-accurate layout engine and GPU draw-command list for Box's identical
//! 3-tab Minimal Studio Liquid Glass interface (Core / Image / Sound) and
//! interactive Workspace / Chat screen.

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

/// A single message bubble rendered inside a pure-Rust Workspace Chat view.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct ChatBubble {
    pub is_user: bool,
    pub text: String,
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
    SendPrompt,
    OpenSettings,
    OpenModels,
    CycleGlassPreset,
    CycleWallpaper,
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
    pub max_scroll_dp: f32,
}

/// Computes the 2-column studio grid + floating 3-tab Liquid Glass dock for a
/// given viewport (e.g., 412×915 dp on Moto G45 5G 1080×2400 @ 2.625x density).
pub fn layout_studio_home(
    viewport_w: f32,
    viewport_h: f32,
    theme: &StudioTheme,
    active_tab: StudioTab,
    dock_indicator_x: f32,
    scroll_y_dp: f32,
    workspaces: &[WorkspaceDescriptor],
) -> FrameScene {
    let mut commands = Vec::new();
    let mut hit_boxes = Vec::new();

    commands.push(DrawCommand::ClearCanvas { color: theme.canvas });

    let pad = 16.0;
    let cols = if viewport_w >= 640.0 { 3 } else { 2 };
    let gap = 12.0;
    let card_w = ((viewport_w - pad * 2.0) - gap * ((cols - 1) as f32)) / (cols as f32);
    let card_h = 132.0;
    let grid_top = 104.0;
    let rows = workspaces.len().div_ceil(cols);
    let content_bottom = grid_top + (rows as f32) * (card_h + gap) + 110.0;
    let max_scroll_dp = (content_bottom - viewport_h).max(0.0);

    for (idx, ws) in workspaces.iter().enumerate() {
        let col = idx % cols;
        let row = idx / cols;
        let x = pad + (col as f32) * (card_w + gap);
        let y = grid_top + (row as f32) * (card_h + gap) - scroll_y_dp;
        if y + card_h < 0.0 || y > viewport_h {
            continue;
        }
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

    commands.push(DrawCommand::TextRun { x: pad, y: 52.0, text: "Box".to_string(), size_dp: 28.0, color: theme.ink_primary, bold: true });
    commands.push(DrawCommand::TextRun {
        x: pad,
        y: 78.0,
        text: "Pure-Rust Liquid Glass · 120 Hz Offline".to_string(),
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

    let settings_rect = RectDp { x: toggle_rect.x - 52.0, y: 40.0, w: 44.0, h: 44.0 };
    commands.push(DrawCommand::LiquidGlassCard {
        rect: settings_rect,
        radius_dp: 22.0,
        fill: theme.surface_glass,
        rim: theme.hairline_rim,
        blur_dp: theme.blur_radius_dp,
        refraction: theme.refraction_index,
    });
    hit_boxes.push(HitBox { rect: settings_rect, target: HitTarget::OpenSettings });

    let models_rect = RectDp { x: settings_rect.x - 74.0, y: 44.0, w: 66.0, h: 36.0 };
    commands.push(DrawCommand::BadgePill {
        rect: models_rect,
        label: "Models".to_string(),
        fill: theme.surface_elevated,
        ink: theme.ink_primary,
    });
    hit_boxes.push(HitBox { rect: models_rect, target: HitTarget::OpenModels });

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

    FrameScene { commands, hit_boxes, max_scroll_dp }
}

/// Computes the pure-Rust Liquid Glass Workspace & Chat screen with top back
/// pill, scrollable obsidian/copper message bubbles, and bottom prompt bar.
pub fn layout_workspace_chat(
    viewport_w: f32,
    viewport_h: f32,
    theme: &StudioTheme,
    workspace_title: &str,
    scroll_y_dp: f32,
    messages: &[ChatBubble],
) -> FrameScene {
    let mut commands = Vec::new();
    let mut hit_boxes = Vec::new();

    commands.push(DrawCommand::ClearCanvas { color: theme.canvas });

    let pad = 16.0;
    let bubble_max_w = (viewport_w - pad * 2.0) * 0.82;
    let mut cursor_y = 104.0;

    for msg in messages {
        let line_count = (msg.text.len() / 34).max(1) as f32;
        let bubble_h = (44.0 + line_count * 16.0).clamp(56.0, 220.0);
        let y = cursor_y - scroll_y_dp;
        cursor_y += bubble_h + 12.0;

        if y + bubble_h < 0.0 || y > viewport_h {
            continue;
        }

        let x = if msg.is_user { viewport_w - pad - bubble_max_w } else { pad };
        let rect = RectDp { x, y, w: bubble_max_w, h: bubble_h };
        commands.push(DrawCommand::LiquidGlassCard {
            rect,
            radius_dp: 20.0,
            fill: if msg.is_user { theme.surface_elevated } else { theme.surface_glass },
            rim: if msg.is_user { theme.accent_terracotta } else { theme.hairline_rim },
            blur_dp: theme.blur_radius_dp,
            refraction: theme.refraction_index,
        });
        commands.push(DrawCommand::TextRun {
            x: x + 14.0,
            y: y + 26.0,
            text: msg.text.clone(),
            size_dp: 13.0,
            color: theme.ink_primary,
            bold: false,
        });
    }

    let max_scroll_dp = (cursor_y + 96.0 - viewport_h).max(0.0);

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
        text: workspace_title.to_string(),
        size_dp: 18.0,
        color: theme.ink_primary,
        bold: true,
    });

    let bar_h = 54.0;
    let bar_y = viewport_h - bar_h - 20.0;
    let send_w = 72.0;
    let input_rect = RectDp { x: pad, y: bar_y, w: viewport_w - pad * 2.0 - send_w - 10.0, h: bar_h };
    commands.push(DrawCommand::LiquidGlassCard {
        rect: input_rect,
        radius_dp: 27.0,
        fill: theme.surface_glass,
        rim: theme.hairline_rim,
        blur_dp: theme.blur_radius_dp,
        refraction: theme.refraction_index,
    });
    commands.push(DrawCommand::TextRun {
        x: input_rect.x + 16.0,
        y: input_rect.y + 32.0,
        text: "Ask Box locally...".to_string(),
        size_dp: 13.0,
        color: theme.ink_secondary,
        bold: false,
    });

    let send_rect = RectDp { x: viewport_w - pad - send_w, y: bar_y, w: send_w, h: bar_h };
    commands.push(DrawCommand::BadgePill {
        rect: send_rect,
        label: "Send".to_string(),
        fill: theme.accent_terracotta,
        ink: theme.ink_primary,
    });
    hit_boxes.push(HitBox { rect: send_rect, target: HitTarget::SendPrompt });

    FrameScene { commands, hit_boxes, max_scroll_dp }
}
