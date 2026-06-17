package jez.lastfleetprotocol.prototype.components.gamecore.scenarios

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Sanity test for the Phase 2 squadron-command feel harness ([CommandPhase2Preset], Unit 10).
 *
 * Unlike the symmetric [DemoScenarioPresetParityTest], this fixes the *invariants the playtest
 * relies on* rather than pinning every coordinate (the absolute positions are translated at spawn
 * by the Unit 9 battle-start seam anyway — only the relative disposition is load-bearing):
 *
 *  - both sides populated from one model (R4);
 *  - four class-coherent squadrons per side (R2), team-scoped ids;
 *  - the **scripted overextension** is actually authored into the enemy disposition — the enemy
 *    strike wing is forward and flanking relative to the enemy line/flagship (so withdraw / refuse-a-
 *    flank is exercised, not left to emergent admiral behaviour).
 *
 * `teamId` / `drawOrder` are inlined literals (the `Ship.TEAM_*` / `DrawOrder.*` constants live
 * downstream in `:features:game:impl`); this test keeps them in sync, as in the demo parity test.
 */
class CommandPhase2PresetTest {

    private val player get() = CommandPhase2Preset.SLOTS.filter { it.teamId == "player" }
    private val enemy get() = CommandPhase2Preset.SLOTS.filter { it.teamId == "enemy" }

    @Test
    fun bothSidesPopulated_nineEach_fromOneModel() {
        assertEquals(18, CommandPhase2Preset.SLOTS.size)
        assertEquals(9, player.size)
        assertEquals(9, enemy.size)
    }

    @Test
    fun fourClassCoherentSquadronsPerSide_teamScoped() {
        val perSideExpected = mapOf(
            "strike" to ("strike wing" to "enemy_light"),
            "escort" to ("escort wing" to "enemy_light"),
            "line" to ("frigate line" to "enemy_medium"),
            "flagship" to ("flagship" to "enemy_heavy"),
        )

        for (team in listOf("player", "enemy")) {
            val side = CommandPhase2Preset.SLOTS.filter { it.teamId == team }
            assertTrue(side.all { it.squadronId != null }, "all $team slots are grouped (R1)")
            val byId = side.groupBy { it.squadronId!! }
            assertEquals(
                perSideExpected.keys.map { "$team-$it" }.toSet(),
                byId.keys,
                "$team has the four expected squadrons",
            )
            perSideExpected.forEach { (suffix, roleAndDesign) ->
                val (role, design) = roleAndDesign
                val members = byId.getValue("$team-$suffix")
                // Class-coherent: every member shares the role AND the design (R2).
                assertTrue(members.all { it.squadronRole == role }, "$team-$suffix is role-coherent ($role)")
                assertTrue(members.all { it.designName == design }, "$team-$suffix is class-coherent ($design)")
            }
            assertEquals(3, byId.getValue("$team-strike").size)
            assertEquals(3, byId.getValue("$team-escort").size)
            assertEquals(2, byId.getValue("$team-line").size)
            assertEquals(1, byId.getValue("$team-flagship").size)
        }
    }

    @Test
    fun sidesFaceOff_playerForwardPlusXEnemyRotated() {
        assertTrue(player.all { it.position.x.raw < 0f }, "player column sits at x < 0")
        assertTrue(enemy.all { it.position.x.raw > 0f }, "enemy column sits at x > 0")
        assertTrue(enemy.all { it.rotationDegrees == 180f }, "enemy faces the player")
        assertTrue(player.all { it.rotationDegrees == 0f }, "player faces +X toward the enemy")
    }

    @Test
    fun aiFlagsAndDrawOrders_matchConstants() {
        // Both sides spawn with withAI = true (per-ship BasicAI flies them; the squadron command
        // layer gates the player side). DrawOrder: PLAYER_SHIP = 10f, ENEMY_SHIP = 20f.
        assertTrue(CommandPhase2Preset.SLOTS.all { it.withAI })
        assertTrue(player.all { it.drawOrder == 10f })
        assertTrue(enemy.all { it.drawOrder == 20f })
    }

    @Test
    fun enemyStrikeWing_isForwardOfTheEnemyLineAndFlagship() {
        // The overextension bait: the enemy strike wing must dangle FORWARD of the enemy line +
        // flagship (closer to the player → smaller x, since the enemy is at x > 0). If the strike
        // wing were not the forward-most squadron, the "lunge at the dangling wing" read evaporates.
        fun maxXOf(suffix: String) = enemy.filter { it.squadronId == "enemy-$suffix" }.maxOf { it.position.x.raw }
        fun minXOf(suffix: String) = enemy.filter { it.squadronId == "enemy-$suffix" }.minOf { it.position.x.raw }

        val strikeFrontX = maxXOf("strike") // forward-most enemy ship (largest x is REARMOST; strike's whole wing is forward)
        // Strike wing's rearmost ship is still ahead of the line's foremost ship.
        assertTrue(
            maxXOf("strike") < minXOf("line"),
            "enemy strike wing is entirely forward of the enemy frigate line",
        )
        assertTrue(
            maxXOf("strike") < minXOf("flagship"),
            "enemy strike wing is entirely forward of the enemy flagship (the jaws of the trap)",
        )
        assertTrue(strikeFrontX > 0f) // still on the enemy side of the field
    }

    @Test
    fun enemyStrikeWing_isFlankedOntoThePlayerTopFlank() {
        // The bait is offset onto the player's TOP flank (negative y), not centred — so committing
        // to it pulls the player's top wing out of position and exposes its flank to the enemy
        // escort (which sits on the opposite, bottom flank).
        val strikeCentroidY = enemy.filter { it.squadronId == "enemy-strike" }.map { it.position.y.raw }.average()
        val escortCentroidY = enemy.filter { it.squadronId == "enemy-escort" }.map { it.position.y.raw }.average()
        assertTrue(strikeCentroidY < 0f, "enemy strike wing dangles on the top flank (y < 0)")
        assertTrue(escortCentroidY > 0f, "enemy escort wing covers the bottom flank (y > 0)")
    }
}
