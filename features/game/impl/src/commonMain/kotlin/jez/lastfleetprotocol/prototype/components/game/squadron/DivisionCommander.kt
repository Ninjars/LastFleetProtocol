package jez.lastfleetprotocol.prototype.components.game.squadron

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents
import jez.lastfleetprotocol.prototype.components.game.combat.DivisionDecision
import jez.lastfleetprotocol.prototype.components.game.combat.DivisionGoalChanged
import jez.lastfleetprotocol.prototype.components.game.combat.DivisionScreenChanged
import jez.lastfleetprotocol.prototype.components.gamecore.command.DivisionDecisionPayload
import jez.lastfleetprotocol.prototype.components.gamecore.command.DivisionObservableBehaviour
import jez.lastfleetprotocol.prototype.components.gamecore.command.DivisionReasonCode
import jez.lastfleetprotocol.prototype.components.gamecore.command.DivisionStateSnapshot
import jez.lastfleetprotocol.prototype.components.gamecore.command.DivisionTacticalConditions
import jez.lastfleetprotocol.prototype.components.gamecore.command.StructuredResponse
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.Battleplan
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.DivisionGoalKind
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.DivisionRole
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.RiskPosture
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * The runtime owner of **one division's goal** (Autonomous Combat Foundation, Phase 2 / Unit 7).
 *
 * A `DivisionCommander` is compiled ONCE from an opening [Battleplan] at `startScene`
 * ([compileOpeningOrders]) and then owns its division's tactical execution for the rest of the
 * battle **with no recurring admiral coordination** (R1–R3). It is a *new* deterministic component,
 * NOT an extension of [BattleplanAdmiral]: the recurring L3/L2 executor stays fully functional for
 * the existing plan-active / mirror-ladder / B4 scenarios, and the two coexist — a side picks one via
 * its [jez.lastfleetprotocol.prototype.components.gamecore.scenarios.AdmiralKind].
 *
 * ### Authority boundary (structural, not by convention — the crux of AE9)
 * The constructor exposes ONLY: its own [divisionId]/[goal]/[role] (and the [RiskPosture] the role
 * carries), and its own [squadrons]. The per-tick enemy input is a **team-relative** [EnemyObservation]
 * — externally observable enemy state only (rough position + visible strength), reduced by the sim
 * loop *before* it reaches the commander. There is deliberately:
 *  - **no reference** to any other division's commander or goal, and
 *  - **no accessor** for enemy privileged state (enemy orders / goals / combat-state / posture).
 *
 * So a commander *cannot* redistribute another division's forces or build a cross-division manoeuvre
 * — the "second hidden admiral" risk is closed by the type surface, not a code-review rule (R6, R7b).
 *
 * ### Kubriko-pure
 * Touches only the pure [Squadron] order surface (`issue`), never a `Ship` `lateinit` manager, so it
 * is unit-testable with plain [Squadron]s outside the engine — like [BattleplanAdmiral] and the other
 * pure policies. Deterministic: closed-form over stable squadron/observation order, no RNG.
 *
 * @param divisionId stable division id ([jez.lastfleetprotocol.prototype.components.gamecore.scenarios.Division.id]).
 * @param goal the opening goal kind this division pursues (R2).
 * @param role the division's battlefield role; only its [RiskPosture] is read in Unit 7 (drives the
 *   R4 fallback posture). Role-aware formation/movement is layered on in later Phase-2 units.
 * @param squadrons this division's OWN live squadrons (never another division's).
 * @param teamId owning side (`Ship.TEAM_PLAYER` / `TEAM_ENEMY`), stamped onto emitted [DivisionGoalChanged].
 */
class DivisionCommander(
    val divisionId: String,
    val goal: DivisionGoalKind,
    role: DivisionRole,
    private val squadrons: List<Squadron>,
    private val teamId: String = "",
) {
    private val risk: RiskPosture = role.profile.risk

    /** The current machine-readable goal state (R7). Starts [DivisionGoalState.Active]. */
    var state: DivisionGoalState = DivisionGoalState.Active
        private set

    /**
     * `false` once the whole division has been destroyed — the commander then deactivates cleanly and
     * ticks become no-ops (it never resurrects, never issues orders to eliminated squadrons).
     */
    var isActive: Boolean = true
        private set

    // ---- Unit 10: division tactical toolkit ----------------------------------
    //
    // Tactical verbs (commit / recall / regroup / target-intent) and an autonomous threat-recognition +
    // screening response, all exercised STRICTLY WITHIN the active goal (R6: a division may change its
    // tactics but may not assign itself a new strategic goal or coordinate another division). The
    // authority boundary from Unit 7 is preserved: threats are recognised from the reduced,
    // team-observable [EnemyObservation] only (visible anchors + strength), and only this division's
    // OWN [squadrons] are ever re-tasked.

    /**
     * The division's current **target intent** — the enemy mass its squadrons prefer to focus (R3).
     * Recomputed each active tick to the primary observable mass, or set explicitly via
     * [setTargetIntent]. A division-level *preference* (anchor + visible strength), not a per-ship
     * lock: Unit 12's reservation ledger resolves it to concrete squadron targets once contact ids
     * exist. `null` when no enemy is observed.
     */
    var targetIntent: EnemyContact? = null
        private set

    /** True while a screening response is armed (a recognised flanking threat is being interposed against). */
    var screenActive: Boolean = false
        private set

    /** The dominant flanking threat the current screen is responding to, or `null` when not screening. */
    var screenedThreat: ThreatAssessment? = null
        private set

    /** Own squadrons currently re-tasked to screen (by id). Never contains a foreign squadron (R6). */
    private val screeningIds = mutableSetOf<String>()

    /** Standing order each screener held before it was re-tasked, so [recallScreens] can re-form it. */
    private val priorOrders = mutableMapOf<String, StandingOrder>()

    /** Hysteresis accumulators (ms) — sustained presence arms the screen, sustained absence disarms it. */
    private var threatPresentMs = 0
    private var threatAbsentMs = 0

    /** Last frame's dominant-threat range to the protected asset — the closed-form closing/receding gate. */
    private var previousDominantRange: Float? = null

    // ---- Unit 11: structured-response state machine --------------------------
    //
    // The four-response vocabulary (Full Commit / Regroup and Reattempt / Preserve and Request
    // Reassignment / Take the Initiative), selected deterministically from tactical state + risk
    // posture, layered ON TOP of the goal-state machine (R5). `null` = ordinary goal pursuit (the
    // baseline), which is NOT a fifth response; goal completion is a goal-state transition, not a
    // response (R5). Selection is hysteresis-buffered with a minimum commitment interval (R7c).

    /** The division's opening combat strength (surviving member count at construction), the R7c denominator. */
    private val initialStrength: Int = squadrons.sumOf { it.survivingMemberCount() }.coerceAtLeast(0)

    /** The currently selected structured response (R5). `null` = ordinary goal pursuit. */
    var response: StructuredResponse? = null
        private set

    /** True once Preserve and Request Reassignment has been entered — a re-tasking request stays pending (R4). */
    var reassignmentPending: Boolean = false
        private set

    /** Reason codes describing the current [response] / last transition (R7). Stable, machine-readable. */
    var reasonCodes: List<DivisionReasonCode> = listOf(DivisionReasonCode.PURSUING_GOAL)
        private set

    /** The tactical conditions read on the last evaluation (R7 triggering conditions). */
    private var lastConditions: DivisionTacticalConditions = ZERO_CONDITIONS

    /** Time (ms) the current [response] has been held — gates the minimum commitment interval (R7c). */
    private var responseHeldMs = 0

    /** Candidate response accumulating toward the arm window, and how long it has persisted (R7c anti-flap). */
    private var candidateResponse: StructuredResponse? = null
    private var candidateMs = 0

    /** Snapshot of the ids of the squadrons currently screening (defensive copy for callers/tests). */
    fun screeningSquadronIds(): Set<String> = screeningIds.toSet()

    /**
     * How many own squadrons are still pressing the division's front (Assault, not re-tasked to a
     * screen station). The AE10 pressure proxy: it drops by the number of screeners the moment a
     * screen arms, and is restored on [recallScreens] / [regroup].
     */
    fun frontPressingCount(): Int =
        squadrons.count { !it.isEliminated() && it.order == StandingOrder.Assault && it.screenStation == null }

    /**
     * Advance the division one frame: evaluate its goal state from its own squadrons + the
     * team-relative [enemy] observation, apply the resulting standing order to its squadrons, and emit
     * a [DivisionGoalChanged] on any transition. Runs between the (inert) admiral tick and the squadron
     * tick, so orders it issues take effect the same frame (admiral → division → squadron → ship).
     *
     * [deltaMs] drives the Unit 10 screening hysteresis (time-integrated arm/disarm).
     */
    fun tick(enemy: EnemyObservation, deltaMs: Int) {
        if (!isActive) return
        // Division destroyed → emit a terminal decision (R7a: recoverable even after destruction),
        // then deactivate cleanly (no surviving members anywhere).
        if (squadrons.all { it.isEliminated() }) {
            emitDestroyedDecision()
            isActive = false
            return
        }

        val priorState = state
        val priorResponse = response
        val assessment = assess(enemy)
        lastConditions = assessment.conditions

        val next = advance(priorState, enemy)
        if (next != priorState) {
            state = next
            BattleEvents.emit(
                DivisionGoalChanged(teamId, divisionId, goal.name, priorState.label, next.label),
            )
        }
        applyOrders(next)
        runTacticalLayer(next, enemy, deltaMs)

        // Unit 11: settle the structured response (hysteresis + minimum commitment interval, R7c),
        // apply its within-goal squadron effect (R6), then emit the single machine-readable decision
        // event (R7) on any goal transition OR response change. Player-facing surfaces derive from it.
        updateResponse(next, assessment, deltaMs, goalTransitioned = next != priorState)
        applyResponseEffects(response, assessment)

        if (next != priorState || response != priorResponse) {
            emitDecision(priorState, priorResponse)
        }
    }

    // ---- Unit 10: autonomous tactical layer ----------------------------------

    /**
     * The per-tick tactical pass, layered *on top of* the goal-state machine (R3). It maintains the
     * division's [targetIntent] and runs the hysteresis-buffered threat-recognition + screening
     * response — but only while the goal is [DivisionGoalState.Active] (R6: no tactics once the goal
     * has ended; any active screen is recalled and the division re-forms into its fallback). Changes
     * no [StandingOrder] and emits no event, so it is inert on the recorded stream: it only sets/clears
     * per-squadron [Squadron.screenStation] overrides that the movement tick consumes at Gate 2.
     */
    private fun runTacticalLayer(state: DivisionGoalState, enemy: EnemyObservation, deltaMs: Int) {
        val front = primaryMass(enemy)
        targetIntent = front

        if (state !is DivisionGoalState.Active) {
            if (screeningIds.isNotEmpty()) recallScreens()
            resetThreatTracking()
            return
        }

        val threat = if (front == null) null else recogniseThreat(enemy, front)

        // Time-integrated hysteresis (institutional anti-thrash learning): a knife-edge flicker never
        // crosses either threshold, so the screen response does not toggle on/off frame-to-frame.
        if (threat != null) {
            threatPresentMs += deltaMs
            threatAbsentMs = 0
        } else {
            threatAbsentMs += deltaMs
            threatPresentMs = 0
        }

        when {
            !screenActive && threat != null && threatPresentMs >= THREAT_ARM_MS -> armScreen(front!!, threat)
            screenActive && threatAbsentMs >= THREAT_CLEAR_MS -> recallScreens()
        }
    }

    /**
     * Recognise a **flanking/rear threat** from team-observable state only (R7b): a separate enemy
     * contact, off the division's front axis, within [THREAT_RADIUS_M] of the protected asset and not
     * receding. Returns the dominant such threat (closest to the asset; ties broken by greater strength
     * then stable observation order) or `null`. Closed-form and deterministic — no RNG, no enemy
     * privileged state.
     */
    private fun recogniseThreat(enemy: EnemyObservation, front: EnemyContact): ThreatAssessment? {
        val frontAnchor = front.anchor
        val asset = protectedAsset(front)?.anchor()
        if (frontAnchor == null || asset == null) {
            previousDominantRange = null
            return null
        }
        val frontBearing = bearing(asset, frontAnchor)
        var best: ThreatAssessment? = null
        for (c in enemy.contacts) {
            if (c === front || c.shipCount <= 0) continue
            val a = c.anchor ?: continue
            val range = dist(asset, a)
            if (range > THREAT_RADIUS_M) continue
            // Off the front axis (a flank/rear approach, not part of the frontal engagement).
            if (abs(angleDiff(bearing(asset, a), frontBearing)) < FLANK_ANGLE_RAD) continue
            val better = best == null ||
                range < best.rangeToAsset - EPS ||
                (abs(range - best.rangeToAsset) <= EPS && c.shipCount > best.shipCount)
            if (better) best = ThreatAssessment(a, c.shipCount, range)
        }
        if (best == null) {
            previousDominantRange = null
            return null
        }
        // Movement gate: a contact that is receding beyond a small slack is not a closing threat.
        val prev = previousDominantRange
        previousDominantRange = best.rangeToAsset
        if (prev != null && best.rangeToAsset > prev + RECEDE_SLACK_M) return null
        return best
    }

    /**
     * Arm a screen against [threat]: re-task every suitable own squadron (all with an anchor except the
     * protected asset — the rear-most body it defends) to hold an interpose station between the asset
     * and the threat. Within-goal (R6): standing orders are untouched, only [Squadron.screenStation] is
     * set. If no suitable squadron exists it is a recognised-but-best-effort screen — it does NOT reach
     * outside the division for help (R6 / AE9): structurally impossible, since only [squadrons] are visible.
     */
    private fun armScreen(front: EnemyContact, threat: ThreatAssessment) {
        screenedThreat = threat
        screenActive = true
        val asset = protectedAsset(front)
        val assetAnchor = asset?.anchor()
        val screeners = if (asset != null && assetAnchor != null) {
            squadrons.filter { !it.isEliminated() && it.anchor() != null && it !== asset }
        } else {
            emptyList() // no protectable asset → recognised-but-best-effort; nothing to interpose.
        }
        if (assetAnchor != null && screeners.isNotEmpty()) {
            val station = SceneOffset(
                lerp(assetAnchor.x.raw, threat.anchor.x.raw, INTERPOSE_FRACTION).sceneUnit,
                lerp(assetAnchor.y.raw, threat.anchor.y.raw, INTERPOSE_FRACTION).sceneUnit,
            )
            for (s in screeners) {
                priorOrders[s.squadronId] = s.order
                s.assignScreenStation(station)
                screeningIds += s.squadronId
            }
        }
        // U14 (Gate 2): the screen-armed decision telemetry (AE10). Emitted even on a best-effort arm
        // (no suitable screener) — the recognition is the signal; [frontPressing] captures the cost.
        BattleEvents.emit(
            DivisionScreenChanged(
                teamId = teamId,
                divisionId = divisionId,
                active = true,
                screenerIds = screeningIds.toList(),
                frontPressing = frontPressingCount(),
                assetAnchor = assetAnchor,
                threatAnchor = threat.anchor,
            ),
        )
    }

    /** Recall every screener: clear its interpose station and re-form it onto its pre-screen order. */
    private fun recallScreens() {
        val recalled = screeningIds.toList()
        for (s in squadrons) {
            if (s.squadronId !in screeningIds) continue
            s.clearScreenStation()
            val prior = priorOrders[s.squadronId]
            if (prior != null && !s.isEliminated() && !s.isEngaged && s.order != prior) s.issue(prior)
        }
        screeningIds.clear()
        priorOrders.clear()
        screenedThreat = null
        screenActive = false
        resetThreatTracking()
        // U14 (Gate 2): the screen-recalled transition (the reaction ended; screeners re-form and
        // front pressure is restored). Pairs with the arm above for the screen-duration metric.
        BattleEvents.emit(
            DivisionScreenChanged(
                teamId = teamId,
                divisionId = divisionId,
                active = false,
                screenerIds = recalled,
                frontPressing = frontPressingCount(),
                assetAnchor = null,
                threatAnchor = null,
            ),
        )
    }

    private fun resetThreatTracking() {
        threatPresentMs = 0
        threatAbsentMs = 0
        previousDominantRange = null
    }

    /**
     * The division's **protected asset** = its rear-most own squadron relative to [front] (heaviest
     * bodies anchor the rear of the line; mediums/lights screen forward — `BattleplanFormation`). This
     * is the squadron a flanking threat's rear attack menaces and the one screeners interpose for; it
     * is itself never re-tasked to screen.
     */
    private fun protectedAsset(front: EnemyContact): Squadron? {
        val living = squadrons.filter { !it.isEliminated() && it.anchor() != null }
        if (living.isEmpty()) return null
        val frontAnchor = front.anchor ?: return living.first()
        val centroid = centroidOf(living.mapNotNull { it.anchor() })
        val fdx = frontAnchor.x.raw - centroid.x.raw
        val fdy = frontAnchor.y.raw - centroid.y.raw
        val flen = sqrt(fdx * fdx + fdy * fdy)
        if (flen < EPS) return living.first()
        val ux = fdx / flen
        val uy = fdy / flen
        // Rear-most = the smallest projection onto the direction pointing toward the front.
        return living.minByOrNull { it.anchor()!!.x.raw * ux + it.anchor()!!.y.raw * uy }
    }

    // ---- Unit 10: tactical verbs (also called by Unit 11's structured responses) ----

    /**
     * **Commit**: press the front — order every own non-eliminated, non-engaged, non-screening squadron
     * to [StandingOrder.Assault], optionally adopting [target] as the division's [targetIntent].
     */
    fun commit(target: EnemyContact? = null) {
        if (target != null) targetIntent = target
        for (s in squadrons) {
            if (s.isEliminated() || s.isEngaged || s.squadronId in screeningIds) continue
            if (s.order != StandingOrder.Assault) s.issue(StandingOrder.Assault)
        }
    }

    /** **Recall**: pull the division back to preserve — drop any screen and order own squadrons to Withdraw. */
    fun recall() {
        if (screeningIds.isNotEmpty()) recallScreens()
        for (s in squadrons) {
            if (s.isEliminated()) continue
            if (s.order != StandingOrder.Withdraw) s.issue(StandingOrder.Withdraw)
        }
    }

    /**
     * **Regroup and re-form**: drop every screen/override and re-form each free squadron onto the
     * division's current goal order — the round trip that restores formation geometry after a recall.
     */
    fun regroup() {
        recallScreens()
        val goalOrder = orderFor(state)
        for (s in squadrons) {
            if (s.isEliminated() || s.isEngaged) continue
            if (s.order != goalOrder) s.issue(goalOrder)
        }
    }

    /** Set the division's focus [target] intent explicitly (feeds Unit 12's reservation ledger). */
    fun setTargetIntent(target: EnemyContact?) {
        targetIntent = target
    }

    // ---- Unit 11: structured-response selection (pure) + effects ----------------

    /** The tactical assessment read from own squadrons + the team-relative observation this tick. */
    private data class Assessment(
        val conditions: DivisionTacticalConditions,
        /** A weaker, isolated target of opportunity off the primary mass (drives Take the Initiative). */
        val opportunity: EnemyContact?,
    )

    /**
     * Reduce own squadrons + the team-relative [enemy] observation to the numeric signals the response
     * selector reads. Closed-form and deterministic (no RNG, stable ordering) — the crux of AE11's
     * "same state + seed ⇒ same response". Reads only externally observable enemy state (R7b).
     */
    private fun assess(enemy: EnemyObservation): Assessment {
        val living = squadrons.filter { !it.isEliminated() }
        val ownStrength = living.sumOf { it.survivingMemberCount() }
        val enemyStrength = enemy.contacts.sumOf { it.shipCount.coerceAtLeast(0) }
        val fraction = if (initialStrength <= 0) 0.0 else ownStrength.toDouble() / initialStrength
        val ratio = ownStrength.toDouble() / enemyStrength.coerceAtLeast(1)
        val underFire = living.count { it.underFire.isTaking }
        val primary = primaryMass(enemy)
        // Weakest isolated contact strictly weaker than the primary mass, deterministic tie-break (first).
        val opportunity = enemy.contacts
            .filter {
                it !== primary && it.shipCount in 1..OPPORTUNITY_MAX_STRENGTH &&
                    (primary == null || it.shipCount < primary.shipCount)
            }
            .minByOrNull { it.shipCount }
        return Assessment(
            DivisionTacticalConditions(
                ownStrength = ownStrength,
                enemyStrength = enemyStrength,
                survivingFraction = fraction,
                strengthRatio = ratio,
                underFireSquadrons = underFire,
                opportunityStrength = opportunity?.shipCount,
            ),
            opportunity,
        )
    }

    /**
     * The **raw** response the current [state] + [assessment] map to this tick, before hysteresis. Total
     * over the sealed [DivisionGoalState] (exhaustive `when`, plan-deepening). Only the Active branch
     * runs the tactical selector; every terminal goal state maps to a fixed response (R5): completion and
     * the aggressive/measured fallback are ordinary pursuit (`null`, NOT a fifth response), while any
     * infeasible/preserve state is Preserve and Request Reassignment.
     */
    private fun rawResponseFor(state: DivisionGoalState, assessment: Assessment): StructuredResponse? =
        when (state) {
            DivisionGoalState.Active -> selectActiveResponse(assessment)
            DivisionGoalState.Complete -> null
            DivisionGoalState.Infeasible -> StructuredResponse.PRESERVE_AND_REQUEST_REASSIGNMENT
            is DivisionGoalState.Fallback -> when (state.posture) {
                FallbackPosture.PRESERVE -> StructuredResponse.PRESERVE_AND_REQUEST_REASSIGNMENT
                FallbackPosture.ENGAGE_OPPORTUNISTICALLY -> null
            }
        }

    /**
     * Map an *active-goal* tactical state to one of the three in-goal responses (or `null` = ordinary
     * pursuit). Deterministic priority: recover cohesion when hurt, else press a clear force advantage,
     * else exploit an isolated opportunity. Preservation is reached via the goal state (Infeasible), not
     * here.
     */
    private fun selectActiveResponse(assessment: Assessment): StructuredResponse? {
        val c = assessment.conditions
        return when {
            c.survivingFraction < regroupFraction() -> StructuredResponse.REGROUP_AND_REATTEMPT
            c.strengthRatio >= FULL_COMMIT_RATIO -> StructuredResponse.FULL_COMMIT
            assessment.opportunity != null -> StructuredResponse.TAKE_THE_INITIATIVE
            else -> null
        }
    }

    /**
     * Settle [response] with deterministic hysteresis (R7c): a goal transition is a meaningful state
     * change and switches immediately; otherwise a new candidate must persist for [RESPONSE_ARM_MS] AND
     * the current response must have been held at least [MIN_COMMITMENT_MS] before it can be replaced —
     * so state flapping near a decision boundary never toggles the response.
     */
    private fun updateResponse(
        state: DivisionGoalState,
        assessment: Assessment,
        deltaMs: Int,
        goalTransitioned: Boolean,
    ) {
        val raw = rawResponseFor(state, assessment)
        responseHeldMs += deltaMs
        when {
            raw == response -> {
                candidateResponse = null
                candidateMs = 0
            }
            goalTransitioned -> switchResponseTo(raw, state, assessment)
            else -> {
                if (candidateResponse == raw) candidateMs += deltaMs else {
                    candidateResponse = raw
                    candidateMs = deltaMs
                }
                val armed = candidateMs >= RESPONSE_ARM_MS
                val committedLongEnough = response == null || responseHeldMs >= MIN_COMMITMENT_MS
                if (armed && committedLongEnough) switchResponseTo(raw, state, assessment)
            }
        }
    }

    private fun switchResponseTo(next: StructuredResponse?, state: DivisionGoalState, assessment: Assessment) {
        response = next
        responseHeldMs = 0
        candidateResponse = null
        candidateMs = 0
        if (next == StructuredResponse.PRESERVE_AND_REQUEST_REASSIGNMENT) reassignmentPending = true
        reasonCodes = reasonCodesFor(state, next, assessment)
    }

    /** The stable reason codes explaining why [state]/[resp] was selected (R7). */
    private fun reasonCodesFor(
        state: DivisionGoalState,
        resp: StructuredResponse?,
        assessment: Assessment,
    ): List<DivisionReasonCode> {
        val c = assessment.conditions
        val codes = mutableListOf<DivisionReasonCode>()
        if (state is DivisionGoalState.Complete) codes += DivisionReasonCode.GOAL_COMPLETE
        when (resp) {
            StructuredResponse.FULL_COMMIT -> {
                codes += DivisionReasonCode.STRENGTH_ADVANTAGE
                codes += DivisionReasonCode.GOAL_WITHIN_REACH
            }
            StructuredResponse.REGROUP_AND_REATTEMPT -> {
                codes += DivisionReasonCode.COHESION_LOST
                if (c.underFireSquadrons > 0) codes += DivisionReasonCode.UNDER_HEAVY_FIRE
            }
            StructuredResponse.PRESERVE_AND_REQUEST_REASSIGNMENT ->
                codes += if (c.survivingFraction < preservationBoundary()) {
                    DivisionReasonCode.STRENGTH_BELOW_PRESERVATION
                } else {
                    DivisionReasonCode.GOAL_INFEASIBLE
                }
            StructuredResponse.TAKE_THE_INITIATIVE -> codes += DivisionReasonCode.LOCAL_OPPORTUNITY
            null -> if (state == DivisionGoalState.Active) codes += DivisionReasonCode.PURSUING_GOAL
        }
        if (codes.isEmpty()) codes += DivisionReasonCode.PURSUING_GOAL
        return codes
    }

    /**
     * Apply the selected response's **within-goal** squadron effect (R6). Full Commit presses every
     * suitable squadron; Regroup re-forms cohesion; Preserve withdraws; Take the Initiative shifts the
     * division's focus target to the opportunity without changing the goal order. `null` = ordinary
     * pursuit — the goal-state order (already applied) stands.
     */
    private fun applyResponseEffects(resp: StructuredResponse?, assessment: Assessment) {
        when (resp) {
            StructuredResponse.FULL_COMMIT -> commit(targetIntent)
            StructuredResponse.REGROUP_AND_REATTEMPT -> regroup()
            StructuredResponse.PRESERVE_AND_REQUEST_REASSIGNMENT -> recall()
            StructuredResponse.TAKE_THE_INITIATIVE -> setTargetIntent(assessment.opportunity)
            null -> Unit
        }
    }

    /** The R4 preservation boundary (surviving fraction) below which the goal is abandoned, by risk. */
    private fun preservationBoundary(): Double = when (risk) {
        RiskPosture.AGGRESSIVE -> 0.20
        RiskPosture.MEASURED -> 0.30
        RiskPosture.CAUTIOUS -> 0.45
    }

    /** The surviving fraction below which a still-feasible division regroups to recover cohesion, by risk. */
    private fun regroupFraction(): Double = when (risk) {
        RiskPosture.AGGRESSIVE -> 0.50
        RiskPosture.MEASURED -> 0.60
        RiskPosture.CAUTIOUS -> 0.75
    }

    private fun survivingFraction(): Double {
        if (initialStrength <= 0) return 0.0
        val surviving = squadrons.filter { !it.isEliminated() }.sumOf { it.survivingMemberCount() }
        return surviving.toDouble() / initialStrength
    }

    // ---- Unit 11: machine-readable state + decision events ----------------------

    /**
     * The division's current **machine-readable state** (R7) — the single source of truth the U13
     * legibility surfaces derive from, through the team-relative observer contract. Never diffed from
     * live actor state by a consumer; the commander owns it.
     */
    fun snapshot(): DivisionStateSnapshot {
        val anchor = centroidOrNull()
        return DivisionStateSnapshot(
            divisionId = divisionId,
            teamId = teamId,
            goal = goal.name,
            goalState = state.label,
            response = response,
            reasonCodes = reasonCodes,
            conditions = lastConditions,
            observableBehaviour = observableBehaviour(),
            anchorX = anchor?.x?.raw,
            anchorY = anchor?.y?.raw,
            targetIntentX = targetIntent?.anchor?.x?.raw,
            targetIntentY = targetIntent?.anchor?.y?.raw,
            targetIntentStrength = targetIntent?.shipCount,
            readableReason = readableReason(),
            reassignmentPending = reassignmentPending,
        )
    }

    private fun emitDecision(priorState: DivisionGoalState, priorResponse: StructuredResponse?) {
        BattleEvents.emit(
            DivisionDecision(
                DivisionDecisionPayload(
                    divisionId = divisionId,
                    teamId = teamId,
                    goal = goal.name,
                    priorGoalState = priorState.label,
                    goalState = state.label,
                    priorResponse = priorResponse,
                    response = response,
                    reasonCodes = reasonCodes,
                    conditions = lastConditions,
                    observableBehaviour = observableBehaviour(),
                    readableReason = readableReason(),
                    reassignmentPending = reassignmentPending,
                ),
            ),
        )
    }

    /** Terminal decision on division destruction (R7a): the record stays recoverable after the loss. */
    private fun emitDestroyedDecision() {
        val priorResponse = response
        reasonCodes = listOf(DivisionReasonCode.DIVISION_DESTROYED)
        response = null
        BattleEvents.emit(
            DivisionDecision(
                DivisionDecisionPayload(
                    divisionId = divisionId,
                    teamId = teamId,
                    goal = goal.name,
                    priorGoalState = state.label,
                    goalState = state.label,
                    priorResponse = priorResponse,
                    response = null,
                    reasonCodes = reasonCodes,
                    conditions = lastConditions,
                    observableBehaviour = DivisionObservableBehaviour.ELIMINATED,
                    readableReason = "Division eliminated",
                    reassignmentPending = reassignmentPending,
                ),
            ),
        )
    }

    /** The coarse enemy-observable behaviour tell derived from squadron orders (R7b). */
    private fun observableBehaviour(): DivisionObservableBehaviour {
        val living = squadrons.filter { !it.isEliminated() }
        if (living.isEmpty()) return DivisionObservableBehaviour.ELIMINATED
        val orders = living.map { it.order }
        return when {
            orders.any { it == StandingOrder.AttackFlank } -> DivisionObservableBehaviour.FLANKING
            orders.any { it == StandingOrder.Assault } -> DivisionObservableBehaviour.ADVANCING
            orders.all { it == StandingOrder.Withdraw } -> DivisionObservableBehaviour.WITHDRAWING
            else -> DivisionObservableBehaviour.HOLDING
        }
    }

    private fun readableReason(): String = when (response) {
        StructuredResponse.FULL_COMMIT -> "Committing all squadrons to finish the goal"
        StructuredResponse.REGROUP_AND_REATTEMPT -> "Regrouping to re-form, then reattempting the goal"
        StructuredResponse.PRESERVE_AND_REQUEST_REASSIGNMENT -> "Preserving strength; reassignment requested"
        StructuredResponse.TAKE_THE_INITIATIVE -> "Exploiting a local opportunity within the goal"
        null -> when (state) {
            DivisionGoalState.Complete -> "Goal complete; holding on the local fallback"
            is DivisionGoalState.Fallback -> "Holding on the local fallback"
            else -> "Pursuing the assigned goal"
        }
    }

    private fun centroidOrNull(): SceneOffset? {
        val anchors = squadrons.filter { !it.isEliminated() }.mapNotNull { it.anchor() }
        return if (anchors.isEmpty()) null else centroidOf(anchors)
    }

    // ---- Unit 10: closed-form geometry helpers -------------------------------

    private fun primaryMass(enemy: EnemyObservation): EnemyContact? {
        var best: EnemyContact? = null
        for (c in enemy.contacts) {
            if (c.shipCount <= 0) continue
            if (best == null || c.shipCount > best.shipCount) best = c
        }
        return best
    }

    private fun centroidOf(points: List<SceneOffset>): SceneOffset {
        var sx = 0f
        var sy = 0f
        for (p in points) {
            sx += p.x.raw
            sy += p.y.raw
        }
        val n = points.size.coerceAtLeast(1)
        return SceneOffset((sx / n).sceneUnit, (sy / n).sceneUnit)
    }

    private fun bearing(from: SceneOffset, to: SceneOffset): Float =
        atan2(to.y.raw - from.y.raw, to.x.raw - from.x.raw)

    private fun dist(a: SceneOffset, b: SceneOffset): Float {
        val dx = a.x.raw - b.x.raw
        val dy = a.y.raw - b.y.raw
        return sqrt(dx * dx + dy * dy)
    }

    private fun angleDiff(a: Float, b: Float): Float {
        var d = a - b
        val twoPi = (2.0 * PI).toFloat()
        while (d > PI.toFloat()) d -= twoPi
        while (d < -PI.toFloat()) d += twoPi
        return d
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    /**
     * The goal-state transition function — a total, exhaustive [when] over [DivisionGoalState] (the
     * sealed-state + exhaustive-when plan-deepening learning). Unit 11 layers the four *structured
     * responses* on top of these goal states; the model is kept minimal here but extensible.
     */
    private fun advance(current: DivisionGoalState, enemy: EnemyObservation): DivisionGoalState =
        when (current) {
            DivisionGoalState.Active -> when {
                // Goal achieved: no observable enemy strength remains to engage/attack.
                enemy.contacts.none { it.shipCount > 0 } -> DivisionGoalState.Complete
                // Goal infeasible: survivors remain but none can pursue (no Active member ⇒ no anchor).
                squadrons.none { it.anchor() != null } -> DivisionGoalState.Infeasible
                // Unit 11 (R5): strength has fallen past the risk posture's hard preservation boundary,
                // so continuing is no longer justified at the assigned risk → Infeasible, which the
                // response layer reads as Preserve and Request Reassignment.
                survivingFraction() < preservationBoundary() -> DivisionGoalState.Infeasible
                else -> DivisionGoalState.Active
            }
            // R4: after signalling completion or infeasibility, settle into the local fallback…
            DivisionGoalState.Complete -> DivisionGoalState.Fallback(fallbackPosture())
            DivisionGoalState.Infeasible -> DivisionGoalState.Fallback(fallbackPosture())
            // …and stay there absent a re-tasking admiral (AE9): no self-assigned new strategic goal.
            is DivisionGoalState.Fallback -> current
        }

    /** Apply the order for [state] to each own squadron, guarded like [BattleplanAdmiral]: skip an */
    private fun applyOrders(state: DivisionGoalState) {
        val order = orderFor(state)
        for (squadron in squadrons) {
            // …eliminated squadron, an engaged one (a new order would break its lock), or a no-op
            // re-issue. So the opening order is issued exactly once, then execution is the squadron's.
            if (squadron.isEliminated() || squadron.isEngaged || squadron.order == order) continue
            squadron.issue(order)
        }
    }

    /** The [StandingOrder] a division in [state] drives its squadrons under. Exhaustive over the state. */
    private fun orderFor(state: DivisionGoalState): StandingOrder = when (state) {
        DivisionGoalState.Active -> when (goal) {
            DivisionGoalKind.ENGAGE_LINE -> StandingOrder.Assault
            DivisionGoalKind.FLANK_AND_ATTACK_REAR -> StandingOrder.AttackFlank
        }
        // Goal complete: nothing left to fight — hold, but still engage anything that reappears.
        DivisionGoalState.Complete -> StandingOrder.Ready
        // Goal infeasible: begin preserving/holding per the risk posture straight away.
        DivisionGoalState.Infeasible -> fallbackOrder(fallbackPosture())
        is DivisionGoalState.Fallback -> fallbackOrder(state.posture)
    }

    /** The R4 fallback posture from the division's risk: aggressive/measured engage, cautious preserves. */
    private fun fallbackPosture(): FallbackPosture = when (risk) {
        RiskPosture.AGGRESSIVE, RiskPosture.MEASURED -> FallbackPosture.ENGAGE_OPPORTUNISTICALLY
        RiskPosture.CAUTIOUS -> FallbackPosture.PRESERVE
    }

    private fun fallbackOrder(posture: FallbackPosture): StandingOrder = when (posture) {
        // Hold position, but lock on and fight anything that comes into range (opportunistic).
        FallbackPosture.ENGAGE_OPPORTUNISTICALLY -> StandingOrder.Ready
        // Fall back away from the nearest enemy, preserving strength; never locks on.
        FallbackPosture.PRESERVE -> StandingOrder.Withdraw
    }

    companion object {
        // --- Unit 10 threat-recognition + screening tuning (placeholders; tuned in Gate 2 characterization) ---

        /** A contact must be within this range (m) of the protected asset to count as a local threat. */
        private const val THREAT_RADIUS_M = 3000f

        /** Minimum angle (rad, ~60°) off the front axis for a contact to read as a flank/rear approach. */
        private const val FLANK_ANGLE_RAD = 1.0472f

        /** Sustained closing-threat presence (ms) before a screen arms — the hysteresis LOWER edge. */
        private const val THREAT_ARM_MS = 1500

        /** Sustained threat absence (ms) before an armed screen is recalled — the hysteresis UPPER edge. */
        private const val THREAT_CLEAR_MS = 2000

        /** A dominant threat whose range grows by more than this (m) frame-to-frame is treated as receding. */
        private const val RECEDE_SLACK_M = 50f

        /** Where on the asset→threat segment screeners interpose (0 = on the asset, 1 = on the threat). */
        private const val INTERPOSE_FRACTION = 0.5f

        /** Float comparison epsilon for the deterministic dominant-threat tie-break and zero-length guards. */
        private const val EPS = 1e-3f

        // --- Unit 11 structured-response tuning (placeholders; tuned in Gate 2 characterization) ---

        /** Local force ratio (own/enemy) at or above which a healthy division presses a Full Commit. */
        private const val FULL_COMMIT_RATIO = 1.5

        /** A target of opportunity must be no stronger than this (visible ships) to be worth diverting to. */
        private const val OPPORTUNITY_MAX_STRENGTH = 2

        /** A new candidate response must persist this long (ms) before it can be selected (anti-flap, R7c). */
        private const val RESPONSE_ARM_MS = 500

        /** Minimum sim-time (ms) a response is held before a *different* one can replace it (R7c). */
        private const val MIN_COMMITMENT_MS = 2000

        /** Neutral conditions before the first assessment (e.g. a division destroyed before it ever ticked). */
        private val ZERO_CONDITIONS = DivisionTacticalConditions(
            ownStrength = 0, enemyStrength = 0, survivingFraction = 0.0,
            strengthRatio = 0.0, underFireSquadrons = 0, opportunityStrength = null,
        )

        /**
         * Compile a side's opening [plan] into one [DivisionCommander] per [Division] (R2), resolving
         * each division's authored `squadronIds` against the live [squadronsById] built at spawn.
         *
         * Fails **at compilation** (throws), not mid-battle, when the plan is malformed for the
         * opening-orders path (the "error" acceptance case): a division with no [goal], or one that
         * references a squadron id absent from the scenario. `startScene` calls this once, so an
         * authoring mistake surfaces as a clean scene-start failure rather than silent no-command.
         */
        fun compileOpeningOrders(
            plan: Battleplan,
            teamId: String,
            squadronsById: Map<String, Squadron>,
        ): List<DivisionCommander> = plan.divisions.map { division ->
            val goal = division.goal
                ?: error(
                    "opening-orders plan '${plan.id}' division '${division.id}' has no goal — " +
                        "OPENING_ORDERS requires a DivisionGoalKind on every division",
                )
            val squadrons = division.squadronIds.map { id ->
                squadronsById[id]
                    ?: error(
                        "opening-orders plan '${plan.id}' division '${division.id}' references unknown " +
                            "squadron '$id' (not present in the scenario)",
                    )
            }
            DivisionCommander(division.id, goal, division.role, squadrons, teamId)
        }
    }
}

/**
 * The sealed **goal-state machine** a [DivisionCommander] runs (Unit 7, R4). Sealed so every
 * transition and order mapping is an exhaustive `when` the compiler checks — the plan-deepening
 * learning. Kept minimal but extensible: Unit 11 adds the four structured *responses* (Full Commit /
 * Regroup and Reattempt / Take the Initiative / Preserve and Request Reassignment) on top of these
 * goal states rather than replacing them.
 */
sealed interface DivisionGoalState {
    /** A short stable label for the [DivisionGoalChanged] event / logs. */
    val label: String

    /** The division is actively pursuing its assigned goal. */
    data object Active : DivisionGoalState {
        override val label get() = "active"
    }

    /** The goal has been achieved (nothing observable left to engage/attack). Transient → [Fallback]. */
    data object Complete : DivisionGoalState {
        override val label get() = "complete"
    }

    /** The goal can no longer be pursued (survivors remain, but none can act). Transient → [Fallback]. */
    data object Infeasible : DivisionGoalState {
        override val label get() = "infeasible"
    }

    /**
     * The terminal local behaviour a division holds after its goal completes or becomes infeasible,
     * absent a re-tasking admiral (R4). [posture] is derived once from the division's risk posture.
     */
    data class Fallback(val posture: FallbackPosture) : DivisionGoalState {
        override val label get() = "fallback:${posture.name.lowercase()}"
    }
}

/** The two R4 fallback stances a division settles into when its goal ends (chosen by risk posture). */
enum class FallbackPosture {
    /** Keep fighting locally — hold and engage opportunistically (aggressive / measured risk). */
    ENGAGE_OPPORTUNISTICALLY,

    /** Withdraw and preserve combat strength, keeping a reassignment implicitly pending (cautious risk). */
    PRESERVE,
}

/**
 * One **externally observable** enemy contact — the ONLY enemy state a [DivisionCommander] may read
 * (R7b). Carries a rough [anchor] (visible position) and [shipCount] (visible strength). It
 * deliberately carries NO enemy order/goal/combat-state/posture — that privileged command state is
 * never handed to a division. Built by the sim loop from live enemy squadrons and reduced to these
 * fields before it reaches the commander.
 */
data class EnemyContact(
    val anchor: SceneOffset?,
    val shipCount: Int,
)

/**
 * The team-relative enemy picture passed to a [DivisionCommander] each tick: a flat list of visible
 * [EnemyContact]s. Flat (not grouped by division/side) precisely so the commander cannot infer enemy
 * command structure from it.
 */
data class EnemyObservation(val contacts: List<EnemyContact>) {
    companion object {
        /** No visible enemy — the observation that drives a division's goal to [DivisionGoalState.Complete]. */
        val NONE = EnemyObservation(emptyList())
    }
}

/**
 * A recognised **flanking/rear threat** a [DivisionCommander] is screening against (Unit 10). Derived
 * purely from the team-observable [EnemyObservation]: [anchor] and visible [shipCount] of the threat,
 * plus its [rangeToAsset] (distance to the division's protected asset at recognition). Carries no
 * enemy privileged state — the Unit 7 authority boundary holds.
 */
data class ThreatAssessment(
    val anchor: SceneOffset,
    val shipCount: Int,
    val rangeToAsset: Float,
)
