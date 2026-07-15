package jez.lastfleetprotocol.prototype.components.game.managers

import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.squadron.EngagementPosture
import jez.lastfleetprotocol.prototype.components.game.squadron.EngagementRange
import jez.lastfleetprotocol.prototype.components.game.squadron.MovementBehaviour
import jez.lastfleetprotocol.prototype.components.game.squadron.OrbitDirection
import jez.lastfleetprotocol.prototype.components.game.squadron.Squadron
import jez.lastfleetprotocol.prototype.components.game.squadron.SquadronStateRecord
import jez.lastfleetprotocol.prototype.components.game.squadron.StandingOrder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The mode the command grammar is currently in (fleet-relative command model). With awaiting-point /
 * tap-to-move removed, the only states are:
 *
 * - [Idle]         no squadron selected — a plot tap can only *select*.
 * - [SelectedIdle] a squadron is selected — a tap selects another squadron, or (on empty space)
 *                  **deselects**. Orders are issued via the command bar buttons (immediate).
 */
enum class CommandMode { Idle, SelectedIdle }

/**
 * Selection-independent, MVI-owned snapshot of the command surface. The contextual command bar
 * reads this; the radar overlay reads [selectedSquadronId] + [mode] so the bar and plot agree.
 *
 * @property selectedSquadronId the currently-selected player squadron's stable id, or `null`.
 * @property mode the active gesture mode (disambiguates the empty-space tap).
 * @property selectedRecord the live canonical state of the selected squadron, or `null` when none
 *   is selected (or it was eliminated). Carries order/combat-state/posture for the bar readout.
 */
data class CommandUiState(
    val selectedSquadronId: String? = null,
    val mode: CommandMode = CommandMode.Idle,
    val selectedRecord: SquadronStateRecord? = null,
)

/**
 * Owns squadron **selection** (by stable `squadronId`) and immediate **order issuance** for the
 * player side (fleet-relative command model). The MVI seam: selection + command state live here,
 * exposed as a [StateFlow], NOT as fields on `InputController`. [GameVM] routes [GameIntent]s
 * through [GameStateManager] to these methods; `InputController` only forwards raw plot taps via
 * [onPlotTap].
 *
 * Orders are immediate (no tapped point); their movement targets are computed from fleet geometry
 * by the squadron tick. A plot tap therefore only selects/cycles/deselects.
 *
 * The manager holds **no** squadron references — it reads them live through [playerSquadrons] /
 * [enemySquadrons] suppliers each call, so it survives membership churn and a re-spawned scene.
 *
 * @param playerSquadrons supplier of the live player-side squadrons (selectable set).
 * @param enemySquadrons supplier of the live enemy-side squadrons (retained for future focus-fire UI).
 */
class SquadronCommandManager(
    private val playerSquadrons: () -> List<Squadron>,
    @Suppress("unused") private val enemySquadrons: () -> List<Squadron>,
) {

    private val _state = MutableStateFlow(CommandUiState())
    val state: StateFlow<CommandUiState> = _state

    /** The live selected squadron, re-resolved each call; `null` if none / eliminated / gone. */
    private fun selected(): Squadron? {
        val id = _state.value.selectedSquadronId ?: return null
        return playerSquadrons().firstOrNull { it.squadronId == id && !it.isEliminated() }
    }

    /**
     * Recompute [CommandUiState] from the live model. Call after any mutation and (cheaply) on
     * plot taps so a squadron that became Eliminated under selection clears gracefully, and the
     * bar's [CommandUiState.selectedRecord] always reflects live state.
     */
    private fun refresh(mode: CommandMode) {
        val sel = selected()
        if (sel == null) {
            _state.value = CommandUiState()
            return
        }
        _state.value = CommandUiState(
            selectedSquadronId = sel.squadronId,
            mode = mode,
            selectedRecord = sel.stateRecord(),
        )
    }

    // ---- Selection ----------------------------------------------------------

    /**
     * Select the player squadron with [squadronId] (intent: tapped own squadron) →
     * [CommandMode.SelectedIdle]. Selecting an unknown or eliminated squadron is a no-op (defensive).
     */
    fun selectSquadron(squadronId: String) {
        val sq = playerSquadrons().firstOrNull { it.squadronId == squadronId && !it.isEliminated() }
            ?: return
        _state.value = CommandUiState(
            selectedSquadronId = sq.squadronId,
            mode = CommandMode.SelectedIdle,
            selectedRecord = sq.stateRecord(),
        )
    }

    /** Clear selection → [CommandMode.Idle]. */
    fun deselect() {
        _state.value = CommandUiState()
    }

    // ---- Order issuance -----------------------------------------------------

    /**
     * Issue an immediate [StandingOrder] (Ready / Hold / Assault / AttackFlank / Withdraw) on the
     * selected squadron. No-op with no live selection. A new order breaks any engagement lock
     * (handled by [Squadron.issue]). Stays in [CommandMode.SelectedIdle].
     */
    fun issueOrder(order: StandingOrder) {
        val sq = selected() ?: return
        sq.issue(order)
        refresh(CommandMode.SelectedIdle)
    }

    /**
     * Toggle a posture axis on the selected squadron (R6). Immediate; never changes the standing
     * order / combat state. No-op with no selection.
     */
    fun togglePosture(axis: PostureAxis) {
        val sq = selected() ?: return
        // A player toggle always produces an *explicit* posture (the top of the precedence chain). If
        // the squadron was unspecified (U5), start from the displayed Default and flip from there.
        val current = sq.posture ?: EngagementPosture.Default
        val next = when (axis) {
            PostureAxis.Movement -> current.copy(
                movement = if (current.movement == MovementBehaviour.Orbit) {
                    MovementBehaviour.Chase
                } else {
                    MovementBehaviour.Orbit
                },
            )

            // Range cycles through all three bands (Phase-4 added Far): Effective → Close → Far → …
            PostureAxis.Range -> current.copy(
                range = when (current.range) {
                    EngagementRange.Effective -> EngagementRange.Close
                    EngagementRange.Close -> EngagementRange.Far
                    EngagementRange.Far -> EngagementRange.Effective
                },
            )
        }
        sq.setPosture(next)
        refresh(_state.value.mode)
    }

    /**
     * Cycle the selected squadron's flank-side preference: **Auto** (side-of-axis) → **Clockwise** →
     * **Counter-clockwise** → Auto. Lets the player steer a centrally-located squadron to a chosen
     * flank (so cruiser + frigates don't split). Immediate; persists until changed. No-op with no
     * selection.
     */
    fun cycleFlankPreference() {
        val sq = selected() ?: return
        val next = when (sq.flankOverride) {
            null -> OrbitDirection.Clockwise
            OrbitDirection.Clockwise -> OrbitDirection.CounterClockwise
            OrbitDirection.CounterClockwise -> null
        }
        sq.setFlankOverride(next)
        refresh(_state.value.mode)
    }

    // ---- Plot taps (forwarded from InputController) -------------------------

    /**
     * A coarse plot tap at world [scenePos]. [playerCandidates] / [enemyCandidates] are the player /
     * enemy squadrons whose selection target contains the tap, **nearest-first** (resolved by
     * `InputController`). With awaiting-point gone, a tap only ever selects/cycles/deselects:
     *
     * - tap on own squadron(s) → **select**; a repeat tap on the *same* overlapping set **cycles**.
     * - [CommandMode.SelectedIdle] + empty space → **deselect**.
     * - [CommandMode.Idle] + empty space → no-op.
     *
     * Tapping an *enemy* is ignored (one selects own squadrons only; manual focus-fire is deferred).
     */
    @Suppress("UNUSED_PARAMETER")
    fun onPlotTap(
        scenePos: SceneOffset,
        playerCandidates: List<String>,
        enemyCandidates: List<String>,
    ) {
        if (playerCandidates.isNotEmpty()) {
            selectOrCycle(playerCandidates)
        } else if (_state.value.mode == CommandMode.SelectedIdle) {
            deselect()
        }
    }

    /**
     * The candidate set the last selection tap resolved to. A tap whose candidate **set** matches
     * this one is treated as a repeat on the same overlapping region → cycle to the next candidate.
     */
    private var lastSelectionCandidateSet: Set<String> = emptySet()

    /**
     * Select from [candidates] (nearest-first), cycling on a repeat tap of the same overlapping set:
     * if the currently-selected squadron is among the same candidate set as last time, advance to the
     * next; otherwise select the nearest. Keeps stacked/overlapping squadrons all reachable.
     */
    private fun selectOrCycle(candidates: List<String>) {
        val current = _state.value.selectedSquadronId
        val sameRegion = candidates.toSet() == lastSelectionCandidateSet
        val target = if (sameRegion && current != null && current in candidates) {
            candidates[(candidates.indexOf(current) + 1) % candidates.size]
        } else {
            candidates.first()
        }
        lastSelectionCandidateSet = candidates.toSet()
        selectSquadron(target)
    }

    /**
     * Re-derive the published state from the live model without changing mode/selection — call each
     * frame (cheap) so a squadron eliminated under selection clears, and the bar's readout tracks
     * live squadron changes (order / combat-state / posture).
     */
    fun syncFromModel() {
        refresh(_state.value.mode)
    }

    /** Reset to no-selection (scene cleared/restarted). */
    fun reset() {
        _state.value = CommandUiState()
    }
}

/** The two orthogonal posture axes (R6), each toggled independently. */
enum class PostureAxis { Movement, Range }
