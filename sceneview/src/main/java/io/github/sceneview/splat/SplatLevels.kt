package io.github.sceneview.splat

import io.github.sceneview.core.splat.SplatCloud
import java.nio.FloatBuffer
import java.nio.IntBuffer

/**
 * What a `SplatNode` has in its textures: the splats of its cloud, or fewer that stand for all of
 * them ([SplatTree]).
 *
 * An order of draw means nothing without the splats it numbers, so the two travel together
 * ([SplatOrderUpload.level]) and reach the GPU between the same two frames.
 */
internal class SplatLevel(
    /** The splats an order of this level numbers. */
    val splats: SplatCloud,
    /** `true` for the cloud's own splats: the order leaves out the ones that are not shown. */
    val isWhole: Boolean,
    private val budget: Int,
    private val shown: BooleanArray?,
    texels: SplatTexels,
) {
    private var texels: SplatTexels? = texels

    /** The texels to upload, once: the level then lives in the textures and not here. */
    fun takeTexels(): SplatTexels? = texels.also { texels = null }

    /** Whether this level is the one merged for [budget] splats among those [shown] keeps. */
    fun isMergedFor(budget: Int, shown: BooleanArray?): Boolean =
        !isWhole && this.budget == budget && this.shown === shown
}

/** The first rows of the three data textures: the [rows] that hold a level, and no more. */
internal class SplatTexels(cloud: SplatCloud, textureSize: Int) {
    val rows: Int = SplatBuffers.rows(cloud.count, textureSize)
    val positionScale: FloatBuffer
    val colorOpacity: FloatBuffer
    val rotationScale: IntBuffer

    init {
        val order = IntArray(cloud.count) { it }
        positionScale = SplatBuffers.packPositionScale(cloud, order, textureSize, rows)
        colorOpacity = SplatBuffers.packColorOpacity(cloud, order, textureSize, rows)
        rotationScale = SplatBuffers.packRotationScale(cloud, order, textureSize, rows)
    }
}

/**
 * Finds the level to draw for a budget. Costly calls (a merge reads the whole cloud, the first one
 * sorts it too), so they belong off the main thread, one at a time.
 */
internal class SplatLevels(private val cloud: SplatCloud, private val textureSize: Int) {

    /**
     * Built the first time the cloud is drawn with fewer splats, and then kept: 8 bytes per splat. A
     * cloud too large for the first frames starts that way on every device.
     */
    private var tree: SplatTree? = null

    /** The cloud's own splats, ready to upload. */
    fun whole() = SplatLevel(cloud, isWhole = true, cloud.count, shown = null, SplatTexels(cloud, textureSize))

    /**
     * The level that draws the splats [shown] keeps with at most [budget] of them, which is [last]
     * whenever that one still does.
     *
     * @param keys Scratch of at least `cloud.count` longs.
     */
    fun of(budget: Int, shown: BooleanArray?, last: SplatLevel?, keys: LongArray): SplatLevel {
        if (budget >= cloud.count || (shown != null && budget >= countShown(shown))) {
            return last?.takeIf { it.isWhole } ?: whole()
        }
        if (last != null && last.isMergedFor(budget, shown)) return last
        val tree = tree ?: SplatTree(cloud, keys).also { tree = it }
        val merged = tree.merge(budget, shown)
        return SplatLevel(merged, isWhole = false, budget, shown, SplatTexels(merged, textureSize))
    }

    private fun countShown(shown: BooleanArray): Int {
        var count = 0
        for (i in 0 until cloud.count) if (shown[i]) count++
        return count
    }
}
