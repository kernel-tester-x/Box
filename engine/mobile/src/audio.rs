//! Pure-Rust procedural sound synthesis (PCM WAV) and TTS text normalization for Box Sound Studio.

use std::f32::consts::TAU;

/// Deterministic xorshift32 PRNG for reproducible offline ambient synthesis.
struct Rng(u32);

impl Rng {
    fn new(seed: u32) -> Self {
        Self(if seed == 0 { 0x9E37_79B9 } else { seed })
    }
    #[inline]
    fn next_f32(&mut self) -> f32 {
        let mut x = self.0;
        x ^= x << 13;
        x ^= x >> 17;
        x ^= x << 5;
        self.0 = x;
        (x as f32 / u32::MAX as f32) * 2.0 - 1.0
    }
}

/// Synthesizes a 16-bit mono PCM WAV buffer completely offline in pure Rust.
///
/// Supported presets: `"Rain"`, `"Ocean Waves"`, `"Lo-Fi Pad"`, `"Focus Drone"`,
/// `"Warm Chimes"`, `"Campfire"`.
pub fn audio_synthesize_wav(preset: &str, duration_secs: f32, sample_rate: u32) -> Vec<u8> {
    let sr = sample_rate.clamp(8_000, 48_000);
    let dur = duration_secs.clamp(1.0, 30.0);
    let num_samples = (sr as f32 * dur).round() as usize;
    let key = preset.trim().to_lowercase();

    let mut samples = vec![0.0f32; num_samples];
    let mut rng = Rng::new(0xB0C5_2026);
    let mut lp1 = 0.0f32;
    let mut lp2 = 0.0f32;

    for (i, out) in samples.iter_mut().enumerate() {
        let t = i as f32 / sr as f32;
        let raw = if key.contains("rain") {
            let n = rng.next_f32();
            lp1 = lp1 * 0.86 + n * 0.14;
            lp2 = lp2 * 0.96 + lp1 * 0.04;
            let drop = if (i % (sr as usize / 7).max(1)) < 45 {
                let dt = (i % (sr as usize / 7).max(1)) as f32 / sr as f32;
                (TAU * 1180.0 * dt).sin() * (-dt * 120.0).exp() * 0.12
            } else {
                0.0
            };
            (lp1 * 0.55 + lp2 * 0.45 + drop) * 0.72
        } else if key.contains("ocean") || key.contains("wave") {
            let swell = 0.35 + 0.65 * (0.5 + 0.5 * (TAU * 0.14 * t).sin());
            let n = rng.next_f32();
            lp1 = lp1 * 0.94 + n * 0.06;
            lp2 = lp2 * 0.985 + lp1 * 0.015;
            (lp1 * 0.35 + lp2 * 0.65) * swell * 0.85
        } else if key.contains("pad") || key.contains("lo-fi") || key.contains("lofi") {
            // Warm Cmaj9 chord with gentle chorus detune
            let freqs = [130.81f32, 164.81, 196.00, 246.94, 293.66];
            let lfo = 1.0 + 0.0025 * (TAU * 0.35 * t).sin();
            let chord: f32 = freqs
                .iter()
                .enumerate()
                .map(|(k, &f)| {
                    let detune = 1.0 + (k as f32 - 2.0) * 0.0012;
                    let phase = TAU * f * detune * lfo * t;
                    (phase.sin() + 0.22 * (phase * 2.0).sin()) * 0.14
                })
                .sum();
            let vinyl = rng.next_f32() * 0.015;
            chord + vinyl
        } else if key.contains("chime") {
            let notes = [523.25f32, 659.25, 783.99, 987.77, 1046.50];
            let step = (t / 0.85).floor() as usize;
            let local_t = t - (step as f32 * 0.85);
            let f = notes[step % notes.len()];
            let env = (-local_t * 3.4).exp();
            let bell = (TAU * f * local_t).sin() + 0.35 * (TAU * f * 2.756 * local_t).sin();
            bell * env * 0.42
        } else if key.contains("fire") || key.contains("camp") {
            let n = rng.next_f32();
            lp1 = lp1 * 0.97 + n * 0.03;
            let crackle = if rng.next_f32() > 0.996 {
                rng.next_f32() * 0.65
            } else {
                0.0
            };
            lp1 * 0.8 + crackle
        } else {
            // Focus Drone: harmonic A2 + E3 + A3 + soft binaural shimmer
            let base = (TAU * 110.0 * t).sin() * 0.34
                + (TAU * 164.81 * t).sin() * 0.22
                + (TAU * 220.0 * t).sin() * 0.16
                + (TAU * 221.5 * t).sin() * 0.10;
            base * 0.82
        };

        // Smooth 150ms fade-in and fade-out envelope to prevent clicks
        let fade_len = (sr as f32 * 0.15).min(num_samples as f32 * 0.25);
        let fade_in = (i as f32 / fade_len).clamp(0.0, 1.0);
        let fade_out = ((num_samples - 1 - i) as f32 / fade_len).clamp(0.0, 1.0);
        *out = (raw * fade_in * fade_out).clamp(-0.98, 0.98);
    }

    encode_pcm16_wav(&samples, sr)
}

fn encode_pcm16_wav(samples: &[f32], sample_rate: u32) -> Vec<u8> {
    let data_bytes = (samples.len() * 2) as u32;
    let riff_size = 36 + data_bytes;
    let byte_rate = sample_rate * 2;
    let mut wav = Vec::with_capacity(44 + data_bytes as usize);

    wav.extend_from_slice(b"RIFF");
    wav.extend_from_slice(&riff_size.to_le_bytes());
    wav.extend_from_slice(b"WAVE");
    wav.extend_from_slice(b"fmt ");
    wav.extend_from_slice(&16u32.to_le_bytes()); // PCM header size
    wav.extend_from_slice(&1u16.to_le_bytes()); // PCM format
    wav.extend_from_slice(&1u16.to_le_bytes()); // Mono
    wav.extend_from_slice(&sample_rate.to_le_bytes());
    wav.extend_from_slice(&byte_rate.to_le_bytes());
    wav.extend_from_slice(&2u16.to_le_bytes()); // Block align
    wav.extend_from_slice(&16u16.to_le_bytes()); // Bits per sample
    wav.extend_from_slice(b"data");
    wav.extend_from_slice(&data_bytes.to_le_bytes());

    for &s in samples {
        let pcm = (s.clamp(-1.0, 1.0) * 32767.0).round() as i16;
        wav.extend_from_slice(&pcm.to_le_bytes());
    }
    wav
}

/// Cleans markdown punctuation and splits long text into natural sentence-bounded chunks for TTS.
pub fn tts_normalize_chunks(text: &str, max_chars: u32) -> Vec<String> {
    let limit = max_chars.clamp(80, 1000) as usize;
    let stripped: String = text
        .replace("**", "")
        .replace("__", "")
        .replace('`', "")
        .replace("# ", "")
        .replace("## ", "")
        .replace("### ", "");

    let mut chunks = Vec::new();
    let mut current = String::new();
    for part in stripped.split_inclusive(&['.', '!', '?', '\n'][..]) {
        let seg = part.trim();
        if seg.is_empty() {
            continue;
        }
        if !current.is_empty() && current.len() + seg.len() + 1 > limit {
            chunks.push(current.trim().to_string());
            current.clear();
        }
        if !current.is_empty() {
            current.push(' ');
        }
        current.push_str(seg);
    }
    if !current.trim().is_empty() {
        chunks.push(current.trim().to_string());
    }
    chunks
}
