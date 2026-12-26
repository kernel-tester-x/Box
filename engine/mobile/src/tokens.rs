use crate::{CompactionPlan, PromptReplacement};

// Ported from kernel-tester-x/gallery DefaultTokenEstimator.kt & TruncationContextCompactor.kt.
const CHARS_PER_TOKEN: f64 = 3.5;
const MESSAGE_TEMPLATE_OVERHEAD_TOKENS: u32 = 8;
const AUDIO_TOKENS_PER_SECOND: f64 = 6.25;
const WORDS_PER_TOKEN: f64 = 0.75;
const ESTIMATED_TOKENS_PER_TOOL: u32 = 64;
const TOKEN_LIMIT_THRESHOLD_RATIO: f64 = 0.9;
const TRUNCATION_TARGET_RATIO: f64 = 0.5;

/// Estimates token count for text using UTF-16 code units divided by 3.5, rounded up.
/// Slightly overcounts English text so context budgets fail safe.
pub fn estimate_text_tokens(text: &str) -> u32 {
    let utf16_len = if text.is_ascii() { text.len() } else { text.encode_utf16().count() };
    (utf16_len as f64 / CHARS_PER_TOKEN).ceil() as u32
}

/// Estimates token count for a single chat message including role/turn template overhead.
pub fn estimate_message_tokens(text: &str) -> u32 {
    estimate_text_tokens(text).saturating_add(MESSAGE_TEMPLATE_OVERHEAD_TOKENS)
}

/// Estimates streaming audio encoder tokens (6.25 tokens/sec at 16 kHz mono).
pub fn estimate_audio_tokens(duration_sec: f32) -> u32 {
    if !duration_sec.is_finite() || duration_sec <= 0.0 {
        return 0;
    }
    ((duration_sec as f64) * AUDIO_TOKENS_PER_SECOND).ceil() as u32
}

/// Converts a token budget to a conservative max word count (rounded down).
pub fn tokens_to_max_words(tokens: u32) -> u32 {
    ((tokens as f64) * WORDS_PER_TOKEN).floor().max(0.0) as u32
}

/// Converts a token budget to a conservative max UTF-16 character count (rounded down).
pub fn tokens_to_max_chars(tokens: u32) -> u32 {
    ((tokens as f64) * CHARS_PER_TOKEN).floor().max(0.0) as u32
}

/// Applies ordered key-value substitutions to a system-instruction template.
/// Ported from kernel-tester-x/gallery `PromptExpander.formatSystemInstructions`.
pub fn expand_prompt_template(template: &str, replacements: &[PromptReplacement]) -> String {
    let mut result = template.to_string();
    for item in replacements {
        if !item.key.is_empty() {
            result = result.replace(&item.key, &item.value);
        }
    }
    result
}

/// Plans trailing-window conversation truncation so the compacted context fits within 50% of
/// `max_tokens` when usage crosses 90% (or when `force` is true).
///
/// Mirrors `TruncationContextCompactor.compactContextReportingSize` from `kernel-tester-x/gallery`:
/// - Drops trailing pending user messages before measuring candidate history.
/// - Reserves system-instruction tokens plus 64 tokens per tool.
/// - Keeps newest messages fitting `target_token_budget`, drops at least one message if all fit,
///   and advances start until the first kept message is a user turn.
pub fn plan_context_truncation(
    message_tokens: &[u32],
    message_is_user: &[bool],
    system_tokens: u32,
    tool_count: u32,
    max_tokens: u32,
    force: bool,
) -> CompactionPlan {
    let count = message_tokens.len().min(message_is_user.len());
    if max_tokens == 0 || count == 0 {
        return CompactionPlan { needed: false, start_index: 0, kept_count: count as u32, target_budget: 0, estimated_tokens: 0 };
    }

    let tool_tokens = tool_count.saturating_mul(ESTIMATED_TOKENS_PER_TOOL);
    let overhead = system_tokens.saturating_add(tool_tokens);
    let msg_sum: u32 = message_tokens[..count].iter().copied().fold(0u32, u32::saturating_add);
    let estimated_total = overhead.saturating_add(msg_sum);
    let threshold = ((max_tokens as f64) * TOKEN_LIMIT_THRESHOLD_RATIO).floor() as u32;

    if !force && estimated_total <= threshold {
        return CompactionPlan { needed: false, start_index: 0, kept_count: count as u32, target_budget: 0, estimated_tokens: estimated_total };
    }

    // Drop trailing pending user messages (never seeded into history).
    let mut candidate_end = count;
    while candidate_end > 0 && message_is_user[candidate_end - 1] {
        candidate_end -= 1;
    }

    let raw_target = ((max_tokens as f64) * TRUNCATION_TARGET_RATIO) as u32;
    let target_budget = if overhead < raw_target {
        raw_target - overhead
    } else {
        ((max_tokens.saturating_sub(overhead) as f64) * TRUNCATION_TARGET_RATIO).floor().max(0.0) as u32
    };

    let mut accumulated = 0u32;
    let mut start = candidate_end;
    while start > 0 {
        let tok = message_tokens[start - 1];
        if accumulated.saturating_add(tok) > target_budget {
            break;
        }
        accumulated = accumulated.saturating_add(tok);
        start -= 1;
    }

    // Guarantee at least one old message is dropped when forced or triggered with all fitting.
    if start == 0 && candidate_end > 0 {
        start = 1;
    }
    // Start history on a user turn when possible.
    while start < candidate_end && !message_is_user[start] {
        start += 1;
    }

    CompactionPlan {
        needed: true,
        start_index: start as u32,
        kept_count: candidate_end.saturating_sub(start) as u32,
        target_budget,
        estimated_tokens: estimated_total,
    }
}
