package jez.lastfleetprotocol.prototype.components.game.systems

import jez.lastfleetprotocol.prototype.components.game.managers.Phase2AblationConfig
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
        // U14 (R20): harness-only damage-scale diagnostic. Baseline 1.0f is an exact identity
        // (`x * 1.0f == x`), so a default/off run is byte-identical; only a sim-runner sweep that
        // wrote a non-default scale ever deviates. Guarded so a `<= 0f` fat-finger stays lethal.
        val scale = Phase2AblationConfig.DAMAGE_SCALE
        val scaledDamage = if (scale > 0f && scale != 1.0f) effectiveDamage * scale else effectiveDamage
        return system.takeDamage(scaledDamage)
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
     * Count of **hard-critical** instances (reactor / main-engine / keel — [HARD_CRITICAL_TYPES])
     * that are destroyed (Phase 3 / U9, R9). Destroying any one is a permanent kill: these are the
     * systems whose loss is unrecoverable and catastrophic (power, propulsion, structure). The
     * bridge is deliberately NOT here — losing it strands a ship in `Withdrawing` (uncommandable),
     * it does not blow the hull up. Drives the two-texture loss evaluation in `Ship.updateLifecycle`.
     */
    fun destroyedHardCriticalCount(): Int =
        systems.count { it.type in HARD_CRITICAL_TYPES && it.isDestroyed }

    /**
     * Count of hard-critical instances ([HARD_CRITICAL_TYPES]) that are **disabled but not
     * destroyed** — i.e. still recoverable by damage control (Phase 3 / U9, R9). When this exceeds
     * the ship's DC hold capacity the ship can no longer sustain itself and withdraws; DC clawing one
     * back can bring it back within capacity (recovery). Destroyed criticals are excluded (they are
     * the permanent-kill texture, counted by [destroyedHardCriticalCount]).
     */
    fun disabledHardCriticalCount(): Int =
        systems.count { it.type in HARD_CRITICAL_TYPES && it.isDisabled && !it.isDestroyed }

    /**
     * True when the ship has a bridge and **no** bridge is functional (Phase 3 / U9, R9) — every
     * bridge instance is disabled or destroyed. An uncommandable ship withdraws from the battle. A
     * *disabled* bridge is recoverable (DC can claw it back → the ship returns to `Active`); a
     * *destroyed* bridge is DC-proof, so the ship stays in `Withdrawing` and exits on the timer unless
     * it is finished off first. A bridge-less fixture reports `false` (it can't lose what it lacks).
     */
    fun isBridgeOffline(): Boolean {
        val bridges = systemsOfType(InternalSystemType.BRIDGE)
        return bridges.isNotEmpty() && bridges.none { it.isFunctional }
    }

    /**
     * True once the Keel's HP reaches zero. Slice B: fed into the two-texture loss evaluation on the
     * owning [Ship] — keel destruction is a permanent kill ([HARD_CRITICAL_TYPES]).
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
     * The ship's **nominal (class) durability** — total *max* HP across all internal systems (U12,
     * R13). Class-observable (a function of the ship's authored spec/facet layout, not its live
     * damage), so the fire-reservation finishing-margin may read it without touching the privileged
     * current-damage state. `0f` for a system-less fixture (no durability model ⇒ never "handled").
     */
    fun nominalDurability(): Float {
        var max = 0f
        for (s in systems) max += s.spec.maxHp
        return max
    }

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

        /**
         * The hard-critical system types (Phase 3 / U9, R9): destroying any one is a permanent kill,
         * and enough of them disabled beyond DC capacity trips a withdrawal. Reactor (power),
         * main-engine (propulsion), keel (structure) — the systems a ship cannot fight or survive
         * without. The bridge is excluded on purpose (its loss withdraws, not kills — see
         * [isBridgeOffline]).
         */
        val HARD_CRITICAL_TYPES = setOf(
            InternalSystemType.REACTOR,
            InternalSystemType.MAIN_ENGINE,
            InternalSystemType.KEEL,
        )
    }
}
