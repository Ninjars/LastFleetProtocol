package jez.lastfleetprotocol.prototype.components.game.render.radar

import androidx.compose.ui.graphics.Color
import jez.lastfleetprotocol.prototype.ui.theme.BattleTheme

/**
 * The default radar palette: a modern tactical-display look — dark field with
 * crisp, high-contrast symbology. Friendly reads cyan, hostile reads red/amber,
 * neutral is a muted grey-white.
 *
 * Stateless data ([object]); the single bound [BattleTheme] for the game today.
 * Re-skinning the plot is a matter of binding a different [BattleTheme] (R3).
 */
object DefaultBattleTheme : BattleTheme {

    // --- Field ---
    override val fieldBackground: Color = Color(0xFF06090E)

    // --- Faction symbology ---
    override val friendly: Color = Color(0xFF36D6E7)
    override val hostile: Color = Color(0xFFFF4D52)
    override val neutral: Color = Color(0xFFB9C2CC)

    // --- Motion ---
    override val velocityVector: Color = Color(0xFF8FE9F2)
    override val shipTrail: Color = Color(0xFF6E7A86)

    // --- Projectiles ---
    override val projectileBlip: Color = Color(0xFFFFFFFF)
    // Dimmer tail start (was 0xCC alpha): a battle full of light-turret fire read
    // as overwhelming at the checkpoint, so trails are softer now. The overlay
    // dims/greys light projectiles further per-blip.
    override val projectileTrailStart: Color = Color(0x80FFE8A3)
    override val projectileTrailEnd: Color = Color(0x00FFE8A3)

    // --- Range rings ---
    override val rangeRing: Color = Color(0x4D4FA9B8)

    // --- Impact / loss event markers ---
    // Deflect now reads muted grey ("stopped at the armour" — a non-event), while
    // a penetration is the loud orange burst it used to wrongly give a deflection
    // (checkpoint legibility: a glance shouldn't look like a successful hit).
    override val eventRicochet: Color = Color(0xFFFFF1A8)
    override val eventDeflect: Color = Color(0xFF8E97A1)
    override val eventPenetrate: Color = Color(0xFFFF7A1F)
    override val eventShipLoss: Color = Color(0xFFFF2D2D)

    // --- Ship status decoration ---
    override val statusDamaged: Color = Color(0xFFFFB74D)
    override val statusDisabled: Color = Color(0xFF7C8893)

    // --- Stroke-weight scale (screen-space px) ---
    override val iconStrokeWidth: Float = 2f
    override val vectorStrokeWidth: Float = 1.5f
    override val trailStrokeWidth: Float = 1f
    override val ringStrokeWidth: Float = 1f
}
