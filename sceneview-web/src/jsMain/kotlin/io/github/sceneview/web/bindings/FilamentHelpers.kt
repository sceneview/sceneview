package io.github.sceneview.web.bindings

import dev.romainguy.kotlin.math.Float3

// Filament.js takes float3, float4 and viewports as plain JS arrays. These helpers cannot live in
// Filament.kt: a @JsModule file only holds external declarations.

/**
 * Create a float3 array [x, y, z] for Filament.js API calls.
 *
 * Used by Camera.lookAt, LightManager.Builder.direction/position/color, etc.
 */
fun float3(x: Double, y: Double, z: Double): dynamic = arrayOf(x, y, z)

/**
 * Create a float4 array [x, y, z, w] for Filament.js API calls.
 *
 * Used by Renderer.setClearOptions, Skybox.setColor, etc.
 */
fun float4(x: Double, y: Double, z: Double, w: Double): dynamic = arrayOf(x, y, z, w)

/**
 * Create a viewport array [x, y, width, height] for View.setViewport().
 */
fun viewport(x: Int, y: Int, width: Int, height: Int): dynamic = arrayOf(x, y, width, height)

/**
 * `Filament.Camera$Fov.VERTICAL`. `Camera.setProjectionFov` is an embind method with a strict arity
 * of 5, so every call must pass it.
 *
 * A function, so it resolves after `Filament.init()` has filled the global. `\$` escapes Kotlin
 * string interpolation.
 */
fun fovVertical(): dynamic = js("Filament.Camera\$Fov.VERTICAL")

/**
 * `Filament.View$BlendMode.TRANSLUCENT`, resolved lazily like [fovVertical].
 *
 * A translucent view clears its own buffers to transparent and composites the tone-mapped
 * scene over the swap chain, which the renderer clears with `clearColor` as a raw value.
 * The background colour therefore skips the tone mapper and lands on screen exactly as
 * given (#3879).
 */
fun viewBlendModeTranslucent(): dynamic = js("Filament.View\$BlendMode.TRANSLUCENT")

/**
 * A `ColorGrading` with the Filmic tone mapper — the default of SceneView Android
 * (`SceneFactories.createView`), so one model grades the same on both platforms.
 * Filament's own default is ACES (legacy), which grades PBR content cooler and less
 * saturated — Android kept Filmic for that reason.
 *
 * The caller owns the returned object: `engine.destroyColorGrading(it)` at teardown.
 */
internal fun filmicColorGrading(engine: Engine): dynamic {
    val builder: dynamic = js("Filament.ColorGrading.Builder()")
    return builder.toneMapping(js("Filament.ColorGrading\$ToneMapping.FILMIC")).build(engine)
}

/** Reads a Filament.js float3. */
internal fun readFloat3(v: dynamic): Float3 =
    Float3((v[0] as Number).toFloat(), (v[1] as Number).toFloat(), (v[2] as Number).toFloat())

/**
 * Creates a Filament entity through the runtime `Filament` global.
 *
 * Not through the external [EntityManager]: Filament's classes are captured at module load, before
 * `Filament.init()` attaches them, so the companion is still undefined. And `unsafeCast`, never
 * `as`: entities are not instances of a runtime class.
 */
internal fun newEntity(): Entity = js("Filament.EntityManager.get().create()").unsafeCast<Entity>()
