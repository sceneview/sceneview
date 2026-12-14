package io.github.sceneview

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composition
import androidx.compose.runtime.PausableComposition
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.SideEffect
import com.google.android.filament.Engine
import com.google.android.filament.Scene
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.testing.ShadowFilamentEngine
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.Shadows.shadowOf
import android.os.Looper
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
@Config(
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [RememberSceneLifecycleTest.RecordingEngine::class],
)
class RememberSceneLifecycleTest {
    private val engine = FilamentWithoutJni.engine()
    private val recording = Shadow.extract<RecordingEngine>(engine)

    @Test
    fun `cancelling before apply releases the created scene once`() = runTest {
        val recomposer = Recomposer(backgroundScope.coroutineContext)
        val composition = PausableComposition(NoNodes(), recomposer)
        var applied = false
        val pending = composition.setPausableContent {
            rememberScene(engine)
            SideEffect { applied = true }
        }
        try {
            assertTrue(pending.resume { false })
            assertEquals(1, recording.created.size)
            assertTrue(recording.destroyed.isEmpty())
            pending.cancel()
            assertFalse(applied)
            assertEquals(recording.created, recording.destroyed)
        } finally {
            composition.dispose()
            recomposer.cancel()
        }
        assertEquals(recording.created, recording.destroyed)
    }

    @Test
    fun `cancelling off the main thread releases on the main thread`() = runTest {
        val recomposer = Recomposer(backgroundScope.coroutineContext)
        val composition = PausableComposition(NoNodes(), recomposer)
        val pending = composition.setPausableContent { rememberScene(engine) }
        try {
            assertTrue(pending.resume { false })
            assertEquals(1, recording.created.size)
            thread { pending.cancel() }.join()
            // Filament is main-thread only: nothing is destroyed until the main looper runs.
            assertTrue(recording.destroyed.isEmpty())
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(recording.created, recording.destroyed)
            assertEquals(listOf(Looper.getMainLooper().thread), recording.destroyThreads)
        } finally {
            composition.dispose()
            recomposer.cancel()
        }
    }

    @Test
    fun `closing an applied composition releases the created scene once`() = runTest {
        val recomposer = Recomposer(backgroundScope.coroutineContext)
        val composition = Composition(NoNodes(), recomposer)
        try {
            composition.setContent { rememberScene(engine) }
            assertEquals(1, recording.created.size)
            assertTrue(recording.destroyed.isEmpty())
        } finally {
            composition.dispose()
            recomposer.cancel()
        }
        assertEquals(recording.created, recording.destroyed)
    }

    @Implements(Engine::class)
    class RecordingEngine : ShadowFilamentEngine() {
        val created = mutableListOf<Scene>()
        val destroyed = mutableListOf<Scene>()
        val destroyThreads = mutableListOf<Thread>()

        @Implementation
        fun createScene(): Scene = Scene.wrap(created.size + 1L).also { created += it }

        @Implementation
        fun destroyScene(scene: Scene) {
            destroyed += scene
            destroyThreads += Thread.currentThread()
        }
    }

    private class NoNodes : AbstractApplier<Unit>(Unit) {
        override fun insertTopDown(index: Int, instance: Unit) = Unit
        override fun insertBottomUp(index: Int, instance: Unit) = Unit
        override fun remove(index: Int, count: Int) = Unit
        override fun move(from: Int, to: Int, count: Int) = Unit
        override fun onClear() = Unit
    }
}
