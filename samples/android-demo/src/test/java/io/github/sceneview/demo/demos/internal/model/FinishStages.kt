package io.github.sceneview.demo.demos.internal.model

import io.github.sceneview.demo.demos.internal.RerunMesh

/**
 * The floor ([FloorArea]) after each stage of the finish, the stages run here as [CleanModel]
 * runs them — the surface brought down for cleaning, each cleaning step, the simplification —
 * and the finished model's last: where a floor the scan had opens.
 */
internal object FinishStages {
    /** One stage's floor, at the raw floor's height, and the share of the raw floor it leaves open. */
    class Floor(val stage: String, val floor: FloorArea, val opened: Float, val triangles: Int)

    /** [raw]'s floor after each stage of the finish that gave [result], then the finished model's. */
    fun floors(raw: RerunMesh, result: CleanModelResult): List<Floor> {
        val rawFloor = FloorArea.of(raw.positions, raw.indices)
        val floors = mutableListOf(Floor("raw", rawFloor, 0f, raw.triangleCount))
        fun note(stage: String, positions: FloatArray, indices: IntArray) {
            val floor = FloorArea.of(positions, indices, rawFloor.height)
            floors += Floor(stage, floor, floor.openedOn(rawFloor), indices.size / 3)
        }
        var mesh = CleanModel.prepare(RawSurface(raw), consume = false) {}
        note("prepared", mesh.positions, mesh.indices)
        var (kept, _) = MeshCleanup.removeSmallPieces(mesh)
        mesh = kept
        note("small pieces", mesh.positions, mesh.indices)
        mesh = MeshCleanup.removeDoubledSurfaces(mesh).first
        note("doubled surfaces", mesh.positions, mesh.indices)
        MeshCleanup.smooth(mesh)
        note("smoothing", mesh.positions, mesh.indices)
        val flattening = PlaneFlattening.flatten(mesh)
        note("planes", mesh.positions, mesh.indices)
        val filled = MeshCleanup.fillSmallHoles(mesh, facePlane = flattening.facePlane, planes = flattening.planes).first
        mesh = MeshCleanup.removeCovered(filled, firstNew = mesh.triangleCount).first
        note("small holes", mesh.positions, mesh.indices)
        val textured = result.stats.texture != null
        val geometry = result.stats.geometry.copy(planes = flattening.planes.size, noiseM = flattening.noiseM)
        val simplified = CleanModel.simplify(mesh, textured, CleanModel.target(textured), CleanModel.errorCeiling(geometry)) {}
        note("simplification", simplified.positions, simplified.indices)
        val finished = checkNotNull(result.model)
        note("finished", finished.positions, finished.texturedIndices + finished.plainIndices)
        return floors
    }
}
