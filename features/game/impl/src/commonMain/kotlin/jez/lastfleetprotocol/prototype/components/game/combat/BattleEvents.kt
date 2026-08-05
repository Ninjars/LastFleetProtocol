package jez.lastfleetprotocol.prototype.components.game.combat

import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.actors.DestructionCause
import jez.lastfleetprotocol.prototype.components.game.squadron.CombatState
import jez.lastfleetprotocol.prototype.components.game.squadron.StandingOrder
import jez.lastfleetprotocol.prototype.components.game.systems.DamageState
import jez.lastfleetprotocol.prototype.components.game.systems.SystemStateSnapshot
import jez.lastfleetprotocol.prototype.components.gamecore.command.DivisionDecisionPayload
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemType

/**
 * Anything worth surfacing from a live battle to an observer (presentation *or* analysis). The
 * umbrella supertype over the two families that ride the [BattleEvents] bus:
 *  - [ImpactEvent] — discrete *combat* moments (impacts, losses, module state, cook-offs), consumed
 *    by radar markers and the sound framework;
 *  - the *tactical* events [OrderIssued] / [EngagementChanged] / [PositionSample] — squadron command
 *    telemetry, emitted explicitly from the sim at the transition (never inferred by an observer
 *    reaching into live state). The UI can react to these (order flashes, engagement indicators,
 *    squadron blips) and the U4 recorder logs them; the shipped game simply has no subscriber yet,
 *    so emission is a no-op broadcast (additive, R7).
 */
sealed interface BattleEvent

/**
 * Discrete battle moments worth surfacing to presentation layers (Radar View
 * Phase 1 / U5, R10). One sealed type, branched at consumers — the learnings-doc
 * pattern (`plan-deepening-patterns-2026-04-17.md`): the variant carries the
 * moment, so a single subscription can serve radar markers now and the sound
 * framework later (U7) without a second hook surface.
 *
 * Events are plain data (positions, team ids, magnitudes) rather than live actor
 * references: markers outlive the actors that caused them (a `ShipLost` marker is
 * drawn after the ship has been removed), so holding `Ship`/`Bullet` here would
 * pin dead actors for the marker's TTL.
 *
 * `ImpactOutcome.Miss` deliberately has no event variant — origin decision;
 * near-miss treatment is deferred to playtest.
 */
sealed interface ImpactEvent : BattleEvent {
    /** World-space position the event is anchored to. */
    val position: SceneOffset

    /** Round glanced off armour at a shallow angle. */
    data class Ricochet(
        override val position: SceneOffset,
        val shooterTeamId: String,
        val struckTeamId: String,
    ) : ImpactEvent

    /** Round struck square but failed to penetrate. */
    data class Deflect(
        override val position: SceneOffset,
        val shooterTeamId: String,
        val struckTeamId: String,
    ) : ImpactEvent

    /** Round penetrated armour; [damage] is the routed magnitude. */
    data class Penetrate(
        override val position: SceneOffset,
        val shooterTeamId: String,
        val struckTeamId: String,
        val damage: Float,
    ) : ImpactEvent

    /** A ship reached terminal [jez.lastfleetprotocol.prototype.components.game.actors.ShipLifecycle.Destroyed]. */
    data class ShipLost(
        override val position: SceneOffset,
        val teamId: String,
        val shipClass: String,
        val cause: DestructionCause,
        /**
         * Battle-stable, human-legible ship id (e.g. `"enemy frigate 2"`) — the collation key the
         * combat log shares with [SystemStateChanged] so a ship's module + loss lines group
         * together. Defaults to `"<team> <class>"` for fixtures that don't assign an ordinal.
         */
        val shipName: String = "$teamId $shipClass",
    ) : ImpactEvent

    /**
     * A volatile module cooked off (Phase 3 / U9, R8): after its short destruction fuse, an internal
     * blast fired from the module. The dramatic "ammunition cook-off / reactor cascade" moment — a
     * distinct, loud explosion marker on the plot, larger than a penetration. Plain data ([radius]
     * sizes the VFX; [shipName] collates it in the combat log) so the marker outlives the ship that
     * blew up. Emitted by `Ship.serviceVolatileFuses` (and once at the ship's own destruction so a
     * kill-frame cook-off still reads).
     */
    data class VolatileDetonation(
        override val position: SceneOffset,
        val teamId: String,
        /** Canonical-frame burst radius (metres) — scales the explosion VFX. */
        val radius: Float,
        /** Battle-stable, human-legible ship id (e.g. `"enemy cruiser 2"`) — the collation key. */
        val shipName: String,
    ) : ImpactEvent

    /**
     * A module crossed into a new capability-loss band (Phase 3 Unit 2, R13): the narration moment
     * behind "turret silenced", "engine knocked out", "reactor gone". Plain data like its siblings —
     * [systemType] + new [state] rather than a live system reference, so a marker can outlive the
     * ship. Phase A emits this for transitions into [DamageState.DISABLED]/[DamageState.DESTROYED];
     * Phase B adds area-burst/cascade/sink-out natures on the same seam.
     */
    data class SystemStateChanged(
        override val position: SceneOffset,
        val teamId: String,
        /** Battle-stable, human-legible ship id (e.g. `"enemy frigate 2"`) — the collation key. */
        val shipName: String,
        val systemType: InternalSystemType,
        val state: DamageState,
        /**
         * Stable per-instance id of the module that changed (U6, R6) — disambiguates which of
         * several same-type modules (e.g. two weapons) this moment belongs to. Defaults blank for
         * fixtures that don't track instances.
         */
        val systemId: String = "",
    ) : ImpactEvent
}

/**
 * A standing order was issued to a squadron (fleet-relative command model) — by the enemy
 * [jez.lastfleetprotocol.prototype.components.game.squadron.RandomAdmiral] or the player. Emitted
 * from [jez.lastfleetprotocol.prototype.components.game.squadron.Squadron.issue], the single funnel
 * every order flows through, so no issuance is missed and none is inferred. `previousOrder` lets a
 * consumer tell a genuine re-task from a same-order refresh.
 */
data class OrderIssued(
    /** Owning admiral side (`Ship.TEAM_PLAYER` / `TEAM_ENEMY`). */
    val teamId: String,
    val squadronId: String,
    val order: StandingOrder,
    val previousOrder: StandingOrder,
    /** Squadron anchor at issue time, or `null` if it has no Active members. */
    val anchor: SceneOffset?,
) : BattleEvent

/**
 * A squadron's engagement (lock-on) [CombatState] changed — `Unengaged` ↔ `Engaged(target, orbit)`.
 * Emitted from the squadron's engage/disengage/issue transitions (again the single state funnel),
 * only on an actual change (idempotent re-locks emit nothing).
 */
data class EngagementChanged(
    val teamId: String,
    val squadronId: String,
    val state: CombatState,
    val previousState: CombatState,
    val anchor: SceneOffset?,
) : BattleEvent

/**
 * A squadron crossed the **taking-fire threshold** — began taking fire ([underFire] = `true`) or
 * broke contact and stopped ([underFire] = `false`). Emitted from the squadron's under-fire funnel
 * ([jez.lastfleetprotocol.prototype.components.game.squadron.Squadron.updateUnderFire]) only on an
 * actual flip, so a squadron under sustained fire emits once (on entry), not every frame.
 *
 * The tactical seam the future AI admiral latches onto to notice a wing coming under fire — e.g. a
 * flank being engaged — and re-task around it. Additive telemetry (R7): the shipped game has no
 * subscriber yet, so emission is a no-op broadcast.
 */
data class UnderFireChanged(
    val teamId: String,
    val squadronId: String,
    /** `true` on entry (began taking fire), `false` on decay (contact broken). */
    val underFire: Boolean,
    /** Squadron anchor at the transition, or `null` if it has no Active members. */
    val anchor: SceneOffset?,
) : BattleEvent

/**
 * A battleplan advanced from one [jez.lastfleetprotocol.prototype.components.gamecore.scenarios.PlanPhase]
 * to the next (Phase 4 — doctrine layer). Emitted from the
 * [jez.lastfleetprotocol.prototype.components.game.squadron.BattleplanAdmiral] at the phase transition
 * (never diffed by an observer), so the recorder and the future CIC callout read the same signal. The
 * "the van has fixed the enemy — commit the hammer" moment. Additive telemetry (R7): no subscriber in
 * the shipped game → a no-op broadcast.
 */
data class PlanPhaseChanged(
    /** Owning admiral side (`Ship.TEAM_PLAYER` / `TEAM_ENEMY`). */
    val teamId: String,
    /** The plan whose phase changed ([Battleplan.id]). */
    val planId: String,
    /** Phase id advanced *from*. */
    val fromPhaseId: String,
    /** Phase id advanced *into*. */
    val toPhaseId: String,
) : BattleEvent

/**
 * A division's **goal state** transitioned — Active → Complete / Infeasible → Fallback (Autonomous
 * Combat Foundation, Unit 7, R4/R7). Emitted from the
 * [jez.lastfleetprotocol.prototype.components.game.squadron.DivisionCommander] at each transition
 * (never diffed by an observer), so the recorder and a future admiral read the same signal — the
 * "this division has finished / can no longer pursue its goal" moment a future admiral would re-task
 * on. State labels are stable strings so this event carries no dependency on the impl state type.
 *
 * Additive telemetry (R7): only opening-orders scenarios have a subscriber-less broadcast, so it is
 * inert to the impact-only event digest and cannot perturb an existing scenario's golden.
 */
data class DivisionGoalChanged(
    /** Owning side (`Ship.TEAM_PLAYER` / `TEAM_ENEMY`). */
    val teamId: String,
    /** The division whose goal state changed ([Division.id]). */
    val divisionId: String,
    /** The division's assigned goal kind ([DivisionGoalKind.name]). */
    val goal: String,
    /** Goal state transitioned *from* (a `DivisionGoalState` label). */
    val fromState: String,
    /** Goal state transitioned *into*. */
    val toState: String,
) : BattleEvent

/**
 * A division made a **structured command decision** — a goal transition and/or a change of structured
 * response (Autonomous Combat Foundation, Unit 11, R5–R7c). This is the richer decision event that
 * supersedes [DivisionGoalChanged] as the single machine-readable source of truth (R7): it carries
 * prior + current goal state, prior + current [StructuredResponse], reason codes, the triggering
 * tactical conditions, and the coarse enemy-observable behaviour. Emitted from the
 * [jez.lastfleetprotocol.prototype.components.game.squadron.DivisionCommander] at each transition
 * (never diffed by an observer).
 *
 * Player-facing cues, the battle log, and the selected-division detail (Unit 13) all **derive** from
 * this event through the [jez.lastfleetprotocol.prototype.components.gamecore.command.TeamRelativeDivisionObserver]
 * contract — never a parallel state read.
 *
 * Additive telemetry (R7): only opening-orders scenarios emit it, and the R7 impact-only digest folds
 * impacts alone, so it is inert to every existing golden.
 */
data class DivisionDecision(
    val payload: DivisionDecisionPayload,
) : BattleEvent

/**
 * A division's **screening response** armed or was recalled (Autonomous Combat Foundation, Unit 10
 * behaviour / Unit 14 Gate 2 integration, R18 / AE10). Emitted from the
 * [jez.lastfleetprotocol.prototype.components.game.squadron.DivisionCommander] the moment a recognised
 * flanking threat re-tasks own squadrons to interpose ([active] = `true`), and again when the threat
 * clears and the screeners re-form ([active] = `false`). It carries the metrics the Gate 2 screening
 * check is scored from:
 *  - the *reaction latency* — this event's tick minus the flanker's arrival tick (from `position`
 *    telemetry) is the "threat-recognition → mediums re-tasked" time, checked against the reaction window;
 *  - the *pressure cost* — [frontPressing] is how many own squadrons are still pressing the front
 *    (the AE10 proxy), which drops by the number of screeners the moment a screen arms;
 *  - the threat + protected-asset anchors, for the interpose geometry.
 *
 * Additive telemetry (R7): only opening-orders scenarios ever construct a `DivisionCommander`, so this
 * is a subscriber-less broadcast on every existing scenario and is not an [ImpactEvent] — inert to the
 * impact-only R7 digest (`PASSIVE_GOLDEN_5EED` unchanged), same-seed replays stay byte-identical.
 */
data class DivisionScreenChanged(
    val teamId: String,
    val divisionId: String,
    /** `true` = a screen just armed (squadrons re-tasked to interpose); `false` = the screen was recalled. */
    val active: Boolean,
    /** Ids of own squadrons re-tasked to hold the interpose station (empty on a best-effort/recognised-only arm). */
    val screenerIds: List<String>,
    /** Own squadrons still pressing the division's front after this transition (the AE10 pressure proxy). */
    val frontPressing: Int,
    /** Anchor of the protected (rear-most) own squadron the screen defends. */
    val assetAnchor: SceneOffset?,
    /** Anchor of the flanking threat being screened against, or `null` on a recall. */
    val threatAnchor: SceneOffset?,
) : BattleEvent

/**
 * Periodic squadron position telemetry, emitted by the sim loop
 * ([jez.lastfleetprotocol.prototype.components.game.managers.GameStateManager]) on a fixed sim-time
 * cadence — the cadence is the loop's, not an observer's, so a recorder never has to poll live actor
 * state. One event per surviving squadron per sample.
 */
data class PositionSample(
    val teamId: String,
    val squadronId: String,
    val position: SceneOffset,
    /** Surviving (Active + Withdrawing) member count at sample time. */
    val memberCount: Int,
) : BattleEvent

/**
 * Periodic **per-ship** kinematic telemetry (Autonomous Combat Foundation U6, schema v6), emitted by
 * the sim loop on the SAME fixed cadence as [PositionSample] (one batch per [POSITION_SAMPLE_INTERVAL]
 * — ~1 s), for every Active ship on both sides. It carries the two geometry primitives the Gate 1
 * behaviour metrics are scored from:
 *
 *  - [headingRad] (the ship's hull facing) — vs the bearing to the dominant threat gives **heavy
 *    threat-facing adherence** (AE3); vs the squadron anchor from [PositionSample] gives **formation
 *    offset**.
 *  - [position] together with the heavy's [headingRad] gives each raider's **rear-arc access** (AE3).
 *
 * [threatFacing] flags whether this ship is *actively* threat-facing this sample (its [BasicAI]
 * latched a [jez.lastfleetprotocol.prototype.components.game.ai.ThreatFacing.FacingIntent]); it lets
 * the metrics separate "the heavy chose to re-orient" from an incidental heading.
 *
 * Read-only sampling of already-computed actor state on the loop's own cadence — like [PositionSample]
 * it consumes no RNG and is not an [ImpactEvent], so it is inert to the R7 impact-only event digest
 * (`PASSIVE_GOLDEN_5EED` unchanged) and same-seed replays stay byte-identical.
 */
data class ShipFacingSample(
    val teamId: String,
    val squadronId: String,
    /** Stable, human-legible ship id (`"<team> <class> <n>"`), the same key impacts/losses use. */
    val shipId: String,
    val shipClass: String,
    val position: SceneOffset,
    /** Hull facing in radians (normalised `body.rotation`). */
    val headingRad: Float,
    /** `true` when the ship's AI is actively holding a threat-facing intent this sample. */
    val threatFacing: Boolean,
) : BattleEvent

/**
 * Pure before/after diff producing the module-state narration events for one damage application
 * (Unit 2, R13) — the system-state analogue of [impactEventFor]. Keeps the transition→event
 * contract unit-testable without driving `Bullet` through a live collision pass; the caller
 * (`Bullet`'s penetrate branch) snapshots [ShipSystems.stateSnapshot] either side of routing and
 * emits the result.
 *
 * Emits only for systems that **worsened into** a narratable band ([DamageState.DISABLED] or
 * [DamageState.DESTROYED]). A mere scratch (→ [DamageState.DAMAGED]) is carried by the icon-strip
 * tint, not the event stream; an unchanged band emits nothing, so repeated chip damage never
 * duplicates a moment. A single hit straight to destroyed emits exactly one (terminal) event.
 */
fun systemStateChangeEvents(
    before: List<SystemStateSnapshot>,
    after: List<SystemStateSnapshot>,
    position: SceneOffset,
    teamId: String,
    shipName: String,
): List<ImpactEvent.SystemStateChanged> {
    if (after.isEmpty()) return emptyList()
    // Pair before/after by stable instance key (U6) — not by type, which would collapse multiple
    // same-type modules (e.g. two weapons) into one entry and mis-diff them.
    val beforeByKey = before.associate { it.key to it.state }
    val events = mutableListOf<ImpactEvent.SystemStateChanged>()
    for (snapshot in after) {
        val prior = beforeByKey[snapshot.key] ?: DamageState.HEALTHY
        val worsened = snapshot.state.ordinal > prior.ordinal
        val narratable = snapshot.state == DamageState.DISABLED || snapshot.state == DamageState.DESTROYED
        if (worsened && narratable) {
            events += ImpactEvent.SystemStateChanged(
                position = position,
                teamId = teamId,
                shipName = shipName,
                systemType = snapshot.type,
                state = snapshot.state,
                systemId = snapshot.id,
            )
        }
    }
    return events
}

/**
 * Map a resolved [ImpactOutcome] to the [ImpactEvent] it should emit, or `null`
 * for [ImpactOutcome.Miss] (no event — the bullet flies on). Pure: keeps the
 * outcome→event contract unit-testable without driving `Bullet` through a live
 * Kubriko collision pass. `Bullet` calls this once at its existing resolution
 * branch; resolution logic is untouched.
 */
fun impactEventFor(
    outcome: ImpactOutcome,
    contactPoint: SceneOffset,
    shooterTeamId: String,
    struckTeamId: String,
): ImpactEvent? = when (outcome) {
    is ImpactOutcome.Miss -> null

    is ImpactOutcome.Ricochet -> ImpactEvent.Ricochet(
        position = contactPoint,
        shooterTeamId = shooterTeamId,
        struckTeamId = struckTeamId,
    )

    // AP no-fuse reads as the old "struck square, didn't get through" deflect moment — even though it
    // now chips + weakens the facing (R5), the marker semantics match.
    is ImpactOutcome.NoFuse -> ImpactEvent.Deflect(
        position = contactPoint,
        shooterTeamId = shooterTeamId,
        struckTeamId = struckTeamId,
    )

    // Both the through-and-through (Overpenetrate) and the terminal area-burst (Burst) read as a
    // penetration marker; the magnitude distinguishes a light tick from a deep hit.
    is ImpactOutcome.Overpenetrate -> ImpactEvent.Penetrate(
        position = contactPoint,
        shooterTeamId = shooterTeamId,
        struckTeamId = struckTeamId,
        damage = outcome.damage,
    )

    is ImpactOutcome.Burst -> ImpactEvent.Penetrate(
        position = contactPoint,
        shooterTeamId = shooterTeamId,
        struckTeamId = struckTeamId,
        damage = outcome.payload,
    )
}

/**
 * Single emission point for [ImpactEvent]s (U5). A plain callback list — the
 * simplest mechanism that satisfies the scene-lifecycle contract; a flow would
 * add buffering/dispatch semantics nothing here needs. Multiple subscribers are
 * supported (radar markers now, sound framework in U7).
 *
 * **Subscription lifecycle is scene-scoped:**
 *  - Subscribers attach when their actor/manager is added ([RadarOverlay]'s
 *    `onAdded`) and detach on removal (`onRemoved`).
 *  - `GameStateManager.clearScene` calls [reset] as a backstop, so a
 *    result → restart cycle can never accumulate stale subscribers even if a
 *    consumer's `onRemoved` misses.
 *
 * **Emission never throws into combat code:** each subscriber is dispatched
 * inside its own try/catch — a bad consumer logs and is skipped, the sim and the
 * remaining subscribers are unaffected (System-Wide Impact: error propagation).
 *
 * Single-threaded by design, like the Kubriko update loop that drives it.
 */
object BattleEvents {

    // Two lists so the long-standing impact-only consumers (radar overlay, combat log, the U2
    // digest) keep their exact `(ImpactEvent) -> Unit` API and see only combat moments, while the
    // recorder (and any future all-events UI) subscribes once via [subscribeAll] and receives the
    // whole [BattleEvent] stream. An impact fans out to both.
    private val impactSubscribers = mutableListOf<(ImpactEvent) -> Unit>()
    private val battleSubscribers = mutableListOf<(BattleEvent) -> Unit>()

    /** Number of attached subscribers (both families). Exposed for lifecycle tests / diagnostics. */
    val subscriberCount: Int get() = impactSubscribers.size + battleSubscribers.size

    /** Subscribe to combat moments only ([ImpactEvent]). Back-compat surface for radar / sound / digest. */
    fun subscribe(subscriber: (ImpactEvent) -> Unit) {
        impactSubscribers += subscriber
    }

    fun unsubscribe(subscriber: (ImpactEvent) -> Unit) {
        impactSubscribers -= subscriber
    }

    /** Subscribe to the whole [BattleEvent] stream (impacts + tactical events). */
    fun subscribeAll(subscriber: (BattleEvent) -> Unit) {
        battleSubscribers += subscriber
    }

    fun unsubscribeAll(subscriber: (BattleEvent) -> Unit) {
        battleSubscribers -= subscriber
    }

    /**
     * Detach everything. Called from `GameStateManager.clearScene` (scene scope). Also clears the
     * [ShotLifecycle] in-flight registry (Unit 2) so a battle always begins with `shotId == 0` — the
     * registry rides the same scene lifecycle as the bus it emits on.
     */
    fun reset() {
        impactSubscribers.clear()
        battleSubscribers.clear()
        ShotLifecycle.reset()
    }

    /** Dispatch a combat moment: reaches impact-only subscribers *and* all-events subscribers. */
    fun emit(event: ImpactEvent) {
        dispatchImpact(event)
        dispatchBattle(event)
    }

    /**
     * Dispatch any [event]. A tactical event reaches all-events subscribers only; an [ImpactEvent]
     * arriving through this overload is still fanned out to impact-only subscribers too.
     */
    fun emit(event: BattleEvent) {
        if (event is ImpactEvent) dispatchImpact(event)
        dispatchBattle(event)
    }

    // Iterate a snapshot so a subscriber that detaches (or attaches) during dispatch cannot corrupt
    // the iteration. Emission never throws into combat code — a bad consumer logs and is skipped.
    private fun dispatchImpact(event: ImpactEvent) {
        for (subscriber in impactSubscribers.toList()) {
            try {
                subscriber(event)
            } catch (t: Throwable) {
                println("[combat] BattleEvents subscriber threw on $event: $t")
            }
        }
    }

    private fun dispatchBattle(event: BattleEvent) {
        for (subscriber in battleSubscribers.toList()) {
            try {
                subscriber(event)
            } catch (t: Throwable) {
                println("[combat] BattleEvents subscriber threw on $event: $t")
            }
        }
    }
}
