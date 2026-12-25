package io.github.sceneview.ar

import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.RenderableManager
import com.google.android.filament.TransformManager
import io.github.sceneview.node.Node
import io.github.sceneview.node.SplatNode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.util.ReflectionHelpers

/**
 * What counts as "still loading" in an `AutoPlacementNode`: only content that cannot be drawing
 * anything. Taken for loading, content that does draw stays at 55 % of its size for good.
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    manifest = Config.NONE, sdk = [34],
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [
        SessionDependencyShadows.EngineHandles::class,
        PlacementContentTest.Entities::class,
        PlacementContentTest.Transforms::class,
        PlacementContentTest.Renderables::class,
    ],
)
class PlacementContentTest {
    private val engine = Engine::class.java
        .getDeclaredConstructor(Long::class.javaPrimitiveType, Engine.Config::class.java)
        .apply { isAccessible = true }.newInstance(1L, null)
    private val content = Node(engine)

    @Test
    fun `groups without anything in them are still loading`() {
        assertFalse(content.drawsSomething(engine))
        val group = Node(engine).apply { parent = content }
        Node(engine).parent = group
        assertFalse(content.drawsSomething(engine))
    }

    @Test
    fun `a renderable on a node below is drawn`() {
        val group = Node(engine).apply { parent = content }
        val leaf = Node(engine).apply { parent = group }
        renderables += leaf.entity
        assertTrue(content.drawsSomething(engine))
    }

    @Test
    fun `a splat cloud, which draws with one entity per batch, is drawn`() {
        val splats = withoutConstructor(SplatNode::class.java)
        ReflectionHelpers.setField(splats, "currentChildNodes", emptySet<Node>())
        ReflectionHelpers.setField(content, "currentChildNodes", setOf<Node>(splats))
        assertTrue(content.drawsSomething(engine))
    }

    @Test
    fun `an app's own node class may draw where SceneView cannot see it`() {
        val group = Node(engine).apply { parent = content }
        val own = object : Node(engine) {}
        own.parent = group
        assertTrue(content.drawsSomething(engine))
    }

    @Test
    fun `an entity the app attached to a group is drawn once it has a renderable`() {
        val group = Node(engine).apply { parent = content }
        val transforms = engine.transformManager
        val root = EntityManager.get().create()
        val mesh = EntityManager.get().create()
        transforms.create(root)
        transforms.create(mesh)
        transforms.setParent(transforms.getInstance(root), group.transformInstance)
        transforms.setParent(transforms.getInstance(mesh), transforms.getInstance(root))
        assertFalse(content.drawsSomething(engine))

        renderables += mesh
        assertTrue(content.drawsSomething(engine))
    }

    private fun <T> withoutConstructor(type: Class<T>): T {
        val unsafeClass = Class.forName("sun.misc.Unsafe")
        val unsafe = unsafeClass.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
        return requireNotNull(
            type.cast(unsafeClass.getMethod("allocateInstance", Class::class.java).invoke(unsafe, type))
        )
    }

    @Implements(EntityManager::class)
    class Entities {
        @Implementation fun create(): Int = ++lastEntity

        companion object {
            private var lastEntity = 0

            @Suppress("FunctionOnlyReturningConstant") // Robolectric shadows mirror native signatures
            @JvmStatic
            @Implementation
            fun nGet(): Long = 1L
        }
    }

    /** A transform's instance is its entity here. */
    @Implements(TransformManager::class)
    class Transforms {
        @Implementation fun hasComponent(entity: Int): Boolean = entity in parents
        @Implementation fun getInstance(entity: Int): Int = entity
        @Implementation fun create(entity: Int) { parents[entity] = 0 }
        @Implementation fun getParent(instance: Int): Int = parents[instance] ?: 0
        @Implementation fun setParent(instance: Int, parent: Int) { parents[instance] = parent }
        @Implementation fun getChildCount(instance: Int): Int = childrenOf(instance).size
        @Implementation fun getChildren(instance: Int, out: IntArray, count: Int): Int {
            childrenOf(instance).take(count).forEachIndexed { index, child -> out[index] = child }
            return count
        }

        private fun childrenOf(instance: Int) = parents.filterValues { it == instance }.keys
    }

    @Implements(RenderableManager::class)
    class Renderables {
        @Implementation fun hasComponent(entity: Int): Boolean = entity in renderables
    }

    private companion object {
        val parents = mutableMapOf<Int, Int>()
        val renderables = mutableSetOf<Int>()
    }
}
