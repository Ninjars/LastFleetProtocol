package jez.lastfleetprotocol.prototype.components.gamecore.data

import com.pandulapeter.kubriko.types.AngleRadians
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Turret-arc balance (Unit 2b): `GunData.traverseDegPerSec` is an additive stat whose default (10°/s)
 * reproduces the historical hardcoded `Turret.rotationSpeed`, so a weapon that does not author it is
 * byte-identical to today (the combat golden proves this end-to-end; here we lock the default + round-trip).
 */
class GunDataSerializationTest {

    private val json = Json { ignoreUnknownKeys = true }

    private fun gun(traverse: Float = 10f) = GunData(
        projectileStats = ProjectileStats(
            damage = 15f, armourPiercing = 6f, toHitModifier = 0.15f,
            speed = 200f, lifetimeMs = 4000,
        ),
        aimTolerance = (AngleRadians.TwoPi / 1440f),
        magazineCapacity = 100,
        reloadMilliseconds = 2000,
        shotsPerBurst = 3,
        burstCycleMilliseconds = 100,
        cycleMilliseconds = 700,
        traverseDegPerSec = traverse,
    )

    @Test
    fun traverseDegPerSec_defaultsToTen() {
        // Unauthored weapon → 10°/s → same rotationSpeed the turret hardcoded before this unit.
        val g = GunData(
            projectileStats = ProjectileStats(10f, 50f, 1f, 200f, 4000),
            aimTolerance = (AngleRadians.TwoPi / 1440f),
            magazineCapacity = 6, reloadMilliseconds = 3000,
            shotsPerBurst = 1, burstCycleMilliseconds = 0, cycleMilliseconds = 500,
        )
        assertEquals(10f, g.traverseDegPerSec, "unauthored traverse must default to 10°/s (byte-identical)")
    }

    @Test
    fun traverseDegPerSec_roundTrips() {
        val slow = gun(traverse = 4f)
        val decoded = json.decodeFromString(GunData.serializer(), json.encodeToString(GunData.serializer(), slow))
        assertEquals(4f, decoded.traverseDegPerSec, "authored traverse must survive encode/decode")
    }
}
