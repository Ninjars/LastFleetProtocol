package jez.lastfleetprotocol.prototype.components.gamecore.scenarios

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Tier-1 plan-driven formation: Assault concentrates a side's lateral spread, Skirmish disperses it,
 * roles stagger in depth, and a side with no assigned plan (or a doctrine-free scenario) is untouched.
 */
class BattleplanFormationTest {

    // A player column spread on Y facing an enemy on +X, so lateral = Y and depth = X.
    private fun slot(design: String, squadron: String, team: String, x: Float, y: Float) = SpawnSlotConfig(
        designName = design,
        position = SceneOffset(x.sceneUnit, y.sceneUnit),
        teamId = team,
        withAI = true,
        drawOrder = if (team == "player") 10f else 20f,
        squadronId = squadron,
    )

    private val baseSlots = listOf(
        slot("s", "van", "player", -1000f, -200f),
        slot("s", "van", "player", -1000f, 0f),
        slot("s", "hammer", "player", -1000f, 200f),
        slot("s", "enemy-sq", "enemy", 1000f, 0f),
    )

    private fun yExtent(slots: List<SpawnSlotConfig>, team: String): Float {
        val ys = slots.filter { it.teamId == team }.map { it.position.y.raw }
        return ys.max() - ys.min()
    }

    private val assaultAssignment = BattleplanAssignment(
        player = BattleplanPresets.assault(vanSquadrons = listOf("van"), hammerSquadrons = listOf("hammer")),
    )

    @Test
    fun noBattleplanLeavesSlotsUnchanged() {
        assertEquals(baseSlots, BattleplanFormation.apply(baseSlots, null))
        assertEquals(baseSlots, BattleplanFormation.apply(baseSlots, BattleplanAssignment()))
    }

    @Test
    fun assaultCompressesLateralSpread() {
        val before = yExtent(baseSlots, "player")
        val after = yExtent(BattleplanFormation.apply(baseSlots, assaultAssignment), "player")
        assertTrue(after < before, "Assault must concentrate the lateral spread ($after should be < $before)")
    }

    @Test
    fun skirmishDispersesLateralSpread() {
        val skirmish = BattleplanAssignment(
            player = BattleplanPresets.skirmish(screenSquadrons = listOf("van", "hammer")),
        )
        val before = yExtent(baseSlots, "player")
        val after = yExtent(BattleplanFormation.apply(baseSlots, skirmish), "player")
        assertTrue(after > before, "Skirmish must disperse the lateral spread ($after should be > $before)")
    }

    @Test
    fun vanStaggersAheadOfHammerInDepth() {
        val out = BattleplanFormation.apply(baseSlots, assaultAssignment)
        val vanX = out.first { it.squadronId == "van" }.position.x.raw
        val hammerX = out.first { it.squadronId == "hammer" }.position.x.raw
        // Enemy is on +X, so "forward" is +X: the van should sit ahead of (greater X than) the hammer.
        assertTrue(vanX > hammerX, "the van should lead the hammer in depth (van x=$vanX, hammer x=$hammerX)")
    }

    @Test
    fun aSideWithoutAPlanIsUntouched() {
        // Only the player has a plan; the enemy slot must be identical (position + all fields).
        val out = BattleplanFormation.apply(baseSlots, assaultAssignment)
        val enemyBefore = baseSlots.first { it.teamId == "enemy" }
        val enemyAfter = out.first { it.teamId == "enemy" }
        assertEquals(enemyBefore, enemyAfter, "a side with no assigned plan keeps its authored layout")
    }
}
