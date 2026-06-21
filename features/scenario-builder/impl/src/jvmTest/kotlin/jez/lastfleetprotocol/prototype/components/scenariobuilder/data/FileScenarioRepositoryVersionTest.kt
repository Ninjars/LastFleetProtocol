package jez.lastfleetprotocol.prototype.components.scenariobuilder.data

import jez.lastfleetprotocol.prototype.utils.deleteFile
import jez.lastfleetprotocol.prototype.utils.saveFile
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * A1 regression: a legacy v1 scenario file must degrade to `null` at the load boundary
 * (the repository contract is "null = not found / unreadable"), NOT throw an uncaught
 * [jez.lastfleetprotocol.prototype.components.gamecore.scenarios.ScenarioLoadError] up
 * through `ScenarioBuilderVM.load`. Exercises the real file-IO round-trip (the documented
 * way this repository is tested) and cleans up after itself.
 */
class FileScenarioRepositoryVersionTest {

    private val repo = FileScenarioRepository()
    private val savedFiles = mutableListOf<String>()

    @AfterTest
    fun cleanup() {
        for (name in savedFiles) deleteFile("scenarios", "$name.json")
    }

    @Test
    fun loadOfLegacyV1Scenario_returnsNullNotThrows() {
        val name = "a1-legacy-v1-${System.nanoTime()}"
        savedFiles += name
        // A minimal but well-formed scenario JSON with a legacy formatVersion=1.
        val legacyV1Json = """
            {
              "name": "$name",
              "formatVersion": 1,
              "slots": [],
              "terrain": []
            }
        """.trimIndent()
        saveFile("scenarios", "$name.json", legacyV1Json)

        // Must NOT throw — graceful null per the repository contract.
        val loaded = repo.load(name)
        assertNull(loaded, "legacy v1 scenario must load as null, not throw")
    }

    @Test
    fun loadOfCurrentVersionScenario_stillRoundTrips() {
        val name = "a1-current-v2-${System.nanoTime()}"
        savedFiles += name
        val currentJson = """
            {
              "name": "$name",
              "formatVersion": 2,
              "slots": [],
              "terrain": []
            }
        """.trimIndent()
        saveFile("scenarios", "$name.json", currentJson)

        val loaded = repo.load(name)
        assertNotNull(loaded, "a current-version scenario must still load")
    }
}
