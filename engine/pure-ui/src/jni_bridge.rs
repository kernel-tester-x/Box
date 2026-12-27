//! Android JNI glue matching `android/BoxPureSurfaceHost.kt` 1-to-1.
//!
//! Provides pointer-handle conversion helpers testable on host Linux and the
//! exact `Java_com_box_pureui_BoxPureSurfaceHost_*` symbols when targeting
//! Android (`#[cfg(target_os = "android")]`), including zero-allocation direct
//! `ByteBuffer` framebuffer blit and UTF-8 string bridging via standard JNI
//! vtable calls.

use crate::android_bridge::{
    box_pure_ui_append_token, box_pure_ui_copy_frame_rgba, box_pure_ui_create, box_pure_ui_destroy, box_pure_ui_finish_reply,
    box_pure_ui_free_string, box_pure_ui_poll_host_action_json, box_pure_ui_register_local_model, box_pure_ui_resize, box_pure_ui_set_draft,
    box_pure_ui_submit_prompt, box_pure_ui_surface_height, box_pure_ui_surface_width, box_pure_ui_tick_frame, PureUiSession,
};
use std::ffi::{CStr, CString};

/// Converts a raw [`PureUiSession`] pointer into a Kotlin `Long` handle.
#[inline]
pub fn ptr_to_handle(ptr: *mut PureUiSession) -> i64 {
    ptr as usize as i64
}

/// Recovers a raw [`PureUiSession`] pointer from a Kotlin `Long` handle.
#[inline]
pub fn handle_to_ptr(handle: i64) -> *mut PureUiSession {
    if handle <= 0 {
        std::ptr::null_mut()
    } else {
        handle as usize as *mut PureUiSession
    }
}

/// Host-testable JNI-style lifecycle helper mirroring `BoxPureSurfaceHost.kt`.
pub fn jni_create_session(width_dp: f32, height_dp: f32, density: f32) -> i64 {
    ptr_to_handle(box_pure_ui_create(width_dp, height_dp, density))
}

/// Host-testable JNI-style viewport resize helper.
pub unsafe fn jni_resize_session(handle: i64, width_dp: f32, height_dp: f32, density: f32) {
    box_pure_ui_resize(handle_to_ptr(handle), width_dp, height_dp, density);
}

/// Host-testable JNI-style frame tick helper.
pub unsafe fn jni_tick_session(handle: i64, dt_sec: f32) -> i32 {
    box_pure_ui_tick_frame(handle_to_ptr(handle), dt_sec) as i32
}

/// Host-testable JNI-style surface dimensions helper `(width_px, height_px)`.
pub unsafe fn jni_surface_dims(handle: i64) -> (u32, u32) {
    let ptr = handle_to_ptr(handle) as *const PureUiSession;
    (box_pure_ui_surface_width(ptr), box_pure_ui_surface_height(ptr))
}

/// Host-testable JNI-style RGBA framebuffer copy helper.
pub unsafe fn jni_copy_frame_into(handle: i64, dst: &mut [u8]) -> usize {
    box_pure_ui_copy_frame_rgba(handle_to_ptr(handle) as *const PureUiSession, dst.as_mut_ptr(), dst.len())
}

/// Host-testable JNI-style prompt draft update helper.
pub unsafe fn jni_set_draft(handle: i64, draft: &str) {
    if let Ok(c) = CString::new(draft) {
        box_pure_ui_set_draft(handle_to_ptr(handle), c.as_ptr());
    }
}

/// Host-testable JNI-style prompt submission helper.
pub unsafe fn jni_submit_prompt(handle: i64, prompt: &str) {
    if let Ok(c) = CString::new(prompt) {
        box_pure_ui_submit_prompt(handle_to_ptr(handle), c.as_ptr());
    }
}

/// Host-testable JNI-style streaming token append helper.
pub unsafe fn jni_append_token(handle: i64, token: &str) {
    if let Ok(c) = CString::new(token) {
        box_pure_ui_append_token(handle_to_ptr(handle), c.as_ptr());
    }
}

/// Host-testable JNI-style finish reply helper.
pub unsafe fn jni_finish_reply(handle: i64) {
    box_pure_ui_finish_reply(handle_to_ptr(handle));
}

/// Host-testable JNI-style local GGUF registration helper.
pub unsafe fn jni_register_local_model(handle: i64, name: &str, path: &str, size_mb: u32) {
    if let (Ok(cn), Ok(cp)) = (CString::new(name), CString::new(path)) {
        box_pure_ui_register_local_model(handle_to_ptr(handle), cn.as_ptr(), cp.as_ptr(), size_mb);
    }
}

/// Host-testable JNI-style host-action JSON polling helper.
pub unsafe fn jni_poll_host_action_json(handle: i64) -> Option<String> {
    let raw = box_pure_ui_poll_host_action_json(handle_to_ptr(handle));
    if raw.is_null() {
        return None;
    }
    let out = CStr::from_ptr(raw).to_str().ok().map(|s| s.to_string());
    box_pure_ui_free_string(raw);
    out
}

/// Host-testable JNI-style destroy helper.
pub unsafe fn jni_destroy_session(handle: i64) {
    box_pure_ui_destroy(handle_to_ptr(handle));
}

#[cfg(target_os = "android")]
mod android_jni_exports {
    use super::*;
    use crate::android_bridge::{box_pure_ui_on_back, box_pure_ui_on_fling, box_pure_ui_on_scroll, box_pure_ui_on_tap};
    use std::ffi::c_void;
    use std::os::raw::c_char;

    // Standard JNI 1.4+ function table indices (verified against Oracle JNI spec):
    // 167 = NewStringUTF(JNIEnv*, const char*) -> jstring
    // 169 = GetStringUTFChars(JNIEnv*, jstring, jboolean*) -> const char*
    // 170 = ReleaseStringUTFChars(JNIEnv*, jstring, const char*)
    // 229 = NewDirectByteBuffer(JNIEnv*, void*, jlong) -> jobject
    // 230 = GetDirectBufferAddress(JNIEnv*, jobject) -> void*
    // 231 = GetDirectBufferCapacity(JNIEnv*, jobject) -> jlong
    type NewStringUtfFn = unsafe extern "system" fn(*mut *const *const c_void, *const c_char) -> *mut c_void;
    type GetStringUtfCharsFn = unsafe extern "system" fn(*mut *const *const c_void, *mut c_void, *mut u8) -> *const c_char;
    type ReleaseStringUtfCharsFn = unsafe extern "system" fn(*mut *const *const c_void, *mut c_void, *const c_char);
    type GetDirectBufferAddressFn = unsafe extern "system" fn(*mut *const *const c_void, *mut c_void) -> *mut c_void;
    type GetDirectBufferCapacityFn = unsafe extern "system" fn(*mut *const *const c_void, *mut c_void) -> i64;

    unsafe fn jstring_to_rust(env: *mut *const *const c_void, jstr: *mut c_void) -> Option<String> {
        if env.is_null() || (*env).is_null() || jstr.is_null() {
            return None;
        }
        let vtable = *env;
        let get_chars: GetStringUtfCharsFn = std::mem::transmute(*vtable.add(169));
        let rel_chars: ReleaseStringUtfCharsFn = std::mem::transmute(*vtable.add(170));
        let chars = get_chars(env, jstr, std::ptr::null_mut());
        if chars.is_null() {
            return None;
        }
        let text = CStr::from_ptr(chars).to_str().ok().map(|s| s.to_string());
        rel_chars(env, jstr, chars);
        text
    }

    #[no_mangle]
    pub extern "system" fn Java_com_box_pureui_BoxPureSurfaceHost_nativeCreate(
        _env: *mut c_void,
        _class: *mut c_void,
        width_dp: f32,
        height_dp: f32,
        density: f32,
    ) -> i64 {
        jni_create_session(width_dp, height_dp, density)
    }

    #[no_mangle]
    pub unsafe extern "system" fn Java_com_box_pureui_BoxPureSurfaceHost_nativeResize(
        _env: *mut c_void,
        _class: *mut c_void,
        ptr: i64,
        width_dp: f32,
        height_dp: f32,
        density: f32,
    ) {
        jni_resize_session(ptr, width_dp, height_dp, density);
    }

    #[no_mangle]
    pub unsafe extern "system" fn Java_com_box_pureui_BoxPureSurfaceHost_nativeTickFrame(
        _env: *mut c_void,
        _class: *mut c_void,
        ptr: i64,
        dt_sec: f32,
    ) -> i32 {
        jni_tick_session(ptr, dt_sec)
    }

    #[no_mangle]
    pub unsafe extern "system" fn Java_com_box_pureui_BoxPureSurfaceHost_nativeOnTap(
        _env: *mut c_void,
        _class: *mut c_void,
        ptr: i64,
        x_px: f32,
        y_px: f32,
    ) -> u8 {
        box_pure_ui_on_tap(handle_to_ptr(ptr), x_px, y_px)
    }

    #[no_mangle]
    pub unsafe extern "system" fn Java_com_box_pureui_BoxPureSurfaceHost_nativeOnScroll(
        _env: *mut c_void,
        _class: *mut c_void,
        ptr: i64,
        delta_y_px: f32,
    ) {
        box_pure_ui_on_scroll(handle_to_ptr(ptr), delta_y_px);
    }

    #[no_mangle]
    pub unsafe extern "system" fn Java_com_box_pureui_BoxPureSurfaceHost_nativeOnFling(
        _env: *mut c_void,
        _class: *mut c_void,
        ptr: i64,
        velocity_y_px_sec: f32,
    ) {
        box_pure_ui_on_fling(handle_to_ptr(ptr), velocity_y_px_sec);
    }

    #[no_mangle]
    pub unsafe extern "system" fn Java_com_box_pureui_BoxPureSurfaceHost_nativeOnBack(_env: *mut c_void, _class: *mut c_void, ptr: i64) -> u8 {
        box_pure_ui_on_back(handle_to_ptr(ptr))
    }

    #[no_mangle]
    pub unsafe extern "system" fn Java_com_box_pureui_BoxPureSurfaceHost_nativeSetDraft(
        env: *mut *const *const c_void,
        _class: *mut c_void,
        ptr: i64,
        draft: *mut c_void,
    ) {
        if let Some(s) = jstring_to_rust(env, draft) {
            jni_set_draft(ptr, &s);
        }
    }

    #[no_mangle]
    pub unsafe extern "system" fn Java_com_box_pureui_BoxPureSurfaceHost_nativeSubmitPrompt(
        env: *mut *const *const c_void,
        _class: *mut c_void,
        ptr: i64,
        prompt: *mut c_void,
    ) {
        if let Some(s) = jstring_to_rust(env, prompt) {
            jni_submit_prompt(ptr, &s);
        }
    }

    #[no_mangle]
    pub unsafe extern "system" fn Java_com_box_pureui_BoxPureSurfaceHost_nativeAppendToken(
        env: *mut *const *const c_void,
        _class: *mut c_void,
        ptr: i64,
        token: *mut c_void,
    ) {
        if let Some(s) = jstring_to_rust(env, token) {
            jni_append_token(ptr, &s);
        }
    }

    #[no_mangle]
    pub unsafe extern "system" fn Java_com_box_pureui_BoxPureSurfaceHost_nativeFinishReply(_env: *mut c_void, _class: *mut c_void, ptr: i64) {
        jni_finish_reply(ptr);
    }

    #[no_mangle]
    pub unsafe extern "system" fn Java_com_box_pureui_BoxPureSurfaceHost_nativeRegisterLocalModel(
        env: *mut *const *const c_void,
        _class: *mut c_void,
        ptr: i64,
        name: *mut c_void,
        path: *mut c_void,
        size_mb: i32,
    ) {
        if let (Some(n), Some(p)) = (jstring_to_rust(env, name), jstring_to_rust(env, path)) {
            jni_register_local_model(ptr, &n, &p, size_mb.max(0) as u32);
        }
    }

    #[no_mangle]
    pub unsafe extern "system" fn Java_com_box_pureui_BoxPureSurfaceHost_nativePollHostActionJson(
        env: *mut *const *const c_void,
        _class: *mut c_void,
        ptr: i64,
    ) -> *mut c_void {
        if env.is_null() || (*env).is_null() {
            return std::ptr::null_mut();
        }
        let Some(json) = jni_poll_host_action_json(ptr) else {
            return std::ptr::null_mut();
        };
        let Ok(cstr) = CString::new(json) else {
            return std::ptr::null_mut();
        };
        let vtable = *env;
        let new_str: NewStringUtfFn = std::mem::transmute(*vtable.add(167));
        new_str(env, cstr.as_ptr())
    }

    #[no_mangle]
    pub unsafe extern "system" fn Java_com_box_pureui_BoxPureSurfaceHost_nativeFrameWidth(_env: *mut c_void, _class: *mut c_void, ptr: i64) -> i32 {
        box_pure_ui_surface_width(handle_to_ptr(ptr) as *const PureUiSession) as i32
    }

    #[no_mangle]
    pub unsafe extern "system" fn Java_com_box_pureui_BoxPureSurfaceHost_nativeFrameHeight(_env: *mut c_void, _class: *mut c_void, ptr: i64) -> i32 {
        box_pure_ui_surface_height(handle_to_ptr(ptr) as *const PureUiSession) as i32
    }

    #[no_mangle]
    pub unsafe extern "system" fn Java_com_box_pureui_BoxPureSurfaceHost_nativeCopyFrameInto(
        env: *mut *const *const c_void,
        _class: *mut c_void,
        ptr: i64,
        direct_buffer: *mut c_void,
    ) -> i32 {
        if env.is_null() || (*env).is_null() || direct_buffer.is_null() {
            return 0;
        }
        let vtable = *env;
        let get_addr: GetDirectBufferAddressFn = std::mem::transmute(*vtable.add(230));
        let get_cap: GetDirectBufferCapacityFn = std::mem::transmute(*vtable.add(231));
        let dst = get_addr(env, direct_buffer) as *mut u8;
        let cap = get_cap(env, direct_buffer);
        if dst.is_null() || cap <= 0 {
            return 0;
        }
        box_pure_ui_copy_frame_rgba(handle_to_ptr(ptr) as *const PureUiSession, dst, cap as usize) as i32
    }

    #[no_mangle]
    pub unsafe extern "system" fn Java_com_box_pureui_BoxPureSurfaceHost_nativeDestroy(_env: *mut c_void, _class: *mut c_void, ptr: i64) {
        jni_destroy_session(ptr);
    }
}
