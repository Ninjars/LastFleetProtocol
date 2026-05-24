package jez.lastfleetprotocol.prototype.components.shipbuilder.canvas

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.PlacedHullPiece
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.PlacedItem
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.PlacedKeel
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.PlacedModule
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.PlacedTurret
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.SlotCategory
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.SlotDefinition
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val ROTATE_HANDLE_OFFSET = 20f
private const val ROTATE_HANDLE_RADIUS = 4f

/**
 * Build a [Path] from a polygon's vertices, applying position, rotation, and mirror
 * transforms, then converting to screen space.
 */
private fun buildPolygonPath(
    vertices: List<SceneOffset>,
    posX: Float,
    posY: Float,
    rotation: Float,
    mirrorX: Boolean,
    mirrorY: Boolean,
    canvasState: CanvasState,
): Path {
    val mx = if (mirrorX) -1f else 1f
    val my = if (mirrorY) -1f else 1f
    val cosR = cos(rotation)
    val sinR = sin(rotation)

    val path = Path()
    for (i in vertices.indices) {
        val vx = vertices[i].x.raw * mx
        val vy = vertices[i].y.raw * my
        val rx = vx * cosR - vy * sinR
        val ry = vx * sinR + vy * cosR
        val screen = canvasState.worldToScreen(Offset(posX + rx, posY + ry))
        if (i == 0) path.moveTo(screen.x, screen.y) else path.lineTo(screen.x, screen.y)
    }
    path.close()
    return path
}

/**
 * Draw a hull piece polygon outline on the canvas.
 */
fun DrawScope.drawHullPiece(
    piece: PlacedHullPiece,
    vertices: List<SceneOffset>,
    isSelected: Boolean,
    canvasState: CanvasState,
    alpha: Float = 1f,
) {
    if (vertices.isEmpty()) return
    val path = buildPolygonPath(
        vertices, piece.position.x.raw, piece.position.y.raw,
        piece.rotation.normalized, piece.mirrorX, piece.mirrorY, canvasState,
    )
    drawPath(path, Color.Cyan.copy(alpha = 0.2f * alpha))
    drawPath(
        path,
        if (isSelected) Color.Cyan.copy(alpha = alpha) else Color.Cyan.copy(alpha = 0.6f * alpha),
        style = Stroke(width = if (isSelected) 3f else 1.5f),
    )
}

fun DrawScope.drawKeelPiece(
    piece: PlacedKeel,
    vertices: List<SceneOffset>,
    isSelected: Boolean,
    canvasState: CanvasState,
    alpha: Float = 1f,
) {
    if (vertices.isEmpty()) return
    val path = buildPolygonPath(
        vertices, piece.position.x.raw, piece.position.y.raw,
        piece.rotation.normalized, piece.mirrorX, piece.mirrorY, canvasState,
    )
    drawPath(path, Color.Magenta.copy(alpha = 0.14f * alpha))
    drawPath(
        path,
        if (isSelected) Color.Magenta.copy(alpha = alpha) else Color.Magenta.copy(alpha = 0.58f * alpha),
        style = Stroke(width = if (isSelected) 3f else 1.5f),
    )
}

fun DrawScope.drawSlot(
    parent: PlacedItem,
    slot: SlotDefinition,
    isSelected: Boolean,
    isOccupied: Boolean,
    canvasState: CanvasState,
    alpha: Float = 1f,
) {
    if (slot.vertices.isEmpty()) return
    val categoryColor = slot.category.color
    val path = buildPolygonPath(
        slot.vertices,
        parent.position.x.raw,
        parent.position.y.raw,
        parent.rotation.normalized,
        parent.mirrorX,
        parent.mirrorY,
        canvasState,
    )
    val fillAlpha = when {
        isSelected -> 0.42f
        isOccupied -> 0.28f
        else -> 0.14f
    } * alpha
    val strokeAlpha = if (isSelected) 1f else 0.72f
    drawPath(path, categoryColor.copy(alpha = fillAlpha))
    drawPath(
        path,
        categoryColor.copy(alpha = strokeAlpha * alpha),
        style = Stroke(width = if (isSelected) 3f else 1.25f),
    )

    val center = transformedCentroid(slot.vertices, parent, canvasState)
    drawSlotCategoryMarker(slot.category, center, categoryColor.copy(alpha = alpha), canvasState)
    if (isOccupied) {
        drawCircle(
            color = Color.White.copy(alpha = 0.9f * alpha),
            radius = 2.2f * canvasState.zoom.coerceIn(0.7f, 1.8f),
            center = center,
        )
    }

    val mount = slot.weaponMount
    if (slot.category == SlotCategory.WEAPON && mount != null) {
        val mountPoint = transformLocalPoint(mount.mountPoint, parent, canvasState)
        val facing = parent.rotation.normalized + mount.defaultFacing
        val lineLength = 10f * canvasState.zoom
        val facingEnd = Offset(
            mountPoint.x + cos(facing) * lineLength,
            mountPoint.y + sin(facing) * lineLength,
        )
        drawCircle(categoryColor.copy(alpha = 0.85f * alpha), 2.5f * canvasState.zoom, mountPoint)
        drawLine(categoryColor.copy(alpha = 0.9f * alpha), mountPoint, facingEnd, 1.5f)
        val minArc = mount.minArc
        val maxArc = mount.maxArc
        if (isSelected && minArc != null && maxArc != null) {
            drawWeaponArc(
                mountPoint = mountPoint,
                minAngle = parent.rotation.normalized + minArc,
                maxAngle = parent.rotation.normalized + maxArc,
                color = categoryColor.copy(alpha = alpha),
                canvasState = canvasState,
            )
        }
    }
}

private fun DrawScope.drawWeaponArc(
    mountPoint: Offset,
    minAngle: Float,
    maxAngle: Float,
    color: Color,
    canvasState: CanvasState,
) {
    val radius = 18f * canvasState.zoom.coerceIn(0.7f, 1.8f)
    val startDegrees = minAngle.toDegrees()
    val sweepDegrees = sweepDegrees(minAngle, maxAngle)
    drawArc(
        color = color.copy(alpha = 0.18f),
        startAngle = startDegrees,
        sweepAngle = sweepDegrees,
        useCenter = true,
        topLeft = Offset(mountPoint.x - radius, mountPoint.y - radius),
        size = Size(radius * 2f, radius * 2f),
    )
    drawArc(
        color = color.copy(alpha = 0.92f),
        startAngle = startDegrees,
        sweepAngle = sweepDegrees,
        useCenter = false,
        topLeft = Offset(mountPoint.x - radius, mountPoint.y - radius),
        size = Size(radius * 2f, radius * 2f),
        style = Stroke(width = 1.4f),
    )
    drawLine(
        color = color.copy(alpha = 0.7f),
        start = mountPoint,
        end = Offset(
            mountPoint.x + cos(minAngle) * radius,
            mountPoint.y + sin(minAngle) * radius,
        ),
        strokeWidth = 1f,
    )
    drawLine(
        color = color.copy(alpha = 0.7f),
        start = mountPoint,
        end = Offset(
            mountPoint.x + cos(maxAngle) * radius,
            mountPoint.y + sin(maxAngle) * radius,
        ),
        strokeWidth = 1f,
    )
}

private fun Float.toDegrees(): Float = (this * 180f / PI.toFloat())

private fun sweepDegrees(
    minAngle: Float,
    maxAngle: Float,
): Float {
    var sweep = (maxAngle - minAngle).toDegrees()
    while (sweep < 0f) sweep += 360f
    while (sweep > 360f) sweep -= 360f
    return sweep
}

/**
 * Draw a module on the canvas using its polygon vertices.
 * If [isInvalid], renders with a red tint to indicate placement outside hull bounds.
 */
fun DrawScope.drawModule(
    module: PlacedModule,
    vertices: List<SceneOffset>,
    isSelected: Boolean,
    isInvalid: Boolean = false,
    canvasState: CanvasState,
    alpha: Float = 1f,
) {
    val baseColor = if (isInvalid) Color.Red else Color.Yellow
    val fillAlpha = (if (isSelected) 0.6f else 0.4f) * alpha
    val strokeColor =
        if (isSelected) baseColor.copy(alpha = alpha) else baseColor.copy(alpha = 0.7f * alpha)
    val strokeWidth = if (isSelected) 2f else 1f

    if (vertices.isNotEmpty()) {
        val path = buildPolygonPath(
            vertices, module.position.x.raw, module.position.y.raw,
            module.rotation.normalized, module.mirrorX, module.mirrorY, canvasState,
        )
        drawPath(path, baseColor.copy(alpha = fillAlpha))
        drawPath(path, strokeColor, style = Stroke(width = strokeWidth))
    } else {
        // Fallback: simple square for definitions without vertices
        val screenPos =
            canvasState.worldToScreen(Offset(module.position.x.raw, module.position.y.raw))
        val halfSize = 5f * canvasState.zoom
        drawRect(
            baseColor.copy(alpha = fillAlpha),
            Offset(screenPos.x - halfSize, screenPos.y - halfSize),
            androidx.compose.ui.geometry.Size(halfSize * 2, halfSize * 2)
        )
        drawRect(
            strokeColor,
            Offset(screenPos.x - halfSize, screenPos.y - halfSize),
            androidx.compose.ui.geometry.Size(halfSize * 2, halfSize * 2),
            style = Stroke(width = strokeWidth)
        )
    }
}

/**
 * Draw a turret on the canvas using its polygon vertices, with a direction indicator.
 * If [isInvalid], renders with a magenta tint.
 */
fun DrawScope.drawTurret(
    turret: PlacedTurret,
    vertices: List<SceneOffset>,
    isSelected: Boolean,
    isInvalid: Boolean = false,
    canvasState: CanvasState,
    alpha: Float = 1f,
) {
    val baseColor = if (isInvalid) Color.Magenta else Color.Red
    val fillAlpha = (if (isSelected) 0.6f else 0.4f) * alpha
    val strokeColor =
        if (isSelected) baseColor.copy(alpha = alpha) else baseColor.copy(alpha = 0.7f * alpha)
    val strokeWidth = if (isSelected) 2f else 1f

    val pos = Offset(turret.position.x.raw, turret.position.y.raw)
    val screenPos = canvasState.worldToScreen(pos)

    if (vertices.isNotEmpty()) {
        val path = buildPolygonPath(
            vertices, pos.x, pos.y,
            turret.rotation.normalized, turret.mirrorX, turret.mirrorY, canvasState,
        )
        drawPath(path, baseColor.copy(alpha = fillAlpha))
        drawPath(path, strokeColor, style = Stroke(width = strokeWidth))
    } else {
        // Fallback: simple circle
        val radius = 4f * canvasState.zoom
        drawCircle(baseColor.copy(alpha = fillAlpha), radius, screenPos)
        drawCircle(strokeColor, radius, screenPos, style = Stroke(width = strokeWidth))
    }

    // Direction indicator line (apply mirror to facing direction)
    val rotation = turret.rotation.normalized
    val dirX = if (turret.mirrorY) -1f else 1f
    val dirY = if (turret.mirrorX) -1f else 1f
    val indicatorLen = 8f * canvasState.zoom
    val dirEnd = Offset(
        screenPos.x + (cos(rotation) * dirX) * indicatorLen,
        screenPos.y + (sin(rotation) * dirY) * indicatorLen,
    )
    drawLine(strokeColor, screenPos, dirEnd, strokeWidth)
}

private val SlotCategory.color: Color
    get() = when (this) {
        SlotCategory.POWER -> Color(0xFFFFD54F)
        SlotCategory.PROPULSION -> Color(0xFF4DD0E1)
        SlotCategory.COMMAND -> Color(0xFFA5D6A7)
        SlotCategory.WEAPON -> Color(0xFFFF8A80)
    }

private fun DrawScope.drawSlotCategoryMarker(
    category: SlotCategory,
    center: Offset,
    color: Color,
    canvasState: CanvasState,
) {
    val r = 4.5f * canvasState.zoom.coerceIn(0.7f, 1.6f)
    when (category) {
        SlotCategory.POWER -> {
            drawCircle(color.copy(alpha = 0.22f), r, center)
            drawCircle(color, r, center, style = Stroke(width = 1.2f))
        }
        SlotCategory.PROPULSION -> {
            val path = Path().apply {
                moveTo(center.x + r, center.y)
                lineTo(center.x - r, center.y - r)
                lineTo(center.x - r, center.y + r)
                close()
            }
            drawPath(path, color.copy(alpha = 0.22f))
            drawPath(path, color, style = Stroke(width = 1.2f))
        }
        SlotCategory.COMMAND -> {
            drawRect(
                color.copy(alpha = 0.22f),
                topLeft = Offset(center.x - r, center.y - r),
                size = androidx.compose.ui.geometry.Size(r * 2f, r * 2f),
            )
            drawRect(
                color,
                topLeft = Offset(center.x - r, center.y - r),
                size = androidx.compose.ui.geometry.Size(r * 2f, r * 2f),
                style = Stroke(width = 1.2f),
            )
        }
        SlotCategory.WEAPON -> {
            drawLine(color, Offset(center.x - r, center.y), Offset(center.x + r, center.y), 1.4f)
            drawLine(color, Offset(center.x, center.y - r), Offset(center.x, center.y + r), 1.4f)
        }
    }
}

private fun transformedCentroid(
    vertices: List<SceneOffset>,
    parent: PlacedItem,
    canvasState: CanvasState,
): Offset {
    if (vertices.isEmpty()) return canvasState.worldToScreen(Offset(parent.position.x.raw, parent.position.y.raw))
    val local = SceneOffset(
        x = (vertices.sumOf { it.x.raw.toDouble() }.toFloat() / vertices.size).sceneUnit,
        y = (vertices.sumOf { it.y.raw.toDouble() }.toFloat() / vertices.size).sceneUnit,
    )
    return transformLocalPoint(local, parent, canvasState)
}

private fun transformLocalPoint(
    point: SceneOffset,
    parent: PlacedItem,
    canvasState: CanvasState,
): Offset {
    var x = point.x.raw
    var y = point.y.raw
    if (parent.mirrorX) x = -x
    if (parent.mirrorY) y = -y
    val rotation = parent.rotation.normalized
    val rx = x * cos(rotation) - y * sin(rotation)
    val ry = x * sin(rotation) + y * cos(rotation)
    return canvasState.worldToScreen(
        Offset(parent.position.x.raw + rx, parent.position.y.raw + ry)
    )
}

/**
 * Draw the free-rotate handle for a selected item.
 * Returns the screen-space center of the handle for hit testing.
 */
fun DrawScope.drawRotateHandle(
    itemWorldPos: Offset,
    itemRotation: Float,
    canvasState: CanvasState,
): Offset {
    val handleWorldX = itemWorldPos.x + cos(itemRotation) * ROTATE_HANDLE_OFFSET
    val handleWorldY = itemWorldPos.y + sin(itemRotation) * ROTATE_HANDLE_OFFSET
    val handleScreen = canvasState.worldToScreen(Offset(handleWorldX, handleWorldY))
    val handleRadius = ROTATE_HANDLE_RADIUS * canvasState.zoom

    drawCircle(Color.White.copy(alpha = 0.3f), handleRadius, handleScreen)
    drawCircle(Color.White, handleRadius, handleScreen, style = Stroke(width = 1.5f))

    val itemScreen = canvasState.worldToScreen(itemWorldPos)
    drawLine(Color.White.copy(alpha = 0.5f), itemScreen, handleScreen, 1f)

    return handleScreen
}

private const val VERTEX_HANDLE_RADIUS = 5f
private const val SELECTED_VERTEX_HANDLE_RADIUS = 7f

/**
 * Draw the in-progress creation polygon: edges, closing line, and vertex handles.
 * Red edges when concave, green when convex.
 */
fun DrawScope.drawCreationPolygon(
    vertices: List<Offset>,
    selectedVertexIndex: Int?,
    isConvex: Boolean,
    canvasState: CanvasState,
) {
    if (vertices.isEmpty()) return

    val edgeColor = if (isConvex) Color.Green else Color.Red

    if (vertices.size >= 2) {
        val path = Path()
        val firstScreen = canvasState.worldToScreen(vertices[0])
        path.moveTo(firstScreen.x, firstScreen.y)
        for (i in 1 until vertices.size) {
            val screen = canvasState.worldToScreen(vertices[i])
            path.lineTo(screen.x, screen.y)
        }
        path.close()
        drawPath(path, edgeColor.copy(alpha = 0.1f))
        drawPath(path, edgeColor.copy(alpha = 0.8f), style = Stroke(width = 2f))
    }

    for (i in vertices.indices) {
        val screenPos = canvasState.worldToScreen(vertices[i])
        if (i == selectedVertexIndex) {
            drawCircle(
                Color.White,
                SELECTED_VERTEX_HANDLE_RADIUS * canvasState.zoom.coerceIn(0.5f, 2f),
                screenPos,
            )
        } else {
            val radius = VERTEX_HANDLE_RADIUS * canvasState.zoom.coerceIn(0.5f, 2f)
            drawCircle(Color.Cyan.copy(alpha = 0.3f), radius, screenPos)
            drawCircle(Color.Cyan, radius, screenPos, style = Stroke(width = 1.5f))
        }
    }
}
