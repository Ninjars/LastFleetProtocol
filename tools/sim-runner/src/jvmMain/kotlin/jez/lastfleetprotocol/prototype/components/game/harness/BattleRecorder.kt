package jez.lastfleetprotocol.prototype.components.game.harness

import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvent
import jez.lastfleetprotocol.prototype.components.game.combat.DivisionDecision
import jez.lastfleetprotocol.prototype.components.game.combat.DivisionGoalChanged
import jez.lastfleetprotocol.prototype.components.game.combat.DivisionScreenChanged
import jez.lastfleetprotocol.prototype.components.game.combat.EngagementChanged
import jez.lastfleetprotocol.prototype.components.game.combat.ImpactEvent
import jez.lastfleetprotocol.prototype.components.game.combat.OrderIssued
import jez.lastfleetprotocol.prototype.components.game.combat.PlanPhaseChanged
import jez.lastfleetprotocol.prototype.components.game.combat.PositionSample
import jez.lastfleetprotocol.prototype.components.game.combat.ShotFired
import jez.lastfleetprotocol.prototype.components.game.combat.ShipFacingSample
import jez.lastfleetprotocol.prototype.components.game.combat.ShotOutcome
import jez.lastfleetprotocol.prototype.components.game.combat.ShotResolved
import jez.lastfleetprotocol.prototype.components.game.combat.UnderFireChanged
import jez.lastfleetprotocol.prototype.components.game.managers.GameStateManager.GameResult
import jez.lastfleetprotocol.prototype.components.game.squadron.CombatState
import jez.lastfleetprotocol.prototype.components.game.squadron.Squadron
import kotlin.math.round

/**
 * U4 — the battle recorder. Turns one headless battle into a tick-stamped JSONL event log (the
 * per-battle stream) plus a single [Summary] row (the per-batch analysis unit, R4). It is the
 * "logs are the API" surface the agency-delta instrument (U6) and the battleplan matchup matrix
 * read.
 *
 * **Purely event-driven.** The recorder subscribes to the whole [BattleEvent] stream
 * ([jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents.subscribeAll]) and never
 * reaches into live squadron/ship state to *infer* what happened. Every tactical signal it logs is
 * an explicit event the sim emits at the transition: `OrderIssued`/`EngagementChanged` from
 * `Squadron`, `PositionSample` from the game loop on its own cadence, impacts/losses/module-state
 * from the collision path. The only state reads are two one-shot framing snapshots the *harness*
 * hands it — the opening roster ([onBattleStart]) and the closing survivors ([onBattleEnd]).
 *
 * **Determinism.** Every line is a pure function of the (deterministic) tick number and the
 * (deterministic) event stream, so two same-`(scenario, seed)` runs produce byte-identical JSONL —
 * the recorder's own replay-identity guarantee, one level above U2's impact-only digest.
 *
 * Not thread-safe by design: driven single-threaded from [HeadlessBattleHarness]'s tick loop, like
 * the sim itself. Dependency-light (no Kubriko, no coroutines) so U5's `:tools:sim-runner` can lift
 * it out of jvmTest unchanged.
 */
class BattleRecorder(
    private val scenarioName: String,
    private val seed: Long?,
    /** The player-side agency-sweep policy this battle ran under (schema v4 / A5). */
    private val playerPolicy: String = PlayerPolicy.PASSIVE.cliToken,
) {
    /** The current sim tick, set by the harness before it drives the tick that produces these events. */
    var currentTick: Int = 0

    private val log = StringBuilder()

    // Summary tallies (R4). Damage is bucketed by shooter side; a per-weapon-class split needs a
    // weapon-class field on ImpactEvent.Penetrate (a sim change coordinated with Phase B) — deferred.
    private var impacts = 0
    private var ricochets = 0
    private var deflects = 0
    private var penetrations = 0
    private var systemChanges = 0
    private var volatiles = 0
    private var shipsLost = 0
    private var ordersPlayer = 0
    private var ordersEnemy = 0
    private var engagementChanges = 0
    private var underFireTransitions = 0
    // Shot-lifecycle tallies (schema v5 / Autonomous Combat Foundation U2). shotsFired must equal
    // shotsResolved over a completed battle (the "exactly one resolution per shot" invariant); the
    // outcome split is the raw material for approach-survivability / overkill gate metrics.
    private var shotsFired = 0
    private var shotsResolved = 0
    private var shotsHitIntended = 0
    private var shotsHitOther = 0
    private var shotsMissed = 0
    private var shotsExpired = 0
    // Per-ship facing/kinematic samples emitted (schema v6 / U6) — a coarse volume check for the new
    // telemetry; the per-sample lines are the analysis surface.
    private var facingSamples = 0
    private var damageByPlayer = 0f
    private var damageByEnemy = 0f
    private val lostByKey = sortedMapOf<String, Int>() // "side/class" -> count

    /** The finished per-battle summary. Null until [onBattleEnd]. */
    var summary: Summary? = null
        private set

    /**
     * One machine-readable row per battle (R4): the whole battle collapsed to counts and outcomes so
     * a 200-battle sweep is analyzable without opening 200 logs. Serialized as the last line of the
     * per-battle JSONL *and* collected into the batch-level `summary.jsonl` (U5).
     */
    data class Summary(
        val scenario: String,
        val seed: Long?,
        val result: GameResult?,
        /**
         * The analysis-facing outcome ([BattleOutcome]) derived from [result] + survivor counts —
         * notably splitting a mutual wipe out of the sim's player-centric `DEFEAT` into `DRAW`. Use
         * this (not [result]) for win/loss/draw tallies over a sweep.
         */
        val outcome: BattleOutcome,
        val durationTicks: Int,
        val durationMs: Long,
        val playerSurvivors: Int,
        val enemySurvivors: Int,
        val survivorsByClass: Map<String, Int>,
        val lostByClass: Map<String, Int>,
        val impacts: Int,
        val ricochets: Int,
        val deflects: Int,
        val penetrations: Int,
        val systemChanges: Int,
        val volatileDetonations: Int,
        val shipsLost: Int,
        val ordersByPlayer: Int,
        val ordersByEnemy: Int,
        val engagementChanges: Int,
        /**
         * Shot-lifecycle tallies (schema v5 / U2). [shotsFired] must equal [shotsResolved] over a
         * completed battle — the "exactly one resolution per shot" invariant, including the
         * termination flush. The outcome split feeds approach-survivability and overkill gate metrics.
         */
        val shotsFired: Int,
        val shotsResolved: Int,
        val shotsHitIntended: Int,
        val shotsHitOther: Int,
        val shotsMissed: Int,
        val shotsExpired: Int,
        /** Per-ship facing/kinematic samples recorded over the battle (schema v6 / U6). */
        val facingSamples: Int,
        /**
         * Count of squadron taking-fire transitions (both entering and breaking off) over the battle —
         * a coarse "fire-pressure" metric independent of the impact partition. Surfaces the under-fire
         * signal a future admiral reacts to, so a sweep can correlate it with outcomes.
         */
        val underFireTransitions: Int,
        val damageDealtByPlayer: Double,
        val damageDealtByEnemy: Double,
        /** The player-side agency-sweep policy (passive / plan-static / plan-active …) — schema v4 / A5. */
        val playerPolicy: String,
        /** Each side's snapshotted starting total ship mass (R20 attrition currency). */
        val playerStartMass: Double,
        val enemyStartMass: Double,
        /**
         * Fraction (0..1) of the *enemy's* start mass the player destroyed — the player's attrition
         * score. Its mirror [enemyMassDestroyedFraction] is the enemy's. `agency` compares these across
         * the plan-active / plan-static rungs.
         */
        val playerMassDestroyedFraction: Double,
        val enemyMassDestroyedFraction: Double,
    )

    /**
     * Called once after `startScene`, with the two sides' squadrons — a one-shot roster snapshot for
     * the opening `battleStart` record. (Read-only, initialization-time; the ongoing stream is all
     * events.)
     */
    fun onBattleStart(playerSquadrons: List<Squadron>, enemySquadrons: List<Squadron>) {
        line(
            J.obj(
                "t" to 0,
                "type" to "battleStart",
                "schema" to SCHEMA_VERSION,
                "scenario" to scenarioName,
                "seed" to seed,
                "squadrons" to (playerSquadrons + enemySquadrons).map { squadronBrief(it) },
            ),
        )
    }

    /**
     * Subscribed to [jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents.subscribeAll].
     * One switch over the whole event family — impacts route to [onImpact], tactical events log
     * directly. Everything is stamped with [currentTick].
     */
    fun onBattleEvent(event: BattleEvent) {
        when (event) {
            is ImpactEvent -> onImpact(event)

            is OrderIssued -> {
                if (event.teamId == Ship.TEAM_PLAYER) ordersPlayer++ else ordersEnemy++
                line(
                    J.obj(
                        "t" to currentTick, "type" to "order", "side" to sideForTeam(event.teamId),
                        "squadron" to event.squadronId, "order" to event.order.name,
                        "prev" to event.previousOrder.name,
                    ),
                )
            }

            is EngagementChanged -> {
                engagementChanges++
                val engaged = event.state as? CombatState.Engaged
                line(
                    J.obj(
                        "t" to currentTick, "type" to "engagement", "side" to sideForTeam(event.teamId),
                        "squadron" to event.squadronId,
                        "state" to if (engaged != null) "Engaged" else "Unengaged",
                        "target" to engaged?.targetSquadronId,
                        "orbit" to engaged?.orbitDirection?.name,
                        "prev" to if (event.previousState is CombatState.Engaged) "Engaged" else "Unengaged",
                    ),
                )
            }

            is PositionSample -> line(
                J.obj(
                    "t" to currentTick, "type" to "position", "side" to sideForTeam(event.teamId),
                    "squadron" to event.squadronId, "x" to event.position.x.raw, "y" to event.position.y.raw,
                    "members" to event.memberCount,
                ),
            )

            // Autonomous Combat Foundation U6 (schema v6): per-ship facing/kinematic sample on the
            // position cadence. `h` = hull heading (rad); `tf` = actively threat-facing. Additive
            // telemetry — the raw material for threat-facing-adherence / rear-arc-access gate metrics,
            // inert to the impact-only R7 digest.
            is ShipFacingSample -> {
                facingSamples++
                line(
                    J.obj(
                        "t" to currentTick, "type" to "facing", "side" to sideForTeam(event.teamId),
                        "squadron" to event.squadronId, "ship" to event.shipId, "class" to event.shipClass,
                        "x" to event.position.x.raw, "y" to event.position.y.raw,
                        "h" to event.headingRad, "tf" to event.threatFacing,
                    ),
                )
            }

            is UnderFireChanged -> {
                underFireTransitions++
                line(
                    J.obj(
                        "t" to currentTick, "type" to "underFire", "side" to sideForTeam(event.teamId),
                        "squadron" to event.squadronId, "underFire" to event.underFire,
                        "x" to event.anchor?.x?.raw, "y" to event.anchor?.y?.raw,
                    ),
                )
            }

            // Phase 4 (doctrine): a battleplan advanced a phase. Logged as an additive line type so an
            // agency sweep can see when a plan committed (e.g. the Assault hammer release) relative to
            // the battle clock. The versioned Summary count is deferred to Unit A5's schema-v4 bump.
            is PlanPhaseChanged -> line(
                J.obj(
                    "t" to currentTick, "type" to "planPhase", "side" to sideForTeam(event.teamId),
                    "plan" to event.planId, "from" to event.fromPhaseId, "to" to event.toPhaseId,
                ),
            )

            // Foundation A U7: a division's goal state transitioned (Active → Complete/Infeasible →
            // Fallback). Additive line type — the decision-event seam a future admiral would re-task on.
            is DivisionGoalChanged -> line(
                J.obj(
                    "t" to currentTick, "type" to "divisionGoal", "side" to sideForTeam(event.teamId),
                    "division" to event.divisionId, "goal" to event.goal,
                    "from" to event.fromState, "to" to event.toState,
                ),
            )

            // Foundation A U11: a division made a structured command decision (goal transition and/or a
            // change of structured response). The richer decision event — the single machine-readable
            // source of truth the U13 legibility surfaces derive from. Additive line type (validation
            // tooling = the privileged both-sides consumer), inert to the impact-only R7 digest.
            is DivisionDecision -> line(
                J.obj(
                    "t" to currentTick, "type" to "divisionDecision",
                    "side" to sideForTeam(event.payload.teamId), "division" to event.payload.divisionId,
                    "goal" to event.payload.goal,
                    "fromState" to event.payload.priorGoalState, "state" to event.payload.goalState,
                    "fromResponse" to event.payload.priorResponse?.label,
                    "response" to event.payload.response?.label,
                    "reasons" to event.payload.reasonCodes.map { it.name },
                    "behaviour" to event.payload.observableBehaviour.name,
                    "reassignmentPending" to event.payload.reassignmentPending,
                    "conditions" to mapOf(
                        "ownStrength" to event.payload.conditions.ownStrength,
                        "enemyStrength" to event.payload.conditions.enemyStrength,
                        "survivingFraction" to event.payload.conditions.survivingFraction,
                        "strengthRatio" to event.payload.conditions.strengthRatio,
                        "underFireSquadrons" to event.payload.conditions.underFireSquadrons,
                        "opportunityStrength" to event.payload.conditions.opportunityStrength,
                    ),
                    "reason" to event.payload.readableReason,
                ),
            )

            // Foundation A U14 (schema v7): a division's screening response armed/recalled. The AE10
            // metric surface — arm tick (vs flank arrival) is the reaction latency; `frontPressing` is
            // the pressure cost; `screeners` is which mediums re-tasked. Additive, inert to the R7 digest.
            is DivisionScreenChanged -> line(
                J.obj(
                    "t" to currentTick, "type" to "divisionScreen", "side" to sideForTeam(event.teamId),
                    "division" to event.divisionId, "active" to event.active,
                    "screeners" to event.screenerIds, "frontPressing" to event.frontPressing,
                    "assetX" to event.assetAnchor?.x?.raw, "assetY" to event.assetAnchor?.y?.raw,
                    "threatX" to event.threatAnchor?.x?.raw, "threatY" to event.threatAnchor?.y?.raw,
                ),
            )

            // Autonomous Combat Foundation U2 (schema v5): the shot lifecycle. A ShotFired carries the
            // durable intent (firing ship, salvo, intended target, launch geometry); a ShotResolved is
            // its single terminal disposition. Additive tactical events — inert to the impact-only R7
            // digest, the raw material for approach/overkill gate metrics.
            is ShotFired -> {
                shotsFired++
                line(
                    J.obj(
                        "t" to currentTick, "type" to "shotFired", "side" to sideForTeam(event.teamId),
                        "shot" to event.shotId, "salvo" to event.salvoId, "ship" to event.firingShipId,
                        "target" to event.intendedTargetId,
                        "x" to event.origin.x.raw, "y" to event.origin.y.raw,
                        "vx" to event.velocity.x.raw, "vy" to event.velocity.y.raw,
                    ),
                )
            }

            is ShotResolved -> {
                shotsResolved++
                when (event.outcome) {
                    ShotOutcome.HitIntended -> shotsHitIntended++
                    ShotOutcome.HitOther -> shotsHitOther++
                    ShotOutcome.Miss -> shotsMissed++
                    ShotOutcome.Expired -> shotsExpired++
                }
                line(
                    J.obj(
                        "t" to currentTick, "type" to "shotResolved", "side" to sideForTeam(event.teamId),
                        "shot" to event.shotId, "salvo" to event.salvoId, "ship" to event.firingShipId,
                        "target" to event.intendedTargetId, "struck" to event.struckShipId,
                        "outcome" to event.outcome.name,
                        "x" to event.position.x.raw, "y" to event.position.y.raw,
                    ),
                )
            }
        }
    }

    private fun onImpact(event: ImpactEvent) {
        impacts++
        when (event) {
            is ImpactEvent.Ricochet -> {
                ricochets++
                line(impactLine("ricochet", event.position, event.shooterTeamId, event.struckTeamId))
            }

            is ImpactEvent.Deflect -> {
                deflects++
                line(impactLine("deflect", event.position, event.shooterTeamId, event.struckTeamId))
            }

            is ImpactEvent.Penetrate -> {
                penetrations++
                if (event.shooterTeamId == Ship.TEAM_PLAYER) damageByPlayer += event.damage else damageByEnemy += event.damage
                line(
                    J.obj(
                        "t" to currentTick, "type" to "impact", "kind" to "penetrate",
                        "shooter" to sideForTeam(event.shooterTeamId), "struck" to sideForTeam(event.struckTeamId),
                        "x" to event.position.x.raw, "y" to event.position.y.raw, "damage" to event.damage,
                    ),
                )
            }

            is ImpactEvent.ShipLost -> {
                shipsLost++
                val side = sideForTeam(event.teamId)
                lostByKey.merge("$side/${event.shipClass}", 1, Int::plus)
                line(
                    J.obj(
                        "t" to currentTick, "type" to "shipLost", "side" to side, "ship" to event.shipName,
                        "class" to event.shipClass, "cause" to event.cause.name,
                        "x" to event.position.x.raw, "y" to event.position.y.raw,
                    ),
                )
            }

            is ImpactEvent.SystemStateChanged -> {
                systemChanges++
                line(
                    J.obj(
                        "t" to currentTick, "type" to "systemChange", "side" to sideForTeam(event.teamId),
                        "ship" to event.shipName, "system" to event.systemType.name, "state" to event.state.name,
                        "systemId" to event.systemId, "x" to event.position.x.raw, "y" to event.position.y.raw,
                    ),
                )
            }

            is ImpactEvent.VolatileDetonation -> {
                volatiles++
                line(
                    J.obj(
                        "t" to currentTick, "type" to "volatile", "side" to sideForTeam(event.teamId),
                        "ship" to event.shipName, "radius" to event.radius,
                        "x" to event.position.x.raw, "y" to event.position.y.raw,
                    ),
                )
            }
        }
    }

    /** Called once the battle is decided (or the tick budget expires). Builds and appends the summary. */
    fun onBattleEnd(
        result: GameResult?,
        durationTicks: Int,
        durationMs: Long,
        playerShips: List<Ship>,
        enemyShips: List<Ship>,
        playerStartMass: Float = 0f,
        enemyStartMass: Float = 0f,
        playerSurvivingMass: Float = 0f,
        enemySurvivingMass: Float = 0f,
    ) {
        val survivorsByClass = sortedMapOf<String, Int>()
        for (ship in playerShips) survivorsByClass.merge("${Ship.TEAM_PLAYER}/${ship.shipClass}", 1, Int::plus)
        for (ship in enemyShips) survivorsByClass.merge("${Ship.TEAM_ENEMY}/${ship.shipClass}", 1, Int::plus)
        val s = Summary(
            scenario = scenarioName,
            seed = seed,
            result = result,
            outcome = classifyBattleOutcome(result, playerShips.size, enemyShips.size),
            durationTicks = durationTicks,
            durationMs = durationMs,
            playerSurvivors = playerShips.size,
            enemySurvivors = enemyShips.size,
            survivorsByClass = survivorsByClass,
            lostByClass = lostByKey.toMap(),
            impacts = impacts,
            ricochets = ricochets,
            deflects = deflects,
            penetrations = penetrations,
            systemChanges = systemChanges,
            volatileDetonations = volatiles,
            shipsLost = shipsLost,
            ordersByPlayer = ordersPlayer,
            ordersByEnemy = ordersEnemy,
            engagementChanges = engagementChanges,
            shotsFired = shotsFired,
            shotsResolved = shotsResolved,
            shotsHitIntended = shotsHitIntended,
            shotsHitOther = shotsHitOther,
            shotsMissed = shotsMissed,
            shotsExpired = shotsExpired,
            facingSamples = facingSamples,
            underFireTransitions = underFireTransitions,
            damageDealtByPlayer = round2(damageByPlayer),
            damageDealtByEnemy = round2(damageByEnemy),
            playerPolicy = playerPolicy,
            playerStartMass = round2(playerStartMass),
            enemyStartMass = round2(enemyStartMass),
            // Player's score = fraction of the ENEMY's start mass it destroyed; enemy's is the mirror.
            playerMassDestroyedFraction = massDestroyedFraction(enemyStartMass, enemySurvivingMass),
            enemyMassDestroyedFraction = massDestroyedFraction(playerStartMass, playerSurvivingMass),
        )
        summary = s
        line(summaryJson(s))
    }

    /** The per-battle JSONL: one JSON object per line, terminated by the summary row. */
    fun eventsJsonl(): String = log.toString()

    /** The batch row (one line for `summary.jsonl`). [onBattleEnd] must have run. */
    fun summaryLine(): String = summaryJson(requireNotNull(summary) { "summaryLine() before onBattleEnd()" })

    // An ordered map so J.obj renders it as a nested object inside the squadrons array. (A plain
    // string here would be string-escaped by J.value — the schema-v1 double-encoding U5 fixed.)
    private fun squadronBrief(s: Squadron): Map<String, Any?> = linkedMapOf(
        "id" to s.squadronId, "side" to sideForTeam(s.teamId), "role" to s.role,
        "members" to s.members.size, "order" to s.order.name,
    )

    private fun impactLine(kind: String, position: com.pandulapeter.kubriko.types.SceneOffset, shooter: String, struck: String) =
        J.obj(
            "t" to currentTick, "type" to "impact", "kind" to kind,
            "shooter" to sideForTeam(shooter), "struck" to sideForTeam(struck),
            "x" to position.x.raw, "y" to position.y.raw,
        )

    private fun summaryJson(s: Summary) = J.obj(
        "type" to "summary", "schema" to SCHEMA_VERSION, "scenario" to s.scenario, "seed" to s.seed,
        "result" to s.result?.name, "outcome" to s.outcome.name,
        "durationTicks" to s.durationTicks, "durationMs" to s.durationMs,
        "playerSurvivors" to s.playerSurvivors, "enemySurvivors" to s.enemySurvivors,
        "survivorsByClass" to s.survivorsByClass, "lostByClass" to s.lostByClass,
        "impacts" to s.impacts, "ricochets" to s.ricochets, "deflects" to s.deflects,
        "penetrations" to s.penetrations, "systemChanges" to s.systemChanges,
        "volatileDetonations" to s.volatileDetonations, "shipsLost" to s.shipsLost,
        "ordersByPlayer" to s.ordersByPlayer, "ordersByEnemy" to s.ordersByEnemy,
        "engagementChanges" to s.engagementChanges,
        "shotsFired" to s.shotsFired, "shotsResolved" to s.shotsResolved,
        "shotsHitIntended" to s.shotsHitIntended, "shotsHitOther" to s.shotsHitOther,
        "shotsMissed" to s.shotsMissed, "shotsExpired" to s.shotsExpired,
        "facingSamples" to s.facingSamples,
        "underFireTransitions" to s.underFireTransitions,
        "damageDealtByPlayer" to s.damageDealtByPlayer, "damageDealtByEnemy" to s.damageDealtByEnemy,
        "playerPolicy" to s.playerPolicy,
        "playerStartMass" to s.playerStartMass, "enemyStartMass" to s.enemyStartMass,
        "playerMassDestroyedFraction" to s.playerMassDestroyedFraction,
        "enemyMassDestroyedFraction" to s.enemyMassDestroyedFraction,
    )

    /** Fraction (rounded) of [startMass] destroyed given [survivingMass]; 0 when there was no start mass. */
    private fun massDestroyedFraction(startMass: Float, survivingMass: Float): Double =
        if (startMass <= 0f) 0.0 else round2(((startMass - survivingMass) / startMass).coerceIn(0f, 1f))

    private fun sideForTeam(teamId: String) = if (teamId == Ship.TEAM_PLAYER) SIDE_PLAYER else SIDE_ENEMY

    private fun line(json: String) {
        log.append(json).append('\n')
    }

    companion object {
        /**
         * Bump on any breaking change to the JSONL/summary shape. See the U4 schema note.
         * v2 (U6 follow-up): summary gains the analysis-facing `outcome` field ([BattleOutcome];
         * splits mutual-annihilation `DRAW` out of the sim's player-centric `DEFEAT`).
         * v3 (under-fire signal): a new `underFire` event line (squadron taking-fire transitions) and
         * the summary's `underFireTransitions` count.
         * v4 (battleplans / R20 attrition, A5): a `planPhase` event line (doctrine phase commits) and
         * the summary gains `playerPolicy`, per-side `startMass`, and `player`/`enemyMassDestroyedFraction`
         * — the 3-control-rung agency metric's recorded fields.
         * v5 (Autonomous Combat Foundation U2): `shotFired`/`shotResolved` event lines (the deterministic
         * shot lifecycle — durable intent + exactly one resolution per shot, including the termination
         * flush) and the summary's `shotsFired`/`shotsResolved` + per-outcome counts. These are additive
         * tactical events, inert to the impact-only R7 event digest (`PASSIVE_GOLDEN_5EED` unchanged).
         * v6 (Autonomous Combat Foundation U6): a per-ship `facing` event line (position, hull heading,
         * actively-threat-facing flag) sampled on the `position` cadence, plus the summary's
         * `facingSamples` count. The Gate 1 threat-facing-adherence / rear-arc-access metric surface;
         * additive telemetry, inert to the impact-only R7 digest (`PASSIVE_GOLDEN_5EED` unchanged).
         * v7 (Autonomous Combat Foundation U14): a `divisionScreen` event line (a division's screening
         * response arming/recalling — screeners re-tasked, front-pressure cost, interpose geometry), the
         * Gate 2 AE10 metric surface. Only opening-orders scenarios emit it; additive telemetry, inert
         * to the impact-only R7 digest (`PASSIVE_GOLDEN_5EED` unchanged).
         */
        const val SCHEMA_VERSION = 7

        const val SIDE_PLAYER = "player"
        const val SIDE_ENEMY = "enemy"

        private fun round2(v: Float): Double = round(v.toDouble() * 100.0) / 100.0
    }

    /**
     * Minimal, dependency-free, deterministic JSON writer. Compact (no spaces), keys in insertion
     * order, floats rounded to 2 dp — so same-seed runs produce byte-identical text (the recorder's
     * replay guarantee) without a serialization plugin or locale-sensitive formatting.
     */
    private object J {
        fun obj(vararg fields: Pair<String, Any?>): String =
            fields.joinToString(",", "{", "}") { (k, v) -> str(k) + ":" + value(v) }

        private fun value(v: Any?): String = when (v) {
            null -> "null"
            is String -> str(v)
            is Boolean, is Int, is Long -> v.toString()
            is Float -> num(v.toDouble())
            is Double -> num(v)
            is Map<*, *> -> v.entries.joinToString(",", "{", "}") { (k, vv) -> str(k.toString()) + ":" + value(vv) }
            is List<*> -> v.joinToString(",", "[", "]") { value(it) }
            else -> str(v.toString())
        }

        private fun num(d: Double): String {
            val r = round(d * 100.0) / 100.0
            // Collapse whole values (and -0.0) to a clean integer form.
            return if (r == r.toLong().toDouble()) r.toLong().toString() else r.toString()
        }

        fun str(s: String): String = buildString {
            append('"')
            for (c in s) when (c) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (c.code < 0x20) append("\\u").append(c.code.toString(16).padStart(4, '0')) else append(c)
            }
            append('"')
        }
    }
}
