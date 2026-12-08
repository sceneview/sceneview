# Rapport d'exactitude de la documentation — SceneView 4.79.0

- **Branche :** `gemini/docs-exactitude`
- **Version auditée :** `4.79.0` (`gradle.properties`, Filament `1.77.3`, ARCore `1.57.0`, Kotlin `2.4.21`, AGP `9.5.2`, `compileSdk = 37`, `minSdk = 24`, JVM `21`)
- **Méthode :** audit exhaustif par lecture directe du code source (`sceneview/`, `arsceneview/`, `arsceneview-depth-ml/`, `sceneview-core/`, `sceneview-compose/`, `sceneview-web/`, `gradle/`, `samples/`, `mcp/`, `agents/`), sans build Gradle, complété par les scripts de cohérence Node/Python du dépôt.
- **Périmètre couvert :**
  - `README.md`
  - Toutes les pages actives de `docs/docs/` (62 pages Markdown, dont 19 redirections de compatibilité)
  - KDoc publics des 502 fichiers `.kt` des modules SDK (`sceneview`, `arsceneview`, `arsceneview-depth-ml`, `sceneview-compose`, `sceneview-core`, `sceneview-web`)

---

## 1. Ce qui était faux et ce qui a été corrigé (par commit)

### Commit 1 — `14a227593d1` : Quickstarts & Formats
`docs(quickstart,formats): fix web dispose API, 3MF web support, and AGP version for 4.79`

- **`docs/docs/quickstart-web.md` (lignes 35, 65) :** appelait `viewer.destroy()` dans l'exemple HTML et le tableau API, alors que `SceneViewer` (`sceneview-web/sceneview-web.d.ts:222`, `SceneViewJS.kt:406`) expose **`viewer.dispose()`** (`destroy()` n'existe que sur `NodeHandle`). Corrigé en `viewer.dispose()`.
- **`docs/docs/formats.md` (ligne 21) :** affirmait que `sceneview-web` ne charge pas les fichiers `.3mf`. En 4.79.0 (`sceneview-web/.../SceneView.kt:680`, `Main.kt:41-42`, `sceneview-web.d.ts:298-321`), `loadModel` et `modelViewer` acceptent directement `.3mf` via `ThreeMfLoader` et exportent `sceneview.isThreeMf(bytes)` / `sceneview.threeMfToGlb(bytes)`. Tableau mis à jour (`Android · Web · Apple`).
- **`docs/docs/quickstart.md` (ligne 44) & `tools/docs-version-exceptions.json` :** indiquait AGP `9.5.0` alors que `gradle/libs.versions.toml:3` est sur `agp = "9.5.2"`. Corrigé en `9.5.2` avec mise à jour des exceptions de version.

### Commit 2 — `92febaee757` : Codelabs & Guides avancés (`docs/docs/codelabs/`)
`docs(codelabs): fix non-compiling snippets, defaults, and sample refs for 4.79`

- **`docs/docs/codelabs/guide-lines-text.md` :**
  - **Ne compilait pas :** utilisait `remember(engine) { LineNode(engine = engine, ...) }` + `Node(node = line)` (et idem pour `PathNode`). Or `SceneScope.Node` n'a aucun paramètre `node`, et dans `SceneView { }`, `LineNode`/`PathNode` résolvent vers les composables de `SceneScope` (sans paramètre `engine`). Remplacé par des appels directs aux composables `LineNode(...)` et `PathNode(...)` (+ note sur `TubeNode` pour les traits épais).
  - `TextNode` présenté comme toujours orienté vers la caméra alors que `cameraPositionProvider` est `null` par défaut.
  - Références de démos inexistantes (`line-path`, `text-labels` décrite comme un système solaire) corrigées vers `lines-paths` (`LinesPathsDemo.kt`) et `two-d-in-three-d` (`TwoDInThreeDDemo.kt`) / `samples/recipes/text-labels.md`.
- **`docs/docs/codelabs/guide-physics.md` :**
  - **Ne compilait pas et n'attachait jamais la sphère à la scène :** `remember(engine) { SphereNode(engine, ...) }` était masqué par `SceneScope.SphereNode`, et `PhysicsNode` n'attache pas `node` au graphe de scène. Corrigé avec le composable `SphereNode(..., apply = { sphere = this })` + `sphere?.let { PhysicsNode(node = it, ...) }` et `autoCenterContent = false`.
  - Paramètre `mass` retiré des exemples et documenté comme `@Deprecated` (no-op : l'intégration d'Euler n'applique que la gravité).
  - Démo inexistante `physics-demo` remplacée par `rolling-balls` (`RollingBallsDemo.kt`).
- **`docs/docs/codelabs/guide-reflection-probes.md` :**
  - **Ne compilait pas :** `filamentScene = scene` référençait un `scene` inexistant (`SceneScope` n'expose pas `scene`), et Step 3 référençait une variable `studioEnv` jamais déclarée. Ajout de `val scene = rememberScene(engine)` passé à `SceneView(scene = scene, ...)`, remplacement de `studioEnv` par `environment`, précision `0f (or <= 0f)`, et mise à jour de `reflection-probe` vers `lighting` (`LightingDemo.kt`).
- **`docs/docs/codelabs/codelab-3d-compose.md` :**
  - Rendu vide décrit comme gris foncé alors que la couleur de fond/skybox par défaut est noire (`0, 0, 0`).
  - `rememberEngine()` décrit comme détruit à la sortie de composition alors qu'il partage un moteur unique par processus (`defaultEnginePool`) par défaut.
  - Étape 5 affirmait que le modèle était « pitch black » sans lumière, alors que `SceneView` fournit `mainLightNode`, `fillLightNode` et `neutral_ibl.ktx` par défaut.
  - Caméra par défaut décrite à l'origine regardant vers `-Z`, alors que `DefaultCameraNode` démarre à `(0, 0.4, 2.75)` vers l'origine.
  - `cameraManipulator = rememberCameraManipulator()` présenté comme obligatoire et écrasant `cameraNode` `(z = 2.5f)` vers `(0, 0, 1)` : corrigé avec `orbitHomePosition = Position(z = 2.5f)` et note sur le double-tap zoom par défaut (`isDoubleTapZoomEnabled = true`).
  - Liens/descriptions de fin corrigés (`samples.md` et libellé vers `end-of-life.md`).
- **`docs/docs/codelabs/codelab-ar-compose.md` :**
  - `config.depthMode = AUTOMATIC` seul ne suffit pas pour l'occlusion : ajout de `cameraStream.isDepthOcclusionEnabled = true` (et mention de `sceneUnderstanding = SceneUnderstanding(occlusion = true)`).
  - `isEditable = true` corrigé de « drag-to-rotate » vers « two-finger twist-to-rotate ».
  - `planeRenderer` corrigé (activé par défaut ; dessine des points/repères, pas une grille), `ENVIRONMENTAL_HDR` indiqué comme déjà actif par défaut, branche morte `"Tap to move"` dans `AnimatedVisibility(visible = anchor == null)` retirée, description de `HitResultNode` / `PlacementReticle` et lien `samples.md` corrigés.
- **`docs/docs/codelabs/guide-dynamic-sky.md` :**
  - Commentaire `0..24` en contradiction avec l'animation `6f..18f`, ajout de `mainLightNode = null, fillLightNode = null` (sinon la nuit reste éclairée par les lumières par défaut), bornes soleil (`<= 6` et `>= 18` ont une intensité nulle), `FogNode.height` corrigé pour refléter `View.FogOptions.heightFalloff`, précision sur les imports d'extensions `io.github.sceneview.node.*` et `androidx.compose.ui.graphics.Color`, démo `dynamic-sky` remplacée par `lighting` (`LightingDemo.kt`).
- **`docs/docs/codelabs/index.md` :** description de `codelab-3d-compose.md` corrigée (« rotating glTF model » → « glTF model ... double-tap to scale »).

### Commit 3 — `8010594c6c1` : Guides Plateformes & Fonctionnalités
`docs(guides): fix XR, AR recording, integrations, performance, and testing accuracy for 4.79`

- **`docs/docs/android-xr.md` :** corrigé la portée des tests unitaires (`XrFeatures`, `XrHandSkeleton`, `XrFaceMesh`, et non `XrHandNode`/`XrFaceNode` directement) et mention des deux modes (mains + visage) de la démo `ar-xr`.
- **`docs/docs/android-xr-emulator.md` & `tools/docs-version-exceptions.json` :** corrigé `SceneView SceneView {}` et supprimé la section 10 locale (« Current XR AVD on this machine ») avec son exception associée.
- **`docs/docs/ar-recording.md` :** ajout de l'état `IO_ERROR` dans `ARRecorder.State`, remplacement de `recorder.attach(session)` (`@Deprecated`, ne sonde pas `IO_ERROR`) par `recorder.recordFrame(session)`, correction de la liste d'imports élidés (`delay` inutilisé → layout/Modifier) et lien Rerun corrigé (`integrations.md` → `cheatsheet.md#ar-debug-rerunio`).
- **`docs/docs/integrations.md` :**
  - Corrigé l'affirmation obsolète que `rememberEngine()` crée un nouveau moteur à chaque appel.
  - **Ne compilait pas :** `rememberModelInstance(modelLoader, ...)` appelé hors du bloc `SceneView { }` où `modelLoader` n'est pas dans le scope.
  - **Non réactif :** `ModelNode(autoAnimate = viewModel.isAnimating)` (lu une seule fois à la création) remplacé par `animationName`, et `LightNode(apply = { intensity(viewModel.lightIntensity) })` (exécuté une seule fois) remplacé par `intensity = viewModel.lightIntensity`.
  - Corrigé `Session.configure(GeospatialMode.ENABLED)` et ajouté `cloudAnchorMode = Config.CloudAnchorMode.ENABLED` + `apply = { host(session) }` dans l'exemple `CloudAnchorNode` (sans `host(session)`, `onHosted` ne se déclenche jamais).
- **`docs/docs/performance.md` :**
  - **Ne compilait pas :** `rememberEnvironment(environmentLoader) { createHDREnvironment(...) }` manquait le récepteur `environmentLoader.`.
  - **Ne compilait pas :** `ARSceneView(planeRenderer = planeRenderer)` + `planeRenderer.isVisible = false` alors que le paramètre `planeRenderer` est un `Boolean` (`planeRenderer = !objectPlaced`).
  - Corrigé l'affirmation inversée sur les setters TRS vs `node.transform` (`Node.kt:371-404, 614-633`), l'allocation supposée de `FloatArray(16)` par `Pose.transform` (désormais `ThreadLocal`), l'accès à `View` (`rememberView(engine)` hors `SceneScope`), l'affirmation exagérée sur `Position(...)` déclenchant des mises à jour à chaque frame (et retrait de `Quaternion` des paramètres `SceneScope`), et le partage natif du moteur par `rememberEngine()`.
- **`docs/docs/testing.md` :** `java-version: '17'` corrigé en `'21'` (bytecode JVM 21), nuance sur les tests AR déterministes sur émulateur via `playbackDataset` / `ARReplayProbe`, et note sur l'adoption de thread Filament avec `createComposeRule()`.

### Commit 4 — `112d4010d3a` : Vue d'ensemble, Samples, Modèles & Communauté
`docs(overview,samples): fix gesture defaults, demo counts, model list, and contributing link`

- **`docs/docs/showcase.md` :** corrigé l'affirmation que `ModelNode` supporte pinch, drag-to-rotate et two-finger-rotate « out of the box » (`isEditable` vaut `false` par défaut ; activé, il active pinch + rotation à deux doigts ; `isPositionEditable` reste `false` par défaut et il n'y a pas de drag-to-rotate).
- **`docs/docs/samples.md` & `docs/docs/try.md` :** nombre de démos Android mis à jour de `45` (43 sur téléphone) à **`46` (44 sur téléphone)** (`samples/android-demo/.../fragments/` + `ListedDemos.kt`).
- **`docs/docs/free-3d-models.md` :** tableau des modèles utilisés aligné sur `assets/manifest.json` et les samples réels (suppression de `space_helmet.glb` et `Suzanne` inexistants, renommage `khronos_toy_car.glb`, mise à jour des colonnes `Used in`) et suppression du snippet `iOS (SwiftUI)` qui utilisait une API `ModelNode(url:)` inexistante sur une cible EOL.
- **`docs/docs/community.md` :** lien GitHub 404 `contributing.md` corrigé en `CONTRIBUTING.md`.

### Commit 5 — `e688594ea35` : Référence API (`nodes.md`, `cheatsheet.md`, `architecture.md`, `sceneform-replacement.md`)
`docs(reference): fix API signatures, defaults, and behaviors in nodes, cheatsheet, architecture, and sceneform-replacement`

- **`docs/docs/nodes.md` :**
  - **API inexistante (4 occurrences) :** `createColorInstance(..., unlit = true)` remplacé par `createUnlitColorInstance(...)`.
  - **Priorité inversée :** corrigé `autoAnimate` vs `animationName` (`animationName != null` prend le dessus via `autoAnimate && animationName == null`).
  - Signatures complétées : `LightNode` (`color: Color? = null`), `CylinderNode` (valeurs par défaut de `radius`/`height`), `PlaneNode` (`uvScale`), paramètres `MaterialLoader` (`imageTexture`, `videoTexture`), `spotLightCone(0.1f, 0.5f)` (arguments positionnels Java — corrigé dans le commit 8).
  - Comportements corrigés : position par défaut de `cameraNode` (`(0, 0.4, 2.75)`), éclairage par défaut (`fillLightNode` + IBL neutre), `PathNode` ouvert par défaut (`closed = false`, ne compare pas `first() == last()`), `AugmentedImageNode` (`session.getAllTrackables` au lieu de `frame.getUpdatedTrackables`), `CloudAnchorNode` (`latestFrame` hors `mutableStateOf` + précision sur `HostCloudAnchorFuture`), `StreetscapeGeometryNode` (`Config.GeospatialMode.ENABLED` + `Config.StreetscapeGeometryMode.ENABLED`), et section `Auto-destroy` (pas d'instance matériau par défaut créée pour `materialInstance = null`).
- **`docs/docs/cheatsheet.md` :**
  - **Ne compilait pas :** `rememberEnvironment(environmentLoader) { createHDREnvironment(...) }` corrigé en `environmentLoader.createHDREnvironment(...)`.
  - `AutoPlacementScene` `PlacementSurface.WALL` mis à jour (`HORIZONTAL_AND_VERTICAL` + `DepthMode.AUTOMATIC` + `result.planeOrNull`), suppression de `onTapOnPlane` (iOS uniquement, EOL), `ViewNode` `content` → `viewContent`, `PhysicsNode` précision sur `import io.github.sceneview.node.PhysicsNode` pour `floorProvider`/`gravity`, `SurfaceMirrorer.startMirroring` appelable depuis n'importe quel thread, `SpatialAudioNode(source = …)` obligatoire, retrait de la mention erronée de la démo web utilisant la classe Kotlin/JS et de `sharpness` sur `SceneViewHaptic` web.
- **`docs/docs/architecture.md` :** visibilité `public` de `SceneNodeManager`, phrase tronquée réparée (lignes 100-103), ajout de `frameTimeNanos` dans `FrameRateGate.shouldRender`/`didRender`, retrait de « a recomposition » des triggers Push, description exacte de la fenêtre de settle (500 ms + min 2 frames), callback `loadModelAsync` exécuté sur `Dispatchers.Main` (et non IO), destruction de `Model` par `rememberModelInstance` à la sortie/changement de clé, `onFrame` placé **après** `renderer.beginFrame/render/endFrame`, tableau des modules complété avec `sceneview-core/`, et casse `ArSession` → `ARSession`.
- **`docs/docs/sceneform-replacement.md` :** `TransformableNode` (`isEditable = true` + `isPositionEditable = true`) et `setOnTapArPlaneListener` (remplacé `onTouchEvent` qui reçoit `io.github.sceneview.collision.HitResult` par `onGestureListener = rememberOnGestureListener(onSingleTapConfirmed = ...)` + `frame.hitTest(event)`).

### Commit 6 — `47140f79ef8` : Migration, Upgrade 2.x→4.x, Troubleshooting & FAQ
`docs(migration,troubleshooting,faq): fix broken snippets, cameraExposure scale, SurfaceType casing, and 4.79 behavior`

- **`docs/docs/migration.md` :**
  - **Ne compilait pas :** `ShapeNode(color = Color(0xFF2196F3.toInt()))` corrigé en `colorOf(0xFF2196F3.toInt())`.
  - **Ne compilait pas :** `PhysicsNode(gravity = -9.81f, floorY = 0f) { SphereNode(...) }` corrigé vers `SphereNode(..., apply = { sphere = this })` + `PhysicsNode(node = it, ...)`.
  - Corrigé l'affirmation fausse que `com.google.ar.sceneform.*` existe encore en 4.x.
  - Corrigé le bloc `// Before` qui s'étendait en `4.79.0` (identique à `// After`), le statut obsolète `(Release Candidate)` de `4.0.0`, la référence à `PhysicsNode` utilisant `Node.onFrame`, et `4.0.0` en dur dans la checklist (`{{ sceneview_version }}`).
- **`docs/docs/upgrading-from-2-3.md` & `tools/docs-version-exceptions.json` :**
  - Remplacé `4.67.0` en dur par `{{ sceneview_version }}` (4 occurrences).
  - Corrigé l'affirmation fausse que `Scene` / `ARScene` dépréciés n'acceptent plus `childNodes` (`Compat2x.kt` et `ARCompat2x.kt` les conservent).
  - Aligné la ligne Kotlin (`2.3 or newer (compiled with 2.4.21)`) sur `quickstart.md` et mis à jour la description du cycle de vie de `rememberEngine()`.
- **`docs/docs/troubleshooting.md` :**
  - **Bug critique :** `cameraExposure` était documenté comme un décalage en EV-stops recommandant `0f` et `-1.0f`, qui produisent en réalité une **image totalement noire** (`ARSceneView.kt:771-792`). Corrigé vers l'échelle linéaire positive (`~0.05f–16f`) et `setExposure(aperture, shutterSpeed, iso)` pour les stops.
  - **Casse d'enum fausse :** `SurfaceType.SURFACE` / `SurfaceType.TEXTURE_SURFACE` corrigés en `SurfaceType.Surface` / `SurfaceType.TextureSurface`.
  - Corrigé `ModelInstance.destroy()` (inexistant → `modelLoader.destroyModel(instance.model)`), `LightNode(...) { intensity(...) }` (erreur de compilation, pas compilation silencieuse), éclairage/environnement par défaut de `SceneView`, permission caméra gérée par défaut par `ARSceneView` dans une `ComponentActivity`, nom déprécié `Scene` → `SceneView`, cache de `rememberModelInstance`, et moteur partagé par `rememberEngine()`.
- **`docs/docs/faq.md` :** réponse sur le partage de l'`Engine` mise à jour pour refléter le pool partagé par défaut de `rememberEngine()`.

### Commit 7 — `de7a9cfcedd` : Recettes (`docs/docs/recipes.md`, `docs/docs/recipes/measure-ar-funnel.md`)
`docs(recipes): fix ModelNode/camera/AR snippets and tracking funnel detection for 4.79`

- **`docs/docs/recipes.md` :**
  - **Ne compilait pas (3 occurrences) :** `isTouchable = true` retiré des appels `ModelNode(...)` (paramètre inexistant sur `SceneScope.ModelNode` ; `Node.isTouchable` vaut déjà `true`).
  - **Bug runtime :** `SpinningModelScreen` ajoutait la rotation dans `onFrame` sans `cameraManipulator = null` (écrasé à chaque frame). Corrigé avec `cameraManipulator = null`, `onAnimationFrame` et mention de l'import `Transition.animateRotation`.
  - **Bug runtime :** `cameraNode.transform(..., smooth = true)` ne s'animait jamais sans `cameraManipulator = null` + `onAnimationFrame = { cameraNode.onFrame(it) }`.
  - **Bug runtime :** `MultiPlaceScreen` (et `ImageTrackingScreen`) partageait un unique `ModelInstance` entre plusieurs `ModelNode`s (vol de nœud) et stockait `Frame` dans `mutableStateOf`. Corrigé avec `key(...)` + `rememberModelInstance` par nœud et tableau non-Compose pour `latestFrame`.
  - **Bug runtime :** `FaceFilterScreen` omettait `sessionCameraConfig = ::frontCameraConfig` (sans cela, la session reste sur la caméra arrière et aucun visage n'est détecté).
  - **Bug géométrique :** `PlaneNode(size = Size(5f, 5f))` créait un mur vertical XY au lieu d'un sol horizontal (`Size(x = 5f, z = 5f)`).
  - Corrigé aussi `animationLoop` (actif uniquement avec `animationName`), « Limit zoom range » (vrai `creator = { CameraGestureDetector.DefaultCameraManipulator(..., pinchZoomSpeed = 0.5f) }`), « Drag to move a node » (`isPositionEditable = true` sous un parent avec collision), `createColorInstance()` (PBR lit vs `createUnlitColorInstance()`), et `Scene` → `SceneView` (+ note `SurfaceType.TextureSurface` dans `LazyColumn`).
- **`docs/docs/recipes/measure-ar-funnel.md` :**
  - **Bug runtime :** `onTrackingFailureChanged` s'initialise à `null` (`ARSceneView.kt:1071`) et ne se déclenche qu'en cas de changement, donc un démarrage propre ne déclenchait jamais `ar_tracking_ready`. Corrigé pour journaliser `ar_tracking_ready` dans `onSessionUpdated` dès `frame.camera.trackingState == TrackingState.TRACKING`, et `ar_tracking_lost` / `ar_tracking_recovered` dans `onTrackingFailureChanged`.

### Commit 8 — `ea52fc376d0` : KDoc publics (`sceneview`, `arsceneview`, `sceneview-core`, `sceneview-web`)
`docs(kdoc): fix public KDoc snippets, references, and detached ARSceneView KDoc for 4.79`

*(Vérifié : zéro modification de code exécutable Kotlin — uniquement des commentaires KDoc, plus `spotLightCone(0.1f, 0.5f)` dans `docs/docs/nodes.md`.)*

- **`arsceneview/.../ARSceneView.kt` :** rattachement du bloc KDoc complet de `ARSceneView` (auparavant orphelin au-dessus de `internal val PLAYBACK_DATASET_URI_ALLOWED_SCHEMES`), ajout de la garde `?.let` sur `rememberModelInstance`, lien `[SceneView]` → `[Scene]`, ajout des 8 `@param` manquants (`sceneUnderstanding`, `renderQuality`, `onPlaybackFailed`, `onConfigDowngraded`, `cameraPermissionOverlay`, `arCoreAvailabilityOverlay`, `onARCoreAvailability`, `onCameraPermissionStateChanged`), correction `[EnvironmentLoader]` → `[engine]` sur `environment`, et `[ARScene]` → `[ARSceneView]` sur `rememberAREnvironment`.
- **`arsceneview/.../ARSceneScope.kt` :** 4 appels non compilables `ModelNode(modelInstance = rememberModelInstance(...))` corrigés avec `?.let`, qualification `io.github.sceneview.node.PhysicsNode` pour `floorProvider`, et `[ARScene]` → `[ARSceneView]`.
- **`arsceneview/.../PlacementScene.kt` & `WallPlacement.kt` :** corrigé la trailing lambda (qui se liait à `content: (PlacementController)` au lieu de `onPlaced: (Anchor)`) + `?.let` sur `rememberModelInstance`.
- **`arsceneview/.../arcore/Plane.kt` :** `?.let` sur `rememberModelInstance`.
- **`arsceneview/.../arcore/RuntimeAugmentedImageDatabase.kt` :** `runtimeDb.applyTo(config, session)` (2 paramètres requis) et label explicite `onFrame@` pour `return@onFrame`.
- **`arsceneview/.../node/ARFogNode.kt` :** retrait de la mention erronée de `start`/`end` sur `FogNode` et remontée de `val cameraStream` avant `ARSceneView(...)`.
- **`arsceneview/.../physics/DepthCollider.kt` :** qualification `io.github.sceneview.node.PhysicsNode` pour `floorProvider`.
- **`arsceneview/.../collaborative/CollaborativeSession.kt` & `rerun/RerunBridge.kt` :** suppression des appels inexistants `arSceneView.onSessionUpdated = ...` et `arSession.onFrame { ... }`.
- **`arsceneview/.../ARFactories.kt` & `ARPermissionHandler.kt` :** `ARScene` → `ARSceneView`.
- **`sceneview/.../SceneView.kt`, `SceneScope.kt`, `node/PhysicsNode.kt`, `node/ModelNode.kt`, `node/FogNode.kt`, `loaders/MaterialLoader.kt` :** `ARScene` → `ARSceneView`, `spotLightCone(0.1f, 0.5f)` (arguments positionnels Java), exemples `PhysicsNode` compilables (`SphereNode(..., apply = { ... })` + qualification `io.github.sceneview.node.PhysicsNode` pour `floorProvider`), `[MaterialLoader]` → `[ModelLoader]` dans `ModelNode.kt`, `FogNode.height` aligné sur `heightFalloff`, `Scene`/`ARScene` → `SceneView`/`ARSceneView`.
- **`sceneview-core/.../physics/DoublePendulum.kt` :** exemple KDoc aligné sur `DoublePendulumState` + `DoublePendulum.step(state, deltaSeconds)` (`DoublePendulum` est un `object`).
- **`sceneview-web/.../xr/XRHandNode.kt`, `XRImageTrackingNode.kt`, `SceneView.kt` :** qualification `XRHandNode.Handedness`/`XRHandNode.Joint`, remplacement de `ImageBitmap.fromUrl(...)` inexistant, suppression du KDoc orphelin `addLight` collé sur `addNode`.

---

## 2. Pages et modules vérifiés exacts (aucune correction nécessaire)

- `README.md`
- `docs/docs/index.md`, `docs/docs/3d-ar-library.md`, `docs/docs/platforms.md`, `docs/docs/quickstart-tv.md`, `docs/docs/compose-multiplatform.md`
- `docs/docs/comparison.md`, `docs/docs/use-cases.md`, `docs/docs/end-of-life.md`
- `docs/docs/recipes/android-mobile-jetpack-xr-bridge.md`, `docs/docs/recipes/blender-pipeline.md`
- KDoc publics de `arsceneview-depth-ml/` (2 fichiers) et `sceneview-compose/` (7 fichiers)

---

## 3. Ce qui n'a pas pu être tranché

1. **Bug SDK potentiel vs doc — `LightNode.color` (`docs/docs/migration.md:239` vs `sceneview/.../node/LightNode.kt:93-97`) :**
   `migration.md:239` indique que modifier `lightNode.color` demande automatiquement une frame sous `FrameRatePolicy.OnDemand`. Or `LightNode.color`'s setter surcharge `LightComponent.color` (`LightComponent.kt:115-122`) et appelle `lightManager.setColor(...)` **sans appeler `onComponentChanged()`**. N'ayant pas à modifier le comportement runtime sans build/test Gradle, le sujet est laissé ouvert : il vaut probablement mieux corriger `LightNode.kt:95-97` plutôt que d'affaiblir la doc.
2. **`viewNodeWindowManager` sur `ARSceneView` (`docs/docs/nodes.md:120, 520` vs `ARSceneView.kt:814`) :**
   `ARSceneView` déclare le paramètre `viewNodeWindowManager: WindowManager? = null`, mais contrairement à `SceneView.kt:862-891`, les références trouvées dans `ARSceneView.kt` ne semblent pas piloter `resume`/`pause` directement (la gestion du cycle de vie repose alors sur le `LaunchedEffect` interne de `rememberViewNodeManager()`). À vérifier en conditions réelles pour savoir si oublier de le passer à `ARSceneView` produit encore un rectangle noir.
3. **Compilation des artefacts externes Jetpack XR (`docs/docs/android-xr.md`, `docs/docs/android-xr-emulator.md`, `docs/docs/recipes/android-mobile-jetpack-xr-bridge.md`) :**
   Les artefacts `androidx.xr.scenecore:scenecore:1.0.0-beta02`, `androidx.xr.compose:compose:1.0.0-beta01` et `androidx.xr.runtime:runtime:1.0.0-beta02` ne figurent pas dans `gradle/libs.versions.toml` ni en local ; les symboles Jetpack XR purs (`Subspace`, `SpatialPanel`, `Orbiter`, `LocalSpatialCapabilities`, `SceneCoreEntity`, `GltfModelEntity`, `hand.state.collectAsState()`) n'ont pas pu être vérifiés contre le bytecode externe. Tous les symboles SceneView de ces pages ont bien été vérifiés.
4. **Plugin Claude Code et déclaration MCP (`docs/docs/ai-agents.md:23, 128-129` vs `.claude-plugin/plugin.json:33`) :**
   `ai-agents.md`, `README.md:180` et `agents/REGISTRY.md:69-72` indiquent que le plugin marketplace `sceneview/claude-marketplace` ne fournit que les skills (MCP configuré à part via `claude mcp add`), mais `.claude-plugin/plugin.json:33` dans ce dépôt déclare `"mcpServers": "./.codex-plugin/mcp.json"`. Le dépôt externe `sceneview/claude-marketplace` n'étant pas présent localement, impossible de trancher lequel fait foi aujourd'hui.
5. **Test instrumenté `SceneView` dans `createComposeRule()` (`docs/docs/testing.md:99-127`) :**
   Plusieurs commentaires du dépôt (`DemoInteractionTest.kt:39-42`, `RenderQualityComposeTest.kt:65-73`, `SceneScope.kt:2418-2420`) avertissent que monter `SceneView` sous `createComposeRule()` peut déclencher l'assertion de thread adoption de Filament (`This thread has not been adopted`). Sans exécution sur appareil (et avec l'évolution vers `junit4.v2.createComposeRule`), nous avons ajouté une note explicite dans `testing.md` sans supprimer l'exemple.
6. **`ReticleScreen` dans `docs/docs/recipes.md:883-898` :**
   `LocalView.current.width / 2f` et `height / 2f` compilent, mais peuvent valoir `0f` avant le premier layout et ne déclenchent pas de recomposition en cas de redimensionnement. Laissé tel quel (non bloquant à la compilation) mais à garder en tête si la recette est modernisée avec `onSizeChanged`.
7. **Absence de build Gradle / MkDocs / Dokka :**
   Conformément à la consigne (Mac saturé), `:snippets-check`, les tâches Dokka et `mkdocs build --strict` n'ont pas été lancés.

---

## 4. Vérifications exécutées

| Commande | Résultat |
|---|---|
| `node tools/check-docs-coherence.mjs` | `Docs coherence OK (62 Markdown pages; 243 documented historical/external version occurrences).` |
| `node tools/test-docs-coherence.cjs` | `29/29 pass` (`fail 0`) |
| `python3 tools/test-readme-dependencies.py` | `Ran 1 test ... OK` |
| `node tools/extract-doc-snippets.js --list` | `214 compile`, `19 notest`, `33 ellipsis`, `10 nonkotlin`, `15 otherplatform` |
| Vérification Python sur les 22 fichiers `.kt` modifiés | 100 % des modifications sont strictement à l'intérieur de commentaires KDoc (code exécutable identique octet pour octet) |
