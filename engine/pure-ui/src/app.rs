//! Complete pure-Rust interactive state machine for Box (`BoxPureApp`),
//! implementing the Claude warm-obsidian & Artefact Liquid Glass 3-tab Home,
//! streaming AI Chat Workspace, Chat History, 8-model Offline Catalog (+ local
//! `.gguf` import), and Studio Settings without Jetpack Compose.

use crate::layout::{layout_history_screen, layout_studio_home, layout_workspace_chat, ChatBubble, ChatHistoryItem, FrameScene, HitTarget};
use crate::models_view::{evaluate_curated_models, layout_models_screen, LocalModelEntry};
use crate::scroll::ScrollPhysics;
use crate::settings_view::{layout_settings_screen, PureGlassPreset, PureWallpaper};
use crate::telemetry::FramePacer;
use crate::theme::{Spring1D, StudioTheme};
use box_engine::{
    catalog_workspaces_for_tab, hardware_build_tuning_plan, hardware_moto_g45_profile, markdown_parse_blocks, settings_default, AppSettings,
    DeviceHardwareProfile, InferenceTuningPlan, MarkdownBlock, RuntimeBackend, StudioTab, ThermalState, WorkspaceDescriptor,
};
use serde::{Deserialize, Serialize};
use std::collections::VecDeque;

/// Active navigation destination in the pure-Rust UI.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum PureRoute {
    Home,
    Workspace { id: String, title: String },
    History,
    Settings,
    Models,
}

/// Host-side Android action emitted by the pure-Rust UI state machine and
/// polled over JNI by `BoxPureActivity.kt`.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(tag = "type")]
pub enum HostAction {
    OpenKeyboard { current_draft: String },
    PickLocalGgufModel,
    StartInference { model_id: String, model_name: String, model_path: Option<String>, prompt: String, threads: u32, context_length: u32 },
    StopInference,
}

/// Saved local conversation stored in-memory for Chat History browsing/resuming.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct SavedConversation {
    pub id: String,
    pub workspace_id: String,
    pub title: String,
    pub model_name: String,
    pub messages: Vec<ChatBubble>,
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
    pub return_route: Option<PureRoute>,
    pub dock_spring: Spring1D,
    pub home_scroll: ScrollPhysics,
    pub chat_scroll: ScrollPhysics,
    pub models_scroll: ScrollPhysics,
    pub history_scroll: ScrollPhysics,
    pub pacer: FramePacer,
    pub hardware_profile: DeviceHardwareProfile,
    pub tuning_plan: InferenceTuningPlan,
    pub last_scene: Option<FrameScene>,
    pub active_markdown_blocks: Vec<MarkdownBlock>,
    pub messages: Vec<ChatBubble>,
    pub draft_text: String,
    pub is_generating: bool,
    pub selected_model_id: String,
    pub local_models: Vec<LocalModelEntry>,
    pub conversations: Vec<SavedConversation>,
    pub active_conversation_id: Option<String>,
    next_conversation_seq: u64,
    pending_host_actions: VecDeque<HostAction>,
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
            return_route: None,
            dock_spring: Spring1D::tactile(0.0),
            home_scroll: ScrollPhysics::new(),
            chat_scroll: ScrollPhysics::new(),
            models_scroll: ScrollPhysics::new(),
            history_scroll: ScrollPhysics::new(),
            pacer: FramePacer::new(),
            hardware_profile,
            tuning_plan,
            last_scene: None,
            active_markdown_blocks: Vec::new(),
            messages: Vec::new(),
            draft_text: String::new(),
            is_generating: false,
            selected_model_id: "gemma-3-1b".to_string(),
            local_models: Vec::new(),
            conversations: Vec::new(),
            active_conversation_id: None,
            next_conversation_seq: 1,
            pending_host_actions: VecDeque::new(),
        }
    }

    pub fn visible_workspaces(&self) -> Vec<WorkspaceDescriptor> {
        catalog_workspaces_for_tab(self.active_tab)
    }

    /// Returns the human-readable label of the currently selected model.
    pub fn selected_model_name(&self) -> String {
        if let Some(lm) = self.local_models.iter().find(|m| m.id == self.selected_model_id) {
            return lm.name.clone();
        }
        evaluate_curated_models(&self.hardware_profile)
            .into_iter()
            .find(|m| m.id == self.selected_model_id)
            .map(|m| m.name.to_string())
            .unwrap_or_else(|| "Gemma3-1B-IT".to_string())
    }

    /// Returns the on-device file path if a local `.gguf` model is selected.
    pub fn selected_model_path(&self) -> Option<String> {
        self.local_models.iter().find(|m| m.id == self.selected_model_id).map(|m| m.file_path.clone())
    }

    pub fn select_tab(&mut self, tab: StudioTab) {
        self.active_tab = tab;
        self.route = PureRoute::Home;
        self.return_route = None;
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
        self.is_generating = false;
        self.draft_text.clear();
        self.active_conversation_id = None;
        let model = self.selected_model_name();
        self.messages = vec![ChatBubble { is_user: false, text: format!("{title} ready · {model} ({} threads)", self.tuning_plan.cpu_threads) }];
        self.return_route = Some(PureRoute::Home);
        self.route = PureRoute::Workspace { id, title };
    }

    pub fn open_new_chat(&mut self) {
        self.open_workspace("ai_chat".to_string(), "AI Chat".to_string());
    }

    pub fn open_settings(&mut self) {
        self.return_route = Some(self.route.clone());
        self.route = PureRoute::Settings;
    }

    pub fn open_models(&mut self) {
        self.models_scroll.reset();
        self.return_route = Some(self.route.clone());
        self.route = PureRoute::Models;
    }

    pub fn open_history(&mut self) {
        self.history_scroll.reset();
        self.return_route = Some(self.route.clone());
        self.route = PureRoute::History;
    }

    /// Updates the live prompt draft typed in the Android IME overlay.
    pub fn set_draft(&mut self, draft: impl Into<String>) {
        self.draft_text = draft.into();
    }

    /// Registers an imported local `.gguf` file from Android storage and makes
    /// it the active model immediately.
    pub fn register_local_model(&mut self, name: impl Into<String>, file_path: impl Into<String>, size_mb: u32) -> String {
        let path_str = file_path.into();
        let display_name = name.into();
        if let Some(existing) = self.local_models.iter().find(|m| m.file_path == path_str) {
            self.selected_model_id = existing.id.clone();
            return existing.id.clone();
        }
        let id = format!("local-gguf-{}", self.local_models.len() + 1);
        self.local_models.push(LocalModelEntry { id: id.clone(), name: display_name, file_path: path_str, size_mb });
        self.selected_model_id = id.clone();
        id
    }

    /// Selects a model by ID (either a local `.gguf` or one of the 8 curated models).
    pub fn select_model(&mut self, model_id: impl Into<String>) {
        self.selected_model_id = model_id.into();
        if let Some(prev) = self.return_route.take() {
            if matches!(prev, PureRoute::Workspace { .. }) {
                self.route = prev;
            }
        }
    }

    /// Submits a user prompt into the active chat, starts a streaming assistant
    /// reply bubble, saves to Chat History, and enqueues `HostAction::StartInference`.
    pub fn send_user_message(&mut self, prompt: impl Into<String>) {
        let text = prompt.into();
        let trimmed = text.trim();
        if trimmed.is_empty() {
            return;
        }
        if !matches!(self.route, PureRoute::Workspace { .. }) {
            self.open_new_chat();
        }
        self.draft_text.clear();
        self.messages.push(ChatBubble { is_user: true, text: trimmed.to_string() });
        self.messages.push(ChatBubble { is_user: false, text: String::new() });
        self.is_generating = true;
        self.update_streaming_reply(trimmed);
        self.upsert_active_conversation(trimmed);

        self.pending_host_actions.push_back(HostAction::StartInference {
            model_id: self.selected_model_id.clone(),
            model_name: self.selected_model_name(),
            model_path: self.selected_model_path(),
            prompt: trimmed.to_string(),
            threads: self.tuning_plan.cpu_threads,
            context_length: self.tuning_plan.context_length,
        });
    }

    /// Appends a streamed token from the native GGUF / LiteRT inference worker
    /// into the active assistant message bubble.
    pub fn append_assistant_token(&mut self, token: &str) {
        if token.is_empty() {
            return;
        }
        if !self.is_generating {
            self.is_generating = true;
        }
        let needs_new_bubble = self.messages.last().map(|m| m.is_user).unwrap_or(true);
        if needs_new_bubble {
            self.messages.push(ChatBubble { is_user: false, text: String::new() });
        }
        if let Some(last) = self.messages.last_mut() {
            last.text.push_str(token);
            let latest = last.text.clone();
            self.update_streaming_reply(&latest);
        }
        self.sync_active_conversation();
    }

    /// Marks the active streamed assistant reply as complete.
    pub fn finish_assistant_reply(&mut self) {
        self.is_generating = false;
        self.sync_active_conversation();
    }

    /// Cancels an in-flight generation and notifies the Android host worker.
    pub fn cancel_generation(&mut self) {
        if self.is_generating {
            self.is_generating = false;
            self.pending_host_actions.push_back(HostAction::StopInference);
            self.sync_active_conversation();
        }
    }

    /// Pops the next queued Android host action (e.g. IME keyboard, GGUF picker, inference).
    pub fn poll_host_action(&mut self) -> Option<HostAction> {
        self.pending_host_actions.pop_front()
    }

    /// Returns history summary rows for `PureRoute::History` (most recent first).
    pub fn history_items(&self) -> Vec<ChatHistoryItem> {
        self.conversations
            .iter()
            .rev()
            .map(|c| {
                let preview = c.messages.last().map(|m| m.text.chars().take(48).collect::<String>()).unwrap_or_default();
                ChatHistoryItem {
                    id: c.id.clone(),
                    title: c.title.clone(),
                    model_name: c.model_name.clone(),
                    preview,
                    message_count: c.messages.len(),
                }
            })
            .collect()
    }

    /// Opens a saved conversation from `PureRoute::History`.
    pub fn open_conversation(&mut self, conv_id: &str) -> bool {
        let Some(conv) = self.conversations.iter().find(|c| c.id == conv_id).cloned() else {
            return false;
        };
        self.active_conversation_id = Some(conv.id);
        self.messages = conv.messages;
        self.is_generating = false;
        self.chat_scroll.reset();
        self.return_route = Some(PureRoute::Home);
        self.route = PureRoute::Workspace { id: conv.workspace_id, title: conv.title };
        true
    }

    fn upsert_active_conversation(&mut self, first_prompt: &str) {
        let model_name = self.selected_model_name();
        if let Some(active_id) = self.active_conversation_id.clone() {
            if let Some(conv) = self.conversations.iter_mut().find(|c| c.id == active_id) {
                conv.messages = self.messages.clone();
                conv.model_name = model_name;
                return;
            }
        }
        let id = format!("conv-{}", self.next_conversation_seq);
        self.next_conversation_seq += 1;
        let title: String = first_prompt.chars().take(36).collect();
        let workspace_id = match &self.route {
            PureRoute::Workspace { id, .. } => id.clone(),
            _ => "ai_chat".to_string(),
        };
        self.conversations.push(SavedConversation {
            id: id.clone(),
            workspace_id,
            title,
            model_name: self.selected_model_name(),
            messages: self.messages.clone(),
        });
        self.active_conversation_id = Some(id);
    }

    fn sync_active_conversation(&mut self) {
        let model_name = self.selected_model_name();
        if let Some(active_id) = &self.active_conversation_id {
            if let Some(conv) = self.conversations.iter_mut().find(|c| &c.id == active_id) {
                conv.messages = self.messages.clone();
                conv.model_name = model_name;
            }
        }
    }

    pub fn on_back(&mut self) -> bool {
        if !matches!(self.route, PureRoute::Home) {
            if let Some(prev) = self.return_route.take() {
                self.route = prev;
            } else {
                self.route = PureRoute::Home;
            }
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
            PureRoute::History => self.history_scroll.apply_drag(delta_y_dp),
            PureRoute::Settings => {}
        }
    }

    pub fn on_fling(&mut self, velocity_dp_sec: f32) {
        match self.route {
            PureRoute::Home => self.home_scroll.fling(velocity_dp_sec),
            PureRoute::Workspace { .. } => self.chat_scroll.fling(velocity_dp_sec),
            PureRoute::Models => self.models_scroll.fling(velocity_dp_sec),
            PureRoute::History => self.history_scroll.fling(velocity_dp_sec),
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
                let model_label = self.selected_model_name();
                let s = layout_workspace_chat(
                    self.viewport_w,
                    self.viewport_h,
                    &self.theme,
                    title,
                    &model_label,
                    &self.draft_text,
                    self.is_generating,
                    self.chat_scroll.offset_dp,
                    &self.messages,
                );
                self.chat_scroll.max_scroll_dp = s.max_scroll_dp;
                s
            }
            PureRoute::History => {
                self.history_scroll.step(dt_sec);
                let items = self.history_items();
                let s = layout_history_screen(self.viewport_w, self.viewport_h, &self.theme, &items, self.history_scroll.offset_dp);
                self.history_scroll.max_scroll_dp = s.max_scroll_dp;
                s
            }
            PureRoute::Settings => {
                layout_settings_screen(self.viewport_w, self.viewport_h, &self.theme, self.glass_preset, self.wallpaper, &self.pacer)
            }
            PureRoute::Models => {
                self.models_scroll.step(dt_sec);
                let s = layout_models_screen(
                    self.viewport_w,
                    self.viewport_h,
                    &self.theme,
                    &self.hardware_profile,
                    &self.local_models,
                    &self.selected_model_id,
                    self.models_scroll.offset_dp,
                );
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
                    HitTarget::FocusPromptInput => {
                        self.pending_host_actions.push_back(HostAction::OpenKeyboard { current_draft: self.draft_text.clone() });
                    }
                    HitTarget::SendPrompt => {
                        let prompt = if self.draft_text.trim().is_empty() { "Hello from Box Pure Rust".to_string() } else { self.draft_text.clone() };
                        self.send_user_message(prompt);
                    }
                    HitTarget::StopGeneration => self.cancel_generation(),
                    HitTarget::OpenSettings => self.open_settings(),
                    HitTarget::OpenModels => self.open_models(),
                    HitTarget::OpenHistory => self.open_history(),
                    HitTarget::NewChat => self.open_new_chat(),
                    HitTarget::ImportLocalModel => {
                        self.pending_host_actions.push_back(HostAction::PickLocalGgufModel);
                    }
                    HitTarget::SelectModel(id) => self.select_model(id.clone()),
                    HitTarget::OpenConversation(conv_id) => {
                        self.open_conversation(conv_id);
                    }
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
