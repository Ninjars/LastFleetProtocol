package jez.lastfleetprotocol.prototype.components.game.combat

import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.actors.DestructionCause
import jez.lastfleetprotocol.prototype.components.game.systems.DamageState
import jez.lastfleetprotocol.prototype.components.game.systems.SystemStateSnapshot
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemType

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
sealed interface ImpactEvent {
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

    private val subscribers = mutableListOf<(ImpactEvent) -> Unit>()

    /** Number of attached subscribers. Exposed for lifecycle tests / diagnostics. */
    val subscriberCount: Int get() = subscribers.size

    fun subscribe(subscriber: (ImpactEvent) -> Unit) {
        subscribers += subscriber
    }

    fun unsubscribe(subscriber: (ImpactEvent) -> Unit) {
        subscribers -= subscriber
    }

    /** Detach everything. Called from `GameStateManager.clearScene` (scene scope). */
    fun reset() {
        subscribers.clear()
    }

    /**
     * Dispatch [event] to every subscriber. Iterates a snapshot so a subscriber
     * that detaches (or attaches) during dispatch cannot corrupt the iteration.
     */
    fun emit(event: ImpactEvent) {
        for (subscriber in subscribers.toList()) {
            try {
                subscriber(event)
            } catch (t: Throwable) {
                // Presentation failures must never crash the sim — log and move on.
                println("[combat] BattleEvents subscriber threw on $event: $t")
            }
        }
    }
}
