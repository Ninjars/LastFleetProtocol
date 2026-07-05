package jez.lastfleetprotocol.prototype.components.gamecore.scenarios

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The preset → JSON → preset round trip that underpins U3's "same file drives a harness battle
 * *and* loads in-game": if [ScenarioJson] faithfully reproduces a preset [Scenario] through
 * encode/decode, then a harness fed the encoded file simulates the identical composition the
 * game would launch from that same file. Format faithfulness is asserted here (pure, no engine);
 * the engine-side "it actually simulates" half is `:features:game:impl`'s ScenarioInputTest.
 */
class ScenarioPresetsTest {

    @Test
    fun everyPresetRoundTripsThroughScenarioJson() {
        for (scenario in ScenarioPresets.ALL) {
            val decoded = ScenarioJson.decode(scenario.name, ScenarioJson.encode(scenario))
            assertEquals(scenario, decoded, "preset '${scenario.name}' must survive a JSON round trip")
        }
    }

    @Test
    fun presetsWrapTheCanonicalSlotSources() {
        // The presets must carry the SLOTS single-source-of-truth verbatim — no re-authored
        // layout that could drift from what the game and the parity tests pin.
        assertEquals(DemoScenarioPreset.SLOTS, ScenarioPresets.DEMO.slots)
        assertEquals(CommandPhase2Preset.SLOTS, ScenarioPresets.COMMAND_PHASE_2.slots)
    }

    @Test
    fun decodeRejectsLegacyVersionAtTheLoadBoundary() {
        // A file one version behind current must fail loudly, not silently mis-parse.
        val legacy = """{"name":"old","formatVersion":1,"slots":[],"terrain":[]}"""
        try {
            ScenarioJson.decode("old.json", legacy)
            throw AssertionError("expected ScenarioLoadError for a legacy formatVersion")
        } catch (e: ScenarioLoadError.UnsupportedFormat) {
            assertEquals(1, e.actualVersion)
            assertEquals(Scenario.CURRENT_VERSION, e.supportedVersion)
        }
    }
}
