// Minimal Studio Liquid Glass WGSL shader for `box-pure-ui` (wgpu / Vulkan 120 Hz).
// Renders anti-aliased SDF rounded rectangles with subtle refractive rim lighting.

struct GlassUniforms {
    viewport_dp: vec2<f32>,
    rect_xy: vec2<f32>,
    rect_wh: vec2<f32>,
    radius_dp: f32,
    refraction: f32,
    fill_rgba: vec4<f32>,
    rim_rgba: vec4<f32>,
};

@group(0) @binding(0)
var<uniform> u: GlassUniforms;

struct VertexOut {
    @builtin(position) clip_pos: vec4<f32>,
    @location(0) local_dp: vec2<f32>,
};

fn sdf_rounded_box(p: vec2<f32>, half_size: vec2<f32>, radius: f32) -> f32 {
    let q = abs(p) - half_size + vec2<f32>(radius, radius);
    return length(max(q, vec2<f32>(0.0, 0.0))) + min(max(q.x, q.y), 0.0) - radius;
}

@vertex
fn vs_main(@builtin(vertex_index) vid: u32) -> VertexOut {
    var corners = array<vec2<f32>, 6>(
        vec2<f32>(0.0, 0.0), vec2<f32>(1.0, 0.0), vec2<f32>(0.0, 1.0),
        vec2<f32>(1.0, 0.0), vec2<f32>(1.0, 1.0), vec2<f32>(0.0, 1.0),
    );
    let uv = corners[vid];
    let pos_dp = u.rect_xy + uv * u.rect_wh;
    let ndc_x = (pos_dp.x / u.viewport_dp.x) * 2.0 - 1.0;
    let ndc_y = 1.0 - (pos_dp.y / u.viewport_dp.y) * 2.0;

    var out: VertexOut;
    out.clip_pos = vec4<f32>(ndc_x, ndc_y, 0.0, 1.0);
    out.local_dp = uv * u.rect_wh;
    return out;
}

@fragment
fn fs_main(in: VertexOut) -> @location(0) vec4<f32> {
    let half_size = u.rect_wh * 0.5;
    let center_p = in.local_dp - half_size;
    let dist = sdf_rounded_box(center_p, half_size, u.radius_dp);

    // 1 dp anti-aliased edge alpha
    let alpha = 1.0 - smoothstep(-0.75, 0.75, dist);
    if (alpha <= 0.001) {
        discard;
    }

    // Specular top-rim hairline highlight (concentric Liquid Glass edge)
    let rim_band = 1.0 - smoothstep(0.0, 1.4, abs(dist + 0.7));
    let top_bias = clamp(1.0 - (in.local_dp.y / max(u.rect_wh.y, 1.0)) * 2.2, 0.0, 1.0);
    let rim_strength = rim_band * (0.35 + 0.65 * top_bias);

    let rgb = mix(u.fill_rgba.rgb, u.rim_rgba.rgb, rim_strength * u.rim_rgba.a);
    let out_a = clamp(u.fill_rgba.a + rim_strength * 0.25, 0.0, 1.0) * alpha;
    return vec4<f32>(rgb, out_a);
}
