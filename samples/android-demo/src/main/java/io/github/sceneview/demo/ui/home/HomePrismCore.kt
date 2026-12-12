package io.github.sceneview.demo.ui.home

import androidx.compose.ui.graphics.Color
import com.google.android.filament.MaterialInstance
import dev.romainguy.kotlin.math.Quaternion
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.theme.ShowroomPalette
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.colorOf
import io.github.sceneview.math.toLinearSpace
import io.github.sceneview.node.ModelNode
import kotlin.math.PI
import kotlin.math.sin

internal const val PRISM_ISOMETRIC_PITCH = 35.26439f
internal const val PRISM_MAX_FPS = 60

private val PRISM_DARK_SHOWROOM = ShowroomPalette(
    top = Color(0xFF090C11),
    horizon = Color(0xFF090D15),
    floor = Color(0xFF0A0F1A),
    pool = Color(0xFF172235),
)
private val PRISM_LIGHT_SHOWROOM = with(SceneViewTokens.Showroom.Light) {
    ShowroomPalette(top = top, horizon = horizon, floor = Color(0xFFF3F5F9), pool = pool)
}

internal fun prismShowroomPalette(dark: Boolean): ShowroomPalette =
    if (dark) PRISM_DARK_SHOWROOM else PRISM_LIGHT_SHOWROOM

/** One set of material instances for the viewer, owned by its MaterialLoader. */
internal class PrismMaterials(loader: MaterialLoader) {
    private val pbr = loader.createMaterial("materials/studio_pbr.filamat")
    private val titanium = loader.createInstance(pbr)
    private val veins = loader.createInstance(pbr)
    private val chrome = loader.createInstance(pbr)
    private val trim = loader.createInstance(pbr)
    private val ring = loader.createInstance(loader.createMaterial("materials/cosmos_ring.filamat"))
    private val darkShellSlots by lazy(LazyThreadSafetyMode.NONE) {
        // Alpha compositing reveals the core. The studio's Fresnel reflection catches the cyan
        // bevels as they turn.
        listOf(
            loader.clearGlass(0x9CCDEA, alpha = 0.06f, metallic = 0f, roughness = 0.07f, reflectance = 0.35f),
            loader.clearGlass(0xB9DAF1, alpha = 0.24f, metallic = 0f, roughness = 0.30f, reflectance = 0.55f),
            loader.clearGlass(0x66D2F4, alpha = 0.40f, metallic = 0.55f, roughness = 0.12f, reflectance = 0.58f),
        )
    }
    private val lightShellSlots by lazy(LazyThreadSafetyMode.NONE) {
        val glass = loader.createMaterial("materials/studio_glass.filamat")
        listOf(
            loader.createInstance(glass).apply { lightGlass(0x4E8EF7, 0.30f, 0.08f, 0.90f) },
            loader.createInstance(glass).apply { lightGlass(0xA8CAFD, 0.56f, 0.34f, 0.72f) },
            loader.createInstance(glass).apply { lightGlass(0x286DDD, 0.70f, 0.11f, 0.82f) },
        )
    }
    private val bracketSlots = listOf(chrome, trim)
    private var themedDark: Boolean? = null
    private var veinTint = linear(0x38BDF8)
    private var lastPulse = Float.NaN

    fun applyTheme(dark: Boolean): Boolean {
        if (themedDark == dark) return false
        themedDark = dark
        titanium.metal(if (dark) 0x465465 else 0x1E293B, if (dark) 0.92f else 0.88f, if (dark) 0.22f else 0.24f)
        chrome.metal(if (dark) 0xB7C7DA else 0xDDE5F0, if (dark) 0.94f else 0.90f, if (dark) 0.16f else 0.18f)
        trim.metal(if (dark) 0x327BEE else 0x245AC8, 0.90f, 0.18f)
        veins.metal(0x11223F, 0f, 0.30f)
        veinTint = linear(if (dark) 0x38BDF8 else 0x1D6CF6)
        val pulse = if (lastPulse.isNaN()) 1f else lastPulse
        lastPulse = Float.NaN
        pulseVeins(pulse)

        val halo = linear(if (dark) 0x58C5FF else 0x3277F4)
        ring.setParameter("ringColor", halo.x, halo.y, halo.z)
        ring.setParameter("sunPosition", 0.15f, 0.26f, 0.60f)
        ring.setParameter("sunColor", 2f, 2f, 2f)
        ring.setParameter("planetRadius", 0.086f)
        // The procedural annulus uses radii in mesh space and scales density by 0.62.
        ring.setParameter("ringInner", 0.191f)
        ring.setParameter("ringOuter", 0.195f)
        ring.setParameter("intensity", (if (dark) 0.35f else 0.28f) / 0.62f)
        return true
    }

    fun bindShell(shell: ModelNode.RenderableNode, dark: Boolean) {
        // Slot order follows the mesh primitives in tools/generate-sceneview-hero.py.
        shell.materialInstances = if (dark) darkShellSlots else lightShellSlots
    }

    fun bind(model: ModelNode) {
        model.renderableNodes.forEach { node ->
            when (node.name) {
                "InnerCore" -> node.materialInstance = titanium
                "InnerCoreVeins" -> node.materialInstance = veins
                "ArBrackets" -> node.materialInstances = bracketSlots
                "OrbitalRing" -> node.materialInstance = ring
                else -> Unit
            }
        }
    }

    fun pulseVeins(pulse: Float) {
        if (pulse == lastPulse) return
        lastPulse = pulse
        val strength = 2.2f * pulse
        veins.setParameter("emissive", veinTint.x * strength, veinTint.y * strength, veinTint.z * strength)
    }

    private fun MaterialLoader.clearGlass(
        rgb: Int, alpha: Float, metallic: Float, roughness: Float, reflectance: Float,
    ): MaterialInstance = createColorInstance(Color.Transparent, metallic, roughness, reflectance).apply {
        glassTint(rgb, alpha)
    }

    private fun MaterialInstance.lightGlass(rgb: Int, alpha: Float, roughness: Float, transmission: Float) {
        glassTint(rgb, alpha)
        setParameter("roughness", roughness)
        setParameter("reflectance", 0.5f)
        setParameter("transmission", transmission)
        setParameter("ior", 1.48f)
    }

    private fun MaterialInstance.glassTint(rgb: Int, alpha: Float) {
        val color = linear(rgb)
        // Filament's transparent blend expects premultiplied linear colour.
        setParameter("color", color.x * alpha, color.y * alpha, color.z * alpha, alpha)
    }

    private fun MaterialInstance.metal(rgb: Int, metallic: Float, roughness: Float) {
        val color = linear(rgb)
        setParameter("color", color.x, color.y, color.z, 1f)
        setParameter("metallic", metallic)
        setParameter("roughness", roughness)
        setParameter("reflectance", 0.5f)
        setParameter("clearCoat", 0f)
        setParameter("clearCoatRoughness", 0.03f)
        setParameter("sheenColor", 0f, 0f, 0f)
        setParameter("sheenRoughness", 0f)
        setParameter("emissive", 0f, 0f, 0f)
    }

    private fun linear(rgb: Int) = colorOf(rgb or 0xFF000000.toInt()).toLinearSpace()
}

/** Runs on the existing viewer's frame callback, outside Compose state. */
internal class HomePrismCore(private val materials: PrismMaterials, initialSeconds: Double) {
    private val clock = HeroClock(initialSeconds)
    private var pose: Pose? = null
    val seconds: Double get() = clock.seconds

    fun bind(model: ModelNode, dark: Boolean) {
        materials.applyTheme(dark)
        materials.bind(model)
        val shell = model.renderableNodes.firstOrNull { it.name == "OuterGlassCube" } ?: return
        materials.bindShell(shell, dark)
        val levitation = model.emptyNodes.firstOrNull { it.name == "Levitation" } ?: return
        val core = model.renderableNodes.firstOrNull { it.name == "InnerCore" } ?: return
        pose = Pose(model, levitation, shell, core)
    }

    fun applyTheme(dark: Boolean): Boolean {
        if (!materials.applyTheme(dark)) return false
        pose?.applyTheme(dark)
        return true
    }

    fun hold(motionEnabled: Boolean) {
        clock.pause()
        pose?.apply(if (motionEnabled) seconds else 0.0)
    }

    fun frame(nanos: Long) {
        pose?.apply(clock.frame(nanos, moving = true))
    }

    private inner class Pose(
        private val model: ModelNode,
        private val levitation: ModelNode.EmptyNode,
        private val shell: ModelNode.RenderableNode,
        private val core: ModelNode.RenderableNode,
    ) {
        private val shellRest = shell.authoredRotation()
        private val coreRest = core.authoredRotation()
        private var shown = Double.NaN

        fun applyTheme(dark: Boolean) {
            if (!shell.isDestroyed && !model.isModelDestroyed) materials.bindShell(shell, dark)
        }

        fun apply(seconds: Double) {
            if (shown == seconds || levitation.isDestroyed || model.isModelDestroyed) return
            shown = seconds
            // The authored base touches the table in AR. Raise only the Home sculpture enough
            // to keep its lowest point above the showroom floor throughout the 12 mm travel.
            levitation.position = Position(y = 0.008f + 0.006f * sin(2 * PI * seconds / 4.5).toFloat())
            shell.quaternion = Quaternion.fromAxisAngle(UP, (seconds * 8.0 % 360.0).toFloat()) * shellRest
            core.quaternion = Quaternion.fromAxisAngle(TILTED_UP, (-seconds * 4.0 % 360.0).toFloat()) * coreRest
            materials.pulseVeins(1f + 0.18f * sin(2 * PI * 0.4 * seconds).toFloat())
        }
    }

    private fun ModelNode.RenderableNode.authoredRotation(): Quaternion {
        // gltfio wrote the local matrix before SceneView wrapped the entity. Seed the TRS cache
        // so the quaternion writes also keep the mesh's authored centre translation.
        val authoredTransform = transform
        transform = authoredTransform
        return quaternion
    }

    private companion object {
        val UP = Direction(0f, 1f, 0f)
        val TILTED_UP = Direction(0f, 0.95105654f, 0.309017f) // 18° towards the opening camera.
    }
}
