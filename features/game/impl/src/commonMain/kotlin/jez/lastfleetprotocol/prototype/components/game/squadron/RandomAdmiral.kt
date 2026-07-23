package jez.lastfleetprotocol.prototype.components.game.squadron

import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.utils.centroidOrNull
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
 * An **engaged** squadron is never re-ordered until it disengages (a new order would break the
 * lock): the admiral skips any squadron whose [CombatState] is [CombatState.Engaged], up to a
 * bounded max-engage window after which it re-tasks. This is the only guard built in Phase 2;
 * richer guards are deferred (tuned in play).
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
 * @param setsPosture whether this admiral issues an explicit engagement posture (Spinal-Weapons U5,
 *   R5). `true` (default) is the historical behaviour — it rolls and sets a posture. `false` is the
 *   **authored-default variant**: the admiral commands orders but leaves posture *unspecified*, so
 *   each ship fights on its own authored default doctrine. Lets a U7 sweep exercise both paths of the
 *   precedence chain under an active admiral. When `false` the posture RNG draw is skipped entirely,
 *   so the `true` path's order stream stays byte-identical to before U5.
 */
class RandomAdmiral(
    private val random: Random = Random(DEFAULT_SEED),
    private val intervalRangeMs: IntervalRangeMs = IntervalRangeMs.Default,
    private val weights: OrderWeights = OrderWeights.Aggressive,
    private val mode: Mode = Mode.AGGRESSION_WEIGHTED,
    private val setsPosture: Boolean = true,
) : Admiral {

    /**
     * [Admiral] entry point (harness U6): a random admiral can drive *either* side. Delegates to the
     * anchors-based [tick] with the opposing squadrons' live anchors as the "forward" reference —
     * byte-identical to how [GameStateManager] has always fed the enemy admiral (same list, same
     * order), so routing the player side through here changes nothing about the existing call.
     */
    override fun command(ownSquadrons: List<Squadron>, opposingSquadrons: List<Squadron>, deltaMs: Int) =
        tick(ownSquadrons, opposingSquadrons.mapNotNull { it.anchor() }, deltaMs)

    /**
     * U10 ablation lever. [AGGRESSION_WEIGHTED] uses [weights]; [PURE_RANDOM] picks every
     * verb/posture with equal probability — the baseline the playtest contrasts against to
     * attribute "forward pressure" to the weighting rather than to randomness alone.
     */
    enum class Mode { AGGRESSION_WEIGHTED, PURE_RANDOM }

    /**
     * Per-squadron count of orders the admiral has issued (test observability). Incremented on every
     * fire even when the rolled order equals the squadron's current order (so a same-value re-order
     * is still detectable). Not used by production code.
     */
    val ordersIssued = HashMap<String, Int>()

    /** Per-squadron countdown to the next order, in milliseconds. Keyed by `squadronId`. */
    private val timers = HashMap<String, Float>()

    /** Set true once a squadron's first interval is seeded, so a fresh squadron staggers in. */
    private val seeded = HashSet<String>()

    /**
     * Per-squadron elapsed time (ms) spent continuously [CombatState.Engaged]. Reset to 0 the
     * moment a squadron is observed *not* engaged. Drives the bounded max-engage window: a locked
     * squadron is not re-ordered (forcing a fresh order would break its lock) until the window
     * elapses, so an engaged enemy squadron is eventually re-tasked rather than orbiting forever.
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

            // The engaged-guard: do not re-order an engaged squadron *within* the bounded
            // max-engage window (a fresh order would break its lock). We track how long it has
            // been engaged and, once it exceeds MAX_COMMITTED_MS, allow a fresh order so the
            // admiral keeps generating forward pressure. The window resets whenever the squadron
            // is observed leaving Engaged.
            if (squadron.isEngaged) {
                val committedFor = (committedElapsedMs[id] ?: 0f) + dt
                committedElapsedMs[id] = committedFor
                if (committedFor < MAX_COMMITTED_MS) {
                    // Within window: hold the guard, but let the order timer run down (clamped at
                    // 0) so it fires promptly once it disengages.
                    timers[id] = (timers.getValue(id) - dt).coerceAtLeast(0f)
                    continue
                }
                // Past the window: re-task. Fall through to the normal timer/issue path below,
                // and reset the engage window so the next engagement starts a fresh window.
                committedElapsedMs[id] = 0f
            } else {
                // Not engaged this frame: reset the engage window.
                committedElapsedMs.remove(id)
            }

            val remaining = timers.getValue(id) - dt
            if (remaining > 0f) {
                timers[id] = remaining
                continue
            }

            // Timer elapsed — issue a weighted order, then re-arm with a fresh interval.
            issueOrderFor(squadron, opposingCentroid)
            ordersIssued[id] = (ordersIssued[id] ?: 0) + 1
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
     * Pick and issue one [StandingOrder] for [squadron], skewed toward forward pressure (Assault /
     * Attack Flank). Posture (R6) is also (re-)rolled here so an engaged squadron closes in with a
     * weighted Orbit/Chase × Effective/Close standing posture; the posture persists across later
     * re-orders until the next time this squadron fires. Orders are immediate — their movement
     * targets are computed from fleet geometry by the squadron tick, so the admiral needs no
     * geometry here.
     */
    @Suppress("UNUSED_PARAMETER")
    private fun issueOrderFor(squadron: Squadron, opposingCentroid: SceneOffset?) {
        // U5 authored-default variant: when not setting a posture, skip the draw entirely (keeps the
        // order stream byte-identical to the posture-setting path) and leave the squadron unspecified.
        if (setsPosture) squadron.setPosture(pickPosture()) else squadron.setPosture(null)
        squadron.issue(pickOrder())
    }

    /** Pick a standing order — weighted by [weights] in aggression mode, uniform in pure-random mode. */
    private fun pickOrder(): StandingOrder = when (mode) {
        Mode.AGGRESSION_WEIGHTED -> weightedPick(
            StandingOrder.Assault to weights.assault,
            StandingOrder.AttackFlank to weights.attackFlank,
            StandingOrder.Ready to weights.ready,
            StandingOrder.Hold to weights.hold,
            StandingOrder.Withdraw to weights.withdraw,
        )
        Mode.PURE_RANDOM -> StandingOrder.entries[random.nextInt(StandingOrder.entries.size)]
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
        // Sample only the two *combat* bands, never Far: Far is a Phase-4 doctrine/player-toggle-only
        // kite band (a squadron enters it via BattleplanAdmiral or an explicit toggle, not at random),
        // and pinning the set here keeps the RandomAdmiral order stream byte-identical to its pre-Far
        // baseline (`[Effective, Close]` == the old `EngagementRange.entries[0..1]`) — R7.
        Mode.PURE_RANDOM -> EngagementPosture(
            MovementBehaviour.entries[random.nextInt(MovementBehaviour.entries.size)],
            PURE_RANDOM_RANGES[random.nextInt(PURE_RANDOM_RANGES.size)],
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
        // Standing orders.
        val assault: Int,
        val attackFlank: Int,
        val ready: Int,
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
             * The production aggression profile. Forward-pressure orders (assault + attackFlank =
             * 60) dominate ready/hold/withdraw (40); posture leans Chase/Close. Tune in play.
             */
            val Aggressive = OrderWeights(
                assault = 35,
                attackFlank = 25,
                ready = 20,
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
         * Bounded max-engage window (ms): the longest an enemy squadron may stay continuously
         * [CombatState.Engaged] before the admiral is allowed to issue it a fresh order (which
         * would break the lock). **Placeholder — tunable.** ~12s lets an engagement develop into a
         * readable situation before the admiral re-asserts pressure.
         */
        const val MAX_COMMITTED_MS = 12_000f

        /**
         * The engagement bands `PURE_RANDOM` may pick — the two combat bands only, excluding
         * [EngagementRange.Far] (the doctrine/player kite band). Order matches the historical
         * `EngagementRange.entries[0..1]` so the seeded pick is byte-identical to the pre-Far baseline.
         */
        private val PURE_RANDOM_RANGES = arrayOf(EngagementRange.Effective, EngagementRange.Close)
    }
}
