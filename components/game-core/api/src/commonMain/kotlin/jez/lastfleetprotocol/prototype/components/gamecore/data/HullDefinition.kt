package jez.lastfleetprotocol.prototype.components.gamecore.data

import com.pandulapeter.kubriko.types.SceneOffset

/**
 * Defines the ship hull polygon and its armour.
 * Vertices are relative to ship center; PolygonCollisionMask will auto-generate convex hull.
 *
 * [canonicalVertices] is the same polygon reconciled into the canonical ship-local frame
 * (Phase 3 / U4, KTD3) — the faithful, uniform-scaled hull that module `bounds` and armour segments
 * share. It is the precise inner-hull gate (U7): a projectile that clears the broad-phase class
 * rectangle but lands outside this polygon flies through unaffected. Defaults empty for fixtures /
 * pre-U7 configs that don't reconcile geometry.
 */
data class HullDefinition(
    val vertices: List<SceneOffset>,
    val armour: ArmourStats,
    val mass: Float,
    val canonicalVertices: List<SceneOffset> = emptyList(),
)
