package io.github.sceneview

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.filament.Engine
import com.google.android.filament.gltfio.Animator
import com.google.android.filament.gltfio.FilamentAsset
import io.github.sceneview.loaders.EnvironmentLoader
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.ModelNodeAfterDestroyTest
import io.github.sceneview.node.ModelNodeAfterDestroyTest.Companion.allocateWithoutJni
import io.github.sceneview.testing.HeadlessComposition
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/**
 * The [SceneScope.ModelNode] composable over a model the app destroyed.
 *
 * An app destroys a model (`ModelLoader.destroyModel` or `clear`) and a recomposition then reaches
 * the composable: a re-keyed `remember` builds a node over the destroyed model, and a changed
 * `animationName` starts an animation on it. Both used to throw from inside the library's own
 * composable — or, before the node checked its model, read freed memory.
 *
 * The composable runs in a bare [Composition] over a Filament without JNI (Robolectric): the
 * Compose UI test rule cannot host it, its dispatcher trips Filament's thread check.
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [
        ModelNodeAfterDestroyTest.RecordingAsset::class,
        ModelNodeAfterDestroyTest.RecordingAnimator::class,
    ]
)
class ModelNodeComposableAfterDestroyTest {

    private lateinit var engine: Engine

    @Before
    fun createEngineWithoutJni() {
        engine = FilamentWithoutJni.engine()
        ModelNodeAfterDestroyTest.nativeCalls.clear()
    }

    @Test
    fun `a destroyed model shows nothing and throws nothing`() = runTest {
        val destroyed = FilamentWithoutJni.modelInstance(engine).also { destroy(it) }
        val host = Host(this, engine, destroyed)

        assertTrue(host.scope._nodes.isEmpty())
        assertEquals(emptyList<String>(), ModelNodeAfterDestroyTest.nativeCalls)
    }

    @Test
    fun `a re-key onto a destroyed model removes the node`() = runTest {
        val host = Host(this, engine, FilamentWithoutJni.modelInstance(engine))
        val shown = host.scope._nodes.single() as ModelNode

        host.instance = FilamentWithoutJni.modelInstance(engine).also { destroy(it) }
        host.frame()

        assertTrue(host.scope._nodes.isEmpty())
        assertTrue(shown.isDestroyed)
    }

    @Test
    @Config(shadows = [TwoClips::class])
    fun `a name replaces all automatic clips once and null stops the named clip`() = runTest {
        val host = Host(this, engine, FilamentWithoutJni.modelInstance(engine), autoAnimate = true)
        val node = host.scope._nodes.single() as ModelNode
        assertEquals(setOf(0, 1), node.playingAnimations.keys)
        host.animation = "Walk"
        host.frame()
        assertEquals(setOf(1), node.playingAnimations.keys)
        host.animation = "Idle"
        host.frame()
        assertEquals(setOf(0), node.playingAnimations.keys)
        host.animation = null
        host.frame()
        assertTrue(node.playingAnimations.isEmpty())
    }

    @Test
    @Config(shadows = [TwoClips::class])
    fun `a speed change updates the named clip without restarting a stopped clip`() = runTest {
        val host = Host(this, engine, FilamentWithoutJni.modelInstance(engine), animation = "Walk")
        val node = host.scope._nodes.single() as ModelNode
        val walk = node.playingAnimations.getValue(1)
        for (speed in listOf(0f, -2f)) {
            host.speed = speed
            host.frame()
            assertSame(walk, node.playingAnimations[1])
            assertEquals(speed, walk.speed, 0f)
        }
        node.stopAnimation(1)
        host.speed = 1f
        host.frame()
        assertTrue(node.playingAnimations.isEmpty())
    }

    @Test
    @Config(shadows = [TwoClips::class])
    fun `a manual replay keeps its speed and stops with the name`() = runTest {
        val host = Host(this, engine, FilamentWithoutJni.modelInstance(engine), animation = "Walk")
        val node = host.scope._nodes.single() as ModelNode
        node.playAnimation(1, speed = 0.5f)
        val manual = node.playingAnimations.getValue(1)
        host.speed = 0f
        host.frame()
        assertEquals(0.5f, manual.speed, 0f)
        host.animation = null
        host.frame()
        assertEquals(emptySet<Int>(), node.playingAnimations.keys)
    }

    @Test
    @Config(shadows = [TwoClips::class])
    fun `a name leaves another clip the app started alone`() = runTest {
        val host = Host(this, engine, FilamentWithoutJni.modelInstance(engine), autoAnimate = true)
        val node = host.scope._nodes.single() as ModelNode
        node.playAnimation(0, speed = 0.5f)
        val manual = node.playingAnimations.getValue(0)
        host.animation = "Walk"
        host.frame()
        assertSame(manual, node.playingAnimations[0])
        assertEquals(setOf(0, 1), node.playingAnimations.keys)
    }

    @Suppress("FunctionOnlyReturningConstant")
    @Implements(Animator::class)
    class TwoClips {
        @Implementation fun getAnimationCount() = 2
        @Implementation fun getAnimationName(index: Int) = if (index == 0) "Idle" else "Walk"
    }

    @Test
    fun `a new animation name on a destroyed model starts nothing`() = runTest {
        val host = Host(this, engine, FilamentWithoutJni.modelInstance(engine), animation = "walk")
        val shown = host.scope._nodes.single() as ModelNode
        assertTrue(shown.playingAnimations.isNotEmpty())

        destroy(shown.modelInstance)
        ModelNodeAfterDestroyTest.nativeCalls.clear()
        host.animation = "run"
        host.frame()

        assertTrue(host.scope._nodes.isEmpty())
        assertEquals(emptyList<String>(), ModelNodeAfterDestroyTest.nativeCalls)
    }

    /** What `AssetLoader.destroyAsset` does to the Java side of the asset. */
    private fun destroy(instance: ModelInstance) {
        FilamentAsset::class.java.getDeclaredMethod("clearNativeObject")
            .apply { isAccessible = true }
            .invoke(instance.asset)
    }

    private class Host(
        test: TestScope,
        engine: Engine,
        instance: ModelInstance,
        animation: String? = null,
        autoAnimate: Boolean = false,
    ) {
        var instance by mutableStateOf(instance)
        var animation by mutableStateOf(animation)
        var speed by mutableStateOf(1f)
        val scope = SceneScope(
            engine = engine,
            modelLoader = allocateWithoutJni(ModelLoader::class.java),
            materialLoader = allocateWithoutJni(MaterialLoader::class.java),
            environmentLoader = allocateWithoutJni(EnvironmentLoader::class.java),
            _nodes = mutableStateListOf(),
        )

        private val composition = HeadlessComposition(test) {
            scope.ModelNode(
                modelInstance = this.instance,
                autoAnimate = autoAnimate,
                animationName = this.animation,
                animationSpeed = speed,
                scaleToUnits = null,
            )
        }

        fun frame() = composition.frame()
    }
}
