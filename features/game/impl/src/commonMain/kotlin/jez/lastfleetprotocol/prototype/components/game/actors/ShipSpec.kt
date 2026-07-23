package jez.lastfleetprotocol.prototype.components.game.actors

import jez.lastfleetprotocol.prototype.components.game.squadron.EngagementPosture
import jez.lastfleetprotocol.prototype.components.game.squadron.EngagementRange
import jez.lastfleetprotocol.prototype.components.game.squadron.MovementBehaviour
import jez.lastfleetprotocol.prototype.components.gamecore.data.CombatBehaviour
import jez.lastfleetprotocol.prototype.components.gamecore.data.CombatPosture
import jez.lastfleetprotocol.prototype.components.gamecore.data.CombatStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.HullDefinition
import jez.lastfleetprotocol.prototype.components.gamecore.data.MovementConfig
import jez.lastfleetprotocol.prototype.components.gamecore.data.ShipConfig

/**
 * Runtime-computed ship specification derived from ShipConfig.
 * Contains the pre-computed values needed during gameplay.
 */
data class ShipSpec(
    val totalMass: Float,
    val movementConfig: MovementConfig,
    val combatStats: CombatStats,
    val hulls: List<HullDefinition>,
    /** Hull class taxonomy used by the radar plot for icon dispatch (R5). */
    val shipClass: String = "",
    /** Authored combat behaviour ("line" / "attack_run"), Spinal-Weapons U4 (R4, C4). */
    val combatBehaviour: String = CombatBehaviour.LINE,
    /**
     * Authored **default engagement posture** (Spinal-Weapons U5, R5) — the ship's ammunition-doctrine
     * self-knowledge, resolved from `ShipConfig.combatPosture`. Used by the AI only when no admiral
     * posture is in force (bottom of *manual order > plan directive > authored default*).
     */
    val defaultCombatPosture: EngagementPosture = EngagementPosture.Default,
) {
    companion object {
        fun fromConfig(config: ShipConfig): ShipSpec = ShipSpec(
            totalMass = config.totalMass,
            movementConfig = config.movementConfig,
            combatStats = config.combatStats,
            hulls = config.hulls,
            shipClass = config.shipClass,
            combatBehaviour = config.combatBehaviour,
            defaultCombatPosture = config.combatPosture.toEngagementPosture(),
        )

        /**
         * Map an authored [CombatPosture] doctrine string to its [EngagementPosture]. Unknown values
         * fall back to [CombatPosture.STANDOFF] (Orbit + Effective) so a typo can never leave a ship
         * postureless.
         */
        private fun String.toEngagementPosture(): EngagementPosture = when (this) {
            CombatPosture.CLOSE -> EngagementPosture(MovementBehaviour.Chase, EngagementRange.Close)
            CombatPosture.KITE -> EngagementPosture(MovementBehaviour.Orbit, EngagementRange.Far)
            else -> EngagementPosture(MovementBehaviour.Orbit, EngagementRange.Effective)
        }
    }
}
