package jez.lastfleetprotocol.prototype.components.gamecore.data

import com.pandulapeter.kubriko.types.AngleRadians
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.AngleRadiansSerializer
import kotlinx.serialization.Serializable

@Serializable
data class GunData(
    val projectileStats: ProjectileStats,
    @Serializable(with = AngleRadiansSerializer::class)
    val aimTolerance: AngleRadians,
    val magazineCapacity: Int,
    val reloadMilliseconds: Int,
    val shotsPerBurst: Int,
    val burstCycleMilliseconds: Int,
    val cycleMilliseconds: Int,
    /**
     * Turret traverse speed in degrees/second: how fast this weapon's turret rotates (relative to the
     * hull) toward its target facing. Heavy weapons author a slow traverse, light weapons a fast one —
     * a positioning lever (a slow gun can't keep a fast-crossing/orbiting target inside its firing arc).
     * Default `10f` reproduces the historical hardcoded `Turret.rotationSpeed` (10°) exactly, so a
     * weapon that doesn't author it is byte-identical to today.
     */
    val traverseDegPerSec: Float = 10f,
)
