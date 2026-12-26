package io.github.sceneview.demo.demos.internal

import dev.romainguy.kotlin.math.cross
import dev.romainguy.kotlin.math.length
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.geometries.Geometry
import io.github.sceneview.geometries.UvCoordinate
import io.github.sceneview.math.Position
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** CPU-only geometry data. Filament buffers are created on the main thread. */
internal class CanyonMesh(val vertices: List<Geometry.Vertex>, val indices: List<Int>)

/** CPU-only sRGB pixels, `0xAARRGGBB`, tiling horizontally. */
internal class CanyonPixels(val width: Int, val height: Int, val argb: IntArray)

/** Everything the canyon draws: built off the main thread, uploaded on it. */
internal class CanyonSet(
    val rock: CanyonMesh,
    val water: CanyonMesh,
    val dust: CanyonMesh,
    val rockPixels: CanyonPixels,
    val waterPixels: CanyonPixels,
)

internal fun buildCanyonSet(terrain: CanyonTerrain, flight: CanyonFlight) = CanyonSet(
    rock = buildRock(terrain),
    water = buildWater(terrain),
    dust = buildDust(flight),
    rockPixels = paintStrata(),
    waterPixels = paintWater(),
)

private const val STATIONS = 320
/** Radial samples on one bank: close together on the walls, wide apart on the plateau. */
private val bankOffsets = listOf(0.8f, 1.6f) + List(26) { 2.1f + it * 0.2f } +
    listOf(7.5f, 8.2f, 9.2f, 10.6f, 11.2f, 11.8f, 12.5f, 13.3f, 14f, 14.8f, 16f, 18f, 21f)
private val outerOffsets = listOf(22.4f, 23.2f, 24.2f, 29f, 38f)

/** The gorge and its stone arches as one mesh, one material and one draw call. */
private fun buildRock(terrain: CanyonTerrain): CanyonMesh {
    val vertices = ArrayList<Geometry.Vertex>()
    val indices = ArrayList<Int>()
    // The inner bank stops short of the loop's centre, whatever the river's radius there.
    val offsets = bankOffsets.reversed().map { -it } + 0f + bankOffsets + outerOffsets
    addGrid(vertices, indices, STATIONS, offsets.size) { station, column ->
        val angle = angleOf(station)
        val offset = offsets[column].coerceAtLeast(-CanyonTerrain.riverRadius(angle) * 0.98f)
        val point = CanyonTerrain.riverPoint(angle, offset, terrain.heightAt(angle, offset))
        point to strataUv(station.toFloat() / STATIONS, offset, point)
    }
    terrain.arches.forEachIndexed { index, arch -> addArch(terrain, arch, index, vertices, indices) }
    return CanyonMesh(vertices, indices)
}

private fun addArch(
    terrain: CanyonTerrain,
    arch: CanyonTerrain.Arch,
    index: Int,
    vertices: MutableList<Geometry.Vertex>,
    indices: MutableList<Int>,
) {
    val sides = 18
    val spans = 26
    val reach = terrain.halfWidth(arch.angle) + CanyonTerrain.WALL_RUN * 0.8f
    addGrid(vertices, indices, sides, spans + 1) { side, span ->
        val across = span * 2f / spans - 1f
        // Clockwise seen from the outer wall, so the surface faces out like the ground's faces up.
        val turn = -2f * PI.toFloat() * (side % sides) / sides
        val lump = 1f + 0.2f * canyonNoise(across * 3.1f + index * 9f, cos(turn) * 1.4f + 5f, 77) +
            0.12f * canyonNoise(across * 9f, sin(turn) * 3f + index * 4f, 78)
        // The bridge thickens into the walls that carry it.
        val radius = arch.thickness * lump * (1f + 0.9f * abs(across) * abs(across) * abs(across))
        val along = radius * 1.35f * cos(turn) / CanyonTerrain.riverRadius(arch.angle)
        val point = CanyonTerrain.riverPoint(
            arch.angle + along, across * reach, arch.spineHeight(across) + radius * sin(turn),
        )
        point to strataUv((arch.angle + along) / (2f * PI.toFloat()), across * reach, point)
    }
}

private const val WATER_COLUMNS = 6

private fun buildWater(terrain: CanyonTerrain): CanyonMesh {
    val vertices = ArrayList<Geometry.Vertex>()
    val indices = ArrayList<Int>()
    addGrid(vertices, indices, STATIONS, WATER_COLUMNS + 1) { station, column ->
        val angle = angleOf(station)
        val offset = (column * 2f / WATER_COLUMNS - 1f) * (terrain.halfWidth(angle) + 0.9f)
        CanyonTerrain.riverPoint(angle, offset) to
            UvCoordinate(offset / 7f + 0.5f, station * WATER_REPEATS / STATIONS)
    }
    return CanyonMesh(vertices, indices)
}

/**
 * A grid of [rows] that closes on itself and [columns] samples across, with smooth normals taken
 * from the surface itself. The last row repeats the first so its texture coordinates can wrap.
 */
private fun addGrid(
    vertices: MutableList<Geometry.Vertex>,
    indices: MutableList<Int>,
    rows: Int,
    columns: Int,
    point: (row: Int, column: Int) -> Pair<Position, UvCoordinate>,
) {
    val base = vertices.size
    val samples = List((rows + 1) * columns) { point(it / columns, it % columns) }
    fun at(row: Int, column: Int) = samples[row.mod(rows) * columns + column.coerceIn(0, columns - 1)].first
    for (row in 0..rows) {
        for (column in 0 until columns) {
            val normal = cross(
                at(row, column + 1) - at(row, column - 1),
                at(row + 1, column) - at(row - 1, column),
            )
            val (position, uv) = samples[row * columns + column]
            val unit = if (length(normal) > 1e-6f) normalize(normal) else Position(0f, 1f, 0f)
            vertices.add(Geometry.Vertex(position, unit * -1f, uv))
        }
    }
    for (row in 0 until rows) {
        for (column in 0 until columns - 1) {
            val a = base + row * columns + column
            indices.addAll(listOf(a, a + columns, a + 1, a + 1, a + columns, a + columns + 1))
        }
    }
}

private fun angleOf(station: Int) = 2f * PI.toFloat() * (station % STATIONS) / STATIONS

/**
 * The strata are the height, tilted a little; the other axis runs along the gorge. SceneView's
 * textured materials read `v` upwards, so the image's first row, the lowest bed, is at `v = 1`.
 */
private fun strataUv(along: Float, offset: Float, point: Position) = UvCoordinate(
    along * STRATA_REPEATS + offset * 0.014f,
    1f - (point.y + 0.35f * sin(point.x * 0.17f + point.z * 0.12f) + 3f) / STRATA_METRES,
)

private const val STRATA_REPEATS = 18f
private const val STRATA_METRES = 34f
private const val WATER_REPEATS = 26f

private const val STRATA_WIDTH = 512
private const val STRATA_HEIGHT = 1024

// Bottom to top: wet foot of the wall, red beds, a pale marker bed, orange cliff, cream caprock.
private val strata = listOf(
    0.00f to 0x8A4B33, 0.08f to 0xC98B5E, 0.115f to 0xA8472B, 0.18f to 0xC65F33, 0.215f to 0xE9B384,
    0.235f to 0xB24A2A, 0.30f to 0xD8763F, 0.345f to 0xF0C79A, 0.36f to 0xC2562F, 0.44f to 0xE08B50,
    0.52f to 0xB9502F, 0.60f to 0xE7A06A, 0.75f to 0xC9683C, 1.00f to 0xF0C092,
)

/** Sandstone: broad beds, thin laminations, and the dark varnish that rain draws down a cliff. */
internal fun paintStrata(): CanyonPixels {
    val pixels = IntArray(STRATA_WIDTH * STRATA_HEIGHT)
    for (row in 0 until STRATA_HEIGHT) {
        for (column in 0 until STRATA_WIDTH) {
            val u = column / STRATA_WIDTH.toFloat()
            val height = row * STRATA_METRES / STRATA_HEIGHT
            val warp = 0.16f * canyonNoise(u * 6f, height * 0.9f, 11, period = 6) +
                0.05f * canyonNoise(u * 22f, height * 2.3f, 12, period = 22)
            val bed = height + warp
            val lamination = 0.10f * canyonNoise(3f, bed * 3.7f, 13) + 0.11f * canyonNoise(9f, bed * 11f, 14)
            val grain = 0.07f * canyonNoise(u * 128f, height * 22f, 15, period = 128)
            val streak = canyonSmoothstep(-0.05f, 0.95f, canyonNoise(u * 26f, height * 0.13f, 16, period = 26)) *
                canyonSmoothstep(-0.5f, 0.7f, canyonNoise(u * 7f, height * 0.2f, 17, period = 7))
            val light = (1f + lamination + grain) * (1f - 0.36f * streak)
            pixels[row * STRATA_WIDTH + column] = shade(gradient(strata, bed / STRATA_METRES), light)
        }
    }
    return CanyonPixels(STRATA_WIDTH, STRATA_HEIGHT, pixels)
}

private const val WATER_SIZE = 256

// Bank to mid-river.
private val water = listOf(0f to 0x6F8F6A, 0.35f to 0x2F8F86, 0.7f to 0x0E6672, 1f to 0x0A5566)

/** Green shallows against the banks, deep water in the middle, pale ripples drawn downstream. */
internal fun paintWater(): CanyonPixels {
    val pixels = IntArray(WATER_SIZE * WATER_SIZE)
    for (row in 0 until WATER_SIZE) {
        for (column in 0 until WATER_SIZE) {
            val u = column / WATER_SIZE.toFloat()
            val v = row / WATER_SIZE.toFloat()
            val depth = 1f - abs(u * 2f - 1f)
            // Sampled as (along, across) so the pattern tiles along the river.
            val ripple = canyonNoise(v * 8f, u * 26f, 21, period = 8) * 0.6f +
                canyonNoise(v * 24f, u * 60f, 22, period = 24) * 0.4f
            val foam = canyonSmoothstep(0.42f, 0.8f, ripple) * 0.55f
            val base = gradient(water, depth)
            pixels[row * WATER_SIZE + column] = shade(blend(base, 0xD8F1EA, foam), 1f + 0.18f * ripple)
        }
    }
    return CanyonPixels(WATER_SIZE, WATER_SIZE, pixels)
}

private const val DUST_COUNT = 520

/** Motes hanging along the flight line, drawn out along it: they are what makes speed visible. */
private fun buildDust(flight: CanyonFlight): CanyonMesh {
    val random = Random(5)
    val vertices = ArrayList<Geometry.Vertex>()
    val indices = ArrayList<Int>()
    repeat(DUST_COUNT) {
        val time = random.nextFloat() * flight.durationSeconds
        val direction = flight.directionAt(time)
        val right = normalize(cross(direction, Position(0f, 1f, 0f)))
        val up = cross(right, direction)
        val turn = random.nextFloat() * 2f * PI.toFloat()
        val spread = 0.55f + 1.5f * random.nextFloat()
        val center = flight.positionAt(time) + right * (spread * cos(turn)) + up * (0.4f + spread * 0.8f * sin(turn))
        val half = direction * (0.05f + 0.13f * random.nextFloat())
        val thickness = 0.0035f + 0.004f * random.nextFloat()
        val base = vertices.size
        // A three-sided splinter: thin from every side, six triangles.
        for (end in listOf(center - half, center + half)) {
            for (side in 0 until 3) {
                val a = 2f * PI.toFloat() * side / 3f
                val normal = right * cos(a) + up * sin(a)
                vertices.add(Geometry.Vertex(end + normal * thickness, normal))
            }
        }
        for (side in 0 until 3) {
            val next = (side + 1) % 3
            indices.addAll(listOf(base + side, base + next, base + side + 3))
            indices.addAll(listOf(base + next, base + next + 3, base + side + 3))
        }
    }
    return CanyonMesh(vertices, indices)
}

private fun gradient(stops: List<Pair<Float, Int>>, at: Float): Int {
    val upper = stops.indexOfFirst { it.first >= at }
    if (upper <= 0) return if (upper == 0) stops.first().second else stops.last().second
    val (from, a) = stops[upper - 1]
    val (to, b) = stops[upper]
    return blend(a, b, (at - from) / (to - from))
}

private fun blend(a: Int, b: Int, fraction: Float) = channels { shift ->
    canyonMix((a shr shift and 0xFF).toFloat(), (b shr shift and 0xFF).toFloat(), fraction)
}

private fun shade(color: Int, light: Float) = channels { shift -> (color shr shift and 0xFF) * light }

private inline fun channels(value: (shift: Int) -> Float): Int {
    var argb = 0xFF shl 24
    for (shift in 0..16 step 8) argb = argb or (value(shift).toInt().coerceIn(0, 255) shl shift)
    return argb
}
