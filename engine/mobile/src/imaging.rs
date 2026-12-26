//! Pure-Rust on-device image processing kernels for Box's Image Studio.
//!
//! All functions operate on tightly packed RGBA8888 buffers (`width * height * 4` bytes)
//! so Android `Bitmap` pixels can cross UniFFI with zero codec dependencies and full
//! ARM64 LLVM-O3 speed.

use std::collections::VecDeque;

#[inline]
fn clamp_u8(v: f32) -> u8 {
    v.round().clamp(0.0, 255.0) as u8
}

#[inline]
fn expected_len(width: u32, height: u32) -> Option<usize> {
    (width as usize).checked_mul(height as usize)?.checked_mul(4)
}

/// Fast O(N) separable 1D box blur on a single-channel f32 plane (3 passes approximates Gaussian).
fn box_blur_f32(src: &[f32], width: usize, height: usize, radius: usize) -> Vec<f32> {
    if radius == 0 || width == 0 || height == 0 {
        return src.to_vec();
    }
    let mut tmp = vec![0.0f32; width * height];
    let mut dst = vec![0.0f32; width * height];
    let r = radius as isize;
    let diam = (2 * radius + 1) as f32;

    // Horizontal pass
    for y in 0..height {
        let row = y * width;
        let mut acc = 0.0f32;
        for dx in -r..=r {
            let x = dx.clamp(0, width as isize - 1) as usize;
            acc += src[row + x];
        }
        tmp[row] = acc / diam;
        for x in 1..width {
            let add_x = (x as isize + r).clamp(0, width as isize - 1) as usize;
            let sub_x = (x as isize - r - 1).clamp(0, width as isize - 1) as usize;
            acc += src[row + add_x] - src[row + sub_x];
            tmp[row + x] = acc / diam;
        }
    }

    // Vertical pass
    for x in 0..width {
        let mut acc = 0.0f32;
        for dy in -r..=r {
            let y = dy.clamp(0, height as isize - 1) as usize;
            acc += tmp[y * width + x];
        }
        dst[x] = acc / diam;
        for y in 1..height {
            let add_y = (y as isize + r).clamp(0, height as isize - 1) as usize;
            let sub_y = (y as isize - r - 1).clamp(0, height as isize - 1) as usize;
            acc += tmp[add_y * width + x] - tmp[sub_y * width + x];
            dst[y * width + x] = acc / diam;
        }
    }
    dst
}

fn gaussian_approx_f32(src: &[f32], width: usize, height: usize, radius: usize) -> Vec<f32> {
    let p1 = box_blur_f32(src, width, height, radius);
    let p2 = box_blur_f32(&p1, width, height, radius);
    box_blur_f32(&p2, width, height, (radius / 2).max(1))
}

/// Converts a portrait or photo into a crisp graphite pencil sketch using
/// Rec.709 luminance, inverted Gaussian blur, and color-dodge blending.
pub fn image_sketch_rgba(rgba: &[u8], width: u32, height: u32, intensity: f32) -> Vec<u8> {
    let Some(expected) = expected_len(width, height) else {
        return rgba.to_vec();
    };
    if rgba.len() != expected || width == 0 || height == 0 {
        return rgba.to_vec();
    }
    let w = width as usize;
    let h = height as usize;
    let n = w * h;
    let strength = intensity.clamp(0.1, 1.0);
    let radius = (((w.min(h) as f32) * 0.015 * (0.5 + strength)) as usize).clamp(3, 24);

    let mut gray = vec![0.0f32; n];
    let mut inv = vec![0.0f32; n];
    for i in 0..n {
        let r = rgba[i * 4] as f32;
        let g = rgba[i * 4 + 1] as f32;
        let b = rgba[i * 4 + 2] as f32;
        let luma = 0.2126 * r + 0.7152 * g + 0.0722 * b;
        gray[i] = luma;
        inv[i] = 255.0 - luma;
    }

    let blurred = gaussian_approx_f32(&inv, w, h, radius);
    let mut out = vec![0u8; expected];
    let gamma = 0.85 + 0.65 * strength;

    for i in 0..n {
        let denom = (255.0 - blurred[i]).max(1.0);
        let dodged = ((gray[i] * 255.0) / denom).clamp(0.0, 255.0);
        // Subtle graphite tone curve so pencil strokes pop cleanly on paper
        let norm = (dodged / 255.0).powf(gamma);
        let v = clamp_u8(norm * 255.0);
        out[i * 4] = v;
        out[i * 4 + 1] = v;
        out[i * 4 + 2] = (v as f32 * 0.985).round().clamp(0.0, 255.0) as u8;
        out[i * 4 + 3] = rgba[i * 4 + 3];
    }
    out
}

/// Deblurs and denoises a photo using edge-preserving bilateral filtering
/// followed by luminance-weighted unsharp masking.
pub fn image_restore_rgba(rgba: &[u8], width: u32, height: u32, strength: f32) -> Vec<u8> {
    let Some(expected) = expected_len(width, height) else {
        return rgba.to_vec();
    };
    if rgba.len() != expected || width == 0 || height == 0 {
        return rgba.to_vec();
    }
    let w = width as usize;
    let h = height as usize;
    let n = w * h;
    let s = strength.clamp(0.1, 1.0);

    // Step 1: 3x3 edge-preserving bilateral denoise
    let sigma_r = 22.0 + 36.0 * s;
    let inv_two_sigma_r2 = 1.0 / (2.0 * sigma_r * sigma_r);
    let mut denoised = vec![0.0f32; expected];

    for y in 0..h {
        let y0 = y.saturating_sub(1);
        let y1 = (y + 1).min(h - 1);
        for x in 0..w {
            let x0 = x.saturating_sub(1);
            let x1 = (x + 1).min(w - 1);
            let idx = (y * w + x) * 4;
            let cr = rgba[idx] as f32;
            let cg = rgba[idx + 1] as f32;
            let cb = rgba[idx + 2] as f32;

            let mut wr = 0.0f32;
            let mut wg = 0.0f32;
            let mut wb = 0.0f32;
            let mut wsum = 0.0f32;

            for ny in y0..=y1 {
                for nx in x0..=x1 {
                    let nidx = (ny * w + nx) * 4;
                    let nr = rgba[nidx] as f32;
                    let ng = rgba[nidx + 1] as f32;
                    let nb = rgba[nidx + 2] as f32;
                    let dist2 = (nr - cr).powi(2) + (ng - cg).powi(2) + (nb - cb).powi(2);
                    let spatial = if nx == x && ny == y { 1.0 } else { 0.65 };
                    let weight = spatial * (-dist2 * inv_two_sigma_r2).exp();
                    wr += nr * weight;
                    wg += ng * weight;
                    wb += nb * weight;
                    wsum += weight;
                }
            }
            let inv_w = if wsum > 1e-6 { 1.0 / wsum } else { 1.0 };
            denoised[idx] = wr * inv_w;
            denoised[idx + 1] = wg * inv_w;
            denoised[idx + 2] = wb * inv_w;
            denoised[idx + 3] = rgba[idx + 3] as f32;
        }
    }

    // Step 2: Unsharp mask deblurring on luminance channel
    let mut luma = vec![0.0f32; n];
    for i in 0..n {
        luma[i] =
            0.2126 * denoised[i * 4] + 0.7152 * denoised[i * 4 + 1] + 0.0722 * denoised[i * 4 + 2];
    }
    let blurred_luma = box_blur_f32(&luma, w, h, 2);
    let sharp_gain = 0.55 + 1.15 * s;

    let mut out = vec![0u8; expected];
    for i in 0..n {
        let detail = (luma[i] - blurred_luma[i]) * sharp_gain;
        out[i * 4] = clamp_u8(denoised[i * 4] + detail);
        out[i * 4 + 1] = clamp_u8(denoised[i * 4 + 1] + detail);
        out[i * 4 + 2] = clamp_u8(denoised[i * 4 + 2] + detail);
        out[i * 4 + 3] = rgba[i * 4 + 3];
    }
    out
}

#[inline]
fn lanczos3(x: f32) -> f32 {
    let ax = x.abs();
    if ax < 1e-6 {
        1.0
    } else if ax >= 3.0 {
        0.0
    } else {
        let pi_x = std::f32::consts::PI * ax;
        let pi_x_3 = pi_x / 3.0;
        (pi_x.sin() / pi_x) * (pi_x_3.sin() / pi_x_3)
    }
}

/// Super-resolution upscaler using separable Lanczos-3 resampling + micro-contrast sharpening.
/// Returns `(scale * width) * (scale * height) * 4` RGBA bytes (`scale` clamped to 2..=3).
pub fn image_upscale_rgba(rgba: &[u8], width: u32, height: u32, scale: u32) -> Vec<u8> {
    let Some(expected) = expected_len(width, height) else {
        return rgba.to_vec();
    };
    if rgba.len() != expected || width == 0 || height == 0 {
        return rgba.to_vec();
    }
    let s = scale.clamp(2, 3) as usize;
    let sw = width as usize;
    let sh = height as usize;
    let dw = sw * s;
    let dh = sh * s;

    // Horizontal Lanczos-3 pass: sw x sh -> dw x sh
    let mut horiz = vec![0.0f32; dw * sh * 4];
    for dx in 0..dw {
        let src_x = (dx as f32 + 0.5) / (s as f32) - 0.5;
        let center = src_x.floor() as isize;
        let mut weights = [0.0f32; 6];
        let mut wsum = 0.0f32;
        for k in 0..6 {
            let offset = k as isize - 2;
            let w = lanczos3(src_x - (center + offset) as f32);
            weights[k] = w;
            wsum += w;
        }
        let inv_w = if wsum.abs() > 1e-6 { 1.0 / wsum } else { 1.0 };
        for y in 0..sh {
            let mut acc = [0.0f32; 4];
            for k in 0..6 {
                let sx = (center + k as isize - 2).clamp(0, sw as isize - 1) as usize;
                let idx = (y * sw + sx) * 4;
                let wk = weights[k] * inv_w;
                acc[0] += rgba[idx] as f32 * wk;
                acc[1] += rgba[idx + 1] as f32 * wk;
                acc[2] += rgba[idx + 2] as f32 * wk;
                acc[3] += rgba[idx + 3] as f32 * wk;
            }
            let out_idx = (y * dw + dx) * 4;
            horiz[out_idx..out_idx + 4].copy_from_slice(&acc);
        }
    }

    // Vertical Lanczos-3 pass: dw x sh -> dw x dh
    let mut out = vec![0u8; dw * dh * 4];
    for dy in 0..dh {
        let src_y = (dy as f32 + 0.5) / (s as f32) - 0.5;
        let center = src_y.floor() as isize;
        let mut weights = [0.0f32; 6];
        let mut wsum = 0.0f32;
        for k in 0..6 {
            let offset = k as isize - 2;
            let w = lanczos3(src_y - (center + offset) as f32);
            weights[k] = w;
            wsum += w;
        }
        let inv_w = if wsum.abs() > 1e-6 { 1.0 / wsum } else { 1.0 };
        for x in 0..dw {
            let mut acc = [0.0f32; 4];
            for k in 0..6 {
                let sy = (center + k as isize - 2).clamp(0, sh as isize - 1) as usize;
                let idx = (sy * dw + x) * 4;
                let wk = weights[k] * inv_w;
                acc[0] += horiz[idx] * wk;
                acc[1] += horiz[idx + 1] * wk;
                acc[2] += horiz[idx + 2] * wk;
                acc[3] += horiz[idx + 3] * wk;
            }
            let out_idx = (dy * dw + x) * 4;
            out[out_idx] = clamp_u8(acc[0]);
            out[out_idx + 1] = clamp_u8(acc[1]);
            out[out_idx + 2] = clamp_u8(acc[2]);
            out[out_idx + 3] = clamp_u8(acc[3]);
        }
    }
    out
}

/// Flattens photographed documents by estimating and dividing out local paper illumination
/// (shadows and uneven lighting) and applying clean ink/paper contrast normalization.
pub fn image_flatten_doc_rgba(rgba: &[u8], width: u32, height: u32, contrast: f32) -> Vec<u8> {
    let Some(expected) = expected_len(width, height) else {
        return rgba.to_vec();
    };
    if rgba.len() != expected || width == 0 || height == 0 {
        return rgba.to_vec();
    }
    let w = width as usize;
    let h = height as usize;
    let n = w * h;
    let c = contrast.clamp(0.2, 1.0);
    let radius = ((w.min(h) as f32) * 0.045).round() as usize;
    let radius = radius.clamp(8, 36);

    let mut r_ch = vec![0.0f32; n];
    let mut g_ch = vec![0.0f32; n];
    let mut b_ch = vec![0.0f32; n];
    for i in 0..n {
        r_ch[i] = rgba[i * 4] as f32;
        g_ch[i] = rgba[i * 4 + 1] as f32;
        b_ch[i] = rgba[i * 4 + 2] as f32;
    }

    let bg_r = box_blur_f32(&r_ch, w, h, radius);
    let bg_g = box_blur_f32(&g_ch, w, h, radius);
    let bg_b = box_blur_f32(&b_ch, w, h, radius);

    let white_clip = 0.94 - 0.08 * c;
    let black_lift = 0.10 + 0.18 * c;
    let span = (white_clip - black_lift).max(0.1);

    let mut out = vec![0u8; expected];
    for i in 0..n {
        let nr = (r_ch[i] / bg_r[i].max(16.0)).clamp(0.0, 1.15);
        let ng = (g_ch[i] / bg_g[i].max(16.0)).clamp(0.0, 1.15);
        let nb = (b_ch[i] / bg_b[i].max(16.0)).clamp(0.0, 1.15);

        let sr = ((nr - black_lift) / span).clamp(0.0, 1.0);
        let sg = ((ng - black_lift) / span).clamp(0.0, 1.0);
        let sb = ((nb - black_lift) / span).clamp(0.0, 1.0);

        out[i * 4] = clamp_u8(sr * 255.0);
        out[i * 4 + 1] = clamp_u8(sg * 255.0);
        out[i * 4 + 2] = clamp_u8(sb * 255.0);
        out[i * 4 + 3] = rgba[i * 4 + 3];
    }
    out
}

/// Removes image backgrounds using border-seeded flood-fill segmentation against
/// corner/edge color samples, followed by a 2-pixel soft alpha feather pass.
pub fn image_remove_bg_rgba(rgba: &[u8], width: u32, height: u32, tolerance: f32) -> Vec<u8> {
    let Some(expected) = expected_len(width, height) else {
        return rgba.to_vec();
    };
    if rgba.len() != expected || width == 0 || height == 0 {
        return rgba.to_vec();
    }
    let w = width as usize;
    let h = height as usize;
    let n = w * h;
    let tol = tolerance.clamp(0.05, 1.0);
    let thresh_sq = (18.0 + tol * 96.0).powi(2);

    // Sample border reference colors (4 corners + mid-edges)
    let sample_coords = [
        (0, 0),
        (w - 1, 0),
        (0, h - 1),
        (w - 1, h - 1),
        (w / 2, 0),
        (w / 2, h - 1),
        (0, h / 2),
        (w - 1, h / 2),
    ];
    let refs: Vec<[f32; 3]> = sample_coords
        .iter()
        .map(|&(x, y)| {
            let i = (y * w + x) * 4;
            [rgba[i] as f32, rgba[i + 1] as f32, rgba[i + 2] as f32]
        })
        .collect();

    let is_bg_color = |idx: usize| -> bool {
        let p = idx * 4;
        let r = rgba[p] as f32;
        let g = rgba[p + 1] as f32;
        let b = rgba[p + 2] as f32;
        refs.iter().any(|c| {
            let dr = r - c[0];
            let dg = g - c[1];
            let db = b - c[2];
            dr * dr + dg * dg + db * db <= thresh_sq
        })
    };

    let mut is_bg = vec![false; n];
    let mut queue = VecDeque::new();

    for x in 0..w {
        for &y in &[0usize, h - 1] {
            let idx = y * w + x;
            if !is_bg[idx] && is_bg_color(idx) {
                is_bg[idx] = true;
                queue.push_back((x, y));
            }
        }
    }
    for y in 0..h {
        for &x in &[0usize, w - 1] {
            let idx = y * w + x;
            if !is_bg[idx] && is_bg_color(idx) {
                is_bg[idx] = true;
                queue.push_back((x, y));
            }
        }
    }

    while let Some((x, y)) = queue.pop_front() {
        let cur = (y * w + x) * 4;
        let cr = rgba[cur] as f32;
        let cg = rgba[cur + 1] as f32;
        let cb = rgba[cur + 2] as f32;

        let neighbors = [
            (x.wrapping_sub(1), y),
            (x + 1, y),
            (x, y.wrapping_sub(1)),
            (x, y + 1),
        ];
        for (nx, ny) in neighbors {
            if nx < w && ny < h {
                let nidx = ny * w + nx;
                if !is_bg[nidx] {
                    let np = nidx * 4;
                    let dr = rgba[np] as f32 - cr;
                    let dg = rgba[np + 1] as f32 - cg;
                    let db = rgba[np + 2] as f32 - cb;
                    let local_close = dr * dr + dg * dg + db * db <= thresh_sq * 0.55;
                    if local_close || is_bg_color(nidx) {
                        is_bg[nidx] = true;
                        queue.push_back((nx, ny));
                    }
                }
            }
        }
    }

    // Soft alpha feathering along the foreground/background boundary
    let alpha_raw: Vec<f32> = is_bg.iter().map(|&b| if b { 0.0 } else { 1.0 }).collect();
    let alpha_soft = box_blur_f32(&alpha_raw, w, h, 1);

    let mut out = rgba.to_vec();
    for i in 0..n {
        let orig_a = rgba[i * 4 + 3] as f32;
        let mask_a = if is_bg[i] {
            (alpha_soft[i] * 0.45).clamp(0.0, 1.0)
        } else {
            alpha_soft[i].max(0.75).clamp(0.0, 1.0)
        };
        out[i * 4 + 3] = clamp_u8(orig_a * mask_a);
    }
    out
}

/// Erases masked regions (`mask[i] > 0`) via multi-pass harmonic diffusion inpainting.
pub fn image_erase_rgba(
    rgba: &[u8],
    mask: &[u8],
    width: u32,
    height: u32,
    iterations: u32,
) -> Vec<u8> {
    let Some(expected) = expected_len(width, height) else {
        return rgba.to_vec();
    };
    let w = width as usize;
    let h = height as usize;
    let n = w * h;
    if rgba.len() != expected || mask.len() != n || w == 0 || h == 0 {
        return rgba.to_vec();
    }

    let mut buf: Vec<f32> = rgba.iter().map(|&v| v as f32).collect();
    let mut next = buf.clone();
    let masked_indices: Vec<usize> = (0..n).filter(|&i| mask[i] > 0).collect();
    if masked_indices.is_empty() {
        return rgba.to_vec();
    }

    // Seed masked pixels with mean of immediate unmasked boundary
    let mut boundary_sum = [0.0f32; 3];
    let mut boundary_count = 0.0f32;
    for &idx in &masked_indices {
        let x = idx % w;
        let y = idx / w;
        for (nx, ny) in [
            (x.wrapping_sub(1), y),
            (x + 1, y),
            (x, y.wrapping_sub(1)),
            (x, y + 1),
        ] {
            if nx < w && ny < h {
                let nidx = ny * w + nx;
                if mask[nidx] == 0 {
                    boundary_sum[0] += buf[nidx * 4];
                    boundary_sum[1] += buf[nidx * 4 + 1];
                    boundary_sum[2] += buf[nidx * 4 + 2];
                    boundary_count += 1.0;
                }
            }
        }
    }
    if boundary_count > 0.0 {
        let avg = [
            boundary_sum[0] / boundary_count,
            boundary_sum[1] / boundary_count,
            boundary_sum[2] / boundary_count,
        ];
        for &idx in &masked_indices {
            buf[idx * 4] = avg[0];
            buf[idx * 4 + 1] = avg[1];
            buf[idx * 4 + 2] = avg[2];
        }
    }

    let iters = iterations.clamp(12, 160);
    for _ in 0..iters {
        for &idx in &masked_indices {
            let x = idx % w;
            let y = idx / w;
            let mut sum = [0.0f32; 3];
            let mut cnt = 0.0f32;
            for (nx, ny) in [
                (x.wrapping_sub(1), y),
                (x + 1, y),
                (x, y.wrapping_sub(1)),
                (x, y + 1),
            ] {
                if nx < w && ny < h {
                    let p = (ny * w + nx) * 4;
                    sum[0] += buf[p];
                    sum[1] += buf[p + 1];
                    sum[2] += buf[p + 2];
                    cnt += 1.0;
                }
            }
            if cnt > 0.0 {
                let p = idx * 4;
                next[p] = sum[0] / cnt;
                next[p + 1] = sum[1] / cnt;
                next[p + 2] = sum[2] / cnt;
            }
        }
        for &idx in &masked_indices {
            let p = idx * 4;
            buf[p] = next[p];
            buf[p + 1] = next[p + 1];
            buf[p + 2] = next[p + 2];
        }
    }

    let mut out = vec![0u8; expected];
    for i in 0..n {
        let p = i * 4;
        out[p] = clamp_u8(buf[p]);
        out[p + 1] = clamp_u8(buf[p + 1]);
        out[p + 2] = clamp_u8(buf[p + 2]);
        out[p + 3] = rgba[p + 3];
    }
    out
}
