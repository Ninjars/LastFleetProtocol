package jez.lastfleetprotocol.prototype.components.game.ui

import kotlin.math.roundToInt

/**
 * Scale a real frame delta by the sim-rate multiplier for the manual tick source
 * (Radar View Phase 1 / U6, R15).
 *
 * The whole sim-rate mechanism is this one multiply: feeding `delta × multiplier`
 * to the engine tick makes every `Dynamic.update` integrate over a larger (4×) or
 * smaller (0.5×) slice with zero per-actor changes. Pulled out of the GameScreen
 * frame loop so the scaling — including the resume-at-current-rate behaviour, which
 * falls out of reading the multiplier fresh each frame — is unit-testable.
 *
 * Rounds to whole milliseconds (the engine's delta unit). Sub-millisecond results
 * round to 0; the caller skips zero-deltas (`tick(0)` is a no-op).
 */
fun scaledTickDelta(frameDeltaMillis: Float, multiplier: Float): Int =
    (frameDeltaMillis * multiplier).roundToInt()
