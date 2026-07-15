package jez.lastfleetprotocol.prototype.components.gamecore.scenarios

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Unit A1 (battleplans / doctrine layer): the doctrine data model round-trips through [ScenarioJson],
 * legacy doctrine-free scenarios stay back-compatible, the role library resolves deterministically,
 * and the phase-trigger sealed hierarchy survives polymorphic serialization.
 */
class BattleplanModelTest {

    // --- Happy path: an Assault plan (2 divisions) round-trips through ScenarioJson unchanged. ------

    @Test
    fun assaultPlanRoundTripsThroughScenarioJson() {
        val scenario = Scenario(
            name = "assault-mirror",
            slots = listOf(
                slot("van", squadronId = "van"),
                slot("hammer", squadronId = "hammer"),
            ),
            battleplans = BattleplanAssignment(player = BattleplanPresets.ASSAULT),
        )

        val decoded = ScenarioJson.decode("test", ScenarioJson.encode(scenario))

        assertEquals(scenario, decoded)
        val plan = decoded.battleplans?.player!!
        assertEquals(DoctrineKind.ASSAULT.planId, plan.id)
        assertEquals(2, plan.divisions.size)
        assertEquals(listOf(DivisionRole.VAN, DivisionRole.HAMMER), plan.divisions.map { it.role })
    }

    @Test
    fun skirmishPlanRoundTripsWithPhaseTriggers() {
        // Skirmish has one phase; add an authored plan carrying every trigger kind to lock in that the
        // sealed PhaseTrigger hierarchy serializes polymorphically (closed, no serializersModule).
        val plan = Battleplan(
            id = "trigger-probe",
            divisions = listOf(Division(id = "screen", role = DivisionRole.SCREEN, squadronIds = listOf("s1"))),
            phases = listOf(
                PlanPhase(id = "p0", committedRoles = listOf(DivisionRole.SCREEN), advanceOn = PhaseTrigger.OnContact),
                PlanPhase(id = "p1", advanceOn = PhaseTrigger.AfterElapsed(ms = 12_000L)),
                PlanPhase(id = "p2", advanceOn = PhaseTrigger.OnEnemyWingCollapsed(fraction = 0.5f)),
                PlanPhase(id = "p3", advanceOn = null),
            ),
        )
        val scenario = Scenario(name = "trigger", battleplans = BattleplanAssignment(enemy = plan))

        val decoded = ScenarioJson.decode("test", ScenarioJson.encode(scenario))

        assertEquals(scenario, decoded)
        assertEquals(plan.phases, decoded.battleplans?.enemy?.phases)
    }

    // --- Edge case: a v2 scenario with NO battleplan block decodes to a no-doctrine default. --------

    @Test
    fun legacyScenarioWithoutBattleplanDecodesToNullDoctrine() {
        // Raw v2 JSON authored before doctrine existed: no `battleplans` key at all.
        val legacyJson = """
            { "name": "legacy", "formatVersion": 2, "slots": [], "terrain": [] }
        """.trimIndent()

        val decoded = ScenarioJson.decode("legacy.json", legacyJson)

        assertNull(decoded.battleplans, "a doctrine-free scenario must decode to null doctrine (back-compat)")
    }

    @Test
    fun doctrineFreeScenarioOmitsBattleplanFieldFromJson() {
        // encodeDefaults = false ⇒ the null default stays out of the bytes, so existing scenarios are
        // byte-for-byte unchanged on disk (R7).
        val json = ScenarioJson.encode(Scenario(name = "plain"))
        assertTrue("battleplans" !in json, "doctrine-free JSON must not gain a battleplans key")
    }

    // --- Edge case: an unsupported/legacy formatVersion is rejected at the load boundary. -----------

    @Test
    fun unsupportedFormatVersionIsRejected() {
        val v1Json = """{ "name": "old", "formatVersion": 1, "slots": [] }"""
        assertFailsWith<ScenarioLoadError.UnsupportedFormat> {
            ScenarioJson.decode("old.json", v1Json)
        }
    }

    // --- Happy path: division→role assignment resolves role metadata deterministically. -------------

    @Test
    fun divisionRoleResolvesRoleMetadataDeterministically() {
        val van = Division(id = "van", role = DivisionRole.VAN, squadronIds = listOf("a"))

        val profile = van.role.profile

        assertEquals(MovementDirective.ADVANCE_CENTRE, profile.movement)
        assertEquals(EngagementPolicy.CLOSE, profile.engagement)
        assertEquals(RiskPosture.AGGRESSIVE, profile.risk)
        assertEquals(EngagementStance.CHASE, profile.posture)
        // Deterministic: resolving the same role twice yields an identical profile.
        assertEquals(profile, DivisionRole.VAN.profile)
        // The role library only carries the MVP roles (no speculative slots).
        assertEquals(listOf("VAN", "HAMMER", "SCREEN"), DivisionRole.entries.map { it.name })
    }

    @Test
    fun doctrineKindLooksUpByStablePlanId() {
        assertEquals(DoctrineKind.ASSAULT, DoctrineKind.byId("assault"))
        assertEquals(DoctrineKind.SKIRMISH, DoctrineKind.byId("skirmish"))
        assertNull(DoctrineKind.byId("encircle"), "unknown plan ids resolve to null, not a bogus plan")
        assertEquals(DoctrineKind.ASSAULT.planId, BattleplanPresets.example(DoctrineKind.ASSAULT).id)
    }

    private fun slot(design: String, squadronId: String) = SpawnSlotConfig(
        designName = design,
        position = com.pandulapeter.kubriko.types.SceneOffset.Zero,
        teamId = "player",
        withAI = true,
        drawOrder = 10f,
        squadronId = squadronId,
        squadronRole = design,
    )
}
