package io.github.sceneview.demo.demos.internal

import dev.romainguy.kotlin.math.cross
import dev.romainguy.kotlin.math.length
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.geometries.Geometry
import io.github.sceneview.geometries.UvCoordinate
import io.github.sceneview.math.Position
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt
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
    val gate: CanyonMesh,
    val rotorDisc: CanyonMesh,
    val headlightBeam: CanyonMesh,
    val rockPixels: CanyonPixels,
    val waterPixels: CanyonPixels,
    val rotorPixels: CanyonPixels,
    val headlightBeamPixels: CanyonPixels,
)

internal fun buildCanyonSet(
    terrain: CanyonTerrain,
    flight: CanyonFlight,
    checkCancelled: () -> Unit = {},
): CanyonSet {
    checkCancelled()
    val rock = buildRock(terrain, flight, checkCancelled)
    checkCancelled()
    val water = buildWater(terrain, checkCancelled)
    checkCancelled()
    val dust = buildDust(flight, checkCancelled)
    checkCancelled()
    val gate = buildGateMesh()
    val rotorDisc = buildRotorDiscMesh()
    val headlightBeam = buildHeadlightBeamMesh()
    checkCancelled()
    val rockPixels = paintStrata(checkCancelled)
    checkCancelled()
    val waterPixels = paintWater(checkCancelled)
    checkCancelled()
    val rotorPixels = paintRotorBlur()
    val headlightBeamPixels = paintHeadlightBeam()
    return CanyonSet(
        rock = rock,
        water = water,
        dust = dust,
        gate = gate,
        rotorDisc = rotorDisc,
        headlightBeam = headlightBeam,
        rockPixels = rockPixels,
        waterPixels = waterPixels,
        rotorPixels = rotorPixels,
        headlightBeamPixels = headlightBeamPixels,
    )
}

private const val STATIONS = 320
/** Radial samples on one bank: 0.20 m on the cliff faces so shadows stay smooth, lighter outside. */
private val bankOffsets = listOf(1.20f, 1.80f) + List(25) { 2.05f + it * 0.20f } +
    listOf(7.4f, 8.3f, 9.5f, 10.9f, 12.6f, 14.5f, 16.6f, 19.0f)
private val outerOffsets = listOf(21.6f, 24.5f, 28.5f, 36.0f)
// The inner bank stops short of the loop's center, whatever the river's radius there.
private val rockOffsets = bankOffsets.reversed().map { -it } + 0f + bankOffsets + outerOffsets

internal val CANYON_ROCK_GRID_COLUMNS: Int get() = rockOffsets.size

/** The gorge, stone arches, and waterline river boulders as one draw call. */
private fun buildRock(
    terrain: CanyonTerrain,
    flight: CanyonFlight,
    checkCancelled: () -> Unit = {},
): CanyonMesh {
    val vertices = ArrayList<Geometry.Vertex>()
    val indices = ArrayList<Int>()
    addGrid(vertices, indices, STATIONS, rockOffsets.size, checkCancelled) { station, column ->
        val angle = angleOf(station)
        val offset = rockOffsets[column].coerceAtLeast(-CanyonTerrain.riverRadius(angle) * 0.98f)
        val point = CanyonTerrain.riverPoint(angle, offset, terrain.heightAt(angle, offset))
        point to strataUv(station.toFloat() / STATIONS, offset, point)
    }
    terrain.arches.forEachIndexed { index, arch ->
        checkCancelled()
        addArch(terrain, arch, index, vertices, indices, checkCancelled)
    }
    addWaterlineBoulders(terrain, flight, vertices, indices, checkCancelled)
    return CanyonMesh(vertices, indices)
}

private fun addArch(
    terrain: CanyonTerrain,
    arch: CanyonTerrain.Arch,
    index: Int,
    vertices: MutableList<Geometry.Vertex>,
    indices: MutableList<Int>,
    checkCancelled: () -> Unit = {},
) {
    val sides = 22
    val spans = 30
    val reach = terrain.halfWidth(arch.angle) + CanyonTerrain.WALL_RUN * 0.95f
    addGrid(vertices, indices, sides, spans + 1, checkCancelled) { side, span ->
        val across = span * 2f / spans - 1f
        // Clockwise seen from the outer wall, so the surface faces out like the ground faces up.
        val turn = -2f * PI.toFloat() * (side % sides) / sides
        val cosT = cos(turn)
        val sinT = sin(turn)
        val lump = 1f + 0.16f * canyonNoise(across * 3.8f + index * 9f, cosT * 1.6f + 5f, 77) +
            0.09f * canyonNoise(across * 10f, sinT * 3.6f + index * 4f, 78)
        // Stratified sandstone profile: smooth C-infinity cross-section with flatter caprock on top
        // and vaulted arch ceiling underneath, flaring into heavy canyon-wall abutments.
        val abutmentFlare = 1f + 0.95f * abs(across) * abs(across) * abs(across)
        val baseRadius = arch.thickness * lump * abutmentFlare
        val vertical = baseRadius * sinT * (0.76f - 0.18f * sinT)
        val along = baseRadius * 1.42f * cosT / CanyonTerrain.riverRadius(arch.angle)
        val point = CanyonTerrain.riverPoint(
            arch.angle + along, across * reach, arch.spineHeight(across) + vertical,
        )
        point to strataUv((arch.angle + along) / (2f * PI.toFloat()), across * reach, point)
    }
}

/**
 * Low sandstone boulders nestled right at the shoreline along the riverbanks (`y ≈ 0`), grounded
 * in the wet bank while emerging cleanly above both water and nearby shore triangles.
 */
private fun addWaterlineBoulders(
    terrain: CanyonTerrain,
    flight: CanyonFlight,
    vertices: MutableList<Geometry.Vertex>,
    indices: MutableList<Int>,
    checkCancelled: () -> Unit = {},
) {
    val random = Random(19)
    val flightSamples = List(120) { flight.positionAt(flight.durationSeconds * it / 120f) }
    repeat(32) { idx ->
        checkCancelled()
        val angle = (idx + 0.25f + 0.5f * random.nextFloat()) * 2f * PI.toFloat() / 32f
        val side = if (idx % 2 == 0) 1f else -1f
        val half = terrain.halfWidth(angle)
        // Walk across the shallow margin to find the actual local waterline rather than a fixed offset.
        var bestOffset = side * half
        var bestDelta = Float.MAX_VALUE
        for (step in 0..16) {
            val candidateOffset = side * (half - 0.90f + step * (1.15f / 16f))
            val delta = abs(terrain.heightAt(angle, candidateOffset) + 0.01f)
            if (delta < bestDelta) {
                bestDelta = delta
                bestOffset = candidateOffset
            }
        }
        val groundY = terrain.heightAt(angle, bestOffset)
        val rx = 0.24f + 0.18f * random.nextFloat()
        val ry = 0.15f + 0.11f * random.nextFloat()
        val rz = 0.28f + 0.20f * random.nextFloat()
        if (groundY in -0.09f..0.06f) {
            val center = CanyonTerrain.riverPoint(angle, bestOffset, groundY + ry * 0.26f)
            val startIdx = vertices.size
            addRockBoulder(center, rx, ry, rz, angle, seed = idx + 101, vertices, indices)
            val addedVerts = vertices.subList(startIdx, vertices.size)
            val peak = addedVerts.maxBy { it.position.y }.position
            val peakClearance = peak.y - maxOf(0.06f, terrain.height(peak.x, peak.z) + 0.04f)
            val flightSafe = peakClearance > 0f && addedVerts.all { v ->
                flightSamples.all { length(it - v.position) > 1.75f }
            }
            if (!flightSafe) {
                vertices.subList(startIdx, vertices.size).clear()
                indices.subList(indices.size - 60, indices.size).clear()
            }
        }
    }
}

private fun addRockBoulder(
    center: Position,
    rx: Float,
    ry: Float,
    rz: Float,
    alongAngle: Float,
    seed: Int,
    vertices: MutableList<Geometry.Vertex>,
    indices: MutableList<Int>,
) {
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
        val crag = 1f + 0.20f * canyonNoise(dir.x * 2.3f + i, dir.y * 2.7f + dir.z * 1.9f, seed)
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

private fun buildWater(
    terrain: CanyonTerrain,
    checkCancelled: () -> Unit = {},
): CanyonMesh {
    val vertices = ArrayList<Geometry.Vertex>()
    val indices = ArrayList<Int>()
    addGrid(vertices, indices, STATIONS, WATER_COLUMNS + 1, checkCancelled) { station, column ->
        val angle = angleOf(station)
        val offset = (column * 2f / WATER_COLUMNS - 1f) * (terrain.halfWidth(angle) + 0.95f)
        CanyonTerrain.riverPoint(angle, offset) to
            UvCoordinate(offset / 7f + 0.5f, station * WATER_REPEATS / STATIONS)
    }
    // Perturb water vertex normals with seamless multi-directional capillary wave slopes
    // (ny >= 0.9939 > 0.99) so sunlight, sky IBL, and the dusk headlight glint across ripples.
    for (station in 0..STATIONS) {
        checkCancelled()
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
    checkCancelled: () -> Unit = {},
    point: (row: Int, column: Int) -> Pair<Position, UvCoordinate>,
) {
    val base = vertices.size
    val samples = ArrayList<Pair<Position, UvCoordinate>>((rows + 1) * columns)
    for (row in 0..rows) {
        checkCancelled()
        for (column in 0 until columns) samples.add(point(row, column))
    }
    fun at(row: Int, column: Int) = samples[row.mod(rows) * columns + column.coerceIn(0, columns - 1)].first
    for (row in 0..rows) {
        checkCancelled()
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
        checkCancelled()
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
private const val STRATA_METRES = 44f
private const val WATER_REPEATS = 26f

private const val STRATA_WIDTH = 512
private const val STRATA_HEIGHT = 896

// Bottom to top: wet dark waterline, red beds, pale marker bed, orange cliff, weathered mesa caprock.
// Lower stops mirror the original 34 m cliff rhythm scaled to STRATA_METRES = 44 m so high mesas
// never wrap v < 0 back onto the wet waterline band.
private val strata = listOf(
    0.000f to 0x452115, 0.019f to 0x703723, 0.042f to 0x9A5336, 0.073f to 0xC6875B,
    0.093f to 0xA24327, 0.139f to 0xC25B30, 0.166f to 0xE2AA79, 0.182f to 0xAC4628,
    0.232f to 0xD2703B, 0.267f to 0xE6BA8B, 0.282f to 0xBC512C, 0.340f to 0xD88249,
    0.402f to 0xB44D2B, 0.464f to 0xDE935D, 0.556f to 0xC6693D, 0.657f to 0xCF8354,
    0.773f to 0xD89768, 0.845f to 0xCE8252, 0.920f to 0xDFA273, 1.000f to 0xE4B284,
)

/** Fast zero-allocation tiled 2D value noise in `-1..1` for pixel loops. */
private fun fastTileNoise(x: Float, y: Float, seed: Int, period: Int): Float {
    val ix = floor(x).toInt()
    val iy = floor(y).toInt()
    val fx = x - ix
    val fy = y - iy
    val u = fx * fx * (3f - 2f * fx)
    val v = fy * fy * (3f - 2f * fy)
    val x0 = if (period > 0) ix.mod(period) else ix
    val x1 = if (period > 0) (ix + 1).mod(period) else ix + 1
    val y1 = iy + 1
    val a = fastHash(x0, iy, seed)
    val b = fastHash(x1, iy, seed)
    val c = fastHash(x0, y1, seed)
    val d = fastHash(x1, y1, seed)
    val ab = a + (b - a) * u
    val cd = c + (d - c) * u
    return ab + (cd - ab) * v
}

private fun fastHash(col: Int, row: Int, seed: Int): Float {
    var bits = seed xor (col * 0x1f123bb5) xor (row * 0x5f356495)
    bits = (bits xor (bits ushr 16)) * 0x045d9f3b
    bits = (bits xor (bits ushr 16)) * 0x045d9f3b
    return ((bits xor (bits ushr 16)) ushr 8) * (1f / 8388608f) - 1f
}

/** Sandstone: wet waterline, crisp sedimentary laminations, fractures, and desert varnish. */
internal fun paintStrata(checkCancelled: () -> Unit = {}): CanyonPixels {
    val pixels = IntArray(STRATA_WIDTH * STRATA_HEIGHT)
    // Precompute the 1D bed gradient + multi-frequency lamination table so each pixel only pays
    // for local warp, grain, fracture, and desert varnish.
    val bedTableSize = 2048
    val bedColors = IntArray(bedTableSize)
    val bedLamination = FloatArray(bedTableSize)
    for (k in 0 until bedTableSize) {
        val norm = k / (bedTableSize - 1f)
        val bed = norm * STRATA_METRES
        bedColors[k] = gradient(strata, norm)
        bedLamination[k] = 0.11f * fastTileNoise(3f, bed * 3.7f, 13, 0) +
            0.12f * fastTileNoise(9f, bed * 11.5f, 14, 0)
    }
    for (row in 0 until STRATA_HEIGHT) {
        checkCancelled()
        val height = row * STRATA_METRES / STRATA_HEIGHT
        val hWarp0 = height * 0.9f
        val hWarp1 = height * 2.3f
        val hGrain = height * 36f
        val hFrac = height * 0.45f
        val hStreak0 = height * 0.13f
        val hStreak1 = height * 0.2f
        val rowOffset = row * STRATA_WIDTH
        for (column in 0 until STRATA_WIDTH) {
            val u = column / STRATA_WIDTH.toFloat()
            val warp = 0.16f * fastTileNoise(u * 6f, hWarp0, 11, 6) +
                0.05f * fastTileNoise(u * 22f, hWarp1, 12, 22)
            val bedNorm = ((height + warp) / STRATA_METRES).coerceIn(0f, 1f)
            val lutIdx = (bedNorm * (bedTableSize - 1)).toInt()
            val lamination = bedLamination[lutIdx]
            val grain = 0.08f * fastTileNoise(u * 160f, hGrain, 15, 160)
            val fracRaw = 1f - abs(fastTileNoise(u * 36f, hFrac, 18, 36))
            val frac2 = fracRaw * fracRaw
            val fracture = frac2 * frac2 * frac2
            val streak = canyonSmoothstep(-0.05f, 0.95f, fastTileNoise(u * 26f, hStreak0, 16, 26)) *
                canyonSmoothstep(-0.5f, 0.7f, fastTileNoise(u * 7f, hStreak1, 17, 7))
            val light = (1f + lamination + grain) * (1f - 0.34f * streak - 0.22f * fracture)
            pixels[rowOffset + column] = shade(bedColors[lutIdx], light)
        }
    }
    return CanyonPixels(STRATA_WIDTH, STRATA_HEIGHT, pixels)
}

private const val WATER_SIZE = 384

// Bank shallows to deep emerald-jade canyon river.
private val water = listOf(0f to 0x6F7E54, 0.22f to 0x3D7E73, 0.55f to 0x106875, 1f to 0x074354)

/** Clear pebbled shallows, deep turquoise channel, crisp braided current lines, and shoreline foam. */
internal fun paintWater(checkCancelled: () -> Unit = {}): CanyonPixels {
    val pixels = IntArray(WATER_SIZE * WATER_SIZE)
    val baseRow = IntArray(WATER_SIZE)
    val edgeArr = FloatArray(WATER_SIZE)
    val bankMask = FloatArray(WATER_SIZE)
    val shallowMask = FloatArray(WATER_SIZE)
    for (column in 0 until WATER_SIZE) {
        val u = column / WATER_SIZE.toFloat()
        val edge = abs(u * 2f - 1f)
        val depth = 1f - edge
        edgeArr[column] = edge
        baseRow[column] = gradient(water, depth)
        bankMask[column] = canyonSmoothstep(0.76f, 0.97f, edge)
        shallowMask[column] = 1f - canyonSmoothstep(0.15f, 0.55f, depth)
    }
    for (row in 0 until WATER_SIZE) {
        checkCancelled()
        val v = row / WATER_SIZE.toFloat()
        val vA = v * 14f
        val vB = v * 30f
        val vFoam = v * 20f
        val rowOffset = row * WATER_SIZE
        for (column in 0 until WATER_SIZE) {
            val u = column / WATER_SIZE.toFloat()
            val streamA = 1f - abs(fastTileNoise(vA, u * 44f, 21, 14))
            val streamB = 1f - abs(fastTileNoise(vB, u * 84f, 22, 30))
            val filament = (streamA * streamA * streamA) * 0.65f + (streamB * streamB * streamB) * 0.35f
            val bankFoam = bankMask[column] *
                canyonSmoothstep(0.15f, 0.72f, fastTileNoise(vFoam, u * 52f, 24, 20))
            val foam = (canyonSmoothstep(0.58f, 0.96f, filament) * 0.26f + bankFoam * 0.52f).coerceIn(0f, 0.68f)
            val pebble = shallowMask[column] * fastTileNoise(v * 38f, u * 88f, 23, 38)
            pixels[rowOffset + column] = shade(
                blend(baseRow[column], 0xDDF4EE, foam),
                1f + 0.14f * filament + 0.10f * pebble,
            )
        }
    }
    return CanyonPixels(WATER_SIZE, WATER_SIZE, pixels)
}

private const val DUST_COUNT = 380

/** Fine sunlit speed motes streaming around the gorge corridor so velocity reads cleanly. */
private fun buildDust(
    flight: CanyonFlight,
    checkCancelled: () -> Unit = {},
): CanyonMesh {
    val random = Random(5)
    val vertices = ArrayList<Geometry.Vertex>()
    val indices = ArrayList<Int>()
    repeat(DUST_COUNT) {
        if (it and 31 == 0) checkCancelled()
        val time = random.nextFloat() * flight.durationSeconds
        val direction = flight.directionAt(time)
        val right = normalize(cross(direction, Position(0f, 1f, 0f)))
        val up = cross(right, direction)
        val turn = random.nextFloat() * 2f * PI.toFloat()
        val spread = 0.90f + 1.65f * random.nextFloat()
        val center = flight.positionAt(time) + right * (spread * cos(turn)) + up * (0.35f + spread * 0.75f * sin(turn))
        val half = direction * (0.044f + 0.062f * random.nextFloat())
        val thickness = 0.0028f + 0.0020f * random.nextFloat()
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

private fun buildGateMesh(): CanyonMesh {
    val vertices = ArrayList<Geometry.Vertex>()
    val indices = ArrayList<Int>()
    appendSweptRing(
        vertices,
        indices,
        radius = 1.0f,
        tubeRadius = CANYON_GATE_TUBE_RADIUS,
        segments = 64,
        startAngle = 0f,
        sweep = 2f * PI.toFloat(),
        closed = true,
    )
    for (quadrant in 0 until 4) {
        val centerAngle = quadrant * (PI.toFloat() * 0.5f)
        val arcHalf = 0.26f
        appendSweptRing(
            vertices, indices, radius = 0.90f, tubeRadius = 0.010f, segments = 6,
            startAngle = centerAngle - arcHalf, sweep = arcHalf * 2f, closed = false,
        )
        val radial = Position(cos(centerAngle), sin(centerAngle), 0f)
        appendSweptSegment(vertices, indices, radial * 0.90f, radial * 0.80f, tubeRadius = 0.008f)
    }
    return CanyonMesh(vertices, indices)
}

private fun appendSweptRing(
    vertices: MutableList<Geometry.Vertex>,
    indices: MutableList<Int>,
    radius: Float,
    tubeRadius: Float,
    segments: Int,
    startAngle: Float,
    sweep: Float,
    closed: Boolean,
) {
    val radialSides = 6
    val ringCount = segments + 1
    val base = vertices.size
    for (i in 0 until ringCount) {
        val a = startAngle + sweep * (if (closed) (i % segments).toFloat() / segments else i.toFloat() / segments)
        val dir = Position(cos(a), sin(a), 0f)
        val center = dir * radius
        for (j in 0 until radialSides) {
            val phi = 2f * PI.toFloat() * j / radialSides
            val normal = dir * cos(phi) + Position(0f, 0f, sin(phi))
            vertices.add(Geometry.Vertex(center + normal * tubeRadius, normalize(normal)))
        }
    }
    for (i in 0 until segments) {
        for (j in 0 until radialSides) {
            val nextJ = (j + 1) % radialSides
            val a = base + i * radialSides + j
            val b = base + (i + 1) * radialSides + j
            val c = base + i * radialSides + nextJ
            val d = base + (i + 1) * radialSides + nextJ
            indices.addAll(listOf(a, b, c, c, b, d))
        }
    }
}

private fun appendSweptSegment(
    vertices: MutableList<Geometry.Vertex>,
    indices: MutableList<Int>,
    from: Position,
    to: Position,
    tubeRadius: Float,
) {
    val radialSides = 6
    val axis = normalize(to - from)
    val tangentA = normalize(cross(axis, Position(0f, 0f, 1f)))
    val tangentB = cross(axis, tangentA)
    val base = vertices.size
    for (end in listOf(from, to)) {
        for (j in 0 until radialSides) {
            val phi = 2f * PI.toFloat() * j / radialSides
            val normal = tangentA * cos(phi) + tangentB * sin(phi)
            vertices.add(Geometry.Vertex(end + normal * tubeRadius, normalize(normal)))
        }
    }
    for (j in 0 until radialSides) {
        val nextJ = (j + 1) % radialSides
        indices.addAll(listOf(base + j, base + radialSides + j, base + nextJ))
        indices.addAll(listOf(base + nextJ, base + radialSides + j, base + radialSides + nextJ))
    }
}

/** Double-sided circular rotor disc matching the Mavic 3 swept blade radius (9.6 cm). */
private fun buildRotorDiscMesh(): CanyonMesh {
    val r = CANYON_ROTOR_RADIUS
    val vertices = listOf(
        Geometry.Vertex(Position(-r, 0f, -r), Position(0f, 1f, 0f), UvCoordinate(0f, 0f)),
        Geometry.Vertex(Position(r, 0f, -r), Position(0f, 1f, 0f), UvCoordinate(1f, 0f)),
        Geometry.Vertex(Position(r, 0f, r), Position(0f, 1f, 0f), UvCoordinate(1f, 1f)),
        Geometry.Vertex(Position(-r, 0f, r), Position(0f, 1f, 0f), UvCoordinate(0f, 1f)),
    )
    return CanyonMesh(vertices, listOf(0, 1, 2, 0, 2, 3))
}

/** Procedural translucent rotor motion-blur disc with faint tip-arc highlights. */
private fun paintRotorBlur(): CanyonPixels {
    val size = 128
    val pixels = IntArray(size * size)
    val half = (size - 1) * 0.5f
    for (row in 0 until size) {
        val dy = (row - half) / half
        for (col in 0 until size) {
            val dx = (col - half) / half
            val r = sqrt(dx * dx + dy * dy)
            val theta = atan2(dy, dx)
            val radial = canyonSmoothstep(0.16f, 0.30f, r) * (1f - canyonSmoothstep(0.84f, 0.98f, r))
            val tipBand = canyonSmoothstep(0.76f, 0.88f, r) * (1f - canyonSmoothstep(0.91f, 0.98f, r))
            val streak = 0.5f + 0.5f * cos(theta * 2f)
            val alpha = (radial * (0.12f + 0.12f * streak) + tipBand * (0.10f + 0.24f * streak)).coerceIn(0f, 0.42f)
            val lum = (210 + (45 * tipBand * streak).toInt()).coerceIn(0, 255)
            val a = (alpha * 255f).toInt().coerceIn(0, 255)
            pixels[row * size + col] = (a shl 24) or (lum shl 16) or (lum shl 8) or lum
        }
    }
    return CanyonPixels(size, size, pixels)
}

/**
 * Single slender circular cone shell ahead of the drone nose for subtle dusk lens haze without
 * nested multi-layer overdraw or a halo behind the drone belly.
 */
private fun buildHeadlightBeamMesh(): CanyonMesh {
    val vertices = ArrayList<Geometry.Vertex>()
    val indices = ArrayList<Int>()
    val sides = 14
    val length = 0.95f
    val nearRadius = 0.012f
    val farRadius = 0.16f
    val drop = -length * 0.07f
    for (ring in 0..1) {
        val z = if (ring == 0) 0f else -length
        val cy = if (ring == 0) 0f else drop
        val r = if (ring == 0) nearRadius else farRadius
        val u = ring.toFloat()
        for (s in 0..sides) {
            val a = 2f * PI.toFloat() * (s % sides) / sides
            val nx = cos(a)
            val ny = sin(a)
            vertices.add(
                Geometry.Vertex(
                    Position(nx * r, cy + ny * r, z),
                    normalize(Position(nx, ny, 0.25f)),
                    UvCoordinate(u, 0.5f),
                ),
            )
        }
    }
    val stride = sides + 1
    for (s in 0 until sides) {
        val a = s
        val b = stride + s
        indices.addAll(listOf(a, b, a + 1, a + 1, b, b + 1))
    }
    return CanyonMesh(vertices, indices)
}

/** Smooth axial falloff for the dusk headlight cone shell. */
private fun paintHeadlightBeam(): CanyonPixels {
    val width = 128
    val height = 16
    val pixels = IntArray(width * height)
    for (col in 0 until width) {
        val u = col / (width - 1f)
        val axial = canyonSmoothstep(0.02f, 0.14f, u) * (1f - u) * (1f - u)
        val alpha = (0.085f * axial).coerceIn(0f, 1f)
        val a = (alpha * 255f).toInt().coerceIn(0, 255)
        val pixel = (a shl 24) or (255 shl 16) or (235 shl 8) or 204
        for (row in 0 until height) pixels[row * width + col] = pixel
    }
    return CanyonPixels(width, height, pixels)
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
