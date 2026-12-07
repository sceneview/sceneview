package io.github.sceneview.demo.demos.internal

/** A screen's casting choice. Size is the estimated longest physical dimension, in metres. */
internal data class DemoSubject(
    val assetPath: String,
    val displayName: String,
    val realSizeMetres: Float,
) {
    val id: String get() = assetPath.substringAfterLast('/').substringBeforeLast('.')
}

/**
 * The demo's casting, one subject per screen — the art director's table of 07/12
 * (profile-private `plans/canal-antigravity/da-apps-v3-material3.md`, section 3). Change a
 * screen's subject here, independently of the home hero.
 */
internal object DemoSubjects {
    private val chronograph = DemoSubject("models/khronos_chronograph_watch.glb", "Chronograph Watch", 0.05f)
    private val mavic = DemoSubject("models/dji_mavic_3_v2.glb", "Mavic 3", 0.35f)
    private val airJordan = DemoSubject("models/air_jordan_1.glb", "Air Jordan 1", 0.3f)
    private val iridescentDish = DemoSubject("models/khronos_iridescent_dish.glb", "Iridescent Dish", 0.3f)
    private val lantern = DemoSubject("models/khronos_lantern.glb", "Lantern", 0.5f)
    private val canon = DemoSubject("models/canon_at1.glb", "Canon AT-1", 0.15f)
    private val motoHelmet = DemoSubject("models/moto_helmet_v2.glb", "Moto Helmet", 0.35f)
    private val vespa = DemoSubject("models/vespa_et3.glb", "Vespa ET3", 1.8f)
    private val plant = DemoSubject("models/khronos_diffuse_transmission_plant.glb", "Diffuse Transmission Plant", 0.6f)
    private val shoe = DemoSubject("models/khronos_materials_variants_shoe.glb", "Materials Variants Shoe", 0.3f)
    private val sunglasses = DemoSubject("models/khronos_sunglasses.glb", "Sunglasses", 0.15f)
    private val phoenix = DemoSubject("models/phoenix_bird.glb", "Phoenix", 0.6f)
    private val kitchenAid = DemoSubject("models/kitchenaid_stand_mixer.glb", "KitchenAid Stand Mixer", 0.4f)
    private val smeg = DemoSubject("models/smeg_toaster.glb", "SMEG Toaster", 0.3f)

    val modelViewer = DemoSubject("models/khronos_chronograph_watch.glb", "Chronograph Watch", 0.05f)
    val lighting = DemoSubject("models/khronos_chronograph_watch.glb", "Chronograph Watch", 0.05f)
    val cameraPath = DemoSubject("models/dji_mavic_3_v2.glb", "Mavic 3", 0.35f)
    val cameraGestures = DemoSubject("models/canon_at1.glb", "Canon AT-1", 0.15f)
    val contactShadows = DemoSubject("models/khronos_lantern.glb", "Lantern", 0.5f)
    val secondaryCamera = DemoSubject("models/moto_helmet_v2.glb", "Moto Helmet", 0.35f)
    val materialOcclusion = DemoSubject("models/shiba.glb", "Shiba", 0.7f)
    // The art direction asked for Shoe + Sunglasses; only the Shoe and the Chronograph declare
    // KHR_materials_variants in their shipped GLB JSON headers, so the Chronograph stands in.
    val materialVariants = listOf(shoe, chronograph)
    /** Point & Ask's default drop prop; [pointAndAskProps] is the whole picker, in order. */
    val pointAndAsk = DemoSubject("models/canon_at1.glb", "Canon AT-1", 0.15f)
    val pointAndAskProps = listOf(canon, kitchenAid, smeg)
    val arPlacement = DemoSubject("models/air_jordan_1.glb", "Air Jordan 1", 0.3f)
    val arSurfaces = DemoSubject("models/khronos_diffuse_transmission_plant.glb", "Diffuse Transmission Plant", 0.6f)
    val arCloudAnchor = DemoSubject("models/khronos_lantern.glb", "Lantern", 0.5f)
    val arCollaborative = DemoSubject("models/khronos_lantern.glb", "Lantern", 0.5f)
    val arGeospatial = DemoSubject("models/vespa_et3.glb", "Vespa ET3", 1.8f)
    val arRecordPlayback = DemoSubject("models/air_jordan_1.glb", "Air Jordan 1", 0.3f)
    val rerun = DemoSubject("models/canon_at1.glb", "Canon AT-1", 0.15f)
    val arDebug = DemoSubject("models/smeg_toaster.glb", "SMEG Toaster", 0.3f)
    val spatialAnswer = DemoSubject("models/polyhaven_antique_ceramic_vase.glb", "Antique Ceramic Vase", 0.4f)

    val surprise = listOf(
        chronograph, mavic, airJordan, iridescentDish, lantern, motoHelmet,
        vespa, canon, phoenix, shoe, plant, sunglasses,
    )
    val arPicker = listOf(arPlacement) + surprise.filter { it.assetPath != arPlacement.assetPath }
}
