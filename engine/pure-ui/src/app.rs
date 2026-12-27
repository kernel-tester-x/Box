//! Complete pure-Rust interactive state machine for Box (`BoxPureApp`),
//! mirroring the Minimal Studio Liquid Glass 3-tab UI, Workspace Chat,
//! Offline Models Catalog, and Studio Settings without Jetpack Compose.

use crate::layout::{layout_studio_home, layout_workspace_chat, ChatBubble, FrameScene, HitTarget};
use crate::models_view::layout_models_screen;
use crate::scroll::ScrollPhysics;
use crate::settings_view::{layout_settings_screen, PureGlassPreset, PureWallpaper};
use crate::telemetry::FramePacer;
use crate::theme::{Spring1D, StudioTheme};
use box_engine::{
    catalog_workspaces_for_tab, hardware_build_tuning_plan, hardware_moto_g45_profile, markdown_parse_blocks, settings_default, AppSettings,
    DeviceHardwareProfile, InferenceTuningPlan, MarkdownBlock, RuntimeBackend, StudioTab, ThermalState, WorkspaceDescriptor,
};

/// Active navigation destination in the pure-Rust UI.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum PureRoute {
    Home,
    Workspace { id: String, title: String },
    Settings,
    Models,
}

/// Top-level pure-Rust UI application state driven at 120 Hz.
pub struct BoxPureApp {
    pub viewport_w: f32,
    pub viewport_h: f32,
    pub settings: AppSettings,
    pub theme: StudioTheme,
    pub glass_preset: PureGlassPreset,
    pub wallpaper: PureWallpaper,
    pub active_tab: StudioTab,
    pub route: PureRoute,
    pub dock_spring: Spring1D,
    pub home_scroll: ScrollPhysics,
    pub chat_scroll: ScrollPhysics,
    pub models_scroll: ScrollPhysics,
    pub pacer: FramePacer,
    pub hardware_profile: DeviceHardwareProfile,
    pub tuning_plan: InferenceTuningPlan,
    pub last_scene: Option<FrameScene>,
    pub active_markdown_blocks: Vec<MarkdownBlock>,
    pub messages: Vec<ChatBubble>,
}

impl BoxPureApp {
    /// Creates a new pure-Rust Box studio app initialized for Moto G45 5G (120 Hz).
    pub fn new(viewport_w: f32, viewport_h: f32) -> Self {
        let settings = settings_default();
        let hardware_profile = hardware_moto_g45_profile();
        let tuning_plan = hardware_build_tuning_plan(hardware_profile.clone(), RuntimeBackend::LlamaCppGguf, ThermalState::Nominal, 0);
        Self {
            viewport_w,
            viewport_h,
            settings,
            theme: StudioTheme::dark_obsidian(),
            glass_preset: PureGlassPreset::Crystal,
            wallpaper: PureWallpaper::Minimal,
            active_tab: StudioTab::Core,
            route: PureRoute::Home,
            dock_spring: Spring1D::tactile(0.0),
            home_scroll: ScrollPhysics::new(),
            chat_scroll: ScrollPhysics::new(),
            models_scroll: ScrollPhysics::new(),
            pacer: FramePacer::new(),
            hardware_profile,
            tuning_plan,
            last_scene: None,
            active_markdown_blocks: Vec::new(),
            messages: Vec::new(),
        }
    }

    pub fn visible_workspaces(&self) -> Vec<WorkspaceDescriptor> {
        catalog_workspaces_for_tab(self.active_tab)
    }

    pub fn select_tab(&mut self, tab: StudioTab) {
        self.active_tab = tab;
        self.route = PureRoute::Home;
        self.home_scroll.reset();
        let idx = match tab {
            StudioTab::Core => 0.0,
            StudioTab::Image => 1.0,
            StudioTab::Sound => 2.0,
        };
        self.dock_spring.set_target(idx);
    }

    pub fn open_workspace(&mut self, id: String, title: String) {
        self.chat_scroll.reset();
        self.messages = vec![ChatBubble { is_user: false, text: format!("{title} ready · 100% offline Rust engine.") }];
        self.route = PureRoute::Workspace { id, title };
    }

    pub fn open_settings(&mut self) {
        self.route = PureRoute::Settings;
    }

    pub fn open_models(&mut self) {
        self.models_scroll.reset();
        self.route = PureRoute::Models;
    }

    /// Appends a user message and dispatches an offline Rust engine response
    /// reflecting the live hardware tuning plan and parsed Markdown blocks.
    pub fn send_user_message(&mut self, prompt: impl Into<String>) {
        let text = prompt.into();
        if text.trim().is_empty() {
            return;
        }
        self.messages.push(ChatBubble { is_user: true, text: text.clone() });
        self.update_streaming_reply(&text);
        let reply = format!(
            "Rust engine ({} threads · ctx {}) ready — {}",
            self.tuning_plan.cpu_threads,
            self.tuning_plan.context_length,
            self.pacer.badge_label()
        );
        self.messages.push(ChatBubble { is_user: false, text: reply });
    }

    pub fn on_back(&mut self) -> bool {
        if !matches!(self.route, PureRoute::Home) {
            self.route = PureRoute::Home;
            true
        } else {
            false
        }
    }

    pub fn on_scroll(&mut self, delta_y_dp: f32) {
        match self.route {
            PureRoute::Home => self.home_scroll.apply_drag(delta_y_dp),
            PureRoute::Workspace { .. } => self.chat_scroll.apply_drag(delta_y_dp),
            PureRoute::Models => self.models_scroll.apply_drag(delta_y_dp),
            PureRoute::Settings => {}
        }
    }

    pub fn on_fling(&mut self, velocity_dp_sec: f32) {
        match self.route {
            PureRoute::Home => self.home_scroll.fling(velocity_dp_sec),
            PureRoute::Workspace { .. } => self.chat_scroll.fling(velocity_dp_sec),
            PureRoute::Models => self.models_scroll.fling(velocity_dp_sec),
            PureRoute::Settings => {}
        }
    }

    pub fn toggle_theme(&mut self) {
        self.theme = if self.theme.dark_mode { StudioTheme::light_chalk() } else { StudioTheme::dark_obsidian() };
    }

    /// Advances 120 Hz spring & scroll physics and emits a fresh draw-command frame.
    pub fn tick_frame(&mut self, dt_sec: f32) -> FrameScene {
        self.dock_spring.step(dt_sec);
        let scene = match &self.route {
            PureRoute::Home => {
                self.home_scroll.step(dt_sec);
                let workspaces = self.visible_workspaces();
                let s = layout_studio_home(
                    self.viewport_w,
                    self.viewport_h,
                    &self.theme,
                    self.active_tab,
                    self.dock_spring.value,
                    self.home_scroll.offset_dp,
                    &workspaces,
                );
                self.home_scroll.max_scroll_dp = s.max_scroll_dp;
                s
            }
            PureRoute::Workspace { title, .. } => {
                self.chat_scroll.step(dt_sec);
                let s = layout_workspace_chat(
                    self.viewport_w,
                    self.viewport_h,
                    &self.theme,
                    title,
                    self.chat_scroll.offset_dp,
                    &self.messages,
                );
                self.chat_scroll.max_scroll_dp = s.max_scroll_dp;
                s
            }
            PureRoute::Settings => {
                layout_settings_screen(self.viewport_w, self.viewport_h, &self.theme, self.glass_preset, self.wallpaper, &self.pacer)
            }
            PureRoute::Models => {
                self.models_scroll.step(dt_sec);
                let s = layout_models_screen(self.viewport_w, self.viewport_h, &self.theme, &self.hardware_profile, self.models_scroll.offset_dp);
                self.models_scroll.max_scroll_dp = s.max_scroll_dp;
                s
            }
        };
        self.last_scene = Some(scene.clone());
        scene
    }

    /// Dispatches a touch-up tap in dp coordinates against the current frame's hit-boxes.
    pub fn on_tap(&mut self, x: f32, y: f32) -> bool {
        let Some(scene) = self.last_scene.clone() else {
            return false;
        };
        for hb in scene.hit_boxes.iter().rev() {
            if hb.rect.contains(x, y) {
                match &hb.target {
                    HitTarget::Tab(tab) => self.select_tab(*tab),
                    HitTarget::Workspace(id) => {
                        let title = self.visible_workspaces().into_iter().find(|w| w.id == *id).map(|w| w.title).unwrap_or_else(|| id.clone());
                        self.open_workspace(id.clone(), title);
                    }
                    HitTarget::BackButton => {
                        self.on_back();
                    }
                    HitTarget::ThemeToggle => self.toggle_theme(),
                    HitTarget::SendPrompt => {
                        self.send_user_message("Run local inference");
                    }
                    HitTarget::OpenSettings => self.open_settings(),
                    HitTarget::OpenModels => self.open_models(),
                    HitTarget::CycleGlassPreset => self.glass_preset = self.glass_preset.next(),
                    HitTarget::CycleWallpaper => self.wallpaper = self.wallpaper.next(),
                }
                return true;
            }
        }
        false
    }

    /// Parses streaming assistant Markdown directly inside Rust for GPU text rendering.
    pub fn update_streaming_reply(&mut self, markdown_text: &str) {
        self.active_markdown_blocks = markdown_parse_blocks(markdown_text.to_string());
    }
}
