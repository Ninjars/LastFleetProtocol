package jez.lastfleetprotocol.prototype.components.gamecore.scenarios

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pins the canonical demo scenario's shape. Future edits to
 * `DemoScenarioPreset.SLOTS` fail CI loudly if they drift from this layout.
 *
 * Radar View Phase 1 / U8: a **symmetric mixed-class 9v9** — per side, two
 * forward-pointing triangular gunship wings (3 each) screening a core of 1
 * cruiser + 2 frigates — so the checkpoint can compare the three weapon classes
 * on the radar plot at once. Both sides field identical fleets (the enemy is the
 * X-mirror of the player), keeping the fight fair.
 *
 * `teamId` and `drawOrder` are inlined literals here because
 * `Ship.TEAM_PLAYER` / `TEAM_ENEMY` and `DrawOrder.PLAYER_SHIP` /
 * `ENEMY_SHIP` live in `:features:game:impl` (downstream of this module).
 * The values must match those constants — this test is the only thing
 * keeping them in sync.
 */
class DemoScenarioPresetParityTest {

    private val player get() = DemoScenarioPreset.SLOTS.filter { it.teamId == "player" }
    private val enemy get() = DemoScenarioPreset.SLOTS.filter { it.teamId == "enemy" }

    @Test
    fun slotCount_andTeamDistribution_matchCanonical() {
        assertEquals(18, DemoScenarioPreset.SLOTS.size)
        assertEquals(9, player.size)
        assertEquals(9, enemy.size)
    }

    @Test
    fun slotDesignNames_matchCanonical() {
        // Per side: top gunship wing (3) / core frigate-cruiser-frigate / bottom
        // gunship wing (3) = 6 light + 1 heavy + 2 medium. Both sides identical.
        val perSide = listOf(
            "enemy_light", "enemy_light", "enemy_light",
            "enemy_medium", "enemy_heavy", "enemy_medium",
            "enemy_light", "enemy_light", "enemy_light",
        )
        assertEquals(perSide, player.map { it.designName })
        assertEquals(perSide, enemy.map { it.designName })
    }

    @Test
    fun playerPositions_matchCanonical() {
        // Two triangular gunship wings (apex pushed +200 m toward the enemy, two
        // ships trailing 100 m back and ±150 m apart) at y = ±1000, screening a
        // frigate/cruiser/frigate core down the column centre at x = -2500 m.
        val expected = listOf(
            -2300f to -1000f, -2600f to -1150f, -2600f to -850f, // top wing
            -2500f to -300f, -2500f to 0f, -2500f to 300f,        // core
            -2300f to 1000f, -2600f to 850f, -2600f to 1150f,     // bottom wing
        )
        assertEquals(expected, player.map { it.position.x.raw to it.position.y.raw })
    }

    @Test
    fun enemyFormation_isTheXMirrorOfPlayer() {
        // Enemy fleet is the player's formation reflected across x = 0 (same Y,
        // negated X), guaranteeing a symmetric fight.
        val mirrored = player.map { (-it.position.x.raw) to it.position.y.raw }
        assertEquals(mirrored, enemy.map { it.position.x.raw to it.position.y.raw })
    }

    @Test
    fun enemyTeam_facesThePlayer() {
        // Enemy is rotated 180° to face -X (toward the player); player ships keep
        // the default 0° facing toward +X.
        assertTrue(enemy.all { it.rotationDegrees == 180f })
        assertTrue(player.all { it.rotationDegrees == 0f })
    }

    @Test
    fun slotAiFlags_matchCanonical() {
        // Radar View Phase 1 / U6: spectator-only — every slot is AI-driven so the
        // demo is a watch-only AI-vs-AI battle (player team also withAI = true).
        assertTrue(DemoScenarioPreset.SLOTS.all { it.withAI })
    }

    @Test
    fun slotDrawOrders_matchCanonical() {
        // PLAYER_SHIP = 10f, ENEMY_SHIP = 20f (mirrored from DrawOrder).
        assertTrue(player.all { it.drawOrder == 10f })
        assertTrue(enemy.all { it.drawOrder == 20f })
    }

    @Test
    fun squadronGrouping_isClassCoherentAndTeamScoped() {
        // Phase 2 (Unit 2): four class-coherent squadrons per side, keyed by stable,
        // team-scoped ids so the two fleets never share a squadron id.
        val perSideExpected = mapOf(
            "top-wing" to "gunship wing",
            "frigates" to "frigates",
            "cruiser" to "cruiser",
            "bottom-wing" to "gunship wing",
        )

        for (team in listOf("player", "enemy")) {
            val side = DemoScenarioPreset.SLOTS.filter { it.teamId == team }
            // Every slot is grouped (no ungrouped demo ships).
            assertTrue(side.all { it.squadronId != null }, "all $team slots are grouped")
            val byId = side.groupBy { it.squadronId!! }
            assertEquals(
                perSideExpected.keys.map { "$team-$it" }.toSet(),
                byId.keys,
                "$team has the four expected squadrons",
            )
            // Member counts: 3 + 3 light wings, 2 frigates, 1 cruiser.
            assertEquals(3, byId.getValue("$team-top-wing").size)
            assertEquals(3, byId.getValue("$team-bottom-wing").size)
            assertEquals(2, byId.getValue("$team-frigates").size)
            assertEquals(1, byId.getValue("$team-cruiser").size)
            // Roles are consistent within each squadron (class-coherent).
            perSideExpected.forEach { (suffix, role) ->
                assertTrue(
                    byId.getValue("$team-$suffix").all { it.squadronRole == role },
                    "$team-$suffix is role-coherent ($role)",
                )
            }
        }
    }

    @Test
    fun teamSeparation_keepsShipsOutsideOrbitRange() {
        // Column centres are 5 km apart — exceeds the largest orbit-engagement
        // distance (cruiser ~2.66 km) so all classes visibly approach and engage
        // rather than spawning in orbit. The per-side X offsets sum to zero, so
        // each column centre is exactly ±2500 m. Drift detection: if positions
        // change, re-validate that separation > the cruiser orbit distance.
        val separation = (enemy.map { it.position.x.raw }.average() -
            player.map { it.position.x.raw }.average()).toFloat()
        assertEquals(5000f, separation, "team separation should keep ships outside orbit range")
    }
}
