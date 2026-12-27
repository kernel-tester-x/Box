//! Android JNI glue matching `android/BoxPureSurfaceHost.kt` 1-to-1.
//!
//! Provides pointer-handle conversion helpers testable on host Linux and the
//! exact `Java_com_box_pureui_BoxPureSurfaceHost_*` symbols when targeting
//! Android (`#[cfg(target_os = "android")]`), including zero-allocation direct
//! `ByteBuffer` framebuffer blit via standard JNI vtable calls.

use crate::android_bridge::{
    box_pure_ui_copy_frame_rgba, box_pure_ui_create, box_pure_ui_destroy, box_pure_ui_resize, box_pure_ui_surface_height, box_pure_ui_surface_width,
    box_pure_ui_tick_frame, PureUiSession,
};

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

/// Host-testable JNI-style destroy helper.
pub unsafe fn jni_destroy_session(handle: i64) {
    box_pure_ui_destroy(handle_to_ptr(handle));
}

#[cfg(target_os = "android")]
mod android_jni_exports {
    use super::*;
    use crate::android_bridge::{box_pure_ui_on_back, box_pure_ui_on_fling, box_pure_ui_on_scroll, box_pure_ui_on_tap};
    use std::ffi::c_void;

    // Standard JNI 1.4+ function table indices:
    // 230 = GetDirectBufferAddress(JNIEnv*, jobject) -> void*
    // 231 = GetDirectBufferCapacity(JNIEnv*, jobject) -> jlong
    type GetDirectBufferAddressFn = unsafe extern "system" fn(*mut *const *const c_void, *mut c_void) -> *mut c_void;
    type GetDirectBufferCapacityFn = unsafe extern "system" fn(*mut *const *const c_void, *mut c_void) -> i64;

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
