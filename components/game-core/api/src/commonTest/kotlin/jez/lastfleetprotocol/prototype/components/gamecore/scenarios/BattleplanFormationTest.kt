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

    // ---- Unit 8: role-aware placement + deviation envelope (R8) --------------------------------

    private fun profiled(
        team: String,
        x: Float,
        y: Float,
        shipClass: FormationClass,
        mobility: MobilityBand = MobilityBand.STANDARD,
        range: RangeBand = RangeBand.MEDIUM,
        squadron: String = "sq",
    ) = ProfiledSlot(
        slot = slot("d", squadron, team, x, y),
        profile = SlotFormationProfile(shipClass, mobility, range),
    )

    // A player line division (heavy centre, mediums ±Y, lights far ±Y) facing a lone enemy anchor on
    // +X, so forward = +X and lateral = Y.
    private val gate2Division = listOf(
        profiled("player", -1000f, 0f, FormationClass.HEAVY, MobilityBand.SLOW, RangeBand.LONG, squadron = "heavy"),
        profiled("player", -1000f, -300f, FormationClass.MEDIUM, squadron = "screen"),
        profiled("player", -1000f, 300f, FormationClass.MEDIUM, squadron = "screen"),
        profiled("player", -1000f, -800f, FormationClass.LIGHT, MobilityBand.FAST, RangeBand.SHORT, squadron = "flank"),
        profiled("player", -1000f, 800f, FormationClass.LIGHT, MobilityBand.FAST, RangeBand.SHORT, squadron = "flank"),
        profiled("enemy", 1000f, 0f, FormationClass.HEAVY, MobilityBand.SLOW, RangeBand.LONG, squadron = "target"),
    )

    @Test
    fun heavyAnchorsCentreMediumsScreenForward() {
        val out = BattleplanFormation.placeByRole(gate2Division)
        val player = out.filter { it.teamId == "player" }
        val heavy = player.first { it.squadronId == "heavy" }
        val mediums = player.filter { it.squadronId == "screen" }
        val lights = player.filter { it.squadronId == "flank" }

        // Heavy holds the centre line: lateral (Y) ≈ 0.
        assertEquals(0f, heavy.position.y.raw, 0.01f, "heavy must anchor the centre line (y≈0)")
        // Mediums screen forward (greater X, toward the enemy on +X) of the anchored heavy.
        mediums.forEach {
            assertTrue(
                it.position.x.raw > heavy.position.x.raw,
                "mediums must screen forward of the heavy (medium x=${it.position.x.raw}, heavy x=${heavy.position.x.raw})",
            )
        }
        // Lights swing outboard: |lateral| beyond the medium screen's.
        val mediumLateral = mediums.maxOf { kotlin.math.abs(it.position.y.raw) }
        lights.forEach {
            assertTrue(
                kotlin.math.abs(it.position.y.raw) > mediumLateral,
                "lights must swing to the flank beyond the screen (light |y|=${kotlin.math.abs(it.position.y.raw)}, screen |y|=$mediumLateral)",
            )
        }
    }

    @Test
    fun everyPlacedSlotCarriesADeviationEnvelope() {
        val out = BattleplanFormation.placeByRole(gate2Division)
        assertTrue(out.all { it.deviationEnvelope != null }, "every role-placed slot must carry an envelope")
    }

    @Test
    fun envelopeScalesByRoleAndMobility() {
        val light = BattleplanFormation.placeByRole(
            listOf(profiled("player", 0f, 0f, FormationClass.LIGHT, MobilityBand.FAST, RangeBand.SHORT)),
        ).single().deviationEnvelope!!
        val medium = BattleplanFormation.placeByRole(
            listOf(profiled("player", 0f, 0f, FormationClass.MEDIUM, MobilityBand.STANDARD, RangeBand.MEDIUM)),
        ).single().deviationEnvelope!!
        val heavy = BattleplanFormation.placeByRole(
            listOf(profiled("player", 0f, 0f, FormationClass.HEAVY, MobilityBand.SLOW, RangeBand.LONG)),
        ).single().deviationEnvelope!!

        // base 300 × class × mobility: light 300·1.5·1.4=630, medium 300·1.0·1.0=300, heavy 300·0.6·0.7=126.
        assertEquals(630f, light, 0.1f, "fast light must roam widest")
        assertEquals(300f, medium, 0.1f)
        assertEquals(126f, heavy, 0.1f, "slow heavy anchors tightest")
        assertTrue(light > medium && medium > heavy, "envelope must shrink from light → medium → heavy")
    }

    @Test
    fun singleSquadronDivisionPlacesWithoutError() {
        // Only a player heavy + a lone enemy anchor: a degenerate one-per-side division still resolves.
        val out = BattleplanFormation.placeByRole(
            listOf(
                profiled("player", -1000f, 0f, FormationClass.HEAVY, MobilityBand.SLOW, RangeBand.LONG),
                profiled("enemy", 1000f, 0f, FormationClass.HEAVY, MobilityBand.SLOW, RangeBand.LONG),
            ),
        )
        assertEquals(2, out.size)
        assertTrue(out.all { it.deviationEnvelope != null })
    }

    @Test
    fun mixedRoleSquadronPlacesEachSlotByItsOwnClass() {
        // One squadron id spanning a heavy + a light: placement is per-slot class, not per-squadron.
        val out = BattleplanFormation.placeByRole(
            listOf(
                profiled("player", -1000f, -100f, FormationClass.HEAVY, MobilityBand.SLOW, RangeBand.LONG, squadron = "mixed"),
                profiled("player", -1000f, 100f, FormationClass.LIGHT, MobilityBand.FAST, RangeBand.SHORT, squadron = "mixed"),
                profiled("enemy", 1000f, 0f, FormationClass.HEAVY, MobilityBand.SLOW, RangeBand.LONG, squadron = "target"),
            ),
        )
        val heavy = out.first { it.designName == "d" && it.deviationEnvelope!! < 200f }
        val light = out.first { it.deviationEnvelope!! > 500f }
        assertTrue(
            kotlin.math.abs(light.position.y.raw) > kotlin.math.abs(heavy.position.y.raw),
            "the light in a mixed squadron still swings outboard of the heavy",
        )
    }

    @Test
    fun mirroredTeamsProduceMirroredGeometry() {
        // Player line, enemy is its X-negation (the reference-preset mirror convention).
        val playerSlots = listOf(
            profiled("player", -1000f, 0f, FormationClass.HEAVY, MobilityBand.SLOW, RangeBand.LONG),
            profiled("player", -1000f, -300f, FormationClass.MEDIUM),
            profiled("player", -1000f, 400f, FormationClass.LIGHT, MobilityBand.FAST, RangeBand.SHORT),
        )
        val enemySlots = playerSlots.map {
            it.copy(slot = it.slot.copy(teamId = "enemy", position = SceneOffset((-it.slot.position.x.raw).sceneUnit, it.slot.position.y.raw.sceneUnit)))
        }
        val out = BattleplanFormation.placeByRole(playerSlots + enemySlots)
        val players = out.filter { it.teamId == "player" }
        val enemies = out.filter { it.teamId == "enemy" }
        players.forEachIndexed { i, p ->
            val e = enemies[i]
            assertEquals(-p.position.x.raw, e.position.x.raw, 0.01f, "mirror must negate X")
            assertEquals(p.position.y.raw, e.position.y.raw, 0.01f, "mirror must preserve Y")
            assertEquals(p.deviationEnvelope, e.deviationEnvelope, "mirrored slots share an envelope")
        }
    }

    @Test
    fun placementIsDeterministic() {
        assertEquals(
            BattleplanFormation.placeByRole(gate2Division),
            BattleplanFormation.placeByRole(gate2Division),
            "same input must yield byte-identical placement",
        )
    }
}
