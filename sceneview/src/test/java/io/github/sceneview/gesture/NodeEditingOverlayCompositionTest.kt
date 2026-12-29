package io.github.sceneview.gesture

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.google.android.filament.Camera
import com.google.android.filament.View
import com.google.android.filament.Viewport
import io.github.sceneview.SceneScopeTransformTest
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.node.Node
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34], instrumentedPackages = ["com.google.android.filament"],
    shadows = [
        NodeEditingOverlayCompositionTest.PanningCamera::class,
        SceneScopeTransformTest.IdentityTransforms::class,
    ],
)
class NodeEditingOverlayCompositionTest {
    @get:Rule(order = 0)
    val registerActivity = object : ExternalResource() {
        override fun before() {
            val context = RuntimeEnvironment.getApplication()
            shadowOf(context.packageManager).addActivityIfNotPresent(
                ComponentName(context.packageName, ComponentActivity::class.java.name),
            )
        }
    }

    @get:Rule(order = 1)
    val compose = createComposeRule()

    @Test
    fun `camera motion alone does not recompose the selection or the active badges`() {
        val node = Node(FilamentWithoutJni.engine())
        val feedback = NodeEditingFeedbackState(node)
        val view = View.wrap(1L).apply {
            camera = Camera.wrap(1L)
            viewport = Viewport(0, 0, 200, 200)
        }
        val pan = Shadow.extract<PanningCamera>(view.camera)
        compose.mainClock.autoAdvance = false
        compose.setContent { NodeEditingOverlay(feedback, view, Modifier.size(200.dp), selected = true) }
        compose.mainClock.advanceTimeBy(64)
        compose.waitForIdle()

        // Count changes in the composition itself. A SideEffect in the parent would
        // miss a restart of just the overlay.
        val recomposer = Recomposer.runningRecomposers.value.single()
        fun panWithoutRecomposing() {
            val before = recomposer.changeCount
            val start = pan.frames
            repeat(6) { compose.mainClock.advanceTimeByFrame() }
            compose.waitForIdle()
            assertEquals("Camera projections", 6, pan.frames - start)
            assertEquals("Recompositions during the pan", 0L, recomposer.changeCount - before)
        }

        panWithoutRecomposing()
        val beforeEdit = recomposer.changeCount
        compose.runOnIdle {
            feedback.onEditingBegin(node, NodeEditingKind.Rotate)
            feedback.onEditingBegin(node, NodeEditingKind.Scale)
        }
        compose.mainClock.advanceTimeBy(64)
        val angle = compose.onNodeWithContentDescription("Rotation 0 degrees")
        val scale = compose.onNodeWithContentDescription("Scale 100 percent")
        val angleX = angle.fetchSemanticsNode().boundsInRoot.center.x
        val scaleX = scale.fetchSemanticsNode().boundsInRoot.center.x
        assertTrue("Showing the badges must register a change", recomposer.changeCount > beforeEdit)
        panWithoutRecomposing()
        assertTrue(angle.fetchSemanticsNode().boundsInRoot.center.x > angleX)
        assertTrue(scale.fetchSemanticsNode().boundsInRoot.center.x > scaleX)

        compose.runOnIdle { pan.behind = true }
        compose.mainClock.advanceTimeBy(64)
        angle.assertDoesNotExist()
        scale.assertDoesNotExist()
    }

    @Test
    fun `the badges stay on the object in a right-to-left language`() {
        val node = Node(FilamentWithoutJni.engine())
        val feedback = NodeEditingFeedbackState(node)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Column {
                for (direction in LayoutDirection.entries) CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    // One camera each: it pans by the same step every frame.
                    val view = remember {
                        View.wrap(1L).apply { camera = Camera.wrap(1L); viewport = Viewport(0, 0, 200, 200) }
                    }
                    NodeEditingOverlay(feedback, view, Modifier.size(200.dp))
                }
            }
        }
        compose.runOnIdle {
            feedback.onEditingBegin(node, NodeEditingKind.Rotate)
            feedback.onEditingBegin(node, NodeEditingKind.Scale)
        }
        compose.mainClock.advanceTimeBy(200)

        for (badge in listOf("Rotation 0 degrees", "Scale 100 percent")) {
            val (ltr, rtl) = compose.onAllNodesWithContentDescription(badge).fetchSemanticsNodes()
                .map { it.boundsInRoot.center.x }
            assertTrue("$badge is right of the middle", ltr > 105f)
            assertEquals(badge, ltr, rtl, 0.5f)
        }
    }

    @Implements(Camera::class)
    class PanningCamera {
        var frames = 0
        var behind = false

        @Implementation fun getScaling(out: DoubleArray) = out.apply { fill(1.0) }
        @Implementation fun getViewMatrix(out: DoubleArray) = identity(out).apply { this[12] = ++frames * 0.02 }
        @Implementation fun getCullingProjectionMatrix(out: DoubleArray) =
            identity(out).apply { if (behind) this[15] = -1.0 }

        private fun identity(out: DoubleArray) = out.apply { for (i in 0..15 step 5) this[i] = 1.0 }
    }
}
