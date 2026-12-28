package io.github.sceneview.ar

import android.view.MotionEvent
import androidx.compose.runtime.Composable
import io.github.sceneview.gesture.GestureDetector
import io.github.sceneview.node.Node
import java.util.function.BiConsumer

/**
 * Listen for confirmed taps in AR. Prefer [ARSceneView]'s `onTap` for placement. Import
 * [io.github.sceneview.rememberOnGestureListener] for the full set of gestures.
 *
 * With both packages imported by star, Kotlin prefers the original function type over a SAM
 * conversion. In particular an existing positional lambda still handles `onDown`.
 */
@Composable
fun rememberOnGestureListener(
    onSingleTapConfirmed: BiConsumer<MotionEvent, Node?>,
): GestureDetector.OnGestureListener =
    io.github.sceneview.rememberOnGestureListener(onSingleTapConfirmed = onSingleTapConfirmed::accept)
