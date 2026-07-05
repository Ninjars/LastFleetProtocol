package jez.lastfleetprotocol.prototype.components.gamecore.scenarios

import kotlinx.serialization.json.Json

/**
 * The **one** JSON codec for [Scenario]. The scenario builder's file repository, the sim
 * harness, and any future tool all route through this object so a harness battle is loaded
 * from the *same* serialized form as an in-game battle — R3 (scenario parity): "no parallel
 * format that can drift".
 *
 * [format] intentionally matches `FileScenarioRepository`'s historical config byte-for-byte
 * (`prettyPrint = true`, `ignoreUnknownKeys = true`, default `encodeDefaults = false`), so
 * folding the repository onto this codec is a pure dedup with zero change to on-disk bytes
 * (R7). `ignoreUnknownKeys` is the forward-compat hinge: a newer field decodes cleanly on an
 * older reader; breaking changes are gated instead by [Scenario.formatVersion] at the load
 * boundary (see [decode]).
 */
object ScenarioJson {

    val format: Json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    /** Serialize [scenario] to the canonical JSON string (pretty-printed). */
    fun encode(scenario: Scenario): String =
        format.encodeToString(Scenario.serializer(), scenario)

    /**
     * Decode [content] and enforce the supported [Scenario.formatVersion] at the read site —
     * a legacy/unknown version throws [ScenarioLoadError.UnsupportedFormat] rather than being
     * silently mis-parsed (mirrors `ShipDesign.requireSupportedVersion`). Callers that must
     * degrade to "not found" (e.g. the file repository) catch it; the harness lets it surface.
     *
     * @param source human-readable origin (file name / path) for the error message.
     */
    fun decode(source: String, content: String): Scenario =
        format.decodeFromString(Scenario.serializer(), content).requireSupportedVersion(source)
}
