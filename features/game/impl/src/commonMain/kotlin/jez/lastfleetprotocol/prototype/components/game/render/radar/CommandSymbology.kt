package jez.lastfleetprotocol.prototype.components.game.render.radar

import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.squadron.CombatState
import jez.lastfleetprotocol.prototype.components.game.squadron.EngagementRange
import jez.lastfleetprotocol.prototype.components.game.squadron.MovementBehaviour
import jez.lastfleetprotocol.prototype.components.game.squadron.StandingOrder
import jez.lastfleetprotocol.prototype.components.game.squadron.SquadronStateRecord

/**
 * Pure symbology derivation for the radar **command layer** (fleet-relative command model, R17).
 *
 * The *mapping* from a squadron's canonical [SquadronStateRecord] (+ a selection flag) to a
 * [SquadronMarkerSpec] lives here and is free of Compose draw types, so it is unit-testable WITHOUT
 * pixel rendering. [RadarOverlay] consumes a [SquadronMarkerSpec] and is the only place that turns
 * it into strokes.
 *
 * The derivation reads `(order, combatState)`: a distinct ring style per [StandingOrder] when
 * Unengaged, and a bold Engaged treatment (+ lock-line + orbit-direction hint) when Engaged.
 * Selection only *adds* a bracket on top — it never changes the state symbology, so the plot and
 * the command bar always agree.
 */

/** The squadron-anchor ring style per canonical state — the primary state cue (R17). */
enum class RingStyle {
    /** Ready: hollow, brighter accent — the persistent "holding, will fight" cue. */
    ReadyHollow,

    /** Explicit Hold: solid, dim ring (+ a hold tick) — calm, "parked on purpose". */
    HeldSolidDim,

    /** Assault / Attack Flank (Unengaged, moving): the squadron ring shown travelling. */
    Travelling,

    /** Withdraw (Unengaged, falling back): travelling away — distinct dim travelling ring. */
    Withdrawing,

    /** Engaged: a bold / filled ring (paired with a posture glyph + lock-line). */
    EngagedBold,
}

/** The posture glyph drawn next to an engaged squadron's ring (R6). */
enum class PostureGlyph {
    /** Orbit movement behaviour — a circular-arrow. */
    OrbitArrow,

    /** Chase movement behaviour — a forward chevron. */
    ChaseChevron,
}

/**
 * The pure symbology spec for one squadron marker — everything [RadarOverlay] needs to draw the
 * command layer for a squadron, derived from its [SquadronStateRecord] (+ selection).
 *
 * `null` is returned by [markerSpecFor] for an eliminated squadron (no command symbology).
 *
 * @property squadronId the squadron this marker is for (stable id).
 * @property ringStyle the anchor-ring style — the primary state cue.
 * @property holdTick whether to draw the small hold tick (Hold only).
 * @property drawIntentVector whether to draw a dashed anchor→destination intent vector (moving,
 *   Unengaged orders with a target).
 * @property postureGlyph the engaged-state posture glyph, or `null` when not engaged.
 * @property closeRange whether the engaged range band is Close (vs Effective); `null` when not engaged.
 * @property drawLockLine whether to draw a lock-line to the locked enemy squadron — Engaged only.
 * @property selected whether this squadron is the selected one (adds the selection bracket).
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
 * Derive the [SquadronMarkerSpec] for [record], or `null` for an eliminated squadron. [selected] is
 * whether this squadron is the one the player has selected (it only adds the bracket).
 *
 * The read is from the canonical record, identical whether or not the squadron is selected — the
 * read-without-selection guarantee (R17).
 */
fun markerSpecFor(record: SquadronStateRecord, selected: Boolean): SquadronMarkerSpec? {
    if (record.eliminated) return null

    // Engaged dominates the symbology regardless of the underlying order (which persists beneath).
    if (record.combatState is CombatState.Engaged) {
        return SquadronMarkerSpec(
            squadronId = record.squadronId,
            ringStyle = RingStyle.EngagedBold,
            holdTick = false,
            drawIntentVector = false,
            postureGlyph = postureGlyphFor(record.posture.movement),
            closeRange = record.posture.range == EngagementRange.Close,
            drawLockLine = true,
            selected = selected,
        )
    }

    // Unengaged: ring style per standing order.
    val ringStyle = when (record.order) {
        StandingOrder.Ready -> RingStyle.ReadyHollow
        StandingOrder.Hold -> RingStyle.HeldSolidDim
        StandingOrder.Assault, StandingOrder.AttackFlank -> RingStyle.Travelling
        StandingOrder.Withdraw -> RingStyle.Withdrawing
    }
    val moving = record.order == StandingOrder.Assault ||
        record.order == StandingOrder.AttackFlank ||
        record.order == StandingOrder.Withdraw
    return SquadronMarkerSpec(
        squadronId = record.squadronId,
        ringStyle = ringStyle,
        holdTick = record.order == StandingOrder.Hold,
        drawIntentVector = moving,
        postureGlyph = null,
        closeRange = null,
        drawLockLine = false,
        selected = selected,
    )
}

/** Map an R6 [MovementBehaviour] to its engaged-state [PostureGlyph]. */
fun postureGlyphFor(movement: MovementBehaviour): PostureGlyph = when (movement) {
    MovementBehaviour.Orbit -> PostureGlyph.OrbitArrow
    MovementBehaviour.Chase -> PostureGlyph.ChaseChevron
}

/**
 * A per-frame, position-resolved render snapshot for one squadron's command marker.
 *
 * @property record the canonical squadron state (drives [markerSpecFor]).
 * @property anchor the cluster anchor (centroid of Active members), or `null` when none.
 * @property movementTarget the destination an Unengaged order is steering toward (intent vector),
 *   or `null`.
 * @property focusTargetAnchor the world position of the locked enemy squadron (the Engaged
 *   lock-line target), or `null` when none / unresolved.
 */
data class SquadronCommandSnapshot(
    val record: SquadronStateRecord,
    val anchor: SceneOffset?,
    val movementTarget: SceneOffset?,
    val focusTargetAnchor: SceneOffset?,
)

/**
 * Tracks per-squadron order across frames to fire a one-shot "I just freed up / changed order" cue.
 * In the fleet-relative model the old into-Idle completion pulse maps to **into-Ready**: a squadron
 * that was in a non-Ready order last frame and is Ready this frame. First observation seeds silently
 * (suppresses the battle-open batch). Pure logic, no drawing; owned by [RadarOverlay].
 */
class IdlePulseTracker(
    private val pulseTtlMs: Int = COMMAND_IDLE_PULSE_TTL_MS,
    private val isRunning: () -> Boolean = { true },
) {
    init {
        require(pulseTtlMs > 0) { "pulseTtlMs must be positive" }
    }

    /** Last-observed order per squadron id; absence ⇒ never seen (battle-open / new squadron). */
    private val previousOrder = HashMap<String, StandingOrder>()

    /** Remaining pulse time (ms) per squadron id; absent ⇒ not pulsing. */
    private val pulsingMs = HashMap<String, Int>()

    /** Reusable scratch set for the per-frame "seen this frame" eviction — avoids a per-frame alloc. */
    private val seenScratch = HashSet<String>()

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

    /** Reconcile one record: detect the into-Ready transition + seed previous order. */
    private fun reconcile(record: SquadronStateRecord) {
        val id = record.squadronId
        seenScratch.add(id)
        val prev = previousOrder[id]
        if (prev != null && prev != StandingOrder.Ready && record.order == StandingOrder.Ready) {
            pulsingMs[id] = pulseTtlMs
        }
        previousOrder[id] = record.order
    }

    /** Evict squadrons that left the snapshot (eliminated / scene churn) so the maps don't grow. */
    private fun evictUnseen() {
        previousOrder.keys.retainAll(seenScratch)
        pulsingMs.keys.retainAll(seenScratch)
    }

    /**
     * Pulse fade for [squadronId]: 1.0 at the instant the pulse fires, decaying linearly to 0 over
     * [pulseTtlMs]; 0 when not pulsing.
     */
    fun pulseFade(squadronId: String): Float {
        val remaining = pulsingMs[squadronId] ?: return 0f
        return (remaining.toFloat() / pulseTtlMs).coerceIn(0f, 1f)
    }

    /** Reset all tracked state (scene cleared/restarted). */
    fun reset() {
        previousOrder.clear()
        pulsingMs.clear()
    }

    companion object {
        /** Default one-shot into-Ready pulse lifetime, in simulation ms. Tunable. */
        const val COMMAND_IDLE_PULSE_TTL_MS = 900
    }
}
