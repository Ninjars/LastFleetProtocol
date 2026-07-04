package jez.lastfleetprotocol.prototype.components.game.render.radar

import androidx.compose.ui.graphics.Color
import jez.lastfleetprotocol.prototype.ui.theme.BattleTheme
import kotlin.test.Test
import kotlin.test.assertNotEquals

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
    override val eventVolatile: Color = Color(0xFFEAFF7A)
    override val statusDamaged: Color = Color(0xFF88FF22)
    override val statusDisabled: Color = Color(0xFF338833)
    override val moduleStatusDamaged: Color = Color(0xFFCCFF66)
    override val moduleStatusDisabled: Color = Color(0xFF66DD33)
    override val moduleStatusDestroyed: Color = Color(0xFF2E6B14)
    override val commandIdleRing: Color = Color(0xFFBBFF77)
    override val commandHeldRing: Color = Color(0x803C6622)
    override val commandReposition: Color = Color(0xFF77FFAA)
    override val commandCommitted: Color = Color(0xFFCCFF55)
    override val commandFocusLock: Color = Color(0xCC99FF44)
    override val commandSelection: Color = Color(0xFFEFFFE7)
    override val commandIdlePulse: Color = Color(0xFFDDFF99)
    override val commandReticle: Color = Color(0xCCEFFFE0)
    override val iconStrokeWidth: Float = 3f
    override val vectorStrokeWidth: Float = 2.5f
    override val trailStrokeWidth: Float = 2f
    override val ringStrokeWidth: Float = 1.5f
    override val commandRingStrokeWidth: Float = 3.5f
    override val commandSelectionStrokeWidth: Float = 4f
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
        "eventVolatile" to { it.eventVolatile },
        "statusDamaged" to { it.statusDamaged },
        "statusDisabled" to { it.statusDisabled },
        "moduleStatusDamaged" to { it.moduleStatusDamaged },
        "moduleStatusDisabled" to { it.moduleStatusDisabled },
        "moduleStatusDestroyed" to { it.moduleStatusDestroyed },
        "commandIdleRing" to { it.commandIdleRing },
        "commandHeldRing" to { it.commandHeldRing },
        "commandReposition" to { it.commandReposition },
        "commandCommitted" to { it.commandCommitted },
        "commandFocusLock" to { it.commandFocusLock },
        "commandSelection" to { it.commandSelection },
        "commandIdlePulse" to { it.commandIdlePulse },
        "commandReticle" to { it.commandReticle },
        "iconStrokeWidth" to { it.iconStrokeWidth },
        "vectorStrokeWidth" to { it.vectorStrokeWidth },
        "trailStrokeWidth" to { it.trailStrokeWidth },
        "ringStrokeWidth" to { it.ringStrokeWidth },
        "commandRingStrokeWidth" to { it.commandRingStrokeWidth },
        "commandSelectionStrokeWidth" to { it.commandSelectionStrokeWidth },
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
}
