mod inference;
mod security;
mod stack;

uniffi::setup_scaffolding!();

#[derive(Debug, thiserror::Error, uniffi::Error)]
pub enum EngineError {
    #[error("Invalid path: {reason}")]
    InvalidPath { reason: String },
    #[error("I/O error: {reason}")]
    IoError { reason: String },
    #[error("Parse error: {reason}")]
    ParseError { reason: String },
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct SseDelta {
    pub done: bool,
    pub content: String,
    pub reasoning: String,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct ToolCall {
    pub name: String,
    pub args_json: String,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct StackEntry {
    pub category: String,
    pub name: String,
    pub role: String,
    pub license: String,
    pub url: String,
}

#[uniffi::export]
pub fn engine_version() -> String {
    env!("CARGO_PKG_VERSION").to_string()
}

/// Initializes Android logcat output once. Safe to call repeatedly.
#[uniffi::export]
pub fn init_logging() {
    #[cfg(target_os = "android")]
    {
        android_logger::init_once(android_logger::Config::default().with_max_level(log::LevelFilter::Info).with_tag("BoxRust"));
    }
}

#[uniffi::export]
pub fn sanitize_prompt(input: String, max_length: u32) -> String {
    security::sanitize_prompt(&input, max_length)
}

#[uniffi::export]
pub fn redact_for_log(content: String) -> String {
    security::redact_for_log(&content)
}

#[uniffi::export]
pub fn is_path_sandboxed(candidate: String, sandbox_dir: String) -> bool {
    security::is_path_sandboxed(&candidate, &sandbox_dir)
}

#[uniffi::export]
pub fn validate_sandbox_path(root: String, relative: String) -> Result<String, EngineError> {
    security::validate_sandbox_path(&root, &relative)
}

#[uniffi::export]
pub fn secure_wipe_file(path: String) -> Result<(), EngineError> {
    security::secure_wipe_file(&path)
}

#[uniffi::export]
pub fn format_audit_entry(timestamp_iso: String, event: String) -> String {
    security::format_audit_entry(&timestamp_iso, &event)
}

#[uniffi::export]
pub fn find_earliest_stop_sequence(text: String) -> i32 {
    inference::find_earliest_stop_sequence(&text)
}

#[uniffi::export]
pub fn clean_model_output(raw: String, is_final: bool) -> String {
    inference::clean_model_output(&raw, is_final)
}

#[uniffi::export]
pub fn safe_visible_end(text: String) -> u32 {
    inference::safe_visible_end(&text)
}

#[uniffi::export]
pub fn parse_sse_line(raw_line: String) -> SseDelta {
    inference::parse_sse_line(&raw_line)
}

#[uniffi::export]
pub fn parse_tool_call(text: String) -> Option<ToolCall> {
    inference::parse_tool_call(&text)
}

#[uniffi::export]
pub fn open_source_stack() -> Vec<StackEntry> {
    stack::open_source_stack()
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::fs;
    use std::time::{SystemTime, UNIX_EPOCH};

    #[test]
    fn sanitizes_prompt_and_respects_max_length() {
        assert_eq!(sanitize_prompt("  hi\u{0000}\u{0007} world\nnext  ".to_string(), 64), "hi world\nnext");
        assert_eq!(sanitize_prompt("abcdef".to_string(), 3), "abc");
        assert_eq!(sanitize_prompt("🚀🔥✨".to_string(), 2), "🚀🔥");
    }

    #[test]
    fn redacts_short_and_long_values() {
        assert_eq!(redact_for_log("secret".to_string()), "[REDACTED]");
        assert_eq!(redact_for_log("supersecret".to_string()), "sup***ret");
        assert_eq!(redact_for_log("αβγδεζη".to_string()), "αβγ***εζη");
    }

    #[test]
    fn sandbox_blocks_traversal_and_prefix_spoof() {
        assert!(is_path_sandboxed("/data/ws/a/b.txt".to_string(), "/data/ws".to_string()));
        assert!(!is_path_sandboxed("/data/ws_evil/secret".to_string(), "/data/ws".to_string()));
        assert!(!is_path_sandboxed("/data/ws/../etc/passwd".to_string(), "/data/ws".to_string()));
        assert!(validate_sandbox_path("/data/ws".to_string(), "../etc/passwd".to_string()).is_err());
        assert_eq!(validate_sandbox_path("/data/ws".to_string(), "notes/a.md".to_string()).unwrap(), "/data/ws/notes/a.md");
    }

    #[test]
    fn secure_wipe_removes_file() {
        let nanos = SystemTime::now().duration_since(UNIX_EPOCH).unwrap().as_nanos();
        let path = std::env::temp_dir().join(format!("box_wipe_{nanos}.tmp"));
        fs::write(&path, b"top secret payload").unwrap();
        assert!(path.exists());
        secure_wipe_file(path.to_string_lossy().to_string()).unwrap();
        assert!(!path.exists());
    }

    #[test]
    fn audit_entry_strips_log_injection_newlines() {
        assert_eq!(format_audit_entry("2026-12-26T00:00:00Z".to_string(), "OK\nFAKE | ADMIN".to_string()), "2026-12-26T00:00:00Z | OKFAKE | ADMIN\n");
    }

    #[test]
    fn cleans_model_output_and_finds_stop_sequences() {
        let raw = "<|im_start|>assistant\n<think>internal</think>Hello world<|im_end|>".to_string();
        assert_eq!(find_earliest_stop_sequence(raw.clone()), 0);
        let body = "<think>internal</think>Hello world<|im_end|>".to_string();
        assert_eq!(find_earliest_stop_sequence(body.clone()), body.find("<|im_end|>").unwrap() as i32);
        assert_eq!(clean_model_output(raw, true), "Hello world");
        assert_eq!(clean_model_output("<start_of_turn>model\nHi<end_of_turn>".to_string(), false), "Hi");
        assert_eq!(clean_model_output("Hi 🚀 <think>still thinking".to_string(), false), "Hi 🚀");
        assert_eq!(clean_model_output("Hello <partial".to_string(), true), "Hello");
    }

    #[test]
    fn safe_visible_end_handles_utf16_and_partial_tags() {
        assert_eq!(safe_visible_end("Hi 🚀 <tool>{}".to_string()), 6);
        assert_eq!(safe_visible_end("Hello <to".to_string()), 6);
        let prose = "Use <toolkit> cleanly".to_string();
        assert_eq!(safe_visible_end(prose.clone()), prose.len() as u32);
    }

    #[test]
    fn parses_sse_and_tool_calls() {
        let d = parse_sse_line(r#"data: {"choices":[{"delta":{"content":"ok","reasoning_content":"r"}}]}"#.to_string());
        assert!(!d.done);
        assert_eq!(d.content, "ok");
        assert_eq!(d.reasoning, "r");
        assert!(parse_sse_line("data: [DONE]".to_string()).done);
        let tc = parse_tool_call("<tool>{\"name\":\"read_file\",\"args\":{\"path\":\"a.txt\"}}</tool>".to_string()).unwrap();
        assert_eq!(tc.name, "read_file");
        assert!(tc.args_json.contains("a.txt"));
    }

    #[test]
    fn stack_manifest_contains_requested_foundations() {
        let items = open_source_stack();
        assert!(items.len() >= 18);
        assert!(items.iter().any(|e| e.name.contains("UniFFI")));
        assert!(items.iter().any(|e| e.name.contains("AndroidLiquidGlass")));
        assert!(items.iter().any(|e| e.name.contains("ZXing")));
        assert!(items.iter().any(|e| e.name.contains("Lucide")));
    }
}
