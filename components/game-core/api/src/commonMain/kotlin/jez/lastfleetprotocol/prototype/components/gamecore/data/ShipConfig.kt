package jez.lastfleetprotocol.prototype.components.gamecore.data

/**
 * Complete configuration template for a ship.
 * All game-affecting values are defined here, not in actor constructors.
 */
data class ShipConfig(
    val hulls: List<HullDefinition>,
    val combatStats: CombatStats,
    val movementConfig: MovementConfig,
    val internalSystems: List<InternalSystemSpec>,
    val turretConfigs: List<TurretConfig>,
    /**
     * Hull class taxonomy (fighter/frigate/cruiser/…) sourced from the keel's
     * `KeelAttributes.shipClass`. Used by the radar plot (Radar View Phase 1 / U3)
     * to dispatch class icons. Defaults to empty so existing positional
     * constructions stay valid; blank/unknown values fall back to a generic icon.
     */
    val shipClass: String = "",
    /**
     * Spinal-Weapons U4 (R4, C4): the ship's authored combat-manoeuvring behaviour. `"line"`
     * (default) is the existing orbit/chase line ship; `"attack_run"` is a light spinal craft that
     * fights in a REPOSITION→RUN→BREAK loop. Sourced from the keel's `KeelAttributes.combatBehaviour`;
     * the runtime maps it via [CombatBehaviour]. Behaviour is authored data, never class-sniffed (C4).
     */
    val combatBehaviour: String = CombatBehaviour.LINE,
    /**
     * Spinal-Weapons U5 (R5): the ship's authored **default engagement posture** — its
     * ammunition-doctrine self-knowledge (`docs/ship.md`: HE screens stand off, AP hunters close
     * for penetration margin). `"standoff"` (default) is the historical Orbit + Effective line;
     * `"close"` is Chase + Close. Sourced from the keel's `KeelAttributes.combatPosture`; consumed
     * only when no admiral posture is in force (the bottom of the precedence chain
     * *manual order > plan directive > authored default*). Behaviour is authored data, never
     * class-sniffed (C4). The runtime maps the string via [CombatPosture].
     */
    val combatPosture: String = CombatPosture.STANDOFF,
) {
    /**
     * Total mass derived from all hulls, armour contributions, and internal systems.
     */
    val totalMass: Float
        get() {
            val hullMass = hulls.sumOf { hull ->
                (hull.mass + hull.armour.density * hull.mass * 0.1f).toDouble()
            }.toFloat()
            return hullMass + internalSystems.sumOf { it.mass.toDouble() }.toFloat()
        }
}

/** Canonical [ShipConfig.combatBehaviour] values. Plain constants so authored JSON stays terse. */
object CombatBehaviour {
    const val LINE = "line"
    const val ATTACK_RUN = "attack_run"
}

/**
 * Canonical [ShipConfig.combatPosture] values (Spinal-Weapons U5, R5). Plain constants so authored
 * JSON stays terse; the runtime (`ShipSpec.fromConfig`) maps each to an `EngagementPosture`.
 * [STANDOFF] = Orbit + Effective (HE/screen doctrine, and the historical default); [CLOSE] =
 * Chase + Close (AP-hunter doctrine — close for penetration margin). Extensible to further named
 * doctrines later; an unknown string maps to [STANDOFF] (safe default).
 */
object CombatPosture {
    const val STANDOFF = "standoff"
    const val CLOSE = "close"

    /** Phase-4 (battleplans): kite at the outer firing edge (Orbit + `EngagementRange.Far`). No
     *  shipped fleet authors this, so adding it leaves the impact digest byte-identical (R7). */
    const val KITE = "kite"
}

/**
 * Configuration for a turret mounted on a ship.
 *
 * [systemId] links the turret to its damageable [InternalSystemType.WEAPON] module
 * (Phase 3 / U6, R6) — the same id as that weapon's [InternalSystemSpec.id]. The owning `Ship`
 * uses it to look the module up and cease the turret's fire while the module is disabled or
 * destroyed. Blank means "no linked module" (test fixtures / unarmed mounts) → always operational.
 *
 * [defaultFacing]/[minArc]/[maxArc] carry the mount's firing-arc constraint (Spinal-Weapons U1,
 * R1), all in radians and in the *turret-relative-to-hull-forward* frame — the same frame the
 * runtime [jez.lastfleetprotocol.prototype.components.game.actors.Turret] rotates in. They are
 * populated by `ShipDesignConverter` from `WeaponMountDefinition`, with [defaultFacing] and the arc
 * edges transformed through the same parent-placement transform (mirror + rotation) as the mount
 * point so mirrored slots get correctly-oriented arcs. [minArc]/[maxArc] are signed offsets about
 * [defaultFacing] (min ≤ max). Both null → unrestricted 360° traverse (today's behaviour; the
 * default fleet authors no arcs, so it stays byte-identical).
 */
data class TurretConfig(
    val offsetX: Float,
    val offsetY: Float,
    val pivotX: Float,
    val pivotY: Float,
    val gunData: GunData,
    val systemId: String = "",
    val defaultFacing: Float = 0f,
    val minArc: Float? = null,
    val maxArc: Float? = null,
    /**
     * Spinal-Weapons U3 (R3, C4): true iff this mount is authored `mountType = "spinal"` — a
     * hull-aimed fixed weapon that drives the ship's combat manoeuvring. `false` (default) is a
     * normal traversing turret. The runtime picks the *primary* spinal (largest, by effective range,
     * ties by slot order) to derive the ship's spinal-aim heading; see `Ship.primarySpinalAimBearing`.
     */
    val isSpinal: Boolean = false,
)
