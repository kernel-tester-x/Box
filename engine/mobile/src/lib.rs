mod audio;
mod catalog;
mod hardware;
mod imaging;
mod inference;
mod markdown;
mod models;
mod prompts;
mod rag;
mod security;
mod sessions;
mod settings;
mod stack;
mod telemetry;

pub use catalog::{CuratedModelEntry, StudioTab, WorkspaceDescriptor, WorkspaceEngine};
pub use hardware::{DeviceHardwareProfile, InferenceTuningPlan, MemoryBudget, RuntimeBackend, ThermalState};
pub use markdown::{CodeSnippet, MarkdownBlock, MarkdownBlockKind, MarkdownStats};
pub use models::{GgufHeaderInfo, ModelCompatibility};
pub use prompts::{BuiltInPromptTemplate, ChatMessage, ChatRole, ChatTemplateFamily, PromptBudgetReport};
pub use sessions::{ExportFormat, SessionAnalytics, SessionRecord, SessionSearchHit, SessionTurn};
pub use settings::{AppSettings, LiquidGlassTokens, ThemeMode};
pub use telemetry::{BenchmarkSummary, GenerationSample};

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

// ── Native Rust Image Studio Kernels ────────────────────────────────────────

#[uniffi::export]
pub fn image_sketch_rgba(rgba: Vec<u8>, width: u32, height: u32, intensity: f32) -> Vec<u8> {
    imaging::image_sketch_rgba(&rgba, width, height, intensity)
}

#[uniffi::export]
pub fn image_restore_rgba(rgba: Vec<u8>, width: u32, height: u32, strength: f32) -> Vec<u8> {
    imaging::image_restore_rgba(&rgba, width, height, strength)
}

#[uniffi::export]
pub fn image_upscale_rgba(rgba: Vec<u8>, width: u32, height: u32, scale: u32) -> Vec<u8> {
    imaging::image_upscale_rgba(&rgba, width, height, scale)
}

#[uniffi::export]
pub fn image_flatten_doc_rgba(rgba: Vec<u8>, width: u32, height: u32, contrast: f32) -> Vec<u8> {
    imaging::image_flatten_doc_rgba(&rgba, width, height, contrast)
}

#[uniffi::export]
pub fn image_remove_bg_rgba(rgba: Vec<u8>, width: u32, height: u32, tolerance: f32) -> Vec<u8> {
    imaging::image_remove_bg_rgba(&rgba, width, height, tolerance)
}

#[uniffi::export]
pub fn image_erase_rgba(rgba: Vec<u8>, mask: Vec<u8>, width: u32, height: u32, iterations: u32) -> Vec<u8> {
    imaging::image_erase_rgba(&rgba, &mask, width, height, iterations)
}

// ── Native Rust Document Q&A (BM25 RAG) Kernels ─────────────────────────────

#[uniffi::export]
pub fn rag_chunk_document(text: String, chunk_size: u32, overlap: u32) -> Vec<String> {
    rag::rag_chunk_document(&text, chunk_size, overlap)
}

#[uniffi::export]
pub fn rag_retrieve_chunks(chunks: Vec<String>, query: String, top_k: u32) -> Vec<String> {
    rag::rag_retrieve_chunks(&chunks, &query, top_k)
}

#[uniffi::export]
pub fn rag_build_qa_prompt(doc_title: String, excerpts: Vec<String>, question: String) -> String {
    rag::rag_build_qa_prompt(&doc_title, &excerpts, &question)
}

// ── Native Rust Sound & Speech Kernels ──────────────────────────────────────

#[uniffi::export]
pub fn audio_synthesize_wav(preset: String, duration_secs: f32, sample_rate: u32) -> Vec<u8> {
    audio::audio_synthesize_wav(&preset, duration_secs, sample_rate)
}

#[uniffi::export]
pub fn tts_normalize_chunks(text: String, max_chars: u32) -> Vec<String> {
    audio::tts_normalize_chunks(&text, max_chars)
}
// ============================================================================
// Hardware Profiler & Inference Tuner (Moto G45 5G / Android big.LITTLE)
// ============================================================================

#[uniffi::export]
pub fn hardware_moto_g45_profile() -> DeviceHardwareProfile {
    hardware::moto_g45_profile()
}

#[uniffi::export]
pub fn hardware_build_tuning_plan(
    profile: DeviceHardwareProfile,
    backend: RuntimeBackend,
    thermal: ThermalState,
    requested_context: u32,
) -> InferenceTuningPlan {
    hardware::build_tuning_plan(&profile, backend, thermal, requested_context)
}

#[uniffi::export]
pub fn hardware_compute_memory_budget(profile: DeviceHardwareProfile, model_size_mb: u32, context_length: u32) -> MemoryBudget {
    hardware::compute_memory_budget(&profile, model_size_mb, context_length)
}

#[uniffi::export]
pub fn hardware_estimate_toks_per_sec_x10(profile: DeviceHardwareProfile, params_b_x10: u32, is_q4: bool) -> Vec<u32> {
    let (lo, hi) = hardware::estimate_toks_per_sec_x10(&profile, params_b_x10, is_q4);
    vec![lo, hi]
}

// ============================================================================
// Prompt Engineering, Multi-Family Chat Templates & Context Budget
// ============================================================================

#[uniffi::export]
pub fn prompt_detect_family(model_name: String) -> ChatTemplateFamily {
    prompts::detect_template_family(&model_name)
}

#[uniffi::export]
pub fn prompt_estimate_tokens(text: String) -> u32 {
    prompts::estimate_token_count(&text)
}

#[uniffi::export]
pub fn prompt_fit_conversation(
    family: ChatTemplateFamily,
    messages: Vec<ChatMessage>,
    max_tokens: u32,
    reserve_output_tokens: u32,
) -> PromptBudgetReport {
    prompts::fit_conversation_to_budget(family, &messages, max_tokens, reserve_output_tokens)
}

#[uniffi::export]
pub fn prompt_builtin_templates() -> Vec<BuiltInPromptTemplate> {
    prompts::builtin_prompt_templates()
}

#[uniffi::export]
pub fn prompt_interpolate(template: String, vars_json: String) -> String {
    prompts::interpolate_template(&template, &vars_json)
}

// ============================================================================
// Streaming Markdown Parser, Code Extractor & Sanitizer
// ============================================================================

#[uniffi::export]
pub fn markdown_parse_blocks(input: String) -> Vec<MarkdownBlock> {
    markdown::parse_markdown_blocks(&input)
}

#[uniffi::export]
pub fn markdown_extract_code(input: String) -> Vec<CodeSnippet> {
    markdown::extract_code_snippets(&input)
}

#[uniffi::export]
pub fn markdown_plain_text(input: String, max_chars: u32) -> String {
    markdown::markdown_to_plain_text(&input, max_chars)
}

#[uniffi::export]
pub fn markdown_stats(input: String) -> MarkdownStats {
    markdown::markdown_stats(&input)
}

// ============================================================================
// Local Chat Session BM25 Search, Analytics & Export
// ============================================================================

#[uniffi::export]
pub fn session_derive_title(first_user_message: String, max_chars: u32) -> String {
    sessions::derive_session_title(&first_user_message, max_chars)
}

#[uniffi::export]
pub fn session_search_bm25(sessions: Vec<SessionRecord>, query: String, limit: u32) -> Vec<SessionSearchHit> {
    sessions::search_sessions_bm25(&sessions, &query, limit)
}

#[uniffi::export]
pub fn session_analytics(session: SessionRecord) -> SessionAnalytics {
    sessions::compute_session_analytics(&session)
}

#[uniffi::export]
pub fn session_export(session: SessionRecord, format: ExportFormat) -> String {
    sessions::export_session(&session, format)
}

// ============================================================================
// GGUF Header Validator, Compatibility Advisor & SHA-256 Verifier
// ============================================================================

#[uniffi::export]
pub fn model_inspect_gguf_file(path: String) -> GgufHeaderInfo {
    models::inspect_gguf_file(std::path::Path::new(&path))
}

#[uniffi::export]
pub fn model_evaluate_compatibility(filename: String, file_size_mb: u32, total_ram_mb: u32, context_length: u32) -> ModelCompatibility {
    models::evaluate_model_compatibility(&filename, file_size_mb, total_ram_mb, context_length)
}

#[uniffi::export]
pub fn model_sha256_bytes(data: Vec<u8>) -> String {
    models::sha256_hex(&data)
}

#[uniffi::export]
pub fn model_sha256_file(path: String) -> Result<String, EngineError> {
    models::sha256_file_hex(std::path::Path::new(&path)).map_err(|e| EngineError::IoError { reason: e.to_string() })
}

// ============================================================================
// Local Zero-Network Telemetry & Benchmarks
// ============================================================================

#[uniffi::export]
pub fn telemetry_summarize(samples: Vec<GenerationSample>) -> BenchmarkSummary {
    telemetry::summarize_benchmarks(&samples)
}

#[uniffi::export]
pub fn telemetry_format_report(device_name: String, app_version: String, summary: BenchmarkSummary) -> String {
    telemetry::format_diagnostic_report(&device_name, &app_version, &summary)
}

// ============================================================================
// Studio 18-Workspace Catalog & RAM-Aware Model Presets
// ============================================================================

#[uniffi::export]
pub fn catalog_workspaces() -> Vec<WorkspaceDescriptor> {
    catalog::studio_workspaces()
}

#[uniffi::export]
pub fn catalog_workspaces_for_tab(tab: StudioTab) -> Vec<WorkspaceDescriptor> {
    catalog::workspaces_for_tab(tab)
}

#[uniffi::export]
pub fn catalog_search_workspaces(query: String) -> Vec<WorkspaceDescriptor> {
    catalog::search_workspaces(&query)
}

#[uniffi::export]
pub fn catalog_models_for_ram(total_ram_mb: u32) -> Vec<CuratedModelEntry> {
    catalog::curated_models_for_ram(total_ram_mb)
}

// ============================================================================
// App Settings & Authoritative Minimal Studio Liquid Glass Tokens
// ============================================================================

#[uniffi::export]
pub fn settings_default() -> AppSettings {
    settings::default_app_settings()
}

#[uniffi::export]
pub fn settings_sanitize(settings_in: AppSettings) -> AppSettings {
    settings::sanitize_settings(settings_in)
}

#[uniffi::export]
pub fn settings_to_json(settings_in: AppSettings) -> String {
    settings::settings_to_json(settings_in)
}

#[uniffi::export]
pub fn settings_from_json(raw_json: String) -> AppSettings {
    settings::settings_from_json(&raw_json)
}

#[uniffi::export]
pub fn theme_liquid_glass_tokens(dark_mode: bool, reduce_transparency: bool) -> LiquidGlassTokens {
    settings::liquid_glass_tokens(dark_mode, reduce_transparency)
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

    #[test]
    fn imaging_kernels_produce_valid_buffers() {
        let w = 8u32;
        let h = 8u32;
        let mut rgba = vec![0u8; (w * h * 4) as usize];
        for y in 0..h {
            for x in 0..w {
                let i = ((y * w + x) * 4) as usize;
                let center = x >= 2 && x <= 5 && y >= 2 && y <= 5;
                rgba[i] = if center { 220 } else { 20 };
                rgba[i + 1] = if center { 40 } else { 20 };
                rgba[i + 2] = if center { 40 } else { 20 };
                rgba[i + 3] = 255;
            }
        }
        assert_eq!(image_sketch_rgba(rgba.clone(), w, h, 0.8).len(), rgba.len());
        assert_eq!(image_restore_rgba(rgba.clone(), w, h, 0.6).len(), rgba.len());
        assert_eq!(image_upscale_rgba(rgba.clone(), w, h, 2).len(), ((w * 2) * (h * 2) * 4) as usize);
        assert_eq!(image_flatten_doc_rgba(rgba.clone(), w, h, 1.2).len(), rgba.len());
        let bg = image_remove_bg_rgba(rgba.clone(), w, h, 0.35);
        assert_eq!(bg.len(), rgba.len());
        assert_eq!(bg[3], 0); // corner pixel removed

        let mut mask = vec![0u8; (w * h) as usize];
        mask[(4 * w + 4) as usize] = 255;
        let erased = image_erase_rgba(rgba.clone(), mask, w, h, 16);
        assert_eq!(erased.len(), rgba.len());
    }

    #[test]
    fn rag_chunks_retrieves_and_builds_prompt() {
        let doc = "Rust provides memory safety without garbage collection. \
                   UniFFI generates Kotlin bindings for Android apps. \
                   Liquid Glass uses refractive surfaces and spring physics.";
        let chunks = rag_chunk_document(doc.to_string(), 80, 16);
        assert!(chunks.len() >= 2);
        let hits = rag_retrieve_chunks(chunks, "Kotlin bindings Android".to_string(), 2);
        assert!(!hits.is_empty());
        assert!(hits[0].contains("UniFFI") || hits[0].contains("Kotlin"));
        let prompt = rag_build_qa_prompt("Architecture.pdf".to_string(), hits, "How are Kotlin bindings generated?".to_string());
        assert!(prompt.contains("Architecture.pdf"));
        assert!(prompt.contains("How are Kotlin bindings generated?"));
    }

    #[test]
    fn audio_synthesizer_and_tts_chunker_work() {
        let wav = audio_synthesize_wav("rain".to_string(), 0.5, 22050);
        assert!(wav.len() > 44);
        assert_eq!(&wav[0..4], b"RIFF");
        assert_eq!(&wav[8..12], b"WAVE");
        let chunks = tts_normalize_chunks(
            "This is the first longer sentence with plenty of characters for speech synthesis.              This is the second sentence that should cleanly roll over into the next chunk!".to_string(),
            80,
        );
        assert!(chunks.len() >= 2);
    }
}
