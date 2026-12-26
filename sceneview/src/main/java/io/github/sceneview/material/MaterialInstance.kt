package io.github.sceneview.material

import com.google.android.filament.Colors
import com.google.android.filament.MaterialInstance
import com.google.android.filament.MaterialInstance.FloatElement
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import dev.romainguy.kotlin.math.Float2
import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.Float4
import dev.romainguy.kotlin.math.Mat3
import dev.romainguy.kotlin.math.Mat4
import io.github.sceneview.math.Color
import io.github.sceneview.math.colorOf
import io.github.sceneview.math.toColumnsFloatArray
import io.github.sceneview.texture.TextureSampler2D
import io.github.sceneview.texture.TextureSamplerExternal

const val kMaterialDefaultMetallic = 0.0f
const val kMaterialDefaultRoughness = 0.4f
const val kMaterialDefaultReflectance = 0.5f

fun MaterialInstance.setParameter(name: String, value: Float2) =
    write(name, value.x, value.y) { setParameter(name, value.x, value.y) }

fun MaterialInstance.setParameter(name: String, value: Float4) =
    write(name, value.x, value.y, value.z, value.w) {
        setParameter(name, value.x, value.y, value.z, value.w)
    }

// Not 4 `FLOAT4`, as below: that is 16 floats, read past the 9 of the array, and a `mat3` is padded
// in the uniform buffer. `MAT3` lets Filament lay it out.
fun MaterialInstance.setParameter(name: String, value: Mat3) =
    value.toColumnsFloatArray().let {
        write(name, it.asList()) { setParameter(name, FloatElement.MAT3, it, 0, 1) }
    }

fun MaterialInstance.setParameter(name: String, value: Mat4) =
    value.toColumnsFloatArray().let {
        write(name, it.asList()) { setParameter(name, FloatElement.FLOAT4, it, 0, 4) }
    }

fun MaterialInstance.setParameter(name: String, value: Float3) =
    write(name, value.x, value.y, value.z) { setParameter(name, value.x, value.y, value.z) }

fun MaterialInstance.setColor(
    name: String,
    color: Color,
    type: Colors.RgbaType = Colors.RgbaType.SRGB
) = write(name, type, color.r, color.g, color.b, color.a) {
    setParameter(name, type, color.r, color.g, color.b, color.a)
}

fun MaterialInstance.setColor(
    name: String,
    color: Int,
    type: Colors.RgbaType = Colors.RgbaType.SRGB
) = setColor(name, colorOf(color), type)

fun MaterialInstance.setColor(
    name: String,
    color: androidx.compose.ui.graphics.Color,
    type: Colors.RgbaType = Colors.RgbaType.SRGB
) = setColor(name, colorOf(color), type)

///////////
// Texture
///////////

fun MaterialInstance.setTexture(
    name: String,
    texture: Texture,
    sampler: TextureSampler = TextureSampler2D()
) = write(name, texture, sampler)

fun MaterialInstance.setExternalTexture(name: String, texture: Texture) =
    write(name, texture, TextureSamplerExternal())

////////////////////
// Scene Semantics
////////////////////

/**
 * Binds the per-pixel semantic label raster on a **Scene Semantics overlay** material instance
 * (created by [io.github.sceneview.loaders.MaterialLoader.createSemanticsOverlayInstance]).
 *
 * [texture] must be a single-channel `R8` [Texture] whose red channel holds a `SemanticLabel`
 * ordinal (`0..11`, `UNLABELED` first) scaled to `[0, 1]`. Re-call this — or re-upload into the same [Texture] — on
 * every frame to refresh the overlay (#1868).
 *
 * [sampler] defaults to the nearest texel, clamped at the edges. A texel is a class number, not
 * a colour: blended with its neighbour's it becomes another class's number. The default used to
 * filter linearly and repeat, and where `SKY` met `WATER` the nine classes numbered between
 * them were each painted in a band across the boundary. Pass a filtering sampler only for a
 * texture that holds something other than label ordinals.
 */
fun MaterialInstance.setSemanticsTexture(
    texture: Texture,
    sampler: TextureSampler = TextureSampler(
        TextureSampler.MinFilter.NEAREST,
        TextureSampler.MagFilter.NEAREST,
        TextureSampler.WrapMode.CLAMP_TO_EDGE
    )
) = write("semanticTexture", texture, sampler)

/**
 * Sets the global blend factor on a **Scene Semantics overlay** material instance — `0f` shows
 * only the camera feed, `1f` shows the fully tinted overlay. Clamped to `[0, 1]` in-shader (#1868).
 */
fun MaterialInstance.setSemanticsOpacity(opacity: Float) = write("opacity", opacity)

///////
// PBR
///////

fun MaterialInstance.setColor(color: Color, type: Colors.RgbaType = Colors.RgbaType.SRGB) =
    setColor("color", color, type)

fun MaterialInstance.setColor(color: Int, type: Colors.RgbaType = Colors.RgbaType.SRGB) =
    setColor(colorOf(color), type)

fun MaterialInstance.setColor(
    color: androidx.compose.ui.graphics.Color,
    type: Colors.RgbaType = Colors.RgbaType.SRGB
) = setColor(colorOf(color), type)

/**
 * The metallic property defines whether the surface is a metallic (conductor) or a non-metallic
 * (dielectric) surface.
 *
 * This property should be used as a binary value, set to either 0 or 1.
 * Intermediate values are only truly useful to create transitions between different types of
 * surfaces when using textures.
 *
 * The default value is 0.
 */
fun MaterialInstance.setMetallic(factor: Float) = write("metallic", factor)

/**
 * The roughness property controls the perceived smoothness of the surface.
 *
 * When roughness is set to 0, the surface is perfectly smooth and highly glossy.
 * The rougher a surface is, the "blurrier" the reflections are.
 *
 * The default value is 0.4.
 */
fun MaterialInstance.setRoughness(factor: Float) = write("roughness", factor)

/**
 * The reflectance property only affects non-metallic surfaces.
 *
 * This property can be used to control the specular intensity. This value is defined between 0 and
 * 1 and represents a remapping of a percentage of reflectance.
 *
 * The default value is 0.5.
 */
fun MaterialInstance.setReflectance(factor: Float) = write("reflectance", factor)

fun MaterialInstance.setTexture(texture: Texture, sampler: TextureSampler = TextureSampler2D()) =
    setTexture("texture", texture, sampler)

fun MaterialInstance.setExternalTexture(texture: Texture) = setExternalTexture("texture", texture)

fun MaterialInstance.setInvertFrontFaceWinding(
    invert: Boolean,
    uvOffsetParamName: String = "uvOffset"
) = setParameter(uvOffsetParamName, if (invert) Float2(1.0f, 0.0f) else Float2(0.0f))