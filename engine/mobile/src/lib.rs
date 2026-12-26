mod audio;
mod inference;
mod models;
mod security;
mod stack;
mod tokens;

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

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct AudioClipData {
    pub pcm16_le: Vec<u8>,
    pub sample_rate: u32,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct PromptReplacement {
    pub key: String,
    pub value: String,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct CompactionPlan {
    pub needed: bool,
    pub start_index: u32,
    pub kept_count: u32,
    pub target_budget: u32,
    pub estimated_tokens: u32,
}

#[derive(Debug, Clone, PartialEq, uniffi::Record)]
pub struct ValueSeriesStats {
    pub count: u32,
    pub min: f64,
    pub max: f64,
    pub avg: f64,
    pub median: f64,
    pub pct25: f64,
    pub pct75: f64,
    pub pct95: f64,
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
pub fn is_safe_download_url(url: String) -> bool {
    security::is_safe_download_url(&url)
}

#[uniffi::export]
pub fn sanitize_filename(name: String) -> String {
    security::sanitize_filename(&name)
}

#[uniffi::export]
pub fn read_file_tail_utf8(path: String, max_bytes: u32) -> Result<String, EngineError> {
    security::read_file_tail_utf8(&path, max_bytes)
}

#[uniffi::export]
pub fn sha256_hex(data: Vec<u8>) -> String {
    security::sha256_hex(&data)
}

#[uniffi::export]
pub fn sha256_file_hex(path: String) -> Result<String, EngineError> {
    security::sha256_file_hex(&path)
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
pub fn clean_mediapipe_error(message: String) -> String {
    inference::clean_mediapipe_error(&message)
}

#[uniffi::export]
pub fn process_llm_response(response: String) -> String {
    inference::process_llm_response(&response)
}

#[uniffi::export]
pub fn convert_wav_to_mono_pcm(wav_bytes: Vec<u8>, target_sample_rate: u32, max_seconds: u32) -> Result<AudioClipData, EngineError> {
    audio::convert_wav_to_mono_pcm(&wav_bytes, target_sample_rate, max_seconds)
}

#[uniffi::export]
pub fn calculate_peak_amplitude(pcm16_le: Vec<u8>) -> i32 {
    audio::calculate_peak_amplitude(&pcm16_le)
}

#[uniffi::export]
pub fn estimate_text_tokens(text: String) -> u32 {
    tokens::estimate_text_tokens(&text)
}

#[uniffi::export]
pub fn estimate_message_tokens(text: String) -> u32 {
    tokens::estimate_message_tokens(&text)
}

#[uniffi::export]
pub fn estimate_audio_tokens(duration_sec: f32) -> u32 {
    tokens::estimate_audio_tokens(duration_sec)
}

#[uniffi::export]
pub fn tokens_to_max_words(token_count: u32) -> u32 {
    tokens::tokens_to_max_words(token_count)
}

#[uniffi::export]
pub fn tokens_to_max_chars(token_count: u32) -> u32 {
    tokens::tokens_to_max_chars(token_count)
}

#[uniffi::export]
pub fn expand_prompt_template(template: String, replacements: Vec<PromptReplacement>) -> String {
    tokens::expand_prompt_template(&template, &replacements)
}

#[uniffi::export]
pub fn plan_context_truncation(
    message_tokens: Vec<u32>,
    message_is_user: Vec<bool>,
    system_tokens: u32,
    tool_count: u32,
    max_tokens: u32,
    force: bool,
) -> CompactionPlan {
    tokens::plan_context_truncation(&message_tokens, &message_is_user, system_tokens, tool_count, max_tokens, force)
}

#[uniffi::export]
pub fn normalize_model_name(name: String) -> String {
    models::normalize_model_name(&name)
}

#[uniffi::export]
pub fn build_hf_download_url(model_id: String, commit_hash: String, model_file: String) -> Option<String> {
    models::build_hf_download_url(&model_id, &commit_hash, &model_file)
}

#[uniffi::export]
pub fn remap_description_for_device(description: String, is_pixel_10: bool) -> String {
    models::remap_description_for_device(&description, is_pixel_10)
}

#[uniffi::export]
pub fn remap_accelerators_for_device(accelerators_csv: String, is_pixel_10: bool) -> Vec<String> {
    models::remap_accelerators_for_device(&accelerators_csv, is_pixel_10)
}

#[uniffi::export]
pub fn is_old_mali_gpu(hardware: String, board: String, soc_model: String, model: String) -> bool {
    models::is_old_mali_gpu(&hardware, &board, &soc_model, &model)
}

#[uniffi::export]
pub fn is_tensor_g3_or_higher(soc_model: String, model: String) -> bool {
    models::is_tensor_g3_or_higher(&soc_model, &model)
}

#[uniffi::export]
pub fn format_bytes_human(bytes: u64, si: bool, extra_decimal_for_gb_and_above: bool) -> String {
    models::format_bytes_human(bytes, si, extra_decimal_for_gb_and_above)
}

#[uniffi::export]
pub fn format_duration_human(ms: f32) -> String {
    models::format_duration_human(ms)
}

#[uniffi::export]
pub fn format_hms(ms: i64) -> String {
    models::format_hms(ms)
}

#[uniffi::export]
pub fn compute_value_series(values: Vec<f64>) -> ValueSeriesStats {
    models::compute_value_series(&values)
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

    fn make_wav(channels: u16, sample_rate: u32, bit_depth: u16, data: &[u8], extra_chunk: Option<(&[u8; 4], &[u8])>) -> Vec<u8> {
        let mut body = Vec::new();
        body.extend_from_slice(b"WAVE");
        body.extend_from_slice(b"fmt ");
        body.extend_from_slice(&16u32.to_le_bytes());
        body.extend_from_slice(&1u16.to_le_bytes()); // PCM
        body.extend_from_slice(&channels.to_le_bytes());
        body.extend_from_slice(&sample_rate.to_le_bytes());
        let byte_rate = sample_rate * channels as u32 * (bit_depth as u32 / 8);
        body.extend_from_slice(&byte_rate.to_le_bytes());
        let block_align = channels * (bit_depth / 8);
        body.extend_from_slice(&block_align.to_le_bytes());
        body.extend_from_slice(&bit_depth.to_le_bytes());
        if let Some((tag, payload)) = extra_chunk {
            body.extend_from_slice(tag);
            body.extend_from_slice(&(payload.len() as u32).to_le_bytes());
            body.extend_from_slice(payload);
            if payload.len() % 2 == 1 {
                body.push(0);
            }
        }
        body.extend_from_slice(b"data");
        body.extend_from_slice(&(data.len() as u32).to_le_bytes());
        body.extend_from_slice(data);
        let mut out = Vec::with_capacity(8 + body.len());
        out.extend_from_slice(b"RIFF");
        out.extend_from_slice(&(body.len() as u32).to_le_bytes());
        out.extend_from_slice(&body);
        out
    }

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
    fn validates_urls_and_filenames() {
        assert!(is_safe_download_url("https://huggingface.co/org/repo/resolve/main/m.gguf".to_string()));
        assert!(!is_safe_download_url("http://huggingface.co/file".to_string()));
        assert!(!is_safe_download_url("file:///etc/passwd".to_string()));
        assert!(!is_safe_download_url("https://user:pass@example.com/a".to_string()));
        assert!(!is_safe_download_url("https://example.com/a\r\nX-Inject: 1".to_string()));
        assert_eq!(sanitize_filename("../../evil:name?.gguf".to_string()), "evil_name_.gguf");
        assert_eq!(sanitize_filename("..".to_string()), "file");
    }

    #[test]
    fn reads_bounded_tail_without_splitting_utf8() {
        let nanos = SystemTime::now().duration_since(UNIX_EPOCH).unwrap().as_nanos();
        let path = std::env::temp_dir().join(format!("box_tail_{nanos}.log"));
        fs::write(&path, "prefix-🚀-end").unwrap();
        let tail = read_file_tail_utf8(path.to_string_lossy().to_string(), 6).unwrap();
        let _ = fs::remove_file(&path);
        assert_eq!(tail, "-end");
    }

    #[test]
    fn sha256_matches_nist_vectors_and_files() {
        assert_eq!(sha256_hex(vec![]), "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
        assert_eq!(sha256_hex(b"abc".to_vec()), "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        assert_eq!(
            sha256_hex(b"abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq".to_vec()),
            "248d6a61d20638b8e5c026930c3e6039a33ce45964ff2167f6ecedd419db06c1"
        );
        let nanos = SystemTime::now().duration_since(UNIX_EPOCH).unwrap().as_nanos();
        let path = std::env::temp_dir().join(format!("box_sha_{nanos}.bin"));
        fs::write(&path, b"abc").unwrap();
        let digest = sha256_file_hex(path.to_string_lossy().to_string()).unwrap();
        let _ = fs::remove_file(&path);
        assert_eq!(digest, "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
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
        assert_eq!(clean_mediapipe_error("Boom\n=== Source Location Trace\nfoo".to_string()), "Boom\n");
        assert_eq!(process_llm_response("line1\\nline2".to_string()), "line1\nline2");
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
    fn converts_stereo_and_8bit_wav_with_extra_chunks_and_peak() {
        // Stereo 8 kHz 16-bit with a JUNK chunk before data -> downmixes to mono and resamples to 16 kHz.
        let mut raw = Vec::new();
        for _ in 0..4 {
            raw.extend_from_slice(&1000i16.to_le_bytes());
            raw.extend_from_slice(&3000i16.to_le_bytes());
        }
        let wav = make_wav(2, 8000, 16, &raw, Some((b"JUNK", b"abc")));
        let clip = convert_wav_to_mono_pcm(wav, 16000, 30).unwrap();
        assert_eq!(clip.sample_rate, 16000);
        assert_eq!(clip.pcm16_le.len(), 16); // 4 stereo frames -> 4 mono -> 8 @ 16kHz -> 16 bytes
        assert_eq!(calculate_peak_amplitude(clip.pcm16_le), 2000);

        // 8-bit unsigned 128 (silence) and 255 (+32512).
        let wav8 = make_wav(1, 16000, 8, &[128, 255], None);
        let clip8 = convert_wav_to_mono_pcm(wav8, 16000, 30).unwrap();
        assert_eq!(calculate_peak_amplitude(clip8.pcm16_le), 32512);
    }

    #[test]
    fn estimates_tokens_expands_templates_and_plans_compaction() {
        assert_eq!(estimate_text_tokens("hello!!".to_string()), 2);
        assert_eq!(estimate_message_tokens("hello!!".to_string()), 10);
        assert_eq!(estimate_audio_tokens(2.0), 13);
        assert_eq!(tokens_to_max_words(10), 7);
        assert_eq!(tokens_to_max_chars(10), 35);
        assert_eq!(
            expand_prompt_template(
                "Hi {{USER}} on {{APP}}".to_string(),
                vec![
                    PromptReplacement { key: "{{USER}}".to_string(), value: "Soham".to_string() },
                    PromptReplacement { key: "{{APP}}".to_string(), value: "Box".to_string() },
                ]
            ),
            "Hi Soham on Box"
        );
        // 4 turns over 90% of max=100; trailing user turn dropped from candidates.
        let plan = plan_context_truncation(vec![30, 30, 30, 10], vec![true, false, true, false], 0, 0, 100, false);
        assert!(plan.needed);
        assert!(plan.start_index > 0);
        assert_eq!(plan.kept_count, 4 - plan.start_index);
    }

    #[test]
    fn handles_models_hardware_formatting_and_benchmark_stats() {
        assert_eq!(normalize_model_name("Gemma-3 1B/it".to_string()), "Gemma_3_1B_it");
        assert_eq!(
            build_hf_download_url("google/gemma".to_string(), "main".to_string(), "model.gguf".to_string()).unwrap(),
            "https://huggingface.co/google/gemma/resolve/main/model.gguf?download=true"
        );
        assert!(build_hf_download_url("../evil".to_string(), "main".to_string(), "m.gguf".to_string()).is_none());
        assert_eq!(remap_description_for_device("Fast NPU and NPU2".to_string(), true), "Fast TPU and NPU2");
        assert_eq!(remap_accelerators_for_device("cpu,gpu,npu".to_string(), true), vec!["cpu", "tpu"]);
        assert!(is_old_mali_gpu("exynos2100".to_string(), "".to_string(), "".to_string(), "SM-G991B".to_string()));
        assert!(!is_old_mali_gpu("".to_string(), "".to_string(), "Tensor G4".to_string(), "Pixel 9 Pro".to_string()));
        assert!(is_tensor_g3_or_higher("Tensor G3".to_string(), "Pixel 8".to_string()));
        assert!(!is_tensor_g3_or_higher("Tensor G2".to_string(), "Pixel 7".to_string()));
        assert_eq!(format_bytes_human(1500, true, false), "1.5 kB");
        assert_eq!(format_bytes_human(2048, false, false), "2.0 KiB");
        assert_eq!(format_bytes_human(2_500_000_000, true, true), "2.50 GB");
        assert_eq!(format_duration_human(500.0), "500 ms");
        assert_eq!(format_duration_human(12500.0), "12.5 s");
        assert_eq!(format_hms(3_725_000), "1 h 2 min 5 sec");
        assert_eq!(format_hms(-5), "-");

        let stats = compute_value_series(vec![10.0, 20.0, 30.0, 40.0, 50.0]);
        assert_eq!(stats.count, 5);
        assert_eq!(stats.min, 10.0);
        assert_eq!(stats.max, 50.0);
        assert_eq!(stats.avg, 30.0);
        assert_eq!(stats.median, 30.0);
        assert_eq!(stats.pct25, 20.0);
        assert_eq!(stats.pct75, 40.0);
        assert!((stats.pct95 - 48.0).abs() < 1e-9);
    }

    #[test]
    fn stack_manifest_contains_requested_foundations() {
        let items = open_source_stack();
        assert!(items.len() >= 25);
        assert!(items.iter().any(|e| e.name.contains("UniFFI")));
        assert!(items.iter().any(|e| e.name.contains("AndroidLiquidGlass")));
        assert!(items.iter().any(|e| e.name.contains("ZXing")));
        assert!(items.iter().any(|e| e.name.contains("Lucide")));
        assert!(items.iter().any(|e| e.name.contains("Ubuntu")));
        assert!(items.iter().any(|e| e.name.contains("Artefact")));
        assert!(items.iter().any(|e| e.name.contains("Mobile-Harness")));
        assert!(items.iter().any(|e| e.name.contains("gallery")));
    }
}
