package io.github.sceneview.demo.demos.internal.model

import io.github.sceneview.demo.demos.internal.BakePhoto
import io.github.sceneview.demo.demos.internal.RerunMarchingCubes
import io.github.sceneview.demo.demos.internal.RerunMesh
import io.github.sceneview.demo.demos.internal.RerunTsdf
import kotlin.math.abs

/** [TexturedSyntheticRoom] as [CleanModel] is given it, and the paint its model should show. */
internal object SyntheticModel {
    /** The room's depth fused and meshed as a recording's is, once for all the tests: they only read it. */
    val raw: RerunMesh by lazy {
        val tsdf = RerunTsdf()
        TexturedSyntheticRoom.frames().forEach { tsdf.integrate(it) }
        RerunMarchingCubes.extractWhole(tsdf, RerunMarchingCubes.DEFAULT_MIN_WEIGHT).mesh
    }

    fun photos(shots: List<BakePhoto>): ModelPhotos =
        ModelPhotos(TexturedSyntheticRoom.PHOTO_LENS, shots.map { shot -> ModelPhoto(shot.pose) { shot } })

    /** The room's paint at the surface nearest ([x], [y], [z]) along face [f]'s normal; `null` past [MAX_MISS_M]. */
    fun truth(x: Float, y: Float, z: Float, normals: FloatArray, f: Int): Int? {
        val nx = normals[f * 3]
        val ny = normals[f * 3 + 1]
        val nz = normals[f * 3 + 2]
        val ox = x + nx * LIFT_M
        val oy = y + ny * LIFT_M
        val oz = z + nz * LIFT_M
        var best = Float.POSITIVE_INFINITY
        var color: Int? = null
        for (s in TexturedSyntheticRoom.scene.shapes) {
            val t = s.hit(ox, oy, oz, -nx, -ny, -nz)
            if (t < best) {
                best = t
                color = s.color(ox - nx * t, oy - ny * t, oz - nz * t)
            }
        }
        return color.takeIf { abs(best - LIFT_M) < MAX_MISS_M }
    }

    private const val LIFT_M = 0.05f
    private const val MAX_MISS_M = 0.04f
}
