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

<div class="sv-diagram-box">
<svg class="sv-diagram" viewBox="0 0 720 240" role="img" aria-label="Five AR funnel events wired from public ARSceneView callbacks with zero SDK telemetry" xmlns="http://www.w3.org/2000/svg"><rect x="16" y="38" width="122" height="164" rx="10" fill="var(--surface)" stroke="var(--hairline)" stroke-width="1.2"/><text x="77" y="64" text-anchor="middle" fill="var(--brand-sceneview-text)" font-size="10.5" font-weight="700" letter-spacing="0.06em">STEP 1</text><text x="77" y="94" text-anchor="middle" fill="var(--text)" font-size="13" font-weight="600">Session created</text><rect x="34" y="114" width="86" height="8" rx="4" fill="var(--brand-sceneview-text)"/><text x="77" y="146" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">onSessionCreated</text><text x="77" y="180" text-anchor="middle" fill="var(--text-dim)" font-size="11.5">ARCore + camera ok</text><line x1="138" y1="120" x2="156" y2="120" stroke="var(--brand-sceneview-text)" stroke-width="1.6"/><polygon points="156,120 149.8,123.2 149.8,116.8" fill="var(--brand-sceneview-text)"/><rect x="160" y="38" width="122" height="164" rx="10" fill="var(--surface)" stroke="var(--hairline)" stroke-width="1.2"/><text x="221" y="64" text-anchor="middle" fill="var(--brand-sceneview-text)" font-size="10.5" font-weight="700" letter-spacing="0.06em">STEP 2</text><text x="221" y="94" text-anchor="middle" fill="var(--text)" font-size="13" font-weight="600">Tracking ready</text><rect x="178" y="114" width="66" height="8" rx="4" fill="var(--brand-sceneview-text)"/><text x="221" y="146" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">TRACKING frame</text><text x="221" y="180" text-anchor="middle" fill="var(--text-dim)" font-size="11.5">World mapped</text><line x1="282" y1="120" x2="300" y2="120" stroke="var(--brand-sceneview-text)" stroke-width="1.6"/><polygon points="300,120 293.8,123.2 293.8,116.8" fill="var(--brand-sceneview-text)"/><rect x="304" y="38" width="122" height="164" rx="10" fill="var(--surface-raised)" stroke="var(--brand-sceneview-text)" stroke-width="1.4"/><text x="365" y="64" text-anchor="middle" fill="var(--brand-sceneview-text)" font-size="10.5" font-weight="700" letter-spacing="0.06em">STEP 3</text><text x="365" y="94" text-anchor="middle" fill="var(--text)" font-size="13" font-weight="600">First placement</text><rect x="322" y="114" width="48" height="8" rx="4" fill="#16a34a"/><text x="365" y="146" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">Anchor created</text><text x="365" y="180" text-anchor="middle" fill="var(--text-dim)" font-size="11.5">Core activation</text><line x1="426" y1="120" x2="444" y2="120" stroke="var(--brand-sceneview-text)" stroke-width="1.6"/><polygon points="444,120 437.8,123.2 437.8,116.8" fill="var(--brand-sceneview-text)"/><rect x="448" y="38" width="122" height="164" rx="10" fill="var(--surface)" stroke="var(--hairline)" stroke-width="1.2"/><text x="509" y="64" text-anchor="middle" fill="var(--brand-sceneview-text)" font-size="10.5" font-weight="700" letter-spacing="0.06em">GUARD A</text><text x="509" y="94" text-anchor="middle" fill="var(--text)" font-size="13" font-weight="600">Tracking lost</text><rect x="466" y="114" width="38" height="8" rx="4" fill="#f59e0b"/><text x="509" y="146" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">FailureChanged</text><text x="509" y="180" text-anchor="middle" fill="var(--text-dim)" font-size="11.5">Light / fast motion</text><line x1="570" y1="120" x2="588" y2="120" stroke="var(--brand-sceneview-text)" stroke-width="1.6"/><polygon points="588,120 581.8,123.2 581.8,116.8" fill="var(--brand-sceneview-text)"/><rect x="592" y="38" width="112" height="164" rx="10" fill="var(--surface)" stroke="var(--hairline)" stroke-width="1.2"/><text x="648" y="64" text-anchor="middle" fill="var(--brand-sceneview-text)" font-size="10.5" font-weight="700" letter-spacing="0.06em">GUARD B</text><text x="648" y="94" text-anchor="middle" fill="var(--text)" font-size="13" font-weight="600">Session failed</text><rect x="610" y="114" width="24" height="8" rx="4" fill="#dc2626"/><text x="648" y="146" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">onSessionFailure</text><text x="648" y="180" text-anchor="middle" fill="var(--text-dim)" font-size="11.5">Typed reason</text></svg>
<p class="sv-shot-cap">Five client-emitted funnel events wired directly from public ARSceneView callbacks.</p>
</div>

<div class="funnel-steps" markdown="1">

| Step | Signal | What a drop here means |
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
import com.google.ar.core.Anchor
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.arcore.createAnchorOrNull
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
