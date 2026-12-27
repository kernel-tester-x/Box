//! Pixel-accurate layout engine and GPU draw-command list for Box's Claude
//! warm-obsidian & Artefact Liquid Glass interface:
//! - Studio Home (Core / Image / Sound filter chips + 2-column grid + 3-action floating dock)
//! - Interactive AI Chat Workspace (active model pill + streaming bubbles + Claude "Ask Box" bar)
//! - Chat History screen (saved local conversations with clean back navigation)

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

/// Summary row rendered in the pure-Rust Chat History screen.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct ChatHistoryItem {
    pub id: String,
    pub title: String,
    pub model_name: String,
    pub preview: String,
    pub message_count: usize,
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
    StopGeneration,
    FocusPromptInput,
    OpenSettings,
    OpenModels,
    OpenHistory,
    NewChat,
    ImportLocalModel,
    SelectModel(String),
    OpenConversation(String),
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

/// Computes the 2-column studio grid + top category chips (`Core` / `Image` /
/// `Sound`) + 3-action floating Liquid Glass dock (`+` New Chat, History, Models).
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
    let grid_top = 148.0;
    let rows = workspaces.len().div_ceil(cols);
    let content_bottom = grid_top + (rows as f32) * (card_h + gap) + 116.0;
    let max_scroll_dp = (content_bottom - viewport_h).max(0.0);

    // 2-column concentric Liquid Glass workspace cards (scrolled by scroll_y_dp)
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
        let badge_rect = RectDp { x: x + theme.card_padding_dp, y: y + theme.card_padding_dp, w: 72.0, h: 22.0 };
        commands.push(DrawCommand::BadgePill {
            rect: badge_rect,
            label: badge_label.to_string(),
            fill: if ws.requires_model_download { theme.surface_elevated } else { theme.accent_terracotta },
            ink: theme.ink_primary,
        });

        let inner_w = (card_w - theme.card_padding_dp * 2.0).max(48.0);
        let max_title_chars = (inner_w / (14.0 * 0.72)).floor().max(6.0) as usize;
        let max_sub_chars = (inner_w / (10.0 * 0.72)).floor().max(8.0) as usize;
        let title_str: String = ws.title.chars().take(max_title_chars).collect();
        let sub_str: String = ws.subtitle.chars().take(max_sub_chars).collect();
        commands.push(DrawCommand::TextRun {
            x: x + theme.card_padding_dp,
            y: y + 54.0,
            text: title_str,
            size_dp: 14.0,
            color: theme.ink_primary,
            bold: true,
        });
        commands.push(DrawCommand::TextRun {
            x: x + theme.card_padding_dp,
            y: y + 78.0,
            text: sub_str,
            size_dp: 10.0,
            color: theme.ink_secondary,
            bold: false,
        });

        hit_boxes.push(HitBox { rect, target: HitTarget::Workspace(ws.id.clone()) });
    }

    // Top studio header + Settings and Theme circular glass pills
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
    commands.push(DrawCommand::TextRun {
        x: toggle_rect.x + 16.0,
        y: toggle_rect.y + 27.0,
        text: if theme.dark_mode { "D" } else { "L" }.to_string(),
        size_dp: 13.0,
        color: theme.ink_primary,
        bold: true,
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
    commands.push(DrawCommand::TextRun {
        x: settings_rect.x + 16.0,
        y: settings_rect.y + 27.0,
        text: "S".to_string(),
        size_dp: 13.0,
        color: theme.ink_primary,
        bold: true,
    });
    hit_boxes.push(HitBox { rect: settings_rect, target: HitTarget::OpenSettings });

    // Category filter chips (Core / Image / Sound) matching Box Home
    let chip_y = 98.0;
    let chip_h = 36.0;
    let chip_w = 84.0;
    let chip_gap = 10.0;
    for (i, (tab, label)) in [(StudioTab::Core, "Core"), (StudioTab::Image, "Image"), (StudioTab::Sound, "Sound")].iter().enumerate() {
        let cx = pad + (i as f32) * (chip_w + chip_gap);
        let crect = RectDp { x: cx, y: chip_y, w: chip_w, h: chip_h };
        let is_active = *tab == active_tab;
        commands.push(DrawCommand::BadgePill {
            rect: crect,
            label: (*label).to_string(),
            fill: if is_active { theme.accent_terracotta } else { theme.surface_elevated },
            ink: theme.ink_primary,
        });
        hit_boxes.push(HitBox { rect: crect, target: HitTarget::Tab(*tab) });
    }

    // Floating bottom 3-action Liquid Glass dock (+ New Chat, History, Models)
    let dock_w = (viewport_w - 72.0).clamp(228.0, 324.0);
    let dock_h = 60.0;
    let dock_rect = RectDp { x: (viewport_w - dock_w) * 0.5, y: viewport_h - dock_h - 24.0, w: dock_w, h: dock_h };

    commands.push(DrawCommand::FloatingDockPill {
        rect: dock_rect,
        radius_dp: 30.0,
        fill: theme.surface_elevated,
        rim: theme.hairline_rim,
        active_tab_index: dock_indicator_x,
    });

    let action_w = dock_w / 3.0;
    let dock_actions = [("+ Chat", HitTarget::NewChat), ("History", HitTarget::OpenHistory), ("Models", HitTarget::OpenModels)];
    for (i, (label, target)) in dock_actions.into_iter().enumerate() {
        let ax = dock_rect.x + (i as f32) * action_w;
        let arect = RectDp { x: ax, y: dock_rect.y, w: action_w, h: dock_h };
        commands.push(DrawCommand::TextRun {
            x: ax + action_w * 0.22,
            y: dock_rect.y + 35.0,
            text: label.to_string(),
            size_dp: 13.0,
            color: if i == 0 { theme.accent_terracotta } else { theme.ink_primary },
            bold: i == 0,
        });
        hit_boxes.push(HitBox { rect: arect, target });
    }

    FrameScene { commands, hit_boxes, max_scroll_dp }
}

/// Computes the pure-Rust Liquid Glass Workspace & AI Chat screen with:
/// - Top bar: Back pill, active model selector pill (tap to switch/import), History button
/// - Scrollable obsidian/copper message bubbles
/// - Claude-style floating "Ask Box" bottom bar (`+` import/model, draft input, Send/Stop)
#[allow(clippy::too_many_arguments)]
pub fn layout_workspace_chat(
    viewport_w: f32,
    viewport_h: f32,
    theme: &StudioTheme,
    workspace_title: &str,
    active_model_label: &str,
    draft_text: &str,
    is_generating: bool,
    scroll_y_dp: f32,
    messages: &[ChatBubble],
) -> FrameScene {
    let mut commands = Vec::new();
    let mut hit_boxes = Vec::new();

    commands.push(DrawCommand::ClearCanvas { color: theme.canvas });

    let pad = 16.0;
    let bubble_max_w = (viewport_w - pad * 2.0) * 0.84;
    let mut cursor_y = 106.0;

    for (idx, msg) in messages.iter().enumerate() {
        let is_streaming_last = is_generating && !msg.is_user && idx + 1 == messages.len();
        let display_text = if is_streaming_last && msg.text.is_empty() {
            "Thinking locally...".to_string()
        } else if is_streaming_last {
            format!("{} ...", msg.text)
        } else {
            msg.text.clone()
        };
        let line_count = (display_text.len() / 34).max(1) as f32;
        let bubble_h = (44.0 + line_count * 16.0).clamp(56.0, 260.0);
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
        commands.push(DrawCommand::TextRun { x: x + 14.0, y: y + 26.0, text: display_text, size_dp: 13.0, color: theme.ink_primary, bold: false });
    }

    let max_scroll_dp = (cursor_y + 104.0 - viewport_h).max(0.0);

    // Top bar: Back pill + Active Model selector pill + History pill
    let back_rect = RectDp { x: pad, y: 40.0, w: 68.0, h: 38.0 };
    commands.push(DrawCommand::LiquidGlassCard {
        rect: back_rect,
        radius_dp: 19.0,
        fill: theme.surface_elevated,
        rim: theme.hairline_rim,
        blur_dp: theme.blur_radius_dp,
        refraction: theme.refraction_index,
    });
    commands.push(DrawCommand::TextRun {
        x: back_rect.x + 15.0,
        y: back_rect.y + 24.0,
        text: "Back".to_string(),
        size_dp: 13.0,
        color: theme.ink_primary,
        bold: true,
    });
    hit_boxes.push(HitBox { rect: back_rect, target: HitTarget::BackButton });

    let history_rect = RectDp { x: viewport_w - pad - 72.0, y: 40.0, w: 72.0, h: 38.0 };
    commands.push(DrawCommand::BadgePill { rect: history_rect, label: "History".to_string(), fill: theme.surface_elevated, ink: theme.ink_primary });
    hit_boxes.push(HitBox { rect: history_rect, target: HitTarget::OpenHistory });

    let pill_x = back_rect.x + back_rect.w + 8.0;
    let pill_w = (history_rect.x - pill_x - 8.0).max(110.0);
    let model_pill_rect = RectDp { x: pill_x, y: 40.0, w: pill_w, h: 38.0 };
    let header_label = if active_model_label.is_empty() { workspace_title } else { active_model_label };
    commands.push(DrawCommand::BadgePill {
        rect: model_pill_rect,
        label: header_label.to_string(),
        fill: theme.surface_glass,
        ink: theme.ink_primary,
    });
    hit_boxes.push(HitBox { rect: model_pill_rect, target: HitTarget::OpenModels });

    // Claude-style floating "Ask Box" bottom bar
    let bar_h = 56.0;
    let bar_y = viewport_h - bar_h - 20.0;
    let bar_rect = RectDp { x: pad, y: bar_y, w: viewport_w - pad * 2.0, h: bar_h };
    commands.push(DrawCommand::LiquidGlassCard {
        rect: bar_rect,
        radius_dp: 28.0,
        fill: theme.surface_elevated,
        rim: theme.hairline_rim,
        blur_dp: theme.blur_radius_dp,
        refraction: theme.refraction_index,
    });

    // Left circular '+' button (import/select local model)
    let plus_rect = RectDp { x: bar_rect.x + 8.0, y: bar_y + 8.0, w: 40.0, h: 40.0 };
    commands.push(DrawCommand::BadgePill { rect: plus_rect, label: "+".to_string(), fill: theme.surface_glass, ink: theme.ink_primary });
    hit_boxes.push(HitBox { rect: plus_rect, target: HitTarget::ImportLocalModel });

    // Right circular Send / Stop button
    let action_w = 68.0;
    let send_rect = RectDp { x: bar_rect.x + bar_rect.w - action_w - 8.0, y: bar_y + 8.0, w: action_w, h: 40.0 };
    if is_generating {
        commands.push(DrawCommand::BadgePill { rect: send_rect, label: "Stop".to_string(), fill: theme.surface_glass, ink: theme.accent_terracotta });
        hit_boxes.push(HitBox { rect: send_rect, target: HitTarget::StopGeneration });
    } else {
        commands.push(DrawCommand::BadgePill { rect: send_rect, label: "Send".to_string(), fill: theme.accent_terracotta, ink: theme.ink_primary });
        hit_boxes.push(HitBox { rect: send_rect, target: HitTarget::SendPrompt });
    }

    // Center tappable draft area ("Ask Box...")
    let input_x = plus_rect.x + plus_rect.w + 8.0;
    let input_w = (send_rect.x - input_x - 8.0).max(80.0);
    let input_rect = RectDp { x: input_x, y: bar_y + 6.0, w: input_w, h: bar_h - 12.0 };
    let prompt_display = if draft_text.trim().is_empty() { "Ask Box...".to_string() } else { draft_text.to_string() };
    commands.push(DrawCommand::TextRun {
        x: input_rect.x + 6.0,
        y: bar_y + 33.0,
        text: prompt_display,
        size_dp: 13.0,
        color: if draft_text.trim().is_empty() { theme.ink_secondary } else { theme.ink_primary },
        bold: false,
    });
    hit_boxes.push(HitBox { rect: input_rect, target: HitTarget::FocusPromptInput });

    FrameScene { commands, hit_boxes, max_scroll_dp }
}

/// Computes the pure-Rust Chat History screen with clean opaque canvas and
/// tappable conversation rows.
pub fn layout_history_screen(viewport_w: f32, viewport_h: f32, theme: &StudioTheme, items: &[ChatHistoryItem], scroll_y_dp: f32) -> FrameScene {
    let mut commands = Vec::new();
    let mut hit_boxes = Vec::new();

    commands.push(DrawCommand::ClearCanvas { color: theme.canvas });

    let pad = 16.0;
    let card_w = viewport_w - pad * 2.0;
    let card_h = 84.0;
    let gap = 12.0;

    if items.is_empty() {
        commands.push(DrawCommand::TextRun {
            x: pad,
            y: 160.0,
            text: "No conversations yet".to_string(),
            size_dp: 16.0,
            color: theme.ink_primary,
            bold: true,
        });
        commands.push(DrawCommand::TextRun {
            x: pad,
            y: 186.0,
            text: "Start chatting in AI Chat to save local history here.".to_string(),
            size_dp: 12.0,
            color: theme.ink_secondary,
            bold: false,
        });
    } else {
        for (i, item) in items.iter().enumerate() {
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
                y: rect.y + 28.0,
                text: item.title.clone(),
                size_dp: 15.0,
                color: theme.ink_primary,
                bold: true,
            });
            commands.push(DrawCommand::TextRun {
                x: rect.x + 16.0,
                y: rect.y + 52.0,
                text: format!("{} · {} msgs", item.model_name, item.message_count),
                size_dp: 11.0,
                color: theme.ink_secondary,
                bold: false,
            });
            commands.push(DrawCommand::TextRun {
                x: rect.x + 16.0,
                y: rect.y + 70.0,
                text: item.preview.clone(),
                size_dp: 11.0,
                color: theme.ink_secondary,
                bold: false,
            });
            hit_boxes.push(HitBox { rect, target: HitTarget::OpenConversation(item.id.clone()) });
        }
    }

    // Header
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
        text: "Chat History".to_string(),
        size_dp: 18.0,
        color: theme.ink_primary,
        bold: true,
    });

    let new_chat_rect = RectDp { x: viewport_w - pad - 86.0, y: 40.0, w: 86.0, h: 38.0 };
    commands.push(DrawCommand::BadgePill { rect: new_chat_rect, label: "+ New".to_string(), fill: theme.accent_terracotta, ink: theme.ink_primary });
    hit_boxes.push(HitBox { rect: new_chat_rect, target: HitTarget::NewChat });

    let content_bottom = 104.0 + (items.len() as f32) * (card_h + gap) + 48.0;
    let max_scroll_dp = (content_bottom - viewport_h).max(0.0);
    FrameScene { commands, hit_boxes, max_scroll_dp }
}
