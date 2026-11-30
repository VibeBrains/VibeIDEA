// Copyright 2026 VibeBrains. Use of this source code is governed by the GNU AGPL-3.0 license.
package com.vibe.agent.ui

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MarkdownInlineTest {
  @Test
  fun `model output can never become markup — escaping happens first`() {
    // The whole security of this file: an answer containing a tag must render as characters.
    val html = MarkdownInline.toHtml("**важно**: <img src=x onerror=alert(1)>")!!
    assertFalse(html.contains("<img"), html)
    assertTrue(html.contains("&lt;img"), html)
    assertTrue(html.contains("<b>важно</b>"), html)
  }

  @Test
  fun `bold, italic and inline code render`() {
    val html = MarkdownInline.toHtml("**жирный**, *курсив* и `код`")!!
    assertTrue(html.contains("<b>жирный</b>"), html)
    assertTrue(html.contains("<i>курсив</i>"), html)
    assertTrue(html.contains("<code"), html)
  }

  @Test
  fun `emphasis inside backticks stays code, not emphasis`() {
    val html = MarkdownInline.toHtml("`**не жирный**` и **жирный**")!!
    assertTrue(html.contains("**не жирный**"), "внутри кода звёздочки — часть кода: $html")
    assertTrue(html.contains("<b>жирный</b>"), html)
  }

  @Test
  fun `a list becomes a list — an unrendered one reads as a paragraph`() {
    val html = MarkdownInline.toHtml("Шаги:\n- первый\n- второй\n\nдальше")!!
    assertEquals(2, Regex("<li>").findAll(html).count(), html)
    assertTrue(html.contains("<ul"), html)
    assertTrue(html.contains("</ul>"), "список обязан закрыться перед обычным текстом")
  }

  @Test
  fun `a heading becomes bold text, not a browser heading`() {
    // A chat bubble is not a document: <h1> would tower over the conversation around it.
    val html = MarkdownInline.toHtml("## Раздел\nтекст")!!
    assertTrue(html.contains("<b>Раздел</b>"), html)
    assertFalse(html.contains("<h1") || html.contains("<h2"), html)
  }

  @Test
  fun `only safe links become clickable`() {
    val safe = MarkdownInline.toHtml("[док](https://example.com/a) тут")!!
    assertTrue(safe.contains("<a href='https://example.com/a'>док</a>"), safe)

    val unsafe = MarkdownInline.toHtml("[клик](javascript:alert(1)) и **текст**")!!
    assertFalse(unsafe.contains("<a "), "javascript: не должен стать ссылкой: $unsafe")
    assertTrue(unsafe.contains("клик"), unsafe)
  }

  @Test
  fun `plain text is left alone — the HTML view flickers on a streaming answer`() {
    assertNull(MarkdownInline.toHtml("Обычный ответ без разметки."))
    assertNull(MarkdownInline.toHtml("Цена 5 * 3 звёздочки не разметка"))
  }

  @Test
  fun `a huge answer stays plain`() {
    assertNull(MarkdownInline.toHtml("**bold** " + "x".repeat(MarkdownInline.MAX_HTML_CHARS)))
  }

  // --- break opportunities: U+200B is added last, is invisible, and is the only character added ---

  private val zwsp = MarkdownInline.ZERO_WIDTH_SPACE.toString()

  private val longUrl = "https://example.com/a/very/long/path?q=1"

  private val longIdentifier = "veryLongIdentifierNameWithoutSpaces"

  /** Markdown whose prose has both a long URL and a long code span, so both must get breaks. */
  private val breaking = "**Ссылка**: $longUrl и `$longIdentifier`"

  @Test
  fun `a long url and a long code span get break opportunities`() {
    // Without a break the HTML view lays the run out as one line and the right edge of the answer is cut off.
    val html = MarkdownInline.toHtml(breaking)!!

    val urlPart = Regex("https?://\\S+").find(html)!!.value
    assertTrue(urlPart.contains(zwsp), "длинный URL обязан получить точку разрыва: $urlPart")
    assertEquals(longUrl, urlPart.replace(zwsp, ""), "U+200B не меняет видимый текст: $urlPart")

    val codeBody = Regex("<code[^>]*>([^<]*)</code>").find(html)!!.groupValues[1]
    assertTrue(codeBody.contains(zwsp), "длинный inline code тоже: $codeBody")
    assertEquals(longIdentifier, codeBody.replace(zwsp, ""), "U+200B не меняет код: $codeBody")
  }

  @Test
  fun `removing the zero width space gives back the untouched fragment`() {
    // The break pass is purely additive: no character other than U+200B may differ from the markup-only fragment.
    val html = MarkdownInline.toHtml(breaking)!!
    assertTrue(html.contains(zwsp), html)
    assertEquals(
      "<b>Ссылка</b>: $longUrl и <code style='background:#00000018'>$longIdentifier</code><br>",
      html.replace(zwsp, ""),
    )
  }

  @Test
  fun `ordinary russian prose and short tokens are not touched`() {
    // A break buys nothing in prose: `a/b` and `x.kt` must read and compare exactly as written.
    val html = MarkdownInline.toHtml("**Итог**: смотри a/b и `x.kt`, цена 5 * 3.")!!
    assertFalse(html.contains(zwsp), "короткие токены не должны получать U+200B: $html")
    assertTrue(html.contains("a/b"), html)
    assertTrue(html.contains("<code style='background:#00000018'>x.kt</code>"), html)
    assertTrue(html.contains("5 * 3"), html)
  }

  @Test
  fun `generated tags and href carry no zero width space`() {
    // A break inside a tag would corrupt the markup; inside href it would corrupt the link itself.
    val markdown = "**Жирный** [ссылка](https://example.com/a/very/long/path/with/many/segments?q=1&r=2) и `$longIdentifier`"
    val html = MarkdownInline.toHtml(markdown)!!
    assertTrue(html.contains(zwsp), "длинный код обязан получить точку разрыва: $html")

    Regex("<[^>]*>").findAll(html).forEach { tag ->
      assertFalse(tag.value.contains(zwsp), "U+200B попал в тег: ${tag.value}")
    }
    val href = Regex("<a href='([^']*)'>").find(html)?.groupValues?.get(1)
    // `&` was escaped before the link was built, and the entity stays whole inside the attribute.
    assertEquals("https://example.com/a/very/long/path/with/many/segments?q=1&amp;r=2", href)
  }

  @Test
  fun `escaped entities are never split by a break`() {
    // `&lt;` must stay `&lt;` and never become `&l` + `t;`: an entity is one visible character, not eight.
    val html = MarkdownInline.toHtml("**Теги** &lt;T&gt;, &amp; и &nbsp; и `$longIdentifier`")!!
    var seen = 0
    var i = html.indexOf('&')
    while (i >= 0) {
      val semicolon = html.indexOf(';', i)
      assertTrue(semicolon in (i + 1)..(i + 10), "у каждой & обязана быть ; рядом: ${html.substring(i)}")
      val entity = html.substring(i, semicolon + 1)
      assertFalse(entity.contains(zwsp), "U+200B разрезал сущность: $entity")
      seen++
      i = html.indexOf('&', semicolon + 1)
    }
    assertTrue(seen >= 3, "в выводе обязаны остаться сущности: $html")
    assertTrue(html.contains("&amp;lt;"), "исходный &lt; остаётся литералом, а не разметкой: $html")
  }

  @Test
  fun `an escaped tag from a model never becomes live markup`() {
    // Escaping runs first, and the break pass copies entities whole — so nothing a model writes becomes a tag.
    val html = MarkdownInline.toHtml("**Смотри** <img src=x onerror=alert(1)> и <script>alert(2)</script>")!!
    val tags = Regex("<[^>]*>").findAll(html).map { it.value }.toList()
    assertTrue(
      tags.none { it.contains("img", true) || it.contains("script", true) || it.contains("onerror", true) },
      "сгенерированные теги не имеют отношения к ответу модели: $tags",
    )
    assertFalse(html.contains("<img"), html)
    assertTrue(html.contains("&lt;img src=x onerror=alert(1)&gt;"), html)
    assertTrue(html.contains("&lt;script&gt;"), html)
  }
}
