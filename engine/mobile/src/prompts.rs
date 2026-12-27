//! On-device prompt engineering, multi-family chat-template formatting,
//! token estimation, and context-window budget management.

use serde::{Deserialize, Serialize};

/// Supported local LLM chat template wire formats.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, uniffi::Enum)]
pub enum ChatTemplateFamily {
    Gemma,
    Llama3,
    QwenChatMl,
    Phi3,
    Mistral,
    PlainText,
}

/// Role of a single turn in a local chat transcript.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, uniffi::Enum)]
pub enum ChatRole {
    System,
    User,
    Assistant,
    Tool,
}

/// One message in a conversation history.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct ChatMessage {
    pub role: ChatRole,
    pub content: String,
}

/// Built-in offline Prompt Lab template.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct BuiltInPromptTemplate {
    pub id: String,
    pub title: String,
    pub category: String,
    pub system_prompt: String,
    pub user_prefix: String,
}

/// Result of trimming a conversation to fit inside a model's token budget.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct PromptBudgetReport {
    pub estimated_tokens: u32,
    pub max_tokens: u32,
    pub kept_messages: u32,
    pub dropped_messages: u32,
    pub rendered_prompt: String,
}

/// Detects the appropriate chat template family from a model filename or ID.
pub fn detect_template_family(model_name: &str) -> ChatTemplateFamily {
    let lower = model_name.to_ascii_lowercase();
    if lower.contains("gemma") {
        ChatTemplateFamily::Gemma
    } else if lower.contains("llama-3") || lower.contains("llama3") || lower.contains("llama_3") {
        ChatTemplateFamily::Llama3
    } else if lower.contains("qwen") || lower.contains("smollm") || lower.contains("deepseek") {
        ChatTemplateFamily::QwenChatMl
    } else if lower.contains("phi-3") || lower.contains("phi3") || lower.contains("phi-4") {
        ChatTemplateFamily::Phi3
    } else if lower.contains("mistral") || lower.contains("mixtral") {
        ChatTemplateFamily::Mistral
    } else {
        ChatTemplateFamily::QwenChatMl
    }
}

/// Fast subword-aware token estimator for English, code, and multilingual text.
///
/// Accounts for ASCII words (~1.3 tokens/word), punctuation/operators, and
/// non-ASCII UTF-8 scripts (which typically expand to 1.5–2 tokens per char).
pub fn estimate_token_count(text: &str) -> u32 {
    if text.is_empty() {
        return 0;
    }
    let mut ascii_alnum = 0u32;
    let mut punctuation = 0u32;
    let mut non_ascii = 0u32;
    let mut whitespace_runs = 0u32;
    let mut in_ws = false;

    for ch in text.chars() {
        if ch.is_whitespace() {
            if !in_ws {
                whitespace_runs += 1;
                in_ws = true;
            }
        } else {
            in_ws = false;
            if ch.is_ascii_alphanumeric() {
                ascii_alnum += 1;
            } else if ch.is_ascii_punctuation() {
                punctuation += 1;
            } else {
                non_ascii += 1;
            }
        }
    }

    let alnum_tokens = (ascii_alnum + 3) / 4;
    let punct_tokens = (punctuation * 2 + 2) / 3;
    let unicode_tokens = (non_ascii * 3 + 1) / 2;
    let total = alnum_tokens + punct_tokens + unicode_tokens + (whitespace_runs / 6);
    total.max(1)
}

/// Renders a list of chat messages using the requested wire template and
/// optionally appends the assistant generation prompt.
pub fn render_chat_template(family: ChatTemplateFamily, messages: &[ChatMessage], add_generation_prompt: bool) -> String {
    let mut out = String::with_capacity(messages.iter().map(|m| m.content.len() + 32).sum());
    match family {
        ChatTemplateFamily::Gemma => {
            let mut pending_system = String::new();
            for msg in messages {
                match msg.role {
                    ChatRole::System => {
                        if !pending_system.is_empty() {
                            pending_system.push('\n');
                        }
                        pending_system.push_str(msg.content.trim());
                    }
                    ChatRole::User | ChatRole::Tool => {
                        out.push_str("<start_of_turn>user\n");
                        if !pending_system.is_empty() {
                            out.push_str(&pending_system);
                            out.push_str("\n\n");
                            pending_system.clear();
                        }
                        out.push_str(msg.content.trim());
                        out.push_str("<end_of_turn>\n");
                    }
                    ChatRole::Assistant => {
                        out.push_str("<start_of_turn>model\n");
                        out.push_str(msg.content.trim());
                        out.push_str("<end_of_turn>\n");
                    }
                }
            }
            if !pending_system.is_empty() {
                out.push_str("<start_of_turn>user\n");
                out.push_str(&pending_system);
                out.push_str("<end_of_turn>\n");
            }
            if add_generation_prompt {
                out.push_str("<start_of_turn>model\n");
            }
        }
        ChatTemplateFamily::Llama3 => {
            out.push_str("<|begin_of_text|>");
            for msg in messages {
                let role_str = match msg.role {
                    ChatRole::System => "system",
                    ChatRole::User => "user",
                    ChatRole::Assistant => "assistant",
                    ChatRole::Tool => "ipython",
                };
                out.push_str("<|start_header_id|>");
                out.push_str(role_str);
                out.push_str("<|end_header_id|>\n\n");
                out.push_str(msg.content.trim());
                out.push_str("<|eot_id|>");
            }
            if add_generation_prompt {
                out.push_str("<|start_header_id|>assistant<|end_header_id|>\n\n");
            }
        }
        ChatTemplateFamily::QwenChatMl => {
            for msg in messages {
                let role_str = match msg.role {
                    ChatRole::System => "system",
                    ChatRole::User => "user",
                    ChatRole::Assistant => "assistant",
                    ChatRole::Tool => "tool",
                };
                out.push_str("<|im_start|>");
                out.push_str(role_str);
                out.push('\n');
                out.push_str(msg.content.trim());
                out.push_str("<|im_end|>\n");
            }
            if add_generation_prompt {
                out.push_str("<|im_start|>assistant\n");
            }
        }
        ChatTemplateFamily::Phi3 => {
            for msg in messages {
                let tag = match msg.role {
                    ChatRole::System => "<|system|>",
                    ChatRole::User | ChatRole::Tool => "<|user|>",
                    ChatRole::Assistant => "<|assistant|>",
                };
                out.push_str(tag);
                out.push('\n');
                out.push_str(msg.content.trim());
                out.push_str("<|end|>\n");
            }
            if add_generation_prompt {
                out.push_str("<|assistant|>\n");
            }
        }
        ChatTemplateFamily::Mistral => {
            let mut system_prefix = String::new();
            for msg in messages {
                match msg.role {
                    ChatRole::System => {
                        if !system_prefix.is_empty() {
                            system_prefix.push('\n');
                        }
                        system_prefix.push_str(msg.content.trim());
                    }
                    ChatRole::User | ChatRole::Tool => {
                        out.push_str("[INST] ");
                        if !system_prefix.is_empty() {
                            out.push_str(&system_prefix);
                            out.push_str("\n\n");
                            system_prefix.clear();
                        }
                        out.push_str(msg.content.trim());
                        out.push_str(" [/INST]");
                    }
                    ChatRole::Assistant => {
                        out.push(' ');
                        out.push_str(msg.content.trim());
                        out.push_str("</s> ");
                    }
                }
            }
        }
        ChatTemplateFamily::PlainText => {
            for msg in messages {
                let label = match msg.role {
                    ChatRole::System => "System",
                    ChatRole::User => "User",
                    ChatRole::Assistant => "Assistant",
                    ChatRole::Tool => "Tool",
                };
                out.push_str(label);
                out.push_str(": ");
                out.push_str(msg.content.trim());
                out.push('\n');
            }
            if add_generation_prompt {
                out.push_str("Assistant: ");
            }
        }
    }
    out
}

/// Applies sliding-window pruning to keep the system prompt(s) and the most
/// recent conversation turns within `max_tokens`, then renders the final prompt.
pub fn fit_conversation_to_budget(
    family: ChatTemplateFamily,
    messages: &[ChatMessage],
    max_tokens: u32,
    reserve_output_tokens: u32,
) -> PromptBudgetReport {
    let input_budget = max_tokens.saturating_sub(reserve_output_tokens).max(64);
    let mut system_msgs: Vec<ChatMessage> = Vec::new();
    let mut dialog_msgs: Vec<ChatMessage> = Vec::new();

    for m in messages {
        if m.role == ChatRole::System {
            system_msgs.push(m.clone());
        } else {
            dialog_msgs.push(m.clone());
        }
    }

    let mut used = system_msgs.iter().map(|m| estimate_token_count(&m.content) + 6).sum::<u32>();
    let mut kept_dialog_rev: Vec<ChatMessage> = Vec::new();

    for msg in dialog_msgs.iter().rev() {
        let cost = estimate_token_count(&msg.content) + 6;
        if used + cost <= input_budget || kept_dialog_rev.is_empty() {
            used += cost;
            kept_dialog_rev.push(msg.clone());
        } else {
            break;
        }
    }

    kept_dialog_rev.reverse();
    let dropped_messages = dialog_msgs.len().saturating_sub(kept_dialog_rev.len()) as u32;

    let mut combined = system_msgs;
    combined.extend(kept_dialog_rev);
    let kept_messages = combined.len() as u32;
    let rendered_prompt = render_chat_template(family, &combined, true);
    let estimated_tokens = estimate_token_count(&rendered_prompt);

    PromptBudgetReport { estimated_tokens, max_tokens, kept_messages, dropped_messages, rendered_prompt }
}

/// Returns curated offline Prompt Lab templates bundled inside the Rust core.
pub fn builtin_prompt_templates() -> Vec<BuiltInPromptTemplate> {
    vec![
        BuiltInPromptTemplate {
            id: "concise_summary".to_string(),
            title: "Concise Summary".to_string(),
            category: "Writing".to_string(),
            system_prompt: "Summarize the provided text in 3-5 crisp bullet points. Preserve exact numbers, dates, and names.".to_string(),
            user_prefix: "Summarize:\n\n".to_string(),
        },
        BuiltInPromptTemplate {
            id: "code_review".to_string(),
            title: "Code Audit & Fix".to_string(),
            category: "Coding".to_string(),
            system_prompt: "You are a senior systems engineer. Identify bugs, edge cases, and performance bottlenecks, then provide a clean fix."
                .to_string(),
            user_prefix: "Review this code:\n\n".to_string(),
        },
        BuiltInPromptTemplate {
            id: "json_extractor".to_string(),
            title: "Structured JSON Extractor".to_string(),
            category: "Data".to_string(),
            system_prompt: "Extract entities and key-value facts strictly as valid JSON without markdown commentary.".to_string(),
            user_prefix: "Extract JSON from:\n\n".to_string(),
        },
        BuiltInPromptTemplate {
            id: "study_notes".to_string(),
            title: "Exam Revision Sheet".to_string(),
            category: "Study".to_string(),
            system_prompt: "Convert the topic into high-yield revision notes with key formulas, definitions, and 3 quick self-test questions."
                .to_string(),
            user_prefix: "Create study notes for:\n\n".to_string(),
        },
        BuiltInPromptTemplate {
            id: "offline_translator".to_string(),
            title: "Natural Translator".to_string(),
            category: "Language".to_string(),
            system_prompt: "Translate naturally while preserving tone, idioms, and technical terms. Output only the translation.".to_string(),
            user_prefix: "Translate:\n\n".to_string(),
        },
        BuiltInPromptTemplate {
            id: "shell_debugger".to_string(),
            title: "Terminal Error Explainer".to_string(),
            category: "Coding".to_string(),
            system_prompt: "Diagnose the root cause of the terminal or compiler error in 2 sentences and provide the exact fix command.".to_string(),
            user_prefix: "Diagnose this error:\n\n".to_string(),
        },
    ]
}

/// Substitutes `{{key}}` variables inside a prompt template safely.
pub fn interpolate_template(template: &str, vars_json: &str) -> String {
    let Ok(serde_json::Value::Object(map)) = serde_json::from_str::<serde_json::Value>(vars_json) else {
        return template.to_string();
    };
    let mut out = template.to_string();
    for (k, v) in map {
        let placeholder = format!("{{{{{}}}}}", k);
        let replacement = match v {
            serde_json::Value::String(s) => s,
            other => other.to_string(),
        };
        out = out.replace(&placeholder, &replacement);
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn detects_model_families_accurately() {
        assert_eq!(detect_template_family("gemma-3-4b-it-q4.task"), ChatTemplateFamily::Gemma);
        assert_eq!(detect_template_family("Llama-3.2-3B-Instruct-Q4_K_M.gguf"), ChatTemplateFamily::Llama3);
        assert_eq!(detect_template_family("Qwen2.5-3B-Instruct-Q4_K_M.gguf"), ChatTemplateFamily::QwenChatMl);
        assert_eq!(detect_template_family("Phi-3.5-mini-instruct.gguf"), ChatTemplateFamily::Phi3);
    }

    #[test]
    fn renders_gemma_and_llama3_templates() {
        let msgs = vec![
            ChatMessage { role: ChatRole::System, content: "Be concise.".into() },
            ChatMessage { role: ChatRole::User, content: "Hello!".into() },
        ];
        let gemma = render_chat_template(ChatTemplateFamily::Gemma, &msgs, true);
        assert!(gemma.contains("<start_of_turn>user\nBe concise.\n\nHello!<end_of_turn>"));
        assert!(gemma.ends_with("<start_of_turn>model\n"));

        let llama = render_chat_template(ChatTemplateFamily::Llama3, &msgs, true);
        assert!(llama.starts_with("<|begin_of_text|>"));
        assert!(llama.contains("<|start_header_id|>system<|end_header_id|>"));
        assert!(llama.ends_with("<|start_header_id|>assistant<|end_header_id|>\n\n"));
    }

    #[test]
    fn budget_pruner_preserves_system_and_latest_turns() {
        let msgs = vec![
            ChatMessage { role: ChatRole::System, content: "System rule.".into() },
            ChatMessage { role: ChatRole::User, content: "Old message ".repeat(120) },
            ChatMessage { role: ChatRole::Assistant, content: "Old reply ".repeat(120) },
            ChatMessage { role: ChatRole::User, content: "Newest question?".into() },
        ];
        let report = fit_conversation_to_budget(ChatTemplateFamily::QwenChatMl, &msgs, 220, 64);
        assert!(report.dropped_messages >= 1);
        assert!(report.rendered_prompt.contains("System rule."));
        assert!(report.rendered_prompt.contains("Newest question?"));
    }

    #[test]
    fn template_interpolation_replaces_placeholders() {
        let out = interpolate_template("Hello {{name}}, target={{lang}}", r#"{"name":"Box","lang":"Rust"}"#);
        assert_eq!(out, "Hello Box, target=Rust");
    }
}
