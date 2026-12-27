---
# Generated from samples/recipes/product-page.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/product-page.md
title: "Product Page (3D Hero + View in Your Space AR)"
description: "Build a product page with a 3D hero that rotates as the page scrolls and a View in your space AR button."
---

# Product Page (3D Hero + View in Your Space AR)

<div class="sv-recipe-lead" markdown="1">
<div class="sv-recipe-lead__meta" markdown="1">
Build a product page with a 3D hero that rotates as the page scrolls and a View in your space AR button.

Add `implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Product page](https://sceneview.dev/open/?demo=product-page) in the Android demo app.

!!! example "Prompt for a coding agent"
    Build an e-commerce product page in Jetpack Compose with a 3D GLB hero that orbits as the user scrolls, product details below it, and a View in your space button that switches to AR placement.
</div>
<figure class="sv-recipe-lead__media">
    <img class="sv-theme-light" src="/docs/assets/images/recipes/product-page-light.webp" width="420" height="933" decoding="async" alt="Android Product page demo showing Materials Variants Shoe with color swatches and dimensions toggle">
    <img class="sv-theme-dark" src="/docs/assets/images/recipes/product-page-dark.webp" width="420" height="933" loading="lazy" decoding="async" alt="Android Product page demo showing Materials Variants Shoe with color swatches and dimensions toggle">
<figcaption class="sv-shot-cap">E-commerce product detail layout pairing an interactive 360° viewer with glTF variant chips and real dimensions.</figcaption>
</figure>
</div>

## Android (Kotlin + Jetpack Compose)

Sheen Chair by Wayfair, LLC (Eric Chadwick), CC0 1.0, is loaded from the SceneView model library.

```kotlin
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.sceneview.CinematicCameraProfile
import io.github.sceneview.CinematicHero
import io.github.sceneview.ar.AutoPlacementModel
import io.github.sceneview.ar.AutoPlacementScene
import io.github.sceneview.ar.PlacementSize
import io.github.sceneview.ar.rememberAutoPlacementState
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun ProductPage() {
    var showAr by rememberSaveable { mutableStateOf(false) }
    if (showAr) {
        val engine = rememberEngine()
        val modelLoader = rememberModelLoader(engine)
        val model = rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/SheenChair.glb")
        val state = rememberAutoPlacementState()
        Box(Modifier.fillMaxSize()) {
            AutoPlacementScene(model != null, Modifier.fillMaxSize(), state, engine = engine, modelLoader = modelLoader) { placement ->
                model?.let { AutoPlacementModel(placement, state, it, size = PlacementSize.RealWorld) }
            }
            Button(onClick = { showAr = false }, modifier = Modifier.align(Alignment.TopStart).padding(16.dp)) {
                Text("Back")
            }
        }
        return
    }

    val listState = rememberLazyListState()
    val heroHeight = 360.dp
    Box(Modifier.fillMaxSize()) {
        CinematicHero(listState = listState, height = heroHeight, profile = CinematicCameraProfile.HeroProduct) {
            // Inside the hero, `modelLoader` is the scene's own (SceneScope), bound to its engine.
            rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/SheenChair.glb")?.let { instance ->
                ModelNode(modelInstance = instance, scaleToUnits = 1f, autoAnimate = false)
            }
        }
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            // Keep the first item as a transparent spacer matching heroHeight so scrolling drives the 3D hero.
            item { Spacer(Modifier.fillMaxWidth().height(heroHeight)) }
            item {
                // At least one screen tall, so the page always scrolls and the hero always orbits.
                Column(Modifier.fillParentMaxHeight().fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(20.dp)) {
                    Text("Lounge Chair", style = MaterialTheme.typography.headlineMedium)
                    Text("Scroll to inspect in 3D, or place it at real size in your room.", Modifier.padding(vertical = 8.dp))
                    Button(onClick = { showAr = true }, modifier = Modifier.fillMaxWidth()) { Text("View in your space") }
                }
            }
        }
    }
}
```

## Key Points

- `CinematicHero` sits behind the `LazyColumn` and reads `listState` at draw time so scrolling orbits, lifts, and pushes into the 3D product with zero recomposition per scroll pixel
- The first item of the `LazyColumn` must be a transparent `Spacer` matching `heroHeight` so touch gestures over the hero scroll the page cleanly
- `CinematicCameraProfile.HeroProduct` gives a brisk turntable orbit and long-lens product framing; reduced-motion users automatically get scroll-only orbit
- Tapping **View in your space** swaps to `AutoPlacementScene` + `AutoPlacementModel(..., size = PlacementSize.RealWorld)`, which handles camera permission, coaching, surface detection, ground shadows, and real-size manipulation
- Reference demo: [`ProductPageDemo.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/ProductPageDemo.kt) (demo id `product-page`), which also adds glTF material variant chips (`modelInstance.materialVariantNames` / `applyMaterialVariant`) and toggleable `DimensionMarks`

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/product-page.md)
