//! Android JNI glue matching `android/BoxPureSurfaceHost.kt` 1-to-1.
//!
//! Provides pointer-handle conversion helpers testable on host Linux and the
//! exact `Java_com_box_gallery_pureui_BoxPureSurfaceHost_*` symbols when
//! targeting Android (`#[cfg(target_os = "android")]`).

use crate::android_bridge::{box_pure_ui_create, box_pure_ui_destroy, box_pure_ui_tick_frame, PureUiSession};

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

/// Host-testable JNI-style frame tick helper.
pub unsafe fn jni_tick_session(handle: i64, dt_sec: f32) -> i32 {
    box_pure_ui_tick_frame(handle_to_ptr(handle), dt_sec) as i32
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

    #[no_mangle]
    pub extern "system" fn Java_com_box_gallery_pureui_BoxPureSurfaceHost_nativeCreate(
        _env: *mut c_void,
        _class: *mut c_void,
        width_dp: f32,
        height_dp: f32,
        density: f32,
    ) -> i64 {
        jni_create_session(width_dp, height_dp, density)
    }

    #[no_mangle]
    pub unsafe extern "system" fn Java_com_box_gallery_pureui_BoxPureSurfaceHost_nativeTickFrame(
        _env: *mut c_void,
        _class: *mut c_void,
        ptr: i64,
        dt_sec: f32,
    ) -> i32 {
        jni_tick_session(ptr, dt_sec)
    }

    #[no_mangle]
    pub unsafe extern "system" fn Java_com_box_gallery_pureui_BoxPureSurfaceHost_nativeOnTap(
        _env: *mut c_void,
        _class: *mut c_void,
        ptr: i64,
        x_px: f32,
        y_px: f32,
    ) -> u8 {
        box_pure_ui_on_tap(handle_to_ptr(ptr), x_px, y_px)
    }

    #[no_mangle]
    pub unsafe extern "system" fn Java_com_box_gallery_pureui_BoxPureSurfaceHost_nativeOnScroll(
        _env: *mut c_void,
        _class: *mut c_void,
        ptr: i64,
        delta_y_px: f32,
    ) {
        box_pure_ui_on_scroll(handle_to_ptr(ptr), delta_y_px);
    }

    #[no_mangle]
    pub unsafe extern "system" fn Java_com_box_gallery_pureui_BoxPureSurfaceHost_nativeOnFling(
        _env: *mut c_void,
        _class: *mut c_void,
        ptr: i64,
        velocity_y_px_sec: f32,
    ) {
        box_pure_ui_on_fling(handle_to_ptr(ptr), velocity_y_px_sec);
    }

    #[no_mangle]
    pub unsafe extern "system" fn Java_com_box_gallery_pureui_BoxPureSurfaceHost_nativeOnBack(
        _env: *mut c_void,
        _class: *mut c_void,
        ptr: i64,
    ) -> u8 {
        box_pure_ui_on_back(handle_to_ptr(ptr))
    }

    #[no_mangle]
    pub unsafe extern "system" fn Java_com_box_gallery_pureui_BoxPureSurfaceHost_nativeDestroy(
        _env: *mut c_void,
        _class: *mut c_void,
        ptr: i64,
    ) {
        jni_destroy_session(ptr);
    }
}
