package io.github.sceneview.web.splat

import org.khronos.webgl.Uint8Array

internal external interface SplatDepthSort {
    val order: IntArray
    fun begin(x: Float, y: Float, z: Float, pixels: Uint8Array?)
    fun step(): Boolean
}

// Keep this factory self-contained. Its exact source also runs in the dedicated worker,
// so the CDN bundle needs no sibling script or knowledge of the hosting page's URL.
internal const val DEPTH_SORT_FACTORY = """
(function(positions, count) {
    var distances = new Float64Array(count);
    var order = new Int32Array(count);
    var x, y, z, pixels, next, root, size;

    // Extract the nearest point to the end of the array. Equal depths keep cloud order.
    function nearer(a, b) {
        return distances[a] < distances[b] || (distances[a] === distances[b] && a > b);
    }
    function sift(i, value) {
        var child = 2 * i + 1;
        while (child < size) {
            if (child + 1 < size && nearer(order[child + 1], order[child])) child++;
            if (!nearer(order[child], value)) break;
            order[i] = order[child];
            i = child;
            child = 2 * i + 1;
        }
        order[i] = value;
    }
    function write(slot, value) {
        if (pixels) {
            pixels[4 * slot] = value;
            pixels[4 * slot + 1] = value >>> 8;
            pixels[4 * slot + 2] = value >>> 16;
        }
    }
    return {
        order: order,
        begin: function(cx, cy, cz, output) {
            x = cx; y = cy; z = cz; pixels = output;
            next = 0; size = count; root = (count >>> 1) - 1;
        },
        step: function() {
            // Fixed-size slices also let pages that forbid blob workers yield between chunks.
            var budget = 2048;
            while (next < count && budget > 0) {
                var dx = positions[3 * next] - x;
                var dy = positions[3 * next + 1] - y;
                var dz = positions[3 * next + 2] - z;
                distances[next] = dx * dx + dy * dy + dz * dz;
                order[next] = next;
                next++; budget--;
            }
            while (root >= 0 && budget > 0) {
                sift(root, order[root]);
                root--; budget--;
            }
            while (size > 1 && budget > 0) {
                var nearest = order[0];
                size--;
                sift(0, order[size]);
                order[size] = nearest;
                write(size, nearest);
                budget--;
            }
            if (next < count || size > 1) return false;
            if (size === 1) write(0, order[0]);
            pixels = null;
            return true;
        }
    };
})
"""

internal fun createDepthSort(positions: FloatArray, count: Int): SplatDepthSort {
    require(count in 0..positions.size / 3) { "positions must hold 3 floats per splat" }
    val factory: dynamic = js(DEPTH_SORT_FACTORY)
    return factory(positions, count)
}
