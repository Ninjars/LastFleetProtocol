package jez.lastfleetprotocol.prototype.components.gamecore.scenarios

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Unit 2: the scenario-data side of squadron grouping — `squadronId` / `squadronRole`
 * on [SpawnSlotConfig], the [Scenario.CURRENT_VERSION] bump (1 → 2), and the
 * load-boundary legacy rejection ([requireSupportedVersion]).
 */
class ScenarioSquadronParseTests {

    private val json = Json { prettyPrint = false; ignoreUnknownKeys = true }

    private fun slot(
        design: String,
        team: String,
        squadronId: String?,
        role: String? = null,
    ) = SpawnSlotConfig(
        designName = design,
        position = SceneOffset(0f.sceneUnit, 0f.sceneUnit),
        teamId = team,
        withAI = true,
        drawOrder = 10f,
        squadronId = squadronId,
        squadronRole = role,
    )

    @Test
    fun currentVersionIsTwo() {
        assertEquals(2, Scenario.CURRENT_VERSION)
    }

    @Test
    fun squadronFieldsDefaultToNull() {
        val s = SpawnSlotConfig(
            designName = "enemy_light",
            position = SceneOffset(0f.sceneUnit, 0f.sceneUnit),
            teamId = "player",
            withAI = true,
            drawOrder = 10f,
        )
        assertNull(s.squadronId)
        assertNull(s.squadronRole)
    }

    @Test
    fun twoSquadronsPerSideRoundTripAndKeyByStableId() {
        val original = Scenario(
            name = "two-squadrons-per-side",
            slots = listOf(
                slot("enemy_light", "player", "player-alpha", "gunship"),
                slot("enemy_light", "player", "player-alpha", "gunship"),
                slot("enemy_heavy", "player", "player-bravo", "cruiser"),
                slot("enemy_light", "enemy", "enemy-alpha", "gunship"),
                slot("enemy_heavy", "enemy", "enemy-bravo", "cruiser"),
                slot("enemy_heavy", "enemy", "enemy-bravo", "cruiser"),
            ),
        )
        val decoded = json.decodeFromString(
            Scenario.serializer(),
            json.encodeToString(Scenario.serializer(), original),
        )
        assertEquals(original, decoded)

        // Both sides drawn from one model: each side has two distinct squadron ids.
        val grouped = decoded.slots.groupBy { it.squadronId }
        assertEquals(
            setOf("player-alpha", "player-bravo", "enemy-alpha", "enemy-bravo"),
            grouped.keys,
        )
        assertEquals(2, decoded.slots.count { it.squadronId == "player-alpha" })
        assertEquals(2, decoded.slots.count { it.squadronId == "enemy-bravo" })
        // Roles ride along by id.
        assertTrue(
            decoded.slots.filter { it.squadronId == "player-bravo" }.all { it.squadronRole == "cruiser" },
        )
    }

    @Test
    fun ungroupedSlotsRoundTripWithNullSquadron() {
        val original = Scenario(
            name = "mixed-grouping",
            slots = listOf(
                slot("enemy_light", "player", "player-alpha"),
                slot("enemy_light", "player", squadronId = null),
            ),
        )
        val decoded = json.decodeFromString(
            Scenario.serializer(),
            json.encodeToString(Scenario.serializer(), original),
        )
        assertEquals(original, decoded)
        assertEquals(1, decoded.slots.count { it.squadronId == null })
    }

    @Test
    fun currentVersionScenarioPassesTheLoadGuard() {
        val s = Scenario(name = "current")
        assertEquals(s, s.requireSupportedVersion(source = "current.json"))
    }

    @Test
    fun legacyFormatVersionIsRejectedAtLoadWithClearFailure() {
        val legacy = Scenario(name = "old-battle", formatVersion = 1)
        val error = assertFailsWith<ScenarioLoadError.UnsupportedFormat> {
            legacy.requireSupportedVersion(source = "old-battle.json")
        }
        assertEquals(1, error.actualVersion)
        assertEquals(Scenario.CURRENT_VERSION, error.supportedVersion)
        assertTrue(error.message?.contains("formatVersion=1") == true)
        assertTrue(error.message?.contains("old-battle.json") == true)
    }
}
