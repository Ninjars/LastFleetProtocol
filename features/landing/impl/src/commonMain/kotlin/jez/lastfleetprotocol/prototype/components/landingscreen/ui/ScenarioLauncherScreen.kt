package jez.lastfleetprotocol.prototype.components.landingscreen.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.ScenarioChoice
import jez.lastfleetprotocol.prototype.ui.common.HandleSideEffect
import jez.lastfleetprotocol.prototype.ui.common.composables.LFTextButton
import jez.lastfleetprotocol.prototype.ui.navigation.LFNavDestination
import jez.lastfleetprotocol.prototype.ui.resources.LFRes
import me.tatarka.inject.annotations.Assisted
import me.tatarka.inject.annotations.Inject
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import java.util.function.Consumer

typealias ScenarioLauncherScreen = @Composable (NavController) -> Unit

@Inject
@Composable
fun ScenarioLauncherScreen(
    viewModelFactory: () -> ScenarioLauncherVM,
    @Assisted navController: NavController,
) {
    val viewModel = viewModel { viewModelFactory() }
    viewModel.HandleSideEffect {
        when (it) {
            is ScenarioLauncherSideEffect.LaunchGame -> navController.navigate(LFNavDestination.GAME)
            is ScenarioLauncherSideEffect.NavigateBack -> navController.popBackStack()
        }
    }
    ScenarioLauncherContent(
        state = viewModel.state.collectAsStateWithLifecycle().value,
        eventHandler = viewModel,
    )
}

@Composable
private fun ScenarioLauncherContent(
    state: ScenarioLauncherState,
    eventHandler: Consumer<ScenarioLauncherIntent>,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.systemBars)
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        Text(
            text = stringResource(LFRes.String.scenario_launcher_title),
            style = MaterialTheme.typography.headlineSmall,
        )
        Spacer(Modifier.height(16.dp))

        AdmiralSelectorRow(
            labelRes = LFRes.String.scenario_launcher_player_admiral,
            selected = state.playerAdmiral,
            onSelect = { eventHandler.accept(ScenarioLauncherIntent.SelectPlayerAdmiral(it)) },
        )
        Spacer(Modifier.height(8.dp))
        AdmiralSelectorRow(
            labelRes = LFRes.String.scenario_launcher_enemy_admiral,
            selected = state.enemyAdmiral,
            onSelect = { eventHandler.accept(ScenarioLauncherIntent.SelectEnemyAdmiral(it)) },
        )

        Spacer(Modifier.height(12.dp))

        // Doctrine (Phase 4): a side with a battleplan runs a BattleplanAdmiral, overriding its admiral.
        DoctrineSelectorRow(
            labelRes = LFRes.String.scenario_launcher_player_doctrine,
            selected = state.playerDoctrine,
            onSelect = { eventHandler.accept(ScenarioLauncherIntent.SelectPlayerDoctrine(it)) },
        )
        Spacer(Modifier.height(8.dp))
        DoctrineSelectorRow(
            labelRes = LFRes.String.scenario_launcher_enemy_doctrine,
            selected = state.enemyDoctrine,
            onSelect = { eventHandler.accept(ScenarioLauncherIntent.SelectEnemyDoctrine(it)) },
        )
        Spacer(Modifier.height(8.dp))
        InterventionSelectorRow(
            selected = state.intervention,
            onSelect = { eventHandler.accept(ScenarioLauncherIntent.SelectIntervention(it)) },
        )

        Spacer(Modifier.height(16.dp))
        HorizontalDivider()
        Spacer(Modifier.height(16.dp))

        state.choices.forEach { choice ->
            ScenarioRow(
                choice = choice,
                onLaunch = { eventHandler.accept(ScenarioLauncherIntent.LaunchClicked(choice)) },
            )
            Spacer(Modifier.height(16.dp))
        }

        HorizontalDivider()
        Spacer(Modifier.height(16.dp))
        LFTextButton(textRes = LFRes.String.scenario_launcher_back) {
            eventHandler.accept(ScenarioLauncherIntent.BackClicked)
        }
    }
}

@Composable
private fun ScenarioRow(
    choice: ScenarioChoice,
    onLaunch: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(text = choice.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(text = choice.description, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(8.dp))
        LFTextButton(textRes = LFRes.String.scenario_launcher_launch, onClick = onLaunch)
    }
}

@Composable
private fun AdmiralSelectorRow(
    labelRes: StringResource,
    selected: AdmiralSelection,
    onSelect: (AdmiralSelection) -> Unit,
) {
    Text(text = stringResource(labelRes), style = MaterialTheme.typography.labelLarge)
    Spacer(Modifier.height(4.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.Start)) {
        AdmiralSelection.entries.forEach { option ->
            val prefix = if (option == selected) "● " else "○ " // ● selected / ○ not
            LFTextButton(
                text = prefix + stringResource(option.labelRes()),
                fillWidth = false,
                onClick = { onSelect(option) },
            )
        }
    }
}

private fun AdmiralSelection.labelRes(): StringResource = when (this) {
    AdmiralSelection.AUTO -> LFRes.String.admiral_auto
    AdmiralSelection.PASSIVE -> LFRes.String.admiral_passive
    AdmiralSelection.RANDOM -> LFRes.String.admiral_random
    AdmiralSelection.SCRIPTED -> LFRes.String.admiral_scripted
}

@Composable
private fun DoctrineSelectorRow(
    labelRes: StringResource,
    selected: DoctrineSelection,
    onSelect: (DoctrineSelection) -> Unit,
) {
    Text(text = stringResource(labelRes), style = MaterialTheme.typography.labelLarge)
    Spacer(Modifier.height(4.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.Start)) {
        DoctrineSelection.entries.forEach { option ->
            val prefix = if (option == selected) "● " else "○ "
            LFTextButton(
                text = prefix + stringResource(option.labelRes()),
                fillWidth = false,
                onClick = { onSelect(option) },
            )
        }
    }
}

@Composable
private fun InterventionSelectorRow(
    selected: InterventionSelection,
    onSelect: (InterventionSelection) -> Unit,
) {
    Text(text = stringResource(LFRes.String.scenario_launcher_intervention), style = MaterialTheme.typography.labelLarge)
    Spacer(Modifier.height(4.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.Start)) {
        InterventionSelection.entries.forEach { option ->
            val prefix = if (option == selected) "● " else "○ "
            LFTextButton(
                text = prefix + stringResource(option.labelRes()),
                fillWidth = false,
                onClick = { onSelect(option) },
            )
        }
    }
}

private fun DoctrineSelection.labelRes(): StringResource = when (this) {
    DoctrineSelection.NONE -> LFRes.String.doctrine_none
    DoctrineSelection.ASSAULT -> LFRes.String.doctrine_assault
    DoctrineSelection.SKIRMISH -> LFRes.String.doctrine_skirmish
}

private fun InterventionSelection.labelRes(): StringResource = when (this) {
    InterventionSelection.STATIC -> LFRes.String.intervention_static
    InterventionSelection.ACTIVE -> LFRes.String.intervention_active
}
