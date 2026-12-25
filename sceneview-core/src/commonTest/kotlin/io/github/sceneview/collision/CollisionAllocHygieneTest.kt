package io.github.sceneview.collision

import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Shapes under rotation, where the intersection tests work on scalars instead of [Vector3]. */
class CollisionAllocHygieneTest {

    private fun assertClose(expected: Float, actual: Float, eps: Float = 1e-4f) {
        assertTrue(abs(expected - actual) < eps, "Expected $expected but got $actual")
    }

    // --- Box.rayIntersection: inlined scalar slab test, exercised under rotation ---

    @Test
    fun orientedBoxRayIntersectionUnchanged() {
        // 45° about Y: the box stays symmetric, so an axis-aligned ray down -z toward
        // the origin must still hit, with the near face at half-extent 1 along the
        // rotated axis. The hit must be reported and lie in front of the origin.
        val box = Box(Vector3(2f, 2f, 2f))
        box.setRotation(Quaternion.axisAngle(Vector3(0f, 1f, 0f), 45f))

        val ray = Ray(Vector3(0f, 0f, -5f), Vector3(0f, 0f, 1f))
        val hit = RayHit()
        assertTrue(box.rayIntersection(ray, hit))
        // Rotated 45° about Y, the box's z-extent footprint is sqrt(2) ≈ 1.4142,
        // so the near face is at z = -1.4142 → distance 5 - 1.4142 = 3.5858.
        assertClose(3.5858f, hit.getDistance(), 1e-3f)
        assertClose(0f, hit.getPoint().x, 1e-3f)
        assertClose(0f, hit.getPoint().y, 1e-3f)
    }

    @Test
    fun boxRayMissStillMisses() {
        val box = Box(Vector3(2f, 2f, 2f))
        box.setRotation(Quaternion.axisAngle(Vector3(0f, 1f, 0f), 30f))
        val ray = Ray(Vector3(10f, 10f, -5f), Vector3(0f, 0f, 1f))
        assertFalse(box.rayIntersection(ray, RayHit()))
    }

    @Test
    fun rayFromInsideBoxReportsExitPoint() {
        // Ray starting inside the box: distance must be the (positive) exit distance.
        val box = Box(Vector3(2f, 2f, 2f))
        val ray = Ray(Vector3(0f, 0f, 0f), Vector3(0f, 0f, 1f))
        val hit = RayHit()
        assertTrue(box.rayIntersection(ray, hit))
        assertClose(1f, hit.getDistance())
    }

    // --- Capsule: writeSegmentEndpoints parity + rotated rayIntersection ---

    @Test
    fun orientedCapsuleRayIntersectionUnchanged() {
        // Capsule laid along X (rotate the default-Y axis 90° about Z), radius 1.
        // A ray down -z through the body must hit the cylinder at z = -1 → distance 4.
        val capsule = Capsule(radius = 1f, height = 4f)
        capsule.setRotation(Quaternion.axisAngle(Vector3(0f, 0f, 1f), 90f))
        val ray = Ray(Vector3(0f, 0f, -5f), Vector3(0f, 0f, 1f))
        val hit = RayHit()
        assertTrue(capsule.rayIntersection(ray, hit))
        assertClose(4f, hit.getDistance())
        // Beyond the cylinder, through the cap that the rotation brought there.
        assertTrue(capsule.rayIntersection(Ray(Vector3(1.8f, 0f, -5f), Vector3(0f, 0f, 1f)), hit))
        assertClose(4.4f, hit.getDistance())
    }

    @Test
    fun capsuleCapHitReported() {
        // The cylinder ends at y = 1: at y = 1.5 only the cap is left, half a radius above its centre.
        val capsule = Capsule(radius = 1f, height = 4f)
        val ray = Ray(Vector3(0f, 1.5f, -5f), Vector3(0f, 0f, 1f))
        val hit = RayHit()
        assertTrue(capsule.rayIntersection(ray, hit))
        assertClose(5f - sqrt(0.75f), hit.getDistance())
    }

    // --- Intersections: point/box (was sphere/box) + SAT box/box under rotation ---

    @Test
    fun sphereBoxIntersectionUnderRotationUnchanged() {
        val box = Box(Vector3(2f, 2f, 2f))
        box.setRotation(Quaternion.axisAngle(Vector3(0f, 1f, 0f), 45f))
        // Sphere just touching the rotated face footprint.
        assertTrue(Intersections.sphereBoxIntersection(Sphere(0.5f, Vector3(1.2f, 0f, 0f)), box))
        // Sphere well clear.
        assertFalse(Intersections.sphereBoxIntersection(Sphere(0.5f, Vector3(5f, 0f, 0f)), box))
    }

    @Test
    fun boxBoxIntersectionUnderRotationUnchanged() {
        val a = Box(Vector3(2f, 2f, 2f))
        val b = Box(Vector3(2f, 2f, 2f), Vector3(1.5f, 0f, 0f))
        b.setRotation(Quaternion.axisAngle(Vector3(0f, 1f, 0f), 45f))
        assertTrue(Intersections.boxBoxIntersection(a, b), "Overlapping oriented boxes must intersect")

        val far = Box(Vector3(2f, 2f, 2f), Vector3(10f, 0f, 0f))
        far.setRotation(Quaternion.axisAngle(Vector3(0f, 1f, 0f), 30f))
        assertFalse(Intersections.boxBoxIntersection(a, far), "Distant boxes must not intersect")
    }

    @Test
    fun capsuleBoxIntersectionUnchanged() {
        val box = Box(Vector3(2f, 2f, 2f))
        val touching = Capsule(radius = 1f, height = 2f, center = Vector3(1.5f, 0f, 0f))
        assertTrue(touching.boxIntersection(box))

        val clear = Capsule(radius = 1f, height = 2f, center = Vector3(5f, 0f, 0f))
        assertFalse(clear.boxIntersection(box))
    }

    // --- Octree: queries on a subdivided tree ---

    private fun sampleOctree(): Pair<Octree, List<AABB>> {
        val bounds = AABB(Vector3(-10f, -10f, -10f), Vector3(10f, 10f, 10f))
        val octree = Octree(bounds, maxObjectsPerNode = 2)
        val boxes = ArrayList<AABB>()
        for (i in 0 until 20) {
            val o = -8f + i * 0.8f
            val aabb = AABB(Vector3(o, o, o), Vector3(o + 0.3f, o + 0.3f, o + 0.3f))
            boxes.add(aabb)
            octree.insert(aabb, i)
        }
        return octree to boxes
    }

    @Test
    fun subdividedOctreeFindsWhatAFullScanFinds() {
        val (octree, boxes) = sampleOctree()
        assertTrue(octree.isSubdivided)

        val region = AABB(Vector3(-3f, -3f, -3f), Vector3(3f, 3f, 3f))
        assertEquals(boxes.indices.filter { boxes[it].intersects(region) }, octree.query(region).sorted())

        val ray = Ray(Vector3(-8f, -8f, -8f), Vector3(1f, 1f, 1f))
        assertEquals(boxes.indices.filter { boxes[it].rayIntersection(ray) }, octree.queryRay(ray).sorted())
    }

    @Test
    fun querySinkAppendsWithoutClearing() {
        val (octree, _) = sampleOctree()
        val region = AABB(Vector3(-3f, -3f, -3f), Vector3(3f, 3f, 3f))
        val sink = arrayListOf(-1)
        octree.query(region, sink)
        assertEquals(-1, sink.first())
        assertTrue(sink.size > 1)
    }

    // --- MeshCollider: shared MISS constant behaves like a fresh miss ---

    @Test
    fun emptyMeshIntersectionMisses() {
        val ray = Ray(Vector3(0f, 0f, -1f), Vector3(0f, 0f, 1f))
        val result = MeshCollider.rayMeshIntersection(ray, emptyList())
        assertFalse(result.hit)
        assertEquals(Float.MAX_VALUE, result.distance)
        assertEquals(-1, result.triangleIndex)
    }
}
