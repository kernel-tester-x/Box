//! Pure-Rust local chat session search (BM25), transcript export (Markdown/JSON),
//! auto-titling, and conversation analytics.

use serde::{Deserialize, Serialize};
use std::collections::{HashMap, HashSet};

/// A single turn stored in a local Box session.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct SessionTurn {
    pub role: String,
    pub text: String,
    pub timestamp_ms: u64,
    pub latency_ms: u32,
}

/// A local conversation session record.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct SessionRecord {
    pub id: String,
    pub title: String,
    pub model_name: String,
    pub created_at_ms: u64,
    pub turns: Vec<SessionTurn>,
}

/// Ranked BM25 search hit across local sessions.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize, uniffi::Record)]
pub struct SessionSearchHit {
    pub session_id: String,
    pub title: String,
    pub score: f32,
    pub snippet: String,
    pub matched_turn_index: u32,
}

/// Aggregated statistics for a session.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct SessionAnalytics {
    pub turn_count: u32,
    pub user_turns: u32,
    pub assistant_turns: u32,
    pub total_words: u32,
    pub avg_assistant_latency_ms: u32,
}

/// Export format for local transcripts.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, uniffi::Enum)]
pub enum ExportFormat {
    Markdown,
    Json,
    PlainText,
}

fn tokenize(text: &str) -> Vec<String> {
    let mut out = Vec::new();
    let mut cur = String::new();
    for ch in text.chars() {
        if ch.is_alphanumeric() {
            for lc in ch.to_lowercase() {
                cur.push(lc);
            }
        } else if !cur.is_empty() {
            if cur.len() >= 2 {
                out.push(std::mem::take(&mut cur));
            } else {
                cur.clear();
            }
        }
    }
    if cur.len() >= 2 {
        out.push(cur);
    }
    out
}

/// Generates a crisp 4–7 word title from the first user prompt.
pub fn derive_session_title(first_user_message: &str, max_chars: u32) -> String {
    let cleaned = first_user_message.replace(['\n', '\r', '\t'], " ");
    let words: Vec<&str> = cleaned.split_whitespace().take(8).collect();
    if words.is_empty() {
        return "New Chat".to_string();
    }
    let joined = words.join(" ");
    let limit = max_chars.clamp(16, 80) as usize;
    if joined.chars().count() <= limit {
        joined
    } else {
        let mut s: String = joined.chars().take(limit.saturating_sub(1)).collect();
        s.push('…');
        s
    }
}

/// Searches local sessions using Okapi BM25 with title boost and returns the
/// top-`limit` hits with contextual snippets.
pub fn search_sessions_bm25(sessions: &[SessionRecord], query: &str, limit: u32) -> Vec<SessionSearchHit> {
    let q_terms = tokenize(query);
    if q_terms.is_empty() || sessions.is_empty() || limit == 0 {
        return Vec::new();
    }

    let n = sessions.len() as f32;
    let mut doc_tokens: Vec<Vec<String>> = Vec::with_capacity(sessions.len());
    let mut df: HashMap<String, u32> = HashMap::new();

    for s in sessions {
        let mut combined = tokenize(&s.title);
        // Weight title tokens twice for stronger title recall.
        combined.extend(tokenize(&s.title));
        for t in &s.turns {
            combined.extend(tokenize(&t.text));
        }
        let uniq: HashSet<&String> = combined.iter().collect();
        for term in uniq {
            *df.entry(term.clone()).or_insert(0) += 1;
        }
        doc_tokens.push(combined);
    }

    let avg_dl = (doc_tokens.iter().map(|d| d.len()).sum::<usize>() as f32 / n).max(1.0);
    let k1 = 1.5f32;
    let b = 0.75f32;

    let mut hits = Vec::new();
    for (idx, s) in sessions.iter().enumerate() {
        let tokens = &doc_tokens[idx];
        if tokens.is_empty() {
            continue;
        }
        let dl = tokens.len() as f32;
        let mut tf_map: HashMap<&str, u32> = HashMap::new();
        for tok in tokens {
            *tf_map.entry(tok.as_str()).or_insert(0) += 1;
        }

        let mut score = 0.0f32;
        for qt in &q_terms {
            if let Some(&tf) = tf_map.get(qt.as_str()) {
                let doc_freq = *df.get(qt).unwrap_or(&0) as f32;
                let idf = ((n - doc_freq + 0.5) / (doc_freq + 0.5) + 1.0).ln().max(0.0);
                let tf_f = tf as f32;
                let denom = tf_f + k1 * (1.0 - b + b * (dl / avg_dl));
                score += idf * ((tf_f * (k1 + 1.0)) / denom);
            }
        }

        if score > 0.0 {
            let (turn_idx, snippet) = best_turn_snippet(s, &q_terms);
            hits.push(SessionSearchHit { session_id: s.id.clone(), title: s.title.clone(), score, snippet, matched_turn_index: turn_idx });
        }
    }

    hits.sort_by(|a, b| b.score.total_cmp(&a.score));
    hits.truncate(limit as usize);
    hits
}

fn best_turn_snippet(session: &SessionRecord, q_terms: &[String]) -> (u32, String) {
    let mut best_idx = 0u32;
    let mut best_overlap = 0usize;
    let mut best_text = session.title.as_str();

    for (i, turn) in session.turns.iter().enumerate() {
        let lower = turn.text.to_ascii_lowercase();
        let overlap = q_terms.iter().filter(|t| lower.contains(t.as_str())).count();
        if overlap > best_overlap {
            best_overlap = overlap;
            best_idx = i as u32;
            best_text = turn.text.as_str();
        }
    }

    let compact = best_text.replace(['\n', '\r'], " ");
    let snippet = if compact.chars().count() > 140 {
        let mut s: String = compact.chars().take(139).collect();
        s.push('…');
        s
    } else {
        compact
    };
    (best_idx, snippet)
}

/// Computes turn counts, word count, and average assistant latency for a session.
pub fn compute_session_analytics(session: &SessionRecord) -> SessionAnalytics {
    let mut user_turns = 0u32;
    let mut assistant_turns = 0u32;
    let mut total_words = 0u32;
    let mut latency_sum = 0u64;
    let mut latency_count = 0u64;

    for t in &session.turns {
        total_words += t.text.split_whitespace().count() as u32;
        if t.role.eq_ignore_ascii_case("user") {
            user_turns += 1;
        } else if t.role.eq_ignore_ascii_case("assistant") || t.role.eq_ignore_ascii_case("model") {
            assistant_turns += 1;
            if t.latency_ms > 0 {
                latency_sum += t.latency_ms as u64;
                latency_count += 1;
            }
        }
    }

    let avg_assistant_latency_ms = if latency_count > 0 { (latency_sum / latency_count) as u32 } else { 0 };

    SessionAnalytics { turn_count: session.turns.len() as u32, user_turns, assistant_turns, total_words, avg_assistant_latency_ms }
}

/// Exports a local session into Markdown, pretty JSON, or plain text.
pub fn export_session(session: &SessionRecord, format: ExportFormat) -> String {
    match format {
        ExportFormat::Json => serde_json::to_string_pretty(session).unwrap_or_else(|_| "{}".to_string()),
        ExportFormat::Markdown => {
            let mut out = String::new();
            out.push_str("# ");
            out.push_str(&session.title);
            out.push_str("\n\n");
            out.push_str("- **Model**: ");
            out.push_str(&session.model_name);
            out.push('\n');
            out.push_str("- **Session ID**: `");
            out.push_str(&session.id);
            out.push_str("`\n\n");
            for turn in &session.turns {
                let heading = if turn.role.eq_ignore_ascii_case("user") { "User" } else { "Box Assistant" };
                out.push_str("## ");
                out.push_str(heading);
                out.push_str("\n\n");
                out.push_str(turn.text.trim());
                out.push_str("\n\n");
            }
            out
        }
        ExportFormat::PlainText => {
            let mut out = format!("{} [{}]\n\n", session.title, session.model_name);
            for turn in &session.turns {
                out.push_str(&turn.role.to_uppercase());
                out.push_str(": ");
                out.push_str(turn.text.trim());
                out.push_str("\n\n");
            }
            out
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn sample_sessions() -> Vec<SessionRecord> {
        vec![
            SessionRecord {
                id: "s1".into(),
                title: "Moto G45 120Hz tuning".into(),
                model_name: "gemma-3-4b".into(),
                created_at_ms: 1000,
                turns: vec![
                    SessionTurn { role: "user".into(), text: "How many threads for Snapdragon 6s Gen 3?".into(), timestamp_ms: 1001, latency_ms: 0 },
                    SessionTurn {
                        role: "assistant".into(),
                        text: "Use 4 CPU threads with mmap enabled and 28ms token coalescing.".into(),
                        timestamp_ms: 1002,
                        latency_ms: 420,
                    },
                ],
            },
            SessionRecord {
                id: "s2".into(),
                title: "Rust UniFFI guide".into(),
                model_name: "qwen-2.5-3b".into(),
                created_at_ms: 2000,
                turns: vec![SessionTurn {
                    role: "user".into(),
                    text: "Generate Kotlin bindings for libbox_engine.so".into(),
                    timestamp_ms: 2001,
                    latency_ms: 0,
                }],
            },
        ]
    }

    #[test]
    fn bm25_ranks_relevant_session_first() {
        let hits = search_sessions_bm25(&sample_sessions(), "Snapdragon threads mmap", 5);
        assert_eq!(hits.len(), 1);
        assert_eq!(hits[0].session_id, "s1");
        assert!(hits[0].score > 0.0);
    }

    #[test]
    fn analytics_and_exports_work() {
        let sessions = sample_sessions();
        let stats = compute_session_analytics(&sessions[0]);
        assert_eq!(stats.turn_count, 2);
        assert_eq!(stats.user_turns, 1);
        assert_eq!(stats.assistant_turns, 1);
        assert_eq!(stats.avg_assistant_latency_ms, 420);

        let md = export_session(&sessions[0], ExportFormat::Markdown);
        assert!(md.contains("# Moto G45 120Hz tuning"));
        assert!(md.contains("## Box Assistant"));

        let json = export_session(&sessions[0], ExportFormat::Json);
        assert!(json.contains("\"model_name\": \"gemma-3-4b\""));
    }

    #[test]
    fn derives_clean_title() {
        let title = derive_session_title("Explain\n\thow 16 KB ELF alignment works on Android 15 devices", 36);
        assert!(title.starts_with("Explain how 16 KB"));
        assert!(title.chars().count() <= 36);
    }
}
