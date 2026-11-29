package io.github.sceneview.demo.sketchfab

/**
 * ✅ **Validated registry (2026-05-22, #2095)** — every `uid` below was
 * verified against `GET /v3/models/<uid>`: each returns **HTTP 200**, is
 * **`isDownloadable: true`**, and carries a **CC-BY 4.0** license. The earlier
 * Stage 1 placeholders all 404'd, which silently broke every streamed sample
 * demo; they have been replaced with real, downloadable Sketchfab models.
 *
 * If a model is later deleted or relicensed by its author the resolver still
 * falls back to `fallbackBundledPath`, so the demo never shows a broken state.
 * Re-validate the registry by re-running `GET /v3/models/<uid>` for every entry
 * if a streamed demo starts failing.
 *
 * The `fallbackBundledPath` + `licenseUrl` columns are authoritative — they
 * decide what the resolver hands a demo when the network/key is unavailable,
 * and the constructor's CC-BY check fires unconditionally.
 *
 * Curated registry of Sketchfab models streamed by the demo apps.
 *
 * Every entry is a [SketchfabSlug] whose license is **CC-BY** (Creative
 * Commons Attribution 4.0 International) — the only license SceneView's demo
 * apps redistribute. Non-CC-BY models (NC, ND, SA, Sketchfab Standard) are
 * deliberately rejected by [SketchfabSlug]'s constructor and surfaced by
 * [requireValid] so the registry can't silently regress.
 *
 * Entries are grouped by [SketchfabSlug.category] to match the demo that
 * streams them:
 *
 *  - `solar` — animated companions / orbital decoration for `OrbitalARDemo`.
 *  - `gallery` — variety pack of the removed `SceneGalleryDemo` (#4102); part of the Model
 *    Viewer's "Surprise me" pool now.
 *  - `animation` — skeletal-animated models for `AnimationDemo`.
 *  - `park` — the Model Viewer's Park: two oaks, a bench, a street lamp and a fern.
 *  - `ar_placement` — household-scale items for `ARPlacementDemo` /
 *    `ARPlacementDemo` (which absorbed `ARInstantPlacementDemo` in #3405).
 *  - `physics` — crash-test bodies for `PhysicsDemo`.
 *  - `materials` — PBR-material showcase models for `MaterialsDemo`.
 *
 * **Adding a new entry — checklist.** This list is small and reviewed by hand
 * because each entry implies a permanent third-party dependency on a model
 * an author can delete or relicense at any time.
 *
 *  1. Verify the Sketchfab page says **CC-BY 4.0** (a generic "Creative
 *     Commons" badge is not enough — click through to confirm "Attribution").
 *  2. Verify the model is marked downloadable in `glb` format (the resolver
 *     prefers glb > gltf > usdz; iOS can also consume usdz).
 *  3. Compute a realistic [SketchfabSlug.scaleToUnits] by eyeballing a
 *     Sketchfab viewer reading. Out-of-range models are rejected by
 *     [SketchfabAssetResolver.boundsAreSane].
 *  4. Pick an existing bundled fallback that visually resembles the streamed
 *     model — the user should not see a "broken" demo if the network is down.
 *
 * The registry intentionally keeps animal/object/themed variety low (≤ 4 per
 * category) to keep both the APK fallback footprint and the curation surface
 * small. Variety expansion is what the live Sketchfab API is for — see
 * [SketchfabService.search].
 */
object SampleAssets {

    /**
     * All curated entries flattened into a single list. Use [byCategory] when
     * iterating a single demo, [byUid] when looking up a specific slug.
     */
    val all: List<SketchfabSlug> = listOf(
        // ── Solar / Orbital scene (OrbitalARDemo) ──────────────────────────
        // 4 animated companions. Each carries a skeletal animation.
        // Every slot points at a *distinct* bundled GLB: OrbitalARDemo shows all
        // four at once on one anchor, so a shared fallback rendered the same
        // model four times around the ring in keyless mode (#3341, same defect
        // class as #2940 for `ar_placement`). Guarded by SampleAssetsTest.
        SketchfabSlug(
            uid = "0f24b085e8654e4db09c2fe681a79e3f",
            displayName = "Fantasy Butterfly",
            author = "lunequinox",
            licenseUrl = "https://creativecommons.org/licenses/by/4.0/",
            fallbackBundledPath = "models/dji_mavic_3_v2.glb",
            scaleToUnits = 0.25f,
            hasBakedAnimation = true,
            category = "solar",
            tags = listOf("insect", "low-poly"),
        ),
        SketchfabSlug(
            uid = "80f8d9a6dadc411e89ca366cb0cfb0d9",
            displayName = "Fluttering Butterfly",
            author = "LasquetiSpice",
            licenseUrl = "https://creativecommons.org/licenses/by/4.0/",
            fallbackBundledPath = "models/phoenix_bird.glb",
            scaleToUnits = 0.18f,
            hasBakedAnimation = true,
            category = "solar",
            tags = listOf("insect", "wings"),
        ),
        SketchfabSlug(
            uid = "d4fbcbaab845402999f30c5aa75851e6",
            displayName = "Animated Butterfly",
            author = "leorehman333",
            licenseUrl = "https://creativecommons.org/licenses/by/4.0/",
            fallbackBundledPath = "models/airpods_pro.glb",
            scaleToUnits = 0.12f,
            hasBakedAnimation = true,
            category = "solar",
            tags = listOf("insect"),
        ),
        SketchfabSlug(
            uid = "8ca3b9aa82694e6b8bc53a69b4529539",
            displayName = "Animated Butterflies",
            author = "bestgamekits",
            licenseUrl = "https://creativecommons.org/licenses/by/4.0/",
            fallbackBundledPath = "models/gopro_hero_8.glb",
            scaleToUnits = 0.35f,
            hasBakedAnimation = true,
            category = "solar",
            tags = listOf("insect", "swarm"),
        ),

        // ── Gallery (was SceneGalleryDemo, removed in #4102) ───────────────
        SketchfabSlug(
            uid = "88ed6191446749b9a9e24b995bcb5e1d",
            displayName = "PBR Low-Poly Fox",
            author = "Ida..Faber",
            licenseUrl = "https://creativecommons.org/licenses/by/4.0/",
            fallbackBundledPath = "models/ferrari_f40.glb",
            scaleToUnits = 0.40f,
            hasBakedAnimation = false,
            category = "gallery",
            tags = listOf("animal", "low-poly"),
        ),
        SketchfabSlug(
            uid = "7377ec591df04445a1aae370017aaa13",
            displayName = "Desk Lamp",
            author = "BlueHour",
            licenseUrl = "https://creativecommons.org/licenses/by/4.0/",
            fallbackBundledPath = "models/rivet_arc_floor_lamp.glb",
            scaleToUnits = 0.45f,
            hasBakedAnimation = false,
            category = "gallery",
            tags = listOf("furniture", "lighting"),
        ),
        SketchfabSlug(
            uid = "eeb9d9f0627f4783b5d16a8732f0d1a4",
            displayName = "Vintage Camera",
            author = "MartijnVaes",
            licenseUrl = "https://creativecommons.org/licenses/by/4.0/",
            fallbackBundledPath = "models/canon_eos_rp_v2.glb",
            scaleToUnits = 0.20f,
            hasBakedAnimation = false,
            category = "gallery",
            tags = listOf("hard-surface", "pbr"),
        ),
        SketchfabSlug(
            uid = "fd582b0d4a8c4af1a1b5c4f21a481c93",
            displayName = "Skovfogedegen Oak",
            author = "rigsters",
            licenseUrl = "https://creativecommons.org/licenses/by/4.0/",
            fallbackBundledPath = "models/porsche_911.glb",
            scaleToUnits = 2.30f,
            hasBakedAnimation = false,
            category = "gallery",
            tags = listOf("nature", "tree", "scan"),
        ),

        // ── Animation (AnimationDemo) ──────────────────────────────────────
        SketchfabSlug(
            uid = "574e006a4e50408d9565e82fafe8ef19",
            displayName = "Retro TV Robot",
            author = "ArtsByKev",
            licenseUrl = "https://creativecommons.org/licenses/by/4.0/",
            fallbackBundledPath = "models/AnimatedTrex.glb",
            scaleToUnits = 1.30f,
            hasBakedAnimation = true,
            category = "animation",
            tags = listOf("character", "loop"),
        ),
        SketchfabSlug(
            uid = "ad9bc16464744935b1ac9b7768a17474",
            displayName = "Catfish Mech",
            author = "jungle_jim",
            licenseUrl = "https://creativecommons.org/licenses/by/4.0/",
            fallbackBundledPath = "models/perseverance_rover.glb",
            scaleToUnits = 1.45f,
            hasBakedAnimation = true,
            category = "animation",
            tags = listOf("character", "mech"),
        ),
        SketchfabSlug(
            uid = "7190ff66cb3d4e729a2ab95aeb9e797f",
            displayName = "Walking Robot",
            author = "ArtsByKev",
            licenseUrl = "https://creativecommons.org/licenses/by/4.0/",
            fallbackBundledPath = "models/phoenix_bird.glb",
            scaleToUnits = 0.40f,
            hasBakedAnimation = true,
            category = "animation",
            tags = listOf("character", "loop"),
        ),
        SketchfabSlug(
            uid = "cc4ab41731cc4c94a6adf2983821d1a8",
            displayName = "Enforcer Mk1",
            author = "Mr0btainable",
            licenseUrl = "https://creativecommons.org/licenses/by/4.0/",
            fallbackBundledPath = "models/dji_mavic_3_v2.glb",
            scaleToUnits = 0.55f,
            hasBakedAnimation = true,
            category = "animation",
            tags = listOf("character", "mech"),
        ),

        // ── Park scene composition (Model Viewer's Park) ───────────────────
        SketchfabSlug(
            uid = "d841c3bcc5324daebee50f45619e05fc",
            displayName = "Oak Trees",
            author = "bumstrum",
            licenseUrl = "https://creativecommons.org/licenses/by/4.0/",
            fallbackBundledPath = "models/porsche_911.glb",
            scaleToUnits = 2.00f,
            hasBakedAnimation = false,
            category = "park",
            tags = listOf("nature", "tree"),
        ),
        SketchfabSlug(
            uid = "378cd6e6f505493aa8e22f68db1cabec",
            displayName = "Simple Park Bench",
            author = "Planetrix23",
            licenseUrl = "https://creativecommons.org/licenses/by/4.0/",
            fallbackBundledPath = "models/wishbone_chair.glb",
            scaleToUnits = 0.70f,
            hasBakedAnimation = false,
            category = "park",
            tags = listOf("furniture", "outdoor"),
        ),
        SketchfabSlug(
            uid = "6881aa1e84b047d79860fa9297e05e22",
            displayName = "Street Lamp",
            author = "bez_glaza",
            licenseUrl = "https://creativecommons.org/licenses/by/4.0/",
            fallbackBundledPath = "models/rivet_arc_floor_lamp.glb",
            scaleToUnits = 1.10f,
            hasBakedAnimation = false,
            category = "park",
            tags = listOf("lighting", "outdoor"),
        ),
        SketchfabSlug(
            uid = "42cb7fad10ba44ecbc9ae9cf5fdd63b6",
            displayName = "Plant Bush",
            author = "Batuhan13",
            licenseUrl = "https://creativecommons.org/licenses/by/4.0/",
            fallbackBundledPath = "models/chess_set.glb",
            scaleToUnits = 0.45f,
            hasBakedAnimation = false,
            category = "park",
            tags = listOf("nature", "plant"),
        ),

        // ── AR placement (ARPlacementDemo — pairwise distinct real-product fallbacks) ─
        SketchfabSlug(
            uid = "5f5ccee1514c440887c072fae8e0d699",
            displayName = "Coffee Mug",
            author = "FrenchBaguette",
            licenseUrl = "https://creativecommons.org/licenses/by/4.0/",
            fallbackBundledPath = "models/kitchenaid_stand_mixer.glb",
            scaleToUnits = 0.10f,
            hasBakedAnimation = false,
            category = "ar_placement",
            tags = listOf("kitchen", "prop"),
        ),
        SketchfabSlug(
            uid = "1ab9bf841df04c07b1819be596327629",
            displayName = "Potted Monstera",
            author = "ChubbyPanda",
            licenseUrl = "https://creativecommons.org/licenses/by/4.0/",
            fallbackBundledPath = "models/smeg_toaster.glb",
            scaleToUnits = 0.45f,
            hasBakedAnimation = false,
            category = "ar_placement",
            tags = listOf("plant", "decor"),
        ),
        SketchfabSlug(
            uid = "5ae3c72285474862a89d69c2f2ad2246",
            displayName = "Crates & Barrels",
            author = "jeandiz",
            licenseUrl = "https://creativecommons.org/licenses/by/4.0/",
            fallbackBundledPath = "models/air_jordan_1.glb",
            scaleToUnits = 0.60f,
            hasBakedAnimation = false,
            category = "ar_placement",
            tags = listOf("prop", "low-poly"),
        ),
        SketchfabSlug(
            uid = "7fab655234e84e0ea6a3ada36ece2ad1",
            displayName = "Wooden End Table",
            author = "mozillareality",
            licenseUrl = "https://creativecommons.org/licenses/by/4.0/",
            fallbackBundledPath = "models/rivet_aiden_armchair.glb",
            scaleToUnits = 0.60f,
            hasBakedAnimation = false,
            category = "ar_placement",
            tags = listOf("furniture"),
        ),
        SketchfabSlug(
            uid = "ca1cf1c435ec4012b9b6d5128333ad83",
            displayName = "Floor Lamp",
            author = "Mad_Lobster_Workshop",
            licenseUrl = "https://creativecommons.org/licenses/by/4.0/",
            fallbackBundledPath = "models/rivet_arc_floor_lamp.glb",
            scaleToUnits = 1.55f,
            hasBakedAnimation = false,
            category = "ar_placement",
            tags = listOf("furniture", "lighting"),
        ),
        SketchfabSlug(
            uid = "b54984abe2394345a81621719bf8bf1a",
            displayName = "Picture Frame",
            author = "jamiemcfarlane",
            licenseUrl = "https://creativecommons.org/licenses/by/4.0/",
            fallbackBundledPath = "models/polyhaven_wall_clock.glb",
            scaleToUnits = 0.40f,
            hasBakedAnimation = false,
            category = "ar_placement",
            tags = listOf("decor", "wall"),
        ),

        // ── Physics (PhysicsDemo) ──────────────────────────────────────────
        SketchfabSlug(
            uid = "f91f4cf36fec4e5e8fabda6deda315bc",
            displayName = "Decorated Vase",
            author = "apariciosilva3D",
            licenseUrl = "https://creativecommons.org/licenses/by/4.0/",
            fallbackBundledPath = "models/sony_mdr_7506.glb",
            scaleToUnits = 0.30f,
            hasBakedAnimation = false,
            category = "physics",
            tags = listOf("pottery"),
        ),
        SketchfabSlug(
            uid = "5b7aefe2295f4ea5953bccb970ae76c0",
            displayName = "Wine Barrel",
            author = "niver_mk",
            licenseUrl = "https://creativecommons.org/licenses/by/4.0/",
            fallbackBundledPath = "models/xbox_wireless_controller.glb",
            scaleToUnits = 0.50f,
            hasBakedAnimation = false,
            category = "physics",
            tags = listOf("prop"),
        ),
        SketchfabSlug(
            uid = "7bea362f018a4b39a66efdf126992926",
            displayName = "Pottery Vases",
            author = "local.yany",
            licenseUrl = "https://creativecommons.org/licenses/by/4.0/",
            fallbackBundledPath = "models/nintendo_switch_oled.glb",
            scaleToUnits = 0.45f,
            hasBakedAnimation = false,
            category = "physics",
            tags = listOf("pottery"),
        ),
        SketchfabSlug(
            uid = "024a0d26f2ab4be8bacf86127e23e6aa",
            displayName = "Ancient Potteries",
            author = "skodvirr",
            licenseUrl = "https://creativecommons.org/licenses/by/4.0/",
            fallbackBundledPath = "models/apple_watch_series_7.glb",
            scaleToUnits = 0.35f,
            hasBakedAnimation = false,
            category = "physics",
            tags = listOf("pottery"),
        ),

        // ── Materials (MaterialsDemo) ──────────────────────────────────────
        SketchfabSlug(
            uid = "b13a625c2e3b4b6aa26a27711a0cac39",
            displayName = "Iridescent Beetle",
            author = "disc3d",
            licenseUrl = "https://creativecommons.org/licenses/by/4.0/",
            fallbackBundledPath = "models/apple_watch_series_7.glb",
            scaleToUnits = 0.15f,
            hasBakedAnimation = false,
            category = "materials",
            tags = listOf("scan", "iridescence"),
        ),
        SketchfabSlug(
            uid = "72a1583116e049e1adce28b2baf5527c",
            displayName = "Crystal Glass Decanter",
            author = "Antrea",
            licenseUrl = "https://creativecommons.org/licenses/by/4.0/",
            fallbackBundledPath = "models/canon_eos_rp_v2.glb",
            scaleToUnits = 0.35f,
            hasBakedAnimation = false,
            category = "materials",
            tags = listOf("transmission", "glass"),
        ),
        SketchfabSlug(
            uid = "a54b2ac109d146fb80cfc37c9da26cfb",
            displayName = "Cushioned Sofa",
            author = "klava88",
            licenseUrl = "https://creativecommons.org/licenses/by/4.0/",
            fallbackBundledPath = "models/rivet_sloane_sofa.glb",
            scaleToUnits = 0.90f,
            hasBakedAnimation = false,
            category = "materials",
            tags = listOf("sheen", "fabric"),
        ),
    )

    /** Lookup by Sketchfab uid (the primary key). */
    val byUid: Map<String, SketchfabSlug> = all.associateBy { it.uid }

    /** Lookup by category name (`solar`, `gallery`, …). Never `null` —
     *  returns an empty list for an unknown category. */
    val byCategory: Map<String, List<SketchfabSlug>> = all.groupBy { it.category }

    /** Distinct categories present in the registry. */
    val categories: List<String> get() = byCategory.keys.sorted()

    /**
     * Validate the registry — duplicates, missing licenses, malformed uids.
     *
     * Called at process start and by [SampleAssetsTest] so any regression in
     * the curation list fails fast (typically a missing CC-BY tag, a
     * duplicated uid copy-paste, or an empty author string).
     */
    fun requireValid() {
        // Duplicates would silently make `byUid` lose entries — surface them
        // explicitly so the registry's `all` and `byUid` stay 1:1.
        val duplicateUids = all
            .groupBy { it.uid }
            .filterValues { it.size > 1 }
            .keys
        require(duplicateUids.isEmpty()) {
            "Duplicate Sketchfab uids in SampleAssets.all: $duplicateUids"
        }
        // Uid format — Sketchfab uses 32-char hex.
        all.forEach { slug ->
            require(slug.uid.length == 32 && slug.uid.all { it in '0'..'9' || it in 'a'..'f' }) {
                "SketchfabSlug.uid must be a 32-char lowercase-hex Sketchfab id " +
                    "(uid='${slug.uid}', displayName='${slug.displayName}')"
            }
        }
    }
}
