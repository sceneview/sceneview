package io.github.sceneview

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.filament.Engine
import com.google.android.filament.Filament
import com.google.android.filament.View
import com.google.android.filament.gltfio.Gltfio
import com.google.android.filament.utils.Utils
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * `View.applyRenderQuality` on a real Filament View: a new preset overwrites the user's tweaks, and
 * no preset touches `colorGrading` (#1078). No test of this module checks that `SceneView` applies a
 * preset once per change, and not at every recomposition.
 *
 * Not a Compose test: Compose's test runner uses a thread Filament has not adopted, where its JNI
 * calls abort (`This thread has not been adopted`).
 */
@RunWith(AndroidJUnit4::class)
class RenderQualityComposeTest {

    private lateinit var engine: Engine
    private lateinit var view: View

    @Before
    fun setup() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            Gltfio.init(); Filament.init(); Utils.init()
            val eglContext = createEglContext()
            engine = createEngine(eglContext)
            view = createView(engine)
        }
    }

    @After
    fun teardown() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            engine.destroyView(view)
            engine.safeDestroy()
        }
    }

    @Test
    fun renderQualityChangeReappliesPreset() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            // Initial application.
            view.applyRenderQuality(RenderQuality.Default)
            assertEquals(0.1f, view.bloomOptions.strength, 1e-4f)

            // User tweak before the preset switch.
            view.bloomOptions = view.bloomOptions.apply { strength = 0.4f }

            // Compose's LaunchedEffect(view, renderQuality) sees the key change
            // (Default → Cinematic) and re-fires the block.
            view.applyRenderQuality(RenderQuality.Cinematic)

            // Cinematic preset writes bloom.strength = 0.15f — the user's 0.4f is
            // expected to be clobbered here (documented in RenderQuality.kt:84-87).
            assertEquals(
                "Cinematic preset must overwrite bloom.strength = 0.15f on key change",
                0.15f, view.bloomOptions.strength, 1e-4f
            )

            // Switching back to Default re-applies the Default preset (0.1f).
            view.applyRenderQuality(RenderQuality.Performance)
            // Performance disables bloom — the field is still readable as the preset's
            // strength but bloom.enabled flips to false. Assert the enabled flag here
            // because Performance treats strength as don't-care.
            assertTrue(
                "Performance preset must disable bloom",
                !view.bloomOptions.enabled
            )
        }
    }

    /** [createView] sets a grading, so a preset that cleared it would be seen here (#1078). */
    @Test
    fun renderQualityPreset_doesNotTouchColorGrading() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val before = view.colorGrading
            view.applyRenderQuality(RenderQuality.Default)
            assertEquals(
                "applyDefault() must not modify view.colorGrading — see #1078 " +
                    "reproduction recipe (user-set custom grading must survive).",
                before, view.colorGrading
            )
            view.applyRenderQuality(RenderQuality.Cinematic)
            assertEquals(
                "applyCinematic() must not modify view.colorGrading either.",
                before, view.colorGrading
            )
            view.applyRenderQuality(RenderQuality.Performance)
            assertEquals(
                "applyPerformance() must not modify view.colorGrading either.",
                before, view.colorGrading
            )
        }
    }
}
