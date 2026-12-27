//! `box-pure-ui`: Pure-Rust Claude Warm-Obsidian & Artefact Liquid Glass UI crate.
//!
//! Renders Box's complete 5-screen studio experience (3-tab Home with 3-action
//! floating dock, streaming AI Chat Workspace with Claude "Ask Box" bar,
//! Chat History, 8-model Offline Catalog + local `.gguf` import, and Studio
//! Settings), concentric glass geometry, 120 Hz spring + inertial scroll
//! physics, 120 Hz frame-pacer telemetry, Android JNI/C-ABI surface & inference
//! bridge, and both an RGBA8888 SDF rasterizer and WGSL `wgpu` shader path
//! directly from Rust — zero Compose.

pub mod android_bridge;
pub mod app;
pub mod font;
pub mod jni_bridge;
pub mod layout;
pub mod models_view;
pub mod renderer;
pub mod scroll;
pub mod settings_view;
pub mod telemetry;
pub mod theme;

/// Embedded WGSL Liquid Glass SDF shader source for `wgpu` / Vulkan backends.
pub const LIQUID_GLASS_WGSL: &str = include_str!("shaders/liquid_glass.wgsl");

pub use android_bridge::PureUiSession;
pub use app::{BoxPureApp, HostAction, PureRoute, SavedConversation};
pub use layout::{ChatBubble, ChatHistoryItem, DrawCommand, FrameScene, HitBox, HitTarget, RectDp};
pub use models_view::{evaluate_curated_models, LocalModelEntry, ModelFitCard};
pub use renderer::{LiquidGlassRenderer, PixelSurface};
pub use scroll::ScrollPhysics;
pub use settings_view::{PureGlassPreset, PureWallpaper};
pub use telemetry::{FramePacer, FRAME_BUDGET_120HZ_MS};
pub use theme::{RgbaColor, Spring1D, StudioTheme};

#[cfg(test)]
mod tests {
    use super::*;
    use box_engine::StudioTab;

    #[test]
    fn spring_converges_smoothly_at_120hz() {
        let mut s = Spring1D::tactile(0.0);
        s.set_target(1.0);
        for _ in 0..90 {
            s.step(1.0 / 120.0);
        }
        assert!(s.is_settled());
        assert!((s.value - 1.0).abs() < 0.001);
    }

    #[test]
    fn pure_app_renders_tabs_and_dispatches_touch_events() {
        let mut app = BoxPureApp::new(412.0, 915.0);
        let scene = app.tick_frame(1.0 / 120.0);
        assert!(!scene.commands.is_empty());
        assert_eq!(app.visible_workspaces().len(), 6);

        let img_hb = scene.hit_boxes.iter().find(|h| h.target == HitTarget::Tab(StudioTab::Image)).unwrap();
        assert!(app.on_tap(img_hb.rect.x + 10.0, img_hb.rect.y + 10.0));
        assert_eq!(app.active_tab, StudioTab::Image);
        assert_eq!(app.visible_workspaces().len(), 8);

        let toggle_hb = scene.hit_boxes.iter().find(|h| h.target == HitTarget::ThemeToggle).unwrap();
        assert!(app.on_tap(toggle_hb.rect.x + 5.0, toggle_hb.rect.y + 5.0));
        assert!(!app.theme.dark_mode);
    }

    #[test]
    fn tapping_workspace_card_opens_chat_streams_tokens_and_returns_home() {
        let mut app = BoxPureApp::new(412.0, 915.0);
        let home = app.tick_frame(1.0 / 120.0);
        let ws_hb = home.hit_boxes.iter().find(|h| matches!(h.target, HitTarget::Workspace(_))).unwrap();
        assert!(app.on_tap(ws_hb.rect.x + 12.0, ws_hb.rect.y + 12.0));
        assert!(matches!(app.route, PureRoute::Workspace { .. }));
        assert_eq!(app.messages.len(), 1);

        // Tap Claude "Ask Box" input area -> emits OpenKeyboard host action
        let chat = app.tick_frame(1.0 / 120.0);
        let input_hb = chat.hit_boxes.iter().find(|h| h.target == HitTarget::FocusPromptInput).unwrap();
        assert!(app.on_tap(input_hb.rect.x + 8.0, input_hb.rect.y + 8.0));
        assert!(matches!(app.poll_host_action(), Some(HostAction::OpenKeyboard { .. })));

        // Type draft and tap Send -> emits StartInference and streams tokens
        app.set_draft("Explain Rust lifetimes");
        let chat = app.tick_frame(1.0 / 120.0);
        let send_hb = chat.hit_boxes.iter().find(|h| h.target == HitTarget::SendPrompt).unwrap();
        assert!(app.on_tap(send_hb.rect.x + 8.0, send_hb.rect.y + 8.0));
        assert!(app.is_generating);
        assert_eq!(app.messages.len(), 3);
        assert!(matches!(app.poll_host_action(), Some(HostAction::StartInference { .. })));

        app.append_assistant_token("Lifetimes ");
        app.append_assistant_token("guarantee memory safety.");
        app.finish_assistant_reply();
        assert!(!app.is_generating);
        assert_eq!(app.messages[2].text, "Lifetimes guarantee memory safety.");

        let back_hb = chat.hit_boxes.iter().find(|h| h.target == HitTarget::BackButton).unwrap();
        assert!(app.on_tap(back_hb.rect.x + 8.0, back_hb.rect.y + 8.0));
        assert_eq!(app.route, PureRoute::Home);
    }

    #[test]
    fn settings_screen_cycles_glass_preset_and_wallpaper_live() {
        let mut app = BoxPureApp::new(412.0, 915.0);
        let home = app.tick_frame(1.0 / 120.0);
        let set_hb = home.hit_boxes.iter().find(|h| h.target == HitTarget::OpenSettings).unwrap();
        assert!(app.on_tap(set_hb.rect.x + 8.0, set_hb.rect.y + 8.0));
        assert_eq!(app.route, PureRoute::Settings);

        let settings_scene = app.tick_frame(1.0 / 120.0);
        let glass_hb = settings_scene.hit_boxes.iter().find(|h| h.target == HitTarget::CycleGlassPreset).unwrap();
        assert!(app.on_tap(glass_hb.rect.x + 10.0, glass_hb.rect.y + 10.0));
        assert_eq!(app.glass_preset, PureGlassPreset::Clear);

        let wall_hb = settings_scene.hit_boxes.iter().find(|h| h.target == HitTarget::CycleWallpaper).unwrap();
        assert!(app.on_tap(wall_hb.rect.x + 10.0, wall_hb.rect.y + 10.0));
        assert_eq!(app.wallpaper, PureWallpaper::Aurora);

        assert!(app.on_back());
        assert_eq!(app.route, PureRoute::Home);
    }

    #[test]
    fn models_screen_lists_all_8_llm_models_and_supports_local_gguf_import() {
        let mut app = BoxPureApp::new(412.0, 915.0);
        let home = app.tick_frame(1.0 / 120.0);
        let mod_hb = home.hit_boxes.iter().find(|h| h.target == HitTarget::OpenModels).unwrap();
        assert!(app.on_tap(mod_hb.rect.x + 8.0, mod_hb.rect.y + 8.0));
        assert_eq!(app.route, PureRoute::Models);

        let cards = evaluate_curated_models(&app.hardware_profile);
        assert_eq!(cards.len(), 8);
        assert_eq!(cards[0].name, "Gemma-4-E2B-it");
        assert_eq!(cards[7].name, "DeepSeek-R1-Distill-Qwen-1.5B");
        assert!(cards[5].fits_comfortably); // Gemma3-1B-IT fits easily on 8 GB Moto G45

        // Tap "+ Import" -> emits PickLocalGgufModel host action
        let models_scene = app.tick_frame(1.0 / 120.0);
        let import_hb = models_scene.hit_boxes.iter().find(|h| h.target == HitTarget::ImportLocalModel).unwrap();
        assert!(app.on_tap(import_hb.rect.x + 8.0, import_hb.rect.y + 8.0));
        assert_eq!(app.poll_host_action(), Some(HostAction::PickLocalGgufModel));

        // Register imported .gguf model -> becomes active
        let local_id = app.register_local_model("Qwen3.5-4B-Q4_K_M.gguf", "/storage/emulated/0/Download/Qwen3.5-4B-Q4_K_M.gguf", 2650);
        assert_eq!(app.selected_model_id, local_id);
        assert_eq!(app.selected_model_name(), "Qwen3.5-4B-Q4_K_M.gguf");
        assert!(app.selected_model_path().unwrap().ends_with(".gguf"));
    }

    #[test]
    fn chat_history_saves_lists_and_resumes_conversations() {
        let mut app = BoxPureApp::new(412.0, 915.0);
        app.open_new_chat();
        app.send_user_message("Summarize Moto G45 specs");
        app.append_assistant_token("Snapdragon 6s Gen 3, 120Hz LCD.");
        app.finish_assistant_reply();
        assert_eq!(app.history_items().len(), 1);

        // Navigate Home -> History via bottom dock
        assert!(app.on_back());
        assert_eq!(app.route, PureRoute::Home);
        let home = app.tick_frame(1.0 / 120.0);
        let hist_hb = home.hit_boxes.iter().find(|h| h.target == HitTarget::OpenHistory).unwrap();
        assert!(app.on_tap(hist_hb.rect.x + 8.0, hist_hb.rect.y + 8.0));
        assert_eq!(app.route, PureRoute::History);

        // Tap saved conversation -> resumes chat with full messages
        let hist_scene = app.tick_frame(1.0 / 120.0);
        let conv_hb = hist_scene.hit_boxes.iter().find(|h| matches!(h.target, HitTarget::OpenConversation(_))).unwrap();
        assert!(app.on_tap(conv_hb.rect.x + 12.0, conv_hb.rect.y + 12.0));
        assert!(matches!(app.route, PureRoute::Workspace { .. }));
        assert_eq!(app.messages.len(), 3);
        assert_eq!(app.messages[2].text, "Snapdragon 6s Gen 3, 120Hz LCD.");
    }

    #[test]
    fn stop_generation_cancels_and_emits_stop_host_action() {
        let mut app = BoxPureApp::new(412.0, 915.0);
        app.open_new_chat();
        app.send_user_message("Write a long poem");
        let _ = app.poll_host_action(); // consume StartInference
        assert!(app.is_generating);

        let chat = app.tick_frame(1.0 / 120.0);
        let stop_hb = chat.hit_boxes.iter().find(|h| h.target == HitTarget::StopGeneration).unwrap();
        assert!(app.on_tap(stop_hb.rect.x + 8.0, stop_hb.rect.y + 8.0));
        assert!(!app.is_generating);
        assert_eq!(app.poll_host_action(), Some(HostAction::StopInference));
    }

    #[test]
    fn scroll_physics_flings_and_clamps_overscroll_at_120hz() {
        let mut sp = ScrollPhysics::new();
        sp.max_scroll_dp = 240.0;
        sp.fling(1200.0);
        for _ in 0..180 {
            sp.step(1.0 / 120.0);
        }
        assert!(sp.offset_dp > 0.0 && sp.offset_dp <= 240.0);
        assert!(sp.velocity_dp_sec.abs() < 5.0);

        sp.apply_drag(-500.0);
        for _ in 0..120 {
            sp.step(1.0 / 120.0);
        }
        assert_eq!(sp.offset_dp, 0.0);
    }

    #[test]
    fn frame_pacer_tracks_120hz_budget_and_jank() {
        let mut pacer = FramePacer::new();
        for _ in 0..9 {
            pacer.record_frame_ms(4.0);
        }
        pacer.record_frame_ms(12.0);
        assert_eq!(pacer.total_frames, 10);
        assert_eq!(pacer.jank_frames, 1);
        assert!((pacer.smooth_pct() - 90.0).abs() < 0.01);
        assert!((pacer.worst_frame_ms() - 12.0).abs() < 0.01);
        assert!(pacer.badge_label().contains("120Hz"));
    }

    #[test]
    fn streaming_markdown_updates_render_blocks() {
        let mut app = BoxPureApp::new(412.0, 915.0);
        app.update_streaming_reply("# Box Pure Rust\n\n```rust\nfn main() {}\n```");
        assert_eq!(app.active_markdown_blocks.len(), 2);
    }

    #[test]
    fn renderer_draws_obsidian_canvas_and_liquid_glass_cards() {
        let mut app = BoxPureApp::new(360.0, 640.0);
        let scene = app.tick_frame(1.0 / 120.0);
        let mut surface = PixelSurface::new(180, 320, 0.5);
        LiquidGlassRenderer.render(&scene, &mut surface);

        assert_eq!(surface.pixels.len(), 180 * 320 * 4);
        let corner = surface.pixel_at(0, 319);
        assert_eq!(corner[3], 255);
        assert!(surface.mean_luminance() < 0.25);
    }

    #[test]
    fn renderer_light_mode_flips_canvas_luminance() {
        let mut app = BoxPureApp::new(360.0, 640.0);
        let dark_scene = app.tick_frame(1.0 / 120.0);
        let mut dark_surface = PixelSurface::new(180, 320, 0.5);
        LiquidGlassRenderer.render(&dark_scene, &mut dark_surface);

        app.toggle_theme();
        let light_scene = app.tick_frame(1.0 / 120.0);
        let mut light_surface = PixelSurface::new(180, 320, 0.5);
        LiquidGlassRenderer.render(&light_scene, &mut light_surface);

        assert!(light_surface.mean_luminance() > dark_surface.mean_luminance() + 0.4);
    }

    #[test]
    fn android_c_abi_lifecycle_handles_scroll_and_back() {
        unsafe {
            let session = android_bridge::box_pure_ui_create(360.0, 640.0, 0.5);
            assert!(!session.is_null());
            let cmds = android_bridge::box_pure_ui_tick_frame(session, 1.0 / 120.0);
            assert!(cmds > 5);
            android_bridge::box_pure_ui_on_scroll(session, 40.0);
            android_bridge::box_pure_ui_on_fling(session, 300.0);
            let _ = android_bridge::box_pure_ui_tick_frame(session, 1.0 / 120.0);
            assert_eq!(android_bridge::box_pure_ui_on_back(session), 0);
            let len = android_bridge::box_pure_ui_frame_len(session);
            assert_eq!(len, 180 * 320 * 4);
            let ptr = android_bridge::box_pure_ui_frame_ptr(session);
            assert!(!ptr.is_null());
            android_bridge::box_pure_ui_destroy(session);
        }
    }

    #[test]
    fn jni_streaming_chat_and_local_gguf_bridge_round_trip() {
        unsafe {
            let handle = jni_bridge::jni_create_session(412.0, 915.0, 1.0);
            assert!(handle > 0);
            jni_bridge::jni_register_local_model(handle, "Gemma-4-E2B.gguf", "/sdcard/Download/Gemma-4-E2B.gguf", 1850);
            jni_bridge::jni_set_draft(handle, "Test local GGUF");
            jni_bridge::jni_submit_prompt(handle, "Test local GGUF");

            let action_json = jni_bridge::jni_poll_host_action_json(handle).expect("StartInference action expected");
            assert!(action_json.contains("StartInference"));
            assert!(action_json.contains("Gemma-4-E2B.gguf"));
            assert!(action_json.contains("Test local GGUF"));

            jni_bridge::jni_append_token(handle, "Hello ");
            jni_bridge::jni_append_token(handle, "offline!");
            jni_bridge::jni_finish_reply(handle);
            assert!(jni_bridge::jni_tick_session(handle, 1.0 / 120.0) > 5);
            jni_bridge::jni_destroy_session(handle);
        }
    }

    #[test]
    fn wgsl_liquid_glass_shader_contains_sdf_and_entrypoints() {
        assert!(LIQUID_GLASS_WGSL.contains("fn vs_main"));
        assert!(LIQUID_GLASS_WGSL.contains("fn fs_main"));
        assert!(LIQUID_GLASS_WGSL.contains("sdf_rounded_box"));
    }

    #[test]
    fn jni_resize_and_bounds_checked_copy_work() {
        unsafe {
            let handle = jni_bridge::jni_create_session(360.0, 640.0, 0.5);
            assert_eq!(jni_bridge::jni_surface_dims(handle), (180, 320));
            jni_bridge::jni_resize_session(handle, 400.0, 800.0, 0.5);
            assert_eq!(jni_bridge::jni_surface_dims(handle), (200, 400));
            assert!(jni_bridge::jni_tick_session(handle, 1.0 / 120.0) > 5);

            let mut small = vec![0u8; 64];
            assert_eq!(jni_bridge::jni_copy_frame_into(handle, &mut small), 64);

            let mut full = vec![0u8; 200 * 400 * 4];
            assert_eq!(jni_bridge::jni_copy_frame_into(handle, &mut full), full.len());
            assert!(full.iter().any(|&b| b != 0));
            jni_bridge::jni_destroy_session(handle);
        }
    }

    #[test]
    fn bitmap_font_renders_legible_pixels() {
        let mut surface = PixelSurface::new(120, 32, 1.0);
        let plotted = font::draw_text(&mut surface, 4.0, 6.0, "BOX 120HZ", 14.0, RgbaColor { r: 0.9, g: 0.85, b: 0.82, a: 1.0 }, true);
        assert!(plotted > 80);
    }
}
