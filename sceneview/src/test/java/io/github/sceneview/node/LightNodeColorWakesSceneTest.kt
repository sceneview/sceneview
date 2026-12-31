package io.github.sceneview.node

import com.google.android.filament.Engine
import io.github.sceneview.math.Color
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * `lightNode.color = …` asks for the frame that shows it, like every other light setter.
 *
 * [LightNode] overrides `color` to read it without an allocation, and its setter had lost the
 * `onComponentChanged()` of the one it replaces. Under render-on-demand a color set from a click
 * handler stayed invisible until something else woke the scene.
 *
 * Robolectric instruments the Filament package, so every native method returns zero: enough to
 * build a node and count what it asks for.
 */
@RunWith(RobolectricTestRunner::class)
@Config(instrumentedPackages = ["com.google.android.filament"])
class LightNodeColorWakesSceneTest {

    private lateinit var engine: Engine

    @Before
    fun createEngineWithoutJni() {
        val constructor = Engine::class.java.getDeclaredConstructor(
            Long::class.javaPrimitiveType,
            Engine.Config::class.java
        )
        constructor.isAccessible = true
        engine = constructor.newInstance(1L, null)
    }

    private class CountingLightNode(engine: Engine) : LightNode(engine, 1) {
        var changes = 0
        override fun onComponentChanged() {
            changes++
        }
    }

    @Test
    fun `setting the color asks for a frame`() {
        val light = CountingLightNode(engine)

        light.color = Color(1f, 0.8f, 0.6f)

        assertEquals(1, light.changes)
    }

    @Test
    fun `setting the intensity asks for a frame too`() {
        val light = CountingLightNode(engine)

        light.intensity = 50_000f

        assertEquals(1, light.changes)
    }
}
