package jez.lastfleetprotocol.prototype.components.game.managers

import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Unit 9 (R18): smoother battle starts. Exercises the **pure** battle-start core extracted from
 * `startScene` — [computeBattleStartPlan] (separation + cruising speed from fleet stats),
 * [computeTeamSpawnTransforms] (rigid per-side translation to the dynamic separation along the closing
 * axis), [terminalForwardSpeedM] / [clampedCruisingVelocity] (the terminal-velocity clamp). Harness-free
 * so the four listed scenarios are plain unit tests; the "opening window gives time to issue orders"
 * scenario is a play-validation concern (R18) and not unit-testable.
 */
class BattleStartSeparationTests {

    private fun ship(team: String, rangeM: Float, maxSpeedM: Float) =
        FleetShipStats(teamId = team, maxTurretRangeM = rangeM, maxForwardSpeedM = maxSpeedM)

    // --- Separation scales with the longest weapon range + padding -----------------------------

    @Test
    fun separation_scalesWithLongestWeaponRangePlusPadding() {
        val shortRangeFleet = listOf(
            ship(Ship.TEAM_PLAYER, rangeM = 1000f, maxSpeedM = 120f),
            ship(Ship.TEAM_ENEMY, rangeM = 1200f, maxSpeedM = 120f),
        )
        val longRangeFleet = listOf(
            ship(Ship.TEAM_PLAYER, rangeM = 1000f, maxSpeedM = 120f),
            ship(Ship.TEAM_ENEMY, rangeM = 3300f, maxSpeedM = 120f), // a long-range cruiser
        )

        val shortPlan = computeBattleStartPlan(shortRangeFleet)
        val longPlan = computeBattleStartPlan(longRangeFleet)

        // Separation is the FLEET-WIDE longest range + padding.
        assertEquals(1200f + BattleStart.SEPARATION_PADDING_M, shortPlan.separationM)
        assertEquals(3300f + BattleStart.SEPARATION_PADDING_M, longPlan.separationM)
        // A longer-range fleet opens at a strictly larger gap.
        assertTrue(
            longPlan.separationM > shortPlan.separationM,
            "longer-range fleet must open at a wider separation",
        )
    }

    @Test
    fun separation_leavesAPreContactOpeningWindowBeyondAllWeapons() {
        // The opening separation must sit beyond every weapon's reach so there is a pre-contact
        // window to issue opening orders (R18). (Final padding is a U10/playtest tuning concern.)
        val fleet = listOf(
            ship(Ship.TEAM_PLAYER, rangeM = 2000f, maxSpeedM = 120f),
            ship(Ship.TEAM_ENEMY, rangeM = 2500f, maxSpeedM = 120f),
        )
        val plan = computeBattleStartPlan(fleet)
        val longestRange = 2500f
        assertTrue(
            plan.separationM > longestRange,
            "fleets must open beyond the longest weapon range (a no-fire opening window)",
        )
    }

    // --- Cruising velocity is non-zero (not at rest) -------------------------------------------

    @Test
    fun ships_spawnWithNonZeroCruisingVelocity() {
        val fleet = listOf(
            ship(Ship.TEAM_PLAYER, rangeM = 1500f, maxSpeedM = 100f),
            ship(Ship.TEAM_ENEMY, rangeM = 1500f, maxSpeedM = 140f),
        )
        val plan = computeBattleStartPlan(fleet)

        // Slowest ship (100 m/s) × fraction.
        assertEquals(100f * BattleStart.CRUISING_SPEED_FRACTION, plan.cruisingSpeedM)
        assertTrue(plan.cruisingSpeedM > 0f, "fleet must close at a non-zero cruise, not from a dead stop")

        // Applied along the closing axis it is a non-zero velocity.
        val v = clampedCruisingVelocity(
            cruisingSpeedM = plan.cruisingSpeedM,
            shipTerminalSpeedM = 100f,
            closingDirX = 1f,
            closingDirY = 0f,
        )
        assertTrue(v.x.raw > 0f && v.y.raw == 0f, "ship cruises along the closing axis")
    }

    @Test
    fun cruisingSpeed_usesTheSlowestShip() {
        val fleet = listOf(
            ship(Ship.TEAM_PLAYER, rangeM = 1500f, maxSpeedM = 60f),  // slowest
            ship(Ship.TEAM_PLAYER, rangeM = 1500f, maxSpeedM = 200f),
            ship(Ship.TEAM_ENEMY, rangeM = 1500f, maxSpeedM = 200f),
        )
        val plan = computeBattleStartPlan(fleet)
        assertEquals(60f * BattleStart.CRUISING_SPEED_FRACTION, plan.cruisingSpeedM)
    }

    // --- A cruise above terminal is clamped / decays to terminal (no runaway) ------------------

    @Test
    fun cruisingVelocityAboveTerminal_isClampedToTerminal() {
        // Ask for a 500 m/s cruise on a hull whose terminal forward speed is only 80 m/s.
        val terminal = 80f
        val v = clampedCruisingVelocity(
            cruisingSpeedM = 500f,
            shipTerminalSpeedM = terminal,
            closingDirX = 1f,
            closingDirY = 0f,
        )
        val speed = sqrt(v.x.raw * v.x.raw + v.y.raw * v.y.raw)
        assertEquals(terminal, speed, 1e-3f, "a cruise above terminal must clamp to terminal — no runaway start")
    }

    @Test
    fun terminalForwardSpeed_matchesTheQuadraticDragModel() {
        // v_t = sqrt(thrust / dragCoeff) — the same RHO-based model as ShipStatsCore / ShipMotionModel.
        assertEquals(sqrt(8000f / 0.5f), terminalForwardSpeedM(8000f, 0.5f), 1e-3f)
        // Frictionless designs have no cap.
        assertEquals(Float.MAX_VALUE, terminalForwardSpeedM(8000f, 0f))
        // No thrust → no speed.
        assertEquals(0f, terminalForwardSpeedM(0f, 0.5f))
    }

    @Test
    fun cruisingSpeed_fallsBack_whenEveryShipIsFrictionless() {
        val fleet = listOf(
            ship(Ship.TEAM_PLAYER, rangeM = 1500f, maxSpeedM = Float.MAX_VALUE),
            ship(Ship.TEAM_ENEMY, rangeM = 1500f, maxSpeedM = Float.MAX_VALUE),
        )
        val plan = computeBattleStartPlan(fleet)
        // Finite fallback, never a runaway MAX_VALUE cruise.
        assertEquals(BattleStart.FALLBACK_CRUISING_SPEED_M * BattleStart.CRUISING_SPEED_FRACTION, plan.cruisingSpeedM)
        assertTrue(plan.cruisingSpeedM.isFinite())
    }

    // --- A single-class fleet (uniform range) still computes a sane separation -----------------

    @Test
    fun singleClassFleet_uniformRange_computesSaneSeparation() {
        val fleet = listOf(
            ship(Ship.TEAM_PLAYER, rangeM = 1800f, maxSpeedM = 120f),
            ship(Ship.TEAM_PLAYER, rangeM = 1800f, maxSpeedM = 120f),
            ship(Ship.TEAM_ENEMY, rangeM = 1800f, maxSpeedM = 120f),
            ship(Ship.TEAM_ENEMY, rangeM = 1800f, maxSpeedM = 120f),
        )
        val plan = computeBattleStartPlan(fleet)
        assertEquals(1800f + BattleStart.SEPARATION_PADDING_M, plan.separationM)
        assertTrue(plan.separationM >= BattleStart.MIN_SEPARATION_M)
        assertEquals(120f * BattleStart.CRUISING_SPEED_FRACTION, plan.cruisingSpeedM)
    }

    @Test
    fun unarmedOrEmptyFleet_fallsBackToFloorSeparation() {
        // No turrets anywhere → longest range 0 → separation floored, never degenerate.
        val unarmed = listOf(
            ship(Ship.TEAM_PLAYER, rangeM = 0f, maxSpeedM = 120f),
            ship(Ship.TEAM_ENEMY, rangeM = 0f, maxSpeedM = 120f),
        )
        assertEquals(BattleStart.MIN_SEPARATION_M, computeBattleStartPlan(unarmed).separationM)

        // Empty fleet: floor separation, zero cruise.
        val empty = computeBattleStartPlan(emptyList())
        assertEquals(BattleStart.MIN_SEPARATION_M, empty.separationM)
        assertEquals(0f, empty.cruisingSpeedM)
    }

    // --- Team transforms apply the separation without distorting formation shape ---------------

    @Test
    fun teamTransforms_setCentroidSeparation_preservingFormationShape() {
        // Player centroid at x=-2500, enemy at x=+2500 (authored 5000 m apart); ask for 4000 m.
        val (player, enemy) = computeTeamSpawnTransforms(
            playerCentroidX = -2500f, playerCentroidY = 0f,
            enemyCentroidX = 2500f, enemyCentroidY = 0f,
            separationM = 4000f,
        )

        // Resulting centroids: ±2000 (symmetric about the shared midpoint x=0).
        val newPlayerCx = -2500f + player.shiftX
        val newEnemyCx = 2500f + enemy.shiftX
        assertEquals(-2000f, newPlayerCx, 1e-3f)
        assertEquals(2000f, newEnemyCx, 1e-3f)
        assertEquals(4000f, newEnemyCx - newPlayerCx, 1e-3f)

        // Closing directions point at each other along +X / -X.
        assertEquals(1f, player.closingDirX, 1e-3f)
        assertEquals(-1f, enemy.closingDirX, 1e-3f)

        // Shape preserved: the shift is RIGID — two player ships keep their authored relative offset.
        val shipAOriginalX = -2300f
        val shipBOriginalX = -2600f
        val shipANewX = shipAOriginalX + player.shiftX
        val shipBNewX = shipBOriginalX + player.shiftX
        assertEquals(shipAOriginalX - shipBOriginalX, shipANewX - shipBNewX, 1e-3f)
    }

    @Test
    fun teamTransforms_wideningSeparation_pushesFleetsApart() {
        // Authored 5000 m apart; ask for a WIDER 6000 m → each side pushed outward.
        val (player, enemy) = computeTeamSpawnTransforms(
            playerCentroidX = -2500f, playerCentroidY = 0f,
            enemyCentroidX = 2500f, enemyCentroidY = 0f,
            separationM = 6000f,
        )
        assertTrue(player.shiftX < 0f, "player pushed further -X")
        assertTrue(enemy.shiftX > 0f, "enemy pushed further +X")
        assertEquals(6000f, (2500f + enemy.shiftX) - (-2500f + player.shiftX), 1e-3f)
    }

    @Test
    fun teamTransforms_coincidentCentroids_fallBackToXAxis() {
        // Degenerate authored data (both centroids at origin) must still produce a stable facing axis.
        val (player, enemy) = computeTeamSpawnTransforms(
            playerCentroidX = 0f, playerCentroidY = 0f,
            enemyCentroidX = 0f, enemyCentroidY = 0f,
            separationM = 3000f,
        )
        assertEquals(1f, player.closingDirX, 1e-3f)
        assertEquals(-1f, enemy.closingDirX, 1e-3f)
        // Separated symmetrically along +X.
        assertEquals(-1500f, player.shiftX, 1e-3f)
        assertEquals(1500f, enemy.shiftX, 1e-3f)
    }

    @Test
    fun teamTransforms_offAxisFleets_separateAlongTheirOwnAxis() {
        // Centroids on a diagonal: player at (-1000,-1000), enemy at (1000,1000). The closing axis is
        // the 45° diagonal; the cruise + separation must follow it, not the world X axis.
        val (player, enemy) = computeTeamSpawnTransforms(
            playerCentroidX = -1000f, playerCentroidY = -1000f,
            enemyCentroidX = 1000f, enemyCentroidY = 1000f,
            separationM = 2000f,
        )
        val inv = 1f / sqrt(2f)
        assertEquals(inv, player.closingDirX, 1e-3f)
        assertEquals(inv, player.closingDirY, 1e-3f)
        // Resulting centroid distance along the diagonal == requested separation.
        val pcx = -1000f + player.shiftX
        val pcy = -1000f + player.shiftY
        val ecx = 1000f + enemy.shiftX
        val ecy = 1000f + enemy.shiftY
        val dist = sqrt((ecx - pcx) * (ecx - pcx) + (ecy - pcy) * (ecy - pcy))
        assertEquals(2000f, dist, 1e-2f)
    }
}
