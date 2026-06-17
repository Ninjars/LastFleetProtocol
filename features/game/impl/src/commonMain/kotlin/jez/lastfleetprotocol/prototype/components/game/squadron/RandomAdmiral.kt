package jez.lastfleetprotocol.prototype.components.game.squadron

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.utils.centroidOrNull
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * The enemy-side admiral (R14, R4). Drives every enemy [Squadron] with an
 * **aggression-weighted random order stream at randomised intervals**, manufacturing
 * readable forward pressure so the player always has a developing situation to react to.
 *
 * This is **not** intent modelling — there is no plan to read. Forward momentum (advance /
 * reposition-forward / commit / close-the-range) is what makes a situation *punishable*, so
 * the order distribution is deliberately skewed toward closing verbs over hold/withdraw.
 *
 * ## Design — pure, testable, deterministic
 *
 * The admiral is a plain class (not a Kubriko actor): it takes its squadrons, a [Random], the
 * opposing reference for "forward", and `deltaMs` per [tick]. The `GameStateManager` glue feeds
 * it the enemy squadrons + the live player anchors each frame and the admiral only *produces*
 * orders on the [Squadron]s — the per-frame squadron tick (Unit 4) executes them. This keeps the
 * whole order-generation policy unit-testable over a fixed seed with no Kubriko harness
 * ([RandomAdmiralTests]).
 *
 * **Determinism (Kubriko constraint):** the randomness is seeded ([Random] passed in), never
 * `Math.random()` / `Random.Default` / wall-clock. Same seed + same tick stream ⇒ identical
 * order stream across Android + Desktop.
 *
 * ## Guard (R14, asymmetric with the player's free re-order R13)
 *
 * A **committed** squadron is never re-ordered until its manoeuvre completes: the admiral skips
 * any squadron whose [SquadronState] is [SquadronState.Committed]. The committed squadron stays
 * committed until something else moves it out of that state (its own later Withdraw, member
 * attrition). This is the only guard built in Phase 2; richer guards (e.g.
 * don't-withdraw-a-winning-squadron) are deferred (tuned in play).
 *
 * ## Randomised intervals
 *
 * Each squadron carries its own next-order delay drawn from [IntervalRangeMs]; the admiral
 * accumulates `deltaMs` per squadron and only issues when that squadron's timer elapses, then
 * draws a fresh delay. Because each squadron's first delay is drawn independently from the seed,
 * squadrons **stagger** rather than all firing on the same frame.
 *
 * @param random seeded source of all decisions (interval draws + weighted order picks).
 * @param intervalRangeMs the `[min, max]` order-cadence band per squadron. **Tunable.**
 * @param weights the aggression-weighted order distribution. **Tunable.**
 * @param mode pure-random vs aggression-weighted picking — the U10 ablation lever (cheap seam).
 */
class RandomAdmiral(
    private val random: Random = Random(DEFAULT_SEED),
    private val intervalRangeMs: IntervalRangeMs = IntervalRangeMs.Default,
    private val weights: OrderWeights = OrderWeights.Aggressive,
    private val mode: Mode = Mode.AGGRESSION_WEIGHTED,
) {

    /**
     * U10 ablation lever. [AGGRESSION_WEIGHTED] uses [weights]; [PURE_RANDOM] picks every
     * verb/posture with equal probability — the baseline the playtest contrasts against to
     * attribute "forward pressure" to the weighting rather than to randomness alone.
     */
    enum class Mode { AGGRESSION_WEIGHTED, PURE_RANDOM }

    /** Per-squadron countdown to the next order, in milliseconds. Keyed by `squadronId`. */
    private val timers = HashMap<String, Float>()

    /** Set true once a squadron's first interval is seeded, so a fresh squadron staggers in. */
    private val seeded = HashSet<String>()

    /**
     * Per-squadron elapsed time (ms) spent continuously in [SquadronState.Committed]. Reset to 0
     * the moment a squadron is observed *not* committed. Drives the bounded max-commit window
     * (A3): [SquadronState.Committed] is terminal, so without this an enemy squadron could lock
     * Committed forever and never be re-tasked.
     */
    private val committedElapsedMs = HashMap<String, Float>()

    /**
     * Advance the admiral one frame over [squadrons].
     *
     * [opposingAnchors] are the live player-side squadron anchors (centroids); their mean is the
     * "forward" reference the admiral skews movement toward. Pass an empty list if the player side
     * has no live anchor this frame — the admiral then falls back to verbs that need no target
     * (Hold / Engage) so it never issues a malformed movement order.
     *
     * Eliminated squadrons receive no orders; committed squadrons are skipped (the guard). Every
     * other squadron has its timer advanced by [deltaMs]; when it elapses, the admiral issues a
     * weighted order and draws a fresh interval. Allocation-light in the steady state (the only
     * allocations are the issued order objects on a firing frame).
     */
    fun tick(squadrons: List<Squadron>, opposingAnchors: List<SceneOffset>, deltaMs: Int) {
        if (squadrons.isEmpty()) return
        val opposingCentroid = opposingAnchors.centroidOrNull()
        val dt = deltaMs.toFloat()
        for (squadron in squadrons) {
            val id = squadron.squadronId

            // Eliminated squadrons get no orders and hold no timer.
            if (squadron.isEliminated()) {
                timers.remove(id)
                seeded.remove(id)
                committedElapsedMs.remove(id)
                continue
            }

            // First sight of this squadron: seed an independent initial delay so squadrons
            // stagger instead of all firing on frame one.
            if (seeded.add(id)) {
                timers[id] = drawInterval()
            }

            // The committed-guard (R14): do not re-order a committed squadron *within* the
            // bounded max-commit window. Committed is a terminal SquadronState, so without an
            // upper bound a committed enemy squadron would never be re-tasked (A3). We track how
            // long it has been committed and, once it exceeds MAX_COMMITTED_MS, allow a fresh
            // order so the admiral keeps generating forward pressure. The window resets whenever
            // the squadron is observed leaving Committed.
            if (squadron.state == SquadronState.Committed) {
                val committedFor = (committedElapsedMs[id] ?: 0f) + dt
                committedElapsedMs[id] = committedFor
                if (committedFor < MAX_COMMITTED_MS) {
                    // Within window: hold the guard, but let the order timer run down (clamped at
                    // 0) so it fires promptly once its manoeuvre completes / it un-commits.
                    timers[id] = (timers.getValue(id) - dt).coerceAtLeast(0f)
                    continue
                }
                // Past the window: re-task. Fall through to the normal timer/issue path below,
                // and reset the commit window so the next commit starts a fresh window.
                committedElapsedMs[id] = 0f
            } else {
                // Not committed this frame: reset the commit window.
                committedElapsedMs.remove(id)
            }

            val remaining = timers.getValue(id) - dt
            if (remaining > 0f) {
                timers[id] = remaining
                continue
            }

            // Timer elapsed — issue a weighted order, then re-arm with a fresh interval.
            issueOrderFor(squadron, opposingCentroid)
            timers[id] = drawInterval()
        }
    }

    /** Draw a per-squadron interval from the configured band. */
    private fun drawInterval(): Float {
        val min = intervalRangeMs.min
        val max = intervalRangeMs.max
        if (max <= min) return min.toFloat()
        return random.nextInt(min, max).toFloat()
    }

    /**
     * Pick and issue one order for [squadron], skewed forward toward [opposingCentroid]. Posture
     * (R6) is also (re-)rolled here so committed squadrons close in with a weighted Orbit/Chase ×
     * Effective/Close standing posture; the posture persists across later movement re-orders (the
     * carry-over table) until the next time this squadron fires.
     */
    private fun issueOrderFor(squadron: Squadron, opposingCentroid: SceneOffset?) {
        // Set the standing posture first so a subsequent Engage commits with it already in place.
        squadron.setPosture(pickPosture())

        val anchor = squadron.anchor()
        val verb = pickVerb()
        val order = materialise(verb, anchor, opposingCentroid)
        squadron.issue(order)
    }

    /** Resolve an abstract [Verb] into a concrete [SquadronOrder] using live geometry. */
    private fun materialise(verb: Verb, anchor: SceneOffset?, opposingCentroid: SceneOffset?): SquadronOrder =
        when (verb) {
            Verb.HOLD -> SquadronOrder.Hold
            Verb.ENGAGE -> SquadronOrder.Engage
            Verb.ADVANCE_TO_ENEMY ->
                if (opposingCentroid != null) SquadronOrder.Advance.ToEnemy(opposingCentroid)
                // No enemy reference — closing is meaningless; commit on the current ground instead.
                else SquadronOrder.Engage
            Verb.REPOSITION_FORWARD -> {
                val point = forwardPoint(anchor, opposingCentroid)
                if (point != null) SquadronOrder.Reposition(point) else SquadronOrder.Engage
            }
            Verb.WITHDRAW -> {
                val dir = awayDirection(anchor, opposingCentroid)
                if (dir != null) SquadronOrder.Withdraw(dir) else SquadronOrder.Hold
            }
        }

    /**
     * A point part-way from [anchor] toward [opposingCentroid] ([REPOSITION_FORWARD_FRACTION] of
     * the gap) — a forward bound rather than a charge all the way onto the enemy, so a
     * reposition-forward reads as pressure, not a suicide rush. Null when either reference is
     * absent or the squadron already sits on the enemy.
     */
    private fun forwardPoint(anchor: SceneOffset?, opposingCentroid: SceneOffset?): SceneOffset? {
        if (anchor == null || opposingCentroid == null) return null
        val dx = opposingCentroid.x.raw - anchor.x.raw
        val dy = opposingCentroid.y.raw - anchor.y.raw
        if (dx == 0f && dy == 0f) return null
        return SceneOffset(
            (anchor.x.raw + dx * REPOSITION_FORWARD_FRACTION).sceneUnit,
            (anchor.y.raw + dy * REPOSITION_FORWARD_FRACTION).sceneUnit,
        )
    }

    /**
     * A fixed-magnitude offset vector pointing **away** from [opposingCentroid] (the Withdraw
     * direction; magnitude [WITHDRAW_DISTANCE_M]). Null when there is no anchor/enemy reference.
     */
    private fun awayDirection(anchor: SceneOffset?, opposingCentroid: SceneOffset?): SceneOffset? {
        if (anchor == null || opposingCentroid == null) return null
        val dx = anchor.x.raw - opposingCentroid.x.raw
        val dy = anchor.y.raw - opposingCentroid.y.raw
        val len = sqrt(dx * dx + dy * dy)
        if (len == 0f) return null
        val scale = WITHDRAW_DISTANCE_M / len
        return SceneOffset((dx * scale).sceneUnit, (dy * scale).sceneUnit)
    }

    /** Abstract forward-leaning movement vocabulary the admiral draws from. */
    private enum class Verb { ADVANCE_TO_ENEMY, REPOSITION_FORWARD, ENGAGE, HOLD, WITHDRAW }

    /** Pick a verb — weighted by [weights] in aggression mode, uniform in pure-random mode. */
    private fun pickVerb(): Verb = when (mode) {
        Mode.AGGRESSION_WEIGHTED -> weightedPick(
            Verb.ADVANCE_TO_ENEMY to weights.advanceToEnemy,
            Verb.REPOSITION_FORWARD to weights.repositionForward,
            Verb.ENGAGE to weights.engage,
            Verb.HOLD to weights.hold,
            Verb.WITHDRAW to weights.withdraw,
        )
        Mode.PURE_RANDOM -> Verb.entries[random.nextInt(Verb.entries.size)]
    }

    /**
     * Pick a standing posture. Aggression-weighted toward Chase + Close (press the attack);
     * uniform in pure-random mode.
     */
    private fun pickPosture(): EngagementPosture = when (mode) {
        Mode.AGGRESSION_WEIGHTED -> {
            val movement = weightedPick(
                MovementBehaviour.Chase to weights.chase,
                MovementBehaviour.Orbit to weights.orbit,
            )
            val range = weightedPick(
                EngagementRange.Close to weights.close,
                EngagementRange.Effective to weights.effective,
            )
            EngagementPosture(movement, range)
        }
        Mode.PURE_RANDOM -> EngagementPosture(
            MovementBehaviour.entries[random.nextInt(MovementBehaviour.entries.size)],
            EngagementRange.entries[random.nextInt(EngagementRange.entries.size)],
        )
    }

    /**
     * Weighted choice over `(value, weight)` pairs using the seeded [random]. Weights need not
     * sum to anything; a non-positive total degrades to the first option. Allocation-free over
     * the vararg's backing array.
     */
    private fun <T> weightedPick(vararg options: Pair<T, Int>): T {
        var total = 0
        for (o in options) total += o.second
        if (total <= 0) return options[0].first
        var roll = random.nextInt(total)
        for (o in options) {
            roll -= o.second
            if (roll < 0) return o.first
        }
        return options[options.size - 1].first
    }

    /**
     * Per-squadron order cadence band, milliseconds. Half-open `[min, max)`.
     *
     * @property min lower bound (inclusive).
     * @property max upper bound (exclusive); must be `> min` for a real range.
     */
    data class IntervalRangeMs(val min: Int, val max: Int) {

        companion object {
            /**
             * **Placeholder — tunable** (deferred-to-implementation, plan §"Deferred to
             * Implementation"). ~4–9 s between orders per squadron: long enough that a manoeuvre
             * develops into a readable situation before the next order arrives, short enough that
             * the enemy keeps generating fresh forward pressure across a 5-min battle. Staggered
             * per squadron by the independent initial draw.
             */
            val Default = IntervalRangeMs(min = 4_000, max = 9_000)
        }
    }

    /**
     * Aggression-weighted distribution over the order/posture vocabulary (relative weights;
     * they need not sum to 100). **Placeholder — tunable** (deferred-to-implementation). Skewed
     * hard toward forward/closing verbs (advance / reposition-forward / engage) and Chase/Close
     * posture over hold/withdraw, so contact and forward pressure keep coming.
     */
    data class OrderWeights(
        // Movement verbs.
        val advanceToEnemy: Int,
        val repositionForward: Int,
        val engage: Int,
        val hold: Int,
        val withdraw: Int,
        // Posture axes.
        val chase: Int,
        val orbit: Int,
        val close: Int,
        val effective: Int,
    ) {
        companion object {
            /**
             * The production aggression profile. Forward/closing verbs (advance + reposition +
             * engage = 80) dominate hold/withdraw (20); posture leans Chase/Close. Tune in play.
             */
            val Aggressive = OrderWeights(
                advanceToEnemy = 35,
                repositionForward = 25,
                engage = 20,
                hold = 12,
                withdraw = 8,
                chase = 65,
                orbit = 35,
                close = 60,
                effective = 40,
            )
        }
    }

    companion object {
        /**
         * Production seed. Fixed so a launched battle is reproducible (Kubriko determinism);
         * tests pass their own seed. **Tunable** — vary per match later if a deterministic enemy
         * proves too readable in play.
         */
        const val DEFAULT_SEED = 0xA17E5L

        /**
         * Bounded max-commit window (ms): the longest an enemy squadron may stay continuously
         * [SquadronState.Committed] before the admiral is allowed to issue it a fresh order (A3).
         * Committed is a terminal state, so without this an enemy squadron could lock Committed
         * forever and never be re-tasked. **Placeholder — tunable.** ~12s lets a committed
         * manoeuvre develop into a readable situation before the admiral re-asserts pressure.
         */
        const val MAX_COMMITTED_MS = 12_000f

        /**
         * Fraction of the anchor→enemy gap a reposition-forward closes (a forward bound, not a
         * charge onto the enemy). **Placeholder — tunable.**
         */
        const val REPOSITION_FORWARD_FRACTION = 0.5f

        /**
         * Withdraw fall-back distance (metres) — the magnitude of the away-from-enemy direction
         * vector. **Placeholder — tunable.** Same band as the squadron arrival radius so a
         * withdraw reads as a real disengage, not a twitch.
         */
        const val WITHDRAW_DISTANCE_M = 1_500f
    }
}
