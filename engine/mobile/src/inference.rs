use serde::Deserialize;

use crate::{SseDelta, ToolCall};

const STOP_SEQUENCES: [&str; 4] = ["<|im_end|>", "<|eot_id|>", "<|endoftext|>", "<|im_start|>"];
const HIDDEN_TAGS: [&str; 2] = ["<tool>", "<think>"];

#[derive(Deserialize)]
struct OpenAiChunk {
    choices: Option<Vec<OpenAiChoice>>,
}

#[derive(Deserialize)]
struct OpenAiChoice {
    delta: Option<OpenAiDelta>,
}

#[derive(Deserialize)]
struct OpenAiDelta {
    content: Option<String>,
    reasoning_content: Option<String>,
    thinking: Option<String>,
}

#[derive(Deserialize)]
struct RawToolCall {
    name: String,
    #[serde(default)]
    args: serde_json::Value,
    #[serde(default)]
    arguments: Option<serde_json::Value>,
}

/// Returns the UTF-16 index of the earliest stop sequence in `text`, or `-1` if none found.
pub fn find_earliest_stop_sequence(text: &str) -> i32 {
    let mut best: Option<usize> = None;
    for seq in STOP_SEQUENCES {
        if let Some(idx) = text.find(seq) {
            best = Some(match best {
                Some(prev) => prev.min(idx),
                None => idx,
            });
        }
    }
    match best {
        Some(byte_idx) => {
            let prefix = &text[..byte_idx];
            if prefix.is_ascii() {
                prefix.len() as i32
            } else {
                prefix.encode_utf16().count() as i32
            }
        }
        None => -1,
    }
}

/// Removes paired `<tag>...</tag>` blocks (case-insensitive for `ignore_case`).
fn strip_span(mut input: String, open: &str, close: &str, ignore_case: bool) -> String {
    loop {
        let (hay, o_pat, c_pat) = if ignore_case {
            (input.to_lowercase(), open.to_lowercase(), close.to_lowercase())
        } else {
            (input.clone(), open.to_string(), close.to_string())
        };
        let Some(start) = hay.find(&o_pat) else { break };
        let after_open = start + o_pat.len();
        if let Some(rel_end) = hay[after_open..].find(&c_pat) {
            let end = after_open + rel_end + c_pat.len();
            if start <= input.len() && end <= input.len() && input.is_char_boundary(start) && input.is_char_boundary(end) {
                input.drain(start..end);
                continue;
            }
        }
        break;
    }
    input
}

/// Truncates at the first occurrence of `marker` (e.g., an unclosed `<think>` block).
fn truncate_from(input: &str, marker: &str) -> String {
    if let Some(idx) = input.find(marker) {
        input[..idx].to_string()
    } else {
        input.to_string()
    }
}

/// Case-insensitive literal replace using ASCII lowercase matching (preserves UTF-8 safety).
fn replace_ascii_ci(input: &str, needle: &str) -> String {
    let needle_lower = needle.to_ascii_lowercase();
    let mut out = String::with_capacity(input.len());
    let bytes = input.as_bytes();
    let nlen = needle_lower.len();
    let nbytes = needle_lower.as_bytes();
    let mut i = 0;
    while i < bytes.len() {
        if i + nlen <= bytes.len() && bytes[i..i + nlen].eq_ignore_ascii_case(nbytes) {
            i += nlen;
        } else if let Some(ch) = input[i..].chars().next() {
            out.push(ch);
            i += ch.len_utf8();
        } else {
            break;
        }
    }
    out
}

/// Mirrors `LlamaCppEngine.cleanModelOutput` without per-token regex compilation overhead.
pub fn clean_model_output(raw: &str, is_final: bool) -> String {
    let mut s = raw.to_string();
    // ChatML turn headers
    for header in
        ["<|im_start|>system\n", "<|im_start|>user\n", "<|im_start|>assistant\n", "<|im_start|>system", "<|im_start|>user", "<|im_start|>assistant"]
    {
        s = replace_ascii_ci(&s, header);
    }
    for tok in ["<|im_end|>", "<|endoftext|>", "<|eot_id|>"] {
        s = s.replace(tok, "");
    }
    // Thinking blocks (closed then unclosed tail)
    s = strip_span(s, "<think>", "</think>", false);
    s = truncate_from(&s, "<think>");
    // Gemma turn tokens
    s = strip_span(s, "<start_of_turn>", "\n", true);
    s = replace_ascii_ci(&s, "<end_of_turn>");
    // Misc tokens
    s = strip_span(s, "<turn|", "|>", true);
    s = replace_ascii_ci(&s, "<|turn_end|>");
    s = s.replace("System instruction:", "");

    if is_final {
        if let Some(idx) = s.find('<') {
            s.truncate(idx);
        }
    }
    s.trim().to_string()
}

/// Returns a UTF-16 code-unit offset safe for Kotlin `String.substring(0, idx)` without
/// flashing `<tool>`, `<think>`, or trailing partial prefixes (`<`, `<t`, `<to`, `<th`).
pub fn safe_visible_end(text: &str) -> u32 {
    let mut byte_limit = text.len();
    for tag in HIDDEN_TAGS {
        if let Some(idx) = text.find(tag) {
            if idx < byte_limit {
                byte_limit = idx;
            }
        }
    }
    let visible = &text[..byte_limit];
    for tag in HIDDEN_TAGS {
        let max_k = (tag.len() - 1).min(visible.len());
        for k in (1..=max_k).rev() {
            if visible.ends_with(&tag[..k]) {
                let candidate = visible.len() - k;
                if candidate < byte_limit {
                    byte_limit = candidate;
                }
                break;
            }
        }
    }
    let prefix = &text[..byte_limit];
    if prefix.is_ascii() {
        prefix.len() as u32
    } else {
        prefix.encode_utf16().count() as u32
    }
}

/// Parses one OpenAI-compatible Server-Sent Events line.
pub fn parse_sse_line(raw_line: &str) -> SseDelta {
    let trimmed = raw_line.trim();
    let Some(p) = trimmed.strip_prefix("data:") else {
        return SseDelta { done: false, content: String::new(), reasoning: String::new() };
    };
    let payload = p.trim();
    if payload.is_empty() {
        return SseDelta { done: false, content: String::new(), reasoning: String::new() };
    }
    if payload == "[DONE]" {
        return SseDelta { done: true, content: String::new(), reasoning: String::new() };
    }
    let Ok(parsed) = serde_json::from_str::<OpenAiChunk>(payload) else {
        return SseDelta { done: false, content: String::new(), reasoning: String::new() };
    };
    let delta = parsed.choices.and_then(|c| c.into_iter().next()).and_then(|c| c.delta);
    match delta {
        Some(d) => {
            SseDelta { done: false, content: d.content.unwrap_or_default(), reasoning: d.reasoning_content.or(d.thinking).unwrap_or_default() }
        }
        None => SseDelta { done: false, content: String::new(), reasoning: String::new() },
    }
}

/// Extracts the first `<tool>{...}</tool>` JSON invocation from model output.
pub fn parse_tool_call(text: &str) -> Option<ToolCall> {
    let start_tag = "<tool>";
    let end_tag = "</tool>";
    let start = text.find(start_tag)? + start_tag.len();
    let rest = &text[start..];
    let end = rest.find(end_tag)?;
    let raw: RawToolCall = serde_json::from_str(rest[..end].trim()).ok()?;
    let args_value = raw.arguments.unwrap_or(raw.args);
    let args_json = serde_json::to_string(&args_value).unwrap_or_else(|_| "{}".to_string());
    Some(ToolCall { name: raw.name, args_json })
}

/// Mirrors Box `common/Utils.kt` `cleanUpMediapipeTaskErrorMessage`.
pub fn clean_mediapipe_error(message: &str) -> String {
    if let Some(idx) = message.find("=== Source Location Trace") {
        message[..idx].to_string()
    } else {
        message.to_string()
    }
}

/// Mirrors Box `common/Utils.kt` `processLlmResponse`.
pub fn process_llm_response(response: &str) -> String {
    response.replace("\\n", "\n")
}
