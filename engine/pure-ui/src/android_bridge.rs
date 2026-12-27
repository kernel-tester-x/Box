//! Thin `#[repr(C)]` Android native surface bridge for `box-pure-ui`.
//!
//! Exposes a zero-Compose lifecycle so an Android `SurfaceView` or
//! `NativeActivity` can step the 120 Hz spring/scroll loop, dispatch touch
//! taps, drags, flings, and hardware back events, and blit the RGBA8888 pixel
//! buffer straight to an `ANativeWindow`.

use crate::app::BoxPureApp;
use crate::renderer::{LiquidGlassRenderer, PixelSurface};

/// Opaque session owning the pure-Rust app state machine and RGBA framebuffer.
pub struct PureUiSession {
    pub app: BoxPureApp,
    pub surface: PixelSurface,
    pub renderer: LiquidGlassRenderer,
    pub frame_count: u64,
}

impl PureUiSession {
    pub fn new(viewport_w_dp: f32, viewport_h_dp: f32, density: f32) -> Self {
        let scale = density.clamp(0.25, 4.0);
        let px_w = (viewport_w_dp.max(64.0) * scale).round() as u32;
        let px_h = (viewport_h_dp.max(64.0) * scale).round() as u32;
        Self {
            app: BoxPureApp::new(viewport_w_dp, viewport_h_dp),
            surface: PixelSurface::new(px_w, px_h, scale),
            renderer: LiquidGlassRenderer,
            frame_count: 0,
        }
    }

    pub fn tick_and_render(&mut self, dt_sec: f32) -> usize {
        let scene = self.app.tick_frame(dt_sec);
        let cmd_count = scene.commands.len();
        self.renderer.render(&scene, &mut self.surface);
        self.frame_count += 1;
        cmd_count
    }

    pub fn on_tap_px(&mut self, x_px: f32, y_px: f32) -> bool {
        let x_dp = x_px / self.surface.scale_dp;
        let y_dp = y_px / self.surface.scale_dp;
        self.app.on_tap(x_dp, y_dp)
    }

    pub fn on_scroll_px(&mut self, delta_y_px: f32) {
        self.app.on_scroll(delta_y_px / self.surface.scale_dp);
    }

    pub fn on_fling_px(&mut self, velocity_y_px_sec: f32) {
        self.app.on_fling(velocity_y_px_sec / self.surface.scale_dp);
    }
}

/// Allocates a new `PureUiSession` for an Android native surface.
#[no_mangle]
pub extern "C" fn box_pure_ui_create(viewport_w_dp: f32, viewport_h_dp: f32, density: f32) -> *mut PureUiSession {
    Box::into_raw(Box::new(PureUiSession::new(viewport_w_dp, viewport_h_dp, density)))
}

/// Advances animations and scroll physics by `dt_sec` and rasterizes the frame.
#[no_mangle]
pub unsafe extern "C" fn box_pure_ui_tick_frame(session: *mut PureUiSession, dt_sec: f32) -> u32 {
    if let Some(s) = session.as_mut() {
        s.tick_and_render(dt_sec) as u32
    } else {
        0
    }
}

/// Dispatches a touch tap in physical pixels; returns `1` if handled, `0` otherwise.
#[no_mangle]
pub unsafe extern "C" fn box_pure_ui_on_tap(session: *mut PureUiSession, x_px: f32, y_px: f32) -> u8 {
    if let Some(s) = session.as_mut() {
        u8::from(s.on_tap_px(x_px, y_px))
    } else {
        0
    }
}

/// Dispatches a vertical scroll drag in physical pixels.
#[no_mangle]
pub unsafe extern "C" fn box_pure_ui_on_scroll(session: *mut PureUiSession, delta_y_px: f32) {
    if let Some(s) = session.as_mut() {
        s.on_scroll_px(delta_y_px);
    }
}

/// Dispatches a vertical fling gesture velocity in physical pixels per second.
#[no_mangle]
pub unsafe extern "C" fn box_pure_ui_on_fling(session: *mut PureUiSession, velocity_y_px_sec: f32) {
    if let Some(s) = session.as_mut() {
        s.on_fling_px(velocity_y_px_sec);
    }
}

/// Dispatches an Android back press; returns `1` if consumed by the UI.
#[no_mangle]
pub unsafe extern "C" fn box_pure_ui_on_back(session: *mut PureUiSession) -> u8 {
    if let Some(s) = session.as_mut() {
        u8::from(s.app.on_back())
    } else {
        0
    }
}

/// Returns a read-only pointer to the latest RGBA8888 pixel buffer.
#[no_mangle]
pub unsafe extern "C" fn box_pure_ui_frame_ptr(session: *const PureUiSession) -> *const u8 {
    if let Some(s) = session.as_ref() {
        s.surface.pixels.as_ptr()
    } else {
        std::ptr::null()
    }
}

/// Returns the byte length of the latest RGBA8888 pixel buffer.
#[no_mangle]
pub unsafe extern "C" fn box_pure_ui_frame_len(session: *const PureUiSession) -> usize {
    if let Some(s) = session.as_ref() {
        s.surface.pixels.len()
    } else {
        0
    }
}

/// Frees a `PureUiSession` created by [`box_pure_ui_create`].
#[no_mangle]
pub unsafe extern "C" fn box_pure_ui_destroy(session: *mut PureUiSession) {
    if !session.is_null() {
        drop(Box::from_raw(session));
    }
}
