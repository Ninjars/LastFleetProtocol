package jez.lastfleetprotocol.prototype.components.game.render.radar

import androidx.compose.ui.graphics.Color
import jez.lastfleetprotocol.prototype.ui.theme.BattleTheme
import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * A second, throwaway palette used only by this test. Every token is a DISTINCT
 * phosphor-green-ish value — none may coincide with [DefaultBattleTheme]. This
 * is what lets the test prove the "swap changes everything" property of R3.
 */
private object PhosphorGreenTheme : BattleTheme {
    override val fieldBackground: Color = Color(0xFF001100)
    override val friendly: Color = Color(0xFF33FF66)
    override val hostile: Color = Color(0xFF9CFF33)
    override val neutral: Color = Color(0xFF66CC66)
    override val velocityVector: Color = Color(0xFF7FFF7F)
    override val shipTrail: Color = Color(0xFF227722)
    override val projectileBlip: Color = Color(0xFFCCFFCC)
    override val projectileTrailStart: Color = Color(0xCC55FF55)
    override val projectileTrailEnd: Color = Color(0x0055FF55)
    override val rangeRing: Color = Color(0x4D33AA33)
    override val eventRicochet: Color = Color(0xFFDDFFAA)
    override val eventDeflect: Color = Color(0xFFAAFF44)
    override val eventPenetrate: Color = Color(0xFFEFFFE0)
    override val eventShipLoss: Color = Color(0xFF44FF00)
    override val statusDamaged: Color = Color(0xFF88FF22)
    override val statusDisabled: Color = Color(0xFF338833)
    override val iconStrokeWidth: Float = 3f
    override val vectorStrokeWidth: Float = 2.5f
    override val trailStrokeWidth: Float = 2f
    override val ringStrokeWidth: Float = 1.5f
}

class DefaultBattleThemeTest {

    /**
     * Every token accessor on [BattleTheme]. Adding a token to the interface
     * without adding it here is a compile-safe omission, but the test below is
     * future-proofed by enumeration: any token whose value is left equal across
     * the two palettes will fail [paletteSwapChangesEveryToken]. New tokens
     * should be added to this list AND given a distinct phosphor value.
     */
    private val accessors: List<Pair<String, (BattleTheme) -> Any>> = listOf(
        "fieldBackground" to { it.fieldBackground },
        "friendly" to { it.friendly },
        "hostile" to { it.hostile },
        "neutral" to { it.neutral },
        "velocityVector" to { it.velocityVector },
        "shipTrail" to { it.shipTrail },
        "projectileBlip" to { it.projectileBlip },
        "projectileTrailStart" to { it.projectileTrailStart },
        "projectileTrailEnd" to { it.projectileTrailEnd },
        "rangeRing" to { it.rangeRing },
        "eventRicochet" to { it.eventRicochet },
        "eventDeflect" to { it.eventDeflect },
        "eventPenetrate" to { it.eventPenetrate },
        "eventShipLoss" to { it.eventShipLoss },
        "statusDamaged" to { it.statusDamaged },
        "statusDisabled" to { it.statusDisabled },
        "iconStrokeWidth" to { it.iconStrokeWidth },
        "vectorStrokeWidth" to { it.vectorStrokeWidth },
        "trailStrokeWidth" to { it.trailStrokeWidth },
        "ringStrokeWidth" to { it.ringStrokeWidth },
    )

    @Test
    fun paletteSwapChangesEveryToken() {
        for ((name, accessor) in accessors) {
            assertNotEquals(
                accessor(DefaultBattleTheme),
                accessor(PhosphorGreenTheme),
                "Token '$name' is identical across the two palettes; a palette swap " +
                    "must change every radar token (R3).",
            )
        }
    }

    @Test
    fun accessorListIsNonEmpty() {
        assertTrue(accessors.isNotEmpty(), "Token accessor list must enumerate the theme tokens.")
    }
}
