//! Complete pure-Rust interactive state machine for Box (`BoxPureApp`),
//! mirroring the Minimal Studio Liquid Glass 3-tab UI without Jetpack Compose.

use crate::layout::{layout_studio_home, FrameScene, HitTarget};
use crate::theme::{Spring1D, StudioTheme};
use box_engine::{
    catalog_workspaces_for_tab, hardware_build_tuning_plan, hardware_moto_g45_profile, markdown_parse_blocks, settings_default, AppSettings,
    InferenceTuningPlan, MarkdownBlock, RuntimeBackend, StudioTab, ThermalState, WorkspaceDescriptor,
};

/// Active navigation destination in the pure-Rust UI.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum PureRoute {
    Home,
    Workspace { id: String, title: String },
}

/// Top-level pure-Rust UI application state driven at 120 Hz.
pub struct BoxPureApp {
    pub viewport_w: f32,
    pub viewport_h: f32,
    pub settings: AppSettings,
    pub theme: StudioTheme,
    pub active_tab: StudioTab,
    pub route: PureRoute,
    pub dock_spring: Spring1D,
    pub tuning_plan: InferenceTuningPlan,
    pub last_scene: Option<FrameScene>,
    pub active_markdown_blocks: Vec<MarkdownBlock>,
}

impl BoxPureApp {
    pub fn new(viewport_w: f32, viewport_h: f32) -> Self {
        let settings = settings_default();
        let profile = hardware_moto_g45_profile();
        let tuning_plan = hardware_build_tuning_plan(profile, RuntimeBackend::LlamaCppGguf, ThermalState::Nominal, 0);
        Self {
            viewport_w,
            viewport_h,
            settings,
            theme: StudioTheme::dark_obsidian(),
            active_tab: StudioTab::Core,
            route: PureRoute::Home,
            dock_spring: Spring1D::tactile(0.0),
            tuning_plan,
            last_scene: None,
            active_markdown_blocks: Vec::new(),
        }
    }

    pub fn visible_workspaces(&self) -> Vec<WorkspaceDescriptor> {
        catalog_workspaces_for_tab(self.active_tab)
    }

    pub fn select_tab(&mut self, tab: StudioTab) {
        self.active_tab = tab;
        self.route = PureRoute::Home;
        let idx = match tab {
            StudioTab::Core => 0.0,
            StudioTab::Image => 1.0,
            StudioTab::Sound => 2.0,
        };
        self.dock_spring.set_target(idx);
    }

    pub fn toggle_theme(&mut self) {
        self.theme = if self.theme.dark_mode { StudioTheme::light_chalk() } else { StudioTheme::dark_obsidian() };
    }

    pub fn tick_frame(&mut self, dt_sec: f32) -> FrameScene {
        self.dock_spring.step(dt_sec);
        let workspaces = self.visible_workspaces();
        let scene = layout_studio_home(self.viewport_w, self.viewport_h, &self.theme, self.active_tab, self.dock_spring.value, &workspaces);
        self.last_scene = Some(scene.clone());
        scene
    }

    pub fn on_tap(&mut self, x: f32, y: f32) -> bool {
        let Some(scene) = self.last_scene.clone() else {
            return false;
        };
        for hb in scene.hit_boxes.iter().rev() {
            if hb.rect.contains(x, y) {
                match &hb.target {
                    HitTarget::Tab(tab) => self.select_tab(*tab),
                    HitTarget::Workspace(id) => {
                        let title = self
                            .visible_workspaces()
                            .into_iter()
                            .find(|w| w.id == *id)
                            .map(|w| w.title)
                            .unwrap_or_else(|| id.clone());
                        self.route = PureRoute::Workspace { id: id.clone(), title };
                    }
                    HitTarget::BackButton => self.route = PureRoute::Home,
                    HitTarget::ThemeToggle => self.toggle_theme(),
                }
                return true;
            }
        }
        false
    }

    pub fn update_streaming_reply(&mut self, markdown_text: &str) {
        self.active_markdown_blocks = markdown_parse_blocks(markdown_text.to_string());
    }
}
