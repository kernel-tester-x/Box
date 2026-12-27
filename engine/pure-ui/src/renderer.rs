//! Pure-Rust RGBA8888 Liquid Glass SDF & frosted-blur software rasterizer.
//!
//! Rasterizes [`FrameScene`] draw commands into a tightly packed RGBA8888 pixel
//! buffer suitable for direct blitting into an Android `ANativeWindow` /
//! `HardwareBuffer` or offscreen visual verification tests without external
//! GPU driver dependencies.

use crate::font;
use crate::layout::{DrawCommand, FrameScene, RectDp};
use crate::theme::RgbaColor;

/// Tightly packed RGBA8888 framebuffer (`width * height * 4` bytes).
#[derive(Debug, Clone)]
pub struct PixelSurface {
    pub width: u32,
    pub height: u32,
    /// Display density scale (`px = dp * scale_dp`).
    pub scale_dp: f32,
    pub pixels: Vec<u8>,
}

impl PixelSurface {
    pub fn new(width: u32, height: u32, scale_dp: f32) -> Self {
        let w = width.max(1);
        let h = height.max(1);
        let scale = scale_dp.clamp(0.25, 4.0);
        Self { width: w, height: h, scale_dp: scale, pixels: vec![0u8; (w as usize) * (h as usize) * 4] }
    }

    pub fn resize(&mut self, width: u32, height: u32, scale_dp: f32) {
        let w = width.max(1);
        let h = height.max(1);
        self.scale_dp = scale_dp.clamp(0.25, 4.0);
        if self.width != w || self.height != h {
            self.width = w;
            self.height = h;
            self.pixels.resize((w as usize) * (h as usize) * 4, 0);
        }
    }

    #[inline]
    pub fn pixel_at(&self, x: u32, y: u32) -> [u8; 4] {
        let idx = ((y.min(self.height - 1) as usize) * (self.width as usize) + (x.min(self.width - 1) as usize)) * 4;
        [self.pixels[idx], self.pixels[idx + 1], self.pixels[idx + 2], self.pixels[idx + 3]]
    }

    /// Average perceived luminance (`0.0..=1.0`) across the entire surface.
    pub fn mean_luminance(&self) -> f32 {
        if self.pixels.is_empty() {
            return 0.0;
        }
        let mut sum = 0.0f64;
        let count = self.pixels.len() / 4;
        for chunk in self.pixels.chunks_exact(4) {
            let r = chunk[0] as f64 / 255.0;
            let g = chunk[1] as f64 / 255.0;
            let b = chunk[2] as f64 / 255.0;
            sum += 0.2126 * r + 0.7152 * g + 0.0722 * b;
        }
        (sum / count as f64) as f32
    }
}

/// Stateless Minimal Studio Liquid Glass rasterizer.
#[derive(Debug, Default, Clone, Copy)]
pub struct LiquidGlassRenderer;

impl LiquidGlassRenderer {
    pub fn render(&self, scene: &FrameScene, surface: &mut PixelSurface) {
        for cmd in &scene.commands {
            match cmd {
                DrawCommand::ClearCanvas { color } => fill_canvas(surface, *color),
                DrawCommand::LiquidGlassCard { rect, radius_dp, fill, rim, blur_dp, refraction } => {
                    draw_liquid_glass_rect(surface, *rect, *radius_dp, *fill, *rim, *blur_dp, *refraction)
                }
                DrawCommand::FloatingDockPill { rect, radius_dp, fill, rim, active_tab_index } => {
                    draw_liquid_glass_rect(surface, *rect, *radius_dp, *fill, *rim, 14.0, 0.35);
                    let tab_w = (rect.w - 12.0).max(12.0) / 3.0;
                    let pill_rect =
                        RectDp { x: rect.x + 6.0 + active_tab_index.clamp(0.0, 2.0) * tab_w, y: rect.y + 6.0, w: tab_w, h: (rect.h - 12.0).max(8.0) };
                    let pill_radius = (radius_dp - 6.0).max(6.0);
                    let copper_pill = RgbaColor { r: 0.768, g: 0.541, b: 0.416, a: 0.26 };
                    let copper_rim = RgbaColor { r: 0.768, g: 0.541, b: 0.416, a: 0.55 };
                    draw_rounded_rect_sdf(surface, pill_rect, pill_radius, copper_pill, copper_rim);
                }
                DrawCommand::BadgePill { rect, label, fill, ink } => {
                    let radius = rect.h * 0.5;
                    let rim = RgbaColor { a: 0.28, ..*ink };
                    draw_rounded_rect_sdf(surface, *rect, radius, *fill, rim);
                    if !label.is_empty() {
                        let size_dp = (rect.h * 0.44).clamp(10.0, 14.0);
                        let est_char_w = size_dp * 0.58;
                        let max_chars = ((rect.w - 12.0) / est_char_w).floor().max(1.0) as usize;
                        let clipped: String = label.chars().take(max_chars).collect();
                        let text_w = clipped.chars().count() as f32 * est_char_w;
                        let tx = rect.x + ((rect.w - text_w) * 0.5).max(6.0);
                        let ty = rect.y + (rect.h + size_dp * 0.65) * 0.5;
                        draw_text_run_glyphs(surface, tx, ty, &clipped, size_dp, *ink, true);
                    }
                }
                DrawCommand::TextRun { x, y, text, size_dp, color, bold } => draw_text_run_glyphs(surface, *x, *y, text, *size_dp, *color, *bold),
            }
        }
    }
}

fn fill_canvas(surface: &mut PixelSurface, color: RgbaColor) {
    let base_r = to_u8(color.r);
    let base_g = to_u8(color.g);
    let base_b = to_u8(color.b);
    let w = surface.width as f32;
    let h = surface.height as f32;
    let cx = w * 0.5;
    let cy = h * 0.14;
    let inv_rx = 1.0 / (w * 0.65).max(1.0);
    let inv_ry = 1.0 / (h * 0.32).max(1.0);

    for py in 0..surface.height {
        let dy = (py as f32 - cy) * inv_ry;
        for px in 0..surface.width {
            let dx = (px as f32 - cx) * inv_rx;
            let dist2 = dx * dx + dy * dy;
            let glow = (1.0 - dist2).clamp(0.0, 1.0).powi(2) * 0.06;
            let r = ((base_r as f32 / 255.0) + glow * 0.77).clamp(0.0, 1.0);
            let g = ((base_g as f32 / 255.0) + glow * 0.54).clamp(0.0, 1.0);
            let b = ((base_b as f32 / 255.0) + glow * 0.42).clamp(0.0, 1.0);
            let idx = ((py as usize) * (surface.width as usize) + (px as usize)) * 4;
            surface.pixels[idx] = to_u8(r);
            surface.pixels[idx + 1] = to_u8(g);
            surface.pixels[idx + 2] = to_u8(b);
            surface.pixels[idx + 3] = 255;
        }
    }
}

fn draw_liquid_glass_rect(surface: &mut PixelSurface, rect: RectDp, radius_dp: f32, fill: RgbaColor, rim: RgbaColor, blur_dp: f32, refraction: f32) {
    let scale = surface.scale_dp;
    let x0 = ((rect.x * scale).floor() as i32).clamp(0, surface.width as i32);
    let y0 = ((rect.y * scale).floor() as i32).clamp(0, surface.height as i32);
    let x1 = (((rect.x + rect.w) * scale).ceil() as i32).clamp(0, surface.width as i32);
    let y1 = (((rect.y + rect.h) * scale).ceil() as i32).clamp(0, surface.height as i32);
    if x1 <= x0 || y1 <= y0 {
        return;
    }

    let blur_rad = ((blur_dp * scale * 0.25).round() as i32).clamp(1, 6);
    blur_region_separable_masked(surface, rect, radius_dp, x0 as u32, y0 as u32, x1 as u32, y1 as u32, blur_rad);

    // Slight top-specular boost proportional to refraction intensity.
    let boosted_rim = RgbaColor {
        r: (rim.r + refraction * 0.12).clamp(0.0, 1.0),
        g: (rim.g + refraction * 0.10).clamp(0.0, 1.0),
        b: (rim.b + refraction * 0.08).clamp(0.0, 1.0),
        a: (rim.a + refraction * 0.15).clamp(0.0, 1.0),
    };
    draw_rounded_rect_sdf(surface, rect, radius_dp, fill, boosted_rim);
}

/// Applies separable blur strictly inside the rounded SDF shape so no rectangular
/// blur halo ever bleeds outside circular or pill-shaped buttons.
fn blur_region_separable_masked(surface: &mut PixelSurface, rect: RectDp, radius_dp: f32, x0: u32, y0: u32, x1: u32, y1: u32, radius: i32) {
    let rw = (x1 - x0) as usize;
    let rh = (y1 - y0) as usize;
    if rw == 0 || rh == 0 {
        return;
    }
    let mut temp = vec![0u8; rw * rh * 4];
    let sw = surface.width as usize;

    // Horizontal pass
    for ly in 0..rh {
        let gy = (y0 as usize) + ly;
        for lx in 0..rw {
            let mut acc = [0u32; 3];
            let mut cnt = 0u32;
            let min_x = (lx as i32 - radius).max(0) as usize;
            let max_x = (lx as i32 + radius).min(rw as i32 - 1) as usize;
            for sx in min_x..=max_x {
                let gx = (x0 as usize) + sx;
                let idx = (gy * sw + gx) * 4;
                acc[0] += surface.pixels[idx] as u32;
                acc[1] += surface.pixels[idx + 1] as u32;
                acc[2] += surface.pixels[idx + 2] as u32;
                cnt += 1;
            }
            let tidx = (ly * rw + lx) * 4;
            temp[tidx] = (acc[0] / cnt) as u8;
            temp[tidx + 1] = (acc[1] / cnt) as u8;
            temp[tidx + 2] = (acc[2] / cnt) as u8;
            temp[tidx + 3] = 255;
        }
    }

    let s = surface.scale_dp;
    let rx = rect.x * s;
    let ry = rect.y * s;
    let rw_f = rect.w * s;
    let rh_f = rect.h * s;
    let rad = (radius_dp * s).min(rw_f * 0.5).min(rh_f * 0.5);
    let cx = rx + rw_f * 0.5;
    let cy = ry + rh_f * 0.5;
    let hx = rw_f * 0.5 - rad;
    let hy = rh_f * 0.5 - rad;

    // Vertical pass (masked strictly to rounded SDF interior)
    for ly in 0..rh {
        let gy = (y0 as usize) + ly;
        let fy = gy as f32 + 0.5;
        let min_y = (ly as i32 - radius).max(0) as usize;
        let max_y = (ly as i32 + radius).min(rh as i32 - 1) as usize;
        for lx in 0..rw {
            let gx = (x0 as usize) + lx;
            let fx = gx as f32 + 0.5;
            let qx = (fx - cx).abs() - hx;
            let qy = (fy - cy).abs() - hy;
            let out_len = (qx.max(0.0).powi(2) + qy.max(0.0).powi(2)).sqrt();
            let dist = out_len + qx.max(qy).min(0.0) - rad;
            if dist > 0.5 {
                continue;
            }

            let mut acc = [0u32; 3];
            let mut cnt = 0u32;
            for sy in min_y..=max_y {
                let tidx = (sy * rw + lx) * 4;
                acc[0] += temp[tidx] as u32;
                acc[1] += temp[tidx + 1] as u32;
                acc[2] += temp[tidx + 2] as u32;
                cnt += 1;
            }
            let idx = (gy * sw + gx) * 4;
            surface.pixels[idx] = (acc[0] / cnt) as u8;
            surface.pixels[idx + 1] = (acc[1] / cnt) as u8;
            surface.pixels[idx + 2] = (acc[2] / cnt) as u8;
        }
    }
}

fn draw_rounded_rect_sdf(surface: &mut PixelSurface, rect: RectDp, radius_dp: f32, fill: RgbaColor, rim: RgbaColor) {
    let s = surface.scale_dp;
    let rx = rect.x * s;
    let ry = rect.y * s;
    let rw = rect.w * s;
    let rh = rect.h * s;
    let rad = (radius_dp * s).min(rw * 0.5).min(rh * 0.5);

    let x0 = (rx.floor() as i32 - 1).clamp(0, surface.width as i32);
    let y0 = (ry.floor() as i32 - 1).clamp(0, surface.height as i32);
    let x1 = ((rx + rw).ceil() as i32 + 1).clamp(0, surface.width as i32);
    let y1 = ((ry + rh).ceil() as i32 + 1).clamp(0, surface.height as i32);

    let cx = rx + rw * 0.5;
    let cy = ry + rh * 0.5;
    let hx = rw * 0.5 - rad;
    let hy = rh * 0.5 - rad;
    let rim_width = (1.25 * s).max(1.0);

    for py in y0..y1 {
        let fy = py as f32 + 0.5;
        let top_factor = (1.0 - ((fy - ry) / rh.max(1.0)).clamp(0.0, 1.0)).powi(2);
        for px in x0..x1 {
            let fx = px as f32 + 0.5;
            let qx = (fx - cx).abs() - hx;
            let qy = (fy - cy).abs() - hy;
            let out_len = (qx.max(0.0).powi(2) + qy.max(0.0).powi(2)).sqrt();
            let dist = out_len + qx.max(qy).min(0.0) - rad;

            let coverage = (0.5 - dist).clamp(0.0, 1.0);
            if coverage <= 0.0 {
                continue;
            }
            let idx = ((py as usize) * (surface.width as usize) + (px as usize)) * 4;
            blend_pixel(&mut surface.pixels[idx..idx + 4], fill, coverage);

            // Specular Liquid Glass hairline rim (strongest along top edge).
            if dist > -rim_width && dist <= 0.5 {
                let rim_alpha = (1.0 - (dist.abs() / rim_width).clamp(0.0, 1.0)) * (0.55 + 0.45 * top_factor);
                blend_pixel(&mut surface.pixels[idx..idx + 4], rim, rim_alpha);
            }
        }
    }
}

fn draw_text_run_glyphs(surface: &mut PixelSurface, x_dp: f32, y_dp: f32, text: &str, size_dp: f32, color: RgbaColor, bold: bool) {
    let _ = font::draw_text(surface, x_dp, y_dp, text, size_dp, color, bold);
}

#[inline]
fn blend_pixel(dst: &mut [u8], src: RgbaColor, mask: f32) {
    let a = (src.a * mask).clamp(0.0, 1.0);
    let inv = 1.0 - a;
    let dr = dst[0] as f32 / 255.0;
    let dg = dst[1] as f32 / 255.0;
    let db = dst[2] as f32 / 255.0;
    dst[0] = to_u8(src.r * a + dr * inv);
    dst[1] = to_u8(src.g * a + dg * inv);
    dst[2] = to_u8(src.b * a + db * inv);
    dst[3] = 255;
}

#[inline]
fn to_u8(v: f32) -> u8 {
    (v.clamp(0.0, 1.0) * 255.0).round() as u8
}
