// Java can pass a null where Kotlin forbids it. Old and new code must refuse it the same way. See run.py.
package comparison

import java.lang.reflect.Executable
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NullsTest {
    private val names = listOf(
        "Box", "Sphere", "Capsule", "Plane", "Ray", "RayHit", "Matrix", "Vector3", "Quaternion", "Octree", "MeshCollider", "AABB",
        "Matrix\$Companion", "Vector3\$Companion", "Quaternion\$Companion", "CollisionResponseKt", "OctreeKt", "Preconditions"
    )

    /** What each public function and constructor of the collision package under [root] answers to one null. */
    private fun answers(root: String): Map<String, String> = names.flatMap { name ->
        val type = Class.forName("$root.collision.$name")
        (type.constructors.toList<Executable>() + type.declaredMethods)
            .filter { Modifier.isPublic(it.modifiers) && !it.isSynthetic && '$' !in it.name }
            .flatMap { function ->
                function.parameterTypes.withIndex().filter { !it.value.isPrimitive }.map { (index, _) ->
                    val args = function.parameterTypes.map { sample(it, root) }.toTypedArray().also { it[index] = null }
                    val signature = function.toString() + " with null as argument $index"
                    signature.replace(root, "") to call(function, args, type, root).replace(root, "")
                }
            }
    }.toMap()

    private fun call(function: Executable, args: Array<Any?>, type: Class<*>, root: String): String = try {
        if (function is Method) function.invoke(sample(type, root), *args) else (function as java.lang.reflect.Constructor<*>).newInstance(*args)
        "accepted"
    } catch (e: InvocationTargetException) {
        e.targetException.toString()
    }

    private fun sample(type: Class<*>, root: String): Any? {
        fun make(name: String, vararg args: Any): Any =
            Class.forName("$root.collision.$name").constructors.first { c ->
                c.parameterTypes.size == args.size && c.parameterTypes.zip(args).all { (t, a) -> t.kotlin.javaObjectType.isInstance(a) }
            }.newInstance(*args)
        return when (type.simpleName) {
            "float" -> 1f
            "int" -> 1
            "boolean" -> true
            "float[]" -> FloatArray(16)
            "List" -> mutableListOf<Any>()
            "Object", "String" -> "text"
            "Companion" -> type.enclosingClass.getField("Companion").get(null)
            "MeshCollider", "Preconditions" -> type.getField("INSTANCE").get(null)
            "TransformProvider" -> Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, _, _ -> make("Matrix") }
            "CollisionShape", "Box" -> make("Box")
            "Sphere" -> make("Sphere")
            "Capsule" -> make("Capsule", 1f, 2f, make("Vector3"))
            "Plane" -> make("Plane", make("Vector3"), make("Vector3", 0f, 1f, 0f))
            "AABB" -> make("AABB", make("Vector3"), make("Vector3", 1f, 1f, 1f))
            "Octree" -> make("Octree", sample(Class.forName("$root.collision.AABB"), root)!!, 6, 8)
            "Ray", "RayHit", "Matrix", "Vector3", "Quaternion" -> make(type.simpleName)
            else -> null
        }
    }

    @Test
    fun nullsFromJavaGetTheSameAnswer() {
        val old = answers("comparison.old")
        assertEquals(old.keys, answers("io.github.sceneview").keys)
        for ((call, answer) in answers("io.github.sceneview")) assertEquals(old[call], answer, call)
        val refused = old.values.count { "non-null is null" in it }
        println("COMPARE nulls from Java: ${old.size} calls, $refused refused, 0 differences")
        assertTrue(refused > 100, "only $refused calls refused: ${old.entries.take(5)}")
    }
}
