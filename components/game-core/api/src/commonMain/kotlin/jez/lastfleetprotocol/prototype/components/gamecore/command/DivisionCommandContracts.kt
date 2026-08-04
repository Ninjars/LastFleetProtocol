package jez.lastfleetprotocol.prototype.components.gamecore.command

/**
 * The **four-response vocabulary** a division selects deterministically while its goal is active
 * (Autonomous Combat Foundation, Unit 11, R5–R7c). These are the *stable semantics* documented in the
 * plan's Product Contract response table — proven before any personality/faction weighting is layered
 * on later. A division's *current* response is nullable: `null` is ordinary goal pursuit (the baseline),
 * NOT a fifth response, and goal **completion** is a separate goal-state transition rather than a
 * response (R5). Sealed via an `enum` so every consumer branches it with an exhaustive `when`
 * (plan-deepening learning).
 *
 * Lives in `game-core:api` (not the impl state machine) because it is a **contract**: the decision
 * event payload, the recorder, and the U13 legibility surfaces all read these stable labels rather
 * than the impl response type. [label] is the wire/log token (never a raw enum-name dependency).
 */
enum class StructuredResponse(val label: String) {
    /** Accept elevated risk to finish the goal — commit every suitable combat-capable squadron. */
    FULL_COMMIT("full_commit"),

    /** The method failed but the goal is still feasible — disengage locally, re-form, retry the goal. */
    REGROUP_AND_REATTEMPT("regroup_reattempt"),

    /** Continuing is no longer justified at the assigned risk — withdraw, preserve, keep a request pending. */
    PRESERVE_AND_REQUEST_REASSIGNMENT("preserve_request_reassignment"),

    /** A local opportunity improves goal pursuit — change target/path/commitment WITHIN the goal (R6). */
    TAKE_THE_INITIATIVE("take_initiative"),
}

/**
 * Stable, machine-readable **reason codes** attached to a decision — the "why" a response was selected
 * or a goal transitioned. Player-facing text (U13) and the battle log derive from these codes through
 * the team-relative contract; they are never a parallel source of truth (R7).
 */
enum class DivisionReasonCode {
    /** Ordinary goal pursuit — no structured response is active. */
    PURSUING_GOAL,

    // Full Commit
    STRENGTH_ADVANTAGE,
    GOAL_WITHIN_REACH,

    // Regroup and Reattempt
    COHESION_LOST,
    UNDER_HEAVY_FIRE,

    // Preserve and Request Reassignment
    STRENGTH_BELOW_PRESERVATION,
    GOAL_INFEASIBLE,

    // Take the Initiative
    LOCAL_OPPORTUNITY,

    // Goal-state / exit transitions
    GOAL_COMPLETE,
    DIVISION_DESTROYED,
}

/**
 * A coarse **externally observable** behaviour tell derived from the division's squadron orders — the
 * only division-level signal an *enemy* consumer may read (R7b). An adversary can see a body of ships
 * advancing, flanking, holding, or withdrawing; it can never see the division's goal, response, reason,
 * or numeric assessment.
 */
enum class DivisionObservableBehaviour { ADVANCING, FLANKING, HOLDING, WITHDRAWING, ELIMINATED }

/**
 * The numeric **triggering conditions** behind a decision — the tactical state the selection function
 * read this tick. Privileged (allied/validation) command state; redacted from an enemy view.
 *
 * @property ownStrength surviving combat-capable member count across the division's squadrons.
 * @property enemyStrength total visible enemy strength in the team-relative observation.
 * @property survivingFraction [ownStrength] as a fraction of the division's opening strength (0..1).
 * @property strengthRatio [ownStrength] / [enemyStrength] (enemy floored at 1) — the local force ratio.
 * @property underFireSquadrons how many of the division's squadrons are currently taking fire.
 * @property opportunityStrength strength of the isolated weaker target of opportunity, or `null`.
 */
data class DivisionTacticalConditions(
    val ownStrength: Int,
    val enemyStrength: Int,
    val survivingFraction: Double,
    val strengthRatio: Double,
    val underFireSquadrons: Int,
    val opportunityStrength: Int?,
)

/**
 * The single **machine-readable division state** (R7): the one source of truth every presentation and
 * analysis surface derives from. A division emits it via a decision event at each transition; a
 * consumer never diffs live squadron state to reconstruct it. Command semantics ([goal], [goalState],
 * [response], [reasonCodes], [conditions], [targetIntent*], [readableReason], [reassignmentPending])
 * are allied-only; [observableBehaviour] + [divisionId]/[teamId] + [anchorX]/[anchorY] are what an enemy
 * consumer may see. Coordinates are raw scene units (no engine type dependency in `game-core:api`).
 */
data class DivisionStateSnapshot(
    val divisionId: String,
    val teamId: String,
    val goal: String,
    val goalState: String,
    val response: StructuredResponse?,
    val reasonCodes: List<DivisionReasonCode>,
    val conditions: DivisionTacticalConditions,
    val observableBehaviour: DivisionObservableBehaviour,
    val anchorX: Float?,
    val anchorY: Float?,
    val targetIntentX: Float?,
    val targetIntentY: Float?,
    val targetIntentStrength: Int?,
    val readableReason: String,
    val reassignmentPending: Boolean,
) {
    /**
     * The **enemy-observable projection** (R7b): keep only what a body of ships externally reveals
     * (identity, rough position, coarse behaviour); strip every command field. Used by the enemy view
     * of [TeamRelativeDivisionObserver]. Pure — never mutates the source snapshot.
     */
    fun redactedForEnemy(): DivisionStateSnapshot = copy(
        goal = "",
        goalState = "",
        response = null,
        reasonCodes = emptyList(),
        conditions = REDACTED_CONDITIONS,
        targetIntentX = null,
        targetIntentY = null,
        targetIntentStrength = null,
        readableReason = "",
        reassignmentPending = false,
    )

    companion object {
        private val REDACTED_CONDITIONS = DivisionTacticalConditions(
            ownStrength = 0, enemyStrength = 0, survivingFraction = 0.0,
            strengthRatio = 0.0, underFireSquadrons = 0, opportunityStrength = null,
        )
    }
}

/**
 * The **decision event payload** (R7): division identity, prior + current goal state, prior + current
 * selected response, reason codes, and the triggering conditions. Carried by the impl `DivisionDecision`
 * battle event and serialized additively by the recorder. Stable labels/enums only, so the wire shape
 * carries no dependency on the impl goal/response state types.
 */
data class DivisionDecisionPayload(
    val divisionId: String,
    val teamId: String,
    val goal: String,
    val priorGoalState: String,
    val goalState: String,
    val priorResponse: StructuredResponse?,
    val response: StructuredResponse?,
    val reasonCodes: List<DivisionReasonCode>,
    val conditions: DivisionTacticalConditions,
    val observableBehaviour: DivisionObservableBehaviour,
    val readableReason: String,
    val reassignmentPending: Boolean,
)

/**
 * The **team-relative observation contract** (R7b / AE15). A consumer filters a [DivisionStateSnapshot]
 * to what its viewer is entitled to see:
 *  - an **allied** consumer (own team) — or **privileged** validation tooling (the recorder / actor A6) —
 *    sees the full command state;
 *  - an **enemy** consumer sees only externally observable behaviour ([DivisionStateSnapshot.redactedForEnemy]).
 *
 * Both human and AI admirals on either team receive the *same* contract, so information symmetry holds
 * regardless of who is watching. The observer is strictly **read-side**: it derives a view from an
 * already-emitted snapshot and never feeds the simulation or an admiral decision, so attaching one
 * cannot change the deterministic battle record (AE15).
 */
interface TeamRelativeDivisionObserver {
    /** The side this consumer belongs to (`Ship.TEAM_PLAYER` / `TEAM_ENEMY`). */
    val viewerTeamId: String

    /** `true` only for validation tooling (the recorder): sees both sides' privileged state (A6). */
    val privileged: Boolean

    /** Filter [snapshot] to this viewer's entitlement. Allied/privileged → full; enemy → redacted. */
    fun view(snapshot: DivisionStateSnapshot): DivisionStateSnapshot =
        if (privileged || snapshot.teamId == viewerTeamId) snapshot else snapshot.redactedForEnemy()
}

/**
 * The canonical [TeamRelativeDivisionObserver] — an allied human/AI consumer for [viewerTeamId], or
 * (with [privileged] = `true`) the validation recorder that sees both sides.
 */
class StandardDivisionObserver(
    override val viewerTeamId: String,
    override val privileged: Boolean = false,
) : TeamRelativeDivisionObserver
