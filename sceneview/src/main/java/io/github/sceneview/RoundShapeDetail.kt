package io.github.sceneview

import io.github.sceneview.math.Position
import io.github.sceneview.node.ConeNode
import io.github.sceneview.node.CylinderNode
import io.github.sceneview.node.GeometryNode
import io.github.sceneview.node.SphereNode
import io.github.sceneview.node.TorusNode
import io.github.sceneview.utils.renderedViewMatrix
import kotlin.math.abs

/**
 * An inscribed n-gon misses a circle of radius r by at most r * (1 - cos(PI / n)).
 * Round the half-pixel thresholds down and keep the finer mesh until 70% of the
 * transition radius on the way back. Multiples of four keep the axis extrema fixed.
 */
internal fun roundSegments(radiusPx: Float, current: Int): Int = when {
    radiusPx > (if (current > 64) 290f else 415f) -> 96
    radiusPx > (if (current > 40) 113f else 162f) -> 64
    radiusPx > (if (current > 24) 40f else 58f) -> 40
    else -> 24
}

/** Shared allowance above a 24 × 12 grid. A thousand markers cannot all become close-ups. */
internal class RoundMeshBudget {
    private var remaining = 32_768

    fun reset() { remaining = 32_768 }

    fun include(vertices: Int) { remaining -= vertices - 25 * 13 }

    fun resize(current: Int, next: Int): Boolean {
        val delta = next - current
        if (delta > 0 && delta > remaining) return false
        remaining -= delta
        return true
    }
}

/** One camera read per scene, no per-node callback or render request to keep a still scene awake. */
internal class RoundShapeDetail {
    private val shapes = mutableListOf<GeometryNode>()
    private val budget = RoundMeshBudget()
    private val shift = DoubleArray(2)
    private val projection = DoubleArray(16)
    private val viewMatrix = DoubleArray(16)
    private val scaling = DoubleArray(4)
    private var cursor = 0
    private var focalPixels = 0f

    fun clear() {
        shapes.clear()
        budget.reset()
    }

    fun add(node: GeometryNode) {
        shapes.add(node)
        if (node is SphereNode || node is TorusNode) budget.include(node.geometry.vertices.size)
    }

    fun update() {
        if (shapes.isEmpty()) return
        val view = shapes.first().collisionSystem?.view ?: return
        val camera = view.camera ?: return
        val viewport = view.viewport
        if (viewport.width <= 0 || viewport.height <= 0) return
        camera.getProjectionMatrix(projection)
        camera.getScaling(scaling)
        camera.getShift(shift)
        camera.renderedViewMatrix(viewMatrix)
        focalPixels = 0.5f * maxOf(
            abs(projection[0] * scaling[0]) * viewport.width,
            abs(projection[5] * scaling[1]) * viewport.height
        ).toFloat()

        // Spread a large zoom over several frames. Each rebuild itself wakes the renderer.
        var uploads = 0
        repeat(minOf(shapes.size, 128)) {
            if (cursor >= shapes.size) cursor = 0
            val node = shapes[cursor++]
            if (!node.isDestroyed && node.adaptiveDetail && node.isVisible && refine(node)) {
                if (++uploads == 2) return
            }
        }
    }

    /** Evaluate the local center in camera space without allocating vectors for every marker. */
    private fun pixelsPerUnit(node: GeometryNode, center: Position, extent: Float): Float {
        val m = node.worldTransform
        val x = m.x.x * center.x + m.y.x * center.y + m.z.x * center.z + m.w.x
        val y = m.x.y * center.x + m.y.y * center.y + m.z.y * center.z + m.w.y
        val z = m.x.z * center.x + m.y.z * center.y + m.z.z * center.z + m.w.z
        val v = viewMatrix
        val cameraZ = v[2] * x + v[6] * y + v[10] * z + v[14]
        // Perspective divides by -cameraZ, orthographic by 1.
        val w = (projection[11] * cameraZ + projection[15]).toFloat()
        if (w <= 0f) return 0f
        val scale = node.worldScale
        val largest = maxOf(abs(scale.x), abs(scale.y), abs(scale.z))
        // Do not spend the mesh allowance on markers well outside the viewport.
        val radius = largest * extent
        val cameraX = v[0] * x + v[4] * y + v[8] * z + v[12]
        val cameraY = v[1] * x + v[5] * y + v[9] * z + v[13]
        val p = projection
        val clipX = (p[0] * cameraX + p[8] * cameraZ + p[12]) * scaling[0] + 2 * shift[0] * w
        val clipY = (p[5] * cameraY + p[9] * cameraZ + p[13]) * scaling[1] + 2 * shift[1] * w
        if (abs(clipX) > w + radius * (1 + abs(p[0] * scaling[0])) ||
            abs(clipY) > w + radius * (1 + abs(p[5] * scaling[1]))) return 0f
        return focalPixels * largest / w
    }

    private fun refine(node: GeometryNode): Boolean {
        when (node) {
            is SphereNode -> {
                val g = node.geometry
                val count = roundSegments(pixelsPerUnit(node, g.center, g.radius) * g.radius, g.slices)
                if (count == g.slices && count / 2 == g.stacks) return false
                if (!budget.resize(g.vertices.size, (count + 1) * (count / 2 + 1))) return false
                node.updateGeometry(stacks = count / 2, slices = count)
            }
            is CylinderNode -> {
                val g = node.geometry
                val count = roundSegments(pixelsPerUnit(node, g.center, g.radius + g.height * 0.5f) * g.radius, g.sideCount)
                if (count == g.sideCount) return false
                node.updateGeometry(sideCount = count)
            }
            is ConeNode -> {
                val g = node.geometry
                val count = roundSegments(pixelsPerUnit(node, g.center, g.radius + g.height * 0.5f) * g.radius, g.sideCount)
                if (count == g.sideCount) return false
                node.updateGeometry(sideCount = count)
            }
            is TorusNode -> {
                val g = node.geometry
                val pixels = pixelsPerUnit(node, g.center, g.majorRadius + g.minorRadius)
                val ring = roundSegments(pixels * (g.majorRadius + g.minorRadius), g.majorSegments)
                // Half as many sides fit a quarter of the radius at the same error.
                val tube = roundSegments(pixels * g.minorRadius * 4f, g.minorSegments * 2) / 2
                if (ring == g.majorSegments && tube == g.minorSegments) return false
                if (!budget.resize(g.vertices.size, (ring + 1) * (tube + 1))) return false
                node.updateGeometry(majorSegments = ring, minorSegments = tube)
            }
            else -> return false
        }
        return true
    }
}
