package io.github.sceneview

import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sceneview.core.splat.SplatCloud
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.model.Model
import io.github.sceneview.node.CubeNode
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.Node
import io.github.sceneview.node.ShadowGroundNode
import io.github.sceneview.node.SplatNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What the ground of `SceneStage.Studio` counts as an object, and the level it lies at: the boxes
 * the camera frames, splat scans included. The pictures are those of `DefaultLookRenderTest`.
 */
@RunWith(AndroidJUnit4::class)
class StageGroundTest {

    @get:Rule
    val rule = EngineTestRule()

    private val grounds = mutableListOf<StageGround>()
    private val nodes = mutableListOf<Node>()

    @After
    fun tearDown() = onMain {
        grounds.forEach { it.destroy() }
        nodes.forEach { it.destroy() }
    }

    /** The shadows the stage lays under [content], from the first object to the last. */
    private fun shadowsUnder(vararg content: Node): List<Node> {
        val added = mutableListOf<Node>()
        val ground = StageGround(
            rule.engine, rule.materialLoader, rule.modelLoader::textureProgress, dark = false,
            addNode = { added += it }, removeNode = { added -= it }, requestRender = {},
        )
        grounds += ground
        ground.follow(content.toList())
        return added.filter { it.isVisible }
    }

    /** A block of splats 2 m high, 1 m wide and deep, that stands 3 m to the right in its file. */
    private fun scan(scaleToUnits: Float?, centerOrigin: Position?): SplatNode {
        val side = 10
        val count = side * side * side
        val positions = FloatArray(count * 3)
        for (i in 0 until count) {
            positions[3 * i] = 2.5f + i % side / (side - 1f)
            positions[3 * i + 1] = 2f * (i / side % side) / (side - 1f)
            positions[3 * i + 2] = i / (side * side) / (side - 1f) - 0.5f
        }
        val cloud = SplatCloud(
            count = count,
            positions = positions,
            scales = FloatArray(count * 3) { 0.001f },
            rotations = FloatArray(count * 4) { if (it % 4 == 3) 1f else 0f },
            colors = FloatArray(count * 3) { 0.5f },
            opacities = FloatArray(count) { 0.9f },
        )
        return SplatNode(rule.materialLoader, cloud, scaleToUnits = scaleToUnits, centerOrigin = centerOrigin)
            .also { nodes += it }
    }

    private fun cube(y: Float) = CubeNode(rule.engine, size = Size(0.4f)).apply {
        position = Position(y = y)
        nodes += this
    }

    @Test
    fun aScanGivenASizeStandsOnItsShadow() = onMain {
        val scan = scan(scaleToUnits = 1f, centerOrigin = Position(0f, -1f, 0f))
        scan.position = Position(x = 1f, y = 0.5f)

        val shadow = shadowsUnder(scan).single()

        assertEquals("under its middle, x", 1f, shadow.worldPosition.x, NEAR)
        assertEquals("under its middle, z", 0f, shadow.worldPosition.z, NEAR)
        assertEquals("at its foot", 0.5f, shadow.worldPosition.y, NEAR)
        // Half a metre wide once it is one metre high.
        assertEquals("as wide as it is", 0.5f * StageLook.glowReach, shadow.scale.x, NEAR)
    }

    @Test
    fun theGroundLiesUnderTheLowestObjectWhichMayBeAScan() = onMain {
        val scan = scan(scaleToUnits = 1f, centerOrigin = Position(0f, -1f, 0f))
        val shadows = shadowsUnder(cube(y = 0.7f), scan)

        assertEquals(2, shadows.size)
        shadows.forEach { assertEquals("the level of the ground", 0f, it.worldPosition.y, NEAR) }
    }

    @Test
    fun aScanLeftAsItsFileHasItDoesNotCount() = onMain {
        val scan = scan(scaleToUnits = null, centerOrigin = null)
        assertTrue("alone it has no shadow", shadowsUnder(scan).isEmpty())

        val shadow = shadowsUnder(cube(y = 0.7f), scan).single()
        assertEquals("the ground is the cube's", 0.5f, shadow.worldPosition.y, NEAR)
    }

    @Test
    fun aGroundOfTheAppIsNotAnObject() = onMain {
        val ground = ShadowGroundNode(rule.engine, rule.materialLoader, Size(4f, 0f, 4f)).also { nodes += it }

        val shadow = shadowsUnder(cube(y = 0.2f), ground).single()

        assertEquals("the ground is under the cube", 0f, shadow.worldPosition.y, NEAR)
    }

    @Test
    fun aSceneAtRestWakesNobodyUntilItsNextFrame() = runBlocking {
        val scan = withContext(Dispatchers.Main) {
            scan(scaleToUnits = 1f, centerOrigin = Position(0f, -1f, 0f)).also { shadowsUnder(it) }
        }
        val ground = grounds.last()
        val job = launch(AndroidUiDispatcher.Main) { ground.keepSilhouettes() }
        try {
            val asleep = looksOnceAsleep(ground)
            assertNotNull("a scene at rest is still looked at", asleep)

            withContext(Dispatchers.Main) { ground.follow(listOf(scan)) }

            val awake = withTimeoutOrNull(10_000) { while (ground.looks == asleep) delay(50) }
            assertNotNull("a frame wakes it", awake)
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun twoMissingTexturesAreCheckedIndependentlyAndDoNotKeepTheGroundAwake() = runBlocking {
        val checked = mutableSetOf<Model>()
        val ground = withContext(Dispatchers.Main) {
            val models = List(2) {
                ModelNode(rule.modelLoader.createModelInstance("unit_cube_1m.glb")).also { nodes += it }
            }
            StageGround(
                rule.engine, rule.materialLoader, textureProgress = { checked += it; 0f },
                dark = false, addNode = {}, removeNode = {},
                requestRender = { error("Waiting for textures should not request frames") },
            ).also {
                grounds += it
                it.follow(models)
            }
        }
        val job = launch(AndroidUiDispatcher.Main) { ground.keepSilhouettes() }
        try {
            assertNotNull("polling a missing texture", looksOnceAsleep(ground))
            withContext(Dispatchers.Main) {
                assertEquals("the first load blocked the second", 2, checked.size)
            }
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun aSceneEmptiedBeforeItSettlesSleepsToo() = runBlocking {
        val ground = withContext(Dispatchers.Main) {
            val model = ModelNode(rule.modelLoader.createModelInstance("unit_cube_1m.glb"))
            assertEquals("the model has its shadow", 1, shadowsUnder(model).size)
            // What the stage does when the last object leaves: nothing is framed any more.
            grounds.last().hide()
            model.destroy()
            grounds.last()
        }
        val job = launch(AndroidUiDispatcher.Main) { ground.keepSilhouettes() }
        try {
            assertNotNull("an empty scene is still looked at", looksOnceAsleep(ground))
        } finally {
            job.cancelAndJoin()
        }
    }

    /** How often [ground] looked at its objects once it left them alone for a second, or null. */
    private suspend fun looksOnceAsleep(ground: StageGround): Int? = withTimeoutOrNull(15_000) {
        var looks = 0
        while (looks == 0 || looks != ground.looks) {
            looks = ground.looks
            delay(1_000)
        }
        looks
    }

    private companion object {
        const val NEAR = 0.02f
    }
}
