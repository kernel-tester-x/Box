//! 120 Hz inertial scroll physics with exponential friction decay and
//! rubber-band overscroll clamping for zero-allocation pure-Rust lists.

/// Single-axis vertical scroll controller tuned for 120 Hz touch displays.
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct ScrollPhysics {
    /// Current scroll offset in logical dp (`>= 0.0` in normal range).
    pub offset_dp: f32,
    /// Current fling velocity in dp/sec.
    pub velocity_dp_sec: f32,
    /// Maximum scrollable content extent in dp.
    pub max_scroll_dp: f32,
}

impl ScrollPhysics {
    pub fn new() -> Self {
        Self { offset_dp: 0.0, velocity_dp_sec: 0.0, max_scroll_dp: 0.0 }
    }

    /// Resets scroll position and velocity (e.g., when switching tabs or routes).
    pub fn reset(&mut self) {
        self.offset_dp = 0.0;
        self.velocity_dp_sec = 0.0;
    }

    /// Applies an immediate finger drag delta (`delta_y_dp > 0` scrolls down).
    pub fn apply_drag(&mut self, delta_y_dp: f32) {
        self.velocity_dp_sec = 0.0;
        let next = self.offset_dp + delta_y_dp;
        // Soft rubber-band resistance beyond bounds (max 64 dp overscroll).
        let overscroll = 64.0;
        self.offset_dp = next.clamp(-overscroll, self.max_scroll_dp + overscroll);
    }

    /// Launches a momentum fling with the given velocity in dp/sec.
    pub fn fling(&mut self, velocity_dp_sec: f32) {
        self.velocity_dp_sec = velocity_dp_sec.clamp(-6000.0, 6000.0);
    }

    /// Advances inertial deceleration and boundary springback by `dt_sec`.
    pub fn step(&mut self, dt_sec: f32) {
        let dt = dt_sec.clamp(0.0005, 0.05);
        if self.velocity_dp_sec.abs() > 1.0 {
            self.offset_dp += self.velocity_dp_sec * dt;
            // Exponential friction tuned for natural 120 Hz Android feel.
            let decay = (-4.2 * dt).exp();
            self.velocity_dp_sec *= decay;
        } else {
            self.velocity_dp_sec = 0.0;
        }

        // Smooth rubber-band springback into [0.0, max_scroll_dp].
        if self.offset_dp < 0.0 {
            self.offset_dp *= (-16.0 * dt).exp();
            self.velocity_dp_sec *= 0.5;
            if self.offset_dp.abs() < 0.25 {
                self.offset_dp = 0.0;
                self.velocity_dp_sec = 0.0;
            }
        } else if self.offset_dp > self.max_scroll_dp {
            let excess = self.offset_dp - self.max_scroll_dp;
            let damped = excess * (-16.0 * dt).exp();
            self.offset_dp = if damped < 0.25 { self.max_scroll_dp } else { self.max_scroll_dp + damped };
            self.velocity_dp_sec *= 0.5;
        }
    }
}

impl Default for ScrollPhysics {
    fn default() -> Self {
        Self::new()
    }
}
