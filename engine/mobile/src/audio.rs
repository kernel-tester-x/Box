//! Pure-Rust prompt-driven procedural sound & music synthesizer (44.1 kHz Stereo PCM WAV)
//! and TTS text normalizer for Box Sound Studio.

use std::f32::consts::TAU;

/// Deterministic xorshift32 PRNG for reproducible offline synthesis.
struct Rng(u32);

impl Rng {
    fn new(seed: u32) -> Self {
        Self(if seed == 0 { 0x9E37_79B9 } else { seed })
    }
    #[inline]
    fn next_u32(&mut self) -> u32 {
        let mut x = self.0;
        x ^= x << 13;
        x ^= x >> 17;
        x ^= x << 5;
        self.0 = x;
        x
    }
    #[inline]
    fn next_f32(&mut self) -> f32 {
        (self.next_u32() as f32 / u32::MAX as f32) * 2.0 - 1.0
    }
    #[inline]
    fn next_unit(&mut self) -> f32 {
        self.next_u32() as f32 / u32::MAX as f32
    }
}

fn fnv1a_hash(text: &str) -> u32 {
    let mut h: u32 = 0x811C_9DC5;
    for b in text.bytes() {
        h ^= b as u32;
        h = h.wrapping_mul(0x0100_0193);
    }
    h
}

fn has_any(text: &str, words: &[&str]) -> bool {
    words.iter().any(|w| text.contains(w))
}

#[derive(Default)]
struct PromptPlan {
    rain: bool,
    thunder: bool,
    wind: bool,
    ocean: bool,
    fire: bool,
    birds: bool,
    crickets: bool,
    piano_lofi: bool,
    synth_bass: bool,
    drums: bool,
    chimes: bool,
    drone: bool,
    pluck: bool,
    laser: bool,
    explosion: bool,
    siren: bool,
    heartbeat: bool,
    clock_type: bool,
    vinyl: bool,
    engine: bool,
    dark_mood: bool,
    bright_mood: bool,
    fast_tempo: bool,
    slow_tempo: bool,
    heavy_reverb: bool,
}

impl PromptPlan {
    fn from_prompt(prompt: &str) -> Self {
        let k = prompt.trim().to_lowercase();
        let mut p = Self {
            rain: has_any(&k, &["rain", "drizzle", "shower", "storm", "monsoon", "tin roof", "umbrella"]),
            thunder: has_any(&k, &["thunder", "lightning", "storm", "tempest"]),
            wind: has_any(&k, &["wind", "breeze", "blizzard", "gale", "cave", "desert", "howl", "air"]),
            ocean: has_any(&k, &["ocean", "wave", "sea", "beach", "surf", "river", "stream", "waterfall", "water"]),
            fire: has_any(&k, &["fire", "campfire", "fireplace", "flame", "crackle", "bonfire", "hearth"]),
            birds: has_any(&k, &["bird", "forest", "jungle", "dawn", "morning", "chirp", "woodland", "park"]),
            crickets: has_any(&k, &["cricket", "night", "cicada", "summer night", "evening", "meadow"]),
            piano_lofi: has_any(&k, &["piano", "lofi", "lo-fi", "pad", "chord", "jazz", "keys", "rhodes", "chill", "melody", "music"]),
            synth_bass: has_any(&k, &["synth", "cyberpunk", "bass", "retro", "80s", "techno", "edm", "neon", "electronic", "arp"]),
            drums: has_any(&k, &["drum", "beat", "kick", "percussion", "techno", "cyberpunk", "edm", "rhythm", "groove"]),
            chimes: has_any(&k, &["chime", "bell", "crystal", "gong", "sparkle", "magic", "shimmer", "windchime"]),
            drone: has_any(&k, &["drone", "focus", "meditation", "space", "cosmic", "ambient", "deep", "hum", "zen", "om"]),
            pluck: has_any(&k, &["guitar", "harp", "pluck", "string", "acoustic", "lute", "kalimba"]),
            laser: has_any(&k, &["laser", "zap", "scifi", "sci-fi", "beam", "plasma", "phaser", "blaster", "ufo"]),
            explosion: has_any(&k, &["explosion", "boom", "impact", "crash", "hit", "shatter", "blast", "slam"]),
            siren: has_any(&k, &["siren", "alarm", "alert", "beep", "ping", "notification", "horn", "radar"]),
            heartbeat: has_any(&k, &["heartbeat", "heart", "pulse", "thump"]),
            clock_type: has_any(&k, &["clock", "tick", "typing", "keyboard", "typewriter", "mechanical", "footstep"]),
            vinyl: has_any(&k, &["vinyl", "tape", "static", "radio", "glitch", "lofi", "lo-fi", "retro"]),
            engine: has_any(&k, &["engine", "car", "train", "plane", "jet", "spaceship", "motor", "turbine", "helicopter"]),
            dark_mood: has_any(&k, &["dark", "eerie", "spooky", "horror", "sad", "melancholy", "minor", "haunted", "cyberpunk", "tense"]),
            bright_mood: has_any(&k, &["bright", "happy", "warm", "sunny", "dreamy", "uplifting", "major", "dawn", "peaceful"]),
            fast_tempo: has_any(&k, &["fast", "energetic", "intense", "heavy", "rapid", "action", "chase", "upbeat"]),
            slow_tempo: has_any(&k, &["slow", "gentle", "soft", "calm", "sleep", "relax", "quiet", "peaceful"]),
            heavy_reverb: has_any(&k, &["reverb", "hall", "cave", "echo", "cathedral", "space", "cosmic", "dreamy", "ambient"]),
        };

        // If no known keyword matched, derive a unique, expressive multi-layer sound from the prompt hash
        let any_layer = p.rain
            || p.thunder
            || p.wind
            || p.ocean
            || p.fire
            || p.birds
            || p.crickets
            || p.piano_lofi
            || p.synth_bass
            || p.drums
            || p.chimes
            || p.drone
            || p.pluck
            || p.laser
            || p.explosion
            || p.siren
            || p.heartbeat
            || p.clock_type
            || p.vinyl
            || p.engine;

        if !any_layer {
            let h = fnv1a_hash(&k);
            match h % 4 {
                0 => {
                    p.piano_lofi = true;
                    p.chimes = (h & 8) != 0;
                    p.heavy_reverb = true;
                }
                1 => {
                    p.synth_bass = true;
                    p.drums = (h & 4) != 0;
                }
                2 => {
                    p.pluck = true;
                    p.wind = (h & 8) != 0;
                    p.heavy_reverb = true;
                }
                _ => {
                    p.drone = true;
                    p.chimes = true;
                    p.heavy_reverb = true;
                }
            }
        }
        p
    }
}

/// Synthesizes a 16-bit **Stereo** PCM WAV buffer completely offline in pure Rust from any
/// natural-language sound or music prompt (44.1 kHz recommended).
pub fn audio_synthesize_wav(prompt: &str, duration_secs: f32, sample_rate: u32) -> Vec<u8> {
    let sr = sample_rate.clamp(8_000, 48_000);
    let dur = duration_secs.clamp(1.0, 30.0);
    let num_samples = (sr as f32 * dur).round() as usize;
    let plan = PromptPlan::from_prompt(prompt);
    let seed = fnv1a_hash(prompt.trim().to_lowercase().as_str()) ^ 0xB0C5_2026;
    let mut rng = Rng::new(seed);

    let bpm = if plan.fast_tempo {
        128.0f32
    } else if plan.slow_tempo {
        72.0f32
    } else {
        98.0f32
    };
    let beat_sec = 60.0 / bpm;

    // Harmonic scale selection based on prompt mood + prompt hash transposition
    let root_shift = [0.8909f32, 0.9439, 1.0, 1.0595, 1.1225][(seed as usize) % 5];
    let chord_freqs: [f32; 5] = if plan.dark_mood {
        // Cm9 (dark/cinematic)
        [130.81, 155.56, 196.00, 233.08, 293.66].map(|f| f * root_shift)
    } else if plan.bright_mood {
        // Fmaj9 (warm/uplifting)
        [174.61, 220.00, 261.63, 329.63, 392.00].map(|f| f * root_shift)
    } else {
        // Cmaj9 (balanced studio)
        [130.81, 164.81, 196.00, 246.94, 293.66].map(|f| f * root_shift)
    };

    let mut left = vec![0.0f32; num_samples];
    let mut right = vec![0.0f32; num_samples];

    // Filter state variables
    let mut rain_lp_l = 0.0f32;
    let mut rain_lp_r = 0.0f32;
    let mut rain_lp2 = 0.0f32;
    let mut ocean_lp_l = 0.0f32;
    let mut ocean_lp_r = 0.0f32;
    let mut wind_bp_y1 = 0.0f32;
    let mut wind_bp_y2 = 0.0f32;
    let mut fire_lp = 0.0f32;
    let mut thunder_lp = 0.0f32;
    let mut engine_lp = 0.0f32;

    // Karplus-Strong plucked string ring buffer
    let pluck_delay_len = ((sr as f32 / (chord_freqs[1] * 2.0)).round() as usize).clamp(32, 1024);
    let mut ks_buf = vec![0.0f32; pluck_delay_len];
    let mut ks_idx = 0usize;

    // Pre-schedule random thunder strikes and bird chirps for organic timing
    let thunder_times: [f32; 3] = [
        0.4 + rng.next_unit() * (dur * 0.25).max(0.5),
        dur * 0.45 + rng.next_unit() * (dur * 0.2).max(0.3),
        dur * 0.78 + rng.next_unit() * (dur * 0.15).max(0.2),
    ];

    for i in 0..num_samples {
        let t = i as f32 / sr as f32;
        let mut l = 0.0f32;
        let mut r = 0.0f32;

        // 1. Rain & droplets (stereo)
        if plan.rain {
            let nl = rng.next_f32();
            let nr = rng.next_f32();
            rain_lp_l = rain_lp_l * 0.84 + nl * 0.16;
            rain_lp_r = rain_lp_r * 0.84 + nr * 0.16;
            rain_lp2 = rain_lp2 * 0.96 + (rain_lp_l + rain_lp_r) * 0.02;
            let drop_rate = if plan.fast_tempo { 16 } else { 9 };
            let period = (sr as usize / drop_rate).max(1);
            let phase = i % period;
            let drop = if phase < 60 {
                let dt = phase as f32 / sr as f32;
                let freq = 1050.0 + ((i / period) % 7) as f32 * 240.0;
                (TAU * freq * dt).sin() * (-dt * 110.0).exp() * 0.16
            } else {
                0.0
            };
            let pan = if ((i / period) & 1) == 0 { 0.7 } else { 0.3 };
            l += (rain_lp_l * 0.55 + rain_lp2 * 0.45) * 0.52 + drop * pan;
            r += (rain_lp_r * 0.55 + rain_lp2 * 0.45) * 0.52 + drop * (1.0 - pan);
        }

        // 2. Thunder rumble & crack
        if plan.thunder {
            let mut env = 0.0f32;
            for &tt in &thunder_times {
                let dt = t - tt;
                if dt >= 0.0 && dt < 3.6 {
                    let crack = (-dt * 18.0).exp() * 0.45;
                    let rumble = (dt * 3.0).min(1.0) * (-dt * 1.15).exp();
                    env += crack + rumble;
                }
            }
            if env > 0.001 {
                let n = rng.next_f32();
                thunder_lp = thunder_lp * 0.988 + n * 0.012;
                let sub = (TAU * (46.0 + 14.0 * (TAU * 0.6 * t).sin()) * t).sin() * 0.35;
                let th = (thunder_lp * 3.8 + sub) * env.min(1.2) * 0.55;
                l += th;
                r += th * 0.96;
            }
        }

        // 3. Wind / Cave breeze (resonant sweeping filter)
        if plan.wind {
            let n = rng.next_f32();
            let sweep = 0.04 + 0.035 * (0.5 + 0.5 * (TAU * 0.22 * t).sin());
            wind_bp_y1 += sweep * (n - wind_bp_y1 - 0.18 * wind_bp_y2);
            wind_bp_y2 += sweep * wind_bp_y1;
            let gust = 0.45 + 0.55 * (0.5 + 0.5 * (TAU * 0.17 * t + 1.1).sin());
            l += wind_bp_y1 * gust * 0.38;
            r += wind_bp_y2 * gust * 0.38;
        }

        // 4. Ocean waves / River
        if plan.ocean {
            let swell_l = 0.30 + 0.70 * (0.5 + 0.5 * (TAU * 0.14 * t).sin());
            let swell_r = 0.30 + 0.70 * (0.5 + 0.5 * (TAU * 0.14 * t + 0.45).sin());
            let nl = rng.next_f32();
            let nr = rng.next_f32();
            ocean_lp_l = ocean_lp_l * 0.955 + nl * 0.045;
            ocean_lp_r = ocean_lp_r * 0.955 + nr * 0.045;
            l += ocean_lp_l * swell_l * 1.15;
            r += ocean_lp_r * swell_r * 1.15;
        }

        // 5. Campfire / Crackling hearth
        if plan.fire {
            let n = rng.next_f32();
            fire_lp = fire_lp * 0.975 + n * 0.025;
            let crackle = if rng.next_unit() > 0.9975 {
                rng.next_f32() * 0.58
            } else {
                0.0
            };
            l += fire_lp * 0.85 + crackle * 0.8;
            r += fire_lp * 0.82 + crackle * 0.45;
        }

        // 6. Forest birdsong (FM pitch-swept chirps)
        if plan.birds {
            let slot = (t / 1.15).floor() as usize;
            let lt = t - (slot as f32 * 1.15);
            if lt < 0.26 && ((slot.wrapping_mul(2654435761) >> 28) % 3 != 0) {
                let base_f = 2200.0 + ((slot * 37) % 5) as f32 * 380.0;
                let sweep = base_f + 950.0 * (TAU * 12.0 * lt).sin() * (-lt * 4.0).exp();
                let env = (lt * 40.0).min(1.0) * (-lt * 11.0).exp();
                let chirp = (TAU * sweep * lt).sin() * env * 0.24;
                let pan = if (slot & 1) == 0 { 0.75 } else { 0.25 };
                l += chirp * pan;
                r += chirp * (1.0 - pan);
            }
        }

        // 7. Night crickets
        if plan.crickets {
            let pulse = (TAU * 2.2 * t).sin().max(0.0).powi(3);
            let trill = (TAU * 42.0 * t).sin().max(0.0);
            let carrier = (TAU * 4350.0 * t).sin();
            let c = carrier * trill * pulse * 0.14;
            l += c * 0.65;
            r += c * 0.95;
        }

        // 8. Warm Piano / Lo-Fi Pad chord progression
        if plan.piano_lofi {
            let bar = ((t / (beat_sec * 4.0)).floor() as usize) % 4;
            let bar_t = t % (beat_sec * 4.0);
            let prog_mult = [1.0f32, 0.8909, 0.7937, 0.7492][bar]; // I - vi - IV - V feel
            let env = (bar_t * 18.0).min(1.0) * (0.45 + 0.55 * (-bar_t * 0.95).exp());
            let lfo = 1.0 + 0.0022 * (TAU * 0.45 * t).sin();
            let mut pl = 0.0f32;
            let mut pr = 0.0f32;
            for (k, &f) in chord_freqs.iter().enumerate() {
                let freq = f * prog_mult * lfo;
                let det_l = 1.0 + (k as f32 - 2.0) * 0.0014;
                let det_r = 1.0 - (k as f32 - 2.0) * 0.0014;
                let sl = (TAU * freq * det_l * t).sin() + 0.22 * (TAU * freq * 2.0 * det_l * t).sin();
                let sr_v = (TAU * freq * det_r * t).sin() + 0.22 * (TAU * freq * 2.0 * det_r * t).sin();
                pl += sl * 0.11;
                pr += sr_v * 0.11;
            }
            l += pl * env;
            r += pr * env;
        }

        // 9. Cyberpunk / Retro Synth Bassline Arp
        if plan.synth_bass {
            let step_dur = beat_sec * 0.5;
            let step = (t / step_dur).floor() as usize;
            let st = t - step as f32 * step_dur;
            let arp_idx = [0, 0, 2, 1, 0, 3, 2, 4][step % 8];
            let bf = chord_freqs[arp_idx] * 0.5;
            let phase = (bf * t).fract();
            let saw = phase * 2.0 - 1.0;
            let sub = (TAU * bf * t).sin();
            let env = (-st * 7.5).exp();
            let synth = (saw * 0.42 + sub * 0.58) * env * 0.34;
            l += synth;
            r += synth * 0.95;
        }

        // 10. Electronic / Percussion Beats (Kick + Hi-hat)
        if plan.drums {
            let bt = t % beat_sec;
            // Punchy 808 kick on every beat
            let kick_freq = 44.0 + 110.0 * (-bt * 26.0).exp();
            let kick = (TAU * kick_freq * bt).sin() * (-bt * 9.5).exp() * 0.48;
            // Crisp off-beat hi-hat
            let ht = (t + beat_sec * 0.5) % beat_sec;
            let hat = if ht < 0.045 {
                rng.next_f32() * (-ht * 75.0).exp() * 0.16
            } else {
                0.0
            };
            l += kick + hat * 0.85;
            r += kick + hat * 1.15;
        }

        // 11. Metallic Chimes / Crystal Bells
        if plan.chimes {
            let step_len = if plan.fast_tempo { 0.55 } else { 0.92 };
            let step = (t / step_len).floor() as usize;
            let lt = t - step as f32 * step_len;
            let f = chord_freqs[step % chord_freqs.len()] * 4.0;
            let env = (-lt * 3.1).exp();
            let bell = (TAU * f * lt).sin() + 0.35 * (TAU * f * 2.756 * lt).sin();
            let pan = 0.25 + 0.5 * ((step % 3) as f32 / 2.0);
            l += bell * env * 0.28 * pan;
            r += bell * env * 0.28 * (1.0 - pan);
        }

        // 12. Focus / Space Binaural Drone
        if plan.drone {
            let f0 = chord_freqs[0] * 0.75;
            let dl = (TAU * f0 * t).sin() * 0.28
                + (TAU * f0 * 1.5 * t).sin() * 0.18
                + (TAU * f0 * 2.0 * t).sin() * 0.12;
            let dr = (TAU * (f0 + 1.5) * t).sin() * 0.28
                + (TAU * (f0 * 1.5 + 0.8) * t).sin() * 0.18
                + (TAU * (f0 * 2.0 + 1.2) * t).sin() * 0.12;
            l += dl * 0.75;
            r += dr * 0.75;
        }

        // 13. Karplus-Strong Plucked String
        if plan.pluck {
            let pluck_interval = (sr as f32 * beat_sec).round() as usize;
            if pluck_interval > 0 && (i % pluck_interval) < pluck_delay_len {
                ks_buf[i % pluck_delay_len] = rng.next_f32() * 0.65;
            }
            let next_i = (ks_idx + 1) % pluck_delay_len;
            let avg = 0.5 * (ks_buf[ks_idx] + ks_buf[next_i]) * 0.996;
            ks_buf[ks_idx] = avg;
            ks_idx = next_i;
            l += avg * 0.55;
            r += avg * 0.50;
        }

        // 14. Sci-Fi Laser / Beam Zap
        if plan.laser {
            let lt = t % 1.1;
            if lt < 0.42 {
                let sweep_f = 180.0 + 1650.0 * (-lt * 10.5).exp();
                let fm = (TAU * 95.0 * lt).sin() * 140.0;
                let zap = (TAU * (sweep_f + fm) * lt).sin() * (-lt * 6.5).exp() * 0.48;
                l += zap;
                r += zap * 0.92;
            }
        }

        // 15. Explosion / Boom Impact
        if plan.explosion {
            let et = t % 2.4;
            let sub = (TAU * (38.0 + 95.0 * (-et * 8.0).exp()) * et).sin() * (-et * 2.8).exp();
            let noise_burst = rng.next_f32() * (-et * 2.2).exp();
            let boom = (sub * 0.65 + noise_burst * 0.45) * 0.65;
            l += boom;
            r += boom * 0.96;
        }

        // 16. Siren / Radar Alert
        if plan.siren {
            let mod_f = 680.0 + 260.0 * (TAU * 1.4 * t).sin();
            let sig = (TAU * mod_f * t).sin() * 0.28;
            l += sig;
            r += sig * 0.9;
        }

        // 17. Realistic Heartbeat (lub-dub)
        if plan.heartbeat {
            let cycle = t % 0.92;
            let lub = if cycle < 0.14 {
                (TAU * 58.0 * cycle).sin() * (-cycle * 24.0).exp() * 0.68
            } else {
                0.0
            };
            let dub = if (0.20..0.34).contains(&cycle) {
                let dt = cycle - 0.20;
                (TAU * 72.0 * dt).sin() * (-dt * 28.0).exp() * 0.48
            } else {
                0.0
            };
            l += lub + dub;
            r += lub + dub;
        }

        // 18. Clock tick / Mechanical keyboard typing
        if plan.clock_type {
            let step = (sr as f32 * if plan.fast_tempo { 0.14 } else { 0.5 }).round() as usize;
            let phase = i % step.max(1);
            if phase < 90 {
                let dt = phase as f32 / sr as f32;
                let click = (rng.next_f32() * 0.6 + (TAU * 2800.0 * dt).sin() * 0.4)
                    * (-dt * 180.0).exp()
                    * 0.42;
                l += click;
                r += click * 0.92;
            }
        }

        // 19. Vinyl crackle / tape warmth
        if plan.vinyl {
            let hiss = rng.next_f32() * 0.014;
            let pop = if rng.next_unit() > 0.9988 {
                rng.next_f32() * 0.30
            } else {
                0.0
            };
            l += hiss + pop;
            r += hiss + pop * 0.7;
        }

        // 20. Engine / Jet / Spaceship rumble
        if plan.engine {
            let rpm = 58.0 + 18.0 * (TAU * 0.25 * t).sin();
            let saw = (rpm * t).fract() * 2.0 - 1.0;
            engine_lp = engine_lp * 0.91 + (saw * 0.5 + rng.next_f32() * 0.5) * 0.09;
            let whine = (TAU * (rpm * 7.0) * t).sin() * 0.05;
            l += engine_lp * 0.95 + whine;
            r += engine_lp * 0.92 + whine;
        }

        left[i] = l;
        right[i] = r;
    }

    // Lightweight stereo Schroeder-style cross-delay reverb
    let wet = if plan.heavy_reverb { 0.34f32 } else { 0.18f32 };
    let d1 = ((sr as f32) * 0.037) as usize;
    let d2 = ((sr as f32) * 0.061) as usize;
    let mut out_l = vec![0.0f32; num_samples];
    let mut out_r = vec![0.0f32; num_samples];

    let fade_len = (sr as f32 * 0.12).min(num_samples as f32 * 0.20).max(1.0);
    for i in 0..num_samples {
        let rev_l = if i >= d1 { out_r[i - d1] * 0.36 } else { 0.0 }
            + if i >= d2 { out_l[i - d2] * 0.24 } else { 0.0 };
        let rev_r = if i >= d1 { out_l[i - d1] * 0.36 } else { 0.0 }
            + if i >= d2 { out_r[i - d2] * 0.24 } else { 0.0 };

        let fade_in = (i as f32 / fade_len).clamp(0.0, 1.0);
        let fade_out = ((num_samples - 1 - i) as f32 / fade_len).clamp(0.0, 1.0);
        let env = fade_in * fade_out;

        // Soft tanh limiter for clean loudness with zero digital clipping
        out_l[i] = ((left[i] + rev_l * wet) * env).tanh() * 0.94;
        out_r[i] = ((right[i] + rev_r * wet) * env).tanh() * 0.94;
    }

    encode_stereo_pcm16_wav(&out_l, &out_r, sr)
}

fn encode_stereo_pcm16_wav(left: &[f32], right: &[f32], sample_rate: u32) -> Vec<u8> {
    let frames = left.len().min(right.len());
    let num_channels: u16 = 2;
    let block_align: u16 = num_channels * 2;
    let data_bytes = (frames * block_align as usize) as u32;
    let riff_size = 36 + data_bytes;
    let byte_rate = sample_rate * block_align as u32;
    let mut wav = Vec::with_capacity(44 + data_bytes as usize);

    wav.extend_from_slice(b"RIFF");
    wav.extend_from_slice(&riff_size.to_le_bytes());
    wav.extend_from_slice(b"WAVE");
    wav.extend_from_slice(b"fmt ");
    wav.extend_from_slice(&16u32.to_le_bytes()); // PCM header size
    wav.extend_from_slice(&1u16.to_le_bytes()); // PCM format
    wav.extend_from_slice(&num_channels.to_le_bytes()); // Stereo
    wav.extend_from_slice(&sample_rate.to_le_bytes());
    wav.extend_from_slice(&byte_rate.to_le_bytes());
    wav.extend_from_slice(&block_align.to_le_bytes());
    wav.extend_from_slice(&16u16.to_le_bytes()); // Bits per sample
    wav.extend_from_slice(b"data");
    wav.extend_from_slice(&data_bytes.to_le_bytes());

    for i in 0..frames {
        let pl = (left[i].clamp(-1.0, 1.0) * 32767.0).round() as i16;
        let pr = (right[i].clamp(-1.0, 1.0) * 32767.0).round() as i16;
        wav.extend_from_slice(&pl.to_le_bytes());
        wav.extend_from_slice(&pr.to_le_bytes());
    }
    wav
}

/// Cleans markdown punctuation and splits long text into natural sentence-bounded chunks for TTS.
pub fn tts_normalize_chunks(text: &str, max_chars: u32) -> Vec<String> {
    let limit = max_chars.clamp(80, 1000) as usize;
    let stripped: String = text
        .replace("**", "")
        .replace("__", "")
        .replace("```", " ")
        .replace('`', "")
        .replace("### ", "")
        .replace("## ", "")
        .replace("# ", "")
        .replace("• ", "");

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
