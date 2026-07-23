package jez.lastfleetprotocol.prototype.components.landingscreen.ui

import androidx.lifecycle.viewModelScope
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.AdmiralKind
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.BattleplanAssignment
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.DoctrineKind
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.PendingScenario
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.PlanExecutionMode
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.ScenarioCatalog
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.ScenarioChoice
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.buildBattleplan
import jez.lastfleetprotocol.prototype.ui.common.ViewModelContract
import jez.lastfleetprotocol.prototype.utils.stateInWhileSubscribed
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import me.tatarka.inject.annotations.Inject

/**
 * How the launcher's admiral selector maps to a concrete [AdmiralKind] at launch. [AUTO] defers to
 * the chosen scenario's recommended pairing ([ScenarioChoice.defaultPlayerAdmiral] /
 * `defaultEnemyAdmiral`) — e.g. the attack-run and spinal matchups recommend a non-passive player so
 * their `Committed`-only behaviours actually run. Overriding to an explicit kind lets the viewer
 * watch a specific admiral behaviour on either side.
 */
enum class AdmiralSelection {
    AUTO, PASSIVE, RANDOM, SCRIPTED;

    fun resolve(default: AdmiralKind): AdmiralKind = when (this) {
        AUTO -> default
        PASSIVE -> AdmiralKind.PASSIVE
        RANDOM -> AdmiralKind.RANDOM
        SCRIPTED -> AdmiralKind.SCRIPTED
    }
}

/**
 * Which battleplan (if any) a side runs (Phase 4 — doctrine). [NONE] leaves the side on its admiral
 * selector (shipped behaviour); a plan makes the side run a `BattleplanAdmiral`, overriding the admiral.
 * The plan is bound to that side's own squadron ids at launch via [buildBattleplan].
 */
enum class DoctrineSelection {
    NONE, ASSAULT, SKIRMISH;

    fun toKind(): DoctrineKind? = when (this) {
        NONE -> null
        ASSAULT -> DoctrineKind.ASSAULT
        SKIRMISH -> DoctrineKind.SKIRMISH
    }
}

/** Player-side plan-execution mode (faithful vs intervening), applied only when the player runs a plan. */
enum class InterventionSelection {
    STATIC, ACTIVE;

    fun toMode(): PlanExecutionMode = when (this) {
        STATIC -> PlanExecutionMode.STATIC
        ACTIVE -> PlanExecutionMode.ACTIVE
    }
}

sealed interface ScenarioLauncherIntent {
    data class SelectPlayerAdmiral(val selection: AdmiralSelection) : ScenarioLauncherIntent
    data class SelectEnemyAdmiral(val selection: AdmiralSelection) : ScenarioLauncherIntent
    data class SelectPlayerDoctrine(val selection: DoctrineSelection) : ScenarioLauncherIntent
    data class SelectEnemyDoctrine(val selection: DoctrineSelection) : ScenarioLauncherIntent
    data class SelectIntervention(val selection: InterventionSelection) : ScenarioLauncherIntent
    data class LaunchClicked(val choice: ScenarioChoice) : ScenarioLauncherIntent
    data object BackClicked : ScenarioLauncherIntent
}

data class ScenarioLauncherState(
    val choices: List<ScenarioChoice>,
    val playerAdmiral: AdmiralSelection,
    val enemyAdmiral: AdmiralSelection,
    val playerDoctrine: DoctrineSelection,
    val enemyDoctrine: DoctrineSelection,
    val intervention: InterventionSelection,
)

sealed interface ScenarioLauncherSideEffect {
    data object LaunchGame : ScenarioLauncherSideEffect
    data object NavigateBack : ScenarioLauncherSideEffect
}

/**
 * Dev-tools test-scenario launcher (main-menu → "Test Scenarios"). Lists the [ScenarioCatalog]
 * matchups and, on launch, writes the chosen scenario's slots + the resolved player/enemy
 * [AdmiralKind] + any selected [DoctrineSelection] battleplan into the shared [PendingScenario]
 * one-shot, then asks the screen to navigate to the game — exactly the seam the scenario builder
 * already uses, so the live battle runs the same spawn path (and same scenario) the headless sweeps do.
 */
@Inject
class ScenarioLauncherVM(
    private val pendingScenario: PendingScenario,
) : ViewModelContract<ScenarioLauncherIntent, ScenarioLauncherState, ScenarioLauncherSideEffect>() {

    private val playerAdmiral = MutableStateFlow(AdmiralSelection.AUTO)
    private val enemyAdmiral = MutableStateFlow(AdmiralSelection.AUTO)
    private val playerDoctrine = MutableStateFlow(DoctrineSelection.NONE)
    private val enemyDoctrine = MutableStateFlow(DoctrineSelection.NONE)
    private val intervention = MutableStateFlow(InterventionSelection.STATIC)

    override val state: StateFlow<ScenarioLauncherState> = combine(
        combine(playerAdmiral, enemyAdmiral) { p, e -> p to e },
        playerDoctrine,
        enemyDoctrine,
        intervention,
    ) { admirals, pDoc, eDoc, interv ->
        ScenarioLauncherState(
            choices = ScenarioCatalog.PICKABLE,
            playerAdmiral = admirals.first,
            enemyAdmiral = admirals.second,
            playerDoctrine = pDoc,
            enemyDoctrine = eDoc,
            intervention = interv,
        )
    }.stateInWhileSubscribed(
        viewModelScope,
        ScenarioLauncherState(
            choices = ScenarioCatalog.PICKABLE,
            playerAdmiral = AdmiralSelection.AUTO,
            enemyAdmiral = AdmiralSelection.AUTO,
            playerDoctrine = DoctrineSelection.NONE,
            enemyDoctrine = DoctrineSelection.NONE,
            intervention = InterventionSelection.STATIC,
        ),
    )

    override fun accept(intent: ScenarioLauncherIntent) {
        when (intent) {
            is ScenarioLauncherIntent.SelectPlayerAdmiral -> playerAdmiral.value = intent.selection
            is ScenarioLauncherIntent.SelectEnemyAdmiral -> enemyAdmiral.value = intent.selection
            is ScenarioLauncherIntent.SelectPlayerDoctrine -> playerDoctrine.value = intent.selection
            is ScenarioLauncherIntent.SelectEnemyDoctrine -> enemyDoctrine.value = intent.selection
            is ScenarioLauncherIntent.SelectIntervention -> intervention.value = intent.selection
            is ScenarioLauncherIntent.LaunchClicked -> launch(intent.choice)
            ScenarioLauncherIntent.BackClicked ->
                viewModelScope.launch { sendSideEffect(ScenarioLauncherSideEffect.NavigateBack) }
        }
    }

    private fun launch(choice: ScenarioChoice) {
        // Consume-on-read transport: set the pending scenario + resolved admirals + any doctrine, then
        // let the screen navigate to the game, whose GameVM.init reads and clears this holder.
        pendingScenario.slots = choice.scenario.slots
        pendingScenario.playerAdmiral = playerAdmiral.value.resolve(choice.defaultPlayerAdmiral)
        pendingScenario.enemyAdmiral = enemyAdmiral.value.resolve(choice.defaultEnemyAdmiral)
        // A side's plan is bound to that side's own squadron ids in the chosen scenario. Null when the
        // side picked NONE; a null assignment on both sides leaves the launch on pure admiral behaviour.
        val player = playerDoctrine.value.toKind()?.let { buildBattleplan(it, choice.scenario, TEAM_PLAYER) }
        val enemy = enemyDoctrine.value.toKind()?.let { buildBattleplan(it, choice.scenario, TEAM_ENEMY) }
        pendingScenario.battleplans = if (player == null && enemy == null) null else BattleplanAssignment(player, enemy)
        pendingScenario.playerPlanMode = intervention.value.toMode()
        viewModelScope.launch { sendSideEffect(ScenarioLauncherSideEffect.LaunchGame) }
    }

    private companion object {
        // Slot team ids (match SpawnSlotConfig.teamId / DemoScenarioPreset). The Ship.TEAM_* constants
        // live in :features:game:impl, downstream of the api types this launcher can see.
        const val TEAM_PLAYER = "player"
        const val TEAM_ENEMY = "enemy"
    }
}
