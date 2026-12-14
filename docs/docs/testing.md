---
description: "Test SceneView apps: JUnit tests for scene logic, Compose UI tests, screenshot tests, instrumented tests, a CI pipeline and AR replay from a recorded session."
---

# Testing SceneView Apps

Strategies for testing 3D and AR features in your Android app.

---

## Unit testing node logic

Business logic that drives your scene — model selection, animation state, anchor management — can be tested with standard JUnit tests. Keep scene logic in ViewModels or plain Kotlin classes.

```kotlin
// ViewModel
class SceneViewModel : ViewModel() {
    var selectedModel by mutableStateOf("helmet")
        private set

    var currentAnimation by mutableStateOf("Idle")
        private set

    fun selectModel(name: String) { selectedModel = name }
    fun startWalking() { currentAnimation = "Walk" }
    fun stopWalking() { currentAnimation = "Idle" }
}

// Test
@Test
fun `selecting a model updates state`() {
    val vm = SceneViewModel()
    vm.selectModel("sword")
    assertEquals("sword", vm.selectedModel)
}
```

!!! tip "Keep Filament out of unit tests"
    Filament requires native libraries and a GPU context. Don't instantiate `Engine`, `ModelLoader`, or any Filament objects in unit tests. Test the state logic, not the rendering.

---

## Compose UI testing

Test the Compose UI around your scene — buttons, sliders, model pickers — with
`composeTestRule`, on the JVM with Robolectric or on a device. Leave `SceneView` out of the
composable under test: the picker below changes the ViewModel, and the scene reads it.
Import `createComposeRule` from `androidx.compose.ui.test.junit4.v2` (the `junit4` one is
deprecated in current Compose).

```kotlin
@Composable
fun ModelPickerUI(viewModel: SceneViewModel) {
    Row {
        Button(onClick = { viewModel.selectModel("helmet") }) { Text("Helmet") }
        Button(onClick = { viewModel.selectModel("sword") }) { Text("Sword") }
    }
}

@get:Rule
val composeTestRule = createComposeRule()

@Test
fun modelPickerUpdatesSelection() {
    val vm = SceneViewModel()
    composeTestRule.setContent {
        ModelPickerUI(viewModel = vm)
    }

    composeTestRule.onNodeWithText("Sword").performClick()
    assertEquals("sword", vm.selectedModel)
}
```

---

## Screenshot testing

For visual regression testing, use [Paparazzi](https://github.com/cashapp/paparazzi) or [Roborazzi](https://github.com/takahirom/roborazzi). These render Compose UI without a device but **cannot render Filament 3D content** (Paparazzi renders through layoutlib and Roborazzi through Robolectric; neither has a GPU).

**What you can screenshot-test:**

- Compose UI overlays (buttons, HUD, model pickers)
- Loading states (skeleton/placeholder before model loads)
- Error states

**What you cannot screenshot-test:**

- The 3D scene itself
- AR camera feed
- Filament rendering output

For 3D visual testing, use on-device screenshot tests with [Shot](https://github.com/pedrovgs/Shot) or manual QA.

---

## Instrumented testing

The scene itself renders only where there is a GPU: a device, or an emulator with GPU
acceleration. This test runs there (`androidTest`); it puts the picker and the scene on
screen, checks that the scene is shown, then switches the model through the picker.

```kotlin
@get:Rule
val composeTestRule = createComposeRule()

@Test
fun sceneShowsAndPickerSwitchesModel() {
    val vm = SceneViewModel()
    composeTestRule.setContent {
        val engine = rememberEngine()
        val modelLoader = rememberModelLoader(engine)
        Column {
            ModelPickerUI(viewModel = vm)
            SceneView(
                modifier = Modifier.fillMaxWidth().height(300.dp).testTag("scene"),
                engine = engine,
                modelLoader = modelLoader
            ) {
                rememberModelInstance(modelLoader, "models/${vm.selectedModel}.glb")
                    ?.let { ModelNode(modelInstance = it, scaleToUnits = 1.0f) }
            }
        }
    }

    composeTestRule.onNodeWithTag("scene").assertIsDisplayed()
    composeTestRule.onNodeWithText("Sword").performClick()
    composeTestRule.waitForIdle()
    assertEquals("sword", vm.selectedModel)
}
```

!!! note "Filament thread adoption under `createComposeRule()`"
    Filament checks that JNI calls run on a thread adopted by the engine. In instrumented tests,
    driving `SceneView` directly inside `createComposeRule().setContent { }` can trip Filament's
    thread-adoption check depending on the test dispatcher; if you hit `This thread has not been adopted`,
    launch a real host `Activity` with `ActivityScenario` / `UiAutomator` instead.

!!! warning "Live-camera AR tests require a physical device"
    Live-camera AR features need a real camera and ARCore. Run live AR instrumented tests on physical
    devices. For repeatable emulator/CI tests, replay a recorded MP4 with
    `ARSceneView(playbackDataset = ...)` or `ARReplayProbe` (see [AR Recording & Playback](ar-recording.md))
    and assert with tolerances: ARCore runs tracking again on playback, so plane counts and poses can
    vary slightly between runs.

---

## CI pipeline

### What to run in CI

| Check | CI-safe? | Tool |
|---|---|---|
| Unit tests (state logic) | Yes | JUnit |
| Compose UI tests (without the scene) | Yes, with Robolectric | `composeTestRule` |
| Lint / ktlint | Yes | `./gradlew lint` |
| Build verification | Yes | `./gradlew assembleDebug` |
| Screenshot tests (UI only) | Yes | Paparazzi/Roborazzi |
| Scene tests (instrumented) | No (needs a GPU) | Device or GPU emulator |
| Live AR tests | No (needs camera) | Physical device (or emulator with `playbackDataset` / `ARReplayProbe`) |

### Sample CI config

```yaml
# .github/workflows/test.yml
jobs:
  test:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v7
      - uses: actions/setup-java@v6
        with:
          java-version: '21'
          distribution: 'temurin'
      - run: ./gradlew test              # Unit tests
      - run: ./gradlew lintDebug         # Lint
      - run: ./gradlew assembleDebug     # Build verification
```

---

## Testing patterns

### Test animation state transitions

```kotlin
@Test
fun `animation toggles between walk and idle`() {
    val vm = SceneViewModel()

    assertEquals("Idle", vm.currentAnimation)

    vm.startWalking()
    assertEquals("Walk", vm.currentAnimation)

    vm.stopWalking()
    assertEquals("Idle", vm.currentAnimation)
}
```

### Test AR anchor lifecycle

Keep the anchor in a ViewModel, and fake the ARCore `Anchor` with
[MockK](https://mockk.io) (`testImplementation("io.mockk:mockk:…")`):

```kotlin
class ARViewModel : ViewModel() {
    var currentAnchor by mutableStateOf<Anchor?>(null)
        private set

    val hasPlacedModel: Boolean get() = currentAnchor != null

    fun placeAnchor(anchor: Anchor) { currentAnchor = anchor }
    fun clearAnchor() { currentAnchor?.detach(); currentAnchor = null }
}

@Test
fun `clearing anchor removes placed model`() {
    val vm = ARViewModel()
    val anchor = mockk<Anchor>(relaxed = true)

    vm.placeAnchor(anchor)
    assertTrue(vm.hasPlacedModel)

    vm.clearAnchor()
    assertFalse(vm.hasPlacedModel)
    assertNull(vm.currentAnchor)
    verify { anchor.detach() }
}
```
