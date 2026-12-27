---
title: Measure your AR funnel
description: Instrument the AR drop-off — session created, tracking ready, first placement, tracking lost, session failure — from your own app, using SceneView's public ARSceneView callbacks. SceneView itself ships no telemetry.
---

# Measure your AR funnel

**Intent:** "Half my users never place a model. Where do they drop off?"

!!! info "SceneView ships no telemetry"
    The SDK sends nothing anywhere. There is no analytics dependency, no opt-out flag, no
    endpoint. Every number below is produced **by your app, in your analytics account**,
    from callbacks that are already part of the public `ARSceneView` API. If you want no
    measurement at all, pass none of these lambdas and nothing happens.

## The five steps worth counting

![Three events in order, ar_session_created, ar_tracking_ready and ar_first_placement, and two that can come at any moment, ar_tracking_lost and ar_session_failed](../assets/images/recipes/diagram-measure-ar-funnel-light.svg){ .sv-theme-light width=460 height=438 loading=lazy }![Three events in order, ar_session_created, ar_tracking_ready and ar_first_placement, and two that can come at any moment, ar_tracking_lost and ar_session_failed](../assets/images/recipes/diagram-measure-ar-funnel-dark.svg){ .sv-theme-dark width=460 height=438 loading=lazy }
{ .sv-diagram }

<div class="funnel-steps" markdown="1">

| Step | Signal | What it tells you |
|---|---|---|
| `ar_session_created` | `onSessionCreated` | ARCore is installed and permission was granted. |
| `ar_tracking_ready` | first `onSessionUpdated` with `frame.camera.trackingState == TrackingState.TRACKING` | The camera found enough of the world to anchor to. |
| `ar_first_placement` | your own tap handler creates the first `Anchor` | The user understood the interaction. |
| `ar_tracking_lost` | `onTrackingFailureChanged` fires non-`null` | Lighting, motion or a featureless surface. |
| `ar_session_failed` | `onSessionFailure` | A typed, actionable reason — not a stack trace. |

</div>

## A sink you own

Keep the analytics vendor out of your AR code. One interface, one implementation per
build flavor, and your screen stays testable:

```kotlin
interface ArFunnel {
    fun log(event: String, params: Map<String, String> = emptyMap())
}
```

A Firebase Analytics implementation is one line of body — any sink works (Amplitude,
PostHog, your own backend, or `Log.d` in debug builds):

<!-- notest Firebase Analytics is an app dependency outside the SDK snippet classpath -->
```kotlin
class FirebaseArFunnel(private val analytics: FirebaseAnalytics) : ArFunnel {
    override fun log(event: String, params: Map<String, String>) =
        analytics.logEvent(event) { params.forEach { (k, v) -> param(k, v) } }
}
```

## Wiring it to `ARSceneView`

Detect `ar_tracking_ready` once from `onSessionUpdated` when `frame.camera.trackingState`
first becomes `TrackingState.TRACKING`. `onTrackingFailureChanged` handles stalls and
recoveries: SceneView calls it **only when the failure reason changes** (every non-`null`
is a stall with a named cause, and a subsequent `null` is a recovery — it does not fire on
a clean start that never had a failure).

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.google.ar.core.Anchor
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.arcore.createAnchorOrNull
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberOnGestureListener

@Composable
fun ArScreen(funnel: ArFunnel) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val modelInstance = rememberModelInstance(modelLoader, "models/toy_car.glb")

    var anchor by remember { mutableStateOf<Anchor?>(null) }
    val latestFrame = remember { arrayOfNulls<Frame>(1) } // written every frame: not Compose state
    var everTracked by remember { mutableStateOf(false) }

    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        planeRenderer = true,
        onSessionCreated = { funnel.log("ar_session_created") },
        onSessionUpdated = { _, frame ->
            latestFrame[0] = frame
            if (!everTracked && frame.camera.trackingState == TrackingState.TRACKING) {
                everTracked = true
                funnel.log("ar_tracking_ready")
            }
        },
        onTrackingFailureChanged = { reason ->
            if (reason == null) {
                if (everTracked) funnel.log("ar_tracking_recovered")
            } else {
                funnel.log("ar_tracking_lost", mapOf("reason" to reason.name))
            }
        },
        onGestureListener = rememberOnGestureListener(
            onSingleTapConfirmed = { event, node ->
                // Your own tap handler — SceneView never places anything for you, so this
                // is the only place that knows a placement happened. A confirmed tap on
                // empty space, not a raw ACTION_UP that also ends every drag and pinch.
                if (node == null && anchor == null) {
                    latestFrame[0]?.hitTest(event)
                        ?.firstOrNull { (it.trackable as? Plane)?.isPoseInPolygon(it.hitPose) == true }
                        ?.createAnchorOrNull()
                        ?.let {
                            anchor = it
                            funnel.log("ar_first_placement")
                        }
                }
            }
        ),
        onSessionFailure = { failure ->
            // Typed, so the label is stable across ARCore versions and you can route
            // "install ARCore" separately from "device not supported".
            funnel.log(
                "ar_session_failed",
                mapOf("reason" to failure::class.simpleName.orEmpty())
            )
        }
    ) {
        anchor?.let { placed ->
            AnchorNode(anchor = placed) {
                modelInstance?.let { ModelNode(modelInstance = it, scaleToUnits = 0.3f) }
            }
        }
    }
}
```

## Reading the result

- `ar_session_created` → `ar_tracking_ready` measures **the device and the room**. A wide
  gap means users point at plain floors — add a scan hint.
- `ar_tracking_ready` → `ar_first_placement` measures **your UI**. This is the step an
  onboarding overlay actually moves.
- `ar_session_failed` split by `reason` tells you how much of the loss is not yours to
  fix: `ArCoreNotInstalled` and `DeviceNotCompatible` need a fallback 3D `SceneView`, not
  a better AR tutorial. The full taxonomy is in
  [`ARSessionFailure`](https://github.com/sceneview/sceneview/blob/main/arsceneview/src/main/java/io/github/sceneview/ar/ARSessionFailure.kt).

Log no camera frames, depth data or `Pose` values: the funnel needs counts, not geometry.
