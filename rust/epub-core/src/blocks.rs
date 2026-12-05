//! 章节 HTML → 内容块。
//!
//! 与 Kotlin `EpubReaderRepository.parseBlocks` 的 legacy 实现逐点对齐：
//! - `script/style/noscript/iframe/object/embed` 整棵子树丢弃；
//! - `img` 在任意深度都产出图片块；
//! - 容器标签（段落、标题、列表、表格、`figure` 等）递归下钻，散落在子元素之间的
//!   文本按出现顺序攒成段落；
//! - 其余行内元素递归拼接纯文本，不做白空格规范化，避免在标签边界凭空插入空格；
//! - 可选清理夹在两个 CJK 字符之间的空格（序列化/标签边界产物）。
//!
//! 使用 `scraper::Html`（底层 html5ever），与 Jsoup 的 HTML5 树构建规则一致。

use scraper::{ElementRef, Html, Node};
use serde::Serialize;

use crate::parse::resolve_path;

/// Rust 侧直接产出的内容块，序列化字段与 Kotlin `NativeBlockJson` 一一对应。
#[derive(Debug, Clone, PartialEq, Eq, Serialize)]
#[serde(tag = "kind", rename_all = "camelCase")]
pub enum NativeBlock {
    Paragraph { text: String },
    Image { path: String, alt: String },
    Heading { level: u32, text: String },
}

pub fn parse_blocks(html: &str, chapter_path: &str, strip_cjk_gaps: bool) -> Vec<NativeBlock> {
    let document = Html::parse_document(html);
    let Some(body) = find_body(&document) else {
        return Vec::new();
    };
    let mut blocks = Vec::new();
    collect_blocks(&body, chapter_path, &mut blocks, strip_cjk_gaps);
    if blocks.is_empty() {
        // 纯文本章节：没有可识别的块结构，退回整体文本，至少正文可读。
        let text = text_content(&body);
        if !text.is_empty() {
            blocks.push(NativeBlock::Paragraph { text });
        }
    }
    blocks
}

fn find_body(document: &Html) -> Option<ElementRef<'_>> {
    document
        .tree
        .root()
        .descendants()
        .find(|node| {
            node.value()
                .as_element()
                .map_or(false, |element| element.name() == "body")
        })
        .and_then(ElementRef::wrap)
}

fn collect_blocks(
    parent: &ElementRef<'_>,
    chapter_path: &str,
    out: &mut Vec<NativeBlock>,
    strip_cjk_gaps: bool,
) {
    let mut pending = String::new();

    for child in parent.children() {
        match child.value() {
            Node::Text(text) => pending.push_str(&normalise_ws(&text.text)),
            Node::Element(element) => {
                let tag = element.name();
                if SKIP_TAGS.contains(&tag) {
                    continue;
                }
                let Some(element_ref) = ElementRef::wrap(child) else {
                    continue;
                };
                match tag {
                    "br" => pending.push(' '),
                    // 分隔线没有对应块类型，直接断开当前段落即可。
                    "hr" => flush(&mut pending, out, strip_cjk_gaps),
                    "img" => {
                        flush(&mut pending, out, strip_cjk_gaps);
                        if let Some(source) = image_source(&element_ref) {
                            out.push(NativeBlock::Image {
                                path: resolve_image(chapter_path, &source),
                                alt: element_ref.attr("alt").unwrap_or_default().to_string(),
                            });
                        }
                    }
                    _ if needs_recursion(&element_ref) => {
                        flush(&mut pending, out, strip_cjk_gaps);
                        collect_blocks(&element_ref, chapter_path, out, strip_cjk_gaps);
                    }
                    _ => pending.push_str(&inline_text(&element_ref)),
                }
            }
            _ => {}
        }
    }
    flush(&mut pending, out, strip_cjk_gaps);
}

fn flush(pending: &mut String, out: &mut Vec<NativeBlock>, strip_cjk_gaps: bool) {
    let collapsed = collapse_ascii_whitespace(pending);
    let text = if strip_cjk_gaps {
        strip_cjk_spaces(&collapsed)
    } else {
        collapsed
    };
    let text = text.trim();
    if !text.is_empty() {
        out.push(NativeBlock::Paragraph {
            text: text.to_string(),
        });
    }
    pending.clear();
}

/// 行内元素的纯文本：递归拼接子节点，不做跨节点空白规范化。
fn inline_text(node: &ElementRef<'_>) -> String {
    let mut text = String::new();
    for child in node.children() {
        match child.value() {
            Node::Text(value) => text.push_str(&normalise_ws(&value.text)),
            Node::Element(element) => {
                if SKIP_TAGS.contains(&element.name()) {
                    continue;
                }
                if let Some(element_ref) = ElementRef::wrap(child) {
                    text.push_str(&inline_text(&element_ref));
                }
            }
            _ => {}
        }
    }
    text
}

/// 是否需要下钻：容器标签、后代含 `img`、或直接子元素里有容器。
fn needs_recursion(node: &ElementRef<'_>) -> bool {
    CONTAINER_TAGS.contains(&node.value().name())
        || node.descendants().any(|child| {
            child
                .value()
                .as_element()
                .map_or(false, |element| element.name() == "img")
        })
        || node.children().any(|child| {
            child
                .value()
                .as_element()
                .map_or(false, |element| CONTAINER_TAGS.contains(&element.name()))
        })
}

/// 图片地址：优先 `src`，懒加载格式回退到 `data-src` / `data-original` / `data-lazy-src`。
fn image_source(node: &ElementRef<'_>) -> Option<String> {
    IMAGE_ATTRS
        .iter()
        .filter_map(|name| node.attr(*name))
        .map(str::trim)
        .find(|value| !value.is_empty() && !value.starts_with("data:"))
        .map(ToOwned::to_owned)
}

/// 图片条目路径：`chapter_path` 已是 zip 根相对全路径，src 相对它归一即可。
fn resolve_image(chapter_path: &str, source: &str) -> String {
    let base = chapter_path.rsplit_once('/').map_or("", |(base, _)| base);
    resolve_path(base, source)
}

/// 纯文本回退：所有文本节点按顺序拼接后压空白。
fn text_content(node: &ElementRef<'_>) -> String {
    let mut raw = String::new();
    collect_text(node, &mut raw);
    collapse_ascii_whitespace(&raw).trim().to_string()
}

fn collect_text(node: &ElementRef<'_>, out: &mut String) {
    for child in node.children() {
        match child.value() {
            Node::Text(value) => out.push_str(&normalise_ws(&value.text)),
            Node::Element(element) => {
                if SKIP_TAGS.contains(&element.name()) {
                    continue;
                }
                if let Some(element_ref) = ElementRef::wrap(child) {
                    collect_text(&element_ref, out);
                }
            }
            _ => {}
        }
    }
}

/// 与 Jsoup `TextNode.text()` / `StringUtil.appendNormalisedWhitespace(..., false)` 对齐：
/// 空白压成单个空格，保留首尾空格（由外层 flush 统一 trim）。
fn normalise_ws(value: &str) -> String {
    let mut out = String::with_capacity(value.len());
    let mut last_was_white = false;
    for c in value.chars() {
        if is_actually_whitespace(c) {
            if !last_was_white {
                out.push(' ');
                last_was_white = true;
            }
        } else if !is_invisible_char(c) {
            out.push(c);
            last_was_white = false;
        }
    }
    out
}

fn is_actually_whitespace(c: char) -> bool {
    matches!(c, ' ' | '\t' | '\n' | '\u{000C}' | '\r' | '\u{00A0}')
}

fn is_invisible_char(c: char) -> bool {
    matches!(c, '\u{200B}' | '\u{00AD}')
}

/// Kotlin `WHITESPACE_RUN = Regex("\\s+")` 的对应实现（Java `\s` 语义）。
fn collapse_ascii_whitespace(value: &str) -> String {
    let mut out = String::with_capacity(value.len());
    let mut last_was_white = false;
    for c in value.chars() {
        if is_ascii_whitespace(c) {
            if !last_was_white {
                out.push(' ');
                last_was_white = true;
            }
        } else {
            out.push(c);
            last_was_white = false;
        }
    }
    out
}

fn is_ascii_whitespace(c: char) -> bool {
    matches!(c, ' ' | '\t' | '\n' | '\u{000B}' | '\u{000C}' | '\r')
}

/// 删除夹在两个 CJK 字符之间的单个空格（`CJK_GAP` 的对应实现）。
fn strip_cjk_spaces(value: &str) -> String {
    let chars: Vec<char> = value.chars().collect();
    let mut out = String::with_capacity(value.len());
    for (index, c) in chars.iter().enumerate() {
        if *c == ' '
            && index > 0
            && index + 1 < chars.len()
            && is_cjk(chars[index - 1])
            && is_cjk(chars[index + 1])
        {
            continue;
        }
        out.push(*c);
    }
    out
}

fn is_cjk(c: char) -> bool {
    matches!(
        c as u32,
        0x3040..=0x30FF
            | 0x3400..=0x4DBF
            | 0x4E00..=0x9FFF
            | 0xF900..=0xFAFF
            | 0xFF00..=0xFFEF
    )
}

const SKIP_TAGS: &[&str] = &["script", "style", "noscript", "iframe", "object", "embed"];

const IMAGE_ATTRS: &[&str] = &["src", "data-src", "data-original", "data-lazy-src"];

/// 与 Kotlin `CONTAINER_TAGS` 保持一致。
const CONTAINER_TAGS: &[&str] = &[
    "p", "div", "section", "article", "main", "aside", "header", "footer", "figure", "figcaption",
    "ul", "ol", "li", "dl", "dt", "dd", "table", "thead", "tbody", "tfoot", "tr", "td", "th",
    "blockquote", "pre", "center", "h1", "h2", "h3", "h4", "h5", "h6", "body",
];

#[cfg(test)]
mod tests {
    use super::*;

    fn paragraphs(blocks: &[NativeBlock]) -> Vec<&str> {
        blocks
            .iter()
            .filter_map(|block| match block {
                NativeBlock::Paragraph { text } => Some(text.as_str()),
                _ => None,
            })
            .collect()
    }

    #[test]
    fn nested_containers_keep_order_and_cjk_gap_setting() {
        let html = r#"<html><body><section><p>中文 <b>强调</b>文字</p><p>English words</p></section></body></html>"#;
        let blocks = parse_blocks(html, "EPUB/text/ch1.xhtml", true);
        assert_eq!(
            blocks,
            vec![
                NativeBlock::Paragraph {
                    text: "中文强调文字".into()
                },
                NativeBlock::Paragraph {
                    text: "English words".into()
                }
            ]
        );

        let kept = parse_blocks(html, "EPUB/text/ch1.xhtml", false);
        assert_eq!(paragraphs(&kept), vec!["中文 强调文字", "English words"]);
    }

    #[test]
    fn images_are_found_inside_nested_wrappers() {
        let html = r#"<html><body><div class="div_image"><figure><img data-src="../images/a.jpg" alt="图1"/><figcaption>说明</figcaption></figure></div></body></html>"#;
        let blocks = parse_blocks(html, "EPUB/text/ch1.xhtml", true);
        assert_eq!(
            blocks,
            vec![
                NativeBlock::Image {
                    path: "EPUB/images/a.jpg".into(),
                    alt: "图1".into()
                },
                NativeBlock::Paragraph {
                    text: "说明".into()
                }
            ]
        );
    }

    #[test]
    fn inline_children_do_not_insert_spaces_at_tag_boundaries() {
        let html = r#"<html><body><p><b>强调</b>与<i>斜体</i></p></body></html>"#;
        let blocks = parse_blocks(html, "EPUB/text/ch1.xhtml", true);
        assert_eq!(paragraphs(&blocks), vec!["强调与斜体"]);
    }

    #[test]
    fn scripts_are_dropped_and_entities_are_decoded() {
        let html = r#"<html><body><script>var x = 1;</script><p>A &amp; B</p></body></html>"#;
        let blocks = parse_blocks(html, "EPUB/text/ch1.xhtml", true);
        assert_eq!(paragraphs(&blocks), vec!["A & B"]);
    }

    #[test]
    fn headings_follow_legacy_paragraph_semantics() {
        let html = r#"<html><body><h1>第一章</h1><p>正文。</p></body></html>"#;
        let blocks = parse_blocks(html, "EPUB/text/ch1.xhtml", true);
        assert_eq!(paragraphs(&blocks), vec!["第一章", "正文。"]);
    }
}
