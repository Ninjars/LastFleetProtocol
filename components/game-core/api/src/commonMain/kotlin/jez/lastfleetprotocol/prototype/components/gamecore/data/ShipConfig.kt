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

/**
 * Configuration for a turret mounted on a ship.
 *
 * [systemId] links the turret to its damageable [InternalSystemType.WEAPON] module
 * (Phase 3 / U6, R6) — the same id as that weapon's [InternalSystemSpec.id]. The owning `Ship`
 * uses it to look the module up and cease the turret's fire while the module is disabled or
 * destroyed. Blank means "no linked module" (test fixtures / unarmed mounts) → always operational.
 */
data class TurretConfig(
    val offsetX: Float,
    val offsetY: Float,
    val pivotX: Float,
    val pivotY: Float,
    val gunData: GunData,
    val systemId: String = "",
)
