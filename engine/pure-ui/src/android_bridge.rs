//! Thin `#[repr(C)]` Android native surface bridge for `box-pure-ui`.
//!
//! Exposes a zero-Compose lifecycle so an Android `SurfaceView` or
//! `NativeActivity` can step the 120 Hz spring/scroll loop, handle viewport
//! resizes, dispatch touch taps, drags, flings, back events, prompt text
//! input, streaming tokens, local `.gguf` model registration, host actions,
//! and copy the RGBA8888 pixel buffer safely into a direct Android buffer.

use crate::app::{BoxPureApp, HostAction};
use crate::renderer::{LiquidGlassRenderer, PixelSurface};
use std::ffi::{CStr, CString};
use std::os::raw::c_char;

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

    pub fn resize(&mut self, viewport_w_dp: f32, viewport_h_dp: f32, density: f32) {
        let scale = density.clamp(0.25, 4.0);
        let w_dp = viewport_w_dp.max(64.0);
        let h_dp = viewport_h_dp.max(64.0);
        let px_w = (w_dp * scale).round() as u32;
        let px_h = (h_dp * scale).round() as u32;
        self.app.viewport_w = w_dp;
        self.app.viewport_h = h_dp;
        if self.surface.width != px_w || self.surface.height != px_h || (self.surface.scale_dp - scale).abs() > f32::EPSILON {
            self.surface = PixelSurface::new(px_w, px_h, scale);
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

    pub fn poll_host_action_json(&mut self) -> Option<String> {
        let action: HostAction = self.app.poll_host_action()?;
        serde_json::to_string(&action).ok()
    }

    /// Copies the latest RGBA8888 pixels into `dst`, returning bytes copied.
    pub fn copy_pixels_into(&self, dst: &mut [u8]) -> usize {
        let n = self.surface.pixels.len().min(dst.len());
        dst[..n].copy_from_slice(&self.surface.pixels[..n]);
        n
    }
}

unsafe fn cstr_to_string(ptr: *const c_char) -> Option<String> {
    if ptr.is_null() {
        return None;
    }
    CStr::from_ptr(ptr).to_str().ok().map(|s| s.to_string())
}

/// Allocates a new `PureUiSession` for an Android native surface.
#[no_mangle]
pub extern "C" fn box_pure_ui_create(viewport_w_dp: f32, viewport_h_dp: f32, density: f32) -> *mut PureUiSession {
    Box::into_raw(Box::new(PureUiSession::new(viewport_w_dp, viewport_h_dp, density)))
}

/// Updates the session viewport and pixel surface dimensions on rotation or resize.
#[no_mangle]
pub unsafe extern "C" fn box_pure_ui_resize(session: *mut PureUiSession, viewport_w_dp: f32, viewport_h_dp: f32, density: f32) {
    if let Some(s) = session.as_mut() {
        s.resize(viewport_w_dp, viewport_h_dp, density);
    }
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

/// Updates the live prompt draft text from the Android IME input bar.
#[no_mangle]
pub unsafe extern "C" fn box_pure_ui_set_draft(session: *mut PureUiSession, draft_utf8: *const c_char) {
    if let (Some(s), Some(text)) = (session.as_mut(), cstr_to_string(draft_utf8)) {
        s.app.set_draft(text);
    }
}

/// Submits a user prompt and enqueues `HostAction::StartInference`.
#[no_mangle]
pub unsafe extern "C" fn box_pure_ui_submit_prompt(session: *mut PureUiSession, prompt_utf8: *const c_char) {
    if let (Some(s), Some(text)) = (session.as_mut(), cstr_to_string(prompt_utf8)) {
        s.app.send_user_message(text);
    }
}

/// Appends a streamed token from the native inference worker.
#[no_mangle]
pub unsafe extern "C" fn box_pure_ui_append_token(session: *mut PureUiSession, token_utf8: *const c_char) {
    if let (Some(s), Some(tok)) = (session.as_mut(), cstr_to_string(token_utf8)) {
        s.app.append_assistant_token(&tok);
    }
}

/// Marks the active streamed assistant reply as complete.
#[no_mangle]
pub unsafe extern "C" fn box_pure_ui_finish_reply(session: *mut PureUiSession) {
    if let Some(s) = session.as_mut() {
        s.app.finish_assistant_reply();
    }
}

/// Registers an imported local `.gguf` file and activates it for inference.
#[no_mangle]
pub unsafe extern "C" fn box_pure_ui_register_local_model(
    session: *mut PureUiSession,
    name_utf8: *const c_char,
    path_utf8: *const c_char,
    size_mb: u32,
) {
    if let (Some(s), Some(name), Some(path)) = (session.as_mut(), cstr_to_string(name_utf8), cstr_to_string(path_utf8)) {
        s.app.register_local_model(name, path, size_mb);
    }
}

/// Polls the next queued `HostAction` as a newly allocated C string (caller frees
/// via [`box_pure_ui_free_string`]), or null if the queue is empty.
#[no_mangle]
pub unsafe extern "C" fn box_pure_ui_poll_host_action_json(session: *mut PureUiSession) -> *mut c_char {
    let Some(s) = session.as_mut() else {
        return std::ptr::null_mut();
    };
    let Some(json) = s.poll_host_action_json() else {
        return std::ptr::null_mut();
    };
    CString::new(json).map(CString::into_raw).unwrap_or(std::ptr::null_mut())
}

/// Frees a string returned by [`box_pure_ui_poll_host_action_json`].
#[no_mangle]
pub unsafe extern "C" fn box_pure_ui_free_string(ptr: *mut c_char) {
    if !ptr.is_null() {
        drop(CString::from_raw(ptr));
    }
}

/// Returns the current framebuffer width in physical pixels.
#[no_mangle]
pub unsafe extern "C" fn box_pure_ui_surface_width(session: *const PureUiSession) -> u32 {
    session.as_ref().map(|s| s.surface.width).unwrap_or(0)
}

/// Returns the current framebuffer height in physical pixels.
#[no_mangle]
pub unsafe extern "C" fn box_pure_ui_surface_height(session: *const PureUiSession) -> u32 {
    session.as_ref().map(|s| s.surface.height).unwrap_or(0)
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

/// Bounds-checked copy of the RGBA8888 framebuffer into a caller-owned buffer.
#[no_mangle]
pub unsafe extern "C" fn box_pure_ui_copy_frame_rgba(session: *const PureUiSession, dst: *mut u8, dst_cap: usize) -> usize {
    if dst.is_null() || dst_cap == 0 {
        return 0;
    }
    if let Some(s) = session.as_ref() {
        let out = std::slice::from_raw_parts_mut(dst, dst_cap);
        s.copy_pixels_into(out)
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
