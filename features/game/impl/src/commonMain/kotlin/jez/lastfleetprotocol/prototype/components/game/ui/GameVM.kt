package jez.lastfleetprotocol.prototype.components.game.ui

import androidx.lifecycle.viewModelScope
import com.pandulapeter.kubriko.Kubriko
import com.pandulapeter.kubriko.helpers.ManualTickSource
import com.pandulapeter.kubriko.manager.ViewportManager
import com.pandulapeter.kubriko.pointerInput.PointerInputManager
import jez.lastfleetprotocol.prototype.components.game.GameStateHolder
import jez.lastfleetprotocol.prototype.components.game.managers.CommandUiState
import jez.lastfleetprotocol.prototype.components.game.managers.DoctrineCommandUiState
import jez.lastfleetprotocol.prototype.components.game.managers.DivisionStatusUiState
import jez.lastfleetprotocol.prototype.components.game.managers.GameStateManager
import jez.lastfleetprotocol.prototype.components.game.managers.GameStateManager.GameResult
import jez.lastfleetprotocol.prototype.components.game.managers.PostureAxis
import jez.lastfleetprotocol.prototype.components.game.squadron.StandingOrder
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.PendingScenario
import jez.lastfleetprotocol.prototype.ui.common.ViewModelContract
import jez.lastfleetprotocol.prototype.utils.export.DevToolsGate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import me.tatarka.inject.annotations.Inject

sealed interface GameIntent {
    data object OpenMenuClicked : GameIntent
    data object BackPressed : GameIntent
    data object RestartClicked : GameIntent
    data object ResumeClicked : GameIntent
    data object ExitClicked : GameIntent

    /** Display-layers control (Radar View Phase 1 / U4, R8): flip the range-ring layer. */
    data object ToggleRangeRingsClicked : GameIntent

    /** Display-layers control (Turret-Arcs U1b): flip the turret firing-arc debug layer. */
    data object ToggleTurretArcsClicked : GameIntent

    /** Time controls (Radar View Phase 1 / U6, R15): set the sim-rate multiplier. */
    data class SetSimSpeed(val multiplier: Float) : GameIntent

    // ---- Squadron command (Unit 7) — routed to GameStateManager.commandManager ----

    /** Select a player squadron by its stable id (from a bar list or a resolved plot tap). */
    data class SelectSquadron(val squadronId: String) : GameIntent

    /** Issue an immediate standing order (Ready/Hold/Assault/AttackFlank/Withdraw) on the selection. */
    data class IssueOrder(val order: StandingOrder) : GameIntent

    /** Toggle a posture axis (Movement Orbit↔Chase / Range Effective↔Close) on the selection. */
    data class TogglePosture(val axis: PostureAxis) : GameIntent

    /** Cycle the selection's flank-side preference: Auto → Clockwise → Counter-clockwise → Auto. */
    data object CycleFlankPreference : GameIntent

    /** B4.1: toggle the player plan's mass-concentration intervention (the "Concentrate" doctrine verb). */
    data object ToggleDoctrineConcentration : GameIntent

    /** Unit 13: select a division for the goal/response detail surface (re-select clears it). */
    data class SelectDivision(val divisionId: String) : GameIntent

    /** Unit 13: hide/reveal the division decision-log reason text (the AE14 masked-review toggle). */
    data object ToggleDivisionReasonMask : GameIntent
}

data class GameState(
    val kubriko: Kubriko,
    val viewportManager: ViewportManager,
    val pointerInputManager: PointerInputManager,
    val gameResult: GameResult? = null,
    val isPaused: Boolean = false,
    /**
     * Item C unit 8: gates the in-screen debug overlay. Frozen at VM init from
     * `DevToolsGate.isAvailable` — true on Desktop with `lfp.repo.root` resolved,
     * false on Android and packaged Desktop builds.
     */
    val canShowDebugOverlay: Boolean = false,
    /**
     * Radar View Phase 1 / U4 (R8): whether the radar draws turret-range rings.
     * Mirrors `GameStateManager.showRangeRings` — the manager owns the value
     * because the `RadarOverlay` it spawns reads it directly.
     */
    val showRangeRings: Boolean = true,
    /**
     * Turret-Arcs U1b: whether the radar draws each turret's firing arc + facing tick.
     * Mirrors `GameStateManager.showTurretArcs`. A dev debug layer, so it defaults **off**.
     */
    val showTurretArcs: Boolean = false,
    /**
     * Radar View Phase 1 / U6 (R15): current sim-rate multiplier. Read by the
     * GameScreen frame loop to scale the per-frame delta fed to the manual tick
     * source; the time-control chips highlight the active value.
     */
    val simSpeedMultiplier: Float = 1f,
    /**
     * Unit 7: the squadron command surface (selection + verb/mode state machine), mirrored from
     * `GameStateManager.commandManager.state`. The contextual command bar reads this; the radar
     * overlay (Unit 8) reads `selectedSquadronId` + `mode` so the bar and plot agree.
     */
    val commandState: CommandUiState = CommandUiState(),
    /**
     * Unit B4.1: the player's doctrine command surface (the plan-relative "Concentrate" verb + R21
     * cooldown), mirrored from `GameStateManager.doctrineCommandManager.state`. The command bar reads
     * this to render the verb (disabled-with-reason when the player has no plan or the cooldown runs).
     */
    val doctrineCommandState: DoctrineCommandUiState = DoctrineCommandUiState(),
    /**
     * Unit 13: the team-relative division legibility surface (decision cue + battle log + selected
     * detail), mirrored from `GameStateManager.divisionStatusManager.state`. All fields are already
     * derived through the team-relative observer contract (R7); the panel reads this with no logic.
     */
    val divisionStatusState: DivisionStatusUiState = DivisionStatusUiState(),
)

sealed interface GameSideEffect {
    data object NavigateBack : GameSideEffect
}

@Inject
class GameVM(
    gameStateHolder: GameStateHolder,
    private val gameStateManager: GameStateManager,
    pendingScenario: PendingScenario,
    private val viewportManager: ViewportManager,
    private val pointerInputManager: PointerInputManager,
    devToolsGate: DevToolsGate,
    /**
     * Manual tick source for the game Kubriko (U6, R15). Exposed so [GameScreen]
     * can `start()` it and pump `tick(delta × multiplier)` from its frame loop —
     * nothing else drives it (the engine viewport loop only auto-ticks a
     * `ViewportFrameTickSource`).
     */
    val manualTickSource: ManualTickSource,
) : ViewModelContract<GameIntent, GameState, GameSideEffect>() {

    /**
     * Consumed at construction so the production Play-from-landing path that
     * follows a scenario-builder launch never replays stale slots. Read-and-
     * cleared in one step; persistence of "what is currently running" lives
     * in `GameStateManager.lastLaunched`, not here.
     */
    private val pendingLaunch = pendingScenario.consume()

    /**
     * Item C unit 8: gate snapshot taken once at construction. The gate's
     * underlying value (system property + filesystem) doesn't change at
     * runtime, so a one-shot read is sufficient — mirrors LandingVM's
     * `canShowDevTools` pattern from item B.
     */
    private val canShowDebugOverlay: Boolean = devToolsGate.isAvailable

    private val _isPaused = MutableStateFlow(false)
    private val _simSpeed = MutableStateFlow(1f)

    override val state: StateFlow<GameState> = combine(
        gameStateManager.displayedResult,
        _isPaused,
        // The two display-layer flags folded into one arg so the typed 5-ary combine still fits.
        combine(gameStateManager.showRangeRings, gameStateManager.showTurretArcs) { rings, arcs ->
            rings to arcs
        },
        _simSpeed,
        // Player command + legibility surfaces folded into one arg so the typed 5-ary combine still
        // fits (B4.1 + Unit 13): squadron command, doctrine command, and the division status readout.
        combine(
            gameStateManager.commandState,
            gameStateManager.doctrineCommandState,
            gameStateManager.divisionStatusState,
        ) { squad, doctrine, division -> Triple(squad, doctrine, division) },
    ) { result, paused, layers, simSpeed, command ->
        GameState(
            kubriko = gameStateHolder.gameKubriko,
            viewportManager = viewportManager,
            pointerInputManager = pointerInputManager,
            gameResult = result,
            isPaused = paused && result == null, // Don't show pause when game is over
            canShowDebugOverlay = canShowDebugOverlay,
            showRangeRings = layers.first,
            showTurretArcs = layers.second,
            simSpeedMultiplier = simSpeed,
            commandState = command.first,
            doctrineCommandState = command.second,
            divisionStatusState = command.third,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        GameState(
            kubriko = gameStateHolder.gameKubriko,
            viewportManager = viewportManager,
            pointerInputManager = pointerInputManager,
            canShowDebugOverlay = canShowDebugOverlay,
        ),
    )

    override fun accept(intent: GameIntent) {
        when (intent) {
            GameIntent.OpenMenuClicked -> pause()
            GameIntent.BackPressed -> {
                if (_isPaused.value) {
                    exit()
                } else {
                    pause()
                }
            }

            GameIntent.ResumeClicked -> resume()
            GameIntent.RestartClicked -> {
                _isPaused.value = false
                viewModelScope.launch { gameStateManager.restartScene() }
            }

            GameIntent.ExitClicked -> exit()

            GameIntent.ToggleRangeRingsClicked -> gameStateManager.setRangeRingsVisible(
                !gameStateManager.showRangeRings.value,
            )

            GameIntent.ToggleTurretArcsClicked -> gameStateManager.setTurretArcsVisible(
                !gameStateManager.showTurretArcs.value,
            )

            is GameIntent.SetSimSpeed -> _simSpeed.value = intent.multiplier

            // Squadron command (Unit 7) — forwarded to the manager, which owns the state machine
            // (mirrors the showRangeRings round-trip; the composable holds no business logic).
            is GameIntent.SelectSquadron -> gameStateManager.selectSquadron(intent.squadronId)
            is GameIntent.IssueOrder -> gameStateManager.issueOrder(intent.order)
            is GameIntent.TogglePosture -> gameStateManager.togglePosture(intent.axis)
            GameIntent.CycleFlankPreference -> gameStateManager.cycleFlankPreference()
            GameIntent.ToggleDoctrineConcentration -> gameStateManager.toggleDoctrineConcentration()

            // Division legibility (Unit 13) — forwarded to the manager; the panel holds no logic.
            is GameIntent.SelectDivision -> gameStateManager.selectDivision(intent.divisionId)
            GameIntent.ToggleDivisionReasonMask -> gameStateManager.toggleDivisionReasonMask()
        }
    }

    private fun pause() {
        _isPaused.value = true
        gameStateManager.setPaused(true)
    }

    private fun resume() {
        _isPaused.value = false
        gameStateManager.setPaused(false)
    }

    private fun exit() {
        _isPaused.value = false
        viewModelScope.launch {
            gameStateManager.clearScene()
            sendSideEffect(GameSideEffect.NavigateBack)
        }
    }

    fun onWindowFocusLost() {
        // Only auto-pause if the game is actively running (not already paused or finished)
        if (!_isPaused.value && state.value.gameResult == null) {
            pause()
        }
    }

    init {
        // Start the manual tick source synchronously here, during composition,
        // BEFORE KubrikoViewport composes and before startScene runs (U6 fix).
        // The engine's viewport loop auto-starts only a ViewportFrameTickSource, so
        // a ManualTickSource is otherwise initialized only by the GameScreen frame
        // loop — which runs *after* composition, too late: the viewport wires
        // manager modifiers (e.g. PointerInputManager) during composition and they
        // touch their Kubriko scope, which start() → initializeInternal() sets up.
        // `state` is declared above this block, so its eager initial value has
        // already constructed gameKubriko (wiring this tick source to the engine)
        // by now; start() is idempotent and the frame loop then just pumps tick().
        manualTickSource.start()
        viewModelScope.launch {
            pendingLaunch
                ?.let {
                    gameStateManager.startScene(
                        slots = it.slots,
                        playerAdmiral = it.playerAdmiral,
                        enemyAdmiral = it.enemyAdmiral,
                        battleplans = it.battleplans,
                        playerPlanMode = it.playerPlanMode,
                    )
                }
                ?: gameStateManager.startDemoScene()
        }
    }
}
