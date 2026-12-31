package io.github.sceneview.demo.demos.internal

import dev.romainguy.kotlin.math.cross
import dev.romainguy.kotlin.math.dot
import dev.romainguy.kotlin.math.length
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.geometries.Geometry
import io.github.sceneview.geometries.UvCoordinate
import io.github.sceneview.math.Color
import io.github.sceneview.math.Position
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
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
    val riverbed: CanyonMesh,
    val water: CanyonMesh,
    val foliage: CanyonMesh,
    val dust: CanyonMesh,
    val gate: CanyonMesh,
    val rotorDisc: CanyonMesh,
    val headlightBeam: CanyonMesh,
    val rotorPixels: CanyonPixels,
)

internal fun buildCanyonSet(
    terrain: CanyonTerrain,
    flight: CanyonFlight,
    checkCancelled: () -> Unit = {},
): CanyonSet {
    checkCancelled()
    val rock = buildRock(terrain, flight, checkCancelled)
    checkCancelled()
    val riverbed = buildRiverbed(terrain, checkCancelled)
    checkCancelled()
    val water = buildWater(terrain, checkCancelled)
    checkCancelled()
    val foliage = buildFoliage(terrain, flight, checkCancelled)
    checkCancelled()
    val dust = buildDust(flight, checkCancelled)
    checkCancelled()
    val gate = buildGateMesh()
    val rotorDisc = buildRotorDiscMesh()
    val headlightBeam = buildHeadlightBeamMesh()
    checkCancelled()
    val rotorPixels = paintRotorBlur()
    return CanyonSet(
        rock = rock,
        riverbed = riverbed,
        water = water,
        foliage = foliage,
        dust = dust,
        gate = gate,
        rotorDisc = rotorDisc,
        headlightBeam = headlightBeam,
        rotorPixels = rotorPixels,
    )
}

private const val STATIONS = 384
private const val BANK_COLUMNS = 24
private const val RIVERBED_COLUMNS = 10
private const val WATER_COLUMNS = 12
private const val STRATA_REPEATS = 18f
internal const val CANYON_STRATA_METRES = 18f
internal const val CANYON_ROCK_STATIONS = STATIONS
internal const val CANYON_ARCH_SIDES = 22
internal const val CANYON_ARCH_SPANS = 36
internal const val CANYON_ARCH_VERTEX_COUNT = (CANYON_ARCH_SIDES + 1) * (CANYON_ARCH_SPANS + 1)
internal const val CANYON_BOULDER_VERTEX_COUNT = 162
private const val WATER_REPEATS = 26f

// Radial span past each shoreline contour (0.0m at waterline up to distant monument rims at 48m).
private val bankDepthSteps = listOf(
    0.00f, 0.16f, 0.34f, 0.56f, 0.80f, 1.08f, 1.40f, 1.76f, 2.16f, 2.60f,
    3.12f, 3.72f, 4.44f, 5.30f, 6.40f, 7.80f, 9.50f, 11.5f, 14.0f, 17.5f,
    22.0f, 28.0f, 36.0f, 48.0f,
)

internal val CANYON_ROCK_GRID_COLUMNS: Int get() = BANK_COLUMNS

/** Finds the radial offset where `terrain.heightAt(angle, offset)` meets `y = 0` on [side] (-1 or +1). */
private fun findShoreOffset(terrain: CanyonTerrain, angle: Float, side: Float): Float {
    val half = terrain.halfWidth(angle)
    var lo = half - 1.35f
    var hi = half + 1.45f
    repeat(8) {
        val mid = (lo + hi) * 0.5f
        if (terrain.heightAt(angle, side * mid) < 0f) lo = mid else hi = mid
    }
    return ((lo + hi) * 0.5f).coerceAtMost(CanyonTerrain.riverRadius(angle) * 0.90f)
}

/**
 * The above-water gorge walls, stepped mesas, and angular shoreline boulders as one draw call.
 * Every vertex stays at `y >= 0` so the planar river mirror never suffers underwater occlusion.
 */
private fun buildRock(
    terrain: CanyonTerrain,
    flight: CanyonFlight,
    checkCancelled: () -> Unit = {},
): CanyonMesh {
    val vertices = ArrayList<Geometry.Vertex>()
    val indices = ArrayList<Int>()
    for (side in listOf(-1f, 1f)) {
        val invertWinding = side < 0f
        val shoreOffsets = FloatArray(STATIONS + 1) { station ->
            findShoreOffset(terrain, angleOf(station), side)
        }
        val heights = Array(STATIONS + 1) { FloatArray(BANK_COLUMNS) }
        val positions = Array(STATIONS + 1) { Array(BANK_COLUMNS) { Position() } }
        for (station in 0..STATIONS) {
            checkCancelled()
            val angle = angleOf(station)
            val shore = shoreOffsets[station]
            val maxInnerReach = CanyonTerrain.riverRadius(angle) * 0.96f
            for (col in 0 until BANK_COLUMNS) {
                val radial = (shore + bankDepthSteps[col]).coerceAtMost(maxInnerReach)
                val offset = side * radial
                val rawH = terrain.heightAt(angle, offset)
                val y = if (col == 0) 0f else max(rawH, 0f)
                heights[station][col] = y
                positions[station][col] = CanyonTerrain.riverPoint(angle, offset, y)
            }
        }
        addSideGrid(
            terrain = terrain,
            side = side,
            invertWinding = invertWinding,
            positions = positions,
            heights = heights,
            vertices = vertices,
            indices = indices,
            checkCancelled = checkCancelled,
        )
    }
    terrain.arches.forEachIndexed { index, arch ->
        checkCancelled()
        addArch(terrain, arch, index, vertices, indices, checkCancelled)
    }
    addWaterlineBoulders(terrain, flight, vertices, indices, checkCancelled)
    return CanyonMesh(vertices, indices)
}

private const val ARCH_REACH_WALL_FACTOR = 2.15f

/**
 * Natural Navajo sandstone arch anchored deep into both canyon walls (`across = ±1`), with a
 * weathered flat caprock spine on top, carved vaulted underside, and zero mid-air stumps.
 */
private fun addArch(
    terrain: CanyonTerrain,
    arch: CanyonTerrain.Arch,
    index: Int,
    vertices: MutableList<Geometry.Vertex>,
    indices: MutableList<Int>,
    checkCancelled: () -> Unit = {},
) {
    val reach = terrain.halfWidth(arch.angle) + CanyonTerrain.WALL_RUN * ARCH_REACH_WALL_FACTOR
    addGrid(vertices, indices, CANYON_ARCH_SIDES, CANYON_ARCH_SPANS + 1, checkCancelled) { side, span ->
        val across = span * 2f / CANYON_ARCH_SPANS - 1f
        val turn = -2f * PI.toFloat() * (side % CANYON_ARCH_SIDES) / CANYON_ARCH_SIDES
        val cosT = cos(turn)
        val sinT = sin(turn)
        val shoulder = canyonSmoothstep(0.32f, 0.88f, abs(across))
        val chiseledNoise = 0.28f * canyonNoise(across * 4.2f + index * 9f, cosT * 2.1f + 5f, 77) +
            0.16f * canyonNoise(across * 10.5f, sinT * 3.6f + index * 4f, 78)
        val keystone = 1f - 0.16f * (1f - shoulder)
        val lump = keystone * (1f + (1f - 0.38f * shoulder) * chiseledNoise)
        // Stratified sandstone cap on top (flatter rim) + carved craggy underside + massive cliff piers.
        val flatCap = if (sinT > 0f) 0.44f else 1.12f
        val verticalFlare = if (sinT < 0f) 1f + 1.65f * shoulder else 1f + 0.95f * shoulder
        val horizFlare = 1f + 1.45f * shoulder
        val vertical = arch.thickness * lump * sinT * flatCap * verticalFlare
        val along = arch.thickness * lump * horizFlare * 1.48f * cosT / CanyonTerrain.riverRadius(arch.angle)
        val y = max(arch.spineHeight(across) + vertical, 1.5f)
        val point = CanyonTerrain.riverPoint(arch.angle + along, across * reach, y)
        val ao = (0.72f + 0.28f * max(0f, sinT)).coerceIn(0.45f, 1.0f)
        val cliff = 0.85f * (1f - shoulder * 0.25f)
        val patina = 0.5f + 0.5f * canyonNoise(point.x * 0.08f, point.z * 0.08f, 93)
        Geometry.Vertex(
            position = point,
            normal = Position(0f, 1f, 0f),
            uvCoordinate = strataUv((arch.angle + along) / (2f * PI.toFloat()), across * reach, point),
            color = Color(ao, cliff, patina, 0f),
        )
    }
}

private fun addSideGrid(
    terrain: CanyonTerrain,
    side: Float,
    invertWinding: Boolean,
    positions: Array<Array<Position>>,
    heights: Array<FloatArray>,
    vertices: MutableList<Geometry.Vertex>,
    indices: MutableList<Int>,
    checkCancelled: () -> Unit,
) {
    val base = vertices.size
    for (station in 0..STATIONS) {
        checkCancelled()
        val rPrev = (station - 1).mod(STATIONS)
        val rCurr = station.mod(STATIONS)
        val rNext = (station + 1).mod(STATIONS)
        val angle = angleOf(station)
        val barFactor = terrain.pointBarFactor(angle, side)
        val along = station.toFloat() / STATIONS
        for (col in 0 until BANK_COLUMNS) {
            val cPrev = (col - 1).coerceAtLeast(0)
            val cNext = (col + 1).coerceAtMost(BANK_COLUMNS - 1)
            val pL = positions[rCurr][cPrev]
            val pR = positions[rCurr][cNext]
            val pD = positions[rPrev][col]
            val pU = positions[rNext][col]
            val dAcross = pR - pL
            val dAlong = pU - pD
            val rawN = if (invertWinding) cross(dAcross, dAlong) else cross(dAlong, dAcross)
            val nLen = length(rawN)
            val normal = if (nLen > 1e-6f) rawN / nLen else Position(0f, 1f, 0f)

            val p = positions[rCurr][col]
            // Local concavity AO: recesses and terrace bases sit in deeper shadow than exposed ledges.
            val avgNeighborY = 0.25f * (heights[rCurr][cPrev] + heights[rCurr][cNext] + heights[rPrev][col] + heights[rNext][col])
            val concavity = (avgNeighborY - p.y).coerceIn(-0.4f, 1.2f)
            val ledgeCrease = canyonSmoothstep(0.05f, 0.75f, concavity) * 0.42f
            val baseShadow = 0.88f + 0.12f * canyonSmoothstep(0f, 1.2f, p.y)
            val vertexAO = (baseShadow - ledgeCrease).coerceIn(0.30f, 1.0f)

            val cliffMask = canyonSmoothstep(0.28f, 0.75f, 1f - abs(normal.y))
            val patinaBias = 0.5f + 0.5f * canyonNoise(p.x * 0.065f + 3f, p.z * 0.065f - 2f, 91)
            val shoreMask = canyonSmoothstep(2.0f, 0.05f, p.y) * (0.45f + 0.55f * barFactor)

            vertices.add(
                Geometry.Vertex(
                    position = p,
                    normal = normal,
                    uvCoordinate = strataUv(along, side * bankDepthSteps[col], p),
                    color = Color(vertexAO, cliffMask, patinaBias, shoreMask),
                ),
            )
        }
    }
    for (row in 0 until STATIONS) {
        checkCancelled()
        val rowBase = base + row * BANK_COLUMNS
        for (col in 0 until BANK_COLUMNS - 1) {
            val a = rowBase + col
            val b = a + BANK_COLUMNS
            if (!invertWinding) {
                if ((row + col) and 1 == 0) {
                    indices.add(a); indices.add(b); indices.add(a + 1)
                    indices.add(a + 1); indices.add(b); indices.add(b + 1)
                } else {
                    indices.add(a); indices.add(b); indices.add(b + 1)
                    indices.add(a); indices.add(b + 1); indices.add(a + 1)
                }
            } else {
                if ((row + col) and 1 == 0) {
                    indices.add(a); indices.add(a + 1); indices.add(b)
                    indices.add(a + 1); indices.add(b + 1); indices.add(b)
                } else {
                    indices.add(a); indices.add(b + 1); indices.add(b)
                    indices.add(a); indices.add(a + 1); indices.add(b + 1)
                }
            }
        }
    }
}

/** Submerged riverbed (`y <= 0.12m`), kept off the planar mirror layer. */
private fun buildRiverbed(
    terrain: CanyonTerrain,
    checkCancelled: () -> Unit = {},
): CanyonMesh {
    val vertices = ArrayList<Geometry.Vertex>()
    val indices = ArrayList<Int>()
    addGrid(vertices, indices, STATIONS, RIVERBED_COLUMNS + 1, checkCancelled) { station, column ->
        val angle = angleOf(station)
        val negShore = findShoreOffset(terrain, angle, -1f)
        val posShore = findShoreOffset(terrain, angle, 1f)
        val t = column.toFloat() / RIVERBED_COLUMNS
        val offset = canyonMix(-negShore - 0.18f, posShore + 0.18f, t)
        val y = terrain.heightAt(angle, offset)
        val p = CanyonTerrain.riverPoint(angle, offset, y)
        val along = station.toFloat() / STATIONS
        Geometry.Vertex(
            position = p,
            normal = Position(0f, 1f, 0f),
            uvCoordinate = strataUv(along, offset, p),
            color = Color(0.85f, 0.05f, 0.5f, 1.0f),
        )
    }
    return CanyonMesh(vertices, indices)
}

/**
 * Angular fractured sandstone boulders and fallen talus slabs along inner gravel bars and cliff
 * bases (`y >= 0`). Every boulder is checked for terrain grounding and generous flight clearance.
 */
private fun addWaterlineBoulders(
    terrain: CanyonTerrain,
    flight: CanyonFlight,
    vertices: MutableList<Geometry.Vertex>,
    indices: MutableList<Int>,
    checkCancelled: () -> Unit = {},
) {
    val random = Random(29)
    val flightSamples = List(140) { flight.positionAt(flight.durationSeconds * it / 140f) }
    val gateCenters = canyonGatePoses(flight).map { it.center }
    repeat(68) { idx ->
        checkCancelled()
        val angle = (idx + 0.15f + 0.7f * random.nextFloat()) * 2f * PI.toFloat() / 68f
        val side = if (idx % 2 == 0) 1f else -1f
        val shore = findShoreOffset(terrain, angle, side)
        val barBias = terrain.pointBarFactor(angle, side)
        // Mix heavy fallen talus blocks near cliff bases with emerging cobble clusters along banks.
        val isTalusBlock = idx % 3 == 0
        val offsetDist = if (isTalusBlock) shore + 0.28f + 0.90f * random.nextFloat() else shore - 0.14f + 0.55f * random.nextFloat()
        val offset = side * offsetDist
        val groundY = terrain.heightAt(angle, offset)
        if (groundY in -0.06f..0.85f) {
            val scaleBoost = if (isTalusBlock) 1.52f else (0.85f + 0.50f * (1f - barBias))
            val rx = (0.20f + 0.18f * random.nextFloat()) * scaleBoost
            val ry = (0.14f + 0.14f * random.nextFloat()) * scaleBoost
            val rz = (0.24f + 0.22f * random.nextFloat()) * scaleBoost
            val center = CanyonTerrain.riverPoint(angle, offset, max(groundY + ry * 0.22f, ry * 0.25f))
            val startIdx = vertices.size
            val startTriIdx = indices.size
            addFracturedBoulder(center, rx, ry, rz, angle, seed = idx + 211, vertices, indices)
            val addedVerts = vertices.subList(startIdx, vertices.size)
            val peak = addedVerts.maxBy { it.position.y }.position
            val peakClearance = peak.y - max(0.05f, terrain.height(peak.x, peak.z) + 0.03f)
            val flightSafe = peakClearance > 0f &&
                addedVerts.all { v -> flightSamples.all { length(it - v.position) > 1.75f } } &&
                gateCenters.all { length(it - center) > 1.45f }
            if (!flightSafe) {
                vertices.subList(startIdx, vertices.size).clear()
                indices.subList(startTriIdx, indices.size).clear()
            }
        }
    }
}

private fun addFracturedBoulder(
    center: Position,
    rx: Float,
    ry: Float,
    rz: Float,
    alongAngle: Float,
    seed: Int,
    vertices: MutableList<Geometry.Vertex>,
    indices: MutableList<Int>,
) {
    // Build 2-subdivided icosphere (162 vertices, 320 triangles) so foreground boulders read
    // as rugged, naturally fractured sandstone blocks rather than coarse octagonal polygons.
    val t = 1.618034f
    val baseDirs = mutableListOf(
        normalize(Position(-1f, t, 0f)), normalize(Position(1f, t, 0f)),
        normalize(Position(-1f, -t, 0f)), normalize(Position(1f, -t, 0f)),
        normalize(Position(0f, -1f, t)), normalize(Position(0f, 1f, t)),
        normalize(Position(0f, -1f, -t)), normalize(Position(0f, 1f, -t)),
        normalize(Position(t, 0f, -1f)), normalize(Position(t, 0f, 1f)),
        normalize(Position(-t, 0f, -1f)), normalize(Position(-t, 0f, 1f)),
    )
    var faces = mutableListOf(
        0, 11, 5, 0, 5, 1, 0, 1, 7, 0, 7, 10, 0, 10, 11,
        1, 5, 9, 5, 11, 4, 11, 10, 2, 10, 7, 6, 7, 1, 8,
        3, 9, 4, 3, 4, 2, 3, 2, 6, 3, 6, 8, 3, 8, 9,
        4, 9, 5, 2, 4, 11, 6, 2, 10, 8, 6, 7, 9, 8, 1,
    )
    repeat(2) {
        val midpointCache = HashMap<Long, Int>()
        fun midpoint(a: Int, b: Int): Int {
            val lo = minOf(a, b).toLong()
            val hi = maxOf(a, b).toLong()
            val key = (lo shl 16) or hi
            return midpointCache.getOrPut(key) {
                val idx = baseDirs.size
                baseDirs.add(normalize(baseDirs[a] + baseDirs[b]))
                idx
            }
        }
        val nextFaces = ArrayList<Int>(faces.size * 4)
        for (f in faces.indices step 3) {
            val v0 = faces[f]
            val v1 = faces[f + 1]
            val v2 = faces[f + 2]
            val a = midpoint(v0, v1)
            val b = midpoint(v1, v2)
            val c = midpoint(v2, v0)
            nextFaces.add(v0); nextFaces.add(a); nextFaces.add(c)
            nextFaces.add(v1); nextFaces.add(b); nextFaces.add(a)
            nextFaces.add(v2); nextFaces.add(c); nextFaces.add(b)
            nextFaces.add(a); nextFaces.add(b); nextFaces.add(c)
        }
        faces = nextFaces
    }
    val subFaces = faces

    // Two cleavage planes plus ridged crags carve rugged sandstone blocks without smooth polygons.
    val cutA = normalize(Position(cos(alongAngle + seed * 0.7f), 0.75f, sin(alongAngle + seed * 0.7f)))
    val cutB = normalize(Position(-sin(alongAngle), 0.35f, cos(alongAngle)))
    val worldPositions = Array(baseDirs.size) { i ->
        val dir = baseDirs[i]
        val planeA = max(0f, abs(dot(dir, cutA)) - 0.52f) * 0.44f
        val planeB = max(0f, abs(dot(dir, cutB)) - 0.56f) * 0.36f
        val ridge = 1f - abs(canyonNoise(dir.x * 3.4f + seed * 0.3f, dir.y * 4.2f - dir.z * 3.1f, seed + 17))
        val crag = (0.86f + 0.28f * ridge + 0.16f * canyonNoise(dir.x * 6.5f, dir.z * 6.5f + dir.y * 5f, seed + 53)) *
            (1f - planeA - planeB)
        val raw = center + Position(dir.x * rx * crag, dir.y * ry * crag, dir.z * rz * crag)
        // Never dip below y = 0 so planar mirror clipping stays 100% clean.
        Position(raw.x, max(raw.y, 0f), raw.z)
    }

    val accumNormals = Array(baseDirs.size) { Position() }
    for (f in subFaces.indices step 3) {
        val i0 = subFaces[f]
        val i1 = subFaces[f + 1]
        val i2 = subFaces[f + 2]
        val fn = cross(worldPositions[i1] - worldPositions[i0], worldPositions[i2] - worldPositions[i0])
        accumNormals[i0] += fn
        accumNormals[i1] += fn
        accumNormals[i2] += fn
    }

    val base = vertices.size
    val along = (alongAngle / (2f * PI.toFloat())).mod(1f)
    val patina = 0.5f + 0.5f * canyonNoise(center.x * 0.1f, center.z * 0.1f, seed)
    for (i in baseDirs.indices) {
        val world = worldPositions[i]
        val nLen = length(accumNormals[i])
        val normal = if (nLen > 1e-6f) accumNormals[i] / nLen else baseDirs[i]
        val baseAo = (0.56f + 0.44f * canyonSmoothstep(center.y - ry * 0.5f, center.y + ry * 0.4f, world.y))
        val cliff = canyonSmoothstep(0.20f, 0.65f, 1f - abs(normal.y))
        vertices.add(
            Geometry.Vertex(
                position = world,
                normal = normal,
                uvCoordinate = strataUv(along, world.x * 0.06f, world),
                color = Color(baseAo, cliff, patina, 0.28f * (1f - cliff)),
            ),
        )
    }
    for (idx in subFaces) indices.add(base + idx)
}

private fun buildWater(
    terrain: CanyonTerrain,
    checkCancelled: () -> Unit = {},
): CanyonMesh {
    val vertices = ArrayList<Geometry.Vertex>()
    val indices = ArrayList<Int>()
    addGrid(vertices, indices, STATIONS, WATER_COLUMNS + 1, checkCancelled) { station, column ->
        val angle = angleOf(station)
        val negShore = findShoreOffset(terrain, angle, -1f)
        val posShore = findShoreOffset(terrain, angle, 1f)
        val t = column.toFloat() / WATER_COLUMNS
        val offset = canyonMix(-negShore - 0.35f, posShore + 0.35f, t)
        val bedHeight = terrain.heightAt(angle, offset)
        val depthNorm = (-bedHeight / 0.58f).coerceIn(0f, 1f)
        val side = if (offset >= 0f) 1f else -1f
        val foamBias = 1f - terrain.pointBarFactor(angle, side)
        Geometry.Vertex(
            position = CanyonTerrain.riverPoint(angle, offset),
            normal = Position(0f, 1f, 0f),
            uvCoordinate = UvCoordinate(t, station * WATER_REPEATS / STATIONS),
            color = Color(depthNorm, foamBias, 1f, 1f),
        )
    }
    return CanyonMesh(vertices, indices)
}

/**
 * Desert sagebrush, rabbitbrush, and dry riparian grass tufts merged into one batched draw call.
 * Every plant is grounded on gentle terrain above water and kept clear of the drone and gates.
 */
private fun buildFoliage(
    terrain: CanyonTerrain,
    flight: CanyonFlight,
    checkCancelled: () -> Unit = {},
): CanyonMesh {
    val vertices = ArrayList<Geometry.Vertex>()
    val indices = ArrayList<Int>()
    val random = Random(73)
    val flightSamples = List(140) { flight.positionAt(flight.durationSeconds * it / 140f) }
    val gateCenters = canyonGatePoses(flight).map { it.center }

    repeat(420) { idx ->
        if (idx and 15 == 0) checkCancelled()
        val angle = (idx + random.nextFloat()) * 2f * PI.toFloat() / 420f
        val side = if (idx % 2 == 0) 1f else -1f
        val shore = findShoreOffset(terrain, angle, side)
        // Alternate between low riparian grass/reeds near water banks and hardy desert tufts on flat ledges.
        val riparian = idx % 3 != 0
        val radial = if (riparian) {
            shore + 0.16f + 1.10f * random.nextFloat()
        } else {
            shore + 2.6f + 8.5f * random.nextFloat()
        }
        val offset = side * radial.coerceAtMost(CanyonTerrain.riverRadius(angle) * 0.90f)
        val p = CanyonTerrain.riverPoint(angle, offset)
        val y = terrain.height(p.x, p.z)
        val minClearY = if (riparian) 0.12f else 1.2f
        if (y < minClearY) return@repeat

        val eps = 0.24f
        val hx = (terrain.height(p.x + eps, p.z) - terrain.height(p.x - eps, p.z)) / (2f * eps)
        val hz = (terrain.height(p.x, p.z + eps) - terrain.height(p.x, p.z - eps)) / (2f * eps)
        val slopeNy = 1f / sqrt(1f + hx * hx + hz * hz)
        if (slopeNy < 0.85f) return@repeat

        val root = Position(p.x, y - 0.04f, p.z)
        if (flightSamples.any { length(it - root) < 1.95f }) return@repeat
        if (gateCenters.any { length(it - root) < 1.65f }) return@repeat

        addGrassTuft(root, riparian, random, vertices, indices)
    }
    return CanyonMesh(vertices, indices)
}

private fun addGrassTuft(
    root: Position,
    riparian: Boolean,
    random: Random,
    vertices: MutableList<Geometry.Vertex>,
    indices: MutableList<Int>,
) {
    val bladeCount = if (riparian) 9 else 11
    val heightScale = if (riparian) 0.26f + 0.22f * random.nextFloat() else 0.28f + 0.24f * random.nextFloat()
    val leanColor = if (riparian) {
        Color(
            0.22f + 0.10f * random.nextFloat(),
            0.21f + 0.06f * random.nextFloat(),
            0.09f + 0.03f * random.nextFloat(),
            1f,
        )
    } else {
        // Silvery dry desert sage/rabbitbrush sprays rendered purely with tapered 3D sprigs.
        Color(
            0.16f + 0.06f * random.nextFloat(),
            0.18f + 0.06f * random.nextFloat(),
            0.10f + 0.04f * random.nextFloat(),
            1f,
        )
    }
    val spreadScale = if (riparian) 1.0f else 1.45f
    for (b in 0 until bladeCount) {
        val yaw = (b + random.nextFloat() * 0.65f) * 2f * PI.toFloat() / bladeCount
        val dir = Position(cos(yaw), 0f, sin(yaw))
        val side = Position(-dir.z, 0f, dir.x)
        val reach = (0.12f + 0.14f * random.nextFloat()) * spreadScale
        val h = heightScale * (0.72f + 0.48f * random.nextFloat())
        val wBase = 0.020f * spreadScale
        val wMid = 0.012f * spreadScale
        val n = normalize(Position(-dir.x * 0.3f, 0.95f, -dir.z * 0.3f))
        val p0 = root + side * wBase
        val p1 = root - side * wBase
        val p2 = root + dir * (reach * 0.48f) + Position(0f, h * 0.56f, 0f) + side * wMid
        val p3 = root + dir * (reach * 0.48f) + Position(0f, h * 0.56f, 0f) - side * wMid
        val tip = root + dir * reach + Position(0f, h, 0f)
        val base = vertices.size
        vertices.add(Geometry.Vertex(p0, n, color = leanColor.copy(w = 0f)))
        vertices.add(Geometry.Vertex(p1, n, color = leanColor.copy(w = 0f)))
        vertices.add(Geometry.Vertex(p2, n, color = leanColor.copy(w = 0.55f)))
        vertices.add(Geometry.Vertex(p3, n, color = leanColor.copy(w = 0.55f)))
        vertices.add(Geometry.Vertex(tip, n, color = leanColor.copy(w = 1f)))
        indices.add(base); indices.add(base + 1); indices.add(base + 2)
        indices.add(base + 1); indices.add(base + 3); indices.add(base + 2)
        indices.add(base + 2); indices.add(base + 3); indices.add(base + 4)
    }
}

/**
 * A grid of [rows] that closes on itself and [columns] samples across, using caller-supplied
 * vertex attributes. The last row repeats the first so texture coordinates wrap seamlessly.
 */
private fun addGrid(
    vertices: MutableList<Geometry.Vertex>,
    indices: MutableList<Int>,
    rows: Int,
    columns: Int,
    checkCancelled: () -> Unit = {},
    point: (row: Int, column: Int) -> Geometry.Vertex,
) {
    val base = vertices.size
    val count = (rows + 1) * columns
    val grid = ArrayList<Geometry.Vertex>(count)
    for (row in 0..rows) {
        checkCancelled()
        for (column in 0 until columns) {
            grid.add(point(row, column))
        }
    }
    for (row in 0..rows) {
        checkCancelled()
        val rPrev = (row - 1).mod(rows) * columns
        val rCurr = row.mod(rows) * columns
        val rNext = (row + 1).mod(rows) * columns
        val currRow = row * columns
        for (column in 0 until columns) {
            val cPrev = (column - 1).coerceAtLeast(0)
            val cNext = (column + 1).coerceAtMost(columns - 1)
            val pL = grid[rCurr + cPrev].position
            val pR = grid[rCurr + cNext].position
            val pD = grid[rPrev + column].position
            val pU = grid[rNext + column].position
            val dx = pR.x - pL.x
            val dy = pR.y - pL.y
            val dz = pR.z - pL.z
            val ex = pU.x - pD.x
            val ey = pU.y - pD.y
            val ez = pU.z - pD.z
            val nx = -(dy * ez - dz * ey)
            val ny = -(dz * ex - dx * ez)
            val nz = -(dx * ey - dy * ex)
            val len2 = nx * nx + ny * ny + nz * nz
            val unit = if (len2 > 1e-12f) {
                val invLen = 1f / sqrt(len2)
                Position(nx * invLen, ny * invLen, nz * invLen)
            } else {
                Position(0f, 1f, 0f)
            }
            val src = grid[currRow + column]
            vertices.add(src.copy(normal = unit))
        }
    }
    for (row in 0 until rows) {
        checkCancelled()
        val rowBase = base + row * columns
        for (column in 0 until columns - 1) {
            val a = rowBase + column
            val b = a + columns
            if ((row + column) and 1 == 0) {
                indices.add(a); indices.add(b); indices.add(a + 1)
                indices.add(a + 1); indices.add(b); indices.add(b + 1)
            } else {
                indices.add(a); indices.add(b); indices.add(b + 1)
                indices.add(a); indices.add(b + 1); indices.add(a + 1)
            }
        }
    }
}

private fun angleOf(station: Int) = 2f * PI.toFloat() * (station % STATIONS) / STATIONS

/**
 * Strata follow elevation with gentle organic dip; high mesa tops warp gently so plateaus read as
 * weathered sandstone caprock. Clamped strictly inside `0..1` (matches `canyon_rock_strata.png`).
 */
private fun strataUv(along: Float, offset: Float, point: Position): UvCoordinate {
    val mesaWarp = canyonSmoothstep(8.5f, 13.0f, point.y) *
        (0.50f * sin(point.x * 0.25f - point.z * 0.20f) + 0.24f * cos(point.x * 0.58f + point.z * 0.52f))
    val v = ((point.y + 0.35f * sin(point.x * 0.16f + point.z * 0.12f) + mesaWarp + 3f) / CANYON_STRATA_METRES)
        .coerceIn(0f, 1f)
    return UvCoordinate(along * STRATA_REPEATS + offset * 0.012f, v)
}

private const val DUST_COUNT = 180
private const val MIST_COUNT = 65

/**
 * Camera-facing soft circular sprite quads for sunlit desert dust motes and faint low river mist.
 * `uv0` carries quad corner `(-1..+1)`; `color` encodes `(radius / 0.5, phase, mistKind, opacity)`.
 */
private fun buildDust(
    flight: CanyonFlight,
    checkCancelled: () -> Unit = {},
): CanyonMesh {
    val random = Random(5)
    val vertices = ArrayList<Geometry.Vertex>()
    val indices = ArrayList<Int>()
    val corners = listOf(
        UvCoordinate(-1f, -1f),
        UvCoordinate(1f, -1f),
        UvCoordinate(1f, 1f),
        UvCoordinate(-1f, 1f),
    )

    fun appendMote(center: Position, radius: Float, phase: Float, kind: Float, opacity: Float) {
        val base = vertices.size
        val encoded = Color((radius / 0.5f).coerceIn(0f, 1f), phase, kind, opacity)
        for (uv in corners) {
            vertices.add(Geometry.Vertex(position = center, uvCoordinate = uv, color = encoded))
        }
        indices.add(base); indices.add(base + 1); indices.add(base + 2)
        indices.add(base); indices.add(base + 2); indices.add(base + 3)
    }

    repeat(DUST_COUNT) {
        if (it and 31 == 0) checkCancelled()
        val time = random.nextFloat() * flight.durationSeconds
        val direction = flight.directionAt(time)
        val right = normalize(cross(direction, Position(0f, 1f, 0f)))
        val up = cross(right, direction)
        val turn = random.nextFloat() * 2f * PI.toFloat()
        val spread = 0.85f + 1.85f * random.nextFloat()
        val center = flight.positionAt(time) + right * (spread * cos(turn)) + up * (0.35f + spread * 0.80f * sin(turn))
        if (center.y > 0.25f) {
            appendMote(
                center = center,
                radius = 0.016f + 0.018f * random.nextFloat(),
                phase = random.nextFloat(),
                kind = 0f,
                opacity = 0.14f + 0.16f * random.nextFloat(),
            )
        }
    }

    repeat(MIST_COUNT) {
        if (it and 15 == 0) checkCancelled()
        val angle = random.nextFloat() * 2f * PI.toFloat()
        val offset = (random.nextFloat() * 2f - 1f) * 1.6f
        val y = 0.18f + 0.34f * random.nextFloat()
        appendMote(
            center = CanyonTerrain.riverPoint(angle, offset, y),
            radius = 0.18f + 0.18f * random.nextFloat(),
            phase = random.nextFloat(),
            kind = 1f,
            opacity = 0.045f + 0.040f * random.nextFloat(),
        )
    }
    return CanyonMesh(vertices, indices)
}

/**
 * Aerospace drone-racing gate: beveled dark anodized titanium chassis (`color.a = 0`), four outer
 * stabilizer pods, and a recessed glowing inner LED track + directional reticle (`color.a = 1`).
 * Outer radial extent stays <= `1.0 + CANYON_GATE_TUBE_RADIUS` (`1.032`).
 */
private fun buildGateMesh(): CanyonMesh {
    val vertices = ArrayList<Geometry.Vertex>()
    val indices = ArrayList<Int>()
    val frameColor = Color(0.75f, 0.78f, 0.82f, 0f)
    val frameAccent = Color(0.95f, 0.98f, 1.00f, 0f)
    val ledColor = Color(1f, 1f, 1f, 1f)

    // Beveled hexagonal aerospace cross-section for the outer structural ring.
    // Kept sleek (radial span: 0.974..1.016, depth: ±0.036m) so gates glow sharply without heavy tires.
    val chassisProfile = listOf(
        0.974f to -0.016f,
        0.984f to -0.036f,
        1.008f to -0.036f,
        1.016f to -0.012f,
        1.016f to 0.012f,
        1.008f to 0.036f,
        0.984f to 0.036f,
        0.974f to 0.016f,
    )
    appendProfileRing(vertices, indices, chassisProfile, segments = 64, color = frameColor)

    // Four machined outer stabilizer pods at 45° corners (kept <= 1.028 outer radius).
    for (pod in 0 until 4) {
        val centerAngle = (pod + 0.5f) * (PI.toFloat() * 0.5f)
        val podProfile = listOf(
            0.970f to -0.024f,
            0.986f to -0.052f,
            1.018f to -0.052f,
            1.026f to -0.018f,
            1.026f to 0.018f,
            1.018f to 0.052f,
            0.986f to 0.052f,
            0.970f to 0.024f,
        )
        appendProfileArc(
            vertices, indices, podProfile, segments = 6,
            startAngle = centerAngle - 0.13f, sweep = 0.26f, color = frameAccent,
        )
    }

    // Recessed glowing LED diffuser ring + crisp rim glow so every arch shines vividly in electric blue/cyan.
    appendSweptRing(
        vertices, indices, radius = 0.962f, tubeRadius = 0.015f, segments = 64,
        startAngle = 0f, sweep = 2f * PI.toFloat(), closed = true, color = ledColor,
    )
    appendSweptRing(
        vertices, indices, radius = 0.996f, tubeRadius = 0.006f, segments = 64,
        startAngle = 0f, sweep = 2f * PI.toFloat(), closed = true, color = ledColor,
    )

    // Four directional reticle arcs and precision inward sight ticks.
    for (quadrant in 0 until 4) {
        val centerAngle = quadrant * (PI.toFloat() * 0.5f)
        val arcHalf = 0.24f
        appendSweptRing(
            vertices, indices, radius = 0.885f, tubeRadius = 0.013f, segments = 6,
            startAngle = centerAngle - arcHalf, sweep = arcHalf * 2f, closed = false, color = ledColor,
        )
        val radial = Position(cos(centerAngle), sin(centerAngle), 0f)
        appendSweptSegment(vertices, indices, radial * 0.948f, radial * 0.885f, tubeRadius = 0.011f, color = frameAccent)
        appendSweptSegment(vertices, indices, radial * 0.885f, radial * 0.785f, tubeRadius = 0.011f, color = ledColor)
    }
    return CanyonMesh(vertices, indices)
}

private fun appendProfileRing(
    vertices: MutableList<Geometry.Vertex>,
    indices: MutableList<Int>,
    profile: List<Pair<Float, Float>>,
    segments: Int,
    color: Color,
) = appendProfileArc(vertices, indices, profile, segments, startAngle = 0f, sweep = 2f * PI.toFloat(), color = color, closed = true)

private fun appendProfileArc(
    vertices: MutableList<Geometry.Vertex>,
    indices: MutableList<Int>,
    profile: List<Pair<Float, Float>>,
    segments: Int,
    startAngle: Float,
    sweep: Float,
    color: Color,
    closed: Boolean = false,
) {
    val m = profile.size
    val pNormals = Array(m) { i ->
        val prev = profile[(i - 1).mod(m)]
        val next = profile[(i + 1) % m]
        val dr = next.first - prev.first
        val dz = next.second - prev.second
        val nr = dz
        val nz = -dr
        val len = sqrt(nr * nr + nz * nz).coerceAtLeast(1e-6f)
        (nr / len) to (nz / len)
    }
    val ringCount = segments + 1
    val base = vertices.size
    for (i in 0 until ringCount) {
        val a = startAngle + sweep * (if (closed) (i % segments).toFloat() / segments else i.toFloat() / segments)
        val ca = cos(a)
        val sa = sin(a)
        for (j in 0..m) {
            val idx = j % m
            val (r, z) = profile[idx]
            val (nr, nz) = pNormals[idx]
            vertices.add(
                Geometry.Vertex(
                    position = Position(r * ca, r * sa, z),
                    normal = normalize(Position(nr * ca, nr * sa, nz)),
                    color = color,
                ),
            )
        }
    }
    val stride = m + 1
    for (i in 0 until segments) {
        for (j in 0 until m) {
            val a = base + i * stride + j
            val b = base + (i + 1) * stride + j
            val c = a + 1
            val d = b + 1
            indices.add(a); indices.add(b); indices.add(c)
            indices.add(b); indices.add(d); indices.add(c)
        }
    }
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
    color: Color,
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
            vertices.add(Geometry.Vertex(center + normal * tubeRadius, normalize(normal), color = color))
        }
    }
    for (i in 0 until segments) {
        for (j in 0 until radialSides) {
            val nextJ = (j + 1) % radialSides
            val a = base + i * radialSides + j
            val b = base + (i + 1) * radialSides + j
            val c = base + i * radialSides + nextJ
            val d = base + (i + 1) * radialSides + nextJ
            indices.add(a); indices.add(b); indices.add(c)
            indices.add(c); indices.add(b); indices.add(d)
        }
    }
}

private fun appendSweptSegment(
    vertices: MutableList<Geometry.Vertex>,
    indices: MutableList<Int>,
    from: Position,
    to: Position,
    tubeRadius: Float,
    color: Color,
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
            vertices.add(Geometry.Vertex(end + normal * tubeRadius, normalize(normal), color = color))
        }
    }
    for (j in 0 until radialSides) {
        val nextJ = (j + 1) % radialSides
        val a = base + j
        val b = base + radialSides + j
        val c = base + nextJ
        val d = base + radialSides + nextJ
        indices.add(a); indices.add(b); indices.add(c)
        indices.add(c); indices.add(b); indices.add(d)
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
 * Single slender circular cone shell ahead of the drone nose for subtle dusk lens haze.
 * Normals point cleanly outward so `canyon_beam.mat` fades silhouette edges to zero.
 */
private fun buildHeadlightBeamMesh(): CanyonMesh {
    val vertices = ArrayList<Geometry.Vertex>()
    val indices = ArrayList<Int>()
    val sides = 18
    val length = 1.85f
    val nearRadius = 0.014f
    val farRadius = 0.26f
    val drop = -length * 0.10f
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
                    normalize(Position(nx, ny, 0.20f)),
                    UvCoordinate(u, 0.5f),
                ),
            )
        }
    }
    val stride = sides + 1
    for (s in 0 until sides) {
        val a = s
        val b = stride + s
        indices.add(a); indices.add(b); indices.add(a + 1)
        indices.add(a + 1); indices.add(b); indices.add(b + 1)
    }
    return CanyonMesh(vertices, indices)
}
