// Copyright 2026 VibeBrains. Use of this source code is governed by the GNU AGPL-3.0 license.
package com.vibe.agent.ui.composer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame

/**
 * A remembered target survives a rebuild while it is still offered, falls back to the first offer when it is gone,
 * and reports an empty list only after a real choice was made
 * Decided on plain values, so no IDE fixture and no provider catalog are involved
 */
class TargetFallbackTest {
  private data class Target(val provider: String, val label: String = "")

  private val kimi = Target("kimi")
  private val kimiCode = Target("kimi-code")

  private fun resolve(previous: Target?, targets: List<Target>) =
    resolveTarget(previous, targets) { it.provider }

  @Test
  fun `no previous choice picks the first target`() {
    assertEquals(TargetFallback.Initial(kimi), resolve(previous = null, targets = listOf(kimi, kimiCode)))
  }

  @Test
  fun `no previous choice and no targets picks nothing`() {
    val result = resolve(previous = null, targets = emptyList())
    assertNull(assertIs<TargetFallback.Initial<Target>>(result).selected)
  }

  @Test
  fun `a previous choice still listed is kept`() {
    assertEquals(TargetFallback.Kept(kimiCode), resolve(previous = kimiCode, targets = listOf(kimi, kimiCode)))
  }

  @Test
  fun `a kept choice is the rebuilt target under the same id, not the remembered object`() {
    val wasShown = Target("kimi-code", label = "Kimi Code")
    val rebuilt = Target("kimi-code", label = "Kimi Code 2")
    val kept = assertIs<TargetFallback.Kept<Target>>(resolve(previous = wasShown, targets = listOf(kimi, rebuilt)))
    assertSame(rebuilt, kept.selected)
    assertEquals("Kimi Code 2", kept.selected.label)
  }

  @Test
  fun `a previous choice in an empty list leaves nothing selected`() {
    assertEquals(TargetFallback.Empty, resolve(previous = kimi, targets = emptyList()))
  }

  @Test
  fun `a vanished previous choice falls back to the first target`() {
    val result = resolve(previous = kimi, targets = listOf(kimiCode))
    val fellBack = assertIs<TargetFallback.FellBack<Target>>(result)
    assertEquals("kimi", fellBack.previous.provider)
    assertEquals("kimi-code", fellBack.selected.provider)
  }
}
