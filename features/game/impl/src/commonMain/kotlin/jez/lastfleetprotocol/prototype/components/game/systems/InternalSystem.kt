package jez.lastfleetprotocol.prototype.components.game.systems

import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemSpec
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemType
import jez.lastfleetprotocol.prototype.components.gamecore.data.VolatileDestruction

/**
 * Runtime state for a single internal system.
 *
 * Exposes read-only public state and a single mutation function [takeDamage].
 * Disabled state is triggered when cumulative damage >= disableThreshold (2/3 of maxHp),
 * i.e. when [currentHp] <= maxHp - disableThreshold. No recovery is possible.
 */
class InternalSystem(
    val spec: InternalSystemSpec,
) {
    val type: InternalSystemType get() = spec.type

    /**
     * Stable, non-blank per-instance identifier (Phase 3 / U6, R6) — the key `ShipSystems` stores
     * this system under and the link a turret follows back to its weapon module. Falls back to
     * [type]`.name` when the spec omits an id (the one-per-type test-fixture default), which keeps
     * those fixtures unique without an explicit id at every construction site.
     */
    val id: String get() = spec.id.ifBlank { spec.type.name }

    var currentHp: Float = spec.maxHp
        private set

    val isDestroyed: Boolean get() = currentHp <= 0f

    val isDisabled: Boolean get() = currentHp <= spec.maxHp - spec.disableThreshold

    /** Online and contributing — neither disabled nor destroyed. The capability-query predicate. */
    val isFunctional: Boolean get() = !isDisabled && !isDestroyed

    /**
     * Current HP as a fraction in `[0, 1]` of [InternalSystemSpec.maxHp]. Surfaced on the narration
     * snapshot so the radar can render damage-control repair progress (U8) — the value rises as DC
     * claws HP back and reaches 1.0 exactly when the module returns to healthy. A spec with no max
     * HP reads full (never "damaged").
     */
    val hpFraction: Float
        get() = if (spec.maxHp > 0f) (currentHp / spec.maxHp).coerceIn(0f, 1f) else 1f

    /** Damage-control servicing order (R10, U8) — read straight off the spec. */
    val repairPriority: Int get() = spec.repairPriority

    /** The module's volatile cook-off payload (R8, U9), or `null` if inert. */
    val volatile: VolatileDestruction? get() = spec.volatile

    /**
     * Whether this module's volatile cook-off has already fired (R8, U9). The persistent latch that
     * stops a destroyed volatile module from re-detonating on a later frame / a later burst — a
     * destroyed module stays destroyed and cooks off exactly once. Set by `Ship.serviceVolatileFuses`
     * when the fuse expires (or on the ship's own destruction). A no-op for inert modules.
     */
    var hasFiredVolatileBurst: Boolean = false
        private set

    /** Latch this module's volatile burst as fired so it never cooks off twice (R8, U9). */
    fun markVolatileFired() {
        hasFiredVolatileBurst = true
    }

    /**
     * Has lost HP but is still recoverable — damaged or disabled, not destroyed. The damage-control
     * queue (U8) services only systems for which this holds; a destroyed system is DC-proof.
     */
    val needsRepair: Boolean get() = !isDestroyed && currentHp < spec.maxHp

    /**
     * The module's condition as a narratable [DamageState] (R7, Unit 1), derived from HP.
     *
     * Severity order is checked destroyed-first because [isDestroyed] also satisfies
     * [isDisabled]; `DAMAGED` is any HP loss that has not yet reached the disable threshold.
     */
    val damageState: DamageState
        get() = when {
            isDestroyed -> DamageState.DESTROYED
            isDisabled -> DamageState.DISABLED
            currentHp < spec.maxHp -> DamageState.DAMAGED
            else -> DamageState.HEALTHY
        }

    /**
     * Apply [amount] points of damage to this system.
     * Returns the amount of damage actually absorbed (clamped so HP does not go below 0).
     * Damage to an already-destroyed system is ignored (returns 0).
     */
    fun takeDamage(amount: Float): Float {
        if (isDestroyed || amount <= 0f) return 0f

        val absorbed = amount.coerceAtMost(currentHp)
        currentHp -= absorbed
        return absorbed
    }

    /**
     * Restore up to [amount] HP via damage control (R10, U8), clamped so HP never exceeds
     * [InternalSystemSpec.maxHp]. A destroyed system is DC-proof — repair on it is a no-op and the
     * kill stays permanent (KTD7). Re-enabling is implicit: [isDisabled] is computed from HP, so a
     * disabled system that climbs back above the threshold reports functional again. There is no
     * hidden max-HP erosion — the dial is purely the rate at which this is called.
     *
     * @return the amount of HP actually restored.
     */
    fun repair(amount: Float): Float {
        if (isDestroyed || amount <= 0f) return 0f

        val restored = amount.coerceAtMost(spec.maxHp - currentHp)
        currentHp += restored
        return restored
    }
}
