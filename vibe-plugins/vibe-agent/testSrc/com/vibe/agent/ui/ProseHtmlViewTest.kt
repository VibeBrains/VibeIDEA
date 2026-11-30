// Copyright 2026 VibeBrains. Use of this source code is governed by the GNU AGPL-3.0 license.
package com.vibe.agent.ui

import com.intellij.util.ui.JBUI
import java.awt.Color
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The HTML prose of one reply: the height it answers has to be the height of the width it is about to be given
 *
 * A JEditorPane measures the width it already has, and at the first layout it has none, so the view asks a twin sized
 * to the width the row leaves it. A narrower feed wraps the same words into more lines, and a resize measures again
 *
 * The width is the row's own, so what the test compares against is read from the borders the row draws with, not from
 * a second copy of their arithmetic
 */
class ProseHtmlViewTest {
  private val longAnswer = "<html><body style='font-family:sans-serif'>" + "word ".repeat(240) + "</body></html>"

  private fun feed(feedWidth: Int) = ChatFeedMetrics { 1f }.also { it.update(feedWidth) }

  /** What the reply's borders take out of the row: the row's paddings and gutter, then the rule and the gap after it */
  private fun chrome(metrics: ChatFeedMetrics): Int {
    val row = AssistantRowBorder(metrics).getBorderInsets(null)
    val rule = AssistantRuleBorder(metrics) { Color.RED }.getBorderInsets(null)
    return row.left + row.right + rule.left
  }

  /** The room a reply's text gets: what the row leaves, no more than the cap */
  private fun room(metrics: ChatFeedMetrics): Int =
    min(metrics.rowWidth(), JBUI.scale(ChatLayoutSpec.ASSISTANT_MAX_WIDTH)) - chrome(metrics)

  @Test
  fun `one long answer is taller in a narrow feed than in a wide one`() {
    val narrowFeed = feed(300)
    val wideFeed = feed(1000)
    val narrow = ProseHtmlView(longAnswer, narrowFeed).preferredSize
    val wide = ProseHtmlView(longAnswer, wideFeed).preferredSize
    assertEquals(room(narrowFeed), narrow.width, "the narrow reply takes exactly the room its row leaves")
    assertEquals(room(wideFeed), wide.width)
    assertTrue(narrow.width < wide.width, "${narrow.width} is narrower than ${wide.width}")
    assertTrue(narrow.height > wide.height, "the same words take more lines at ${narrow.width}: ${narrow.height} > ${wide.height}")
  }

  @Test
  fun `the next preferred size after the feed changed its width is measured at the new width`() {
    val metrics = feed(1000)
    val view = ProseHtmlView(longAnswer, metrics)
    val wide = view.preferredSize
    assertTrue(metrics.update(360), "a wide feed turning narrow changes the layout")
    val narrow = view.preferredSize
    assertEquals(room(metrics), narrow.width, "the view followed the feed without being rebuilt")
    assertTrue(narrow.width < wide.width)
    assertTrue(narrow.height > wide.height, "narrower is taller: ${narrow.height} > ${wide.height}")
    metrics.update(1000)
    assertEquals(wide, view.preferredSize, "the width it had before measures the same again")
  }

  @Test
  fun `a reply is capped at 720 and pays for its borders out of the row`() {
    val cap = JBUI.scale(ChatLayoutSpec.ASSISTANT_MAX_WIDTH)
    for (feedWidth in listOf(1_000, 1_600, 2_400)) {
      val metrics = feed(feedWidth)
      assertTrue(metrics.rowWidth() > cap, "a feed of $feedWidth leaves more than the cap")
      assertEquals(cap - chrome(metrics), ProseHtmlView(longAnswer, metrics).preferredSize.width,
                   "at $feedWidth the cap decides, less the row's own borders")
    }
    val narrowFeed = feed(500)
    val width = ProseHtmlView(longAnswer, narrowFeed).preferredSize.width
    assertEquals(narrowFeed.rowWidth() - chrome(narrowFeed), width, "below the cap the feed decides")
    assertTrue(width < cap, "$width stays under the cap of $cap")
  }

  /** A width that leaves nothing still asks for a width a text can be laid out at */
  @Test
  fun `a feed too narrow for its own borders still leaves one pixel of prose`() {
    val metrics = feed(1)
    assertTrue(metrics.rowWidth() <= chrome(metrics), "no room is left at all")
    val size = ProseHtmlView(longAnswer, metrics).preferredSize
    assertEquals(1, size.width, "one pixel, never a zero or a negative width")
    assertTrue(size.height > 0, "and the height is still answered")
  }
}
