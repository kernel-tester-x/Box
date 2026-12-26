use crate::{AudioClipData, EngineError};

/// Parses a RIFF/WAVE payload, normalizes 8-bit unsigned or 16-bit signed PCM into mono 16-bit
/// little-endian PCM, resamples to `target_sample_rate` when the source rate is lower, and trims
/// to `max_seconds`.
///
/// Compared to Box's original Kotlin helper, this:
/// 1. Properly walks RIFF sub-chunks (`fmt ` and `data`) instead of assuming a 44-byte header.
/// 2. Downmixes stereo to mono *before* resampling, fixing the Kotlin bug where stereo clips below
///    `target_sample_rate` produced silence.
pub fn convert_wav_to_mono_pcm(wav_bytes: &[u8], target_sample_rate: u32, max_seconds: u32) -> Result<AudioClipData, EngineError> {
    if wav_bytes.len() < 12 || &wav_bytes[0..4] != b"RIFF" || &wav_bytes[8..12] != b"WAVE" {
        return Err(EngineError::ParseError { reason: "Not a valid RIFF/WAVE buffer".to_string() });
    }

    let mut offset = 12usize;
    let mut channels: u16 = 0;
    let mut sample_rate: u32 = 0;
    let mut bit_depth: u16 = 0;
    let mut fmt_found = false;
    let mut data_slice: Option<&[u8]> = None;

    while offset + 8 <= wav_bytes.len() {
        let chunk_id = &wav_bytes[offset..offset + 4];
        let chunk_size = u32::from_le_bytes([wav_bytes[offset + 4], wav_bytes[offset + 5], wav_bytes[offset + 6], wav_bytes[offset + 7]]) as usize;
        let payload_start = offset + 8;
        if payload_start > wav_bytes.len() {
            break;
        }
        let available = wav_bytes.len() - payload_start;
        let payload_len = chunk_size.min(available);
        let payload = &wav_bytes[payload_start..payload_start + payload_len];

        if chunk_id == b"fmt " {
            if payload.len() < 16 {
                return Err(EngineError::ParseError { reason: "Truncated WAV fmt chunk".to_string() });
            }
            channels = u16::from_le_bytes([payload[2], payload[3]]);
            sample_rate = u32::from_le_bytes([payload[4], payload[5], payload[6], payload[7]]);
            bit_depth = u16::from_le_bytes([payload[14], payload[15]]);
            fmt_found = true;
        } else if chunk_id == b"data" {
            data_slice = Some(payload);
            if fmt_found {
                break;
            }
        }

        // RIFF chunks are padded to an even byte boundary.
        let step = chunk_size.saturating_add(chunk_size & 1);
        match payload_start.checked_add(step) {
            Some(next) if next > offset => offset = next,
            _ => break,
        }
    }

    if !fmt_found {
        return Err(EngineError::ParseError { reason: "Missing WAV fmt chunk".to_string() });
    }
    let audio_data = data_slice.ok_or_else(|| EngineError::ParseError { reason: "Missing WAV data chunk".to_string() })?;
    if channels == 0 || sample_rate == 0 {
        return Err(EngineError::ParseError { reason: "Invalid WAV channel count or sample rate".to_string() });
    }

    // Decode into signed 16-bit interleaved PCM samples.
    let interleaved: Vec<i16> = match bit_depth {
        8 => audio_data.iter().map(|&b| ((b as i32) - 128) * 256).map(|v| v.clamp(i16::MIN as i32, i16::MAX as i32) as i16).collect(),
        16 => audio_data.chunks_exact(2).map(|c| i16::from_le_bytes([c[0], c[1]])).collect(),
        _ => {
            return Err(EngineError::ParseError { reason: format!("Unsupported WAV bit depth: {bit_depth}") });
        }
    };

    // Downmix multi-channel interleaved PCM to mono before resampling.
    let mut mono: Vec<i16> = if channels == 1 {
        interleaved
    } else {
        let ch = channels as usize;
        interleaved
            .chunks_exact(ch)
            .map(|frame| {
                let sum: i32 = frame.iter().map(|&s| s as i32).sum();
                (sum / ch as i32).clamp(i16::MIN as i32, i16::MAX as i32) as i16
            })
            .collect()
    };

    // Resample upward if source sample rate is lower than target_sample_rate (matches Box behavior).
    let mut out_rate = sample_rate;
    if target_sample_rate > 0 && sample_rate < target_sample_rate {
        mono = resample_mono_linear(&mono, sample_rate, target_sample_rate);
        out_rate = target_sample_rate;
    }

    // Trim to max_seconds if specified.
    if max_seconds > 0 {
        let max_samples = (max_seconds as u64).saturating_mul(out_rate as u64) as usize;
        if mono.len() > max_samples {
            mono.truncate(max_samples);
        }
    }

    let mut out_bytes = Vec::with_capacity(mono.len() * 2);
    for sample in mono {
        out_bytes.extend_from_slice(&sample.to_le_bytes());
    }
    Ok(AudioClipData { pcm16_le: out_bytes, sample_rate: out_rate })
}

fn resample_mono_linear(input: &[i16], src_rate: u32, dst_rate: u32) -> Vec<i16> {
    if input.is_empty() || src_rate == 0 || src_rate == dst_rate {
        return input.to_vec();
    }
    let ratio = dst_rate as f64 / src_rate as f64;
    let out_len = (input.len() as f64 * ratio) as usize;
    let mut out = Vec::with_capacity(out_len);
    for i in 0..out_len {
        let pos = i as f64 / ratio;
        let idx1 = pos.floor() as usize;
        let idx2 = idx1 + 1;
        let frac = pos - idx1 as f64;
        let s1 = input.get(idx1).copied().unwrap_or(0) as f64;
        let s2 = input.get(idx2).copied().unwrap_or(0) as f64;
        let interp = s1 * (1.0 - frac) + s2 * frac;
        out.push(interp.clamp(i16::MIN as f64, i16::MAX as f64) as i16);
    }
    out
}

/// Computes the peak absolute amplitude of a little-endian signed 16-bit PCM buffer.
pub fn calculate_peak_amplitude(pcm16_le: &[u8]) -> i32 {
    let mut max_amp = 0i32;
    for pair in pcm16_le.chunks_exact(2) {
        let sample = i16::from_le_bytes([pair[0], pair[1]]) as i32;
        let mag = sample.abs();
        if mag > max_amp {
            max_amp = mag;
        }
    }
    max_amp
}
