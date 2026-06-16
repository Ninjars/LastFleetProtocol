package jez.lastfleetprotocol.prototype.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Single source of truth for every colour and stroke weight the radar plot draws.
 *
 * `BattleTheme` is pure data: plain `val`s, no `@Composable`, no logic. The radar
 * presentation layer (U3+) reads tokens exclusively from a bound `BattleTheme`
 * instance and never hard-codes a colour or stroke width. Because of this, swapping
 * the bound implementation (in `AppComponent`) re-skins the entire plot with no
 * draw-code change — a palette swap is a data-only change (origin requirement R3).
 *
 * Implementations should be stateless (typically an `object`). Colours are
 * [androidx.compose.ui.graphics.Color]; stroke widths are screen-space pixels
 * ([Float]).
 */
interface BattleTheme {

    // --- Field ---

    /** The plot field / background fill. */
    val fieldBackground: Color

    // --- Faction symbology ---

    /** Friendly faction symbology. */
    val friendly: Color

    /** Hostile faction symbology. */
    val hostile: Color

    /** Neutral / utility symbology. */
    val neutral: Color

    // --- Motion ---

    /** Ship velocity vector lines. */
    val velocityVector: Color

    /** Ship movement trail, newest sample. Fading toward transparent is the drawer's job. */
    val shipTrail: Color

    // --- Projectiles ---

    /** Projectile blip dot. */
    val projectileBlip: Color

    /** Projectile tail gradient, nearest the blip. */
    val projectileTrailStart: Color

    /** Projectile tail gradient, far end (typically transparent). */
    val projectileTrailEnd: Color

    // --- Range rings ---

    /** Turret-range rings. */
    val rangeRing: Color

    // --- Impact / loss event markers ---

    /** Impact marker: ricochet. */
    val eventRicochet: Color

    /** Impact marker: deflection. */
    val eventDeflect: Color

    /** Impact marker: penetration. */
    val eventPenetrate: Color

    /** Ship-loss marker. */
    val eventShipLoss: Color

    // --- Ship status decoration ---

    /** Damaged-ship decoration. */
    val statusDamaged: Color

    /** Disabled / drifting (LiftFailed) decoration. */
    val statusDisabled: Color

    // --- Stroke-weight scale (screen-space px) ---

    /** Stroke width for ship icons. */
    val iconStrokeWidth: Float

    /** Stroke width for velocity vectors. */
    val vectorStrokeWidth: Float

    /** Stroke width for ship trails. */
    val trailStrokeWidth: Float

    /** Stroke width for range rings. */
    val ringStrokeWidth: Float
}
