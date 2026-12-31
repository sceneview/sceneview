package io.github.sceneview

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.google.android.filament.Box
import com.google.android.filament.LightManager
import com.google.android.filament.Scene
import com.google.android.filament.TransformManager
import com.google.android.filament.gltfio.FilamentAsset
import dev.romainguy.kotlin.math.Float3
import io.github.sceneview.loaders.EnvironmentLoader
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Transform
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.node.ModelNodeAfterDestroyTest.Companion.allocateWithoutJni
import io.github.sceneview.testing.HeadlessComposition
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/** What the transform declared on a [SceneScope] composable does to its node, frame by frame. */
@RunWith(RobolectricTestRunner::class)
@Config(
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [SceneScopeTransformTest.UnitBoxAsset::class, SceneScopeTransformTest.IdentityTransforms::class],
)
class SceneScopeTransformTest {

    private val engine = FilamentWithoutJni.engine()
    private val scope = SceneScope(
        engine = engine,
        modelLoader = allocateWithoutJni(ModelLoader::class.java),
        materialLoader = allocateWithoutJni(MaterialLoader::class.java),
        environmentLoader = allocateWithoutJni(EnvironmentLoader::class.java),
        _nodes = mutableStateListOf(),
    )
    private val node get() = scope._nodes.single()

    private var position by mutableStateOf(Position(1f, 2f, 3f))
    private var rotation by mutableStateOf(Rotation(0f))
    private var scale by mutableStateOf(Scale(1f))
    private var visible by mutableStateOf(true)

    private fun TestScope.composeNode() =
        HeadlessComposition(this) { scope.Node(position, rotation, scale, visible) }

    private fun TestScope.composeModel(centerOrigin: Position? = null): HeadlessComposition {
        val model = FilamentWithoutJni.modelInstance(engine)
        return HeadlessComposition(this) {
            scope.ModelNode(
                model, autoAnimate = false, centerOrigin = centerOrigin,
                position = position, rotation = rotation, scale = scale, isVisible = visible,
            )
        }
    }

    @Test
    @Config(shadows = [LightBuilder::class, IdentityTransforms::class])
    fun `a Compose light color reaches Filament in linear RGB and updates in place`() = runTest {
        var tint by mutableStateOf(Color.Red)
        val composition = HeadlessComposition(this) { scope.LightNode(color = tint) }
        val light = node
        assertNear(Float3(1f, 0f, 0f), LightBuilder.color)
        tint = Color(0x40808080)
        composition.frame()
        assertNear(Float3(0.21586f), LightBuilder.color)
        tint = Color.Unspecified
        composition.frame()
        assertNear(Float3(1f), LightBuilder.color)
        assertSame(light, node)
        composition.dispose()
    }

    @Test
    @Config(shadows = [LightBuilder::class, IdentityTransforms::class])
    fun `an unchanged light does not wake the scene on recomposition`() = runTest {
        val direction = Position(y = -1f)
        val composition = HeadlessComposition(this) {
            val value = visible
            scope.LightNode(LightManager.Type.DIRECTIONAL, 1000f, direction, nodeApply = { isVisible = value })
        }
        val scene = Scene::class.java.getDeclaredConstructor(Long::class.javaPrimitiveType)
            .apply { isAccessible = true }.newInstance(1L)
        val gate = FrameRateGate()
        SceneRenderInvalidators.register(scene, RenderInvalidator().also { it.attach(gate) })
        node.attachedScene = scene
        try {
            gate.shouldRender(false, 1L)
            visible = false
            composition.frame()
            assertFalse(gate.isDirty)
            direction.x = 1f
            visible = true
            composition.frame()
            assertTrue(gate.isDirty)
        } finally {
            SceneRenderInvalidators.unregister(scene)
            composition.dispose()
        }
    }

    @Suppress("UnusedParameter", "FunctionOnlyReturningConstant") // Robolectric mirrors the native signature.
    @Implements(LightManager::class)
    class LightBuilder {
        companion object {
            lateinit var color: Float3

            @JvmStatic
            @Implementation
            fun nSetColor(manager: Long, instance: Int, r: Float, g: Float, b: Float) {
                color = Float3(r, g, b)
            }

            @JvmStatic
            @Implementation
            fun nBuilderBuild(builder: Long, engine: Long, entity: Int) = true
        }
    }

    private fun gesture() {
        node.position = Position(9f)
        node.rotation = Rotation(y = 90f)
        node.scale = Scale(3f)
    }

    private fun assertTransform(position: Position, rotation: Rotation, scale: Scale) {
        assertNear(position, node.position)
        assertNear(rotation, node.rotation)
        assertNear(scale, node.scale)
    }

    /** A rotation is read back from a quaternion: not bit for bit. */
    private fun assertNear(expected: Float3, actual: Float3) =
        assertTrue("expected $expected but was $actual", expected.equals(actual, 1e-4f))

    private fun gestureSurvives(composition: HeadlessComposition) {
        assertTransform(Position(1f, 2f, 3f), Rotation(0f), Scale(1f))
        gesture()

        visible = false
        composition.frame()

        assertFalse("the recomposition reached the node", node.isVisible)
        assertTransform(Position(9f), Rotation(y = 90f), Scale(3f))
    }

    @Test
    fun `a gesture survives an unrelated recomposition of a node`() = runTest { gestureSurvives(composeNode()) }

    @Test
    fun `a gesture survives an unrelated recomposition of a model`() = runTest { gestureSurvives(composeModel()) }

    private fun changesArriveAlone(composition: HeadlessComposition) {
        gesture()
        rotation = Rotation(x = 45f)
        composition.frame()
        assertTransform(Position(9f), Rotation(x = 45f), Scale(3f))

        position = Position(5f)
        composition.frame()
        assertTransform(Position(5f), Rotation(x = 45f), Scale(3f))

        scale = Scale(2f)
        composition.frame()
        assertTransform(Position(5f), Rotation(x = 45f), Scale(2f))
    }

    @Test
    fun `a declared change reaches a node and leaves the rest of the gesture`() =
        runTest { changesArriveAlone(composeNode()) }

    @Test
    fun `a declared change reaches a model and leaves the rest of the gesture`() =
        runTest { changesArriveAlone(composeModel()) }

    @Test
    fun `vectors changed in place reach the node when it recomposes`() = runTest {
        val composition = composeNode()

        position.x = 8f
        rotation.y = 30f
        scale.z = 4f
        visible = false
        composition.frame()

        assertTransform(Position(8f, 2f, 3f), Rotation(y = 30f), Scale(1f, 1f, 4f))
    }

    @Test
    fun `the position of a model is where its centerOrigin point goes`() = runTest {
        // The unit box stands on its base: it is moved one half-extent up inside its node, which
        // the matrix given to Filament has and the node's own position and transform do not.
        val composition = composeModel(centerOrigin = Position(y = -1f))
        assertNear(Position(1f, 2f, 3f), node.position)
        assertNear(Position(1f, 2f, 3f), node.transform.position)
        assertNear(Position(1f, 3f, 3f), node.contentTransform.position)

        position = Position(5f)
        composition.frame()

        assertNear(Position(5f, 5f, 5f), node.position)
        assertNear(Position(5f, 6f, 5f), node.contentTransform.position)
    }

    /** An asset whose box is centred on the origin, with a half-extent of 1. */
    @Implements(FilamentAsset::class)
    class UnitBoxAsset {
        @Implementation
        fun getBoundingBox(): Box = Box(0f, 0f, 0f, 1f, 1f, 1f)
    }

    /** What Filament answers for a node nothing has moved: the identity, not a stub's zeros. */
    @Suppress("UnusedParameter") // Robolectric matches the shadowed signature.
    @Implements(TransformManager::class)
    class IdentityTransforms {
        @Implementation
        fun getTransform(instance: Int, out: FloatArray): FloatArray = Transform().toFloatArray().copyInto(out)

        @Implementation
        fun getWorldTransform(instance: Int, out: FloatArray): FloatArray = getTransform(instance, out)
    }
}
