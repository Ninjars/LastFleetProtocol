package jez.lastfleetprotocol.prototype.components.game.managers

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.squadron.EngagementRange
import jez.lastfleetprotocol.prototype.components.game.squadron.FocusFire
import jez.lastfleetprotocol.prototype.components.game.squadron.MovementBehaviour
import jez.lastfleetprotocol.prototype.components.game.squadron.Squadron
import jez.lastfleetprotocol.prototype.components.game.squadron.SquadronOrder
import jez.lastfleetprotocol.prototype.components.game.squadron.SquadronStateRecord
import jez.lastfleetprotocol.prototype.components.game.utils.centroidOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The mode the command grammar is currently in (Unit 7). Disambiguates the *identical*
 * empty-space tap gesture (see [SquadronCommandManager.onPlotTap]):
 *
 * - [Idle]                no squadron selected — a plot tap can only *select*.
 * - [SelectedIdle]        a squadron is selected, no verb armed — a tap selects another
 *                         squadron, or (on empty space) **deselects**.
 * - [AwaitingPoint]       a positional verb (Advance/Reposition) is armed — the next tap on
 *                         empty space is the **destination** (mode disambiguates from deselect).
 * - [AwaitingFocusTarget] focus-fire is armed — the next enemy tap **designates**; a tap on
 *                         empty/friendly **cancels** the arm.
 */
enum class CommandMode { Idle, SelectedIdle, AwaitingPoint, AwaitingFocusTarget }

/**
 * The positional verb a player armed while in [CommandMode.AwaitingPoint]. Only Advance and
 * Reposition are two-step (they need a point); Hold/Withdraw/Engage issue immediately and never
 * enter awaiting-point.
 */
enum class PositionalVerb { Advance, Reposition }

/**
 * Selection-independent, MVI-owned snapshot of the command surface (Unit 7). The contextual
 * command bar reads this; the radar overlay (Unit 8) reads [selectedSquadronId] + [mode] so the
 * bar and plot agree. Held in a [StateFlow] by [SquadronCommandManager] — selection/command state
 * is NOT on the `InputController` actor (it has no flow and is unreachable from the VM).
 *
 * @property selectedSquadronId the currently-selected player squadron's stable id, or `null`.
 * @property mode the active gesture mode (disambiguates the empty-space tap).
 * @property armedVerb the positional verb being placed while [mode] is [CommandMode.AwaitingPoint].
 * @property selectedRecord the live canonical state of the selected squadron, or `null` when none
 *   is selected (or it was eliminated). Carries role/state/posture/focus for the bar readout.
 */
data class CommandUiState(
    val selectedSquadronId: String? = null,
    val mode: CommandMode = CommandMode.Idle,
    val armedVerb: PositionalVerb? = null,
    val selectedRecord: SquadronStateRecord? = null,
)

/**
 * Owns squadron **selection** (by stable `squadronId`) and the verb/mode **state machine**
 * (selected-idle → verb armed → awaiting-point → issued) for the player side (Unit 7). The MVI
 * seam: selection + command state live here, exposed as a [StateFlow], NOT as fields on
 * `InputController`. [GameVM] routes [GameIntent]s through [GameStateManager] to these methods
 * (mirroring the `showRangeRings`/`setRangeRingsVisible` round-trip); `InputController` only
 * forwards raw plot taps via [onPlotTap].
 *
 * The manager holds **no** squadron references — it reads them live through [playerSquadrons] /
 * [enemySquadrons] suppliers each call, so it survives membership churn and a re-spawned scene
 * without re-wiring. Selection holds the id; the live squadron is re-resolved every read.
 *
 * Pure of Kubriko and Compose: unit-testable as the command core. The command bar composable is
 * the visual half and is not unit-tested.
 *
 * `InputController` resolves a tapped ship → its player/enemy squadron id (it owns the
 * ship↔squadron binding) and passes those ids into [onPlotTap]; the manager itself never sees
 * `Ship`.
 *
 * @param playerSquadrons supplier of the live player-side squadrons (selectable set).
 * @param enemySquadrons supplier of the live enemy-side squadrons (focus-fire designation target).
 */
class SquadronCommandManager(
    private val playerSquadrons: () -> List<Squadron>,
    private val enemySquadrons: () -> List<Squadron>,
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
    private fun refresh(mode: CommandMode, armedVerb: PositionalVerb?) {
        val sel = selected()
        if (sel == null) {
            // Selection cleared (deselected, eliminated, or scene gone) → reset to Idle.
            _state.value = CommandUiState(
                selectedSquadronId = null,
                mode = CommandMode.Idle,
                armedVerb = null,
                selectedRecord = null,
            )
            return
        }
        _state.value = CommandUiState(
            selectedSquadronId = sel.squadronId,
            mode = mode,
            armedVerb = armedVerb,
            selectedRecord = sel.stateRecord(),
        )
    }

    // ---- Selection ----------------------------------------------------------

    /**
     * Select the player squadron with [squadronId] (intent: tapped own squadron). Clears any armed
     * verb / focus-fire mode → [CommandMode.SelectedIdle]. Selecting an unknown or eliminated
     * squadron is a no-op (defensive). Re-selecting the same squadron just resets to selected-idle.
     */
    fun selectSquadron(squadronId: String) {
        val sq = playerSquadrons().firstOrNull { it.squadronId == squadronId && !it.isEliminated() }
            ?: return
        _state.value = CommandUiState(
            selectedSquadronId = sq.squadronId,
            mode = CommandMode.SelectedIdle,
            armedVerb = null,
            selectedRecord = sq.stateRecord(),
        )
    }

    /** Clear selection → [CommandMode.Idle]. */
    fun deselect() {
        _state.value = CommandUiState()
    }

    // ---- Verb issuance ------------------------------------------------------

    /**
     * Arm a positional verb (Advance/Reposition) → [CommandMode.AwaitingPoint]; the next empty-space
     * plot tap supplies the destination. No-op with no live selection. Re-arming a different verb
     * just swaps the armed verb; re-arming the same verb is the cancel path (see [GameVM]) — here it
     * is treated as a fresh arm and the caller decides cancel-vs-rearm, so this method always arms.
     */
    fun armPositionalVerb(verb: PositionalVerb) {
        if (selected() == null) return
        refresh(CommandMode.AwaitingPoint, verb)
    }

    /**
     * Issue an immediate (no-point) verb on the selected squadron: Hold, Withdraw, or Engage.
     * Withdraw falls back away from the enemy centroid by a fixed distance. No-op with no selection.
     * After issuing, returns to [CommandMode.SelectedIdle] (any armed verb / focus mode is dropped).
     */
    fun issueImmediateVerb(verb: ImmediateVerb) {
        val sq = selected() ?: return
        when (verb) {
            ImmediateVerb.Hold -> sq.issue(SquadronOrder.Hold)
            ImmediateVerb.Engage -> sq.issue(SquadronOrder.Engage)
            ImmediateVerb.Withdraw -> sq.issue(SquadronOrder.Withdraw(withdrawDirection(sq)))
        }
        refresh(CommandMode.SelectedIdle, null)
    }

    /**
     * Toggle a posture axis on the selected squadron (R6). Immediate; never changes the movement
     * verb/state. Pre-settable while not committed (the standing posture used on the next Engage).
     * No-op with no selection. Stays in the current mode (posture is orthogonal to verb arming).
     */
    fun togglePosture(axis: PostureAxis) {
        val sq = selected() ?: return
        val current = sq.posture
        val next = when (axis) {
            PostureAxis.Movement -> current.copy(
                movement = if (current.movement == MovementBehaviour.Orbit) {
                    MovementBehaviour.Chase
                } else {
                    MovementBehaviour.Orbit
                },
            )

            PostureAxis.Range -> current.copy(
                range = if (current.range == EngagementRange.Effective) {
                    EngagementRange.Close
                } else {
                    EngagementRange.Effective
                },
            )
        }
        sq.setPosture(next)
        refresh(_state.value.mode, _state.value.armedVerb)
    }

    /**
     * Arm focus-fire mode → [CommandMode.AwaitingFocusTarget] (next enemy tap designates). If
     * focus-fire is **already set** on the selected squadron, this instead **clears** it (toggle
     * semantics per the design: tapping the toggle again clears). No-op with no selection.
     */
    fun toggleFocusFire() {
        val sq = selected() ?: return
        if (sq.focusFire != FocusFire.None) {
            sq.designateFocusFire(FocusFire.None)
            refresh(CommandMode.SelectedIdle, null)
        } else {
            refresh(CommandMode.AwaitingFocusTarget, null)
        }
    }

    // ---- Cancel -------------------------------------------------------------

    /**
     * Cancel the current arm (re-tap armed verb / Cancel affordance / Esc): drop awaiting-point or
     * awaiting-focus back to [CommandMode.SelectedIdle] without issuing. No-op if nothing is armed
     * (stays selected-idle) or nothing is selected (stays idle).
     */
    fun cancel() {
        if (selected() == null) {
            deselect()
            return
        }
        refresh(CommandMode.SelectedIdle, null)
    }

    // ---- Plot taps (forwarded from InputController) -------------------------

    /**
     * A coarse plot tap at world [scenePos]. [playerCandidates] / [enemyCandidates] are the player /
     * enemy squadrons whose selection target contains the tap, **nearest-first** (resolved by
     * `InputController` from the per-ship + centroid hit circles; either list may be empty). The mode
     * disambiguates the otherwise-identical empty-space tap:
     *
     * - tap on own squadron(s) → **select**; a repeated tap on the *same* overlapping set **cycles**
     *   to the next candidate (consistent order), so stacked squadrons are all reachable. (In any mode.)
     * - [CommandMode.AwaitingPoint] + empty space → issue the armed positional verb to [scenePos].
     * - [CommandMode.AwaitingFocusTarget] + enemy → designate focus-fire (cycles overlapping enemies);
     *   + empty/friendly → cancel.
     * - [CommandMode.SelectedIdle] + empty space → **deselect**.
     * - [CommandMode.Idle] + empty space → no-op.
     *
     * Tapping an *enemy* outside focus-arm is ignored (one selects own squadrons only). All issuance
     * is a no-op without a live selection.
     */
    fun onPlotTap(
        scenePos: SceneOffset,
        playerCandidates: List<String>,
        enemyCandidates: List<String>,
    ) {
        // The MODE decides what a tap means — armed modes consume the tap as a destination/target
        // even when it lands on (the generous selection radius of) a squadron, so you can reposition
        // onto/near your own ships and designate a stacked enemy. Selection + cycling apply ONLY in
        // the non-armed modes; to re-select while armed, cancel first.
        when (_state.value.mode) {
            CommandMode.AwaitingPoint -> {
                val sq = selected()
                val verb = _state.value.armedVerb
                if (sq == null || verb == null) {
                    // Defensive: selection lost / no verb → drop arm.
                    cancel()
                    return
                }
                val order = when (verb) {
                    PositionalVerb.Advance -> SquadronOrder.Advance.ToPoint(scenePos)
                    PositionalVerb.Reposition -> SquadronOrder.Reposition(scenePos)
                }
                sq.issue(order)
                refresh(CommandMode.SelectedIdle, null)
            }

            CommandMode.AwaitingFocusTarget -> {
                val sq = selected()
                val enemyId = enemyCandidates.firstOrNull()
                if (sq != null && enemyId != null) {
                    // Coarse tap → whole-enemy-squadron focus (FocusFire.Squadron): BasicAI picks the
                    // nearest surviving member and re-picks as members die (R7 squadron focus). A
                    // per-ship FocusFire.Ship would need a clean enemy member id from the tap; the
                    // coarse squadron designation is the documented choice for a finger-sized tap.
                    sq.designateFocusFire(FocusFire.Squadron(enemyId))
                    refresh(CommandMode.SelectedIdle, null)
                } else {
                    // Empty / friendly tap in focus-arm = cancel.
                    cancel()
                }
            }

            CommandMode.Idle,
            CommandMode.SelectedIdle -> {
                // Non-armed: tapping own squadron(s) (re)selects; repeated taps on the same
                // overlapping set cycle through them. An empty-space tap with a selection deselects
                // (squadron move is the explicit Reposition/Advance verb — deliberate break from the
                // Phase 1 tap-to-move). Empty tap with no selection is a no-op.
                if (playerCandidates.isNotEmpty()) {
                    selectOrCycle(playerCandidates)
                } else if (_state.value.mode == CommandMode.SelectedIdle) {
                    deselect()
                }
            }
        }
    }

    /**
     * The candidate set the last selection tap resolved to. A tap whose candidate **set** matches
     * this one is treated as a repeat on the same overlapping region → cycle to the next candidate;
     * a tap resolving to a different set restarts at its nearest candidate. Set (not list) equality
     * so slight per-frame ship motion between taps doesn't reset the cycle.
     */
    private var lastSelectionCandidateSet: Set<String> = emptySet()

    /**
     * Select from [candidates] (nearest-first), cycling on a repeat tap of the same overlapping set:
     * if the currently-selected squadron is among the same candidate set as last time, advance to the
     * next; otherwise select the nearest. Keeps stacked/overlapping squadrons all reachable by
     * repeated taps in a consistent order.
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
     * frame (cheap) so a squadron eliminated under selection clears, and the bar's readout (state /
     * posture / focus) tracks live squadron changes (e.g. a Reposition completing → Idle).
     */
    fun syncFromModel() {
        refresh(_state.value.mode, _state.value.armedVerb)
    }

    /** Reset to no-selection (scene cleared/restarted). */
    fun reset() {
        _state.value = CommandUiState()
    }

    private fun withdrawDirection(sq: Squadron): SceneOffset {
        val fallbackX = (-WITHDRAW_DISTANCE_M).sceneUnit
        val zero = 0f.sceneUnit
        val anchor = sq.anchor() ?: return SceneOffset(fallbackX, zero)
        // No threat reference — fall back along -X by a fixed distance.
        val threat = enemySquadrons().mapNotNull { it.anchor() }.centroidOrNull()
            ?: return SceneOffset(fallbackX, zero)
        // Unit vector pointing away from the threat centroid, scaled to the fall-back distance.
        val dx = anchor.x.raw - threat.x.raw
        val dy = anchor.y.raw - threat.y.raw
        val len = kotlin.math.sqrt(dx * dx + dy * dy)
        if (len < 1e-3f) {
            return SceneOffset(fallbackX, zero)
        }
        val nx = dx / len * WITHDRAW_DISTANCE_M
        val ny = dy / len * WITHDRAW_DISTANCE_M
        return SceneOffset(nx.sceneUnit, ny.sceneUnit)
    }

    companion object {
        /** Fixed fall-back distance (m) a Withdraw retreats from the threat centroid. Tunable. */
        const val WITHDRAW_DISTANCE_M = 1500f
    }
}

/** Immediate (no-point) movement verbs — issued on a single tap, never enter awaiting-point. */
enum class ImmediateVerb { Hold, Withdraw, Engage }

/** The two orthogonal posture axes (R6), each toggled independently. */
enum class PostureAxis { Movement, Range }
