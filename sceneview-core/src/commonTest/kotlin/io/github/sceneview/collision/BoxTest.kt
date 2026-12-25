package io.github.sceneview.collision

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BoxTest {

    // ── Constructors ────────────────────────────────────────────────────────

    @Test
    fun defaultBoxHasUnitSize() {
        val box = Box()
        val size = box.getSize()
        assertClose(1f, size.x)
        assertClose(1f, size.y)
        assertClose(1f, size.z)
    }

    @Test
    fun defaultBoxHasZeroCenter() {
        val box = Box()
        val center = box.getCenter()
        assertClose(0f, center.x)
        assertClose(0f, center.y)
        assertClose(0f, center.z)
    }

    @Test
    fun sizeOnlyConstructor() {
        val box = Box(Vector3(2f, 4f, 6f))
        val size = box.getSize()
        assertClose(2f, size.x)
        assertClose(4f, size.y)
        assertClose(6f, size.z)
        val center = box.getCenter()
        assertClose(0f, center.x)
        assertClose(0f, center.y)
        assertClose(0f, center.z)
    }

    @Test
    fun sizeAndCenterConstructor() {
        val box = Box(Vector3(2f, 4f, 6f), Vector3(1f, 2f, 3f))
        val size = box.getSize()
        assertClose(2f, size.x)
        assertClose(4f, size.y)
        assertClose(6f, size.z)
        val center = box.getCenter()
        assertClose(1f, center.x)
        assertClose(2f, center.y)
        assertClose(3f, center.z)
    }

    // ── getExtents ──────────────────────────────────────────────────────────

    @Test
    fun getExtentsIsHalfSize() {
        val box = Box(Vector3(4f, 6f, 8f))
        val extents = box.getExtents()
        assertClose(2f, extents.x)
        assertClose(3f, extents.y)
        assertClose(4f, extents.z)
    }

    // ── setCenter / setSize ─────────────────────────────────────────────────

    @Test
    fun setCenterUpdatesCenter() {
        val box = Box()
        box.setCenter(Vector3(5f, 10f, 15f))
        val center = box.getCenter()
        assertClose(5f, center.x)
        assertClose(10f, center.y)
        assertClose(15f, center.z)
    }

    @Test
    fun setSizeUpdatesSize() {
        val box = Box()
        box.setSize(Vector3(3f, 5f, 7f))
        val size = box.getSize()
        assertClose(3f, size.x)
        assertClose(5f, size.y)
        assertClose(7f, size.z)
    }

    // ── Rotation ────────────────────────────────────────────────────────────

    @Test
    fun setAndGetRotation() {
        val box = Box()
        val rotation = Quaternion.axisAngle(Vector3.up(), 90f)
        box.setRotation(rotation)
        val result = box.getRotation()
        // Quaternion components should be close to the original
        assertClose(rotation.x, result.x, 0.01f)
        assertClose(rotation.y, result.y, 0.01f)
        assertClose(rotation.z, result.z, 0.01f)
        assertClose(rotation.w, result.w, 0.01f)
    }

    // ── makeCopy ────────────────────────────────────────────────────────────

    @Test
    fun makeCopyCreatesEqualBox() {
        val original = Box(Vector3(3f, 5f, 7f), Vector3(1f, 2f, 3f))
        val copy = original.makeCopy()
        val copySize = copy.getSize()
        val copyCenter = copy.getCenter()
        assertClose(3f, copySize.x)
        assertClose(5f, copySize.y)
        assertClose(7f, copySize.z)
        assertClose(1f, copyCenter.x)
        assertClose(2f, copyCenter.y)
        assertClose(3f, copyCenter.z)
    }

    @Test
    fun makeCopyKeepsTheRotation() {
        val original = Box().apply { setRotation(Quaternion.axisAngle(Vector3(0f, 0f, 1f), 30f)) }
        val copied = original.makeCopy().getRotation()
        assertClose(original.getRotation().z, copied.z)
        assertClose(original.getRotation().w, copied.w)
    }

    @Test
    fun makeCopyIsIndependent() {
        val original = Box(Vector3(2f, 2f, 2f), Vector3(0f, 0f, 0f))
        val copy = original.makeCopy()
        original.setCenter(Vector3(99f, 99f, 99f))
        val copyCenter = copy.getCenter()
        assertClose(0f, copyCenter.x)
        assertClose(0f, copyCenter.y)
        assertClose(0f, copyCenter.z)
    }

    // ── ChangeId tracking ───────────────────────────────────────────────────

    @Test
    fun changingCenterUpdatesChangeId() {
        val box = Box()
        val idBefore = box.getId().get()
        box.setCenter(Vector3(1f, 0f, 0f))
        assertTrue(box.getId().get() != idBefore, "ChangeId should update after setCenter")
    }

    @Test
    fun changingSizeUpdatesChangeId() {
        val box = Box()
        val idBefore = box.getId().get()
        box.setSize(Vector3(5f, 5f, 5f))
        assertTrue(box.getId().get() != idBefore, "ChangeId should update after setSize")
    }

    @Test
    fun changingRotationUpdatesChangeId() {
        val box = Box()
        val idBefore = box.getId().get()
        box.setRotation(Quaternion.axisAngle(Vector3.up(), 45f))
        assertTrue(box.getId().get() != idBefore, "ChangeId should update after setRotation")
    }

    // ── Transform ───────────────────────────────────────────────────────────

    @Test
    fun transformWithIdentityPreservesBox() {
        val box = Box(Vector3(2f, 4f, 6f), Vector3(1f, 2f, 3f))
        val identity = TransformProvider { Matrix() }
        val result = box.transform(identity) as Box
        assertClose(1f, result.getCenter().x)
        assertClose(2f, result.getCenter().y)
        assertClose(3f, result.getCenter().z)
        assertClose(2f, result.getSize().x)
        assertClose(4f, result.getSize().y)
        assertClose(6f, result.getSize().z)
    }

    @Test
    fun transformCannotTransformSelf() {
        val box = Box()
        val identity = TransformProvider { Matrix() }
        assertFailsWith<IllegalArgumentException> {
            box.transform(identity, box)
        }
    }

    // ── Ray intersection with offset center ─────────────────────────────────

    @Test
    fun rayHitsOffsetBoxAtCorrectDistance() {
        val box = Box(Vector3(2f, 2f, 2f), Vector3(10f, 0f, 0f))
        val ray = Ray(Vector3(0f, 0f, 0f), Vector3(1f, 0f, 0f))
        val hit = RayHit()
        assertTrue(box.rayIntersection(ray, hit))
        // Box from 9 to 11 on X axis, so distance should be ~9
        assertClose(9f, hit.getDistance(), 0.01f)
    }

    @Test
    fun rayMissesSmallBox() {
        val box = Box(Vector3(0.1f, 0.1f, 0.1f), Vector3(100f, 100f, 100f))
        val ray = Ray(Vector3(0f, 0f, 0f), Vector3(1f, 0f, 0f))
        val hit = RayHit()
        assertFalse(box.rayIntersection(ray, hit))
    }

    // ── Rays parallel to a face of a thin box ───────────────────────────────
    //
    // The direction has a zero component along one box axis or more: dividing by it gives infinite
    // distances, so the box needs its parallel branch, on each of the three axes.

    @Test
    fun rayPerpendicularToYFaceHits_exercisesParallelOnXAndZ() {
        // 0.001 m flat box (thin slab in y axis) at the origin. Direction (0,-1,0)
        // is perpendicular to the y face (f = 1 for that slab → divide branch)
        // but parallel to the x and z faces (f = 0 → parallel branch on both).
        val box = Box(Vector3(2f, 0.001f, 2f), Vector3(0f, 0f, 0f))
        val ray = Ray(Vector3(0f, 5f, 0f), Vector3(0f, -1f, 0f))
        val hit = RayHit()
        assertTrue(
            box.rayIntersection(ray, hit),
            "Ray pointing down into a thin slab box should hit"
        )
        // Box top face is at y = 0 + 0.001/2 = 0.0005, so distance from y=5 is ~4.9995.
        assertClose(4.9995f, hit.getDistance(), 0.01f)
    }

    @Test
    fun rayParallelToXAxisFaceButOutsideYSlabMisses() {
        // Same flat slab, but ray travels along +x (parallel to top/bottom faces
        // ⇒ f = 0 for the y axis) and its origin is 5 m above the slab.
        val box = Box(Vector3(2f, 0.001f, 2f), Vector3(0f, 0f, 0f))
        val ray = Ray(Vector3(0f, 5f, 0f), Vector3(1f, 0f, 0f))
        val hit = RayHit()
        assertFalse(
            box.rayIntersection(ray, hit),
            "Ray parallel to slab faces and clearly outside the y-extent should miss"
        )
    }

    @Test
    fun rayParallelToXAxisFaceInsideYSlabHits() {
        // Ray parallel to +x (f = 0 for x slab → parallel branch), at y = 0
        // (inside the thin slab). Distance from x=-3 to box face at x=-1 is 2.
        val box = Box(Vector3(2f, 0.001f, 2f), Vector3(0f, 0f, 0f))
        val ray = Ray(Vector3(-3f, 0f, 0f), Vector3(1f, 0f, 0f))
        val hit = RayHit()
        assertTrue(
            box.rayIntersection(ray, hit),
            "Ray parallel to x face but starting inside the thin y-slab should hit"
        )
        assertClose(2f, hit.getDistance(), 0.01f)
    }

    @Test
    fun rayParallelToZAxisFaceInsideZSlabHits() {
        // Z-axis variant of the parallel-branch coverage. Thin slab in z (extent
        // 0.0005), ray traveling along +z parallel to the y face (f = 0 for y
        // slab → parallel branch on the y axis) and the x face (f = 0 for x).
        // Box at origin: z slab is [-0.0005, 0.0005], x/y extents are 1 each.
        // Origin (0, 0, -3) → near z face at z=-0.0005 → distance ~2.9995.
        val box = Box(Vector3(2f, 2f, 0.001f), Vector3(0f, 0f, 0f))
        val ray = Ray(Vector3(0f, 0f, -3f), Vector3(0f, 0f, 1f))
        val hit = RayHit()
        assertTrue(
            box.rayIntersection(ray, hit),
            "Ray parallel to x and y faces inside the thin z-slab should hit"
        )
        assertClose(2.9995f, hit.getDistance(), 0.01f)
    }

    @Test
    fun rayParallelToZAxisFaceOutsideZSlabMisses() {
        // Same thin-z slab, but ray origin outside the z-extent.
        val box = Box(Vector3(2f, 2f, 0.001f), Vector3(0f, 0f, 0f))
        val ray = Ray(Vector3(0f, 0f, 5f), Vector3(1f, 0f, 0f))
        val hit = RayHit()
        assertFalse(
            box.rayIntersection(ray, hit),
            "Ray outside the z-extent of a thin z-slab should miss"
        )
    }
}
