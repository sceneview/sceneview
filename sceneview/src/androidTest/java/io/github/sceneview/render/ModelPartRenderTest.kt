package io.github.sceneview.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import androidx.compose.ui.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.filament.Camera
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Skybox
import dev.romainguy.kotlin.math.Float2
import io.github.sceneview.SceneNodeManager
import io.github.sceneview.collision.CollisionSystem
import io.github.sceneview.gesture.GestureDetector
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.managers.getTransform
import io.github.sceneview.material.EmissiveScale
import io.github.sceneview.material.setRoughnessFactor
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Transform
import io.github.sceneview.model.PickGeometries
import io.github.sceneview.node.LightNode
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.ModelPart
import io.github.sceneview.utils.screenToRay
import io.github.sceneview.utils.worldToScreen
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * #4386: a finger on a part of a glTF model tells that part, and changing it changes nothing else.
 *
 * What is drawn is the reference: each part in turn is recolored, and the pixels that change are the
 * pixels it covers. Then real touch events go down on them.
 *
 * `robot_expressive.glb` has what a hand-made fixture would miss: 19 parts for 3 materials, meshes of
 * several materials, 74 nodes, a scale of 100, and two hands skinned to 43 joints. Two instances of it
 * stand side by side, the right one never touched.
 */
@RunWith(AndroidJUnit4::class)
class ModelPartRenderTest {

    private lateinit var harness: RenderTestHarness
    private lateinit var models: ModelLoader
    private lateinit var materials: MaterialLoader
    private lateinit var collisions: CollisionSystem
    private lateinit var nodes: SceneNodeManager
    private lateinit var gestures: GestureDetector
    private lateinit var light: LightNode
    private lateinit var robot: ModelNode
    private lateinit var neighbor: ModelNode
    private var ambient: IndirectLight? = null
    private var camera = 0

    @Before
    fun setup() {
        RenderTestCapabilities.assumeGpuReadbackAvailable()
        harness = RenderTestHarness(WIDTH, HEIGHT)
        harness.runOnMain {
            val engine = harness.engine
            models = ModelLoader(engine, InstrumentationRegistry.getInstrumentation().context)
            materials = MaterialLoader(engine, InstrumentationRegistry.getInstrumentation().targetContext)
            camera = engine.entityManager.create()
            harness.view.camera = engine.createCamera(camera).apply {
                setProjection(28.0, WIDTH.toDouble() / HEIGHT, 0.1, 20.0, Camera.Fov.VERTICAL)
                lookAt(0.3, 0.35, 2.8, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0)
            }
            harness.scene.skybox = Skybox.Builder().color(0.25f, 0.27f, 0.3f, 1f).build(engine)
            ambient = IndirectLight.Builder().irradiance(1, floatArrayOf(1f, 1f, 1f)).intensity(35_000f).build(engine)
            harness.scene.indirectLight = ambient
            light = LightNode(engine, LightManager.Type.DIRECTIONAL) {
                direction(-0.4f, -0.7f, -1f)
                intensity(60_000f)
            }
            collisions = CollisionSystem(harness.view)
            nodes = SceneNodeManager(harness.scene, collisions).apply { addNode(light) }
            val (left, right) = models.createInstancedModel("robot_expressive.glb", 2)
            robot = ModelNode(left, autoAnimate = false, scaleToUnits = 0.7f, centerOrigin = Position(0f, 0f, 0f))
            neighbor = ModelNode(right, autoAnimate = false, scaleToUnits = 0.7f, centerOrigin = Position(0f, 0f, 0f))
            robot.position = robot.position + Position(x = -0.6f)
            neighbor.position = neighbor.position + Position(x = 0.6f)
            nodes.addNode(robot)
            nodes.addNode(neighbor)
            gestures = GestureDetector(InstrumentationRegistry.getInstrumentation().targetContext, null)
                .apply { collisionSystem = collisions }
        }
    }

    @After
    fun teardown() {
        if (!::harness.isInitialized) return
        harness.runOnMain {
            listOf(robot, neighbor, light).forEach { nodes.removeNode(it); it.destroy() }
            models.destroy()
            materials.destroy()
            harness.scene.indirectLight = null
            ambient?.let(harness.engine::destroyIndirectLight)
            harness.engine.destroyCameraComponent(camera)
            harness.engine.entityManager.destroy(camera)
        }
        harness.destroy()
    }

    @Test
    fun turningOneArmKeepsItsPivotAndSize() {
        lateinit var arm: ModelNode.RenderableNode
        lateinit var rest: Transform
        harness.runOnMain {
            for (model in listOf(robot, neighbor)) {
                model.parts.single { it.name == "Arm.R" }.setColor(MARK)
            }
            arm = robot.renderableNodes.single { it.name == "Arm.R" }
            // Ask Filament directly. Setting rotation must work even before the first node read.
            rest = arm.transformManager.getTransform(arm.transformInstance)
            assertEquals(0.003349f, rest.position.y, 1e-6f)
            assertEquals(0.22704f, rest.scale.x, 1e-5f)
        }
        val before = capture()
        val turn = Rotation(y = 90f)
        harness.runOnMain { arm.rotation = turn }
        val turned = capture()
        save(turned, "model-part-arm-turned-and-at-rest")
        val changed = changes(before, turned)
        assertTrue("The left robot's arm must turn", changed.any { it.x < WIDTH / 2 })
        assertTrue("The other robot must stay put", changed.none { it.x >= WIDTH / 2 })

        // The same turn with all three components specified must draw the same pixels.
        harness.runOnMain {
            val actual = arm.transformManager.getTransform(arm.transformInstance)
            assertEquals("Arm.R pivot", rest.position, actual.position)
            assertEquals("Arm.R scale", rest.scale.x, actual.scale.x, 1e-5f)
            arm.transform = Transform(rest.position, turn, rest.scale)
        }
        assertEquals("The arm moved or changed size", 0, changes(turned, capture()).size)
    }

    @Test
    fun eachTappedPartIsTheOneDrawnUnderTheFinger() {
        val seen = mutableSetOf<ModelPart>()
        harness.runOnMain { assertNull("read before it is asked about", PickGeometries[robot.model]) }
        seen += tapEveryPart("front")
        harness.runOnMain { robot.rotation = Rotation(x = 20f, y = 160f) }
        seen += tapEveryPart("turned")
        // The arm goes up, and the skinned hand with it.
        harness.runOnMain {
            robot.rotation = Rotation(y = 20f)
            val animator = robot.modelInstance.animator
            animator.applyAnimation(0, animator.getAnimationDuration(0) / 2)
        }
        seen += tapEveryPart("animated")
        val missed = robot.parts - seen
        assertTrue("never seen, so never tapped: $missed", missed.isEmpty())
    }

    /** Taps the middle of what is drawn of each part of the left robot. Returns those that show. */
    private fun tapEveryPart(pose: String): Set<ModelPart> {
        val untouched = capture()
        val owners = arrayOfNulls<ModelPart>(WIDTH * HEIGHT)
        val middles = LinkedHashMap<ModelPart, Pixel>()
        for (part in robot.parts) {
            harness.runOnMain { part.setColor(MARK) }
            val marked = capture()
            val changed = changes(untouched, marked)
            harness.runOnMain { part.reset() }
            val elsewhere = changed.filter { it.x >= WIDTH / 2 }
            if (elsewhere.isNotEmpty()) {
                save(untouched, "model-part-$pose-failed-before")
                save(marked, "model-part-$pose-failed-marked")
                throw AssertionError("$pose: $part shows on the other robot, ${elsewhere.size} pixels from ${elsewhere[0]}")
            }
            for (pixel in changed) {
                // Antialiasing blends two parts along their edge.
                val other = owners[pixel.index]
                if (other != null && isInside(changed, pixel) && owners.isInside(pixel)) {
                    throw AssertionError("$pose: $part and $other both change $pixel")
                }
                owners[pixel.index] = part
            }
            middle(changed)?.let { middles[part] = it }
        }
        assertEquals("$pose: every part is back to its own material", 0, changes(untouched, capture()).size)

        // As an app does it: the part that answers takes the color. The first tap ever comes before the
        // triangles are read, in the same turn of the main thread as `onPartTap` is set.
        val tapped = mutableListOf<ModelPart>()
        for ((index, entry) in middles.entries.withIndex()) {
            val (part, pixel) = entry
            tap(pixel) { tapped += it; it.setColor(hue(index)) }
            assertSame("$pose: tapped at $pixel", part, tapped.lastOrNull())
            assertEquals("$pose: one call for one tap", index + 1, tapped.size)
        }
        val colored = capture()
        assertTrue("$pose: nothing took a color", changes(untouched, colored).isNotEmpty())
        assertEquals("$pose: the other robot", 0, changes(untouched, colored).count { it.x >= WIDTH / 2 })
        save(untouched, "model-part-$pose-before")
        save(colored, "model-part-$pose-tapped", middles.values)
        harness.runOnMain {
            robot.onPartTap = null
            robot.parts.forEach { it.reset() }
        }
        assertEquals("$pose: undone", 0, changes(untouched, capture()).size)
        assertPicksWhatIsDrawn(pose, owners)
        Log.i(TAG, "$pose: ${middles.size} of ${robot.parts.size} parts tapped")
        return middles.keys
    }

    /** Every third pixel of the robot, borders aside, and every twelfth beside it: the part drawn there, or none. */
    private fun assertPicksWhatIsDrawn(pose: String, owners: Array<ModelPart?>) {
        var asked = 0
        var nanos = 0L
        val wrong = mutableListOf<String>()
        harness.runOnMain {
            for (y in 1 until HEIGHT - 1 step 3) for (x in 1 until WIDTH / 2 step 3) {
                val pixel = Pixel(x, y)
                val isBeside = owners[pixel.index] == null
                if (isBeside && (x / 3 % 4 != 0 || y / 3 % 4 != 0) || !owners.isInside(pixel)) continue
                val ray = harness.view.screenToRay(x + 0.5f, y + 0.5f)!!
                val start = System.nanoTime()
                val picked = collisions.nearestPart(ray)?.part
                nanos += System.nanoTime() - start
                asked++
                if (picked !== owners[pixel.index]) wrong += "$pixel: $picked, drawn: ${owners[pixel.index]}"
            }
        }
        Log.i(TAG, "$pose: $asked rays, ${wrong.size} wrong, ${nanos / asked / 1000} µs each")
        assertTrue(
            "$pose: ${wrong.size} of $asked rays pick another part than the one drawn: ${wrong.take(12)}",
            wrong.size <= asked / 200
        )
    }

    @Test
    fun aTapBesideTheModelOrADoubleTapIsNotAPartTap() {
        val tapped = mutableListOf<ModelPart>()
        val untouched = capture()
        harness.runOnMain { robot.parts.forEach { it.setColor(MARK) } }
        val drawn = changes(untouched, capture()).toSet()
        harness.runOnMain { robot.parts.forEach { it.reset() } }
        // Inside the box of the model, where the background shows: over a shoulder.
        val top = drawn.minBy { it.y }
        val side = drawn.minBy { it.x }
        val corner = Pixel(side.x + 4, top.y + 4)
        assertTrue("$corner is drawn on", corner !in drawn)
        tap(corner, expected = false) { tapped += it }
        assertEquals(emptyList<ModelPart>(), tapped)

        val middle = middle(drawn)!!
        harness.runOnMain {
            val time = SystemClock.uptimeMillis()
            touch(middle, time, time, MotionEvent.ACTION_DOWN)
            touch(middle, time, time + 20, MotionEvent.ACTION_UP)
            touch(middle, time + 100, time + 100, MotionEvent.ACTION_DOWN)
            touch(middle, time + 100, time + 120, MotionEvent.ACTION_UP)
        }
        SystemClock.sleep(700)
        harness.runOnMain { }
        assertEquals("a double tap", emptyList<ModelPart>(), tapped)

        tap(middle) { tapped += it }
        assertEquals(1, tapped.size)
    }

    /** On a screen where a tap colors and the next one undoes, two answers at once would show nothing. */
    @Test
    fun onlyTheLastOfTwoHeldTapsIsAnswered() {
        val untouched = capture()
        val spots = robot.parts.asSequence().mapNotNull { part ->
            harness.runOnMain { part.setColor(MARK) }
            val changed = changes(untouched, capture())
            harness.runOnMain { part.reset() }
            middle(changed)?.let { part to it }
        }.take(2).toList()
        val release = CountDownLatch(1)
        val answers = mutableListOf<ModelPart>()
        try {
            harness.runOnMain {
                holdReads(release)
                robot.onPartTap = { answers += it.part }
            }
            for ((_, pixel) in spots) {
                harness.runOnMain {
                    val time = SystemClock.uptimeMillis()
                    touch(pixel, time, time, MotionEvent.ACTION_DOWN)
                    touch(pixel, time, time + 20, MotionEvent.ACTION_UP)
                }
                // Past the time a double tap has to come.
                SystemClock.sleep(500)
            }
            harness.runOnMain { assertEquals("both are held", emptyList<ModelPart>(), answers) }
        } finally {
            release.countDown()
        }
        val read = CountDownLatch(1)
        harness.runOnMain { PickGeometries.whenRead({ listOf(robot.model) }) { read.countDown() } }
        assertTrue(read.await(3, TimeUnit.SECONDS))
        harness.runOnMain { assertEquals(listOf(spots[1].first), answers) }
    }

    /** The light of a room dims the glow of the model that stands in it, not of its twin in another view. */
    @Test
    fun theGlowOfAPartFollowsItsOwnInstanceOnly() {
        harness.runOnMain {
            for (model in listOf(robot, neighbor)) for (part in model.parts) {
                part.copyMaterialInstance().setParameter("emissiveFactor", 0f, 0.8f, 0f)
            }
        }
        val glowing = capture()
        harness.runOnMain { EmissiveScale.apply(listOf(robot), 0.01f) }
        val dimmed = changes(glowing, capture())
        assertTrue("the glow of the left robot did not change", dimmed.any { it.x < WIDTH / 2 })
        assertEquals("the other robot", 0, dimmed.count { it.x >= WIDTH / 2 })
    }

    @Test
    fun copiesGoWithTheModel() {
        lateinit var own: com.google.android.filament.MaterialInstance
        lateinit var painted: com.google.android.filament.MaterialInstance
        harness.runOnMain {
            painted = materials.createColorInstance(Color.Green)
            // One of each: a color, a copy the app changes, a material of the app, a copy undone.
            robot.parts[0].setColor(Color.Red)
            own = robot.parts[1].copyMaterialInstance()
            own.setRoughnessFactor(0.1f)
            assertSame(own, robot.parts[1].copyMaterialInstance())
            robot.parts[2].setMaterialInstance(painted)
            val undone = robot.parts[3].copyMaterialInstance()
            robot.parts[3].reset()
            assertThrows(IllegalStateException::class.java) { undone.setRoughnessFactor(0.2f) }
            neighbor.parts[0].setColor(Color.Blue)
            assertEquals("Grey", robot.parts[0].materialName)
            harness.renderFrames(2)
            // A node built again around the same instance finds its parts as they were left.
            val again = ModelNode(robot.modelInstance, autoAnimate = false)
            assertEquals(own.nativeObject, again.parts[1].copyMaterialInstance().nativeObject)
            again.parts[2].reset()
            assertEquals("Main", again.parts[2].materialName)
            robot.parts[2].setMaterialInstance(painted)

            assertFalse(PickGeometries.isReading(robot.model))
            val release = CountDownLatch(1)
            holdReads(release)
            robot.onPartTap = { }
            assertTrue(PickGeometries.isReading(robot.model))
            models.destroyModel(robot.model)
            assertFalse(PickGeometries.isReading(robot.model))
            release.countDown()
            // Filament aborts here on a material that outlived its textures.
            harness.renderFrames(2)
            robot.parts[0].setColor(Color.White)
            robot.parts[0].reset()
            assertNull(robot.parts[0].materialName)
            assertNull(collisions.nearestPart(harness.view.screenToRay(WIDTH / 4f, HEIGHT / 2f)!!))
            harness.engine.destroyMaterialInstance(painted)
            harness.renderFrames(2)
        }
    }

    /** Files are read one at a time: the robot waits for this one. */
    private fun holdReads(release: CountDownLatch) {
        val slow = models.createModel("unit_cube_1m.glb")
        PickGeometries.record(slow) { release.await(5, TimeUnit.SECONDS); null }
        PickGeometries.request(slow)
    }

    // Touch

    private fun tap(pixel: Pixel, expected: Boolean = true, react: (ModelPart) -> Unit) {
        val called = CountDownLatch(1)
        var touched = Float2(-1f)
        var isExact = false
        harness.runOnMain {
            robot.onPartTap = { hit ->
                react(hit.part)
                touched = harness.view.worldToScreen(hit.worldPosition)!!
                isExact = hit.isExact
                called.countDown()
            }
            val time = SystemClock.uptimeMillis()
            touch(pixel, time, time, MotionEvent.ACTION_DOWN)
            touch(pixel, time, time + 20, MotionEvent.ACTION_UP)
        }
        // A single tap is confirmed once no second one came.
        val answered = called.await(if (expected) 3_000 else 700, TimeUnit.MILLISECONDS)
        assertEquals("a tap at $pixel answered", expected, answered)
        if (!expected) return
        assertTrue("on a triangle", isExact)
        assertEquals("where $pixel was touched", pixel.x + 0.5f, touched.x, 0.5f)
        assertEquals("where $pixel was touched", pixel.y + 0.5f, touched.y, 0.5f)
    }

    private fun touch(pixel: Pixel, down: Long, time: Long, action: Int) {
        val event = MotionEvent.obtain(down, time, action, pixel.x + 0.5f, pixel.y + 0.5f, 0)
        gestures.onTouchEvent(event, collisions.hitTest(event).firstOrNull { it.node.isTouchable })
        event.recycle()
    }

    // Pixels

    private data class Pixel(val x: Int, val y: Int) {
        val index get() = y * WIDTH + x
        fun neighbors() = listOf(Pixel(x - 1, y), Pixel(x + 1, y), Pixel(x, y - 1), Pixel(x, y + 1))
            .filter { it.x in 0 until WIDTH && it.y in 0 until HEIGHT }
    }

    private fun capture(): Bitmap {
        harness.runOnMain {
            // A scene does this before it draws: it is what bends a skinned mesh to its joints.
            listOf(robot, neighbor).forEach { it.onFrame(System.nanoTime()) }
            harness.renderFrames(1)
        }
        return harness.capturePixels()
    }

    private fun changes(before: Bitmap, after: Bitmap): Set<Pixel> = buildSet {
        val a = IntArray(WIDTH * HEIGHT).also { before.getPixels(it, 0, WIDTH, 0, 0, WIDTH, HEIGHT) }
        val b = IntArray(WIDTH * HEIGHT).also { after.getPixels(it, 0, WIDTH, 0, 0, WIDTH, HEIGHT) }
        for (index in a.indices) {
            if (a[index] == b[index]) continue
            val difference = listOf(0, 8, 16).maxOf { abs((a[index] shr it and 0xFF) - (b[index] shr it and 0xFF)) }
            if (difference > 24) add(Pixel(index % WIDTH, index / WIDTH))
        }
    }

    private fun isInside(mask: Set<Pixel>, pixel: Pixel) = pixel in mask && pixel.neighbors().all { it in mask }

    /** Whether this pixel and those around belong to the same part, or to none. */
    private fun Array<ModelPart?>.isInside(pixel: Pixel) = pixel.neighbors().all { this[it.index] === this[pixel.index] }

    /** The pixel deepest in [mask], or `null` when it is too thin to aim at. */
    private fun middle(mask: Set<Pixel>): Pixel? {
        var depth = 0
        var left = mask
        while (true) {
            val inner = left.filterTo(HashSet()) { isInside(left, it) }
            if (inner.isEmpty()) break
            left = inner
            depth++
        }
        if (depth < 2) return null
        val x = left.sumOf { it.x } / left.size
        val y = left.sumOf { it.y } / left.size
        return left.minBy { abs(it.x - x) + abs(it.y - y) }
    }

    private fun hue(index: Int) = Color.hsv(index * 137.5f % 360f, 0.85f, 1f)

    private fun save(image: Bitmap, name: String, crosses: Collection<Pixel> = emptyList()) {
        val copy = image.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(copy)
        val paint = Paint().apply { color = android.graphics.Color.WHITE }
        for (cross in crosses) {
            canvas.drawRect(cross.x - 4f, cross.y.toFloat(), cross.x + 5f, cross.y + 1f, paint)
            canvas.drawRect(cross.x.toFloat(), cross.y - 4f, cross.x + 1f, cross.y + 5f, paint)
        }
        GoldenImageComparator().saveToDisk(copy, name)
    }

    private companion object {
        const val TAG = "ModelPartRenderTest"
        const val WIDTH = 960
        const val HEIGHT = 480
        val MARK = Color.Magenta
    }
}
