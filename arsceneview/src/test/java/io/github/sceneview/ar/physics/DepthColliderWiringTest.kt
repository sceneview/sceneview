package io.github.sceneview.ar.physics

import android.os.SystemClock
import io.github.sceneview.ar.node.HitResultNode
import io.github.sceneview.ar.node.PointCloudNode
import com.google.android.filament.Engine
import com.google.android.filament.IndexBuffer
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.VertexBuffer
import dev.romainguy.kotlin.math.Mat4
import io.github.sceneview.ar.SessionDependencyShadows
import io.github.sceneview.ar.node.DepthMeshNode
import io.github.sceneview.ar.node.DepthMeshSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/**
 * A collider built on a depth mesh keeps receiving the rebuilds of that mesh.
 *
 * `rememberDepthCollider` builds its mesh with `rememberDepthMesh`, whose `SideEffect` writes its
 * `onMeshRebuilt` parameter (`null` here) into the node after every composition. The collider used
 * to live in that same slot: the first composition removed it, `floorYAt` answered `null` for good,
 * and a ball dropped on a real table fell through to the static floor.
 *
 * `DepthColliderIngestTest` calls `ingestSnapshot` directly, so it never saw the wiring. This one
 * goes through the node: [DepthMeshNode.publish] is what a rebuild calls.
 *
 * Filament is instrumented, so its native methods return zero. The three shadows below give the
 * builders of the node's empty mesh a handle, which their Java side checks.
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    manifest = Config.NONE, sdk = [34],
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [
        SessionDependencyShadows.EngineHandles::class,
        SessionDependencyShadows.EntityHandles::class,
        DepthColliderWiringTest.VertexBuffers::class,
        DepthColliderWiringTest.IndexBuffers::class,
        DepthColliderWiringTest.Renderables::class,
    ],
)
class DepthColliderWiringTest {
    private val engine = Engine::class.java
        .getDeclaredConstructor(Long::class.javaPrimitiveType, Engine.Config::class.java)
        .apply { isAccessible = true }.newInstance(1L, null)

    /** A material for the node's mesh: without one it loads its default from the assets. */
    private val material = MaterialInstance::class.java
        .getDeclaredConstructor(Long::class.javaPrimitiveType)
        .apply { isAccessible = true }.newInstance(1L)

    @Test
    fun `node refresh intervals use elapsed time independent of the wall clock`() {
        val depth = object : DepthMeshNode(engine, materialInstance = material) {
            fun clock() = nowMs()
        }
        val cloud = object : PointCloudNode(engine, materialInstance = material) {
            fun clock() = nowMs()
        }
        val hit = object : HitResultNode(engine, { null }) {
            fun clock() = nowMs()
        }
        assertEquals(SystemClock.elapsedRealtime(), depth.clock())
        assertEquals(SystemClock.elapsedRealtime(), cloud.clock())
        assertEquals(SystemClock.elapsedRealtime(), hit.clock())
    }

    /** One triangle lying flat at [y], around the origin. */
    private fun floorAt(y: Float) = DepthMeshSnapshot(
        positions = floatArrayOf(-1f, y, -1f, 1f, y, -1f, 0f, y, 1f),
        indices = intArrayOf(0, 1, 2),
        width = 0,
        height = 0,
        worldTransform = Mat4.identity(),
        timestampMs = 0L,
    )

    @Test
    fun `the collider follows the mesh after rememberDepthMesh rewrites onMeshRebuilt`() {
        val mesh = DepthMeshNode(engine, materialInstance = material)
        val collider = DepthCollider(mesh)
        // What the `SideEffect` of `rememberDepthMesh` does once the composition is applied.
        mesh.onMeshRebuilt = null

        mesh.publish(floorAt(0.7f))

        val surface = collider.floorYAt(0f, 5f, 0f, radius = 0.05f)
        assertNotNull("the collider received no mesh", surface)
        assertEquals(0.7f, surface!!, 1e-4f)
    }

    @Test
    fun `the app's own listener fires once and a destroyed collider stops listening`() {
        var heard = 0
        val mesh = DepthMeshNode(engine, materialInstance = material, onMeshRebuilt = { heard++ })
        val collider = DepthCollider(mesh)

        mesh.publish(floorAt(0f))
        assertEquals(1, heard)

        collider.destroy()
        mesh.publish(floorAt(0f))

        assertEquals(2, heard)
        assertNull(collider.floorYAt(0f, 5f, 0f, radius = 0.05f))
    }

    @Suppress("UnusedParameter", "FunctionOnlyReturningConstant") // Robolectric shadows mirror native signatures
    @Implements(VertexBuffer::class)
    class VertexBuffers {
        companion object {
            @JvmStatic
            @Implementation
            fun nBuilderBuild(builder: Long, engine: Long): Long = 1L
        }
    }

    @Suppress("UnusedParameter", "FunctionOnlyReturningConstant") // Robolectric shadows mirror native signatures
    @Implements(IndexBuffer::class)
    class IndexBuffers {
        companion object {
            @JvmStatic
            @Implementation
            fun nBuilderBuild(builder: Long, engine: Long): Long = 1L
        }
    }

    @Suppress("UnusedParameter", "FunctionOnlyReturningConstant") // Robolectric shadows mirror native signatures
    @Implements(RenderableManager::class)
    class Renderables {
        companion object {
            @JvmStatic
            @Implementation
            fun nBuilderBuild(builder: Long, engine: Long, entity: Int): Boolean = true

            @JvmStatic
            @Implementation
            fun nGetPrimitiveCount(manager: Long, instance: Int): Int = 1
        }
    }
}
