package io.github.sceneview.demo.demos.internal

/** A screen's casting choice. Size is the estimated longest physical dimension, in metres. */
internal data class DemoSubject(
    val assetPath: String,
    val displayName: String,
    val realSizeMetres: Float,
) {
    val id: String get() = assetPath.substringAfterLast('/').substringBeforeLast('.')
}

/** Provisional art direction: change a screen's subject here, independently of the home hero. */
internal object DemoSubjects {
    val modelViewer = DemoSubject("models/khronos_chronograph_watch.glb", "Chronograph Watch", 0.05f)
    val lighting = DemoSubject("models/moto_helmet_v2.glb", "Moto Helmet", 0.35f)
    val cameraPath = DemoSubject("models/dji_mavic_3_v2.glb", "Mavic 3", 0.35f)
    val cameraGestures = DemoSubject("models/vespa_et3.glb", "Vespa ET3", 1.8f)
    val contactShadows = DemoSubject("models/khronos_lantern.glb", "Lantern", 0.5f)
    val secondaryCamera = DemoSubject("models/canon_at1.glb", "Canon AT-1", 0.15f)
    val materialOcclusion = DemoSubject("models/shiba.glb", "Shiba", 0.7f)
    private val shoe = DemoSubject("models/khronos_materials_variants_shoe.glb", "Materials Variants Shoe", 0.3f)
    // Both shipped GLB JSON headers declare KHR_materials_variants (three and four variants).
    val materialVariants = listOf(shoe, modelViewer)
    val pointAndAsk = DemoSubject("models/kitchenaid_stand_mixer.glb", "KitchenAid Stand Mixer", 0.4f)
    val arPlacement = DemoSubject("models/vespa_et3.glb", "Vespa ET3", 1.8f)
    val arSurfaces = DemoSubject("models/vespa_et3.glb", "Vespa ET3", 1.8f)
    val arCloudAnchor = DemoSubject("models/phoenix_bird.glb", "Phoenix", 0.6f)
    val arCollaborative = DemoSubject("models/phoenix_bird.glb", "Phoenix", 0.6f)
    val arGeospatial = DemoSubject("models/khronos_lantern.glb", "Lantern", 0.5f)
    val arRecordPlayback = DemoSubject("models/air_jordan_1.glb", "Air Jordan 1", 0.3f)
    val rerun = DemoSubject("models/canon_at1.glb", "Canon AT-1", 0.15f)
    val arDebug = DemoSubject("models/smeg_toaster.glb", "SMEG Toaster", 0.3f)
    val spatialAnswer = DemoSubject("models/polyhaven_antique_ceramic_vase.glb", "Antique Ceramic Vase", 0.4f)

    val surprise = listOf(
        modelViewer,
        contactShadows,
        DemoSubject("models/khronos_iridescent_dish.glb", "Iridescent Dish", 0.3f),
        cameraPath, lighting, cameraGestures, secondaryCamera, arCloudAnchor, shoe,
        DemoSubject("models/khronos_diffuse_transmission_plant.glb", "Diffuse Transmission Plant", 0.6f),
        DemoSubject("models/khronos_sunglasses.glb", "Sunglasses", 0.15f),
    )
    val arPicker = listOf(arPlacement) + surprise.filter { it.assetPath != arPlacement.assetPath }
}
