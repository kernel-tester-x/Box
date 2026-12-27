//! 120 Hz frame pacing & jank telemetry tracker for `box-pure-ui`.
//!
//! Tracks rolling frame durations against the 8.333 ms (120 Hz) VSYNC budget
//! so we can quantitatively verify smoothness before promoting `feat/pure-rust-ui`
//! to `main`.

/// Target frame budget in milliseconds for a 120 Hz display (1000 / 120).
pub const FRAME_BUDGET_120HZ_MS: f32 = 8.333_333;

/// Rolling 120 Hz frame-time statistics tracker (zero heap allocations).
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct FramePacer {
    samples_ms: [f32; 60],
    cursor: usize,
    filled: usize,
    pub total_frames: u64,
    pub jank_frames: u64,
}

impl FramePacer {
    pub fn new() -> Self {
        Self { samples_ms: [0.0; 60], cursor: 0, filled: 0, total_frames: 0, jank_frames: 0 }
    }

    /// Records a single frame's render duration in milliseconds.
    pub fn record_frame_ms(&mut self, duration_ms: f32) {
        let clamped = duration_ms.clamp(0.0, 250.0);
        self.samples_ms[self.cursor] = clamped;
        self.cursor = (self.cursor + 1) % self.samples_ms.len();
        if self.filled < self.samples_ms.len() {
            self.filled += 1;
        }
        self.total_frames += 1;
        if clamped > FRAME_BUDGET_120HZ_MS {
            self.jank_frames += 1;
        }
    }

    /// Returns the rolling average frame duration in milliseconds.
    pub fn avg_frame_ms(&self) -> f32 {
        if self.filled == 0 {
            return 0.0;
        }
        let sum: f32 = self.samples_ms[..self.filled].iter().sum();
        sum / (self.filled as f32)
    }

    /// Returns the worst (p100) frame duration in the current 60-frame window.
    pub fn worst_frame_ms(&self) -> f32 {
        self.samples_ms[..self.filled].iter().copied().fold(0.0_f32, f32::max)
    }

    /// Returns the percentage of frames within the 120 Hz (8.33 ms) budget.
    pub fn smooth_pct(&self) -> f32 {
        if self.total_frames == 0 {
            return 100.0;
        }
        let ok = self.total_frames.saturating_sub(self.jank_frames);
        (ok as f32 / self.total_frames as f32) * 100.0
    }

    /// Formats a compact status badge (e.g. `"120Hz · 2.4ms · 100%"`).
    pub fn badge_label(&self) -> String {
        format!("120Hz · {:.1}ms · {:.0}%", self.avg_frame_ms(), self.smooth_pct())
    }
}

impl Default for FramePacer {
    fn default() -> Self {
        Self::new()
    }
}
