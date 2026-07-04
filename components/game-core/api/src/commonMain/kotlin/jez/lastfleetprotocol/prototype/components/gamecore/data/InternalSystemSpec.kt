package jez.lastfleetprotocol.prototype.components.gamecore.data

import com.pandulapeter.kubriko.types.SceneOffset

/**
 * Static configuration for an internal system.
 * The disable threshold is always 2/3 of maxHp.
 * No restart delay in this slice — disabled systems stay disabled.
 *
 * [id] is a battle-stable, per-instance identifier (Phase 3 / U6, R6). Since `ShipSystems` is now
 * keyed by instance rather than by [type] — so weapons and any multi-instance auxiliary are
 * representable as distinct damageable modules — every spec carries a unique id (the converter
 * assigns the originating slot-assignment / placed-keel id). A blank id is the test-fixture default
 * and resolves to [type]`.name` downstream (see `InternalSystem.id`), which keeps the old
 * one-per-type fixtures unique without forcing every construction site to invent an id.
 */
data class InternalSystemSpec(
    val type: InternalSystemType,
    val maxHp: Float,
    val density: Float,
    val mass: Float,
    val slotId: String? = null,
    val parentPlacedItemId: String? = null,
    val bounds: List<SceneOffset> = emptyList(),
    val id: String = "",
    /**
     * Damage-control servicing order (Phase 3 / U8, R10): a saturable repair team picks the
     * highest-priority system that still [needsRepair][jez.lastfleetprotocol.prototype.components.game.systems.InternalSystem]
     * first, so loss-critical systems (reactor, bridge, engine) claw back ahead of peripherals.
     * Higher value = serviced sooner; ties break on most-hurt-then-stable-id. Default `0` (lowest)
     * keeps un-authored fixtures and peripherals at the back of the queue. Authored per module in
     * the fleet JSON; real values are tuned in U11.
     */
    val repairPriority: Int = 0,
    /**
     * Optional volatile-destruction payload (Phase 3 / U9, R8). Non-null ⇒ this module cooks off when
     * destroyed: after a short fuse, an area burst of [VolatileDestruction.strength] over
     * [VolatileDestruction.radius] fires from the module's location (see `Ship.serviceVolatileFuses`).
     * The burst can chain into neighbouring modules — an ammunition cook-off / reactor cascade — and
     * push a ship past its loss threshold. Default `null` = inert (the fixture / peripheral default).
     */
    val volatile: VolatileDestruction? = null,
) {
    val disableThreshold: Float get() = maxHp * (2f / 3f)
}

/**
 * The cook-off payload of a [InternalSystemSpec.volatile] module (Phase 3 / U9, R8): when the module
 * is destroyed, an [jez.lastfleetprotocol.prototype.components.game.combat.AreaBurst] of [strength]
 * over [radius] (canonical-frame metres) fires from the module after a short presentation fuse. A
 * cascade is emergent — the burst can destroy neighbouring volatile modules, each lighting its own
 * fuse. Magnitudes are authored per module in the fleet JSON; real values are tuned in U11.
 *
 * @property radius burst radius in canonical-frame metres. Must be > 0 to reach any neighbour.
 * @property strength damage payload deposited into each overlapped module (an internal blast, so it
 *   is applied with a high effective armour-piercing — density does not shield an interior module).
 */
data class VolatileDestruction(
    val radius: Float,
    val strength: Float,
)

/**
 * Runtime taxonomy of a meaningful internal system (Phase 3 / U6, R6). [type] is a non-unique
 * *classifier* now, not a map key — a ship may carry several systems of the same type (e.g. two
 * [WEAPON]s, dual [MAIN_ENGINE]s), each an independently damageable, individually iconned module.
 *
 * Kept to *meaningful modules only* (no filler): the four core systems plus [WEAPON] for turrets.
 * The v1 roster is finalised against the validation fleet in U11 — fire-control / auxiliary types
 * land there if and when the fleet actually fields them, rather than as speculative dead values.
 */
enum class InternalSystemType {
    REACTOR,
    MAIN_ENGINE,
    BRIDGE,
    KEEL,

    /** A turret/weapon mount as a damageable module — destroying it silences its turret (U6). */
    WEAPON,
}
