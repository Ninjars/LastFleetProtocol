package jez.lastfleetprotocol.prototype.components.scenariobuilder.data

import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.Scenario
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.ScenarioJson
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.ScenarioLoadError
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.ScenarioRepository
import jez.lastfleetprotocol.prototype.utils.deleteFile
import jez.lastfleetprotocol.prototype.utils.listFiles
import jez.lastfleetprotocol.prototype.utils.loadFile
import jez.lastfleetprotocol.prototype.utils.sanitizeFilenameStem
import jez.lastfleetprotocol.prototype.utils.saveFile
import me.tatarka.inject.annotations.Inject

private const val SCENARIOS_DIRECTORY = "scenarios"

/**
 * File-based implementation of [ScenarioRepository].
 * Saves scenarios as JSON files in the "scenarios" directory via platform [FileStorage].
 *
 * Sibling to `FileShipDesignRepository` — same `FileStorage` substrate, same
 * shared [sanitizeFilenameStem] helper, same null-on-decode-error pattern.
 *
 * Encode/decode go through the shared [ScenarioJson] codec so an in-game scenario and a sim
 * harness battle load from the *same* serialized form (R3 — no parallel format that can drift);
 * [ScenarioJson.format] matches this repository's historical config byte-for-byte, so the move
 * is a pure dedup.
 *
 * File-IO orchestration is exercised manually (and indirectly via the
 * scenario-builder UI's save/load flow) rather than in unit tests, matching
 * the precedent set by `FileShipDesignRepository`. The pure pieces — JSON
 * round-tripping and filename sanitisation — are covered in
 * `:components:game-core:api:ScenarioSerializationTest` and
 * `:components:shared:api:SanitisationTest` respectively.
 */
@Inject
class FileScenarioRepository : ScenarioRepository {

    override fun save(scenario: Scenario) {
        val fileName = sanitizeFilenameStem(scenario.name)
        val content = ScenarioJson.encode(scenario)
        saveFile(SCENARIOS_DIRECTORY, "$fileName.json", content)
    }

    override fun load(name: String): Scenario? {
        val fileName = sanitizeFilenameStem(name)
        val content = loadFile(SCENARIOS_DIRECTORY, "$fileName.json") ?: return null
        return try {
            // ScenarioJson.decode enforces the supported formatVersion at the load boundary: a
            // legacy formatVersion must NOT be silently mis-parsed against a stale schema. It
            // throws a ScenarioLoadError on mismatch; we honour the repository contract ("null =
            // not found / unreadable") by catching it below — but log loudly first so the
            // loud-reject intent (re-author required) is preserved in the dev log.
            ScenarioJson.decode(source = "$fileName.json", content = content)
        } catch (e: ScenarioLoadError) {
            // Unsupported / legacy formatVersion: log loudly, then degrade to "not found"
            // so the load boundary (ScenarioBuilderVM.load) never sees an uncaught throw.
            println("[scenario] rejecting unsupported scenario '$fileName.json': ${e.message}")
            null
        } catch (e: Exception) {
            // Malformed / undecodable JSON degrades to "not found" (precedent:
            // FileShipDesignRepository null-on-decode-error).
            null
        }
    }

    override fun listAll(): List<String> {
        return listFiles(SCENARIOS_DIRECTORY)
            .filter { it.endsWith(".json") }
            .map { it.removeSuffix(".json") }
    }

    override fun delete(name: String) {
        val fileName = sanitizeFilenameStem(name)
        deleteFile(SCENARIOS_DIRECTORY, "$fileName.json")
    }
}
