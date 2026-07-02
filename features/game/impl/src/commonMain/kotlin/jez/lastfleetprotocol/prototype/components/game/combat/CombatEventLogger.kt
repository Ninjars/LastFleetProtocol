package jez.lastfleetprotocol.prototype.components.game.combat

import com.pandulapeter.kubriko.Kubriko
import com.pandulapeter.kubriko.actor.Actor
import jez.lastfleetprotocol.prototype.components.game.systems.DamageState

/**
 * A debug instrument that narrates the battle to a text [sink] (Phase 3 Unit 2, R13).
 *
 * Scene-scoped like [jez.lastfleetprotocol.prototype.components.game.audio.BattleSoundPlayer]: it
 * subscribes to [BattleEvents] in [onAdded] and unsubscribes in [onRemoved], with
 * [BattleEvents.reset] (`GameStateManager.clearScene`) as the backstop, using a single stable
 * subscriber reference (the `RadarOverlay` idiom; no per-frame lambdas). [attach]/[detach] expose
 * the same subscription for unit tests without a live Kubriko. The default sink is [println];
 * tests inject a capturing sink.
 *
 * The logger narrates the **story** moments — modules disabled/destroyed and ship losses — and
 * deliberately ignores the hit-by-hit projectile outcomes (ricochet/deflect/penetrate), which the
 * radar markers already surface. It is the seam later audio/FX consumers hang off (U7+).
 */
class CombatEventLogger(
    private val sink: (String) -> Unit = ::println,
) : Actor {
    private val subscriber: (ImpactEvent) -> Unit = { event ->
        formatCombatLogLine(event)?.let(sink)
    }

    fun attach() = BattleEvents.subscribe(subscriber)

    fun detach() = BattleEvents.unsubscribe(subscriber)

    override fun onAdded(kubriko: Kubriko) = attach()

    override fun onRemoved() = detach()
}

/**
 * Render one [ImpactEvent] as a console narration line, or `null` for events the story log ignores
 * (the projectile-outcome markers). Pure + exhaustive over the sealed hierarchy so a new event
 * nature can't silently slip past the logger.
 */
fun formatCombatLogLine(event: ImpactEvent): String? = when (event) {
    is ImpactEvent.SystemStateChanged -> {
        val verb = when (event.state) {
            DamageState.DESTROYED -> "DESTROYED"
            DamageState.DISABLED -> "DISABLED"
            // Narration-only events arrive pre-filtered (disabled/destroyed); render defensively.
            DamageState.DAMAGED -> "DAMAGED"
            DamageState.HEALTHY -> "RESTORED"
        }
        // Ship name leads so a reader (or grep) can collate every line for one ship.
        "[combat] ${event.shipName} — ${event.systemType} $verb"
    }

    is ImpactEvent.ShipLost ->
        "[combat] ${event.shipName} — SHIP LOST (${event.cause})"

    // Volatile cook-off (U9, R8) — a story beat worth narrating alongside module losses.
    is ImpactEvent.VolatileDetonation ->
        "[combat] ${event.shipName} — VOLATILE DETONATION"

    // Per-hit projectile outcomes are radar-marker concerns, not story narration.
    is ImpactEvent.Ricochet,
    is ImpactEvent.Deflect,
    is ImpactEvent.Penetrate,
    -> null
}
