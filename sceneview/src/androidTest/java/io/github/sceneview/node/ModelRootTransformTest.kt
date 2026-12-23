package io.github.sceneview.node

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Filament
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.FilamentInstance
import com.google.android.filament.gltfio.Gltfio
import com.google.android.filament.utils.Utils
import io.github.sceneview.createEglContext
import io.github.sceneview.createEngine
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Position
import io.github.sceneview.model.isDestroyed
import io.github.sceneview.safeDestroy
import io.github.sceneview.safeDestroyModel
import io.github.sceneview.sortTransformsIfUnsorted
import io.github.sceneview.utils.readBuffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A destroyed model leaves no transform for Filament to collect later.
 *
 * gltfio gives each instance root back to the `EntityManager` with its transform still in place.
 * Filament removed it a few frames after the destroy, compacting the `TransformManager` behind the
 * cached handles of every live node: in the demo, picking another model and then the Phoenix again
 * drew the bird a thousand times too small.
 *
 * The models to destroy are bare assets: `ModelLoader.destroyModel` waits for a texture still
 * decoding, and these tests need the destroy to happen on the spot.
 */
@RunWith(AndroidJUnit4::class)
class ModelRootTransformTest {

    private val context = InstrumentationRegistry.getInstrumentation().context
    private lateinit var engine: Engine
    private lateinit var loader: ModelLoader

    @Before
    fun setup() = onMain {
        Gltfio.init(); Filament.init(); Utils.init()
        engine = createEngine(createEglContext())
        loader = ModelLoader(engine, context)
    }

    @After
    fun teardown() = onMain {
        loader.destroy()
        engine.safeDestroy()
    }

    /** The failing sequence: a destroy, then frames that let Filament collect what it left. */
    @Test
    fun framesAfterADestroy_neverMoveALiveNodesHandle() = onMain {
        val other = asset()
        val node = ModelNode(loader.createModelInstance(FOX), autoAnimate = false)
        // Created last: the first entities a removal moves, ahead of the node's root.
        repeat(2) { node.addChildNode(Node(engine)) }
        val renderer = engine.createRenderer()
        val tm = engine.transformManager
        try {
            engine.sortTransformsIfUnsorted()
            node.transformInstance

            destroy(other)

            repeat(12) { frame ->
                engine.sortTransformsIfUnsorted()
                node.transformInstance // cached here, as by any node written during a frame
                node.modelInstance.animator.applyAnimation(0, frame * 0.05f)
                assertEquals("frame $frame", tm.getInstance(node.entity), node.transformInstance)
                val pose = Position(x = 1f + frame, y = -2f, z = 3f)
                node.position = pose
                val world = tm.getWorldTransform(tm.getInstance(node.entity), FloatArray(16))
                assertEquals("frame $frame: the position missed the root", pose.x, world[12], 1e-5f)
                renderer.skipFrame() // Filament's collection runs at the end of a frame, drawn or not
            }
        } finally {
            node.destroy()
            engine.destroyRenderer(renderer)
        }
    }

    @Test
    fun destroy_removesTheTransformOfEveryInstanceRoot() = onMain {
        val instances = arrayOfNulls<FilamentInstance>(2)
        val model = asset(instances)
        val roots = instances.map { it!!.root }
        val tm = engine.transformManager
        assertEquals("instrument check: one root per instance", 2, roots.toSet().size)
        assertTrue("instrument check: a live root has a transform", roots.all(tm::hasComponent))

        destroy(model)

        assertFalse("a root's transform outlived its model", roots.any(tm::hasComponent))
    }

    @Test
    fun destroy_keepsTheTransformOfAnAppEntityHoldingAPartOfTheModel() = onMain {
        val model = asset()
        val tm = engine.transformManager
        val holder = EntityManager.get().create()
        tm.create(holder)
        tm.setParent(tm.getInstance(model.entities.first()), tm.getInstance(holder))

        destroy(model)

        assertTrue("the app's own transform went with the model", tm.hasComponent(holder))
        tm.destroy(holder)
        EntityManager.get().destroy(holder)
    }

    /** gltfio accepts a count of 0; its asset has no instance to read a root from. */
    @Test
    fun destroy_acceptsAnAssetWithNoInstance() = onMain {
        destroy(asset(arrayOfNulls(0)))
    }

    private fun asset(instances: Array<FilamentInstance?> = arrayOfNulls(1)): FilamentAsset =
        checkNotNull(loader.assetLoader.createInstancedAsset(context.assets.readBuffer(FOX), instances))

    private fun destroy(model: FilamentAsset) {
        loader.assetLoader.safeDestroyModel(model)
        assertTrue("instrument check: the model must be destroyed by now", model.isDestroyed)
    }

    private fun onMain(block: () -> Unit) =
        InstrumentationRegistry.getInstrumentation().runOnMainSync(block)

    private companion object {
        const val FOX = "khronos_fox.glb"
    }
}
