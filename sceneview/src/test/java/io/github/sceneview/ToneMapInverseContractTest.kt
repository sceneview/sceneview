package io.github.sceneview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Colour-chain contract for the materials that cancel the View's tone mapper so their source
 * colour displays as authored: splat, video, view-texture (#4595) and Scene Semantics overlay
 * (#5102) materials.
 *
 * `createView` grades with PBR Neutral and `createARView` with Filmic. The video and view-texture
 * materials used to call Filament's `inverseTonemapSRGB()` unconditionally, which only inverts
 * Filmic, so once the default became PBR Neutral a ViewNode card or a VideoNode lost its source
 * colours. They now pick the inverse from an `inverseFilmic` parameter the node sets from its view.
 *
 * Filament grades in Rec.2020, so the inverse runs there too (#5102, then #5219 for every material
 * but the overlay). It lives in one file, `include/view_tone_map_inverse.fs`, that each of these
 * materials includes; the AR camera-stream materials include it as well (`CameraStreamColorContractTest`).
 */
class ToneMapInverseContractTest {

    private val viewMatched = listOf(
        "video_texture",
        "video_texture_chroma_key",
        "view_texture_lit",
        "view_texture_unlit",
        "semantics_overlay",
    )

    private fun source(name: String) = File("src/main/materials/$name.mat").readText()

    /** The inverse every pass-through material includes (#5219). */
    private val shared by lazy { File("src/main/materials/include/view_tone_map_inverse.fs").readText() }

    // ---- Forward Khronos PBR Neutral, and a line-for-line port of the shared GLSL inverse ----

    private fun pbrNeutral(c: DoubleArray): DoubleArray {
        val x = c.min()
        val offset = if (x < 0.08) x - 6.25 * x * x else 0.04
        val col = c.map { it - offset }
        val peak = col.max()
        if (peak < 0.76) return col.toDoubleArray()
        val (newPeak, g) = compression(peak)
        return col.map { (it * newPeak / peak) * (1.0 - g) + newPeak * g }.toDoubleArray()
    }

    private fun compression(p: Double): Pair<Double, Double> {
        val np = 1.0 - 0.0576 / (p - 0.52)
        return np to 1.0 - 1.0 / (0.15 * (p - np) + 1.0)
    }

    private fun toe(c: DoubleArray): DoubleArray {
        val m = c.min()
        val offset = if (m < 0.04) sqrt(max(m, 0.0) / 6.25) - m else 0.04
        return c.map { it + offset }.toDoubleArray()
    }

    private fun enc(v: Double) = v.pow(1.0 / 2.2)

    private fun inversePbrNeutral(o: DoubleArray): DoubleArray {
        val peak = o.max()
        if (peak < 0.76) return toe(o)
        val np = min(peak, 0.99143)
        var p = 0.0576 / (1.0 - np) + 0.52
        var (n, g) = compression(p)
        val c = o.map { (it - n * g) / (1.0 - g) * (p / n) }.toDoubleArray()
        if (c.min() >= -1e-4) return toe(c)
        val omin = max(o.min(), 0.0)
        var lo = 0.76
        var hi = p
        repeat(12) {
            val mid = 0.5 * (lo + hi)
            val (mn, mg) = compression(mid)
            if (enc(peak) - enc(mn) > enc(omin + mn * mg) - enc(omin)) lo = mid else hi = mid
        }
        p = 0.5 * (lo + hi)
        compression(p).let { n = it.first; g = it.second }
        return toe(o.map { ((it - n * g) / (n * (1.0 - g))).coerceIn(0.0, 1.0) * p }.toDoubleArray())
    }

    private fun srgbToLinear(s: Double) = if (s < 0.04045) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
    private fun linearToSrgb(v: Double) =
        v.coerceIn(0.0, 1.0).let { if (it < 0.0031308) 12.92 * it else 1.055 * it.pow(1 / 2.4) - 0.055 }

    private fun hex(rgb: Int) = DoubleArray(3) { srgbToLinear(((rgb shr (16 - 8 * it)) and 0xFF) / 255.0) }
    private fun bytes(c: DoubleArray) = c.map { Math.round(linearToSrgb(it) * 255).toInt() }

    @Test
    fun `panorama CPU inverse follows the material inverse`() {
        val output = FloatArray(3)
        for (color in listOf(
            doubleArrayOf(0.01, 0.02, 0.04),
            doubleArrayOf(0.2, 0.5, 0.7),
            doubleArrayOf(0.9, 0.8, 0.7),
            doubleArrayOf(0.99, 0.01, 0.01),
            doubleArrayOf(1.0, 1.0, 1.0)
        )) {
            io.github.sceneview.loaders.inverseNeutral(color[0].toFloat(), color[1].toFloat(),
                color[2].toFloat(), output)
            val reference = inversePbrNeutral(color)
            for (i in output.indices) assertEquals(reference[i], output[i].toDouble(), 0.001)
        }
    }

    // ---- Source contract ----

    @Test
    fun `createARView enables the luminance scaled Filmic grading its materials invert`() {
        val factory = File("src/main/java/io/github/sceneview/SceneFactories.kt").readText()
            .substringAfter("\nfun createARView(", "").substringBefore("\n}")
        val grading = factory.substringAfter("colorGrading = ColorGrading.Builder()", "")
            .substringBefore(".build(engine)").lines().map { it.substringBefore("//").trim() }
        assertTrue("AR grading uses Filmic", ".toneMapper(ToneMapper.Filmic())" in grading)
        assertTrue("AR grading enables EVILS", ".luminanceScaling(true)" in grading)
    }

    @Test
    fun `video and view materials select the inverse from the view`() {
        viewMatched.forEach { name ->
            val mat = source(name)
            assertTrue("$name declares inverseFilmic", Regex("name\\s*:\\s*inverseFilmic").containsMatchIn(mat))
            assertFalse(
                "$name still assigns inverseTonemapSRGB() unconditionally",
                Regex("=\\s*inverseTonemapSRGB\\(").containsMatchIn(mat)
            )
            assertTrue(
                "$name uses the view-matched inverse",
                mat.contains("= inverseViewTonemapSRGB(") && mat.contains(", materialParams.inverseFilmic);")
            )
        }
    }

    @Test
    fun `every pass-through material includes the one shared inverse`() {
        (viewMatched + "splat").forEach { name ->
            val mat = source(name)
            assertTrue("$name includes the shared inverse", mat.contains("#include \"include/view_tone_map_inverse.fs\""))
            // A copy left beside the include would be a second definition, or a drift waiting to happen.
            listOf("vec3 inversePbrNeutral(", "vec2 pbrNeutralCompression(", "const mat3 ", "pow((s + 0.055)").forEach {
                assertFalse("$name defines its own `$it`", mat.contains(it))
            }
        }
        listOf(
            "vec3 viewInverseSrgbToLinear(vec3 srgb)",
            "vec3 inversePbrNeutral(vec3 o)",
            "vec3 viewInverseFilmic(vec3 x)",
            "vec3 viewInverseFilmicLuminance(vec3 o)",
            "vec3 inverseViewTonemapSRGB(vec3 srgb, bool filmic)",
        ).forEach { assertTrue("the include defines $it", shared.contains(it)) }
        // No Filament built-in: splat.mat includes it in a vertex block, where they do not exist.
        listOf("Inverse_Tonemap_Filmic", "inverseTonemapSRGB(", "materialParams").forEach {
            assertFalse("the include calls `$it`", shared.lines().filterNot { l -> l.trimStart().startsWith("//") }
                .any { l -> l.contains(it) })
        }
    }

    @Test
    fun `the shared inverse decodes, converts and clips as this model does`() {
        val body = Regex("vec3 inverseViewTonemapSRGB\\(vec3 srgb, bool filmic\\) \\{([\\s\\S]*?)\\n}").find(shared)!!
            .groupValues[1].lines().map { it.trim() }.filter { it.isNotEmpty() }
        // Line for line what passThroughScene below models.
        assertEquals(
            listOf(
                "vec3 linear = viewInverseSrgbToLinear(srgb);",
                "if (filmic) {",
                "vec3 working = VIEW_INVERSE_DISPLAY_TO_GRADING * linear;",
                "return max(VIEW_INVERSE_GRADING_TO_MATERIAL * viewInverseFilmicLuminance(working), vec3(0.0));",
                "}",
                "vec3 working = VIEW_INVERSE_REC709_TO_REC2020 * linear;",
                "vec3 scene = VIEW_INVERSE_REC2020_TO_REC709 * inversePbrNeutral(working);",
                "float lowest = min(scene.r, min(scene.g, scene.b));",
                "if (lowest >= 0.0) {",
                "return scene;",
                "}",
                "float highest = max(scene.r, max(scene.g, scene.b));",
                "float toward709 = clamp(-lowest / (0.1 * max(highest, 1e-4)), 0.0, 1.0);",
                "return mix(max(scene, vec3(0.0)), inversePbrNeutral(linear), toward709);",
            ),
            body
        )
    }

    // ---- Colour behaviour of that inverse ----

    @Test
    fun `every colour PBR Neutral can produce round-trips exactly`() {
        val ramp = listOf(0.0, 0.01, 0.03, 0.1, 0.18, 0.5, 0.8, 1.0, 2.0, 4.0, 6.0)
        for (r in ramp) for (g in ramp) for (b in ramp) {
            val display = pbrNeutral(doubleArrayOf(r, g, b))
            if (display.max() > 0.99143) continue
            val back = pbrNeutral(inversePbrNeutral(display))
            for (i in 0..2) assertEquals("($r,$g,$b)[$i]", display[i], back[i], 1e-6)
        }
    }

    @Test
    fun `greys, brand colours and pastels display as authored`() {
        // A full 0xFF channel sits above the 0.99143 cap, so the demo's brand pastels may lose a few
        // steps on that channel; everything below the cap is exact to the 8-bit rounding.
        val tolerance = mapOf(
            0x808080 to 1, 0x1E88E5 to 1, 0xF48FB1 to 1, 0x6750A4 to 1, 0xA4C1FF to 10, 0xD2A8FF to 10,
        )
        for ((rgb, steps) in tolerance) {
            val authored = bytes(hex(rgb))
            val shown = bytes(pbrNeutral(inversePbrNeutral(hex(rgb))))
            for (i in 0..2) {
                assertTrue("#%06X shows $shown, authored $authored".format(rgb), abs(shown[i] - authored[i]) <= steps)
            }
        }
    }

    @Test
    fun `a bright saturated colour stays saturated instead of turning pastel`() {
        // #FF0000 has no preimage (PBR Neutral desaturates highlights). The plain inverse with the
        // white cap displayed it as (255, 212, 212); the balanced fallback keeps it red.
        val shown = bytes(pbrNeutral(inversePbrNeutral(hex(0xFF0000))))
        assertTrue("red channel $shown", shown[0] >= 230)
        assertTrue("green and blue $shown", shown[1] <= 20 && shown[2] <= 20)
    }

    @Test
    fun `no display colour lands more than 20 8-bit steps away`() {
        val ramp = listOf(0.0, 0.02, 0.04, 0.1, 0.18, 0.5, 0.7, 0.76, 0.8, 0.9, 0.95, 0.99, 1.0)
        for (r in ramp) for (g in ramp) for (b in ramp) {
            val display = doubleArrayOf(r, g, b)
            val shown = bytes(pbrNeutral(inversePbrNeutral(display)))
            val authored = bytes(display)
            for (i in 0..2) assertTrue("($r,$g,$b) $shown vs $authored", abs(shown[i] - authored[i]) <= 20)
        }
    }

    @Test
    fun `white stays bounded at Filmic's white scene value`() {
        val scene = inversePbrNeutral(doubleArrayOf(1.0, 1.0, 1.0))
        assertTrue("scene white ${scene.toList()} must stay near 7.24", scene.all { it in 7.0..7.5 })
    }

    // ---- Scene Semantics overlay palette (#5102) ----

    // Filament's ToneMapper.Filmic (Narkowicz ACES fit) and its exact analytic inverse,
    // Inverse_Tonemap_Filmic, which the shared include spells out as viewInverseFilmic.
    private fun filmic(x: Double) = (x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14)
    private fun inverseFilmic(x: Double) =
        (0.03 - 0.59 * x - sqrt(0.0009 + 1.3702 * x - 1.0127 * x * x)) / (-5.02 + 4.86 * x)

    /** The 11 drawn classes of `semantics_overlay.mat`, as the 8-bit sRGB bytes a legend paints. */
    private fun semanticsLegend(): List<IntArray> {
        val table = Regex("SEMANTIC_PALETTE\\[12] = vec3\\[12]\\(([\\s\\S]*?)\\);")
            .find(source("semantics_overlay"))!!.groupValues[1]
        val colours = Regex("vec3\\(([0-9.]+), ([0-9.]+), ([0-9.]+)\\)").findAll(table)
            .map { m -> IntArray(3) { Math.round(m.groupValues[it + 1].toDouble() * 255).toInt() } }
            .toList()
        assertEquals("12 classes, UNLABELED first", 12, colours.size)
        return colours.drop(1)
    }

    // Filament grades in Rec.2020. AR uses luminance Filmic; the historical counterexamples
    // retain per-channel Filmic. Row-major here; the material has them column-major.
    private val rec709ToRec2020 = arrayOf(
        doubleArrayOf(0.6274040, 0.3292820, 0.0433136),
        doubleArrayOf(0.0690970, 0.9195400, 0.0113612),
        doubleArrayOf(0.0163916, 0.0880132, 0.8955950),
    )
    private val rec2020ToRec709 = arrayOf(
        doubleArrayOf(1.6604910, -0.5876411, -0.0728499),
        doubleArrayOf(-0.1245505, 1.1328999, -0.0083494),
        doubleArrayOf(-0.0181508, -0.1005789, 1.1187297),
    )

    // Filament v1.77.3 ColorSpaceUtils.h constants, column-major as in the C++ source.
    // Derive the forward transforms independently of the shader's inverse constants.
    private fun columns(vararg v: Double) =
        Array(3) { r -> DoubleArray(3) { c -> v[c * 3 + r] } }

    private fun multiply(a: Array<DoubleArray>, b: Array<DoubleArray>) =
        Array(3) { r -> DoubleArray(3) { c -> (0..2).sumOf { a[r][it] * b[it][c] } } }

    private val xyzTo709 = columns(
        3.2404542, -0.9692660, 0.0556434,
        -1.5371385, 1.8760108, -0.2040259,
        -0.4985314, 0.0415560, 1.0572252,
    )
    private val rec709ToXyz = columns(
        0.4124560, 0.2126730, 0.0193339,
        0.3575760, 0.7151520, 0.1191920,
        0.1804380, 0.0721750, 0.9503040,
    )
    private val rec2020ToXyz = columns(
        0.6369530, 0.2626983, 0.0,
        0.1446169, 0.6780088, 0.0280731,
        0.1688558, 0.0592929, 1.0608272,
    )
    private val xyzTo2020 = columns(
        1.7166634, -0.6666738, 0.0176425,
        -0.3556733, 1.6164557, -0.0427770,
        -0.2533681, 0.0157683, 0.9422433,
    )
    private val xyzToCat16 = columns(
        0.401288, -0.250268, -0.002079,
        0.650173, 1.204414, 0.048952,
        -0.051461, 0.045854, 0.953127,
    )
    private val cat16ToXyz = columns(
        1.862068, 0.387527, -0.015841,
        -1.011255, 0.621447, -0.034123,
        0.149187, -0.008974, 1.049964,
    )
    private val adaptation by lazy {
        // ColorGrading.cpp::adaptationTransform({0,0}); polynomial y is not D65's 0.32902.
        val x = 0.31271
        val y = 2.87 * x - 3.0 * x * x - 0.275
        val lms = xyzToCat16.times(doubleArrayOf(x / y, 1.0, (1.0 - x - y) / y))
        val d65 = doubleArrayOf(0.975533, 1.016483, 1.084837)
        val scale = Array(3) { r -> DoubleArray(3) { c -> if (r == c) d65[r] / lms[r] else 0.0 } }
        multiply(multiply(multiply(xyzTo2020, cat16ToXyz), scale), multiply(xyzToCat16, rec2020ToXyz))
    }
    private val gradingA = multiply(xyzTo2020, rec709ToXyz)
    private val filmicIn by lazy { multiply(adaptation, gradingA) }
    private val filmicOut = multiply(xyzTo709, rec2020ToXyz)
    private val displayToGrading by lazy { shaderMatrix("VIEW_INVERSE_DISPLAY_TO_GRADING") }
    private val gradingToMaterial by lazy { shaderMatrix("VIEW_INVERSE_GRADING_TO_MATERIAL") }

    /** A `const mat3 <name> = mat3(...)` of the shared include, as the rows it multiplies by. */
    private fun shaderMatrix(name: String): Array<DoubleArray> {
        val body = Regex("const mat3 $name = mat3\\(([^)]*)\\);").find(shared)
            ?.groupValues?.get(1) ?: error("view_tone_map_inverse.fs declares no mat3 $name")
        val columnMajor = body.split(',').map { it.trim().toDouble() }
        assertEquals("$name has 9 entries", 9, columnMajor.size)
        return Array(3) { row -> DoubleArray(3) { col -> columnMajor[col * 3 + row] } }
    }

    @Test
    fun `the shared inverse converts with the matrices this model grades with`() {
        for ((name, rows) in listOf(
            "VIEW_INVERSE_REC709_TO_REC2020" to rec709ToRec2020,
            "VIEW_INVERSE_REC2020_TO_REC709" to rec2020ToRec709,
        )) {
            val shader = shaderMatrix(name)
            for (r in 0..2) for (c in 0..2) assertEquals("$name[$r][$c]", rows[r][c], shader[r][c], 0.0)
        }
        val weights = Regex("const vec3 VIEW_INVERSE_LUMINANCE_REC2020 = vec3\\(([^)]*)\\);")
            .find(shared)!!.groupValues[1].split(',').map { it.trim().toDouble() }
        assertEquals("Rec.2020 has three luminance weights", 3, weights.size)
        for (c in 0..2) assertEquals("Rec.2020 luminance[$c]", luminanceWeights[c], weights[c], 0.0)
        assertTrue("EVILS inverse scales by inverse luminance", shared.contains(
            "return o * (viewInverseFilmic(vec3(luminance)).x / luminance);"))
        // Keep the PBR Neutral branch unchanged.
        for (c in 0..2) {
            val unit = DoubleArray(3) { if (it == c) 1.0 else 0.0 }
            val back = rec2020ToRec709.times(rec709ToRec2020.times(unit))
            for (r in 0..2) assertEquals("round trip [$r][$c]", unit[r], back[r], 1e-5)
        }
    }

    @Test
    fun `Filmic inverse matrices undo the source-derived B and D times A separately`() {
        for ((name, forward) in listOf(
            "VIEW_INVERSE_DISPLAY_TO_GRADING" to filmicOut,
            "VIEW_INVERSE_GRADING_TO_MATERIAL" to filmicIn,
        )) {
            val inverse = shaderMatrix(name)
            for (c in 0..2) {
                val unit = DoubleArray(3) { if (it == c) 1.0 else 0.0 }
                val back = forward.times(inverse.times(unit))
                for (r in 0..2) assertEquals("$name round trip [$r][$c]", unit[r], back[r], 1e-9)
            }
        }
        assertTrue("D65 adaptation must not be identity", abs(adaptation[2][2] - 1.0) > 0.0005)
    }

    private fun Array<DoubleArray>.times(v: DoubleArray) =
        DoubleArray(3) { r -> (0..2).sumOf { this[r][it] * v[it] } }

    /** What the View shows for a scene colour, graded by [curve] in Rec.2020. */
    private fun graded(scene: DoubleArray, filmic: Boolean = false, curve: (DoubleArray) -> DoubleArray): List<Int> {
        val input = if (filmic) filmicIn else rec709ToRec2020
        val output = if (filmic) filmicOut else rec2020ToRec709
        return bytes(output.times(curve(input.times(scene))))
    }

    /** `inverseViewTonemapSRGB` of `include/view_tone_map_inverse.fs`, line for line. */
    private fun passThroughScene(srgb: IntArray, filmic: Boolean): DoubleArray {
        val linear = DoubleArray(3) { srgbToLinear(srgb[it] / 255.0) }
        if (filmic) return gradingToMaterial.times(inverseLuminanceFilmic(displayToGrading.times(linear)))
            .map { max(it, 0.0) }.toDoubleArray()
        val working = rec709ToRec2020.times(linear)
        val scene = rec2020ToRec709.times(inversePbrNeutral(working))
        val lowest = scene.min()
        if (lowest >= 0.0) return scene
        val toward709 = (-lowest / (0.1 * max(scene.max(), 1e-4))).coerceIn(0.0, 1.0)
        val per709 = inversePbrNeutral(linear)
        return DoubleArray(3) { max(scene[it], 0.0) * (1 - toward709) + per709[it] * toward709 }
    }

    /** What the inverse this PR replaced showed: the curve inverted channel by channel in Rec.709. */
    private fun per709Scene(srgb: IntArray, filmic: Boolean): DoubleArray {
        val linear = DoubleArray(3) { srgbToLinear(srgb[it] / 255.0) }
        return if (filmic) inverseFilmicCurve(linear) else inversePbrNeutral(linear)
    }

    // Filament v1.77.3 ColorGrading.cpp::luminanceScaling, including white reserves.
    private val luminanceWeights = doubleArrayOf(0.2627002, 0.6779981, 0.0593017)
    private fun luminance(c: DoubleArray) = c.indices.sumOf { c[it] * luminanceWeights[it] }

    private fun luminanceFilmic(c: DoubleArray): DoubleArray {
        val peak = c.max()
        if (peak <= 0.0) return DoubleArray(3)
        val out = filmic(luminance(c))
        val ratio = c.map { maxOf(it / peak, 0.0) }.toDoubleArray()
        val ratioL = luminance(ratio)
        val reserves = ratio.map { 1.0 - it }.toDoubleArray()
        val difference = maxOf(out - ratioL, 0.0)
        val scaledDifference = difference / maxOf(luminance(reserves), java.lang.Float.MIN_NORMAL.toDouble())
        val scale = (out - difference) / maxOf(ratioL, java.lang.Float.MIN_NORMAL.toDouble())
        return DoubleArray(3) { scale * ratio[it] + scaledDifference * reserves[it] }
    }

    private fun inverseLuminanceFilmic(c: DoubleArray): DoubleArray {
        val l = luminance(c)
        if (l <= 0.0) return DoubleArray(3)
        return c.map { it * inverseFilmic(l) / l }.toDoubleArray()
    }

    private fun filmicCurve(c: DoubleArray) = c.map { filmic(it) }.toDoubleArray()
    private fun inverseFilmicCurve(c: DoubleArray) = c.map { inverseFilmic(it) }.toDoubleArray()

    /** Analytic grading with buffer clipping; PBR Neutral retains its larger tolerance. */
    private fun assertShownAsLegend(view: String, shown: (IntArray) -> List<Int>) {
        semanticsLegend().forEachIndexed { i, legend ->
            val got = shown(legend)
            for (c in 0..2) {
                val tolerance = if (view.startsWith("PBR") && legend[c] < 0x30) 16 else 1
                assertTrue(
                    "$view, class ${i + 1}: legend ${legend.toList()}, shown $got (tolerance $tolerance)",
                    abs(got[c] - legend[c]) <= tolerance
                )
            }
        }
    }

    @Test
    fun `semantics overlay shows its legend colours in an AR view`() {
        assertShownAsLegend("Filmic (createARView)") { legend ->
            graded(passThroughScene(legend, filmic = true), filmic = true) { luminanceFilmic(it) }
        }
    }

    @Test
    fun `semantics overlay shows its legend colours in a 3D view`() {
        assertShownAsLegend("PBR Neutral (createView)") { legend ->
            graded(passThroughScene(legend, filmic = false)) { pbrNeutral(it) }
        }
    }

    @Test
    fun `inverted channel by channel in Rec 709, a saturated class is still off`() {
        // The first cut of #5102 inverted Filmic in Rec.709: SKY read back as #95B2FB on the
        // emulator. The model of the Rec.2020 grading gives that colour, within the LUT's steps.
        val sky = semanticsLegend()[0]
        val per709 = DoubleArray(3) { inverseFilmic(srgbToLinear(sky[it] / 255.0)) }
        val shown = graded(per709) { filmicCurve(it) }
        assertTrue("SKY inverted in Rec.709 shows $shown", abs(shown[0] - 0x95) <= 3 && abs(shown[2] - 0xFB) <= 3)
    }

    @Test
    fun `read as linear, the palette was drawn lighter than its legend`() {
        // What #5102 measured on a Pixel 4a: SKY #66B0F5 drawn as (157, 204, 237) by PBR Neutral.
        val sky = semanticsLegend()[0]
        val asLinear = graded(DoubleArray(3) { sky[it] / 255.0 }) { pbrNeutral(it) }
        assertTrue("SKY read as linear shows $asLinear", abs(asLinear[0] - 157) <= 3 && abs(asLinear[1] - 204) <= 3)
    }

    // ---- Every pass-through material (#5219) ----

    /**
     * A saturated chart, as a video frame, a drawn View or a camera image carries it: the Scene
     * Semantics legend's most saturated classes, and a grey.
     */
    private val chart = listOf(0x66B0F5, 0xD95F57, 0x4CB050, 0x2196F2, 0xF5428C, 0x00BDD4, 0xFFC207, 0x9E75BD, 0x808080)
        .map { rgb -> IntArray(3) { (rgb shr (16 - 8 * it)) and 0xFF } }

    private fun assertChartPassesThrough(view: String, filmic: Boolean, curve: (DoubleArray) -> DoubleArray) {
        chart.forEach { source ->
            val shown = graded(passThroughScene(source, filmic), filmic, curve)
            for (c in 0..2) {
                // PBR Neutral's approximation needs a larger tolerance on vivid low channels.
                val tolerance = if (!filmic && source[c] < 0x30) 16 else 1
                assertTrue(
                    "$view: source ${source.toList()}, shown $shown (tolerance $tolerance)",
                    abs(shown[c] - source[c]) <= tolerance
                )
            }
        }
    }

    @Test
    fun `a saturated chart passes through unchanged in an AR view`() {
        assertChartPassesThrough("Filmic (createARView)", filmic = true) { luminanceFilmic(it) }
    }

    @Test
    fun `a saturated chart passes through unchanged in a 3D view`() {
        assertChartPassesThrough("PBR Neutral (createView)", filmic = false) { pbrNeutral(it) }
    }

    @Test
    fun `inverted channel by channel in Rec 709, the camera sky was lighter and less saturated`() {
        // What #5219 predicted for the AR camera feed (exact sRGB EOTF, then Inverse_Tonemap_Filmic
        // per channel in Rec.709): a #66B0F5 sky shown at #93B2FA.
        val sky = chart[0]
        val shown = graded(DoubleArray(3) { inverseFilmic(srgbToLinear(sky[it] / 255.0)) }) { filmicCurve(it) }
        assertEquals("camera sky, inverted in Rec.709", listOf(0x93, 0xB2, 0xFA), shown)
    }

    // ---- Vivid colours outside what the View can show (#5219 review) ----

    /**
     * PBR Neutral's vivid cyans and azures can need a negative Rec.709 channel; its fallback
     * must never show them worse than the per-channel Rec.709 inverse it replaced. Under
     * PBR Neutral, clipping alone did: #00FFFF went from (0, 233, 233) to (150, 254, 254).
     */
    private val vivid = listOf(0x00FFFF, 0x00E5FF, 0x00B0FF, 0x00D4FF, 0x18FFFF)
        .map { rgb -> IntArray(3) { (rgb shr (16 - 8 * it)) and 0xFF } }

    private fun offBy(shown: List<Int>, source: IntArray) = (0..2).maxOf { abs(shown[it] - source[it]) }

    private fun assertNeverWorseThanPer709(view: String, filmic: Boolean, curve: (DoubleArray) -> DoubleArray) {
        val ramp = (0..255 step 15).toList()
        val cube = ramp.flatMap { r -> ramp.flatMap { g -> ramp.map { b -> intArrayOf(r, g, b) } } }
        // The historical AR view applied per-channel Filmic and skipped D65 adaptation.
        val beforeCurve = if (filmic) ::filmicCurve else ::pbrNeutral
        (vivid + cube).forEach { source ->
            val now = offBy(graded(passThroughScene(source, filmic), filmic, curve), source)
            val before = offBy(graded(per709Scene(source, filmic), curve = beforeCurve), source)
            assertTrue("$view: ${source.toList()} is $now steps off, $before with the Rec.709 inverse", now <= before + 6)
        }
    }

    @Test
    fun `no colour shows worse than with the Rec 709 inverse in an AR view`() {
        assertNeverWorseThanPer709("Filmic (createARView)", filmic = true) { luminanceFilmic(it) }
    }

    @Test
    fun `no colour shows worse than with the Rec 709 inverse in a 3D view`() {
        assertNeverWorseThanPer709("PBR Neutral (createView)", filmic = false) { pbrNeutral(it) }
    }

    @Test
    fun `vivid cyans show as the Rec 709 inverse showed them in a 3D view`() {
        // The blend toward the per-channel inverse is complete once the negative channel reaches a
        // tenth of the peak: #00FFFF and #00E5FF are well past it.
        mapOf(0x00FFFF to listOf(0, 233, 233), 0x00E5FF to listOf(0, 227, 233)).forEach { (rgb, expected) ->
            val source = IntArray(3) { (rgb shr (16 - 8 * it)) and 0xFF }
            assertEquals("#%06X".format(rgb), expected, graded(passThroughScene(source, filmic = false)) { pbrNeutral(it) })
        }
    }

    @Test
    fun `clipping vivid cyan to the AR buffer adds one displayed red step`() {
        val source = intArrayOf(0x00, 0xFF, 0xFF)
        val scene = passThroughScene(source, filmic = true)
        assertEquals("the D65-compensated inverse clips cyan's red at the buffer", 0.0, scene[0], 0.0)
        assertEquals(listOf(1, 255, 255), graded(scene, filmic = true) { luminanceFilmic(it) })
        val working = rec709ToRec2020.times(hex(0x00FFFF))
        val oldScene = rec2020ToRec709.times(inverseFilmicCurve(working)).map { max(it, 0.0) }.toDoubleArray()
        assertEquals(listOf(223, 249, 254), graded(oldScene) { filmicCurve(it) })
    }
}
