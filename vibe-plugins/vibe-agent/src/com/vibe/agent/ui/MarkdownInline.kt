// Copyright 2026 VibeBrains. Use of this source code is governed by the GNU AGPL-3.0 license.
package com.vibe.agent.ui

/**
 * Renders the prose of an agent message the way it was written: bold, italic, inline code, links,
 * headings and lists — as Swing-flavoured HTML.
 *
 * Models answer in Markdown whether or not anyone asked, so plain text shows `**важно**` with the
 * asterisks and a list as a wall of dashes. Rendering it is not decoration: an unrendered list of
 * steps reads as one paragraph, which is exactly the case where a person misses a step.
 *
 * **Escaping happens FIRST, and that ordering is the security of this file.** Model output is
 * untrusted text: an answer containing `<img src=x onerror=…>` must render as those characters, not
 * as markup Swing's HTML view will try to honour. Markdown is applied only to already-escaped text,
 * so nothing a model writes can become a tag.
 *
 * **Break opportunities are added LAST, to the finished fragment** — see [breakLongRuns]. Swing's
 * HTML 3.2 view has neither `overflow-wrap` nor `word-break`: a URL, an identifier or a code span
 * with no space in it is laid out as ONE line wider than the bubble, and the right edge of the
 * answer is cut off. The feed tracks the viewport width and never scrolls sideways, so the part that
 * did not fit is simply not shown. A zero-width space is the only break opportunity this renderer
 * can hand the view: it draws nothing, it leaves every visible character where it was, and the line
 * breaker wraps on it.
 */
object MarkdownInline {
  /** Prose longer than this is left as plain text: Swing's HTML view gets slow, and a wall of text gains nothing. */
  const val MAX_HTML_CHARS = 20_000

  fun looksLikeMarkdown(text: String): Boolean =
    MARKERS.any { it.containsMatchIn(text) }

  /** @return HTML body (without <html> wrapper), or null when the text is better left plain. */
  fun toHtml(text: String): String? {
    if (text.length > MAX_HTML_CHARS || !looksLikeMarkdown(text)) return null
    val escaped = escape(text)
    val lines = escaped.split("\n")
    val out = StringBuilder()
    var inList = false
    for (raw in lines) {
      val line = raw.trimEnd()
      val bullet = BULLET.find(line)
      val heading = HEADING.find(line)
      when {
        bullet != null -> {
          if (!inList) { out.append("<ul style='margin:2px 0 2px 14px'>"); inList = true }
          out.append("<li>").append(inline(bullet.groupValues[2])).append("</li>")
        }
        heading != null -> {
          if (inList) { out.append("</ul>"); inList = false }
          // Headings are rendered as bold text rather than <h1>: a chat bubble is not a document,
          // and browser heading sizes tower over the surrounding conversation.
          out.append("<p style='margin:6px 0 2px 0'><b>").append(inline(heading.groupValues[2])).append("</b></p>")
        }
        line.isBlank() -> {
          if (inList) { out.append("</ul>"); inList = false } else out.append("<br>")
        }
        else -> {
          if (inList) { out.append("</ul>"); inList = false }
          out.append(inline(line)).append("<br>")
        }
      }
    }
    if (inList) out.append("</ul>")
    return out.toString()
  }

  /** Inline marks inside one already-escaped line. */
  internal fun inline(text: String): String {
    // Code spans are pulled OUT before emphasis runs and put back after. Replacing them in place
    // would not help: the emphasis pass walks the whole string afterwards and would happily turn
    // `**text**` INSIDE a code span into bold — the one thing code formatting promises not to do.
    val spans = ArrayList<String>()
    var result = CODE.replace(text) { match ->
      spans.add(match.groupValues[1])
      CODE_PLACEHOLDER_OPEN + (spans.size - 1) + CODE_PLACEHOLDER_CLOSE
    }
    result = BOLD.replace(result) { "<b>" + it.groupValues[1] + "</b>" }
    result = ITALIC.replace(result) { it.groupValues[1] + "<i>" + it.groupValues[2] + "</i>" }
    result = LINK.replace(result) { match ->
      val label = match.groupValues[1]
      val href = match.groupValues[2]
      // Only http(s) and file links become clickable: `javascript:` in a model's answer is exactly
      // the thing an HTML view must never be handed.
      // Anything else stays as written, brackets included: `arr[0](1)` is code talk, not a link.
      if (SAFE_HREF.matches(href)) "<a href='$href'>$label</a>" else match.value
    }
    spans.forEachIndexed { index, code ->
      result = result.replace(
        CODE_PLACEHOLDER_OPEN + index + CODE_PLACEHOLDER_CLOSE,
        "<code style='background:#00000018'>" + code + "</code>",
      )
    }
    // LAST, on the finished fragment: the markup is already in place, so a break can never land
    // inside a tag, an entity or a placeholder, and code spans — the worst offenders — are already
    // there and get their breaks here too.
    return breakLongRuns(result)
  }

  /**
   * Puts a zero-width space into every run the line breaker would otherwise have to render as one piece.
   *
   * A run is a stretch of the fragment with no whitespace in it. Two rules put a break into it:
   * - after a separator that may safely end a piece — `/`, `\\`, `.`, `-`, `_`, `:`, `=`, `?`, `&`,
   *   `#`, `%`, `@`, `+`, `~`, `|`, `,`, `;`, `(`, `[`, `{` — but only once the piece is long
   *   enough for the break to be a real gain ([MIN_BREAK_RUN]);
   * - with no separator at all, after [HARD_RUN_LIMIT] characters, the only way to make a single
   *   long identifier fit.
   *
   * Tags are copied whole and an entity counts as one visible character, so `&lt;` is never split
   * into `&l` + `t;` and a link's `href` is never touched. The inserted characters are invisible
   * and add nothing to what a person reads; a copy of the text keeps them, which is the price of a
   * view with no other way to wrap.
   */
  internal fun breakLongRuns(html: String): String {
    val out = StringBuilder(html.length + html.length / 8)
    var run = 0
    var i = 0
    while (i < html.length) {
      val c = html[i]
      when {
        c == '<' -> {
          // A tag takes no room of its own: copied whole, and it does not end a run, so a long word
          // split by <b>…</b> is still measured as one word
          val end = html.indexOf('>', i)
          val stop = if (end < 0) html.length else end + 1
          out.append(html, i, stop)
          i = stop
        }
        c == '&' -> {
          // Escaping ran first, so every `&` here opens an entity: it is one character, not eight
          val semicolon = html.indexOf(';', i)
          val stop = if (semicolon > i && semicolon - i <= MAX_ENTITY_CHARS) semicolon + 1 else -1
          if (stop > 0) {
            out.append(html, i, stop)
            i = stop
          }
          else {
            out.append(c)
            i++
          }
          run++
          if (run >= HARD_RUN_LIMIT) { out.append(ZERO_WIDTH_SPACE); run = 0 }
        }
        c.isWhitespace() -> {
          out.append(c)
          run = 0
          i++
        }
        else -> {
          out.append(c)
          run++
          i++
          if (run >= HARD_RUN_LIMIT || (run >= MIN_BREAK_RUN && c in BREAK_AFTER)) {
            out.append(ZERO_WIDTH_SPACE)
            run = 0
          }
        }
      }
    }
    return out.toString()
  }

  internal fun escape(text: String): String = text
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")

  private val MARKERS = listOf(
    Regex("\\*\\*[^*\n]+\\*\\*"),
    Regex("(^|\\s)`[^`\n]+`"),
    Regex("^\\s{0,3}[-*+]\\s+", RegexOption.MULTILINE),
    Regex("^\\s{0,3}#{1,6}\\s+", RegexOption.MULTILINE),
    Regex("\\[[^\\]\n]+]\\([^)\n]+\\)"),
  )
  private val BULLET = Regex("^(\\s{0,3})[-*+]\\s+(.*)$")
  private val HEADING = Regex("^(\\s{0,3}#{1,6})\\s+(.*)$")
  private val CODE = Regex("`([^`\n]+)`")
  private val BOLD = Regex("\\*\\*([^*\n]+)\\*\\*")
  // Emphasis needs flanking like CommonMark: opened after a space or an opening bracket and followed by a word,
  // closed before a space or punctuation. `src/*.kt`, `image/*` and `2 * 3 * 4` are not emphasis and keep their stars.
  private val ITALIC = Regex("(^|[\\s(\\[\"'])\\*([^\\s*](?:[^*\n]*[^\\s*])?)\\*(?=$|[\\s.,;:!?)\\]\"'])")
  private val LINK = Regex("\\[([^\\]\n]+)]\\(([^)\n\\s]+)\\)")
  private val SAFE_HREF = Regex("(?i)(https?://|file:/|mailto:)[^\\s]+")

  // Escaping already ran, so «<» cannot appear in the text — the placeholder cannot collide with
  // anything a model wrote.
  private const val CODE_PLACEHOLDER_OPEN = "\u0000code"
  private const val CODE_PLACEHOLDER_CLOSE = "\u0000"

  /** The only break opportunity Swing's HTML view understands: invisible, and the line breaker wraps on it. */
  internal const val ZERO_WIDTH_SPACE = '\u200B'

  /**
   * A piece shorter than this keeps its line: ordinary prose, `a/b` and short generics must read and
   * compare exactly as written, and a break there would buy nothing.
   */
  private const val MIN_BREAK_RUN = 16

  /** No run goes longer than this without a break, separator or not — this is what makes a long identifier fit. */
  private const val HARD_RUN_LIMIT = 32

  /** `&#123;` is the longest entity the escaper produces; anything longer is not one and is read as text. */
  private const val MAX_ENTITY_CHARS = 10

  /** Separators that may end a piece: a URL, a path or a dotted name wraps after them and still reads right. */
  private val BREAK_AFTER: Set<Char> = setOf(
    '/', '\\', '.', '-', '_', ':', '=', '?', '&', '#', '%', '@', '+', '~', '|', ',', ';', '(', '[', '{',
  )
}
