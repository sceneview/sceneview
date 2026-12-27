package io.github.sceneview.node

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.filament.Engine
import com.google.android.filament.Filament
import com.google.android.filament.gltfio.Gltfio
import com.google.android.filament.utils.Utils
import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.Float4
import dev.romainguy.kotlin.math.max
import dev.romainguy.kotlin.math.min
import android.animation.ValueAnimator
import io.github.sceneview.animation.NodeAnimator
import io.github.sceneview.createEglContext
import io.github.sceneview.createEngine
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Transform
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.safeDestroy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * After `centerOrigin`, the origin of the node is the chosen point of the model: the model turns
 * and grows about it, wherever the file put its own pivot.
 *
 * `unit_cube_1m.glb` stands on its pivot (min `(-0.5, 0, -0.5)`, max `(0.5, 1, 0.5)`), so its
 * centre is half a metre above it. What is checked is where the cube is drawn: the box of its
 * renderables in world space, read from Filament, not a value the node computes for itself.
 */
@RunWith(AndroidJUnit4::class)
class ModelNodeCenterOriginTest {

    private lateinit var engine: Engine
    private lateinit var loader: ModelLoader

    @Before
    fun setup() = onMain {
        Gltfio.init(); Filament.init(); Utils.init()
        engine = createEngine(createEglContext())
        loader = ModelLoader(engine, InstrumentationRegistry.getInstrumentation().context)
    }

    @After
    fun teardown() = onMain {
        loader.destroy()
        engine.safeDestroy()
    }

    private fun onMain(block: () -> Unit) =
        InstrumentationRegistry.getInstrumentation().runOnMainSync(block)

    private fun instance(): ModelInstance = loader.createModelInstance("unit_cube_1m.glb")

    private fun centred(instance: ModelInstance = instance()) =
        ModelNode(instance, centerOrigin = Position(0f, 0f, 0f))

    /** The centre of what [node] draws, in world space. */
    private fun drawnCentre(node: ModelNode): Position = drawnBox(node).let { (low, high) -> (low + high) * 0.5f }

    /** The lowest and highest corners of what [node] draws, in world space. */
    private fun drawnBox(node: ModelNode): Pair<Position, Position> {
        var low = Float3(Float.POSITIVE_INFINITY)
        var high = Float3(Float.NEGATIVE_INFINITY)
        node.renderableNodes.forEach { renderable ->
            val box = renderable.axisAlignedBoundingBox
            val toWorld = renderable.worldTransform
            for (corner in 0 until 8) {
                val x = box.center[0] + if (corner and 1 == 0) -box.halfExtent[0] else box.halfExtent[0]
                val y = box.center[1] + if (corner and 2 == 0) -box.halfExtent[1] else box.halfExtent[1]
                val z = box.center[2] + if (corner and 4 == 0) -box.halfExtent[2] else box.halfExtent[2]
                val point = (toWorld * Float4(x, y, z, 1f)).xyz
                low = min(low, point)
                high = max(high, point)
            }
        }
        return low to high
    }

    private fun assertAt(what: String, expected: Position, actual: Position) {
        assertEquals("$what, x", expected.x, actual.x, EPS)
        assertEquals("$what, y", expected.y, actual.y, EPS)
        assertEquals("$what, z", expected.z, actual.z, EPS)
    }

    @Test
    fun theCentreStaysWhereItIsWhenTheModelTurns() = onMain {
        val node = centred()
        for (angle in listOf(0f, 90f, 180f, 270f)) {
            node.rotation = Rotation(z = angle)
            assertAt("centre at $angle degrees", Position(0f, 0f, 0f), drawnCentre(node))
        }
    }

    @Test
    fun theCentreStaysWhereItIsWhenTheModelGrows() = onMain {
        val node = centred()
        node.scale = Scale(2f)
        assertAt("centre at twice the size", Position(0f, 0f, 0f), drawnCentre(node))
    }

    @Test
    fun aPositionGivenAfterwardsIsWhereTheCentreGoes() = onMain {
        val node = centred()
        node.position = Position(3f, 1f, -2f)
        node.rotation = Rotation(x = 90f)
        assertAt("centre", Position(3f, 1f, -2f), drawnCentre(node))
        assertAt("node", Position(3f, 1f, -2f), node.worldPosition)
    }

    @Test
    fun theBoxOfTheModelTurnsAboutTheSamePoint() = onMain {
        val node = centred()
        node.rotation = Rotation(z = 90f)
        val box = node.worldBoundingBox
        assertAt("worldBoundingBox", Position(0f, 0f, 0f), Position(box.center[0], box.center[1], box.center[2]))
    }

    @Test
    fun aChildKeepsItsPlaceOnTheModel() = onMain {
        // A node the app adds is placed in the coordinates of the file, like a wireframe built
        // from its vertices: here the middle of the top face, one metre above the pivot.
        val node = centred()
        val child = Node(engine).apply { position = Position(0f, 1f, 0f) }
        node.addChildNode(child)
        assertAt("child at rest", Position(0f, 0.5f, 0f), child.worldPosition)
        node.rotation = Rotation(z = 90f)
        assertAt("child", Position(-0.5f, 0f, 0f), child.worldPosition)
    }

    @Test
    fun theMatrixStillTakesTheFileToTheWorld() = onMain {
        val node = centred().apply { rotation = Rotation(z = 90f); scale = Scale(2f) }
        // The centre of the file's box, through the node's matrix, is where the cube is drawn.
        assertAt("boundingBox", Position(0f, 0.5f, 0f), node.center)
        assertAt("through worldTransform", drawnCentre(node), (node.worldTransform * Float4(node.center, 1f)).xyz)
        // Read and written back, the matrix leaves everything where it is.
        node.transform = node.transform
        assertAt("position", Position(0f, 0f, 0f), node.position)
        assertAt("centre", Position(0f, 0f, 0f), drawnCentre(node))
        node.worldTransform = node.worldTransform
        assertAt("centre after worldTransform", Position(0f, 0f, 0f), drawnCentre(node))
    }

    @Test
    fun aDragPutsTheChosenPointUnderTheFinger() = onMain {
        // What moving an editable node does: it writes worldPosition.
        val node = centred().apply { rotation = Rotation(z = 90f) }
        node.worldPosition = node.worldPosition
        assertAt("centre, not moved", Position(0f, 0f, 0f), drawnCentre(node))
        node.worldPosition = Position(1f, 2f, 3f)
        assertAt("centre", Position(1f, 2f, 3f), drawnCentre(node))
    }

    @Test
    fun aTransformGivenInPartsPlacesTheChosenPoint() = onMain {
        val node = centred()
        node.transform(position = Position(1f, 0f, 0f), rotation = Rotation(z = 90f), smooth = false)
        assertAt("centre", Position(1f, 0f, 0f), drawnCentre(node))
        node.worldTransform(position = Position(2f, 0f, 0f), rotation = Rotation(z = 180f), smooth = false)
        assertAt("centre in the world", Position(2f, 0f, 0f), drawnCentre(node))
    }

    @Test
    fun theCentreStaysPutAllAlongASmoothTurn() = onMain {
        val node = centred()
        node.transform(position = node.position, rotation = Rotation(z = 120f), smooth = true)
        var time = 1_000_000_000L
        repeat(12) {
            node.advanceSmoothTransform(time)
            time += 16_000_000L
            assertAt("centre on the way, frame $it", Position(0f, 0f, 0f), drawnCentre(node))
        }
        assertTrue("The model has started to turn: ${node.rotation}", node.rotation.z > 1f)
    }

    @Test
    fun theTransformBuiltFromTheNodeItselfChangesNothing() = onMain {
        // Written in our own docs, so in apps: one write instead of three.
        val node = centred().apply { rotation = Rotation(z = 90f); scale = Scale(2f) }
        repeat(10) { node.transform = Transform(node.position, node.quaternion, node.scale) }
        assertAt("centre", Position(0f, 0f, 0f), drawnCentre(node))
        assertAt("position", Position(0f, 0f, 0f), node.position)
    }

    @Test
    fun anAnimationBetweenTwoEqualTransformsLeavesTheModelWhereItIs() = onMain {
        val node = centred().apply { rotation = Rotation(z = 90f) }
        val still = node.transform
        NodeAnimator.ofTransform(node, still, still).childAnimations.forEach {
            (it as ValueAnimator).setCurrentFraction(0.5f)
        }
        assertAt("centre", Position(0f, 0f, 0f), drawnCentre(node))
    }

    @Test
    fun aSmoothChangeOfSizeAndHeightIsNotDoneInOneFrame() = onMain {
        // A tall model shown small: growing it while raising it by what it grows leaves the
        // pivot of the file where it is, and only the node knows that it is on its way.
        val fox = ModelNode(loader.createModelInstance("khronos_fox.glb"), autoAnimate = false, centerOrigin = Position(0f, 0f, 0f))
        fox.scale = Scale(0.01f)
        val rise = fox.center.y * 0.01f
        fox.transform(position = Position(y = rise), scale = Scale(0.02f), smooth = true)
        fox.advanceSmoothTransform(1_000_000_000L)
        fox.advanceSmoothTransform(1_016_000_000L)
        assertTrue("One frame grew the model to ${fox.scale.x}", fox.scale.x < 0.015f)
        assertTrue("One frame raised the model to ${fox.position.y} of $rise", fox.position.y < rise * 0.5f)
        // To a few file units: the box of a skinned mesh is not the box of its asset.
        assertEquals("The centre is where the node is, on the way too", fox.position.y, drawnCentre(fox).y, 0.05f)
    }

    @Test
    fun askedAgainUnderAStretchedParentTheModelKeepsItsShape() = onMain {
        // Kept where it was in the world under a parent stretched one way, the model has a matrix
        // that position, rotation and scale cannot tell: asking for the same origin leaves it.
        val node = centred().apply { rotation = Rotation(z = 45f) }
        val inTheWorld = node.worldTransform
        val stretched = Node(engine).apply { scale = Scale(2f, 1f, 1f) }
        node.parent = stretched
        node.worldTransform = inTheWorld
        val (low, high) = drawnBox(node)
        node.centerOrigin()
        assertAt("lowest corner", low, drawnBox(node).first)
        assertAt("highest corner", high, drawnBox(node).second)
        assertAt("centre", Position(0f, 0f, 0f), drawnCentre(node))
    }

    @Test
    fun aMirroredModelStaysMirroredOnceCentred() = onMain {
        val node = ModelNode(instance()).apply { scale = Scale(-1f, 1f, 1f) }
        node.centerOrigin()
        node.position = Position(2f, 0f, 0f)
        assertAt("scale", Scale(-1f, 1f, 1f), node.scale)
        assertEquals("X still points the other way", -1f, node.worldTransform.x.x, 1e-4f)
        assertAt("centre", Position(2f, 0f, 0f), drawnCentre(node))
    }

    @Test
    fun theSameInstanceHeldByAnotherObjectIsNotCentredTwice() = onMain {
        // gltfio gives two Java objects for the first instance of an asset.
        val first = loader.createInstancedModel(assetFileLocation = "unit_cube_1m.glb", unit = null, count = 2).first()
        centred(first).destroy()
        val again = centred(first.asset.instance)
        assertAt("centre", Position(0f, 0f, 0f), drawnCentre(again))
    }

    @Test
    fun movedUnderAnotherParentItStillTurnsOnTheSpot() = onMain {
        val node = centred()
        val first = Node(engine).apply { addChildNode(node) }
        val second = Node(engine).apply { position = Position(5f, 0f, 0f) }
        node.parent = second
        node.rotation = Rotation(z = 90f)
        assertAt("centre", Position(5f, 0f, 0f), drawnCentre(node))
        first.destroy()
    }

    @Test
    fun askedAgainOrAfterATurnTheOriginIsTheSame() = onMain {
        val node = ModelNode(instance()).apply { rotation = Rotation(z = 90f) }
        val shape = node.collisionShape
        node.centerOrigin()
        node.centerOrigin()
        assertAt("centre", Position(0f, 0f, 0f), drawnCentre(node))
        assertAt("position", Position(0f, 0f, 0f), node.position)
        assertSame("The collision box is the app's to change", shape, node.collisionShape)
    }

    @Test
    fun aParentTurnsTheModelAboutItsOwnOrigin() = onMain {
        // What an anchor does: the pose is the parent's, the model hangs under it.
        val anchor = Node(engine).apply { position = Position(1f, 0f, 0f) }
        val node = centred()
        anchor.addChildNode(node)
        anchor.rotation = Rotation(z = 90f)
        assertAt("centre", Position(1f, 0f, 0f), drawnCentre(node))
    }

    @Test
    fun aModelStoodOnTheOriginTurnsAboutItsBase() = onMain {
        // The base of this file is already its pivot: nothing has to move.
        val node = ModelNode(instance(), centerOrigin = Position(0f, -1f, 0f))
        node.rotation = Rotation(z = 90f)
        // Tipped onto its side about Z: the height now runs along -X.
        assertAt("centre", Position(-0.5f, 0f, 0f), drawnCentre(node))
    }

    @Test
    fun withoutCenterOriginTheFilePivotIsKept() = onMain {
        val node = ModelNode(instance())
        node.rotation = Rotation(z = 90f)
        assertAt("centre", Position(-0.5f, 0f, 0f), drawnCentre(node))
    }

    @Test
    fun theNodeThatReplacesAnotherOnTheSameInstanceKeepsItsOrigin() = onMain {
        // A recomposition creates the new node before it destroys the old one.
        val shared = instance()
        val old = centred(shared).apply { rotation = Rotation(z = 90f) }
        val new = centred(shared).apply { rotation = Rotation(z = 180f) }
        old.destroy()
        assertAt("centre", Position(0f, 0f, 0f), drawnCentre(new))
    }

    @Test
    fun anInstanceShownAgainWithoutCenterOriginIsBackOnItsPivot() = onMain {
        val shared = instance()
        centred(shared).apply { rotation = Rotation(z = 90f) }.destroy()
        val plain = ModelNode(shared)
        assertAt("centre", Position(0f, 0.5f, 0f), drawnCentre(plain))
    }

    private companion object {
        const val EPS = 1e-4f
    }
}
