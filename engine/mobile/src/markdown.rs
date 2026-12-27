//! Streaming-safe Markdown parser, code-block extractor, and sanitizer for
//! on-device LLM chat responses.

use serde::{Deserialize, Serialize};

/// Structural kind of a parsed Markdown block.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, uniffi::Enum)]
pub enum MarkdownBlockKind {
    Heading,
    Paragraph,
    CodeBlock,
    BlockQuote,
    ListItem,
    Table,
    Divider,
}

/// A parsed block ready for lightweight Compose rendering.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct MarkdownBlock {
    pub kind: MarkdownBlockKind,
    pub level: u32,
    pub language: String,
    pub content: String,
    pub is_closed: bool,
}

/// Extracted fenced code snippet from an LLM response.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct CodeSnippet {
    pub index: u32,
    pub language: String,
    pub code: String,
    pub line_count: u32,
    pub is_complete: bool,
}

/// Summary statistics of a Markdown response.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct MarkdownStats {
    pub word_count: u32,
    pub code_block_count: u32,
    pub heading_count: u32,
    pub list_item_count: u32,
    pub has_unclosed_fence: bool,
}

/// Normalizes common fenced code-block language aliases into canonical labels.
pub fn normalize_language_tag(raw: &str) -> String {
    let token = raw.trim().split_whitespace().next().unwrap_or("").to_ascii_lowercase();
    match token.as_str() {
        "rs" | "rust" => "rust",
        "kt" | "kts" | "kotlin" => "kotlin",
        "py" | "python3" | "python" => "python",
        "js" | "mjs" | "cjs" | "javascript" => "javascript",
        "ts" | "tsx" | "typescript" => "typescript",
        "sh" | "bash" | "zsh" | "shell" => "bash",
        "c++" | "cc" | "cxx" | "cpp" => "cpp",
        "yml" | "yaml" => "yaml",
        "md" | "markdown" => "markdown",
        "jsonc" | "json" => "json",
        "sql" => "sql",
        "html" | "htm" => "html",
        "css" => "css",
        "toml" => "toml",
        "xml" => "xml",
        "" => "text",
        other => return other.to_string(),
    }
    .to_string()
}

/// Strips raw HTML tags (such as `<script>` or inline tags) while preserving
/// Markdown syntax and math expressions.
pub fn strip_unsafe_html(input: &str) -> String {
    let mut out = String::with_capacity(input.len());
    let mut chars = input.chars().peekable();
    while let Some(ch) = chars.next() {
        if ch == '<' {
            let mut tag = String::new();
            let mut closed = false;
            while let Some(&next) = chars.peek() {
                if next == '>' {
                    chars.next();
                    closed = true;
                    break;
                }
                if next == '\n' || tag.len() > 64 {
                    break;
                }
                tag.push(next);
                chars.next();
            }
            let trimmed = tag.trim().to_ascii_lowercase();
            let is_html_tag = closed
                && (trimmed.starts_with('/')
                    || trimmed.starts_with("script")
                    || trimmed.starts_with("iframe")
                    || trimmed.starts_with("style")
                    || trimmed.starts_with("img")
                    || trimmed.starts_with("a ")
                    || trimmed.starts_with("div")
                    || trimmed.starts_with("span")
                    || trimmed.starts_with("br"));
            if !is_html_tag {
                out.push('<');
                out.push_str(&tag);
                if closed {
                    out.push('>');
                }
            }
        } else {
            out.push(ch);
        }
    }
    out
}

/// Parses Markdown into structured blocks. Handles incomplete/unclosed fenced
/// code blocks gracefully during live token streaming.
pub fn parse_markdown_blocks(input: &str) -> Vec<MarkdownBlock> {
    let mut blocks = Vec::new();
    let mut para_buf: Vec<String> = Vec::new();
    let mut in_fence = false;
    let mut fence_lang = String::new();
    let mut fence_lines: Vec<String> = Vec::new();
    let mut table_lines: Vec<String> = Vec::new();

    let flush_para = |buf: &mut Vec<String>, out: &mut Vec<MarkdownBlock>| {
        if !buf.is_empty() {
            out.push(MarkdownBlock {
                kind: MarkdownBlockKind::Paragraph,
                level: 0,
                language: String::new(),
                content: buf.join("\n"),
                is_closed: true,
            });
            buf.clear();
        }
    };

    let flush_table = |buf: &mut Vec<String>, out: &mut Vec<MarkdownBlock>| {
        if !buf.is_empty() {
            out.push(MarkdownBlock { kind: MarkdownBlockKind::Table, level: 0, language: String::new(), content: buf.join("\n"), is_closed: true });
            buf.clear();
        }
    };

    for raw_line in input.lines() {
        let trimmed = raw_line.trim();
        if let Some(rest) = trimmed.strip_prefix("```") {
            flush_para(&mut para_buf, &mut blocks);
            flush_table(&mut table_lines, &mut blocks);
            if in_fence {
                blocks.push(MarkdownBlock {
                    kind: MarkdownBlockKind::CodeBlock,
                    level: 0,
                    language: fence_lang.clone(),
                    content: fence_lines.join("\n"),
                    is_closed: true,
                });
                fence_lines.clear();
                fence_lang.clear();
                in_fence = false;
            } else {
                in_fence = true;
                fence_lang = normalize_language_tag(rest);
            }
            continue;
        }

        if in_fence {
            fence_lines.push(raw_line.to_string());
            continue;
        }

        if trimmed.is_empty() {
            flush_para(&mut para_buf, &mut blocks);
            flush_table(&mut table_lines, &mut blocks);
            continue;
        }

        if trimmed.starts_with('|') && trimmed.ends_with('|') && trimmed.len() >= 3 {
            flush_para(&mut para_buf, &mut blocks);
            table_lines.push(trimmed.to_string());
            continue;
        } else {
            flush_table(&mut table_lines, &mut blocks);
        }

        if trimmed == "---" || trimmed == "***" || trimmed == "___" {
            flush_para(&mut para_buf, &mut blocks);
            blocks.push(MarkdownBlock {
                kind: MarkdownBlockKind::Divider,
                level: 0,
                language: String::new(),
                content: String::new(),
                is_closed: true,
            });
            continue;
        }

        if trimmed.starts_with('#') {
            let level = trimmed.chars().take_while(|&c| c == '#').count();
            if level <= 6 && trimmed.chars().nth(level) == Some(' ') {
                flush_para(&mut para_buf, &mut blocks);
                blocks.push(MarkdownBlock {
                    kind: MarkdownBlockKind::Heading,
                    level: level as u32,
                    language: String::new(),
                    content: trimmed[level + 1..].trim().to_string(),
                    is_closed: true,
                });
                continue;
            }
        }

        if let Some(quote) = trimmed.strip_prefix("> ") {
            flush_para(&mut para_buf, &mut blocks);
            blocks.push(MarkdownBlock {
                kind: MarkdownBlockKind::BlockQuote,
                level: 0,
                language: String::new(),
                content: quote.trim().to_string(),
                is_closed: true,
            });
            continue;
        }

        if let Some(item) = strip_list_prefix(trimmed) {
            flush_para(&mut para_buf, &mut blocks);
            let indent = raw_line.chars().take_while(|&c| c == ' ').count() as u32 / 2;
            blocks.push(MarkdownBlock {
                kind: MarkdownBlockKind::ListItem,
                level: indent,
                language: String::new(),
                content: item.to_string(),
                is_closed: true,
            });
            continue;
        }

        para_buf.push(raw_line.to_string());
    }

    flush_para(&mut para_buf, &mut blocks);
    flush_table(&mut table_lines, &mut blocks);

    if in_fence {
        blocks.push(MarkdownBlock {
            kind: MarkdownBlockKind::CodeBlock,
            level: 0,
            language: fence_lang,
            content: fence_lines.join("\n"),
            is_closed: false,
        });
    }

    blocks
}

fn strip_list_prefix(trimmed: &str) -> Option<&str> {
    if let Some(rest) = trimmed.strip_prefix("- ").or_else(|| trimmed.strip_prefix("* ")) {
        return Some(rest.trim());
    }
    let digits = trimmed.chars().take_while(|c| c.is_ascii_digit()).count();
    if digits > 0 {
        let after = &trimmed[digits..];
        if let Some(rest) = after.strip_prefix(". ").or_else(|| after.strip_prefix(") ")) {
            return Some(rest.trim());
        }
    }
    None
}

/// Extracts all fenced code blocks from a Markdown document.
pub fn extract_code_snippets(input: &str) -> Vec<CodeSnippet> {
    let mut out = Vec::new();
    for block in parse_markdown_blocks(input) {
        if block.kind == MarkdownBlockKind::CodeBlock {
            let line_count = if block.content.is_empty() { 0 } else { block.content.lines().count() as u32 };
            out.push(CodeSnippet {
                index: out.len() as u32,
                language: block.language,
                code: block.content,
                line_count,
                is_complete: block.is_closed,
            });
        }
    }
    out
}

/// Converts Markdown into clean plain text suitable for TTS playback or chat
/// history previews.
pub fn markdown_to_plain_text(input: &str, max_chars: u32) -> String {
    let cleaned = strip_unsafe_html(input);
    let mut out = String::with_capacity(cleaned.len().min(max_chars.max(64) as usize));
    let mut in_fence = false;

    for line in cleaned.lines() {
        let trimmed = line.trim();
        if trimmed.starts_with("```") {
            in_fence = !in_fence;
            continue;
        }
        if in_fence || trimmed.is_empty() || trimmed == "---" {
            continue;
        }
        let body = trimmed.trim_start_matches('#').trim_start_matches('>').trim_start_matches("- ").trim_start_matches("* ").trim();
        let plain = body.replace("**", "").replace("__", "").replace('`', "");
        if !plain.is_empty() {
            if !out.is_empty() {
                out.push(' ');
            }
            out.push_str(&plain);
        }
    }

    if max_chars > 0 && out.chars().count() > max_chars as usize {
        let mut truncated: String = out.chars().take(max_chars.saturating_sub(1) as usize).collect();
        truncated.push('…');
        truncated
    } else {
        out
    }
}

/// Computes structural statistics for a Markdown string.
pub fn markdown_stats(input: &str) -> MarkdownStats {
    let blocks = parse_markdown_blocks(input);
    let mut code_block_count = 0u32;
    let mut heading_count = 0u32;
    let mut list_item_count = 0u32;
    let mut has_unclosed_fence = false;

    for b in &blocks {
        match b.kind {
            MarkdownBlockKind::CodeBlock => {
                code_block_count += 1;
                if !b.is_closed {
                    has_unclosed_fence = true;
                }
            }
            MarkdownBlockKind::Heading => heading_count += 1,
            MarkdownBlockKind::ListItem => list_item_count += 1,
            _ => {}
        }
    }

    let word_count = input.split_whitespace().count() as u32;
    MarkdownStats { word_count, code_block_count, heading_count, list_item_count, has_unclosed_fence }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_headings_lists_tables_and_unclosed_fences() {
        let md = "# Title\n\n- Item A\n- Item B\n\n| A | B |\n|---|---|\n| 1 | 2 |\n\n```rs\nfn main() {\n";
        let blocks = parse_markdown_blocks(md);
        assert!(blocks.iter().any(|b| b.kind == MarkdownBlockKind::Heading && b.level == 1));
        assert_eq!(blocks.iter().filter(|b| b.kind == MarkdownBlockKind::ListItem).count(), 2);
        assert!(blocks.iter().any(|b| b.kind == MarkdownBlockKind::Table));
        let code = blocks.iter().find(|b| b.kind == MarkdownBlockKind::CodeBlock).unwrap();
        assert_eq!(code.language, "rust");
        assert!(!code.is_closed);
    }

    #[test]
    fn extracts_code_snippets_and_stats() {
        let md = "Intro\n```py\nprint(1)\nprint(2)\n```\nDone";
        let snippets = extract_code_snippets(md);
        assert_eq!(snippets.len(), 1);
        assert_eq!(snippets[0].language, "python");
        assert_eq!(snippets[0].line_count, 2);
        assert!(snippets[0].is_complete);

        let stats = markdown_stats(md);
        assert_eq!(stats.code_block_count, 1);
        assert!(!stats.has_unclosed_fence);
    }

    #[test]
    fn strips_unsafe_html_and_builds_plain_preview() {
        let raw = "## Hello **Box** <script>alert(1)</script>\n\n- Fast `Rust` core";
        let plain = markdown_to_plain_text(raw, 200);
        assert!(!plain.contains("<script>"));
        assert!(plain.contains("Hello Box"));
        assert!(plain.contains("Fast Rust core"));
    }
}
