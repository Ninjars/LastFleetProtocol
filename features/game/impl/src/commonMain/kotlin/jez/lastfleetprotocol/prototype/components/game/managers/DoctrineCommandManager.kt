package jez.lastfleetprotocol.prototype.components.game.managers

import jez.lastfleetprotocol.prototype.components.game.squadron.BattleplanAdmiral
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The player's **doctrine command** seam (Unit B4.1). Layered on top of the per-squadron
 * [SquadronCommandManager]: while the player side runs a battleplan, this exposes the plan-relative
 * intervention verb the B3 re-gate validated — **Concentrate** — which toggles the plan's execution
 * between faithful (STATIC) and the mass-concentration intervention (send the hammer onto the weakest
 * enemy wing; re-target every beat). It is the human doing, on demand, what the scripted ACTIVE proxy
 * did automatically — the whole point of the agency layer.
 *
 * A single **R21 cooldown** throttles the toggle so it is a committed decision, not a spam button (and
 * so the same throttle can be mirrored onto the harness agency admiral for measurement fairness). The
 * cooldown is sim-time driven ([tick]) and drives only UI/gating — the deterministic combat is affected
 * only through the bound admiral's latch, which no headless sweep ever toggles, so determinism holds.
 *
 * Owned by [GameStateManager] (like [SquadronCommandManager]); state is a [StateFlow] the command bar reads.
 */
class DoctrineCommandManager {

    private val _state = MutableStateFlow(DoctrineCommandUiState())
    val state: StateFlow<DoctrineCommandUiState> = _state

    /** The player's plan admiral for the current battle, or `null` when the player runs no plan. */
    private var admiral: BattleplanAdmiral? = null

    /** Remaining R21 cooldown (ms) before the toggle is available again. */
    private var cooldownRemainingMs: Int = 0

    /**
     * Bind the player's plan admiral for a fresh battle (or `null` when the player has no plan). Resets
     * the cooldown. Called from [GameStateManager.startScene] after the player admiral is resolved.
     */
    fun bind(playerAdmiral: BattleplanAdmiral?) {
        admiral = playerAdmiral?.takeIf { it.hasConcentratingRole }
        cooldownRemainingMs = 0
        refresh()
    }

    /**
     * Toggle the doctrine concentration intervention on the player's plan. No-op when the player has no
     * concentrating plan or the R21 cooldown is still running. Arms the cooldown on a successful toggle.
     */
    fun toggleConcentration() {
        val a = admiral ?: return
        if (cooldownRemainingMs > 0) return
        a.setManualIntervening(!a.isIntervening)
        cooldownRemainingMs = COOLDOWN_MS
        refresh()
    }

    /** Advance the R21 cooldown clock by one sim frame. Called from the sim loop. */
    fun tick(deltaMs: Int) {
        if (cooldownRemainingMs <= 0) return
        cooldownRemainingMs = (cooldownRemainingMs - deltaMs).coerceAtLeast(0)
        refresh()
    }

    private fun refresh() {
        val a = admiral
        _state.value = DoctrineCommandUiState(
            hasPlan = a != null,
            isConcentrating = a?.isIntervening ?: false,
            cooldownRemainingMs = cooldownRemainingMs,
        )
    }

    companion object {
        /** R21 doctrine-command cooldown (ms). Comparable to the ~10 s admiral cadence. **Tunable.** */
        const val COOLDOWN_MS = 8_000
    }
}

/**
 * The command-bar readout for the doctrine verb (B4.1).
 *
 * @property hasPlan the player is running a concentrating plan (else the verb is hidden/disabled).
 * @property isConcentrating the plan is currently intervening (mass-concentrating), not faithful.
 * @property cooldownRemainingMs R21 cooldown left before the toggle re-enables (0 = ready).
 */
data class DoctrineCommandUiState(
    val hasPlan: Boolean = false,
    val isConcentrating: Boolean = false,
    val cooldownRemainingMs: Int = 0,
) {
    /** The verb is actionable: the player has a plan and the cooldown has elapsed. */
    val canToggle: Boolean get() = hasPlan && cooldownRemainingMs <= 0
}
