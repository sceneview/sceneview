package io.github.sceneview.ar.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Colour-chain contract for the three AR camera-stream materials (#3338).
 *
 * ARCore hands the camera buffer over with dataspace `0x08810000`, which decodes as
 * `STANDARD_BT709 | TRANSFER_SRGB | RANGE_FULL`: the EGL external sampler has already done
 * YUV→RGB with the right matrix and the right range, so what the fragment shader reads is
 * sRGB-encoded, full-range BT.709 RGB. Nothing to fix on the YUV side — the "weird colour"
 * lived entirely in what the shader did *after* the sample.
 *
 * The camera background is drawn full-screen and then pushed through Filament's post-process
 * chain like any other pixel. For it to survive unchanged, the material has to pre-distort it
 * by the exact inverse of that chain, in two legs:
 *
 *  1. **Tone map.** Filmic with EVILS (`luminanceScaling(true)`) scales RGB together in
 *     Rec.2020. Its exact inverse scales by `Finv(L(o))/L(o)`, avoiding orange AR shadows.
 *  2. **Transfer function.** Filament's colour-grading output stage is Rec709-sRGB-D65, i.e.
 *     the exact piecewise sRGB OETF. The materials used to decode with `pow(c, 2.2)` (what
 *     Filament's `inverseTonemapSRGB()` helper does), and `sRGB_OETF(pow(c, 2.2))` is not the
 *     identity. That mismatch is the bug.
 *
 * A third correction came with #5219: Filament's ColorGrading applies the tone mapper in its
 * Rec.2020 working space. Inverted channel by channel in Rec.709, the Filmic leg cancelled for
 * greys only, and a `#66B0F5` sky showed at `#93B2FA`. The three materials now include the
 * inverse every pass-through material shares (`sceneview/src/main/materials/include/
 * view_tone_map_inverse.fs`), which inverts B, luminance, then D*A, including D65 adaptation.
 * These tests separate the analytic inverse from the shader's non-negative buffer clamp and
 * do not simulate the 32³ RGB10_A2 grading LUT.
 *
 * The shader chain is reproduced as pure Kotlin so its output can be checked directly.
 */
class CameraStreamColorContractTest {

    // --- The chain, replicated ------------------------------------------------------------

    /** Exact sRGB EOTF (IEC 61966-2-1) — what the materials now use to decode the camera texel. */
    private fun srgbToLinearExact(s: Double): Double =
        if (s <= 0.04045) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)

    /** The `pow(c, 2.2)` approximation Filament's `inverseTonemapSRGB()` decodes with. */
    private fun srgbToLinearPow22(s: Double): Double = s.pow(2.2)

    /** Exact sRGB OETF — Filament's Rec709-sRGB-D65 colour-grading output stage. */
    private fun linearToSrgbExact(c: Double): Double =
        if (c <= 0.0031308) c * 12.92 else 1.055 * c.pow(1.0 / 2.4) - 0.055

    /** Narkowicz 2015 ACES approximation — the curve behind Filament's `ToneMapper.Filmic`. */
    private fun filmic(x: Double): Double = (x * (x * 2.51 + 0.03)) / (x * (x * 2.43 + 0.59) + 0.14)

    /** `Inverse_Tonemap_Filmic` exactly as the compiled shader spells it. */
    private fun inverseFilmic(y: Double): Double =
        ((0.03 - y * 0.59) - sqrt((0.0009 + y * 1.3702) - (y * 1.0127) * y)) / (-5.02 + y * 4.86)

    /** Camera texel in, framebuffer pixel out, for a given decode leg. */
    private fun roundTrip(srgbIn: Double, decode: (Double) -> Double): Double =
        linearToSrgbExact(filmic(inverseFilmic(decode(srgbIn))))

    private val codes = (0..255).map { it / 255.0 }

    // --- Numerical contract ---------------------------------------------------------------

    @Test
    fun `filmic tone map leg cancels exactly`() {
        // Pinned independently of the transfer leg: if someone swaps ToneMapper.Filmic for
        // another curve without changing the materials, this is the test that says so.
        codes.forEach { linear ->
            assertEquals(
                "Inverse_Tonemap_Filmic must be the exact inverse of ToneMapper.Filmic at $linear",
                linear,
                filmic(inverseFilmic(linear)),
                1e-9,
            )
        }
    }

    @Test
    fun `exact sRGB decode round-trips the camera pixel at every 8-bit code`() {
        val worst = codes.maxOf { abs(roundTrip(it, ::srgbToLinearExact) - it) }
        assertTrue(
            "The exact-EOTF chain must be invisible on an 8-bit display: worst error was " +
                "${worst * 255} / 255 (#3338).",
            worst * 255.0 < 0.5,
        )
    }

    @Test
    fun `the pow 2_2 decode crushed the shadows`() {
        // The defect, pinned so nobody "simplifies" the material back to inverseTonemapSRGB().
        // Achromatic (identical on R, G and B), so it read as an S-curve contrast boost applied
        // to the camera background only, not as a colour cast.
        val err = { code: Int ->
            (roundTrip(code / 255.0, ::srgbToLinearPow22) - code / 255.0) * 255.0
        }

        assertEquals("peak shadow error sits at code 16", -8.54, err(16), 0.05)
        assertEquals("still visibly crushed at code 8", -6.38, err(8), 0.05)
        assertTrue("error crosses zero in the midtones", err(102) > 0.0)
        assertEquals("and lifts the highlights slightly", 1.47, err(179), 0.05)
        assertEquals("white stays white", 0.0, err(255), 0.05)

        val worst = codes.maxOf { abs(roundTrip(it, ::srgbToLinearPow22) - it) }
        assertTrue(
            "The old chain was off by more than 8/255 somewhere — that is the visible defect " +
                "the exact decode removes; if this ever drops below 4/255 the premise of " +
                "#3338 changed and the material comment needs revisiting.",
            worst * 255.0 > 4.0,
        )
    }

    // --- Rec.2020 grading (#5219) ---------------------------------------------------------

    /** Filament's sRGB_to_REC2020 and REC2020_to_sRGB, row-major. */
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

    private fun Array<DoubleArray>.times(v: DoubleArray) =
        DoubleArray(3) { r -> (0..2).sumOf { this[r][it] * v[it] } }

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

    private fun shaderMatrix(name: String): Array<DoubleArray> {
        val shared = File("../sceneview/src/main/materials/include/view_tone_map_inverse.fs").readText()
        val body = Regex("const mat3 $name = mat3\\(([^)]*)\\);").find(shared)!!.groupValues[1]
        return columns(*body.split(',').map { it.trim().toDouble() }.toDoubleArray())
    }

    /** Filmic + EVILS in Rec.2020, back to Rec.709, exact OETF. */
    private fun shown(scene: DoubleArray, evils: Boolean = true): List<Int> {
        val working = (if (evils) filmicIn else rec709ToRec2020).times(scene)
        val graded = (if (evils) filmicOut else rec2020ToRec709)
            .times(if (evils) luminanceFilmic(working) else working.map(::filmic).toDoubleArray())
        return graded.map { Math.round(linearToSrgbExact(it.coerceIn(0.0, 1.0)) * 255).toInt() }
    }

    /** `inverseViewTonemapSRGB(camera, true)` of the shared include. */
    private fun cameraScene(srgb: IntArray): DoubleArray {
        return cameraScene(DoubleArray(3) { srgb[it] / 255.0 }, evils = true)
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

    private fun bytes(rgb: Int) = IntArray(3) { (rgb shr (16 - 8 * it)) and 0xFF }

    @Test
    fun `a saturated camera colour displays as it came from the camera`() {
        val chart = listOf(0x66B0F5, 0xD95F57, 0x4CB050, 0x2196F2, 0xF5428C, 0x00BDD4, 0xFFC207, 0x9E75BD, 0x808080)
        chart.forEach { rgb ->
            val source = bytes(rgb)
            val got = shown(cameraScene(source))
            for (c in 0..2) {
                val tolerance = 1
                assertTrue(
                    "#%06X shows $got (tolerance $tolerance)".format(rgb),
                    abs(got[c] - source[c]) <= tolerance,
                )
            }
        }
    }

    @Test
    fun `inverted channel by channel in Rec 709, the sky was lighter and less saturated`() {
        val sky = bytes(0x66B0F5)
        val per709 = DoubleArray(3) { inverseFilmic(srgbToLinearExact(sky[it] / 255.0)) }
        assertEquals(listOf(0x93, 0xB2, 0xFA), shown(per709, evils = false))
    }

    private fun cameraScene(srgb: DoubleArray, evils: Boolean, clipToBuffer: Boolean = true): DoubleArray {
        val working = (if (evils) displayToGrading else rec709ToRec2020)
            .times(srgb.map(::srgbToLinearExact).toDoubleArray())
        val inverted = if (evils) inverseLuminanceFilmic(working) else working.map(::inverseFilmic).toDoubleArray()
        val scene = (if (evils) gradingToMaterial else rec2020ToRec709).times(inverted)
        return if (clipToBuffer) scene.map { maxOf(it, 0.0) }.toDoubleArray() else scene
    }

    private fun display(scene: DoubleArray, evils: Boolean): DoubleArray {
        val working = (if (evils) filmicIn else rec709ToRec2020).times(scene)
        val graded = if (evils) luminanceFilmic(working) else working.map(::filmic).toDoubleArray()
        return (if (evils) filmicOut else rec2020ToRec709).times(graded)
            .map { linearToSrgbExact(it.coerceIn(0.0, 1.0)) }.toDoubleArray()
    }

    // HSV saturation and hue (turns), measured on either encoded or linear RGB explicitly.
    private fun saturation(c: DoubleArray) = if (c.max() == 0.0) 0.0 else 1.0 - c.min() / c.max()
    private fun hue(c: DoubleArray): Double {
        val d = c.max() - c.min()
        if (d == 0.0) return 0.0
        val h = when (c.max()) {
            c[0] -> ((c[1] - c[2]) / d).mod(6.0)
            c[1] -> (c[2] - c[0]) / d + 2.0
            else -> (c[0] - c[1]) / d + 4.0
        }
        return h / 6.0
    }

    @Test
    fun `the entire 17 cubed sRGB gamut round-trips through full EVILS including D65`() {
        var worst = 0.0
        for (r in 0..16) for (g in 0..16) for (b in 0..16) {
            val source = doubleArrayOf(r / 16.0, g / 16.0, b / 16.0)
            // Analytic model before buffer clipping and the grading LUT; exact inverses may
            // require tiny negative Rec.709 channels at the adapted gamut boundary.
            val scene = cameraScene(source, evils = true, clipToBuffer = false)
            assertTrue("finite inverse for ${source.toList()}", scene.all { it.isFinite() })
            val out = display(scene, evils = true)
            for (c in 0..2) worst = maxOf(worst, abs(source[c] - out[c]))
        }
        println("AR EVILS + D65 17^3 analytic round-trip: worst error = $worst (limit 1/255)")
        assertTrue("17^3 worst error $worst", worst <= 1.0 / 255.0)
    }

    @Test
    fun `cyan needs D65 compensation even with independently inverted gamut matrices`() {
        val source = doubleArrayOf(0.0, 1.0, 1.0)
        val working = displayToGrading.times(source.map(::srgbToLinearExact).toDoubleArray())
        val inverseEvils = inverseLuminanceFilmic(working)
        // (D*A)^-1 * D = A^-1: omit only D, retaining the exact B inverse on input.
        val withoutD = gradingToMaterial.times(adaptation.times(inverseEvils))
        val withD = cameraScene(source, evils = true, clipToBuffer = false)
        fun error(scene: DoubleArray) = display(scene, evils = true).indices.maxOf {
            abs(display(scene, evils = true)[it] - source[it])
        }
        val before = error(withoutD) * 255.0
        val after = error(withD) * 255.0
        println("Cyan analytic error /255: without D65 = $before, with D65 = $after")
        assertTrue("ignoring D exceeds one code: $before", before > 1.0)
        assertTrue("compensating D stays within one code: $after", after <= 1.0)
    }

    @Test
    fun `the buffer clamp has a separate small cyan error before the LUT`() {
        val cyan = doubleArrayOf(0.0, 1.0, 1.0)
        val scene = cameraScene(cyan, evils = true)
        assertTrue("shader output fits the non-negative buffer", scene.all { it.isFinite() && it >= 0.0 })
        val redError = display(scene, evils = true)[0] * 255.0
        assertEquals("D65's negative inverse red is clipped before grading, independently of LUT error",
            1.36963, redError, 1e-4)
    }

    @Test
    fun `a black shadow preserves floor linear chromaticity and removes the orange halo`() {
        val floor = doubleArrayOf(0.87, 0.66, 0.50)
        val linearFloor = floor.map(::srgbToLinearExact).toDoubleArray()
        val scene = cameraScene(floor, evils = true).map { it * 0.45 }.toDoubleArray()
        val out = display(scene, evils = true)
        val linearOut = out.map(::srgbToLinearExact).toDoubleArray()
        assertEquals("linear hue", hue(linearFloor), hue(linearOut), 0.01)
        assertEquals("linear saturation", saturation(linearFloor), saturation(linearOut), 0.01)
        assertEquals("sRGB hue", hue(floor), hue(out), 0.01)
        // Exact sRGB OETF is affine in c^(1/2.4), not a pure power. Uniform linear dimming
        // changes HSV saturation slightly: 0.425287 -> 0.436628 (delta 0.011341 > 0.01).
        // Keep this explicit instead of claiming encoded saturation is mathematically invariant.
        assertEquals("sRGB saturation", 0.436628, saturation(out), 1e-5)
        assertEquals("sRGB saturation drift", 0.011341, saturation(out) - saturation(floor), 1e-5)
        val old = display(cameraScene(floor, evils = false).map { it * 0.45 }.toDoubleArray(), evils = false)
        assertTrue("old per-channel chain reproduces orange halo", saturation(old) > saturation(floor) + 0.15)
        assertTrue("EVILS removes most of the excess saturation", saturation(out) < saturation(old) - 0.14)
    }

    @Test
    fun `print the floor shadow before and after table`() {
        val floor = doubleArrayOf(0.87, 0.66, 0.50)
        println("alpha | before sRGB | before HSV S | after sRGB | after HSV S")
        for (alpha in listOf(0.30, 0.55, 0.70)) {
            fun shadow(evils: Boolean) = display(
                cameraScene(floor, evils).map { it * (1.0 - alpha) }.toDoubleArray(), evils,
            )
            val before = shadow(false)
            val after = shadow(true)
            fun rgb(c: DoubleArray) = c.joinToString(" / ") { String.format(java.util.Locale.ROOT, "%.4f", it) }
            println(String.format(java.util.Locale.ROOT, "%.2f | %s | %.4f | %s | %.4f",
                alpha, rgb(before), saturation(before), rgb(after), saturation(after)))
            assertTrue("alpha $alpha darkens every channel", after.indices.all { after[it] < floor[it] })
            assertTrue("alpha $alpha reduces excess saturation", saturation(after) < saturation(before))
        }
    }

    @Test
    fun `the three camera materials include the shared inverse for a Filmic view`() {
        val include = "../../../../sceneview/src/main/materials/include/view_tone_map_inverse.fs"
        assertTrue(
            "the include the materials name resolves from their directory",
            File("src/main/materials", include).isFile,
        )
        for (name in listOf("flat", "depth", "person_occlusion")) {
            val source = File("src/main/materials/camera_stream_$name.mat").readText()
            val code = source.lines().filterNot { it.trimStart().startsWith("//") }.joinToString("\n")
            assertTrue("$name includes the shared inverse", code.contains("#include \"$include\""))
            assertTrue(
                "$name pre-distorts the camera for createARView's Filmic",
                Regex("inverseViewTonemapSRGB\\(\\s*texture\\(materialParams_cameraTexture, cameraUv\\)\\.rgb, true\\)")
                    .containsMatchIn(code) ||
                    code.contains("inverseViewTonemapSRGB(camera, true)"),
            )
            listOf("Inverse_Tonemap_Filmic(", "srgbToLinearExact(", "inverseTonemapSRGB(").forEach {
                assertTrue("$name still calls $it", !code.contains(it))
            }
        }
    }
}
