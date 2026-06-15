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

/**
 * Largest sim-time (ms) a single engine tick is allowed to advance. Per-frame
 * simulation logic — the lead-aim acceleration EMA, turret slew, the bullet's
 * discrete drag integration — is tuned around a ~16 ms (60 fps) frame. Handing it
 * one big delta (e.g. a 4× multiplier turns a 16 ms frame into 64 ms) desyncs
 * those from the bullet/target motion, so turrets fire ahead of or behind the
 * target. 20 ms keeps a normal 60 fps 1× frame a single tick while capping the
 * worst case well below where the desync becomes visible.
 */
const val MAX_TICK_STEP_MILLIS = 20

/**
 * Split one frame's scaled sim delta into a sequence of sub-tick deltas, each
 * `<= maxStepMillis`, summing exactly to [scaledTickDelta]. Emitting them in
 * order advances the same total sim-time as a single big tick but keeps every
 * step near the frame size the simulation is tuned for — so fast-forward is a
 * faithful speed-up of the 1× battle, not a coarser, differently-behaving one.
 * Also hardens against frame-rate dips, which enlarge the delta the same way a
 * multiplier does. Returns an empty list for a sub-millisecond (zero) total; the
 * caller emits nothing (`tick(0)` would be a no-op).
 */
fun simTickDeltas(
    frameDeltaMillis: Float,
    multiplier: Float,
    maxStepMillis: Int = MAX_TICK_STEP_MILLIS,
): List<Int> {
    val total = scaledTickDelta(frameDeltaMillis, multiplier)
    if (total <= 0) return emptyList()
    if (total <= maxStepMillis) return listOf(total)
    // Even split: ceil(total / maxStep) steps, the first `remainder` one ms larger
    // so the sub-ticks sum back to exactly `total` (no sim-time lost to rounding).
    val steps = (total + maxStepMillis - 1) / maxStepMillis
    val base = total / steps
    val remainder = total % steps
    return List(steps) { i -> if (i < remainder) base + 1 else base }
}
