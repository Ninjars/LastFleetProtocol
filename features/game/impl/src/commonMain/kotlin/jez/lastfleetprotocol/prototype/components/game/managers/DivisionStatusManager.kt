package jez.lastfleetprotocol.prototype.components.game.managers

import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvent
import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents
import jez.lastfleetprotocol.prototype.components.game.combat.DivisionDecision
import jez.lastfleetprotocol.prototype.components.gamecore.command.DivisionDecisionPayload
import jez.lastfleetprotocol.prototype.components.gamecore.command.DivisionObservableBehaviour
import jez.lastfleetprotocol.prototype.components.gamecore.command.DivisionReasonCode
import jez.lastfleetprotocol.prototype.components.gamecore.command.DivisionStateSnapshot
import jez.lastfleetprotocol.prototype.components.gamecore.command.StandardDivisionObserver
import jez.lastfleetprotocol.prototype.components.gamecore.command.StructuredResponse
import jez.lastfleetprotocol.prototype.components.gamecore.command.TeamRelativeDivisionObserver
import jez.lastfleetprotocol.prototype.di.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import me.tatarka.inject.annotations.Inject

/**
 * The read-side **division legibility** seam (Autonomous Combat Foundation, Unit 13, R7 presentation
 * clause). It feeds the three minimal team-relative surfaces — a division-anchored decision cue, a
 * battle log of division decisions, and a selected-division goal/response detail — from a single
 * source of truth: the [DivisionDecision] battle event. Every entry is DERIVED from that event through
 * the [TeamRelativeDivisionObserver] contract (allied → full command state; enemy → externally
 * observable behaviour only); it is never a parallel read of live simulation state (R7 / R7b).
 *
 * Lifecycle mirrors the scene-scoped consumers ([jez.lastfleetprotocol.prototype.components.game.combat.CombatEventLogger]):
 * [attach] subscribes to [BattleEvents], [detach] unsubscribes, and [reset] clears the log for a fresh
 * battle. `GameStateManager.startScene` calls [reset] then [attach]; `clearScene`'s
 * [BattleEvents.reset] detaches as the backstop. Purely read-only — it consumes no RNG and emits
 * nothing, so attaching it cannot perturb the deterministic battle record (the R7 golden holds).
 *
 * `@Singleton` (DI learning): a manager injected at more than one site must be singleton-scoped or its
 * [StateFlow] silently diverges between readers. Owned + lifecycle-driven by [GameStateManager] (like
 * [DoctrineCommandManager]); state is a [StateFlow] the legibility composables read with no logic.
 */
@Singleton
@Inject
class DivisionStatusManager {

    /**
     * The player's team-relative view (R7b): allied divisions surface full command state, enemy
     * divisions surface only [DivisionStateSnapshot.redactedForEnemy] (observable behaviour). Not
     * privileged — the player is not the validation recorder.
     */
    private val observer: TeamRelativeDivisionObserver =
        StandardDivisionObserver(viewerTeamId = Ship.TEAM_PLAYER)

    private val _state = MutableStateFlow(DivisionStatusUiState())
    val state: StateFlow<DivisionStatusUiState> = _state

    /** Monotonic attribution/order key (R7a) — never reused within a scene; re-zeroed on [reset]. */
    private var sequence = 0L

    // A single stable subscriber reference (the RadarOverlay/CombatEventLogger idiom — no per-event
    // lambdas), so [detach] removes exactly what [attach] added.
    private val subscriber: (BattleEvent) -> Unit = { event ->
        if (event is DivisionDecision) record(event.payload)
    }

    /** Subscribe to the [BattleEvents] stream for this scene. Idempotent — re-attaching never doubles. */
    fun attach() {
        detach()
        BattleEvents.subscribeAll(subscriber)
    }

    /** Unsubscribe from the [BattleEvents] stream. Safe to call when not attached. */
    fun detach() = BattleEvents.unsubscribeAll(subscriber)

    /** Clear the log/selection/mask and detach for a fresh battle. Called from `startScene`. */
    fun reset() {
        detach()
        sequence = 0L
        _state.value = DivisionStatusUiState()
    }

    /**
     * Select a division for the goal/response detail surface (or clear it by re-selecting the same
     * one). Pure presentation over already-received events — reads no simulation state.
     */
    fun selectDivision(divisionId: String) {
        val current = _state.value
        _state.value = current.copy(
            selectedDivisionId = divisionId.takeIf { it != current.selectedDivisionId },
        )
    }

    /**
     * Hide/reveal the detailed reason text — the AE14 masked-review affordance. Pure presentation: it
     * flips a display flag over the log entries already in state; it re-reads NO simulation state and
     * fetches no events, so masking then revealing yields byte-identical reason text.
     */
    fun toggleReasonMask() {
        _state.value = _state.value.copy(reasonMasked = !_state.value.reasonMasked)
    }

    // Derive one log entry from a decision event through the team-relative contract (R7). Build the
    // machine-readable snapshot from the payload, filter it to the player's entitlement, then map the
    // *viewed* (already-redacted-for-enemy) snapshot — never the raw payload — into the UI entry.
    private fun record(payload: DivisionDecisionPayload) {
        val viewed = observer.view(payload.toSnapshot())
        val entry = DivisionDecisionEntry(
            sequence = sequence++,
            divisionId = viewed.divisionId,
            teamId = viewed.teamId,
            // Allied entitlement is the contract's own rule, read back so the UI can gate detail.
            allied = observer.privileged || viewed.teamId == observer.viewerTeamId,
            goal = viewed.goal,
            goalState = viewed.goalState,
            response = viewed.response,
            reasonCodes = viewed.reasonCodes,
            observableBehaviour = viewed.observableBehaviour,
            readableReason = viewed.readableReason,
            reassignmentPending = viewed.reassignmentPending,
        )
        val current = _state.value
        _state.value = current.copy(log = (current.log + entry).takeLast(MAX_LOG_ENTRIES))
    }

    companion object {
        /** Rolling battle-log cap — bounds memory across a long battle; the oldest entries drop first. */
        const val MAX_LOG_ENTRIES = 200
    }
}

/**
 * Build the machine-readable [DivisionStateSnapshot] the [TeamRelativeDivisionObserver] filters, from a
 * decision event [DivisionDecisionPayload]. The payload carries no world anchors/target intent (they
 * are not part of the wire shape), so those are `null`; every command/observable field is copied
 * verbatim so redaction happens exactly once, in the observer.
 */
private fun DivisionDecisionPayload.toSnapshot(): DivisionStateSnapshot = DivisionStateSnapshot(
    divisionId = divisionId,
    teamId = teamId,
    goal = goal,
    goalState = goalState,
    response = response,
    reasonCodes = reasonCodes,
    conditions = conditions,
    observableBehaviour = observableBehaviour,
    anchorX = null,
    anchorY = null,
    targetIntentX = null,
    targetIntentY = null,
    targetIntentStrength = null,
    readableReason = readableReason,
    reassignmentPending = reassignmentPending,
)

/**
 * One team-relative division decision, ready for the legibility surfaces (Unit 13). For an **allied**
 * division every command field is populated; for an **enemy** division only [divisionId]/[teamId] and
 * [observableBehaviour] carry meaning (the rest arrive blank/`null`/empty from
 * [DivisionStateSnapshot.redactedForEnemy]) — the surfaces read [allied] to decide what to show.
 *
 * @property sequence monotonic order + attribution key within the scene (R7a).
 * @property allied `true` when the viewer is entitled to this division's full command state.
 */
data class DivisionDecisionEntry(
    val sequence: Long,
    val divisionId: String,
    val teamId: String,
    val allied: Boolean,
    val goal: String,
    val goalState: String,
    val response: StructuredResponse?,
    val reasonCodes: List<DivisionReasonCode>,
    val observableBehaviour: DivisionObservableBehaviour,
    val readableReason: String,
    val reassignmentPending: Boolean,
)

/**
 * The state the three Unit-13 legibility surfaces render, derived entirely from [DivisionDecision]
 * events (R7). No business logic lives here — the composables read it and dispatch selection/mask
 * intents back through the manager.
 *
 * @property log ordered decision history (oldest → newest), capped to [DivisionStatusManager.MAX_LOG_ENTRIES].
 * @property selectedDivisionId the division the detail surface expands, or `null`.
 * @property reasonMasked when `true`, the surfaces hide detailed reason text (AE14 masked review).
 */
data class DivisionStatusUiState(
    val log: List<DivisionDecisionEntry> = emptyList(),
    val selectedDivisionId: String? = null,
    val reasonMasked: Boolean = false,
) {
    /** The latest decision per division (last write wins) — the division-anchored decision cue source. */
    val latestByDivision: Map<String, DivisionDecisionEntry>
        get() = log.associateBy { it.divisionId }

    /** The most recent entry for the selected division, or `null` when nothing is selected/seen yet. */
    val selectedEntry: DivisionDecisionEntry?
        get() = selectedDivisionId?.let { id -> log.lastOrNull { it.divisionId == id } }
}
