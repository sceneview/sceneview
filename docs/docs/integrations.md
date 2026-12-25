---
description: "Use SceneView with the rest of your Android app stack: Compose Navigation, Material 3, ViewModel, Hilt, ARCore cloud features (Cloud Anchors, Geospatial, Streetscape) and Room."
---

# Integrations

How to use SceneView with the rest of your Android app stack.

---

## Jetpack Compose Navigation

Use SceneView inside navigation destinations. The scene is created when you navigate to it and destroyed when you leave — no manual cleanup.

```kotlin
@Composable
fun AppNavigation() {
    val navController = rememberNavController()

    NavHost(navController, startDestination = "home") {
        composable("home") {
            HomeScreen(onViewProduct = { id ->
                navController.navigate("product/$id")
            })
        }
        composable("product/{id}") { backStackEntry ->
            val productId = backStackEntry.arguments?.getString("id") ?: return@composable
            ProductViewerScreen(productId)
        }
        composable("ar-preview") {
            ARPreviewScreen()
        }
    }
}

@Composable
fun ProductViewerScreen(productId: String) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val model = rememberModelInstance(modelLoader, "models/$productId.glb")

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader
    ) {
        model?.let { ModelNode(modelInstance = it, scaleToUnits = 1.0f) }
    }
}
```

!!! tip "Engine lifecycle"
    With default factories, `rememberEngine()` acquires a process-wide shared Filament engine and keeps it alive across screen transitions (only passing a custom `eglContextCreator` or `engineCreator` creates a separate engine). Use a `CompositionLocal` if you want to share a custom engine or loaders across destinations.

### Shared engine across destinations

```kotlin
// In your Application or top-level composable
val LocalEngine = staticCompositionLocalOf<Engine> { error("No engine") }

@Composable
fun App() {
    val engine = rememberEngine()

    CompositionLocalProvider(LocalEngine provides engine) {
        AppNavigation()
    }
}

// In any destination
@Composable
fun ProductViewer() {
    val engine = LocalEngine.current
    val modelLoader = rememberModelLoader(engine)
    // ...
}
```

---

## Material 3 / Material Design

SceneView renders inside a standard Compose layout. Wrap it with Material 3 components freely.

### 3D viewer in a Material 3 card

```kotlin
@Composable
fun ProductCard(product: Product) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column {
            // 3D viewer as the card hero
            SceneView(
                modifier = Modifier.fillMaxWidth().height(250.dp)
            ) {
                rememberModelInstance(modelLoader, product.modelPath)?.let {
                    ModelNode(modelInstance = it, scaleToUnits = 1.0f)
                }
            }

            // Standard Material 3 content below
            Column(modifier = Modifier.padding(16.dp)) {
                Text(product.name, style = MaterialTheme.typography.headlineSmall)
                Text(product.price, style = MaterialTheme.typography.bodyLarge)
                Button(onClick = { /* add to cart */ }) {
                    Text("Add to Cart")
                }
            }
        }
    }
}
```

### Bottom sheet with AR

Put a Material 3 modal bottom sheet over the AR scene for settings or a model picker:

```kotlin
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ARWithBottomSheet() {
    val sheetState = rememberModalBottomSheetState()
    var showSheet by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        ARSceneView(
            modifier = Modifier.fillMaxSize(),
            planeRenderer = true
        ) {
            // AR content
        }

        // Floating action button
        FloatingActionButton(
            onClick = { showSheet = true },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
        ) {
            Icon(Icons.Default.Settings, "Settings")
        }
    }

    if (showSheet) {
        ModalBottomSheet(onDismissRequest = { showSheet = false }, sheetState = sheetState) {
            // Model picker, settings, etc.
            ModelPickerContent()
        }
    }
}
```

---

## ViewModel integration

Keep scene state in a ViewModel so it survives configuration changes.

```kotlin
class SceneViewModel : ViewModel() {
    var selectedModel by mutableStateOf("helmet")
        private set

    var isAnimating by mutableStateOf(true)
        private set

    var lightIntensity by mutableFloatStateOf(30_000f)
        private set

    fun selectModel(name: String) { selectedModel = name }
    fun toggleAnimation() { isAnimating = !isAnimating }
    fun setLight(intensity: Float) { lightIntensity = intensity }
}

@Composable
fun SceneScreen(viewModel: SceneViewModel = viewModel()) {
    SceneView(
        modifier = Modifier.fillMaxSize(),
        // Only needed before 4.83.1: a new animationName did not wake a scene that sleeps.
        frameRatePolicy = if (viewModel.isAnimating) FrameRatePolicy.Continuous() else FrameRatePolicy.OnDemand(),
    ) {
        val model = rememberModelInstance(modelLoader, "models/${viewModel.selectedModel}.glb")
        model?.let {
            ModelNode(
                modelInstance = it,
                scaleToUnits = 1.0f,
                autoAnimate = false,
                animationName = if (viewModel.isAnimating) "Walk" else null
            )
        }
        LightNode(
            type = LightManager.Type.SUN,
            intensity = viewModel.lightIntensity
        )
    }
}
```

---

## Hilt / dependency injection

Inject model paths, environment configurations, or feature flags.

```kotlin
@HiltViewModel
class ProductViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val productRepository: ProductRepository
) : ViewModel() {
    // The navigation argument of the product screen
    private val productId: String = checkNotNull(savedStateHandle["productId"])
    val product = productRepository.getProduct(productId)
    val modelUrl get() = product.value?.modelUrl
}

@Composable
fun ProductScreen(viewModel: ProductViewModel = hiltViewModel()) {
    val product by viewModel.product.collectAsStateWithLifecycle()

    product?.modelUrl?.let { url ->
        SceneView(modifier = Modifier.fillMaxSize()) {
            rememberModelInstance(modelLoader, url)?.let {
                ModelNode(modelInstance = it, scaleToUnits = 1.0f)
            }
        }
    }
}
```

---

## ARCore Cloud — Cloud Anchors / Geospatial / Streetscape

The `CloudAnchorNode` example below (and any code that enables `Config.CloudAnchorMode.ENABLED`,
`Config.GeospatialMode.ENABLED`, or `Config.StreetscapeGeometryMode.ENABLED`) hits Google's
ARCore Cloud backend. You need:

1. **ARCore API enabled** at <https://console.cloud.google.com/apis/library/arcore.googleapis.com>
2. **Billing on** for the project (Geospatial endpoints are paid; free tier is generous for dev)
3. **A restricted API key** (Android apps → your package + signing SHA-1), or
   [keyless authorization](https://developers.google.com/ar/develop/authorization?platform=android): the only way to keep a Cloud Anchor longer than 24 hours
4. **`ACCESS_FINE_LOCATION` runtime permission** before enabling `Config.GeospatialMode.ENABLED` (via `ARSceneView(geospatialMode = Config.GeospatialMode.ENABLED)` or `Session.configure(config)`)
   (it throws `FineLocationPermissionNotGrantedException` otherwise)

Wire the key into `AndroidManifest.xml`:

```xml
<application>
    <meta-data
        android:name="com.google.android.ar.API_KEY"
        android:value="${arcoreApiKey}" />
</application>
```

Inject from env or `local.properties` at build time (never commit):

```groovy
// app/build.gradle
android.defaultConfig {
    def key = System.getenv("ARCORE_API_KEY") ?: ""
    if (key.isEmpty()) {
        def f = rootProject.file("local.properties")
        if (f.exists()) {
            def p = new Properties(); f.withInputStream { p.load(it) }
            key = p.getProperty("ARCORE_API_KEY", "")
        }
    }
    manifestPlaceholders["arcoreApiKey"] = key
}
```

Step-by-step Cloud Console setup (project, billing, API enable, key restrictions):
[ARCore Cloud setup](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/ARCORE_CLOUD_SETUP.md).

> Plain plane-finding, hit-testing, face mesh, image detection, and AR camera streaming do
> NOT need the API key. Only the three modes above hit the Cloud backend.

---

## Room / local database

Store anchor data for persistent AR experiences.

```kotlin
@Entity
data class SavedAnchor(
    @PrimaryKey val id: String,
    val cloudAnchorId: String,
    val label: String,
    val timestamp: Long
)

@Dao
interface AnchorDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(anchor: SavedAnchor)

    @Query("SELECT * FROM SavedAnchor ORDER BY timestamp DESC")
    fun getAll(): Flow<List<SavedAnchor>>
}

// In your AR composable
var arSession by remember { mutableStateOf<Session?>(null) }

ARSceneView(
    cloudAnchorMode = Config.CloudAnchorMode.ENABLED,
    onSessionCreated = { arSession = it },
    // ...
) {
    val session = arSession
    if (session != null) {
        CloudAnchorNode(
            anchor = localAnchor,
            onHosted = { cloudId, state ->
                if (state == CloudAnchorState.SUCCESS && cloudId != null) {
                    scope.launch {
                        anchorDao.save(SavedAnchor(
                            id = UUID.randomUUID().toString(),
                            cloudAnchorId = cloudId,
                            label = "My anchor",
                            timestamp = System.currentTimeMillis()
                        ))
                    }
                }
            },
            apply = { host(session) }
        ) {
            model?.let { ModelNode(modelInstance = it) }
        }
    }
}
```
