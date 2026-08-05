package jez.lastfleetprotocol.prototype.components.game.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import jez.lastfleetprotocol.prototype.components.game.managers.DivisionDecisionEntry
import jez.lastfleetprotocol.prototype.components.game.managers.DivisionStatusUiState
import jez.lastfleetprotocol.prototype.components.gamecore.command.DivisionObservableBehaviour
import jez.lastfleetprotocol.prototype.components.gamecore.command.DivisionReasonCode
import jez.lastfleetprotocol.prototype.components.gamecore.command.StructuredResponse
import jez.lastfleetprotocol.prototype.ui.resources.LFRes
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The Unit-13 **division legibility panel** — the three minimal team-relative surfaces stacked into
 * one wrap-content sibling of the viewport (styling/placement deferred per Scope Boundaries; this owns
 * only the *information* the surfaces communicate):
 *  1. the **division-anchored decision cue** — the latest decision per division (allied = goal/response
 *     tell; enemy = observable behaviour only);
 *  2. the **battle log** — the ordered decision history (division · decision · reason) with the AE14
 *     hide/reveal reason toggle;
 *  3. the **selected-division detail** — the tapped division's goal + response + reason.
 *
 * **MVI:** reads [DivisionStatusUiState], dispatches [GameIntent.SelectDivision] /
 * [GameIntent.ToggleDivisionReasonMask]. No logic — every field is already derived by the manager
 * through the team-relative observer contract (R7). Self-hides when no decisions have been seen yet.
 * **Pointer-input contract:** wrap-content, no full-size `pointerInput`, so pan/zoom is unaffected.
 */
@Composable
fun DivisionStatusPanel(
    state: DivisionStatusUiState,
    onIntent: (GameIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.log.isEmpty()) return // nothing decided yet → no panel.

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
            .padding(12.dp)
            .widthIn(max = 320.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(LFRes.String.division_status_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )

        // 1) Division-anchored decision cue: one compact line per division, tap to select for detail.
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            state.latestByDivision.values.sortedBy { it.divisionId }.forEach { entry ->
                DivisionCueRow(
                    entry = entry,
                    selected = entry.divisionId == state.selectedDivisionId,
                    onClick = { onIntent(GameIntent.SelectDivision(entry.divisionId)) },
                )
            }
        }

        // 2) Battle log + AE14 mask toggle.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(LFRes.String.division_log_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            TextButton(onClick = { onIntent(GameIntent.ToggleDivisionReasonMask) }) {
                Text(
                    stringResource(
                        if (state.reasonMasked) LFRes.String.division_reason_mask_show
                        else LFRes.String.division_reason_mask_hide,
                    ),
                )
            }
        }
        Column(
            modifier = Modifier
                .heightIn(max = 160.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            // Newest first so the freshest decision reads at the top of the log.
            state.log.asReversed().forEach { entry ->
                DivisionLogRow(entry = entry, reasonMasked = state.reasonMasked)
            }
        }

        // 3) Selected-division goal/response detail.
        Text(
            text = stringResource(LFRes.String.division_detail_title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        DivisionDetail(entry = state.selectedEntry, reasonMasked = state.reasonMasked)
    }
}

@Composable
private fun DivisionCueRow(
    entry: DivisionDecisionEntry,
    selected: Boolean,
    onClick: () -> Unit,
) {
    // Cue = division id + its current tell: allied → structured response; enemy → observable behaviour.
    val tell = if (entry.allied) {
        stringResource(entry.response.labelRes())
    } else {
        stringResource(entry.observableBehaviour.labelRes())
    }
    Text(
        text = stringResource(LFRes.String.division_entry_format, entry.divisionId, tell),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
    )
}

@Composable
private fun DivisionLogRow(entry: DivisionDecisionEntry, reasonMasked: Boolean) {
    val decision = if (entry.allied) {
        stringResource(entry.response.labelRes())
    } else {
        // Enemy divisions surface observable behaviour only — never a goal/response/reason (R7b).
        stringResource(entry.observableBehaviour.labelRes())
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(LFRes.String.division_entry_format, entry.divisionId, decision),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        // Reason text only exists for allied divisions, and only when unmasked (AE14).
        if (entry.allied) {
            val reasonText = if (reasonMasked) {
                stringResource(LFRes.String.division_reason_hidden)
            } else {
                joinedReasons(entry.reasonCodes)
            }
            if (reasonText.isNotEmpty()) {
                Text(
                    text = reasonText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun DivisionDetail(entry: DivisionDecisionEntry?, reasonMasked: Boolean) {
    if (entry == null) {
        Text(
            text = stringResource(LFRes.String.division_detail_none),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = entry.divisionId,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (entry.allied) {
            DetailLine(LFRes.String.division_activity_label, stringResource(entry.observableBehaviour.labelRes()))
            DetailLine(LFRes.String.division_goal_label, entry.goal)
            DetailLine(LFRes.String.division_response_label, stringResource(entry.response.labelRes()))
            val reason = if (reasonMasked) {
                stringResource(LFRes.String.division_reason_hidden)
            } else {
                joinedReasons(entry.reasonCodes)
            }
            if (reason.isNotEmpty()) DetailLine(LFRes.String.division_reason_label, reason)
            if (entry.reassignmentPending) {
                Text(
                    text = stringResource(LFRes.String.division_reassignment_pending),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            // Enemy: observable behaviour only (R7b).
            DetailLine(LFRes.String.division_enemy_label, stringResource(entry.observableBehaviour.labelRes()))
        }
    }
}

/**
 * Resolve + join reason-code labels. A plain `for` loop keeps each [stringResource] call in the
 * composable body (a `joinToString`/`map` transform lambda is not a composable context).
 */
@Composable
private fun joinedReasons(codes: List<DivisionReasonCode>): String {
    val parts = ArrayList<String>(codes.size)
    for (code in codes) parts.add(stringResource(code.labelRes()))
    return parts.joinToString(", ")
}

@Composable
private fun DetailLine(labelRes: StringResource, value: String) {
    if (value.isEmpty()) return
    Text(
        text = stringResource(LFRes.String.division_entry_format, stringResource(labelRes), value),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

// ---- Stable enum → resource maps (exhaustive `when`; no hardcoded UI text — resource handles only) ----

/** A structured response label, or the "pursuing goal" baseline for `null` (ordinary pursuit, R5). */
private fun StructuredResponse?.labelRes(): StringResource = when (this) {
    StructuredResponse.FULL_COMMIT -> LFRes.String.division_response_full_commit
    StructuredResponse.REGROUP_AND_REATTEMPT -> LFRes.String.division_response_regroup
    StructuredResponse.PRESERVE_AND_REQUEST_REASSIGNMENT -> LFRes.String.division_response_preserve
    StructuredResponse.TAKE_THE_INITIATIVE -> LFRes.String.division_response_initiative
    null -> LFRes.String.division_response_none
}

private fun DivisionObservableBehaviour.labelRes(): StringResource = when (this) {
    DivisionObservableBehaviour.ADVANCING -> LFRes.String.division_behaviour_advancing
    DivisionObservableBehaviour.FLANKING -> LFRes.String.division_behaviour_flanking
    DivisionObservableBehaviour.HOLDING -> LFRes.String.division_behaviour_holding
    DivisionObservableBehaviour.WITHDRAWING -> LFRes.String.division_behaviour_withdrawing
    DivisionObservableBehaviour.ELIMINATED -> LFRes.String.division_behaviour_eliminated
}

private fun DivisionReasonCode.labelRes(): StringResource = when (this) {
    DivisionReasonCode.PURSUING_GOAL -> LFRes.String.division_reason_pursuing_goal
    DivisionReasonCode.STRENGTH_ADVANTAGE -> LFRes.String.division_reason_strength_advantage
    DivisionReasonCode.GOAL_WITHIN_REACH -> LFRes.String.division_reason_goal_within_reach
    DivisionReasonCode.COHESION_LOST -> LFRes.String.division_reason_cohesion_lost
    DivisionReasonCode.UNDER_HEAVY_FIRE -> LFRes.String.division_reason_under_heavy_fire
    DivisionReasonCode.STRENGTH_BELOW_PRESERVATION -> LFRes.String.division_reason_strength_below_preservation
    DivisionReasonCode.GOAL_INFEASIBLE -> LFRes.String.division_reason_goal_infeasible
    DivisionReasonCode.LOCAL_OPPORTUNITY -> LFRes.String.division_reason_local_opportunity
    DivisionReasonCode.GOAL_COMPLETE -> LFRes.String.division_reason_goal_complete
    DivisionReasonCode.DIVISION_DESTROYED -> LFRes.String.division_reason_division_destroyed
}
