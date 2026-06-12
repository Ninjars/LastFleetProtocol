package jez.lastfleetprotocol.prototype.components.game.render.radar

import androidx.compose.ui.geometry.Offset
import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.Scale
import com.pandulapeter.kubriko.types.SceneOffset
import kotlin.test.Test
import kotlin.test.assertEquals

class RadarProjectionTest {

    private val viewportCenter = Offset(400f, 300f)

    private fun scene(x: Float, y: Float) = SceneOffset(x.sceneUnit, y.sceneUnit)

    @Test
    fun shipAtCameraCentreDrawsAtViewportCentre() {
        val position = scene(1234f, -567f)
        val screen = worldToScreen(
            worldPosition = position,
            cameraPosition = position,
            scaleFactor = Scale(0.5f, 0.5f),
            viewportCenter = viewportCenter,
        )
        assertEquals(viewportCenter, screen)
    }

    @Test
    fun panningTheCameraMovesThePlot() {
        val ship = scene(100f, 100f)
        val before = worldToScreen(ship, scene(0f, 0f), Scale(1f, 1f), viewportCenter)
        val after = worldToScreen(ship, scene(50f, -20f), Scale(1f, 1f), viewportCenter)
        assertEquals(before.x - 50f, after.x)
        assertEquals(before.y + 20f, after.y)
    }

    @Test
    fun panInvariance_movingShipAndCameraTogetherKeepsScreenPosition() {
        val a = worldToScreen(scene(100f, 200f), scene(80f, 180f), Scale(2f, 2f), viewportCenter)
        val b = worldToScreen(scene(600f, -300f), scene(580f, -320f), Scale(2f, 2f), viewportCenter)
        assertEquals(a, b)
    }

    @Test
    fun zoomScalesDistanceFromViewportCentre() {
        val camera = scene(0f, 0f)
        val ship = scene(10f, -10f)
        val atOne = worldToScreen(ship, camera, Scale(1f, 1f), viewportCenter)
        val atFour = worldToScreen(ship, camera, Scale(4f, 4f), viewportCenter)
        assertEquals((atOne.x - viewportCenter.x) * 4f, atFour.x - viewportCenter.x)
        assertEquals((atOne.y - viewportCenter.y) * 4f, atFour.y - viewportCenter.y)
    }
}
