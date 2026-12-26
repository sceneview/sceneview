package io.github.sceneview.demo.demos.internal

import io.github.sceneview.demo.demos.internal.RerunRrdReader.Failure
import io.github.sceneview.demo.demos.internal.RerunRrdReader.PoseRow
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.ByteArrayOutputStream
import java.util.Locale
import kotlin.math.roundToInt

/**
 * What an `.rrd`'s chunks say about the space, gathered entity by entity, and the capture they
 * make. Static data follows Rerun's rule: the last value logged wins. The iOS demo's
 * `RerunRRDReader.Contents`.
 */
internal class RerunRrdContents(chunks: List<RrdChunk>) {
    private class Photo(val time: Long, val data: ByteArray, val mediaType: String?)

    /** One row of `world/points/live`: what the camera saw at [time]. */
    private class Sighting(val time: Long, val positions: FloatArray)

    private class CameraRow(val time: Long, val position: Vec3?, val orientation: RerunExportScene.Quat?)

    class Plane(val name: String) {
        var outline: List<Vec3>? = null
        var color: Int? = null
        var meshPositions: List<Vec3>? = null
        var meshTexcoords: List<Pair<Float, Float>>? = null
        var texels: ByteArray? = null
        var texelFormat: RrdChunk.TexelFormat? = null
    }

    private class Anchor(val name: String) {
        var position: Vec3? = null
        var orientation: RerunExportScene.Quat? = null
    }

    private var title: String? = null
    private var points: List<Vec3> = emptyList()
    private var pointColors: IntArray? = null
    private var densePositions: FloatArray? = null
    private var denseColors: IntArray? = null
    private var denseRadius: Float? = null
    private val sightings = ArrayList<Sighting>()
    private val cameraRows = ArrayList<CameraRow>()
    private val photos = ArrayList<Photo>()
    private var pinhole: FloatArray? = null
    private var resolution: FloatArray? = null
    private var path: List<Vec3> = emptyList()
    private val planes = LinkedHashMap<String, Plane>()
    private val anchors = LinkedHashMap<String, Anchor>()

    init {
        for (chunk in chunks) read(chunk)
    }

    private fun read(chunk: RrdChunk) {
        when (val entity = chunk.entityPath) {
            "__properties" -> last(chunk.strings("RecordingInfo:name"))?.firstOrNull()?.let { title = it }
            "world/points" -> {
                last(chunk.floatVectors("Points3D:positions", 3))?.let {
                    points = vectors3(it)
                    pointColors = null
                }
                last(chunk.uint32s("Points3D:colors"))?.let { pointColors = it }
            }
            DENSE -> {
                last(chunk.floatVectors("Points3D:positions", 3))?.let {
                    densePositions = it
                    denseColors = null
                }
                last(chunk.uint32s("Points3D:colors"))?.let { denseColors = it }
                last(chunk.floats("Points3D:radii"))?.firstOrNull()?.let { denseRadius = it }
            }
            LIVE_POINTS -> {
                val positions = chunk.floatVectors("Points3D:positions", 3)
                chunk.times?.forEachIndexed { row, time ->
                    val flat = positions?.getOrNull(row)
                    if (time != null && flat != null && flat.size >= 3) sightings += Sighting(time, flat)
                }
            }
            "world/camera" -> readCamera(chunk)
            "world/camera_path" -> last(chunk.strips("LineStrips3D:strips"))?.firstOrNull()?.let { path = it }
            else -> {
                child(PLANES_PREFIX, entity)?.let { readPlane(planes.getOrPut(it) { Plane(it) }, chunk) }
                child(ANCHORS_PREFIX, entity)?.let { readAnchor(anchors.getOrPut(it) { Anchor(it) }, chunk) }
            }
        }
    }

    private fun readCamera(chunk: RrdChunk) {
        val translations = chunk.floatVectors("Transform3D:translation", 3)
        val rotations = chunk.floatVectors("Transform3D:quaternion", 4)
        val blobs = chunk.blobs("EncodedImage:blob")
        val mediaTypes = chunk.strings("EncodedImage:media_type")
        chunk.times?.forEachIndexed { row, time ->
            if (time == null) return@forEachIndexed
            val position = translations?.get(row)?.takeIf { it.size >= 3 }?.let { Vec3(it[0], it[1], it[2]) }
            val orientation = rotations?.get(row)?.let(::quaternion)
            if (position != null || orientation != null) cameraRows += CameraRow(time, position, orientation)
            blobs?.get(row)?.firstOrNull()?.let { blob ->
                photos += Photo(time, blob, mediaTypes?.get(row)?.firstOrNull())
            }
        }
        last(chunk.floatVectors("Pinhole:image_from_camera", 9))?.let { pinhole = it }
        last(chunk.floatVectors("Pinhole:resolution", 2))?.let { resolution = it }
    }

    private fun readPlane(plane: Plane, chunk: RrdChunk) {
        last(chunk.strips("LineStrips3D:strips"))?.firstOrNull()?.let { plane.outline = it }
        last(chunk.uint32s("LineStrips3D:colors"))?.firstOrNull()?.let { plane.color = it }
        last(chunk.floatVectors("Mesh3D:vertex_positions", 3))?.let { plane.meshPositions = vectors3(it) }
        last(chunk.floatVectors("Mesh3D:vertex_texcoords", 2))?.let { flat ->
            plane.meshTexcoords = (0 until flat.size / 2).map { flat[2 * it] to flat[2 * it + 1] }
        }
        last(chunk.blobs("Mesh3D:albedo_texture_buffer"))?.firstOrNull()?.let { plane.texels = it }
        last(chunk.texelFormats("Mesh3D:albedo_texture_format"))?.firstOrNull()?.let { plane.texelFormat = it }
    }

    private fun readAnchor(anchor: Anchor, chunk: RrdChunk) {
        last(chunk.floatVectors("Transform3D:translation", 3))?.takeIf { it.size >= 3 }?.let {
            anchor.position = Vec3(it[0], it[1], it[2])
        }
        last(chunk.floatVectors("Transform3D:quaternion", 4))?.let {
            anchor.orientation = quaternion(it) ?: anchor.orientation
        }
    }

    // Capture

    private class Surface(val id: Int, val kind: DebugPlaneKind, val polygon: List<Vec3>, val texture: Texture?)

    /** The recording as a capture; [codec] re-encodes plane texels as PNG. */
    fun recording(codec: RerunImageCodec): RerunRrdReader.Recording {
        val poses = RerunRrdReader.pathPoses(resolvedPoses(), path, photos.map { it.time })
        val shots = distinctPhotos()
        val surfaces = surfaces(codec)
        val map = StaticMap()
        val dense = denseCloud()
        val hasPoints = map.shown.isNotEmpty() || dense != null
        if (poses.isEmpty() && !hasPoints && surfaces.none { it.polygon.size >= 3 }) rrdFail(Failure.NothingToReplay())
        // The session starts at 0 on the writer's timeline (seconds since the first event).
        val times = poses.map { it.time } + shots.map { it.time } + sightings.map { it.time }
        val start = minOf(0L, times.minOrNull() ?: 0L)
        val end = maxOf(start, times.maxOrNull() ?: start)

        // In time order, at one instant the pose first and the photo last like the recorder.
        val frames = shots.mapIndexed { i, shot ->
            "frames/%03d.%s".format(Locale.ROOT, i, fileExtension(shot.mediaType)) to shot
        }
        val timed = (
            poses.map { ArDebugEvent.CameraPose(it.time, pose(it.position, it.orientation)) } +
                sightings.map(map::seen) + frames.map { (path, shot) -> ArDebugEvent.Image(shot.time, path) }
            ).sortedBy { it.nanos }
        // With the sightings, the map grows as it was seen and the live points come back; the
        // static map only colours them, and gives the points no sighting kept at the start.
        // Without them (an older file, another writer), the whole map is there from the start.
        val log = listOfNotNull(map.unseen(start)) +
            surfaces.map { ArDebugEvent.Plane(start, it.id, it.kind, RerunRrdWriter.flatten(it.polygon)) } +
            anchors.values.mapNotNull { anchorEvent(start, it) } + timed

        // Photos first in the archive, as in a recorded capture; plane photos, then the dense
        // cloud's SVPC blob (a `.svscan` v2's `dense/points.bin`) after them.
        val textured = surfaces.filter { it.texture != null && it.polygon.size >= 3 }
        val files = frames.map { (path, shot) -> path to shot.data } +
            textured.map { photoPath(it) to it.texture!!.png } +
            listOfNotNull(dense?.let { ReplayDense.PATH to SvpcCodec.encode(it) })
        val media = ByteArrayOutputStream()
        val spans = files.map { (path, bytes) ->
            path to MediaSpan(media.size(), bytes.size).also { media.write(bytes) }
        }
        // In Double: hostile times cannot overflow.
        val seconds = (end.toDouble() - start.toDouble()) / NANOS_PER_SECOND
        val manifest = buildJsonObject {
            // A dense cloud makes it a `.svscan` v2 (ReplayManifest.parse); without one it stays v1.
            if (dense != null) {
                put("version", 2)
                putDense(ReplayDense(ReplayDense.PATH, dense.count, denseVoxelM(), normals = false, dense.bounds()))
            }
            lens()?.let { lens ->
                putJsonObject("intrinsics") {
                    put("width", lens.width)
                    put("height", lens.height)
                    put("fx", lens.fx)
                    put("fy", lens.fy)
                    put("cx", lens.cx)
                    put("cy", lens.cy)
                }
            }
            put("frameRate", (if (seconds > 0 && shots.size > 1) shots.size / seconds else DEFAULT_FRAME_RATE).toFloat())
            put("frames", shots.size)
            floorY(surfaces)?.let { put("floorY", finite(it)) }
            putTextures(textured.map { s -> s.texture!!.let { ReplayPlaneTexture(s.id, photoPath(s), it.origin, it.u, it.v) } })
            put("media", mediaIndex(spans))
        }.toString()
        return RerunRrdReader.Recording(
            title,
            RerunCapturePack(manifest.encodeToByteArray(), ArDebugLogWriter.writeBytes(log), media.toByteArray()),
        )
    }

    private fun photoPath(surface: Surface) = "planes/plane-${surface.id}.png"

    private fun pose(p: Vec3, q: RerunExportScene.Quat) = DebugPose(p.x, p.y, p.z, q.x, q.y, q.z, q.w)

    private fun anchorEvent(start: Long, anchor: Anchor): ArDebugEvent? {
        val position = anchor.position?.takeIf { it.isFinite() } ?: return null
        val q = anchor.orientation ?: RerunExportScene.Quat.Identity
        val finite = RerunExportScene.Quat(finite(q.x), finite(q.y), finite(q.z), finite(q.w))
        return ArDebugEvent.Anchor(start, idOf(anchor.name), pose(position, finite))
    }

    /**
     * `world/dense` as the `.svscan` v2 cloud it was exported from: finite positions, their
     * colours as `0xFFRRGGBB` (the writer's white for a point the camera never coloured stays
     * white), no normals — Rerun's `Points3D` has none. `null` without a dense point.
     */
    private fun denseCloud(): DenseCloud? {
        val flat = densePositions ?: return null
        val colors = denseColors?.takeIf { it.size * 3 == flat.size }
        val kept = (0 until flat.size / 3).filter { i ->
            flat[3 * i].isFinite() && flat[3 * i + 1].isFinite() && flat[3 * i + 2].isFinite()
        }
        if (kept.isEmpty()) return null
        val positions = FloatArray(kept.size * 3)
        kept.forEachIndexed { j, i -> System.arraycopy(flat, 3 * i, positions, 3 * j, 3) }
        val argb = IntArray(kept.size) { j -> colors?.let { argb(it[kept[j]]) } ?: 0 }
        return DenseCloud(positions, argb)
    }

    /** The dense cloud's voxel: twice the writer's half-voxel radius. */
    private fun denseVoxelM(): Float =
        denseRadius?.let { it * 2f }?.takeIf { it.isFinite() && it > 0f } ?: DenseFusion.VOXEL_M

    private fun surfaces(codec: RerunImageCodec): List<Surface> = planes.values.mapNotNull { plane ->
        val polygon = plane.outline?.filter { it.isFinite() }?.toMutableList()?.takeIf { it.isNotEmpty() }
            ?: return@mapNotNull null
        if (polygon.size >= 2 && polygon.first() == polygon.last()) polygon.removeAt(polygon.lastIndex)
        Surface(idOf(plane.name), planeKind(plane.color), polygon, Texture.of(plane, codec))
    }

    /**
     * The static map by voxel, so a sighting's points take the colour the map gave them; it
     * remembers which voxels a sighting has shown.
     */
    private inner class StaticMap {
        /** Indices of the points a replay can draw. */
        val shown = points.indices.filter { points[it].isFinite() }
        private val colors = pointColors?.takeIf { it.size == points.size }
        private val byVoxel = HashMap<Long, Int>()
        private val sighted = HashSet<Long>()

        init {
            for (i in shown) byVoxel.putIfAbsent(voxelOf(points[i]), i)
        }

        /** What the camera saw in [sighting]; a point the map has no colour for gets none. */
        fun seen(sighting: Sighting): ArDebugEvent {
            val positions = vectors3(sighting.positions).filter { it.isFinite() }
            val voxels = positions.map(::voxelOf)
            sighted += voxels
            return event(sighting.time, positions, voxels.map { byVoxel[it] })
        }

        /** The points no sighting showed, `null` when there is none. */
        fun unseen(time: Long): ArDebugEvent? =
            shown.filter { voxelOf(points[it]) !in sighted }.takeIf { it.isNotEmpty() }
                ?.let { indices -> event(time, indices.map { points[it] }, indices) }

        /** [positions], each with the colour of the map point at the same place in [indices]. */
        private fun event(time: Long, positions: List<Vec3>, indices: List<Int?>) = ArDebugEvent.Points(
            time,
            RerunRrdWriter.flatten(positions),
            confidences = null,
            colors = colors?.let { map -> IntArray(indices.size) { i -> indices[i]?.let { argb(map[it]) } ?: 0 } },
        )

        private fun voxelOf(p: Vec3) = ArDebugTrace.voxelKey(p.x, p.y, p.z)
    }

    /** Camera rows in time order, each completed with the last position and rotation seen (Rerun's latest-at). */
    private fun resolvedPoses(): List<PoseRow> {
        var position: Vec3? = null
        var orientation = RerunExportScene.Quat.Identity
        val out = ArrayList<PoseRow>()
        for (row in cameraRows.sortedBy { it.time }) {
            row.position?.let { position = it }
            row.orientation?.let { orientation = it }
            val p = position ?: continue
            if (p.isFinite() && orientation.isFinite()) out += PoseRow(row.time, p, orientation)
        }
        return out
    }

    /** The photos in time order, each once: two keyframes that shared a photo logged it twice. */
    private fun distinctPhotos(): List<Photo> {
        val out = ArrayList<Photo>()
        for (photo in photos.sortedBy { it.time }) {
            if (photo.data.isEmpty()) continue
            val last = out.lastOrNull()
            if (last == null || last.time != photo.time || !last.data.contentEquals(photo.data)) out += photo
        }
        return out
    }

    /**
     * The `Pinhole` in pixels of the photos: column-major `image_from_camera` (`fx` at 0, `fy` at 4,
     * `cx` at 6, `cy` at 7) and `[width, height]`.
     */
    private fun lens(): RerunExportScene.Lens? {
        val m = pinhole?.takeIf { it.size >= 9 } ?: return null
        val size = resolution?.takeIf { it.size >= 2 } ?: floatArrayOf(2 * m[6], 2 * m[7])
        val values = floatArrayOf(m[0], m[4], m[6], m[7], size[0], size[1])
        val valid = values.all { it.isFinite() } && m[0] > 0 && m[4] > 0 &&
            size.take(2).all { it >= 1f && it < MAX_LENS_SIZE }
        if (!valid) return null
        return RerunExportScene.Lens(size[0].roundToInt(), size[1].roundToInt(), m[0], m[4], m[6], m[7])
    }

    /** A plane photo recovered from a `Mesh3D`: the texels as PNG and the texture frame. */
    class Texture(val png: ByteArray, val origin: Vec3, val u: Vec3, val v: Vec3) {
        companion object {
            /**
             * The writer's texture coordinate of a vertex `p` is `(dot(p - origin, u) / |u|²,
             * dot(p - origin, v) / |v|²)`. With `u ⊥ v`, `p = origin + s·u + t·v`: a linear fit of
             * `p` on `(1, s, t)` gives the frame back. It is kept only when the writer's formula,
             * applied to the fitted frame, gives every vertex its texture coordinate again.
             */
            fun of(plane: Plane, codec: RerunImageCodec): Texture? {
                val positions = plane.meshPositions ?: return null
                val uvs = plane.meshTexcoords?.takeIf { it.size == positions.size && it.size >= 3 } ?: return null
                val png = image(plane, codec) ?: return null
                val (origin, u, v) = fitFrame(positions, uvs) ?: return null
                val uu = u.dot(u)
                val vv = v.dot(v)
                val edges = uu > MIN_EDGE && vv > MIN_EDGE && uu.isFinite() && vv.isFinite()
                val maps = origin.isFinite() && edges && positions.zip(uvs).all { (p, uv) ->
                    val d = p - origin
                    val ds = d.dot(u) / uu - uv.first
                    val dt = d.dot(v) / vv - uv.second
                    ds * ds + dt * dt < MAX_UV_ERROR * MAX_UV_ERROR
                }
                return if (maps) Texture(png, origin, u, v) else null
            }

            private fun image(plane: Plane, codec: RerunImageCodec): ByteArray? {
                val texels = plane.texels ?: return null
                val format = plane.texelFormat ?: return null
                return png(texels, format, codec)
            }

            /** Least squares of `p` on `(1, s, t)`: `(origin, u, v)`, `null` when degenerate. */
            private fun fitFrame(positions: List<Vec3>, uvs: List<Pair<Float, Float>>): Triple<Vec3, Vec3, Vec3>? {
                val normal = Array(3) { DoubleArray(3) }
                val rhs = Array(3) { DoubleArray(3) } // rhs[axis][row]
                for ((p, uv) in positions.zip(uvs)) {
                    if (!p.isFinite() || !uv.first.isFinite() || !uv.second.isFinite()) return null
                    val a = doubleArrayOf(1.0, uv.first.toDouble(), uv.second.toDouble())
                    val axes = doubleArrayOf(p.x.toDouble(), p.y.toDouble(), p.z.toDouble())
                    for (r in 0 until 3) {
                        for (c in 0 until 3) normal[r][c] += a[r] * a[c]
                        for (k in 0 until 3) rhs[k][r] += a[r] * axes[k]
                    }
                }
                val inverse = invert(normal) ?: return null
                val solved = rhs.map { b -> DoubleArray(3) { r -> (0 until 3).sumOf { c -> inverse[r][c] * b[c] } } }
                fun column(index: Int) =
                    Vec3(solved[0][index].toFloat(), solved[1][index].toFloat(), solved[2][index].toFloat())
                return Triple(column(0), column(1), column(2))
            }

            private fun invert(m: Array<DoubleArray>): Array<DoubleArray>? {
                val c00 = m[1][1] * m[2][2] - m[1][2] * m[2][1]
                val c01 = m[1][2] * m[2][0] - m[1][0] * m[2][2]
                val c02 = m[1][0] * m[2][1] - m[1][1] * m[2][0]
                val det = m[0][0] * c00 + m[0][1] * c01 + m[0][2] * c02
                if (kotlin.math.abs(det) <= MIN_DETERMINANT) return null
                val inverse = arrayOf(
                    doubleArrayOf(c00, m[0][2] * m[2][1] - m[0][1] * m[2][2], m[0][1] * m[1][2] - m[0][2] * m[1][1]),
                    doubleArrayOf(c01, m[0][0] * m[2][2] - m[0][2] * m[2][0], m[0][2] * m[1][0] - m[0][0] * m[1][2]),
                    doubleArrayOf(c02, m[0][1] * m[2][0] - m[0][0] * m[2][1], m[0][0] * m[1][1] - m[0][1] * m[1][0]),
                )
                return Array(3) { r -> DoubleArray(3) { c -> inverse[r][c] / det } }
            }

            /**
             * Rerun's `ColorModel`: RGB is 2, RGBA 3; `ChannelDatatype.U8` is 6. Anything else (a
             * `pixel_format` such as NV12, or wider channels) is not a plane photo the writer made.
             */
            fun png(texels: ByteArray, format: RrdChunk.TexelFormat, codec: RerunImageCodec): ByteArray? {
                val channels = when (format.colorModel ?: COLOR_MODEL_RGB) {
                    COLOR_MODEL_RGB -> RerunImageCodec.RGB
                    COLOR_MODEL_RGBA -> RerunImageCodec.RGBA
                    else -> return null
                }
                val valid = format.pixelFormat == null && (format.channelDatatype ?: CHANNEL_U8) == CHANNEL_U8 &&
                    format.width in 1..MAX_TEXTURE_SIZE && format.height in 1..MAX_TEXTURE_SIZE &&
                    texels.size >= format.width * format.height * channels
                if (!valid) return null
                val data = texels.copyOf(format.width * format.height * channels)
                return codec.encodePng(RerunImageCodec.Pixels(format.width, format.height, data, channels))
            }

            private const val COLOR_MODEL_RGB = 2L
            private const val COLOR_MODEL_RGBA = 3L
            private const val CHANNEL_U8 = 6L
            private const val MAX_TEXTURE_SIZE = 16_384
            private const val MIN_DETERMINANT = 1e-12
            private const val MIN_EDGE = 1e-12f
            private const val MAX_UV_ERROR = 1e-3f
        }
    }

    companion object {
        const val PLANES_PREFIX = "world/planes/"
        const val ANCHORS_PREFIX = "world/anchors/"

        /** What the camera saw over time, one row per observation ([RerunRrdWriter]). */
        const val LIVE_POINTS = "world/points/live"

        /** A `.svscan` v2's dense cloud, one static row ([RerunRrdWriter]). */
        const val DENSE = "world/dense"
        private const val NANOS_PER_SECOND = 1e9
        private const val DEFAULT_FRAME_RATE = 10.0
        private const val MAX_LENS_SIZE = 1e6f
        private const val FLOOR_MIN_AREA = 0.2f

        /** Whether a chunk on [entity] carries anything the replay uses; other chunks are not decoded. */
        fun reads(entity: String): Boolean =
            entity in setOf("__properties", "world/points", LIVE_POINTS, DENSE, "world/camera", "world/camera_path") ||
                child(PLANES_PREFIX, entity) != null || child(ANCHORS_PREFIX, entity) != null

        /** `world/planes/7` → `7`; `null` for any other path or a deeper one. */
        fun child(prefix: String, entity: String): String? {
            if (!entity.startsWith(prefix)) return null
            val name = entity.substring(prefix.length)
            return name.takeUnless { it.isEmpty() || '/' in it }
        }

        /** The session log's id of a plane or an anchor: its name's number, or a stable hash of it. */
        private fun idOf(name: String): Int = name.toIntOrNull() ?: name.hashCode()

        /** The writer tints each plane kind; the tint is how the kind travels. */
        private fun planeKind(color: Int?): DebugPlaneKind =
            DebugPlaneKind.entries.firstOrNull { RerunRrdWriter.planeColor(it.wireName) == color } ?: DebugPlaneKind.Unknown

        /** Rerun's `0xRRGGBBAA` as the `0xFFRRGGBB` of a capture. */
        private fun argb(rgba: Int): Int = (0xFF shl 24) or (rgba ushr 8)

        private fun finite(v: Float): Float = if (v.isFinite()) v else 0f

        /** The iOS recorder's rule: the lowest upward plane of at least 0.2 m², else the lowest upward plane. */
        private fun floorY(surfaces: List<Surface>): Float? {
            val upward = surfaces.filter { it.kind == DebugPlaneKind.Floor && it.polygon.size >= 3 }.map { it.polygon }
            val large = upward.filter { area(it) >= FLOOR_MIN_AREA }
            return large.ifEmpty { upward }.minOfOrNull { polygon -> polygon.map { it.y }.sum() / polygon.size }
        }

        /** Area of a planar polygon (Newell's method). */
        fun area(polygon: List<Vec3>): Float {
            var normal = Vec3.Zero
            for (i in polygon.indices) normal += polygon[i].cross(polygon[(i + 1) % polygon.size])
            return normal.length() / 2
        }

        fun fileExtension(mediaType: String?): String = when (mediaType) {
            RerunImageCodec.PNG -> "png"
            RerunImageCodec.WEBP -> "webp"
            else -> "jpg" // The replay decodes by content; JPEG is what the writer emits most.
        }

        private fun quaternion(xyzw: FloatArray): RerunExportScene.Quat? =
            if (xyzw.size >= 4) RerunExportScene.Quat(xyzw[0], xyzw[1], xyzw[2], xyzw[3]) else null

        private fun vectors3(flat: FloatArray): List<Vec3> =
            List(flat.size / 3) { Vec3(flat[3 * it], flat[3 * it + 1], flat[3 * it + 2]) }

        /** The last non-null row of a component, `null` when the column or every row is missing. */
        private fun <T : Any> last(rows: List<T?>?): T? = rows?.lastOrNull { it != null }
    }
}
