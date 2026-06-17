package jez.lastfleetprotocol.prototype.components.game.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import jez.lastfleetprotocol.prototype.components.game.managers.CommandMode
import jez.lastfleetprotocol.prototype.components.game.managers.CommandUiState
import jez.lastfleetprotocol.prototype.components.game.managers.ImmediateVerb
import jez.lastfleetprotocol.prototype.components.game.managers.PositionalVerb
import jez.lastfleetprotocol.prototype.components.game.managers.PostureAxis
import jez.lastfleetprotocol.prototype.components.game.squadron.EngagementRange
import jez.lastfleetprotocol.prototype.components.game.squadron.FocusFire
import jez.lastfleetprotocol.prototype.components.game.squadron.MovementBehaviour
import jez.lastfleetprotocol.prototype.components.game.squadron.SquadronState
import jez.lastfleetprotocol.prototype.ui.resources.LFRes
import org.jetbrains.compose.resources.stringResource

/**
 * The contextual squadron command bar (Phase 2 / Unit 7). Rendered along the bottom screen edge
 * (clear of the bottom-right [DisplayLayersControl]) **only when a squadron is selected**. It is the
 * single surface carrying the whole command vocabulary on both platforms: state readout, four
 * movement verbs, Engage, two posture toggles, and a focus-fire toggle.
 *
 * **MVI:** it reads [CommandUiState] and dispatches [jez.lastfleetprotocol.prototype.components.game.ui.GameIntent]s
 * through [onIntent] — no business logic; the manager holds the state machine.
 *
 * **Pointer-input contract (critical):** this composable is a normal layout sibling of
 * `KubrikoViewport`; it installs **no** `Modifier.pointerInput` on any full-size surface. Doing so
 * (the [DebugOverlay] precedent) silently kills the viewport's pan/zoom. Buttons consume their own
 * taps; the wrapping container is sized to its content (bottom edge, wrap-content height), never
 * `fillMaxSize`, so empty space falls through to the viewport.
 *
 * **Layout:** verbs/posture/focus wrap to additional rows on narrow widths via [FlowRow] — no
 * horizontal scrolling — at finger-sized targets. The caller positions this with
 * `Modifier.align(BottomStart)` + a right padding reserving the [DisplayLayersControl] margin.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SquadronCommandBar(
    commandState: CommandUiState,
    onIntent: (GameIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val record = commandState.selectedRecord ?: return // not selected → no bar.

    val committed = record.state == SquadronState.Committed
    val awaitingPoint = commandState.mode == CommandMode.AwaitingPoint
    val awaitingFocus = commandState.mode == CommandMode.AwaitingFocusTarget
    val focusSet = record.focusTarget != FocusFire.None

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Identity + state readout (mirrors the on-plot symbology so bar and plot agree).
        Text(
            text = stringResource(
                LFRes.String.command_identity_format,
                record.squadronId,
                stateLabel(record.state),
            ),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )

        // Mode prompt while a verb / focus is armed (awaiting-point ghost-reticle label is the
        // on-plot half; this is the textual cue).
        val prompt = when {
            awaitingPoint && commandState.armedVerb == PositionalVerb.Advance ->
                stringResource(LFRes.String.command_prompt_advance)

            awaitingPoint && commandState.armedVerb == PositionalVerb.Reposition ->
                stringResource(LFRes.String.command_prompt_reposition)

            awaitingFocus -> stringResource(LFRes.String.command_prompt_focus)
            else -> null
        }
        if (prompt != null) {
            Text(
                text = prompt,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        // Movement verbs. Advance/Reposition arm awaiting-point (highlighted when armed; re-tap to
        // cancel). Hold/Withdraw issue immediately.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VerbButton(
                label = stringResource(LFRes.String.command_verb_advance),
                highlighted = awaitingPoint && commandState.armedVerb == PositionalVerb.Advance,
            ) {
                if (awaitingPoint && commandState.armedVerb == PositionalVerb.Advance) {
                    onIntent(GameIntent.Cancel)
                } else {
                    onIntent(GameIntent.ArmPositionalVerb(PositionalVerb.Advance))
                }
            }
            VerbButton(
                label = stringResource(LFRes.String.command_verb_reposition),
                highlighted = awaitingPoint && commandState.armedVerb == PositionalVerb.Reposition,
            ) {
                if (awaitingPoint && commandState.armedVerb == PositionalVerb.Reposition) {
                    onIntent(GameIntent.Cancel)
                } else {
                    onIntent(GameIntent.ArmPositionalVerb(PositionalVerb.Reposition))
                }
            }
            VerbButton(label = stringResource(LFRes.String.command_verb_withdraw)) {
                onIntent(GameIntent.IssueVerb(ImmediateVerb.Withdraw))
            }
            VerbButton(label = stringResource(LFRes.String.command_verb_hold)) {
                onIntent(GameIntent.IssueVerb(ImmediateVerb.Hold))
            }
            // Engage — enabled when not committed; disabled (greyed) while committed (un-commit is
            // via Withdraw, never a second Engage).
            Button(
                onClick = { onIntent(GameIntent.IssueVerb(ImmediateVerb.Engage)) },
                enabled = !committed,
            ) {
                Text(stringResource(LFRes.String.command_engage))
            }
        }

        // Posture — two immediate segmented toggles; dim while not committed (standing pre-set),
        // full intensity while committed (live). FlowRow so they wrap on narrow widths.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SegmentedToggle(
                label = stringResource(LFRes.String.command_posture_movement_label),
                optionA = stringResource(LFRes.String.command_posture_orbit),
                optionB = stringResource(LFRes.String.command_posture_chase),
                aSelected = record.posture.movement == MovementBehaviour.Orbit,
                dim = !committed,
                onToggle = { onIntent(GameIntent.TogglePosture(PostureAxis.Movement)) },
            )
            SegmentedToggle(
                label = stringResource(LFRes.String.command_posture_range_label),
                optionA = stringResource(LFRes.String.command_posture_effective),
                optionB = stringResource(LFRes.String.command_posture_close),
                aSelected = record.posture.range == EngagementRange.Effective,
                dim = !committed,
                onToggle = { onIntent(GameIntent.TogglePosture(PostureAxis.Range)) },
            )
        }

        // Focus-fire toggle (arms designation, or clears if set) + a Cancel affordance when armed.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VerbButton(
                label = if (focusSet) {
                    stringResource(LFRes.String.command_focus_fire_clear)
                } else {
                    stringResource(LFRes.String.command_focus_fire)
                },
                highlighted = awaitingFocus,
            ) {
                onIntent(GameIntent.DesignateFocusFire)
            }
            if (awaitingPoint || awaitingFocus) {
                OutlinedButton(onClick = { onIntent(GameIntent.Cancel) }) {
                    Text(stringResource(LFRes.String.command_cancel))
                }
            }
        }
    }
}

@Composable
private fun VerbButton(
    label: String,
    highlighted: Boolean = false,
    onClick: () -> Unit,
) {
    if (highlighted) {
        Button(onClick = onClick) { Text(label) }
    } else {
        FilledTonalButton(onClick = onClick) { Text(label) }
    }
}

@Composable
private fun SegmentedToggle(
    label: String,
    optionA: String,
    optionB: String,
    aSelected: Boolean,
    dim: Boolean,
    onToggle: () -> Unit,
) {
    val alpha = if (dim) DIM_ALPHA else 1f
    FilledTonalButton(
        onClick = onToggle,
        colors = ButtonDefaults.filledTonalButtonColors(
            contentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
        ),
    ) {
        Text(
            text = stringResource(
                LFRes.String.command_posture_toggle_format,
                label,
                if (aSelected) optionA else optionB,
            ),
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun stateLabel(state: SquadronState): String = when (state) {
    SquadronState.Idle -> stringResource(LFRes.String.command_state_idle)
    SquadronState.Held -> stringResource(LFRes.String.command_state_held)
    SquadronState.Repositioning -> stringResource(LFRes.String.command_state_repositioning)
    SquadronState.Committed -> stringResource(LFRes.String.command_state_committed)
    SquadronState.Eliminated -> "" // bar is hidden when eliminated; never rendered.
}

private const val DIM_ALPHA = 0.45f
