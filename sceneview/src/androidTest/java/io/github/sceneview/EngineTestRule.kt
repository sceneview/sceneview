package io.github.sceneview

import android.os.Looper
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.filament.Engine
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import org.junit.rules.ExternalResource

/**
 * Runs [block] on the main thread, where every Filament call must run, and waits for it.
 * `runOnMainSync` refuses a caller that is already there: then [block] runs in place.
 */
internal fun onMain(block: () -> Unit) {
    if (Looper.myLooper() == Looper.getMainLooper()) block()
    else InstrumentationRegistry.getInstrumentation().runOnMainSync(block)
}

/**
 * A Filament [engine] per test, without a swap chain: created before the test's `@Before`, destroyed
 * after its `@After`, on the main thread.
 *
 * A loader is created by its first reader, who must be on the main thread, and destroyed just before
 * the engine.
 */
class EngineTestRule : ExternalResource() {

    lateinit var engine: Engine
        private set

    private val context get() = InstrumentationRegistry.getInstrumentation().context

    private val lazyModelLoader = lazy { ModelLoader(engine, context) }
    val modelLoader: ModelLoader by lazyModelLoader

    private val lazyMaterialLoader = lazy { MaterialLoader(engine, context) }
    val materialLoader: MaterialLoader by lazyMaterialLoader

    override fun before() = onMain { engine = createEngine(createEglContext()) }

    override fun after() = onMain {
        if (lazyModelLoader.isInitialized()) modelLoader.destroy()
        if (lazyMaterialLoader.isInitialized()) materialLoader.destroy()
        engine.safeDestroy()
    }
}
