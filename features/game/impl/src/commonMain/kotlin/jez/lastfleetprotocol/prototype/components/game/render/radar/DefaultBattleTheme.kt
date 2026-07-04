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
    // A hot white-gold flash for a cook-off — reads as a bright internal explosion, distinct from
    // the orange penetration burst and the red ship-loss starburst.
    override val eventVolatile: Color = Color(0xFFFFE64A)

    // --- Ship status decoration ---
    override val statusDamaged: Color = Color(0xFFFFB74D)
    override val statusDisabled: Color = Color(0xFF7C8893)

    // --- Module-status icon strip (R12): yellow → red → dark-red capability ramp ---
    override val moduleStatusDamaged: Color = Color(0xFFFFD54F)
    override val moduleStatusDisabled: Color = Color(0xFFFF5630)
    override val moduleStatusDestroyed: Color = Color(0xFF8B1A1A)

    // --- Command layer: squadron order / state symbology (Phase 2, Unit 8) ---
    // Idle is a bright, slightly warm accent (reads as "needs direction"); Held is the same
    // hue family but distinctly dimmed (calm, "parked on purpose") — the load-bearing
    // idle ≠ hold contrast (R17). Reposition/Committed/lock use the existing tactical
    // palette so the command layer sits coherently over the Phase-1 plot.
    override val commandIdleRing: Color = Color(0xFFFFE08A)
    override val commandHeldRing: Color = Color(0x80B9A36A)
    override val commandReposition: Color = Color(0xFF9BD7FF)
    override val commandCommitted: Color = Color(0xFFFFC04D)
    override val commandFocusLock: Color = Color(0xCCFF6E6E)
    override val commandSelection: Color = Color(0xFFFFFFFF)
    override val commandIdlePulse: Color = Color(0xFFFFE08A)
    override val commandReticle: Color = Color(0xCCFFFFFF)

    // --- Stroke-weight scale (screen-space px) ---
    override val iconStrokeWidth: Float = 2f
    override val vectorStrokeWidth: Float = 1.5f
    override val trailStrokeWidth: Float = 1f
    override val ringStrokeWidth: Float = 1f
    override val commandRingStrokeWidth: Float = 2f
    override val commandSelectionStrokeWidth: Float = 2.5f
}
