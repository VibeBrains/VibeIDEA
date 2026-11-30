// Copyright 2026 VibeBrains. Use of this source code is governed by the GNU AGPL-3.0 license.
package com.vibe.agent.ui.composer

/**
 * What a remembered choice becomes once the list it came from is rebuilt.
 * The first build has nothing remembered; a rebuild keeps the same item when it is still listed, degrades to the
 * first item when it is gone, and reports [Empty] only when something WAS remembered and the list came back empty.
 * With nothing remembered an empty list is [Initial] with a null [Initial.selected]: nothing could have been lost.
 */
internal sealed interface TargetFallback<out T> {
  /** No previous choice; [selected] is the first offer, or null when there is none. */
  data class Initial<T>(val selected: T?) : TargetFallback<T>

  /** The previous choice is still listed under the same id; [selected] is the item of the rebuilt list. */
  data class Kept<T>(val selected: T) : TargetFallback<T>

  /** A previous choice existed but the list came back empty. */
  data object Empty : TargetFallback<Nothing>

  /** The previous choice is gone; the first listed item takes its place. */
  data class FellBack<T>(val previous: T, val selected: T) : TargetFallback<T>
}

/**
 * Chooses what to show for [previous] among [targets], identifying a target by [id].
 * Purely a decision on values: no UI, no providers, no stored state of its own.
 */
internal fun <T> resolveTarget(previous: T?, targets: List<T>, id: (T) -> String): TargetFallback<T> {
  if (previous == null) return TargetFallback.Initial(targets.firstOrNull())
  if (targets.isEmpty()) return TargetFallback.Empty
  val kept = targets.firstOrNull { id(it) == id(previous) }
  return if (kept != null) TargetFallback.Kept(kept) else TargetFallback.FellBack(previous, targets.first())
}
