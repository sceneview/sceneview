package io.github.sceneview.demo.demos.internal

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.BundledModelCredit
import io.github.sceneview.demo.common.bundledModelCredits
import io.github.sceneview.node.ModelPart

/** Bundled showroom model showcased in Product Configurator (`CC-BY-4.0`, 7.4 MB). */
internal const val CONFIGURATOR_MODEL_PATH: String = "models/khronos_chronograph_watch.glb"

/**
 * Factory glTF variant whose materials match the Chronograph Watch's opening appearance in the
 * bundled GLB (`Midnight Gold`, index 1).
 */
internal const val CONFIGURATOR_DEFAULT_EDITION_NAME: String = "Midnight Gold"

/**
 * Debug-only `qa_state` value that lands on a multi-part customized timepiece (`Case` in
 * brushed titanium so the shared 12/3/6/9 dial numerals shine in silver, `Weave` in polished
 * cobalt, and `Pushers` in brushed cobalt) for before/after capture.
 */
internal const val CONFIGURATOR_QA_CUSTOMIZED: String = "customized"

internal const val CONFIGURATOR_FALLBACK_AUTHOR: String = "Darmstadt Graphics Group (Eric Chadwick)"
internal const val CONFIGURATOR_FALLBACK_LICENSE: String = "CC-BY-4.0"

/**
 * Selectable regions of the Chronograph Watch. In the glTF, `Bezel Frame` is one primitive that
 * carries the case, crown guard, and 12/3/6/9 dial numerals together, so it is labelled `Case`.
 */
internal enum class ConfiguratorPartRole(
    val nodeNames: List<String>,
    @StringRes val labelRes: Int,
) {
    Case(listOf("Bezel Frame"), R.string.product_configurator_part_case),
    CarbonWeave(listOf("Band Carbon Fiber"), R.string.product_configurator_part_weave),
    Strap(listOf("Band Plastic"), R.string.product_configurator_part_strap),
    Pushers(listOf("Button Metal"), R.string.product_configurator_part_pushers),
    Clasp(listOf("Clasp DGG"), R.string.product_configurator_part_clasp),
    Dial(listOf("Watch Face"), R.string.product_configurator_part_dial),
    Hands(
        listOf("Hand Hours", "Hand Minutes", "Hand Seconds", "Hand Setting"),
        R.string.product_configurator_part_hands,
    ),
    Caseback(listOf("Backplate Khronos"), R.string.product_configurator_part_caseback),
}

/** Curated PBR finishes applied per part via `copyMaterialInstance` or `setMaterialInstance`. */
internal enum class ConfiguratorFinish(
    @StringRes val labelRes: Int,
    val metallic: Float?,
    val roughness: Float?,
    val clearCoat: Float? = null,
    val reflectance: Float = 0.5f,
    val usesCustomMaterial: Boolean = false,
) {
    Original(R.string.product_configurator_finish_original, metallic = null, roughness = null),
    Brushed(R.string.product_configurator_finish_brushed, metallic = 0.94f, roughness = 0.25f, clearCoat = 0f),
    Polished(R.string.product_configurator_finish_polished, metallic = 1.0f, roughness = 0.08f, clearCoat = 0.35f),
    Matte(R.string.product_configurator_finish_matte, metallic = 0.04f, roughness = 0.72f, clearCoat = 0f),
    Enamel(
        R.string.product_configurator_finish_enamel,
        metallic = 0.04f,
        roughness = 0.09f,
        clearCoat = 1.0f,
        reflectance = 0.85f,
        usesCustomMaterial = true,
    ),
}

/** Curated studio colorway swatches calibrated to stay balanced in light and dark showrooms. */
internal data class ConfiguratorSwatch(
    val key: String,
    @StringRes val labelRes: Int,
    val color: Color?,
    val previewColor: Color,
)

internal val CONFIGURATOR_SWATCHES: List<ConfiguratorSwatch> = listOf(
    ConfiguratorSwatch("original", R.string.product_configurator_color_original, null, Color.Transparent),
    ConfiguratorSwatch("cobalt", R.string.product_configurator_color_cobalt, Color(0xFF1346D1), Color(0xFF1A52E8)),
    ConfiguratorSwatch("gold", R.string.product_configurator_color_gold, Color(0xFFD9AA4E), Color(0xFFE0B45C)),
    ConfiguratorSwatch("titanium", R.string.product_configurator_color_titanium, Color(0xFFD6DDE7), Color(0xFFD6DDE7)),
    ConfiguratorSwatch("emerald", R.string.product_configurator_color_emerald, Color(0xFF1B6E52), Color(0xFF208362)),
    ConfiguratorSwatch("crimson", R.string.product_configurator_color_crimson, Color(0xFFBF2E2B), Color(0xFFD33834)),
    ConfiguratorSwatch("bronze", R.string.product_configurator_color_bronze, Color(0xFFB86C4A), Color(0xFFC27252)),
    ConfiguratorSwatch("obsidian", R.string.product_configurator_color_obsidian, Color(0xFF232832), Color(0xFF2A303C)),
)

/** 360° HDR / equirectangular lighting presets driven through `rememberEnvironment`. */
internal enum class ConfiguratorLighting(
    @StringRes val labelRes: Int,
    val showEnvironmentBackdrop: Boolean,
) {
    Showroom(R.string.ui_showroom, showEnvironmentBackdrop = false),
    StudioWarm(R.string.demo_environment_studio, showEnvironmentBackdrop = false),
    Courtyard(R.string.ui_chinese_garden, showEnvironmentBackdrop = true),
    Sunset(R.string.demo_environment_sunset, showEnvironmentBackdrop = true);

    fun assetPath(isDark: Boolean): String = when (this) {
        Showroom -> if (isDark) "environments/studio_showroom_dark_2k.hdr" else "environments/studio_showroom_light_2k.hdr"
        StudioWarm -> "environments/studio_warm_2k.hdr"
        Courtyard -> "environments/chinese_garden_2k.hdr"
        Sunset -> "environments/sky_on_fire_2k.hdr"
    }
}

/** Per-part active customization state. */
internal data class PartStyleOverride(
    val swatchKey: String? = null,
    val finish: ConfiguratorFinish = ConfiguratorFinish.Original,
) {
    val isDefault: Boolean get() = swatchKey == null && finish == ConfiguratorFinish.Original

    val swatch: ConfiguratorSwatch? get() = swatchKey?.let(::findConfiguratorSwatch)
}

internal data class ProductConfiguratorSeed(
    val selectedNodeName: String?,
    val overridesByNodeName: Map<String, PartStyleOverride>,
)

internal fun findConfiguratorSwatch(key: String?): ConfiguratorSwatch? =
    if (key == null || key == "original") null
    else CONFIGURATOR_SWATCHES.firstOrNull { it.key == key }

/** Stable key identifying a single glTF mesh primitive within a [ModelNode]. */
internal fun configuratorPartKey(part: ModelPart): String =
    "${part.name.orEmpty()}#${part.primitiveIndex}"

/**
 * Resolves the glTF variant index that matches the watch's opening look (`Midnight Gold`), falling
 * back to `0` if renamed or `-1` when the model exposes no variants.
 */
internal fun configuratorDefaultVariantIndex(variantNames: List<String>): Int {
    if (variantNames.isEmpty()) return -1
    val match = variantNames.indexOf(CONFIGURATOR_DEFAULT_EDITION_NAME)
    return if (match >= 0) match else 0
}

/**
 * Maps a tapped glTF node name to the customizable part underneath when transparent glass sits in
 * front of the dial (`Glass Face` → `Watch Face`).
 */
internal fun resolveTappedPartName(tappedName: String?): String? =
    if (tappedName == "Glass Face") "Watch Face" else tappedName

/** Redirects 3D taps on the transparent crystal (`Glass Face`) to the dial (`Watch Face`). */
internal fun resolveTappedConfiguratorPart(
    tapped: ModelPart,
    allParts: List<ModelPart>,
): ModelPart {
    val targetName = resolveTappedPartName(tapped.name) ?: return tapped
    return if (targetName == tapped.name) tapped else allParts.firstOrNull { it.name == targetName } ?: tapped
}

/** Node names updated together when customizing [partName] (keeps all four watch hands in sync). */
internal fun configuratorTargetPartNames(partName: String?): Set<String> = when {
    partName == null -> emptySet()
    partName in ConfiguratorPartRole.Hands.nodeNames -> ConfiguratorPartRole.Hands.nodeNames.toSet()
    else -> setOf(partName)
}

/** Parts updated together when editing [selectedPart] (all four hands move together). */
internal fun configuratorTargetParts(
    allParts: List<ModelPart>,
    selectedPart: ModelPart,
): List<ModelPart> {
    if (selectedPart.name !in ConfiguratorPartRole.Hands.nodeNames) return listOf(selectedPart)
    return allParts.filter { it.name in ConfiguratorPartRole.Hands.nodeNames }.ifEmpty { listOf(selectedPart) }
}

/** Human-friendly label resource for a glTF watch part name. */
@StringRes
internal fun configuratorPartLabelRes(partName: String?): Int? = when (partName) {
    "Bezel Frame" -> R.string.product_configurator_part_case
    "Band Carbon Fiber" -> R.string.product_configurator_part_weave
    "Band Plastic" -> R.string.product_configurator_part_strap
    "Button Metal" -> R.string.product_configurator_part_pushers
    "Button Plastic" -> R.string.product_configurator_part_pusher_guards
    "Clasp DGG" -> R.string.product_configurator_part_clasp
    "Glass Face" -> R.string.product_configurator_part_crystal
    "Watch Face" -> R.string.product_configurator_part_dial
    "Backplate Khronos" -> R.string.product_configurator_part_caseback
    "Hand Hours", "Hand Minutes", "Hand Seconds", "Hand Setting" -> R.string.product_configurator_part_hands
    else -> null
}

/** Whether resetting a base color must preserve a printed texture (dial indices, caseback engraving). */
internal fun configuratorShouldKeepTexture(partName: String?): Boolean =
    partName == "Watch Face" || partName == "Backplate Khronos" || partName == "Clasp DGG"

/** Resolves the seeded customization for debug QA (`--es qa_state customized`). */
internal fun configuratorQaSeed(qaState: String?): ProductConfiguratorSeed? {
    if (qaState != CONFIGURATOR_QA_CUSTOMIZED) return null
    return ProductConfiguratorSeed(
        selectedNodeName = "Bezel Frame",
        overridesByNodeName = mapOf(
            "Bezel Frame" to PartStyleOverride(swatchKey = "titanium", finish = ConfiguratorFinish.Brushed),
            "Band Carbon Fiber" to PartStyleOverride(swatchKey = "cobalt", finish = ConfiguratorFinish.Polished),
            "Button Metal" to PartStyleOverride(swatchKey = "cobalt", finish = ConfiguratorFinish.Brushed),
        ),
    )
}

/** Picks an appropriate default solid base color if a user activates custom Enamel without picking a swatch. */
internal fun configuratorEffectiveEnamelColor(swatch: ConfiguratorSwatch?, isDark: Boolean): Color =
    swatch?.color ?: if (isDark) Color(0xFFD6DDE7) else Color(0xFF232832)

/** Extracts bundled model attribution for [CONFIGURATOR_MODEL_PATH] from offline `CREDITS.md` content. */
internal fun configuratorBundledCredit(creditsMarkdown: String?): BundledModelCredit {
    val row = creditsMarkdown
        ?.let(::bundledModelCredits)
        ?.firstOrNull { it.path == CONFIGURATOR_MODEL_PATH }
    return row ?: BundledModelCredit(
        path = CONFIGURATOR_MODEL_PATH,
        title = "Chronograph Watch",
        source = "https://github.com/KhronosGroup/glTF-Sample-Assets/tree/main/Models/ChronographWatch",
        author = CONFIGURATOR_FALLBACK_AUTHOR,
        license = CONFIGURATOR_FALLBACK_LICENSE,
    )
}
