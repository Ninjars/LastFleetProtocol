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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import jez.lastfleetprotocol.prototype.components.game.managers.CommandUiState
import jez.lastfleetprotocol.prototype.components.game.managers.PostureAxis
import jez.lastfleetprotocol.prototype.components.game.squadron.CombatState
import jez.lastfleetprotocol.prototype.components.game.squadron.EngagementRange
import jez.lastfleetprotocol.prototype.components.game.squadron.MovementBehaviour
import jez.lastfleetprotocol.prototype.components.game.squadron.OrbitDirection
import jez.lastfleetprotocol.prototype.components.game.squadron.StandingOrder
import jez.lastfleetprotocol.prototype.ui.resources.LFRes
import org.jetbrains.compose.resources.stringResource

/**
 * The contextual squadron command bar (fleet-relative command model). Rendered along the bottom
 * screen edge **only when a squadron is selected**. Carries the whole command vocabulary: a
 * state readout, the five immediate standing-order buttons (Ready / Assault / Attack Flank / Hold /
 * Withdraw, highlighting the current order), and the two posture toggles (live/bright when Engaged,
 * dim when Unengaged).
 *
 * **MVI:** it reads [CommandUiState] and dispatches [GameIntent]s through [onIntent] — no business
 * logic; the manager holds the state machine.
 *
 * **Pointer-input contract (critical):** installs **no** `Modifier.pointerInput` on any full-size
 * surface — that would kill the viewport's pan/zoom. Buttons consume their own taps; the container
 * is wrap-content so empty space falls through to the viewport.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SquadronCommandBar(
    commandState: CommandUiState,
    onIntent: (GameIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val record = commandState.selectedRecord ?: return // not selected → no bar.

    val engaged = record.combatState is CombatState.Engaged

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Identity + combat-state readout (mirrors the on-plot symbology so bar and plot agree).
        Text(
            text = stringResource(
                LFRes.String.command_identity_format,
                record.squadronId,
                combatStateLabel(record.combatState),
            ),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )

        // Five immediate standing-order buttons; the current order is highlighted.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OrderButton(
                label = stringResource(LFRes.String.command_order_ready),
                highlighted = record.order == StandingOrder.Ready,
            ) { onIntent(GameIntent.IssueOrder(StandingOrder.Ready)) }
            OrderButton(
                label = stringResource(LFRes.String.command_order_assault),
                highlighted = record.order == StandingOrder.Assault,
            ) { onIntent(GameIntent.IssueOrder(StandingOrder.Assault)) }
            OrderButton(
                label = stringResource(LFRes.String.command_order_attack_flank),
                highlighted = record.order == StandingOrder.AttackFlank,
            ) { onIntent(GameIntent.IssueOrder(StandingOrder.AttackFlank)) }
            OrderButton(
                label = stringResource(LFRes.String.command_order_hold),
                highlighted = record.order == StandingOrder.Hold,
            ) { onIntent(GameIntent.IssueOrder(StandingOrder.Hold)) }
            OrderButton(
                label = stringResource(LFRes.String.command_order_withdraw),
                highlighted = record.order == StandingOrder.Withdraw,
            ) { onIntent(GameIntent.IssueOrder(StandingOrder.Withdraw)) }
        }

        // Posture — two immediate segmented toggles; dim while Unengaged (standing pre-set),
        // full intensity while Engaged (live). FlowRow so they wrap on narrow widths.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SegmentedToggle(
                label = stringResource(LFRes.String.command_posture_movement_label),
                optionA = stringResource(LFRes.String.command_posture_orbit),
                optionB = stringResource(LFRes.String.command_posture_chase),
                aSelected = record.posture.movement == MovementBehaviour.Orbit,
                dim = !engaged,
                onToggle = { onIntent(GameIntent.TogglePosture(PostureAxis.Movement)) },
            )
            SegmentedToggle(
                label = stringResource(LFRes.String.command_posture_range_label),
                optionA = stringResource(LFRes.String.command_posture_effective),
                optionB = stringResource(LFRes.String.command_posture_close),
                aSelected = record.posture.range == EngagementRange.Effective,
                dim = !engaged,
                onToggle = { onIntent(GameIntent.TogglePosture(PostureAxis.Range)) },
            )
            // Flank-side preference — Auto (side-of-axis) / CW / CCW. Lets the player steer a
            // centrally-located squadron to a chosen flank so it doesn't split from its squadmates;
            // the plot's flank intent-vector shows where it resolves. Cycles on tap.
            FilledTonalButton(onClick = { onIntent(GameIntent.CycleFlankPreference) }) {
                Text(
                    text = stringResource(
                        LFRes.String.command_posture_toggle_format,
                        stringResource(LFRes.String.command_flank_label),
                        flankLabel(record.flankOverride),
                    ),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun flankLabel(side: OrbitDirection?): String = when (side) {
    null -> stringResource(LFRes.String.command_flank_auto)
    OrbitDirection.Clockwise -> stringResource(LFRes.String.command_flank_cw)
    OrbitDirection.CounterClockwise -> stringResource(LFRes.String.command_flank_ccw)
}

@Composable
private fun OrderButton(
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
private fun combatStateLabel(state: CombatState): String = when (state) {
    CombatState.Unengaged -> stringResource(LFRes.String.command_combat_unengaged)
    is CombatState.Engaged -> stringResource(LFRes.String.command_combat_engaged)
}

private const val DIM_ALPHA = 0.45f
