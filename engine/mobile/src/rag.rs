//! Pure-Rust document chunking and BM25 lexical retrieval for on-device Document Q&A.

use std::collections::{HashMap, HashSet};

const STOPWORDS: &[&str] = &[
    "the", "and", "for", "that", "this", "with", "from", "your", "have", "are", "was", "were",
    "what", "when", "where", "which", "who", "how", "why", "into", "about", "there", "their",
    "they", "them", "been", "being", "will", "would", "could", "should", "can", "not", "but",
    "you", "our", "out", "all", "any", "has", "had", "does", "did",
];

fn tokenize(text: &str) -> Vec<String> {
    let stop: HashSet<&str> = STOPWORDS.iter().copied().collect();
    text.split(|c: char| !c.is_alphanumeric())
        .map(|w| w.to_lowercase())
        .filter(|w| w.len() >= 2 && !stop.contains(w.as_str()))
        .collect()
}

/// Splits raw document text into clean overlapping passages on paragraph/sentence boundaries.
pub fn rag_chunk_document(text: &str, chunk_size: u32, overlap: u32) -> Vec<String> {
    let max_chars = chunk_size.clamp(120, 4000) as usize;
    let step_overlap = (overlap as usize).min(max_chars / 2);

    let cleaned: String = text
        .replace('\r', "\n")
        .lines()
        .map(str::trim)
        .filter(|l| !l.is_empty())
        .collect::<Vec<_>>()
        .join("\n");

    if cleaned.is_empty() {
        return Vec::new();
    }

    let chars: Vec<char> = cleaned.chars().collect();
    let total = chars.len();
    if total <= max_chars {
        return vec![cleaned];
    }

    let mut chunks = Vec::new();
    let mut start = 0usize;
    while start < total {
        let mut end = (start + max_chars).min(total);
        if end < total {
            // Prefer breaking on newline, sentence end, or space near the window end
            let search_floor = start + (max_chars * 2) / 3;
            for pos in (search_floor..end).rev() {
                let ch = chars[pos];
                if ch == '\n' || ch == '.' || ch == '?' || ch == '!' {
                    end = pos + 1;
                    break;
                }
            }
        }
        let slice: String = chars[start..end].iter().collect();
        let trimmed = slice.trim().to_string();
        if !trimmed.is_empty() {
            chunks.push(trimmed);
        }
        if end >= total {
            break;
        }
        start = end.saturating_sub(step_overlap).max(start + 1);
    }
    chunks
}

/// Retrieves the top-K most relevant chunks for a user question using BM25 scoring.
pub fn rag_retrieve_chunks(chunks: &[String], query: &str, top_k: u32) -> Vec<String> {
    if chunks.is_empty() || top_k == 0 {
        return Vec::new();
    }
    let q_tokens = tokenize(query);
    let k = (top_k as usize).min(chunks.len());
    if q_tokens.is_empty() {
        return chunks.iter().take(k).cloned().collect();
    }

    let doc_tokens: Vec<Vec<String>> = chunks.iter().map(|c| tokenize(c)).collect();
    let n_docs = chunks.len() as f32;
    let avg_dl = (doc_tokens.iter().map(|d| d.len()).sum::<usize>() as f32 / n_docs).max(1.0);

    // Document frequency per query term
    let mut df: HashMap<&str, usize> = HashMap::new();
    for qt in &q_tokens {
        if !df.contains_key(qt.as_str()) {
            let count = doc_tokens
                .iter()
                .filter(|d| d.iter().any(|t| t == qt))
                .count();
            df.insert(qt.as_str(), count);
        }
    }

    let k1 = 1.5f32;
    let b = 0.75f32;
    let mut scored: Vec<(usize, f32)> = doc_tokens
        .iter()
        .enumerate()
        .map(|(idx, tokens)| {
            let dl = tokens.len() as f32;
            let mut tf_map: HashMap<&str, usize> = HashMap::new();
            for t in tokens {
                *tf_map.entry(t.as_str()).or_insert(0) += 1;
            }
            let mut score = 0.0f32;
            for qt in &q_tokens {
                let tf = *tf_map.get(qt.as_str()).unwrap_or(&0) as f32;
                if tf > 0.0 {
                    let df_val = *df.get(qt.as_str()).unwrap_or(&0) as f32;
                    let idf = ((n_docs - df_val + 0.5) / (df_val + 0.5) + 1.0).ln();
                    score += idf * (tf * (k1 + 1.0)) / (tf + k1 * (1.0 - b + b * (dl / avg_dl)));
                }
            }
            (idx, score)
        })
        .collect();

    scored.sort_by(|a, b| b.1.partial_cmp(&a.1).unwrap_or(std::cmp::Ordering::Equal));
    scored
        .into_iter()
        .take(k)
        .map(|(idx, _)| chunks[idx].clone())
        .collect()
}

/// Builds a concise grounded prompt combining retrieved document excerpts with the user's question.
pub fn rag_build_qa_prompt(doc_title: &str, excerpts: &[String], question: &str) -> String {
    let mut out = String::new();
    out.push_str("Answer the question using only the document excerpts below. ");
    out.push_str("If the excerpts do not contain the answer, say so clearly.\n\n");
    out.push_str("Document: ");
    out.push_str(doc_title.trim());
    out.push_str("\n\n");
    for (i, ex) in excerpts.iter().enumerate() {
        out.push_str(&format!("[Excerpt {}]\n{}\n\n", i + 1, ex.trim()));
    }
    out.push_str("Question: ");
    out.push_str(question.trim());
    out
}
