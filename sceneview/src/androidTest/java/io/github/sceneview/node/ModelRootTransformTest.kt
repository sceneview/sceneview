package io.github.sceneview.node

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Filament
import com.google.android.filament.gltfio.Gltfio
import com.google.android.filament.utils.Utils
import io.github.sceneview.createEglContext
import io.github.sceneview.createEngine
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.model.model
import io.github.sceneview.safeDestroy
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
 */
@RunWith(AndroidJUnit4::class)
class ModelRootTransformTest {

    private lateinit var engine: Engine
    private var modelLoader: ModelLoader? = null

    @Before
    fun setup() = onMain {
        Gltfio.init(); Filament.init(); Utils.init()
        engine = createEngine(createEglContext())
        modelLoader = ModelLoader(engine, InstrumentationRegistry.getInstrumentation().context)
    }

    @After
    fun teardown() = onMain {
        modelLoader?.destroy()
        engine.safeDestroy()
    }

    @Test
    fun destroyModel_removesTheTransformOfEveryInstanceRoot() = onMain {
        val loader = modelLoader!!
        val instances = loader.createInstancedModel("khronos_fox.glb", 2)
        val roots = instances.map { it.root }
        val tm = engine.transformManager
        assertEquals("instrument check: one root per instance", 2, roots.toSet().size)
        assertTrue("instrument check: a live root has a transform", roots.all(tm::hasComponent))

        loader.destroyModel(instances.first().model)

        assertFalse("a root's transform outlived its model", roots.any(tm::hasComponent))
    }

    @Test
    fun destroyModel_keepsTheTransformOfAnAppEntityHoldingAPartOfIt() = onMain {
        val loader = modelLoader!!
        val model = loader.createModel("khronos_fox.glb")
        val tm = engine.transformManager
        val holder = EntityManager.get().create()
        tm.create(holder)
        tm.setParent(tm.getInstance(model.entities.first()), tm.getInstance(holder))

        loader.destroyModel(model)

        assertTrue("the app's own transform went with the model", tm.hasComponent(holder))
        tm.destroy(holder)
        EntityManager.get().destroy(holder)
    }

    private fun onMain(block: () -> Unit) =
        InstrumentationRegistry.getInstrumentation().runOnMainSync(block)
}
