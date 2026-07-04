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

    /** Volatile cook-off / cascade detonation marker — a loud internal blast, distinct from a hit. */
    val eventVolatile: Color

    // --- Ship status decoration ---

    /** Damaged-ship decoration. */
    val statusDamaged: Color

    /** Disabled / drifting (Withdrawing) decoration. */
    val statusDisabled: Color

    // --- Module-status icon strip (Phase 3, Unit 8 / R12) ---
    // The per-module capability ramp drawn under a blip: yellow -> red -> dark-red as a module
    // goes damaged -> disabled -> destroyed. A healthy module draws nothing (impaired-only strip).

    /** A module is hurt but still functional (DamageState.DAMAGED). */
    val moduleStatusDamaged: Color

    /** A module is offline but not gone (DamageState.DISABLED). */
    val moduleStatusDisabled: Color

    /** A module is destroyed for good (DamageState.DESTROYED). */
    val moduleStatusDestroyed: Color

    // --- Command layer: squadron order / state symbology (Phase 2, Unit 8) ---

    /**
     * Idle / awaiting-orders squadron ring — the hollow, **brighter** accent that reads as
     * "needs direction". Must contrast clearly with [commandHeldRing] (R17 idle ≠ hold).
     */
    val commandIdleRing: Color

    /**
     * Explicit-Hold squadron ring — a **dim**, calm accent ("parked on purpose"). Deliberately
     * muted relative to [commandIdleRing] so a held squadron does not read as needing attention.
     */
    val commandHeldRing: Color

    /** Repositioning squadron ring + the dashed intent vector / arrowhead to its destination. */
    val commandReposition: Color

    /** Committed squadron bold/filled ring + posture glyph + range tag. */
    val commandCommitted: Color

    /** Focus-fire lock-line drawn from a committed squadron to its designated target. */
    val commandFocusLock: Color

    /**
     * Selection bracket around the selected squadron — a **neutral** accent (not faction
     * cyan/red) so "selected" reads instantly against unselected-but-active squadrons.
     */
    val commandSelection: Color

    /** The into-Idle completion pulse (one-shot, on order completion) — fades over its TTL. */
    val commandIdlePulse: Color

    /** Awaiting-point ghost destination reticle drawn at the cursor / last touch. */
    val commandReticle: Color

    // --- Stroke-weight scale (screen-space px) ---

    /** Stroke width for ship icons. */
    val iconStrokeWidth: Float

    /** Stroke width for velocity vectors. */
    val vectorStrokeWidth: Float

    /** Stroke width for ship trails. */
    val trailStrokeWidth: Float

    /** Stroke width for range rings. */
    val ringStrokeWidth: Float

    /** Stroke width for squadron command rings (idle/held/reposition/committed outlines). */
    val commandRingStrokeWidth: Float

    /** Stroke width for the selection bracket (heavier than the command ring). */
    val commandSelectionStrokeWidth: Float
}
