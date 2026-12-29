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
/** Radial samples on one bank: dense on the cliff ledges and mesa steps, lighter underwater. */
private val bankOffsets = listOf(1.25f, 1.85f) + List(21) { 2.15f + it * 0.23f } +
    listOf(7.4f, 8.3f, 9.6f, 11.2f, 12.2f, 13.8f, 15.0f, 16.5f, 19.5f)
private val outerOffsets = listOf(21.0f, 22.4f, 25.0f, 30.0f, 38.0f)

/** The gorge, stone arches, riverbank boulders, and rim monoliths as one draw call. */
private fun buildRock(terrain: CanyonTerrain): CanyonMesh {
    val vertices = ArrayList<Geometry.Vertex>()
    val indices = ArrayList<Int>()
    // The inner bank stops short of the loop's center, whatever the river's radius there.
    val offsets = bankOffsets.reversed().map { -it } + 0f + bankOffsets + outerOffsets
    addGrid(vertices, indices, STATIONS, offsets.size) { station, column ->
        val angle = angleOf(station)
        val offset = offsets[column].coerceAtLeast(-CanyonTerrain.riverRadius(angle) * 0.98f)
        val point = CanyonTerrain.riverPoint(angle, offset, terrain.heightAt(angle, offset))
        point to strataUv(station.toFloat() / STATIONS, offset, point)
    }
    terrain.arches.forEachIndexed { index, arch -> addArch(terrain, arch, index, vertices, indices) }
    addBoulders(terrain, vertices, indices)
    return CanyonMesh(vertices, indices)
}

private fun addArch(
    terrain: CanyonTerrain,
    arch: CanyonTerrain.Arch,
    index: Int,
    vertices: MutableList<Geometry.Vertex>,
    indices: MutableList<Int>,
) {
    val sides = 22
    val spans = 30
    val reach = terrain.halfWidth(arch.angle) + CanyonTerrain.WALL_RUN * 0.95f
    addGrid(vertices, indices, sides, spans + 1) { side, span ->
        val across = span * 2f / spans - 1f
        // Clockwise seen from the outer wall, so the surface faces out like the ground faces up.
        val turn = -2f * PI.toFloat() * (side % sides) / sides
        val cosT = cos(turn)
        val sinT = sin(turn)
        val lump = 1f + 0.16f * canyonNoise(across * 3.8f + index * 9f, cosT * 1.6f + 5f, 77) +
            0.09f * canyonNoise(across * 10f, sinT * 3.6f + index * 4f, 78)
        // Stratified sandstone profile: flatter weathered caprock deck on top, vaulted arch ceiling underneath,
        // flaring smoothly into heavy canyon-wall abutments.
        val abutmentFlare = 1f + 0.95f * abs(across) * abs(across) * abs(across)
        val baseRadius = arch.thickness * lump * abutmentFlare
        val vertical = baseRadius * (if (sinT > 0f) sinT * 0.58f + 0.12f * sinT * sinT else sinT * 0.94f)
        val along = baseRadius * 1.42f * cosT / CanyonTerrain.riverRadius(arch.angle)
        val point = CanyonTerrain.riverPoint(
            arch.angle + along, across * reach, arch.spineHeight(across) + vertical,
        )
        point to strataUv((arch.angle + along) / (2f * PI.toFloat()), across * reach, point)
    }
}

/**
 * Faceted sandstone boulders along the waterline and monolith outcrops on the rim ledges,
 * kept outside the river channel and flight corridor.
 */
private fun addBoulders(
    terrain: CanyonTerrain,
    vertices: MutableList<Geometry.Vertex>,
    indices: MutableList<Int>,
) {
    val random = Random(19)
    // Waterline bank talus: keeps clear of the central river flight path while adding scale right at water level.
    repeat(36) { idx ->
        val angle = (idx + 0.35f * random.nextFloat()) * 2f * PI.toFloat() / 36f
        val side = if (idx % 2 == 0) 1f else -1f
        val offset = side * (terrain.halfWidth(angle) + 0.08f + 0.48f * random.nextFloat())
        val baseY = terrain.heightAt(angle, offset)
        val center = CanyonTerrain.riverPoint(angle, offset, baseY - 0.08f)
        val rx = 0.28f + 0.32f * random.nextFloat()
        val ry = 0.20f + 0.24f * random.nextFloat()
        val rz = 0.30f + 0.34f * random.nextFloat()
        addRockFormation(center, rx, ry, rz, angle, seed = idx + 101, vertices, indices)
    }
    // Rim monoliths and sandstone hoodoos silhouetted along the mesa crests.
    repeat(20) { idx ->
        val angle = (idx + 0.25f + 0.5f * random.nextFloat()) * 2f * PI.toFloat() / 20f
        val side = if (idx % 3 == 0) -1f else 1f
        val offset = side * (9.2f + 5.8f * random.nextFloat())
        val baseY = terrain.heightAt(angle, offset)
        val center = CanyonTerrain.riverPoint(angle, offset, baseY - 0.25f)
        val rx = 0.65f + 0.75f * random.nextFloat()
        val ry = 1.25f + 1.55f * random.nextFloat()
        val rz = 0.65f + 0.85f * random.nextFloat()
        addRockFormation(center, rx, ry, rz, angle, seed = idx + 301, vertices, indices)
    }
}

private fun addRockFormation(
    center: Position,
    rx: Float,
    ry: Float,
    rz: Float,
    alongAngle: Float,
    seed: Int,
    vertices: MutableList<Geometry.Vertex>,
    indices: MutableList<Int>,
) {
    // 12-vertex displaced icosahedron (20 triangles) for crisp faceted sandstone outcrops.
    val t = 1.618034f
    val raw = listOf(
        Position(-1f, t, 0f), Position(1f, t, 0f), Position(-1f, -t, 0f), Position(1f, -t, 0f),
        Position(0f, -1f, t), Position(0f, 1f, t), Position(0f, -1f, -t), Position(0f, 1f, -t),
        Position(t, 0f, -1f), Position(t, 0f, 1f), Position(-t, 0f, -1f), Position(-t, 0f, 1f),
    )
    val base = vertices.size
    val uBase = alongAngle / (2f * PI.toFloat())
    for ((i, v) in raw.withIndex()) {
        val dir = normalize(v)
        val crag = 1f + 0.24f * canyonNoise(dir.x * 2.3f + i, dir.y * 2.7f + dir.z * 1.9f, seed)
        val world = center + Position(dir.x * rx * crag, dir.y * ry * crag, dir.z * rz * crag)
        vertices.add(Geometry.Vertex(world, dir, strataUv(uBase, world.x * 0.05f, world)))
    }
    val faces = intArrayOf(
        0, 11, 5, 0, 5, 1, 0, 1, 7, 0, 7, 10, 0, 10, 11,
        1, 5, 9, 5, 11, 4, 11, 10, 2, 10, 7, 6, 7, 1, 8,
        3, 9, 4, 3, 4, 2, 3, 2, 6, 3, 6, 8, 3, 8, 9,
        4, 9, 5, 2, 4, 11, 6, 2, 10, 8, 6, 7, 9, 8, 1,
    )
    for (f in faces) indices.add(base + f)
}

private const val WATER_COLUMNS = 12

private fun buildWater(terrain: CanyonTerrain): CanyonMesh {
    val vertices = ArrayList<Geometry.Vertex>()
    val indices = ArrayList<Int>()
    addGrid(vertices, indices, STATIONS, WATER_COLUMNS + 1) { station, column ->
        val angle = angleOf(station)
        val offset = (column * 2f / WATER_COLUMNS - 1f) * (terrain.halfWidth(angle) + 0.95f)
        CanyonTerrain.riverPoint(angle, offset) to
            UvCoordinate(offset / 7f + 0.5f, station * WATER_REPEATS / STATIONS)
    }
    // Perturb water vertex normals with seamless multi-directional capillary wave slopes
    // (ny >= 0.9939 > 0.99) so sunlight, sky IBL, and the dusk headlight glint across ripples.
    for (station in 0..STATIONS) {
        val angle = angleOf(station)
        for (column in 0..WATER_COLUMNS) {
            val idx = station * (WATER_COLUMNS + 1) + column
            val v = vertices[idx]
            val offset = (column * 2f / WATER_COLUMNS - 1f) * (terrain.halfWidth(angle) + 0.95f)
            val nx = 0.048f * sin(angle * 24f + offset * 2.7f) + 0.030f * cos(angle * 53f - offset * 4.1f)
            val nz = 0.048f * cos(angle * 19f - offset * 3.3f) + 0.030f * sin(angle * 41f + offset * 5.2f)
            vertices[idx] = v.copy(normal = normalize(Position(nx, 1f, nz)))
        }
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
            if ((row + column) and 1 == 0) {
                indices.addAll(listOf(a, a + columns, a + 1, a + 1, a + columns, a + columns + 1))
            } else {
                indices.addAll(listOf(a, a + columns, a + columns + 1, a, a + columns + 1, a + 1))
            }
        }
    }
}

private fun angleOf(station: Int) = 2f * PI.toFloat() * (station % STATIONS) / STATIONS

/**
 * Strata follow elevation with gentle dip; higher mesa surfaces add organic rock variation so flat
 * plateaus read as weathered caprock instead of stretched stripes.
 */
private fun strataUv(along: Float, offset: Float, point: Position): UvCoordinate {
    val mesaWarp = canyonSmoothstep(8.5f, 12.5f, point.y) *
        (0.55f * sin(point.x * 0.27f - point.z * 0.21f) + 0.25f * cos(point.x * 0.62f + point.z * 0.54f))
    val v = 1f - (point.y + 0.35f * sin(point.x * 0.17f + point.z * 0.12f) + mesaWarp + 3f) / STRATA_METRES
    return UvCoordinate(along * STRATA_REPEATS + offset * 0.014f, v)
}

private const val STRATA_REPEATS = 18f
private const val STRATA_METRES = 34f
private const val WATER_REPEATS = 26f

private const val STRATA_WIDTH = 1024
private const val STRATA_HEIGHT = 1024

// Bottom to top: wet dark waterline, red beds, pale marker bed, orange cliff, weathered caprock.
private val strata = listOf(
    0.00f to 0x472216, 0.025f to 0x713824, 0.055f to 0x9C5537, 0.095f to 0xC98B5E,
    0.12f to 0xA44428, 0.18f to 0xC65E32, 0.215f to 0xEAB788, 0.235f to 0xAE4829,
    0.30f to 0xD8743E, 0.345f to 0xF1CAA0, 0.365f to 0xBF532D, 0.44f to 0xDE884E,
    0.52f to 0xB8502E, 0.60f to 0xE59D67, 0.72f to 0xCD6F42, 0.85f to 0xDF9C68,
    1.00f to 0xEAC093,
)

/** Sandstone: wet waterline, crisp sedimentary laminations, joint fractures, and desert varnish. */
internal fun paintStrata(): CanyonPixels {
    val pixels = IntArray(STRATA_WIDTH * STRATA_HEIGHT)
    for (row in 0 until STRATA_HEIGHT) {
        val height = row * STRATA_METRES / STRATA_HEIGHT
        for (column in 0 until STRATA_WIDTH) {
            val u = column / STRATA_WIDTH.toFloat()
            val warp = 0.16f * canyonNoise(u * 6f, height * 0.9f, 11, period = 6) +
                0.05f * canyonNoise(u * 22f, height * 2.3f, 12, period = 22)
            val bed = height + warp
            val lamination = 0.11f * canyonNoise(3f, bed * 3.7f, 13) +
                0.12f * canyonNoise(9f, bed * 11.5f, 14) +
                0.05f * canyonNoise(17f, bed * 28f, 19)
            val grain = 0.08f * canyonNoise(u * 220f, height * 36f, 15, period = 220) +
                0.04f * canyonNoise(u * 420f, height * 72f, 20, period = 420)
            // Thin vertical cliff fractures and rain-washed desert varnish streaks.
            val fracture = (1f - abs(canyonNoise(u * 38f, height * 0.45f, 18, period = 38))).let {
                it * it * it * it * it * it
            }
            val streak = canyonSmoothstep(-0.05f, 0.95f, canyonNoise(u * 26f, height * 0.13f, 16, period = 26)) *
                canyonSmoothstep(-0.5f, 0.7f, canyonNoise(u * 7f, height * 0.2f, 17, period = 7))
            val light = (1f + lamination + grain) * (1f - 0.34f * streak - 0.22f * fracture)
            pixels[row * STRATA_WIDTH + column] = shade(gradient(strata, bed / STRATA_METRES), light)
        }
    }
    return CanyonPixels(STRATA_WIDTH, STRATA_HEIGHT, pixels)
}

private const val WATER_SIZE = 512

// Bank shallows to deep emerald-jade canyon river.
private val water = listOf(0f to 0x6F7E54, 0.22f to 0x3D7E73, 0.55f to 0x106875, 1f to 0x074354)

/** Clear pebbled shallows, deep turquoise channel, crisp braided current lines, and shoreline foam. */
internal fun paintWater(): CanyonPixels {
    val pixels = IntArray(WATER_SIZE * WATER_SIZE)
    for (row in 0 until WATER_SIZE) {
        val v = row / WATER_SIZE.toFloat()
        for (column in 0 until WATER_SIZE) {
            val u = column / WATER_SIZE.toFloat()
            val edge = abs(u * 2f - 1f)
            val depth = 1f - edge
            val pebble = canyonNoise(v * 40f, u * 92f, 23, period = 40) * (1f - canyonSmoothstep(0.15f, 0.55f, depth))
            // Fine ridged flow filaments along the river instead of blurry spots.
            val streamA = 1f - abs(canyonNoise(v * 14f, u * 44f, 21, period = 14))
            val streamB = 1f - abs(canyonNoise(v * 30f, u * 84f, 22, period = 30))
            val filament = (streamA * streamA * streamA) * 0.65f + (streamB * streamB * streamB) * 0.35f
            val bankFoam = canyonSmoothstep(0.76f, 0.97f, edge) *
                canyonSmoothstep(0.15f, 0.72f, canyonNoise(v * 20f, u * 52f, 24, period = 20))
            val foam = (canyonSmoothstep(0.58f, 0.96f, filament) * 0.26f + bankFoam * 0.52f).coerceIn(0f, 0.68f)
            val base = gradient(water, depth)
            pixels[row * WATER_SIZE + column] = shade(
                blend(base, 0xDDF4EE, foam),
                1f + 0.14f * filament + 0.10f * pebble,
            )
        }
    }
    return CanyonPixels(WATER_SIZE, WATER_SIZE, pixels)
}

private const val DUST_COUNT = 420

/** Fine sunlit speed motes streaming around the gorge corridor so velocity reads cleanly. */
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
        val spread = 0.85f + 1.65f * random.nextFloat()
        val center = flight.positionAt(time) + right * (spread * cos(turn)) + up * (0.35f + spread * 0.75f * sin(turn))
        val half = direction * (0.032f + 0.052f * random.nextFloat())
        val thickness = 0.0018f + 0.0014f * random.nextFloat()
        val base = vertices.size
        // A fine three-sided splinter: thin from every side, six triangles.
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
