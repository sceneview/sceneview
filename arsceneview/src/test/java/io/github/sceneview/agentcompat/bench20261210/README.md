# Web measurement — 2026-12-10

Source captures: `menage/bench-20261210/{chatgpt,gemini,google}/qNN.md` in the
parent measurement workspace. These are captured answers, not SDK recommendations.
Fixtures preserve the complete SceneView screen declarations, including their original
comments and imports. Only packages, missing imports and the documented composable
wrapper are added. Gradle, manifest, prose, paraphrased usage and non-SceneView
alternatives are outside these compile-only fixtures.

## Retained fixtures

- ChatGPT: Q01, Q02, Q03, Q04, Q05, Q06, Q12, Q18, Q21, Q27, Q28.
- Gemini: Q01, Q05, Q06, Q12, Q18, Q27, Q28.
- Google AI Overview: Q01, Q05, Q06, Q12, Q27, Q28.

ChatGPT Q21, Google Q05 and Google Q06 have uncaptured prose or non-SceneView
alternatives after complete SceneView declarations. No missing Kotlin is reconstructed
in their retained SceneView screens.

## Incompatible answers (no fixture and no new SDK shim)

| Engine | Question | Unresolved or incorrect use | What 4.x offers |
| --- | --- | --- | --- |
| Gemini | Q03 | `AutoPlacementScene { AutoPlacementModel(assetFileLocation = ...) }` lacks `assetReady`; `AutoPlacementModel` has no `assetFileLocation` parameter. The second screen uses nonexistent `onTapAr`. | Load a model instance, pass readiness to `AutoPlacementScene`, then pass placement, state and instance to `AutoPlacementModel`. For manual taps use `rememberOnGestureListener`, retain a frame and perform ARCore hit-testing. |
| Google | Q03 | `onTouchEvent = { hit, _ -> hit?.let { placedItems.add(it.createAnchor()) } }` treats a `MotionEvent` as an ARCore hit and returns `Unit`. | `onTouchEvent` takes `(MotionEvent, collision.HitResult?) -> Boolean`. Use a gesture listener and ARCore frame hit-testing to create an AR anchor. |
| Google | Q19 | `frame` is never declared or populated. | Retain `Frame?` in state, populate it with `onSessionUpdated`, then hit-test it from the gesture listener. This requires new logic, not an import or wrapper. |
| Google | Q21 | `ARSceneView(context).apply { configureSession { ... }; onSessionUpdated = ... }` assumes an imperative Android View. | `ARSceneView` is a composable with named `sessionConfiguration` and `onSessionUpdated` callbacks. Its first argument is a `Modifier`, not a `Context`. |

## Unreconstructible captures (no fixture)

| Engine | Question | Reason |
| --- | --- | --- |
| ChatGPT | Q19 | The primary AR screen resolves, but the Activity excerpt contains `override fun onCreate(...)` with an omitted signature. The whole answer is conservatively excluded rather than inventing the missing Kotlin. |
| Gemini | Q19 | Camera permission handling inside the function is replaced by a parenthetical summary; original statements are unavailable. |
| Gemini | Q21 | Permission handling is summarized, and `geoAnchor`, `statusText` and `anchorRequested` declarations are missing. Reconstructing them would invent code. |
| Google | Q18 | The captured import is `import androidx.compose.animation.core.* (LinearEasing, RepeatMode, animateFloat, infiniteRepeatable, rememberInfiniteTransition, tween)`. It is not valid Kotlin as captured; removing the parenthetical text would alter a supplied line. The rest of the screen appears compatible. |

## Answers without SceneView Kotlin

Excluded for all engines: Q07, Q09, Q17, Q29. Also excluded: Gemini Q02 and
Q04, Google Q02 and Q04. A dependency declaration or mention in prose alone is
not a SceneView Kotlin example. This accounts for all 48 captures: 24 retained,
4 incompatible, 4 unreconstructible and 16 outside scope.

## Verification

Every retained call was inspected against the checked-out Android/core SDK sources,
including `Compat2x.kt`, `ARCompat2x.kt`, `SceneScope`, `NodeScope`, `ARSceneScope`,
remember helpers, model/environment loaders, imperative nodes and ARCore extensions.
`Scene(childNodes = ...)` and `ARScene(childNodes = ...)` resolve to the 2.x shims;
receiver node declarations resolve to the 4.x scope members.

No Gradle, build, emulator or device command was run, as requested. Compilation is
left to CI; source inspection is not a claim that compilation passed.

## ReplaceWith audit

No annotation replacement is safe for these six declarations. Their KDoc now
explains the omission, without changing signatures, deprecation levels or API dumps.

| Declaration | Decision |
| --- | --- |
| `PlaneRenderer.planeTexture` | Keep without `ReplaceWith`: procedural marks have no texture replacement, and the placeholder is still a usable returned value. |
| `PlaneRenderer.viewSize` | Keep without `ReplaceWith`: there is no replacement property; deleting writes can lose right-hand-side effects and deleting reads loses the stored value. |
| `PlaneRenderer.MATERIAL_TEXTURE` | Keep without `ReplaceWith`: no procedural material parameter corresponds to a texture binding. |
| `PlaneRendererBase.Version` | Keep without `ReplaceWith`: deleting the obsolete argument requires editing its enclosing call, not replacing an enum expression/type. |
| `applyScaleGesture` | Keep without `ReplaceWith`: `evaluateScaleEdit` is internal to Android, not a public multiplatform replacement, and has a different result contract. |
| `PhysicsBody.mass` | Keep without `ReplaceWith`: the getter returns the configured legacy mass even though physics ignores it; replacing it with a constant changes observable reads. |
