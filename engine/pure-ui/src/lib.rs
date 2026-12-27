//! `box-pure-ui`: Experimental pure-Rust Minimal Studio Liquid Glass UI crate.
//!
//! Renders Box's identical 3-tab studio (`Core`, `Image`, `Sound`), all 18
//! workspaces, concentric glass geometry, and 120 Hz spring physics directly
//! from Rust — ready for `wgpu` / `android-activity` native surface binding.

pub mod app;
pub mod layout;
pub mod theme;

pub use app::{BoxPureApp, PureRoute};
pub use layout::{DrawCommand, FrameScene, HitBox, HitTarget, RectDp};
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
    fn streaming_markdown_updates_render_blocks() {
        let mut app = BoxPureApp::new(412.0, 915.0);
        app.update_streaming_reply("# Box Pure Rust\n\n```rust\nfn main() {}\n```");
        assert_eq!(app.active_markdown_blocks.len(), 2);
    }
}
