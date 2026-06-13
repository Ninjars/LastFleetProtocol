package jez.lastfleetprotocol.prototype.components.game.combat

import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.actors.DestructionCause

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
    ) : ImpactEvent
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

    is ImpactOutcome.Deflect -> ImpactEvent.Deflect(
        position = contactPoint,
        shooterTeamId = shooterTeamId,
        struckTeamId = struckTeamId,
    )

    is ImpactOutcome.Penetrate -> ImpactEvent.Penetrate(
        position = contactPoint,
        shooterTeamId = shooterTeamId,
        struckTeamId = struckTeamId,
        damage = outcome.damage,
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
