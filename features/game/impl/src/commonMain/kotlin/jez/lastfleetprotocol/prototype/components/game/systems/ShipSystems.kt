package jez.lastfleetprotocol.prototype.components.game.systems

import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemSpec
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemType

/**
 * Holds the flat list of a ship's internal systems and orchestrates
 * damage application and capability queries.
 *
 * The system itself does not know about the ship — it only manages
 * internal system state and exposes query functions.
 */
class ShipSystems(
    specs: List<InternalSystemSpec>,
) {
    private val systems: Map<InternalSystemType, InternalSystem> =
        specs.associate { it.type to InternalSystem(it) }

    fun getSystem(type: InternalSystemType): InternalSystem =
        systems.getValue(type)

    /**
     * Apply damage to a specific system type.
     *
     * Damage absorption: if the system's density >= [armourPiercing], the system
     * absorbs all the damage. Otherwise the system absorbs
     * `damage * (density / armourPiercing)` and the remainder passes through.
     *
     * @return the amount of damage absorbed by the system.
     */
    fun applyDamage(
        systemType: InternalSystemType,
        damage: Float,
        armourPiercing: Float,
    ): Float {
        val system = systems[systemType] ?: return 0f
        if (damage <= 0f || armourPiercing <= 0f) return 0f

        val effectiveDamage = if (system.spec.density >= armourPiercing) {
            damage
        } else {
            damage * (system.spec.density / armourPiercing)
        }

        return system.takeDamage(effectiveDamage)
    }

    /**
     * A stable, value-typed snapshot of every system's [DamageState] for narration — the icon
     * strip (Unit 3) and the combat-event seam (Unit 2) read from this rather than from live
     * [InternalSystem] references (R7, Unit 1).
     */
    fun stateSnapshot(): List<SystemStateSnapshot> =
        systems.values.map { SystemStateSnapshot(it.type, it.damageState) }

    fun isReactorDestroyed(): Boolean =
        getSystem(InternalSystemType.REACTOR).isDestroyed

    /**
     * True once the Keel's HP reaches zero. Slice B: triggers the transition into
     * [ShipLifecycle.LiftFailed] on the owning [Ship].
     *
     * Uses null-safe lookup rather than [getSystem] — a ShipSystems constructed
     * without a KEEL spec (test fixtures predating Slice B, any helper that
     * bypasses the converter gate) returns `false` here rather than crashing
     * [Ship.updateLifecycle] on its first frame.
     */
    fun isKeelDestroyed(): Boolean =
        systems[InternalSystemType.KEEL]?.isDestroyed ?: false

    /**
     * Power is available only if the reactor is neither disabled nor destroyed.
     */
    fun isPowered(): Boolean {
        val reactor = getSystem(InternalSystemType.REACTOR)
        return !reactor.isDisabled && !reactor.isDestroyed
    }

    /**
     * Movement requires power and the main engine to be functional.
     */
    fun canMove(): Boolean {
        if (!isPowered()) return false
        val engine = getSystem(InternalSystemType.MAIN_ENGINE)
        return !engine.isDisabled && !engine.isDestroyed
    }

    /**
     * Fire control requires power and the bridge to be functional.
     */
    fun hasFireControl(): Boolean {
        if (!isPowered()) return false
        val bridge = getSystem(InternalSystemType.BRIDGE)
        return !bridge.isDisabled && !bridge.isDestroyed
    }

    /**
     * Receiving orders requires power and the bridge to be functional.
     */
    fun canReceiveOrders(): Boolean {
        if (!isPowered()) return false
        val bridge = getSystem(InternalSystemType.BRIDGE)
        return !bridge.isDisabled && !bridge.isDestroyed
    }

    /**
     * True once any internal system has lost HP. Radar View Phase 1 / U5 (R11):
     * the radar decorates an Active-but-hurt ship's icon with the `statusDamaged`
     * token; an undamaged ship draws clean.
     */
    fun hasTakenDamage(): Boolean =
        systems.values.any { it.currentHp < it.spec.maxHp }

    /**
     * Aggregate health as a fraction in `[0, 1]`: total current HP across all systems over total
     * max HP. 1.0 = pristine, 0.0 = every system gone. Returns 1.0 for a system-less fixture so a
     * test ship without internals never reads as damaged.
     */
    fun healthFraction(): Float {
        var current = 0f
        var max = 0f
        for (s in systems.values) {
            current += s.currentHp
            max += s.spec.maxHp
        }
        return if (max <= 0f) 1f else (current / max).coerceIn(0f, 1f)
    }

    /**
     * Whether the ship counts as **damaged** for the self-preservation drift heuristic (Unit 5,
     * R11): aggregate [healthFraction] at or below [DAMAGED_HEALTH_FRACTION]. A threshold (not "any
     * scratch", which [hasTakenDamage] already covers for the radar-icon tint) so a ship only slips
     * toward cover once it is meaningfully hurt — avoids the whole cluster drifting on first contact.
     */
    fun isDamaged(): Boolean = healthFraction() <= DAMAGED_HEALTH_FRACTION

    companion object {
        /**
         * Health-fraction at or below which a ship triggers self-preservation drift (R11).
         * **Placeholder — tunable** against playtest feel during execution.
         */
        const val DAMAGED_HEALTH_FRACTION = 0.6f
    }
}
