package jez.lastfleetprotocol.prototype.components.game.render.radar

import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.squadron.EngagementRange
import jez.lastfleetprotocol.prototype.components.game.squadron.FocusFire
import jez.lastfleetprotocol.prototype.components.game.squadron.MovementBehaviour
import jez.lastfleetprotocol.prototype.components.game.squadron.SquadronState
import jez.lastfleetprotocol.prototype.components.game.squadron.SquadronStateRecord

/**
 * Pure symbology derivation for the radar **command layer** (Unit 8, R17).
 *
 * Mirrors [ShipIcons]' split: the *mapping* from a squadron's canonical
 * [SquadronStateRecord] (+ a selection flag) to a [SquadronMarkerSpec] lives here and is
 * free of Compose draw types, so it is unit-testable WITHOUT pixel rendering. [RadarOverlay]
 * consumes a [SquadronMarkerSpec] and is the only place that turns it into strokes.
 *
 * The derivation is **selection-independent for the core state read** (R17): a squadron's
 * ring style / glyph / intent / lock-line are a function of its [SquadronStateRecord] alone,
 * which the runtime `Squadron` exposes at any time without selection. Selection only *adds* a
 * bracket on top (see [SquadronMarkerSpec.selected]); it never changes the underlying state
 * symbology — so the plot and the command bar always agree on a squadron's state.
 *
 * The load-bearing legibility requirement is **Idle ≠ Held** (R17, Key Decision). It is
 * encoded as two distinct [RingStyle]s: [RingStyle.IdleHollow] (hollow / brighter accent —
 * "needs direction") vs [RingStyle.HeldSolidDim] (solid, dim, + hold tick — "parked on
 * purpose"). They are different enum constants, so any consumer that switches on the ring
 * style draws them unmistakably differently; the test asserts the specs differ.
 */

/** The squadron-anchor ring style per canonical state — the primary state cue (R17). */
enum class RingStyle {
    /** Idle / awaiting-orders: hollow, brighter accent — the persistent "needs direction" cue. */
    IdleHollow,

    /** Explicit Hold: solid, dim ring (+ a hold tick) — calm, "parked on purpose". */
    HeldSolidDim,

    /** Repositioning: the squadron ring shown travelling (paired with an intent vector). */
    Travelling,

    /** Committed: a bold / filled ring (paired with a posture glyph). */
    CommittedBold,
}

/** The posture glyph drawn next to a committed squadron's ring (R6). */
enum class PostureGlyph {
    /** Orbit movement behaviour — a circular-arrow. */
    OrbitArrow,

    /** Chase movement behaviour — a forward chevron. */
    ChaseChevron,
}

/**
 * The pure symbology spec for one squadron marker — everything [RadarOverlay] needs to draw
 * the command layer for a squadron, derived from its [SquadronStateRecord] (+ selection).
 *
 * `null` is returned by [markerSpecFor] for an Eliminated squadron (no command symbology —
 * only the Phase-1 ship markers remain), so a spec always represents a *drawable* command
 * marker.
 *
 * @property squadronId the squadron this marker is for (stable id; lets the overlay match it
 *   to the per-frame position snapshot).
 * @property ringStyle the anchor-ring style — the primary state cue (Idle ≠ Held).
 * @property holdTick whether to draw the small hold tick (Held only).
 * @property drawIntentVector whether to draw a dashed anchor→destination intent vector
 *   (Repositioning only — the destination comes from the position snapshot).
 * @property postureGlyph the committed-state posture glyph, or `null` when not committed.
 * @property closeRange whether the committed range band is Close (vs Effective) — drives the
 *   small `E`/`C` tag / ring-radius tint; `null` when not committed.
 * @property drawLockLine whether to draw a focus-fire lock-line to the designated target —
 *   ONLY when committed AND focus-fire is explicitly set (per Command-UI Design).
 * @property selected whether this squadron is the selected one (adds the selection bracket;
 *   does not change the state symbology above).
 */
data class SquadronMarkerSpec(
    val squadronId: String,
    val ringStyle: RingStyle,
    val holdTick: Boolean,
    val drawIntentVector: Boolean,
    val postureGlyph: PostureGlyph?,
    val closeRange: Boolean?,
    val drawLockLine: Boolean,
    val selected: Boolean,
)

/**
 * Derive the [SquadronMarkerSpec] for [record], or `null` for an Eliminated squadron (which
 * draws no command symbology). [selected] is whether this squadron is the one the player has
 * selected (it only adds the bracket).
 *
 * Pure and allocation-light (one data-class per non-eliminated squadron per frame — the
 * overlay can hoist this if needed, but the mapping itself does no extra work). The state
 * read is from the canonical record, so it is identical whether or not the squadron is
 * selected — that is the read-without-selection guarantee (R17).
 */
fun markerSpecFor(record: SquadronStateRecord, selected: Boolean): SquadronMarkerSpec? {
    val committed = record.state == SquadronState.Committed
    return when (record.state) {
        SquadronState.Eliminated -> null

        SquadronState.Idle -> SquadronMarkerSpec(
            squadronId = record.squadronId,
            ringStyle = RingStyle.IdleHollow,
            holdTick = false,
            drawIntentVector = false,
            postureGlyph = null,
            closeRange = null,
            drawLockLine = false,
            selected = selected,
        )

        SquadronState.Held -> SquadronMarkerSpec(
            squadronId = record.squadronId,
            ringStyle = RingStyle.HeldSolidDim,
            holdTick = true,
            drawIntentVector = false,
            postureGlyph = null,
            closeRange = null,
            drawLockLine = false,
            selected = selected,
        )

        SquadronState.Repositioning -> SquadronMarkerSpec(
            squadronId = record.squadronId,
            ringStyle = RingStyle.Travelling,
            holdTick = false,
            drawIntentVector = true,
            postureGlyph = null,
            closeRange = null,
            drawLockLine = false,
            selected = selected,
        )

        SquadronState.Committed -> SquadronMarkerSpec(
            squadronId = record.squadronId,
            ringStyle = RingStyle.CommittedBold,
            holdTick = false,
            drawIntentVector = false,
            postureGlyph = postureGlyphFor(record.posture.movement),
            closeRange = record.posture.range == EngagementRange.Close,
            // Lock-line ONLY when focus-fire is explicitly set (autonomous engagement is not
            // a single-target lock) — and only meaningful while committed.
            drawLockLine = committed && record.focusTarget != FocusFire.None,
            selected = selected,
        )
    }
}

/** Map an R6 [MovementBehaviour] to its committed-state [PostureGlyph]. */
fun postureGlyphFor(movement: MovementBehaviour): PostureGlyph = when (movement) {
    MovementBehaviour.Orbit -> PostureGlyph.OrbitArrow
    MovementBehaviour.Chase -> PostureGlyph.ChaseChevron
}

/**
 * A per-frame, position-resolved render snapshot for one squadron's command marker.
 *
 * The runtime `Squadron` is the source of both the canonical [SquadronStateRecord] (state /
 * posture / focus — the read-without-selection data) and the world positions the overlay
 * draws at; resolving the focus-fire designation → a target anchor needs the enemy-squadron
 * mapping, which only `GameStateManager` holds. So `GameStateManager` builds these snapshots
 * once per frame and hands [RadarOverlay] a `() -> List<SquadronCommandSnapshot>` — the same
 * "inject a live-data provider" shape `RadarOverlay` already uses for `showRangeRings` and the
 * actor list, so the overlay never reaches into the squadron model itself.
 *
 * @property record the canonical squadron state (drives [markerSpecFor]).
 * @property anchor the cluster anchor (centroid of Active members), or `null` when the
 *   squadron has no Active members to draw a marker at (then the overlay skips it).
 * @property movementTarget the destination a movement verb is steering toward (for the
 *   Repositioning intent vector), or `null`.
 * @property focusTargetAnchor the world position of the focus-fire target (for the committed
 *   lock-line), already resolved from the designation, or `null` when none / unresolved.
 */
data class SquadronCommandSnapshot(
    val record: SquadronStateRecord,
    val anchor: SceneOffset?,
    val movementTarget: SceneOffset?,
    val focusTargetAnchor: SceneOffset?,
)

/**
 * Tracks per-squadron state across frames to fire the **into-Idle completion pulse** — the
 * one-shot "I just freed up, redirect me" cue (R17 / Command-UI Design). Pure logic, no
 * drawing: owned by [RadarOverlay] (one tracker per scene, dying with the overlay), advanced
 * on the *simulation* delta via [advance], read back via [pulseFade].
 *
 * Mirrors [TrailTracker]'s "remember previous-frame state, age a fading thing on the sim
 * delta, gated on isRunning" shape.
 *
 * **The pulse fires only on a completion transition** — a squadron that was in a *non-Idle*
 * state last frame and is **Idle** this frame (an order completed → Idle). It does **not** fire
 * for:
 *  - squadrons that **start Idle at battle open** — the very first time a squadron is seen, no
 *    previous state exists, so a first-observation Idle is recorded silently (no pulse).
 *    Otherwise the whole plot would pulse at the opening, where the player has the most to read,
 *    and the cue would degrade to noise.
 *  - a squadron that stays Idle frame-over-frame (not a transition — a persistent Idle is a
 *    *nag*, deliberately avoided; the static hollow ring already carries "needs direction").
 *
 * Suppressing the opening batch falls out naturally: at battle open every squadron is unseen,
 * so its first Idle observation only *seeds* the previous-state map — no transition is detected.
 */
class IdlePulseTracker(
    private val pulseTtlMs: Int = COMMAND_IDLE_PULSE_TTL_MS,
    private val isRunning: () -> Boolean = { true },
) {
    init {
        require(pulseTtlMs > 0) { "pulseTtlMs must be positive" }
    }

    /** Last-observed state per squadron id; absence ⇒ never seen (battle-open / new squadron). */
    private val previousState = HashMap<String, SquadronState>()

    /** Remaining pulse time (ms) per squadron id; absent ⇒ not pulsing. */
    private val pulsingMs = HashMap<String, Int>()

    /**
     * Advance by [deltaTimeMs] and reconcile against the live [records]. Paused
     * ([isRunning] false): ages nothing and detects no transitions (frozen, like the trail
     * tracker). Detects into-Idle completion transitions and (re)arms a pulse for them;
     * decays running pulses; evicts squadrons no longer present (eliminated/scene churn).
     */
    /** Reusable scratch set for the per-frame "seen this frame" eviction — avoids a per-frame alloc. */
    private val seenScratch = HashSet<String>()

    /**
     * Snapshot-feed overload (PERF-04): advance directly from the per-frame command snapshots,
     * reading each [SquadronCommandSnapshot.record] in place. Avoids the caller allocating a
     * `snapshots.map { it.record }` list every frame just to feed this tracker.
     */
    fun advanceFromSnapshots(deltaTimeMs: Int, snapshots: List<SquadronCommandSnapshot>) {
        if (!isRunning()) return
        decayPulses(deltaTimeMs)
        seenScratch.clear()
        for (i in snapshots.indices) reconcile(snapshots[i].record)
        evictUnseen()
    }

    fun advance(deltaTimeMs: Int, records: List<SquadronStateRecord>) {
        if (!isRunning()) return
        decayPulses(deltaTimeMs)
        seenScratch.clear()
        for (i in records.indices) reconcile(records[i])
        evictUnseen()
    }

    /** Decay running pulses; remove any that hit zero. */
    private fun decayPulses(deltaTimeMs: Int) {
        val pit = pulsingMs.iterator()
        while (pit.hasNext()) {
            val entry = pit.next()
            val left = entry.value - deltaTimeMs
            if (left <= 0) pit.remove() else entry.setValue(left)
        }
    }

    /** Reconcile one record: detect the into-Idle completion transition + seed previous state. */
    private fun reconcile(record: SquadronStateRecord) {
        val id = record.squadronId
        seenScratch.add(id)
        val prev = previousState[id]
        // Completion transition: was non-Idle, now Idle. A first observation (prev == null)
        // only seeds state — never fires (suppresses the battle-open batch).
        if (prev != null && prev != SquadronState.Idle && record.state == SquadronState.Idle) {
            pulsingMs[id] = pulseTtlMs
        }
        previousState[id] = record.state
    }

    /** Evict squadrons that left the snapshot (eliminated / scene churn) so the maps don't grow. */
    private fun evictUnseen() {
        previousState.keys.retainAll(seenScratch)
        pulsingMs.keys.retainAll(seenScratch)
    }

    /**
     * Pulse fade for [squadronId]: 1.0 at the instant the pulse fires, decaying linearly to 0
     * over [pulseTtlMs]; 0 when not pulsing. The drawer scales the pulse symbol's size/alpha by
     * this. (1 - remaining/ttl gives an *expanding, fading* ring as it ages — see the overlay.)
     */
    fun pulseFade(squadronId: String): Float {
        val remaining = pulsingMs[squadronId] ?: return 0f
        return (remaining.toFloat() / pulseTtlMs).coerceIn(0f, 1f)
    }

    /** Reset all tracked state (scene cleared/restarted). */
    fun reset() {
        previousState.clear()
        pulsingMs.clear()
    }

    companion object {
        /** Default one-shot into-Idle pulse lifetime, in simulation ms. Tunable. */
        const val COMMAND_IDLE_PULSE_TTL_MS = 900
    }
}
