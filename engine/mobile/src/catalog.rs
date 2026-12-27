//! Pure-Rust studio catalog: single source of truth for Box's 3-tab layout,
//! 18 local workspaces, curated on-device model presets, and RAM-aware search.

use serde::{Deserialize, Serialize};

/// Primary studio navigation tab.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, uniffi::Enum)]
pub enum StudioTab {
    Core,
    Image,
    Sound,
}

/// Execution engine powering a workspace.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, uniffi::Enum)]
pub enum WorkspaceEngine {
    PureRustInstant,
    LiteRtAndGguf,
    VisionVlm,
    StableDiffusion,
    WhisperCpp,
}

/// Metadata for one workspace card in Box's 3-tab studio.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct WorkspaceDescriptor {
    pub id: String,
    pub title: String,
    pub subtitle: String,
    pub tab: StudioTab,
    pub engine: WorkspaceEngine,
    pub requires_model_download: bool,
    pub min_ram_mb: u32,
    pub icon_name: String,
    pub tags: Vec<String>,
}

/// Curated offline model entry for Box's Model Manager.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct CuratedModelEntry {
    pub id: String,
    pub display_name: String,
    pub family: String,
    pub format: String,
    pub quantization: String,
    pub size_mb: u32,
    pub min_ram_mb: u32,
    pub recommended_for_8gb: bool,
    pub supports_vision: bool,
}

/// Returns the complete ordered catalog of Box's 18 studio workspaces.
pub fn studio_workspaces() -> Vec<WorkspaceDescriptor> {
    vec![
        // ---- CORE TAB (6) ----
        WorkspaceDescriptor {
            id: "ai_chat".into(),
            title: "AI Chat".into(),
            subtitle: "Private multi-turn chat via LiteRT-LM & llama.cpp GGUF".into(),
            tab: StudioTab::Core,
            engine: WorkspaceEngine::LiteRtAndGguf,
            requires_model_download: true,
            min_ram_mb: 4096,
            icon_name: "message-square".into(),
            tags: vec!["chat".into(), "llm".into(), "gguf".into(), "litert".into()],
        },
        WorkspaceDescriptor {
            id: "prompt_lab".into(),
            title: "Prompt Lab".into(),
            subtitle: "Single-turn structured templates, JSON extraction & rewrites".into(),
            tab: StudioTab::Core,
            engine: WorkspaceEngine::LiteRtAndGguf,
            requires_model_download: true,
            min_ram_mb: 4096,
            icon_name: "sparkles".into(),
            tags: vec!["prompt".into(), "templates".into(), "summary".into()],
        },
        WorkspaceDescriptor {
            id: "agent_skills".into(),
            title: "Agent Skills".into(),
            subtitle: "Local tool-calling workflows with sandboxed execution".into(),
            tab: StudioTab::Core,
            engine: WorkspaceEngine::LiteRtAndGguf,
            requires_model_download: true,
            min_ram_mb: 6144,
            icon_name: "wrench".into(),
            tags: vec!["agent".into(), "tools".into(), "skills".into()],
        },
        WorkspaceDescriptor {
            id: "mobile_actions".into(),
            title: "Mobile Actions".into(),
            subtitle: "Natural-language Android intents & quick device actions".into(),
            tab: StudioTab::Core,
            engine: WorkspaceEngine::LiteRtAndGguf,
            requires_model_download: true,
            min_ram_mb: 4096,
            icon_name: "smartphone".into(),
            tags: vec!["android".into(), "actions".into(), "intents".into()],
        },
        WorkspaceDescriptor {
            id: "tiny_garden".into(),
            title: "Tiny Garden".into(),
            subtitle: "Offline interactive simulation powered by local tool calls".into(),
            tab: StudioTab::Core,
            engine: WorkspaceEngine::LiteRtAndGguf,
            requires_model_download: true,
            min_ram_mb: 4096,
            icon_name: "compass".into(),
            tags: vec!["garden".into(), "game".into(), "simulation".into()],
        },
        WorkspaceDescriptor {
            id: "document_qa".into(),
            title: "Document Q&A".into(),
            subtitle: "Instant local BM25 chunking & retrieval over your docs".into(),
            tab: StudioTab::Core,
            engine: WorkspaceEngine::PureRustInstant,
            requires_model_download: false,
            min_ram_mb: 2048,
            icon_name: "file-search".into(),
            tags: vec!["rag".into(), "pdf".into(), "docs".into(), "rust".into()],
        },
        // ---- IMAGE TAB (8) ----
        WorkspaceDescriptor {
            id: "ask_image".into(),
            title: "Ask Image".into(),
            subtitle: "Multimodal visual Q&A over photos and screenshots".into(),
            tab: StudioTab::Image,
            engine: WorkspaceEngine::VisionVlm,
            requires_model_download: true,
            min_ram_mb: 6144,
            icon_name: "eye".into(),
            tags: vec!["vision".into(), "vlm".into(), "photo".into()],
        },
        WorkspaceDescriptor {
            id: "image_gen".into(),
            title: "Image Generation".into(),
            subtitle: "On-device Stable Diffusion text-to-image studio".into(),
            tab: StudioTab::Image,
            engine: WorkspaceEngine::StableDiffusion,
            requires_model_download: true,
            min_ram_mb: 6144,
            icon_name: "wand-sparkles".into(),
            tags: vec!["diffusion".into(), "generate".into(), "art".into()],
        },
        WorkspaceDescriptor {
            id: "bg_removal".into(),
            title: "BG Removal".into(),
            subtitle: "Instant pure-Rust corner-flood alpha cutout".into(),
            tab: StudioTab::Image,
            engine: WorkspaceEngine::PureRustInstant,
            requires_model_download: false,
            min_ram_mb: 2048,
            icon_name: "scissors".into(),
            tags: vec!["cutout".into(), "alpha".into(), "rust".into()],
        },
        WorkspaceDescriptor {
            id: "erase".into(),
            title: "Erase".into(),
            subtitle: "Pure-Rust iterative harmonic mask inpainting".into(),
            tab: StudioTab::Image,
            engine: WorkspaceEngine::PureRustInstant,
            requires_model_download: false,
            min_ram_mb: 2048,
            icon_name: "eraser".into(),
            tags: vec!["inpaint".into(), "remove".into(), "rust".into()],
        },
        WorkspaceDescriptor {
            id: "flatten".into(),
            title: "Flatten".into(),
            subtitle: "Pure-Rust adaptive document scanner & contrast flattener".into(),
            tab: StudioTab::Image,
            engine: WorkspaceEngine::PureRustInstant,
            requires_model_download: false,
            min_ram_mb: 2048,
            icon_name: "scan-text".into(),
            tags: vec!["scan".into(), "document".into(), "rust".into()],
        },
        WorkspaceDescriptor {
            id: "restore".into(),
            title: "Restore".into(),
            subtitle: "Pure-Rust denoise & unsharp-mask photo restoration".into(),
            tab: StudioTab::Image,
            engine: WorkspaceEngine::PureRustInstant,
            requires_model_download: false,
            min_ram_mb: 2048,
            icon_name: "sparkles".into(),
            tags: vec!["restore".into(), "sharpen".into(), "rust".into()],
        },
        WorkspaceDescriptor {
            id: "sketch".into(),
            title: "Sketch".into(),
            subtitle: "Pure-Rust Sobel edge & graphite line-art filter".into(),
            tab: StudioTab::Image,
            engine: WorkspaceEngine::PureRustInstant,
            requires_model_download: false,
            min_ram_mb: 2048,
            icon_name: "pencil".into(),
            tags: vec!["sketch".into(), "edges".into(), "rust".into()],
        },
        WorkspaceDescriptor {
            id: "upscale".into(),
            title: "Upscale".into(),
            subtitle: "Pure-Rust Catmull-Rom bicubic 2x super-resolution".into(),
            tab: StudioTab::Image,
            engine: WorkspaceEngine::PureRustInstant,
            requires_model_download: false,
            min_ram_mb: 2048,
            icon_name: "maximize-2".into(),
            tags: vec!["upscale".into(), "2x".into(), "rust".into()],
        },
        // ---- SOUND TAB (4) ----
        WorkspaceDescriptor {
            id: "audio_scribe".into(),
            title: "Audio Scribe".into(),
            subtitle: "Offline Whisper speech-to-text transcription".into(),
            tab: StudioTab::Sound,
            engine: WorkspaceEngine::WhisperCpp,
            requires_model_download: true,
            min_ram_mb: 4096,
            icon_name: "mic".into(),
            tags: vec!["whisper".into(), "stt".into(), "transcribe".into()],
        },
        WorkspaceDescriptor {
            id: "tts".into(),
            title: "Text to Speech".into(),
            subtitle: "Pure-Rust sentence chunker & offline speech pipeline".into(),
            tab: StudioTab::Sound,
            engine: WorkspaceEngine::PureRustInstant,
            requires_model_download: false,
            min_ram_mb: 2048,
            icon_name: "volume-2".into(),
            tags: vec!["tts".into(), "voice".into(), "rust".into()],
        },
        WorkspaceDescriptor {
            id: "soundgen".into(),
            title: "SoundGen".into(),
            subtitle: "Pure-Rust procedural WAV ambient & foley synthesizer".into(),
            tab: StudioTab::Sound,
            engine: WorkspaceEngine::PureRustInstant,
            requires_model_download: false,
            min_ram_mb: 2048,
            icon_name: "audio-lines".into(),
            tags: vec!["synth".into(), "wav".into(), "ambient".into(), "rust".into()],
        },
        WorkspaceDescriptor {
            id: "live_translator".into(),
            title: "Live Translator".into(),
            subtitle: "Offline phrasebook & local neural translation workspace".into(),
            tab: StudioTab::Sound,
            engine: WorkspaceEngine::PureRustInstant,
            requires_model_download: false,
            min_ram_mb: 2048,
            icon_name: "languages".into(),
            tags: vec!["translate".into(), "speech".into(), "rust".into()],
        },
    ]
}

/// Filters workspaces by studio tab.
pub fn workspaces_for_tab(tab: StudioTab) -> Vec<WorkspaceDescriptor> {
    studio_workspaces().into_iter().filter(|w| w.tab == tab).collect()
}

/// Searches workspaces by title, subtitle, or tags (case-insensitive).
pub fn search_workspaces(query: &str) -> Vec<WorkspaceDescriptor> {
    let q = query.trim().to_ascii_lowercase();
    if q.is_empty() {
        return studio_workspaces();
    }
    studio_workspaces()
        .into_iter()
        .filter(|w| {
            w.title.to_ascii_lowercase().contains(&q)
                || w.subtitle.to_ascii_lowercase().contains(&q)
                || w.tags.iter().any(|t| t.to_ascii_lowercase().contains(&q))
        })
        .collect()
}

/// Returns curated offline models tuned for 4 GB–12 GB Android phones.
pub fn curated_models_for_ram(total_ram_mb: u32) -> Vec<CuratedModelEntry> {
    let all = vec![
        CuratedModelEntry {
            id: "qwen2.5-1.5b-q4km".into(),
            display_name: "Qwen 2.5 1.5B Instruct".into(),
            family: "Qwen".into(),
            format: "GGUF".into(),
            quantization: "Q4_K_M".into(),
            size_mb: 986,
            min_ram_mb: 4096,
            recommended_for_8gb: true,
            supports_vision: false,
        },
        CuratedModelEntry {
            id: "gemma-3-4b-it-int4".into(),
            display_name: "Gemma 3 4B IT (Vision)".into(),
            family: "Gemma".into(),
            format: "LiteRT-LM".into(),
            quantization: "INT4".into(),
            size_mb: 2680,
            min_ram_mb: 7680,
            recommended_for_8gb: true,
            supports_vision: true,
        },
        CuratedModelEntry {
            id: "llama-3.2-3b-q4km".into(),
            display_name: "Llama 3.2 3B Instruct".into(),
            family: "Llama3".into(),
            format: "GGUF".into(),
            quantization: "Q4_K_M".into(),
            size_mb: 2020,
            min_ram_mb: 6144,
            recommended_for_8gb: true,
            supports_vision: false,
        },
        CuratedModelEntry {
            id: "whisper-tiny-en".into(),
            display_name: "Whisper Tiny EN".into(),
            family: "Whisper".into(),
            format: "GGML".into(),
            quantization: "Q5_0".into(),
            size_mb: 32,
            min_ram_mb: 2048,
            recommended_for_8gb: true,
            supports_vision: false,
        },
        CuratedModelEntry {
            id: "qwen2.5-7b-q4km".into(),
            display_name: "Qwen 2.5 7B Instruct".into(),
            family: "Qwen".into(),
            format: "GGUF".into(),
            quantization: "Q4_K_M".into(),
            size_mb: 4680,
            min_ram_mb: 12288,
            recommended_for_8gb: false,
            supports_vision: false,
        },
    ];

    all.into_iter().filter(|m| m.min_ram_mb <= total_ram_mb).collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn studio_catalog_has_18_workspaces_and_10_pure_rust() {
        let all = studio_workspaces();
        assert_eq!(all.len(), 18);
        let pure_rust = all.iter().filter(|w| !w.requires_model_download).count();
        assert_eq!(pure_rust, 10);
    }

    #[test]
    fn search_and_ram_filter_work() {
        let hits = search_workspaces("rust");
        assert_eq!(hits.len(), 10);

        let models_8gb = curated_models_for_ram(8192);
        assert!(models_8gb.iter().any(|m| m.id == "gemma-3-4b-it-int4"));
        assert!(!models_8gb.iter().any(|m| m.id == "qwen2.5-7b-q4km"));
    }
}
