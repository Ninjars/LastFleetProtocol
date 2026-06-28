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
    /**
     * The ship's systems, instance-keyed (Phase 3 / U6, R6). Stored as an ordered list — [type] is
     * now a non-unique *classifier*, not a key, so weapons and multi-instance auxiliaries are each
     * a distinct damageable module. Insertion order (= spec order) is preserved so [stateSnapshot]
     * and any iteration are deterministic.
     */
    private val systems: List<InternalSystem> = specs.map { InternalSystem(it) }

    /** Fast lookup by stable instance id (e.g. a turret → its weapon module). */
    private val systemsById: Map<String, InternalSystem> = systems.associateBy { it.id }

    /** Every system, in spec order. Read by the icon strip, the event diff, and (U7) area-burst. */
    val allSystems: List<InternalSystem> get() = systems

    /** The system with this stable [InternalSystem.id], or `null` if none (e.g. an unlinked turret). */
    fun systemById(id: String): InternalSystem? = systemsById[id]

    /** Every system of [type] (possibly several, possibly none). */
    fun systemsOfType(type: InternalSystemType): List<InternalSystem> =
        systems.filter { it.type == type }

    /**
     * The first system of [type]. Preserves the legacy throw-on-miss contract (was `Map.getValue`)
     * for the single-instance core systems and the tests that read them; multi-instance callers
     * should use [systemsOfType] / [systemById].
     */
    fun getSystem(type: InternalSystemType): InternalSystem =
        systemsOfType(type).firstOrNull()
            ?: throw NoSuchElementException("No internal system of type $type")

    /**
     * Apply damage to the first system of [systemType] (the legacy arc-routing entry point; U7's
     * area-burst targets instances spatially instead).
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
        val system = systemsOfType(systemType).firstOrNull() ?: return 0f
        return applyDamageTo(system, damage, armourPiercing)
    }

    /**
     * Apply [damage] to a specific [system] instance with the same density-vs-[armourPiercing]
     * absorption as [applyDamage] (U7 area-burst entry point — the burst overlaps module bounds and
     * damages each struck instance directly). [system] must belong to this `ShipSystems`.
     */
    fun applyDamageTo(system: InternalSystem, damage: Float, armourPiercing: Float): Float {
        if (damage <= 0f || armourPiercing <= 0f) return 0f
        val effectiveDamage = if (system.spec.density >= armourPiercing) {
            damage
        } else {
            damage * (system.spec.density / armourPiercing)
        }
        return system.takeDamage(effectiveDamage)
    }

    /**
     * Service the damage-control queue for one tick (Phase 3 / U8, R10) — the saturable repair dial.
     *
     * At most [teams] systems are repaired concurrently, each by [repairPerTeam] HP. Candidates are
     * the systems that still [needsRepair][InternalSystem.needsRepair] (damaged or disabled, never
     * destroyed — destruction is the DC-proof kill ratchet, KTD7), ordered loss-critical-first by
     * [InternalSystem.repairPriority] (descending), then most-hurt-first (lowest HP), then by stable
     * [InternalSystem.id] so the choice is deterministic. The caller runs this **before** loss
     * evaluation so a same-tick claw-back of a disabled critical isn't pre-empted.
     *
     * Closed-form, zero allocation beyond the transient candidate list; a no-op (returns 0) when
     * there is no capacity, no repair rate, or nothing to repair.
     *
     * @return the number of systems serviced this tick.
     */
    fun serviceDamageControl(teams: Int, repairPerTeam: Float): Int {
        if (teams <= 0 || repairPerTeam <= 0f) return 0
        val queue = systems
            .filter { it.needsRepair }
            .sortedWith(
                compareByDescending<InternalSystem> { it.repairPriority }
                    .thenBy { it.currentHp }
                    .thenBy { it.id }
            )
        if (queue.isEmpty()) return 0
        val serviced = if (queue.size > teams) queue.subList(0, teams) else queue
        for (system in serviced) system.repair(repairPerTeam)
        return serviced.size
    }

    /**
     * A stable, value-typed snapshot of every system's [DamageState] for narration — the icon
     * strip (Unit 3) and the combat-event seam (Unit 2) read from this rather than from live
     * [InternalSystem] references (R7, Unit 1). Carries each system's stable [InternalSystem.id]
     * (U6) so multiple modules of the same type stay individually addressable.
     */
    fun stateSnapshot(): List<SystemStateSnapshot> =
        systems.map { SystemStateSnapshot(it.type, it.damageState, it.id, it.hpFraction) }

    /** True if any reactor-type instance is destroyed (single reactor today; faithful under U6). */
    fun isReactorDestroyed(): Boolean =
        systemsOfType(InternalSystemType.REACTOR).any { it.isDestroyed }

    /**
     * True once the Keel's HP reaches zero. Slice B: triggers the transition into
     * [ShipLifecycle.LiftFailed] on the owning [Ship].
     *
     * Null-safe by construction — a ShipSystems built without a KEEL spec (test fixtures predating
     * Slice B, any helper bypassing the converter gate) reports `false` rather than crashing
     * [Ship.updateLifecycle] on its first frame.
     */
    fun isKeelDestroyed(): Boolean =
        systemsOfType(InternalSystemType.KEEL).any { it.isDestroyed }

    /**
     * Power is available only while a reactor is neither disabled nor destroyed. Null-safe: a
     * reactor-less fixture reads unpowered rather than throwing (was `getValue`).
     */
    fun isPowered(): Boolean =
        systemsOfType(InternalSystemType.REACTOR).any { it.isFunctional }

    /** Movement requires power and a functional main engine. */
    fun canMove(): Boolean =
        isPowered() && systemsOfType(InternalSystemType.MAIN_ENGINE).any { it.isFunctional }

    /** Fire control requires power and a functional bridge. */
    fun hasFireControl(): Boolean =
        isPowered() && systemsOfType(InternalSystemType.BRIDGE).any { it.isFunctional }

    /** Receiving orders requires power and a functional bridge. */
    fun canReceiveOrders(): Boolean =
        isPowered() && systemsOfType(InternalSystemType.BRIDGE).any { it.isFunctional }

    /**
     * True once any internal system has lost HP. Radar View Phase 1 / U5 (R11):
     * the radar decorates an Active-but-hurt ship's icon with the `statusDamaged`
     * token; an undamaged ship draws clean.
     */
    fun hasTakenDamage(): Boolean =
        systems.any { it.currentHp < it.spec.maxHp }

    /**
     * Aggregate health as a fraction in `[0, 1]`: total current HP across all systems over total
     * max HP. 1.0 = pristine, 0.0 = every system gone. Returns 1.0 for a system-less fixture so a
     * test ship without internals never reads as damaged.
     */
    fun healthFraction(): Float {
        var current = 0f
        var max = 0f
        for (s in systems) {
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
