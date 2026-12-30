package io.github.sceneview.demo.demos.internal

import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderTarget
import com.google.android.filament.Renderer
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import com.google.android.filament.View
import com.google.android.filament.Viewport
import io.github.sceneview.camera.CameraPose
import io.github.sceneview.demo.ui.viewer.ShowroomMath
import io.github.sceneview.destroyRendererWhenBackendIdle
import io.github.sceneview.math.copyColumnsInto
import io.github.sceneview.safeDestroyCamera
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Offscreen planar mirror renderer for the canyon river at `y = 0`.
 *
 * Mirrors the active chase camera across `y = 0` and renders only [MIRROR_LAYER] entities
 * (above-water canyon cliffs, boulders, racing gates, drone, and skybox — never water or riverbed)
 * into a pre-exposed linear `RGBA16F` target consumed by `canyon_water.mat`.
 */
internal class CanyonWaterReflection(
    private val engine: Engine,
    private val mainView: View,
) {
    private val renderer: Renderer = engine.createRenderer().apply {
        clearOptions = clearOptions.also {
            it.clear = true
            it.discard = true
            it.clearColor = doubleArrayOf(0.0, 0.0, 0.0, 1.0)
        }
    }
    private val cameraEntity = EntityManager.get().create()
    private val mirrorCamera: Camera = engine.createCamera(cameraEntity)
    val mirrorView: View = engine.createView().apply {
        camera = mirrorCamera
        isPostProcessingEnabled = false
        setShadowingEnabled(false)
        ambientOcclusionOptions = ambientOcclusionOptions.also { it.enabled = false }
        isFrontFaceWindingInverted = true
        blendMode = View.BlendMode.OPAQUE
        dithering = View.Dithering.NONE
        setVisibleLayers(ALL_LAYERS, MIRROR_LAYER)
    }

    private var color: Texture? = null
    private var depth: Texture? = null
    private var target: RenderTarget? = null
    private var width = 0
    private var height = 0

    private val eyeScratch = FloatArray(MAT4)
    private val eyeModel = DoubleArray(MAT4)
    private val mirrorModel = DoubleArray(MAT4)
    private val mirrorViewMat = DoubleArray(MAT4)
    private val mirrorProjMat = DoubleArray(MAT4)
    private val reflectionMatrix = FloatArray(MAT4)

    private var frameParity = 0
    private var hasValidImage = false
    val hasValidReflection: Boolean get() = hasValidImage

    fun syncFog(source: View) {
        val src = source.fogOptions
        mirrorView.fogOptions = mirrorView.fogOptions.also { dst ->
            dst.enabled = src.enabled
            dst.distance = src.distance
            dst.cutOffDistance = src.cutOffDistance
            dst.maximumOpacity = src.maximumOpacity
            dst.height = src.height
            dst.heightFalloff = src.heightFalloff
            dst.density = src.density
            dst.inScatteringStart = src.inScatteringStart
            dst.inScatteringSize = src.inScatteringSize
            dst.fogColorFromIbl = src.fogColorFromIbl
            dst.color[0] = src.color[0]
            dst.color[1] = src.color[1]
            dst.color[2] = src.color[2]
        }
    }

    fun disable(waterMaterial: MaterialInstance) {
        waterMaterial.setParameter("reflectionStrength", 0f)
        hasValidImage = false
    }

    /**
     * Renders the mirrored river reflection for the given [cameraPose], [focalLengthMm], and clip
     * planes. Uses explicit [overrideWidth] / [overrideHeight] during offline film capture where the
     * main view viewport is only switched inside `DemoFilmTest`'s render pass.
     */
    fun update(
        waterMaterial: MaterialInstance,
        mainCamera: Camera,
        cameraPose: CameraPose,
        focalLengthMm: Double,
        near: Double,
        far: Double,
        tier: CanyonQualityTier,
        overrideWidth: Int? = null,
        overrideHeight: Int? = null,
    ) {
        if (tier.planarReflectionScale <= 0f || cameraPose.position.y <= 0.04f) {
            disable(waterMaterial)
            return
        }
        val scene = mainView.scene ?: return
        val viewport = mainView.viewport
        val viewW = overrideWidth ?: viewport.width
        val viewH = overrideHeight ?: viewport.height
        if (viewW <= 0 || viewH <= 0) return

        if (mirrorView.scene !== scene) mirrorView.scene = scene
        ensureTarget(viewW, viewH, tier.planarReflectionScale, waterMaterial)

        cameraPose.transform().copyColumnsInto(eyeScratch)
        for (i in 0 until MAT4) eyeModel[i] = eyeScratch[i].toDouble()
        ShowroomMath.mirrorModelMatrix(eyeModel, 0f, mirrorModel)
        mirrorCamera.setModelMatrix(mirrorModel)

        val aspect = viewW.toDouble() / viewH.toDouble()
        mirrorCamera.setLensProjection(focalLengthMm, aspect, near, far)
        mirrorCamera.setExposure(mainCamera.aperture, mainCamera.shutterSpeed, mainCamera.sensitivity)

        val renderThisFrame = !hasValidImage || !tier.skipMovingMirrorFrames || (frameParity and 1 == 0)
        frameParity++
        if (renderThisFrame) {
            renderer.renderStandaloneView(mirrorView)
            mirrorCamera.getProjectionMatrix(mirrorProjMat)
            mirrorCamera.getViewMatrix(mirrorViewMat)
            val clip = ShowroomMath.multiply(mirrorProjMat, mirrorViewMat)
            for (i in 0 until MAT4) reflectionMatrix[i] = clip[i].toFloat()
            hasValidImage = true
        }

        waterMaterial.setParameter("reflectionMatrix", MaterialInstance.FloatElement.MAT4, reflectionMatrix, 0, 1)
        waterMaterial.setParameter("reflectionStrength", 1f)
        waterMaterial.setParameter("reflectionTexel", 1f / width, 1f / height)
    }

    private fun ensureTarget(viewW: Int, viewH: Int, scale: Float, waterMaterial: MaterialInstance) {
        val w = max(1, (viewW * scale).roundToInt())
        val h = max(1, (viewH * scale).roundToInt())
        if (w == width && h == height && target != null) return
        destroyTarget()
        width = w
        height = h
        val colorTex = Texture.Builder()
            .width(w).height(h).levels(1)
            .format(Texture.InternalFormat.RGBA16F)
            .usage(Texture.Usage.COLOR_ATTACHMENT or Texture.Usage.SAMPLEABLE)
            .build(engine)
        val depthTex = Texture.Builder()
            .width(w).height(h).levels(1)
            .format(Texture.InternalFormat.DEPTH24)
            .usage(Texture.Usage.DEPTH_ATTACHMENT)
            .build(engine)
        target = RenderTarget.Builder()
            .texture(RenderTarget.AttachmentPoint.COLOR, colorTex)
            .texture(RenderTarget.AttachmentPoint.DEPTH, depthTex)
            .build(engine)
        color = colorTex
        depth = depthTex
        mirrorView.renderTarget = target
        mirrorView.viewport = Viewport(0, 0, w, h)
        hasValidImage = false
        waterMaterial.setParameter(
            "reflection",
            colorTex,
            TextureSampler(
                TextureSampler.MinFilter.LINEAR,
                TextureSampler.MagFilter.LINEAR,
                TextureSampler.WrapMode.CLAMP_TO_EDGE,
            ),
        )
    }

    private fun destroyTarget() {
        mirrorView.renderTarget = null
        target?.let { engine.destroyRenderTarget(it) }
        color?.let { engine.destroyTexture(it) }
        depth?.let { engine.destroyTexture(it) }
        target = null
        color = null
        depth = null
        width = 0
        height = 0
    }

    fun destroy() {
        destroyTarget()
        runCatching { engine.destroyView(mirrorView) }
        engine.safeDestroyCamera(mirrorCamera)
        EntityManager.get().destroy(cameraEntity)
        engine.destroyRendererWhenBackendIdle(renderer)
    }

    companion object {
        const val MIRROR_LAYER = 0x2
        const val ALL_LAYERS = 0xff
        private const val MAT4 = 16
    }
}
